package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.boot.TranscenKlassGuard;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import net.minecraft.lessiertranscen.nativecore.TranscenPatch;
import net.minecraft.lessiertranscen.nativecore.TranscenTopology;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Call-site rewriting targets for critical {@link Entity} and {@link LivingEntity} virtual calls.
 * Because callers execute {@code INVOKESTATIC} directly here, third-party {@code klassPtr} swaps
 * and method-body overwrites on the receiver cannot hijack lifecycle, removal, or tick dispatch.
 */
public final class TranscenEntityCalls {
    private static final MethodHandle NO_HANDLE;
    static {
        try {
            NO_HANDLE = java.lang.invoke.MethodHandles.constant(Object.class, null);
        } catch (Throwable t) {
            throw new ExceptionInInitializerError(t);
        }
    }

    private static final Map<Class<?>, MethodHandle> SET_HEALTH_FALLBACK = new ConcurrentHashMap<>();
    private static final ThreadLocal<LivingEntity> ACTIVE_TUMBLE = new ThreadLocal<>();

    private TranscenEntityCalls() {}

    public static final LivingEntity enterTumble(LivingEntity subject) {
        LivingEntity prev = ACTIVE_TUMBLE.get();
        ACTIVE_TUMBLE.set(subject);
        return prev;
    }

    public static final void exitTumble(LivingEntity prev) {
        if (prev == null) ACTIVE_TUMBLE.remove();
        else ACTIVE_TUMBLE.set(prev);
    }

    public static final boolean isActivelyTumbling() {
        return ACTIVE_TUMBLE.get() != null;
    }

    public static final boolean isTumbling(LivingEntity entity) {
        if (entity == null || entity instanceof TranscenAvatarContract) return false;
        if (ACTIVE_TUMBLE.get() == entity) return true;
        return entity.level() != null && entity.level().isClientSide
                && (TranscenSeverance.TRANSCEN_CLIENT_TICKS.getOrDefault(entity, 0) > 0
                || (!TranscenSeverance.TRANSCEN_CLIENT_UUID_START.isEmpty()
                && TranscenSeverance.TRANSCEN_CLIENT_UUID_START.containsKey(entity.getUUID())));
    }

    /** Field-read rewrite target for {@code LivingEntity.deathTime / f_20919_}. */
    public static final int readDeathTime(Object self) {
        if (!(self instanceof LivingEntity living)) return 0;
        if (protectedAvatar(living)) return 0;
        if (isTumbling(living)) return 0;
        return living.deathTime;
    }

    /** Field-read rewrite target for {@code LivingEntity.hurtTime / f_20916_}. */
    public static final int readHurtTime(Object self) {
        if (!(self instanceof LivingEntity living)) return 0;
        if (isTumbling(living)) return 20;
        return living.hurtTime;
    }

    private static final boolean protectedAvatar(Object self) {
        if (self == null) return false;
        TranscenKlassGuard.ensureAvatarKlass(self);
        return TranscenTopology.transcenProtected(self);
    }

    /** Rewrites {@code Entity.isRemoved() / m_213877_()}. */
    public static final boolean isRemoved(Object self) {
        if (protectedAvatar(self)) return false;
        if (self instanceof Entity entity) return entity.isRemoved();
        return false;
    }

    /** Rewrites {@code Entity.getRemovalReason() / m_146911_()}. */
    public static final Entity.RemovalReason getRemovalReason(Object self) {
        if (protectedAvatar(self)) return null;
        if (self instanceof Entity entity) return entity.getRemovalReason();
        return null;
    }

    /** Rewrites {@code Entity.remove(RemovalReason) / m_142687_()}. */
    public static final void remove(Object self, Entity.RemovalReason reason) {
        if (protectedAvatar(self) || TranscenHiddenEntities.isAnyOwnEntity(self)) return;
        if (self instanceof Entity entity) entity.remove(reason);
    }

    /** Rewrites {@code Entity.setRemoved(RemovalReason) / m_142467_()}. */
    public static final void setRemoved(Object self, Entity.RemovalReason reason) {
        if (protectedAvatar(self) || TranscenHiddenEntities.isAnyOwnEntity(self)) return;
        if (self instanceof Entity entity) entity.setRemoved(reason);
    }

    /** Rewrites {@code Entity.discard() / m_146870_()}. */
    public static final void discard(Object self) {
        if (protectedAvatar(self) || TranscenHiddenEntities.isAnyOwnEntity(self)) return;
        if (self instanceof Entity entity) entity.discard();
    }

    /** Rewrites {@code Entity.kill() / m_6074_()}. */
    public static final void kill(Object self) {
        if (protectedAvatar(self) || TranscenHiddenEntities.isAnyOwnEntity(self)) return;
        if (self instanceof Entity entity) entity.kill();
    }

