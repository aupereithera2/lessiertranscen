package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import sun.misc.Unsafe;

/** Zero-health presentation survives entity removal; uses cached Unsafe offsets on every HUD frame. */
public final class TranscenZeroBars {
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();

    private static final long BAR_LINGER_MS = 1000L;
    private static final long SUPPRESS_MS = 5000L;

    public record TranscenEmpty(Level world, TranscenBossSync.TranscenBar bar, long until) {}
    private static final Map<UUID, TranscenEmpty> TRANSCEN_EMPTY = new LinkedHashMap<>();
    private static final Map<UUID, TranscenEmpty> TRANSCEN_PENDING_ZERO = new LinkedHashMap<>();
    private static final Set<UUID> TRANSCEN_ZERO_APPLIED = new HashSet<>();
    private record TranscenNotice(int id, long until) {}
    private static final Map<UUID, TranscenNotice> TRANSCEN_ENTITIES = new HashMap<>();
    private static final Set<UUID> TRANSCEN_SEEN = new LinkedHashSet<>(), TRANSCEN_DRAWN = new HashSet<>();
    private static final Map<UUID, Long> TRANSCEN_TIMED_CLEAR = new HashMap<>();
    private static final Map<UUID, Long> TRANSCEN_ZERO_TIMERS = new HashMap<>();
    private static final Map<UUID, Long> TRANSCEN_SUPPRESSED = new HashMap<>();
    private static final Set<UUID> TRANSCEN_HAD_HEALTH = new LinkedHashSet<>();
    private static final Set<LivingEntity> TRANSCEN_DEAD = Collections.newSetFromMap(new WeakHashMap<>());

