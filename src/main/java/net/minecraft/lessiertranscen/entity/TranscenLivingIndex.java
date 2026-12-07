package net.minecraft.lessiertranscen.entity;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure-whitelist JVM-level living-entity registry populated directly from {@code LivingEntity.<init>}.
 * Completely independent of {@code ServerLevel}, {@code ClientLevel}, {@code EntityLookup},
 * {@code LevelEntityGetterAdapter}, and {@code ChunkMap}.
 */
public final class TranscenLivingIndex {
    private static final class WeakKey {
        final int hash;
        final WeakReference<LivingEntity> ref;

        WeakKey(LivingEntity entity) {
            this.hash = System.identityHashCode(entity);
            this.ref = new WeakReference<>(entity);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof WeakKey other)) return false;
            LivingEntity a = this.ref.get();
            LivingEntity b = other.ref.get();
            return a != null && a == b;
        }
    }

    private static final ConcurrentHashMap<WeakKey, Boolean> SERVER_LIVING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<WeakKey, Boolean> CLIENT_LIVING = new ConcurrentHashMap<>();
    private static volatile long lastPruneMs;

    private TranscenLivingIndex() {}

    /** Hooked at exit of {@code LivingEntity.<init>}. */
    public static final void register(LivingEntity entity) {
        if (entity == null) return;
        Level lvl = entity.level();
        boolean client = lvl != null && lvl.isClientSide;
        (client ? CLIENT_LIVING : SERVER_LIVING).put(new WeakKey(entity), Boolean.TRUE);
        maybePrune();
    }

    /** Whitelist equivalent of checking {@code level.getEntity(entity.getId()) == entity}. */
    public static final boolean isPresentInWorld(LivingEntity entity, Level level) {
        if (entity == null || level == null) return false;
        if (entity.level() != level) return false;
        if (entity.isRemoved()) return false;
        if (TranscenClosure.transcenStopped(entity) || TranscenSeverance.transcenPending(entity)) return false;
        return true;
    }

    /** Queries live entities directly from our independent JVM weak-reference index (zero ServerLevel traversal). */
    public static final List<LivingEntity> queryLiving(
            Level level, double x, double y, double z, double maxDistSq, Predicate<LivingEntity> filter) {
        if (level == null) return List.of();
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        List<LivingEntity> out = new ArrayList<>();
        for (WeakKey key : map.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null) {
                map.remove(key);
                continue;
            }
            if (!isPresentInWorld(e, level)) continue;
            Vec3 pos = e.position();
            if (pos == null) continue;
            double dx = pos.x - x;
            double dy = pos.y - y;
            double dz = pos.z - z;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > maxDistSq) continue;
            if (filter != null && !filter.test(e)) continue;
            out.add(e);
        }
        return out;
    }

    /**
     * Whitelist swept-box living-entity intersection check matching {@code TranscenFlightGoal.clear}
     * and {@code TranscenFlightGoal.transcenIdleClear} with zero {@code ServerLevel} dependency.
     */
    public static final boolean hasIntersectingLiving(
            Level level, AABB sweep, LivingEntity self, AABB excludeAlreadyIntersecting) {
        if (level == null || sweep == null) return false;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null) {
                map.remove(key);
                continue;
            }
            if (e == self || !isPresentInWorld(e, level) || !e.isAlive()) continue;
            AABB box = e.getBoundingBox();
            if (box == null) continue;
            if (excludeAlreadyIntersecting != null && box.intersects(excludeAlreadyIntersecting)) continue;
            if (box.intersects(sweep)) {
                return true;
            }
        }
        return false;
    }

    /** Whitelist check whether any non-removed server entity carries {@code uuid}. */
    public static final boolean containsServerUuid(UUID uuid) {
        if (uuid == null) return false;
        for (WeakKey key : SERVER_LIVING.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null) {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (e.isRemoved() || TranscenClosure.transcenStopped(e) || TranscenSeverance.transcenPending(e)) continue;
            if (uuid.equals(e.getUUID())) return true;
        }
        return false;
    }

    /** Whitelist check whether any non-removed server living entity exceeds {@code threshold} health/maxHealth. */
    public static final boolean hasServerOverflowHealth(float threshold) {
        for (WeakKey key : SERVER_LIVING.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null) {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (e.isRemoved() || TranscenClosure.transcenStopped(e) || TranscenSeverance.transcenPending(e)) continue;
            try {
                if (e.getHealth() > threshold || e.getMaxHealth() > threshold) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** Drops references belonging to an unloaded world. */
    public static final void purgeWorld(Level level) {
        if (level == null) return;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null || e.level() == level) {
                map.remove(key);
            }
        }
    }

    private static final void maybePrune() {
        long now = System.currentTimeMillis();
        if (now - lastPruneMs < 5_000L) return;
        lastPruneMs = now;
        pruneMap(SERVER_LIVING);
        pruneMap(CLIENT_LIVING);
    }

    private static final void pruneMap(ConcurrentHashMap<WeakKey, Boolean> map) {
        for (WeakKey key : map.keySet()) {
            LivingEntity e = key.ref.get();
            if (e == null) {
                map.remove(key);
            }
        }
    }
}