    /** Rewrites {@code Entity.canUpdate() / IForgeEntity.canUpdate()}. */
    public static final boolean canUpdate(Object self) {
        if (protectedAvatar(self)) {
            if (self instanceof Entity entity) entity.canUpdate = true;
            return true;
        }
        if (self instanceof Entity entity) return entity.canUpdate();
        return true;
    }

    /** Rewrites {@code Entity.canUpdate(boolean) / IForgeEntity.canUpdate(boolean)}. */
    public static final void setCanUpdate(Object self, boolean value) {
        if (protectedAvatar(self)) {
            if (self instanceof Entity entity) entity.canUpdate = true;
            return;
        }
        if (self instanceof Entity entity) entity.canUpdate(value);
    }

    /** Rewrites {@code Entity.tick() / m_8119_()}. */
    public static final void tick(Object self) {
        if (protectedAvatar(self)) {
            if (self instanceof Entity entity) entity.canUpdate = true;
            if (self instanceof TranscenAvatarContract contract) {
                contract.transcenDriveTick();
                return;
            }
        }
        if (self instanceof Entity entity) {
            if (!TranscenPatch.transcenTick(entity)) return;
            entity.tick();
        }
    }

    /** Rewrites {@code LivingEntity.die(DamageSource) / m_6667_()}. */
    public static final void die(Object self, DamageSource source) {
        if (protectedAvatar(self)) return;
        if (self instanceof LivingEntity living) living.die(source);
    }

    /** Rewrites {@code LivingEntity.setHealth(float) / m_21153_()}. */
    public static final void setHealth(Object self, float value) {
        if (protectedAvatar(self)) return;
        if (self instanceof LivingEntity living) {
            living.setHealth(value);
            return;
        }
        if (self == null) return;
        MethodHandle mh = SET_HEALTH_FALLBACK.computeIfAbsent(self.getClass(), cls -> {
            var lookup = AliceHotSpot.trustedLookup();
            var mt = MethodType.methodType(void.class, float.class);
            try { return lookup.findVirtual(cls, "setHealth", mt); } catch (Throwable ignored) {}
            try { return lookup.findVirtual(cls, "m_21153_", mt); } catch (Throwable ignored) {}
            return NO_HANDLE;
        });
        if (mh != NO_HANDLE) {
            try { mh.invoke(self, value); } catch (Throwable ignored) {}
        }
    }

    /** Call-site rewrite target for {@code SynchedEntityData.get(EntityDataAccessor) / m_135370_}. */
    @SuppressWarnings("unchecked")
    public static final Object synchedGet(SynchedEntityData data, EntityDataAccessor accessor) {
        if (data == null) return null;
        if (accessor == LivingEntity.DATA_HEALTH_ID) {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return Float.valueOf((float) TranscenNative.read(owner));
            if (owner instanceof LivingEntity living && TranscenSeverance.transcenForcedZero(living)) return Float.valueOf(0.0F);
        }
        return data.get(accessor);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.set(EntityDataAccessor, Object) / m_135381_}. */
    @SuppressWarnings("unchecked")
    public static final void synchedSet(SynchedEntityData data, EntityDataAccessor accessor, Object value) {
        if (data == null) return;
        if (accessor == LivingEntity.DATA_HEALTH_ID) {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return;
            if (owner instanceof LivingEntity living && TranscenSeverance.transcenForcedZero(living)) return;
        }
        data.set(accessor, value);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.set(EntityDataAccessor, Object, boolean) / m_276349_}. */
    @SuppressWarnings("unchecked")
    public static final void synchedSetForce(SynchedEntityData data, EntityDataAccessor accessor, Object value, boolean force) {
        if (data == null) return;
        if (accessor == LivingEntity.DATA_HEALTH_ID) {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return;
            if (owner instanceof LivingEntity living && TranscenSeverance.transcenForcedZero(living)) return;
        }
        data.set(accessor, value, force);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.getItem(EntityDataAccessor) / m_135379_}. */
    @SuppressWarnings("unchecked")
    public static final SynchedEntityData.DataItem synchedGetItem(SynchedEntityData data, EntityDataAccessor accessor) {
        if (data == null) return null;
        SynchedEntityData.DataItem<?> archived = TranscenDissolution.transcenItem(data, accessor);
        if (archived != null) return archived;
        if (accessor == LivingEntity.DATA_HEALTH_ID) {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) {
                return new SynchedEntityData.DataItem<>(LivingEntity.DATA_HEALTH_ID, (float) TranscenNative.read(owner));
            }
            if (owner instanceof LivingEntity living && TranscenSeverance.transcenForcedZero(living)) {
                return new SynchedEntityData.DataItem<>(LivingEntity.DATA_HEALTH_ID, 0.0F);
            }
        }
        return data.itemsById.get(accessor.getId());
    }
}