    private static final ClassValue<long[]> TRANSCEN_OFFSETS = new ClassValue<>() {
        @Override
        protected final long[] computeValue(Class<?> type) {
            List<Long> offs = new ArrayList<>();
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> ft = field.getType();
                    if (Entity.class.isAssignableFrom(ft) || java.lang.ref.Reference.class.isAssignableFrom(ft) || Optional.class.isAssignableFrom(ft)) {
                        try {
                            offs.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored) {}
                    }
                }
            }
            long[] arr = new long[offs.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = offs.get(i);
            return arr;
        }
    };

    private TranscenZeroBars() {}

    static final synchronized void transcenSeen(UUID id) {
        TRANSCEN_SEEN.add(id);
        if (TRANSCEN_SEEN.size() > 1024) {
            var it = TRANSCEN_SEEN.iterator();
            it.next();
            it.remove();
        }
    }

    public static final synchronized void transcenAccept(Level world, int id, UUID entity, LivingEntity present, List<TranscenBossSync.TranscenBar> bars) {
        long now = net.minecraft.Util.getMillis();
        TRANSCEN_ENTITIES.entrySet().removeIf(entry -> entry.getValue().until < now);
        TRANSCEN_ENTITIES.put(entity, new TranscenNotice(id, now + 3000));
        if (present != null) TRANSCEN_DEAD.add(present);
        TRANSCEN_TIMED_CLEAR.putIfAbsent(entity, now + BAR_LINGER_MS);
        boolean forceVanilla = net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenActive;
        for (var bar : bars) {
            TRANSCEN_TIMED_CLEAR.putIfAbsent(bar.id(), now + BAR_LINGER_MS);
            if (present != null || TRANSCEN_SEEN.contains(bar.id())) {
                if (forceVanilla) {
                    if (!TRANSCEN_EMPTY.containsKey(bar.id())) {
                        TRANSCEN_EMPTY.put(bar.id(), new TranscenEmpty(world, bar, now + BAR_LINGER_MS));
                        TRANSCEN_DRAWN.remove(bar.id());
                    }
                } else if (!TRANSCEN_EMPTY.containsKey(bar.id()) && !TRANSCEN_PENDING_ZERO.containsKey(bar.id())) {
                    TRANSCEN_PENDING_ZERO.put(bar.id(), new TranscenEmpty(world, bar, now + BAR_LINGER_MS));
                    TRANSCEN_ZERO_APPLIED.remove(bar.id());
                }
            }
        }
    }

    public static final synchronized void transcenScheduleRemove(UUID id) {
        if (id == null || TranscenBossRegistry.transcenProtect(id) || TRANSCEN_SUPPRESSED.containsKey(id)) return;
        long now = net.minecraft.Util.getMillis();
        TRANSCEN_TIMED_CLEAR.putIfAbsent(id, now + BAR_LINGER_MS);
    }

    public static final synchronized boolean transcenSuppressed(UUID id) {
        Long until = TRANSCEN_SUPPRESSED.get(id);
        if (until == null) return false;
        if (net.minecraft.Util.getMillis() >= until) {
            TRANSCEN_SUPPRESSED.remove(id);
            return false;
        }
        return true;
    }

    public static final synchronized void transcenAuditOverlay(Map<UUID, ? extends net.minecraft.world.BossEvent> events) {
        if (events == null) return;
        long now = net.minecraft.Util.getMillis();
        TRANSCEN_SUPPRESSED.entrySet().removeIf(entry -> now >= entry.getValue());
        for (var it = TRANSCEN_TIMED_CLEAR.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            if (now >= entry.getValue()) {
                UUID id = entry.getKey();
                it.remove();
                TRANSCEN_ZERO_TIMERS.remove(id);
                TRANSCEN_HAD_HEALTH.remove(id);
                TRANSCEN_PENDING_ZERO.remove(id);
                TRANSCEN_ZERO_APPLIED.remove(id);
                TRANSCEN_SUPPRESSED.put(id, now + SUPPRESS_MS);
                try { events.remove(id); } catch (UnsupportedOperationException ignored) {}
            }
        }
        if (!TRANSCEN_PENDING_ZERO.isEmpty()) {
            for (var it = TRANSCEN_PENDING_ZERO.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                UUID id = entry.getKey();
                TranscenEmpty pending = entry.getValue();
                if (now >= pending.until) {
                    it.remove();
                    TRANSCEN_ZERO_APPLIED.remove(id);
                    continue;
                }
                var live = events.get(id);
                if (live == null) continue;
                if (TRANSCEN_ZERO_APPLIED.add(id)) {
                    // First frame: keep native/custom skin, just force progress to 0.
                    try { live.setProgress(0.0F); } catch (Throwable ignored) {}
                } else if (live.getProgress() > 0.001F || net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenActive) {
                    // Stubborn/locked bar refused to stay at 0: suppress it and fall back to vanilla empty bar.
                    it.remove();
                    TRANSCEN_ZERO_APPLIED.remove(id);
                    TRANSCEN_EMPTY.put(id, pending);
                    TRANSCEN_DRAWN.remove(id);
                    try { events.remove(id); } catch (UnsupportedOperationException ignored) {}
                }
            }
        }
        if (events.isEmpty()) return;
        List<UUID> remove = null;
        for (var entry : events.entrySet()) {
            UUID id = entry.getKey();
            var bar = entry.getValue();
            if (id == null || TranscenBossRegistry.transcenProtect(id)) continue;
            if (TRANSCEN_SUPPRESSED.containsKey(id)) {
                if (remove == null) remove = new ArrayList<>();
                remove.add(id);
                continue;
            }
            if (bar == null) continue;
            float progress = bar.getProgress();
            if (progress > 0.0001F) {
                TRANSCEN_HAD_HEALTH.add(id);
                if (TRANSCEN_HAD_HEALTH.size() > 1024) {
                    var it = TRANSCEN_HAD_HEALTH.iterator();
                    it.next();
                    it.remove();
                }
                TRANSCEN_ZERO_TIMERS.remove(id);
            } else if (TRANSCEN_HAD_HEALTH.contains(id)) {
                long clearAt = TRANSCEN_ZERO_TIMERS.computeIfAbsent(id, k -> now + BAR_LINGER_MS);
                if (now >= clearAt) {
                    TRANSCEN_ZERO_TIMERS.remove(id);
                    TRANSCEN_HAD_HEALTH.remove(id);
                    TRANSCEN_SUPPRESSED.put(id, now + SUPPRESS_MS);
                    if (remove == null) remove = new ArrayList<>();
                    remove.add(id);
                }
            }
        }
        if (remove != null) {
            for (UUID id : remove) {
                try { events.remove(id); } catch (UnsupportedOperationException ignored) {}
            }
        }
    }

    public static final synchronized boolean transcenProtect(UUID id) {
        var view = TRANSCEN_EMPTY.get(id);
        return view != null && (!TRANSCEN_DRAWN.contains(id) || net.minecraft.Util.getMillis() < view.until);
    }

    public static final synchronized List<TranscenEmpty> transcenBars(Level world) {
        long now = net.minecraft.Util.getMillis();
        TRANSCEN_EMPTY.entrySet().removeIf(entry -> entry.getValue().world != world || now >= entry.getValue().until && TRANSCEN_DRAWN.contains(entry.getKey()));
        TRANSCEN_DRAWN.retainAll(TRANSCEN_EMPTY.keySet());
        return List.copyOf(TRANSCEN_EMPTY.values());
    }

    public static final synchronized void transcenDrawn(UUID id) {
        TRANSCEN_DRAWN.add(id);
    }

    private static final synchronized boolean transcenDead(LivingEntity entity) {
        if (entity instanceof TranscenAvatarContract || TranscenDamage.transcenIgnored(entity)) return false;
        if (TRANSCEN_DEAD.contains(entity)) return true;
        var notice = TRANSCEN_ENTITIES.get(entity.getUUID());
        if (notice != null && notice.id == entity.getId() && notice.until >= net.minecraft.Util.getMillis()) {
            TRANSCEN_DEAD.add(entity);
            return true;
        }
        return false;
    }

    public static final float transcenHud(Object state, float reported) {
        if (state instanceof LivingEntity living) return transcenDead(living) ? 0 : reported;
        if (state == null) return reported;
        synchronized (TranscenZeroBars.class) {
            if (TRANSCEN_ENTITIES.isEmpty() && TRANSCEN_DEAD.isEmpty()) return reported;
        }
        for (long off : TRANSCEN_OFFSETS.get(state.getClass())) {
            Object value = UNSAFE.getObject(state, off);
            if (value instanceof java.lang.ref.Reference<?> ref) value = ref.get();
            if (value instanceof Optional<?> optional) value = optional.orElse(null);
            if (value instanceof LivingEntity living && transcenDead(living)) return 0;
        }
        return reported;
    }

    public static final synchronized void transcenClear() {
        TRANSCEN_EMPTY.clear();
        TRANSCEN_PENDING_ZERO.clear();
        TRANSCEN_ZERO_APPLIED.clear();
        TRANSCEN_ENTITIES.clear();
        TRANSCEN_SEEN.clear();
        TRANSCEN_DRAWN.clear();
        TRANSCEN_TIMED_CLEAR.clear();
        TRANSCEN_ZERO_TIMERS.clear();
        TRANSCEN_SUPPRESSED.clear();
        TRANSCEN_HAD_HEALTH.clear();
        TRANSCEN_DEAD.clear();
    }
}
