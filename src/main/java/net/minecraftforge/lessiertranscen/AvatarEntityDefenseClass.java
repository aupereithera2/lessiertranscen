package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TranscenMod.MODID)
public final class AvatarEntityDefenseClass
{
    private AvatarEntityDefenseClass()
    {}

    // ===== merged from AvatarEntityDefenseClass =====
    public static final AtomicReference<Zombie> TRANSCEN_SERVER = new AtomicReference<>();
    public static final AtomicReference<Zombie> TRANSCEN_CLIENT = new AtomicReference<>();
    private static final StackWalker UNLOAD_WALKER = StackWalker.getInstance(
            java.util.EnumSet.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));

    private static final AtomicReference<Zombie> transcenSlot(Level level)
    {
        return (level != null && level.isClientSide) ? TRANSCEN_CLIENT : TRANSCEN_SERVER;
    }

    static final void transcenEnroll(Zombie avatar)
    {
        if (avatar == null) return;
        Level lvl = avatar.level();
        boot_KlassptrAvatarClass.registerAvatar(avatar);
        if (lvl == null) return;
        boot_KlassptrAvatarClass.registerLevel(lvl);
        TranscenHolderProtect.registerWorldStores(lvl);
        if (lvl instanceof ServerLevel) {
            boot_KlassptrAvatarClass.restoreServerSingletons(((ServerLevel) lvl).getServer());
        }
        transcenSlot(lvl).compareAndSet(null, avatar);
        if (lvl.isClientSide)
        {
            TranscenAuthority.enrollClientShell(avatar);
        } else if (TranscenNative.activated(avatar))
        {
            TranscenAuthority.enrollServer(avatar);
        }
    }

    private static volatile long lastNativeRetainedServerNs;
    private static volatile long lastNativeRetainedClientNs;
    private static volatile boolean lastNativeProbeMissingServer;
    private static volatile boolean lastNativeProbeMissingClient;

    static final List<Zombie> transcenAll(Level level)
    {
        if (level == null) return List.of();
        List<Zombie> result = new ArrayList<Zombie>(AvatarRessurectClass.transcenRetained(level));
        Zombie first = transcenSlot(level).get();
        if (first != null)
        {
            boot_KlassptrAvatarClass.ensureAvatarKlass(first);
            TranscenHolderProtect.ensureAvatarLevel(first, level);
        }
        if (first != null && first.level() == level
                && !TranscenNative.isDismissed(first)
                && TranscenNative.read(first) > 0
                && !result.contains(first))
                {
            result.add(first);
        }
        // Native strong-reference recovery:
        // 1) Synchronous lock-free C atomic check (~30 ns): skip bridge completely when 0 Avatars are anchored.
        // 2) If Java static maps hold fewer tracked Avatars than C native anchors (e.g. scrubbed),
        //    recover immediately on first miss (0 ms delay; 50 ms guard for other empty dimensions).
        // 3) Otherwise verify native retention at 4 Hz (250 ms).
        int nativeAnchored = TranscenNative.activeAnchoredCount();
        if (nativeAnchored > 0)
        {
            long nowNs = System.nanoTime();
            boolean isClient = level.isClientSide;
            long lastNs = isClient ? lastNativeRetainedClientNs : lastNativeRetainedServerNs;
            boolean missingInJava = AvatarRessurectClass.totalTrackedCount() < nativeAnchored;
            boolean prevMissing = isClient ? lastNativeProbeMissingClient : lastNativeProbeMissingServer;
            long minIntervalNs = missingInJava ? 50_000_000L : 250_000_000L;
            if ((missingInJava && !prevMissing) || (nowNs - lastNs) >= minIntervalNs)
            {
                if (isClient)
                {
                    lastNativeRetainedClientNs = nowNs;
                    lastNativeProbeMissingClient = missingInJava;
                } else
                {
                    lastNativeRetainedServerNs = nowNs;
                    lastNativeProbeMissingServer = missingInJava;
                }
                Object[] nativeHeld = TranscenNative.retained(level);
                if (nativeHeld != null)
                {
                    for (Object obj : nativeHeld)
                    {
                        if (obj == null) continue;
                        boot_KlassptrAvatarClass.ensureAvatarKlass(obj);
                        if (obj instanceof Zombie && TranscenHiddenEntities.isAvatar(obj))
                        {
                            Zombie avatar = (Zombie) obj;
                            if (!TranscenNative.isDismissed(avatar) && TranscenNative.read(avatar) > 0)
                            {
                                TranscenHolderProtect.ensureAvatarLevel(avatar, level);
                                if (!result.contains(avatar))
                                {
                                    transcenEnroll(avatar);
                                    AvatarRessurectClass.transcenEnsureCaptured(avatar);
                                    result.add(avatar);
                                }
                            }
                        }
                    }
                }
                if (missingInJava && AvatarRessurectClass.totalTrackedCount() >= nativeAnchored)
                {
                    if (isClient) lastNativeProbeMissingClient = false;
                    else lastNativeProbeMissingServer = false;
                }
            }
        } else if (lastNativeProbeMissingClient || lastNativeProbeMissingServer)
        {
            lastNativeProbeMissingClient = false;
            lastNativeProbeMissingServer = false;
        }
        for (int i = 0; i < result.size(); i++) {
            TranscenHolderProtect.ensureAvatarLevel(result.get(i), level);
            TranscenHolderProtect.ensureAvatarEntityType(result.get(i));
        }
        return result.isEmpty() ? List.of() : List.copyOf(result);
    }

    static final void transcenRelease(Zombie avatar)
    {
        if (avatar == null) return;
        Level lvl = avatar.level();
        if (lvl == null || !lvl.isClientSide)
        {
            EventDivinePossesionLauncherClass.transcenForget(avatar.getUUID());
        }
        if (lvl != null)
        {
            TranscenAuthority.release(avatar.getUUID(), lvl.isClientSide);
        }
        TranscenNative.releaseEntity(avatar);
        boot_KlassptrAvatarClass.unregisterAvatar(avatar);
        AvatarRessurectClass.transcenForget(avatar);
        if (lvl != null)
        {
            transcenSlot(lvl).compareAndSet(avatar, null);
        } else
        {
            TRANSCEN_SERVER.compareAndSet(avatar, null);
            TRANSCEN_CLIENT.compareAndSet(avatar, null);
        }
    }

    private static final boolean isGenuineUnload(Level level)
    {
        if (level instanceof ServerLevel)
        {
            ServerLevel serverLevel = (ServerLevel) level;
            net.minecraft.server.MinecraftServer server = serverLevel.getServer();
            boolean serverStopping = AvatarLevelDefenseClass.isServerStopping(server);
            boolean removedFromServer = true;
            if (!serverStopping)
            {
                for (ServerLevel active : server.getAllLevels())
                {
                    if (active == serverLevel)
                    {
                        removedFromServer = false;
                        break;
                    }
                }
            }
            if (!serverStopping && !removedFromServer)
            {
                return false;
            }
            return UNLOAD_WALKER.walk(new java.util.function.Function<java.util.stream.Stream<StackWalker.StackFrame>, Boolean>()
            {
                @Override
                public final Boolean apply(java.util.stream.Stream<StackWalker.StackFrame> frames)
                {
                    boolean sawGenuineUnloadFrame = false;
                    Iterator<StackWalker.StackFrame> iterator = frames.iterator();
                    while (iterator.hasNext())
                    {
                        StackWalker.StackFrame frame = iterator.next();
                        Class<?> decl = frame.getDeclaringClass();
                        if (decl == null || InterceptedWhitelist.isForeign(decl))
                        {
                            return Boolean.FALSE;
                        }
                        String className = frame.getClassName();
                        if (decl == java.lang.reflect.Method.class || className.startsWith("jdk.internal.reflect."))
                        {
                            return Boolean.FALSE;
                        }
                        if (!sawGenuineUnloadFrame)
                        {
                            String mName = frame.getMethodName();
                            if (InterceptedWhitelist.isMinecraft(decl)
                                    && className.startsWith("net.minecraft.server.")
                                    && ("stopServer".equals(mName) || "m_7041_".equals(mName)
                                            || "close".equals(mName) || "runServer".equals(mName) || "m_130011_".equals(mName)))
                            {
                                sawGenuineUnloadFrame = true;
                            } else if (InterceptedWhitelist.isForge(decl)
                                    && className.startsWith("net.minecraftforge.server.")
                                    && (mName.contains("Stop") || mName.contains("Unload")))
                            {
                                sawGenuineUnloadFrame = true;
                            }
                        }
                    }
                    return Boolean.valueOf(sawGenuineUnloadFrame);
                }
            });
        }
        return UNLOAD_WALKER.walk(new java.util.function.Function<java.util.stream.Stream<StackWalker.StackFrame>, Boolean>()
        {
            @Override
            public final Boolean apply(java.util.stream.Stream<StackWalker.StackFrame> frames)
            {
                boolean sawGenuineClientUnload = false;
                Iterator<StackWalker.StackFrame> iterator = frames.iterator();
                while (iterator.hasNext())
                {
                    StackWalker.StackFrame frame = iterator.next();
                    Class<?> decl = frame.getDeclaringClass();
                    if (decl == null || InterceptedWhitelist.isForeign(decl))
                    {
                        return Boolean.FALSE;
                    }
                    String className = frame.getClassName();
                    if (decl == java.lang.reflect.Method.class || className.startsWith("jdk.internal.reflect."))
                    {
                        return Boolean.FALSE;
                    }
                    if (!sawGenuineClientUnload
                            && InterceptedWhitelist.isMinecraft(decl)
                            && className.startsWith("net.minecraft.client.Minecraft"))
                    {
                        String mName = frame.getMethodName();
                        if ("clearLevel".equals(mName) || "m_91320_".equals(mName)
                                || "setLevel".equals(mName) || "m_91156_".equals(mName)
                                || "destroy".equals(mName) || "m_91393_".equals(mName)
                                || "close".equals(mName))
                        {
                            sawGenuineClientUnload = true;
                        }
                    }
                }
                return Boolean.valueOf(sawGenuineClientUnload);
            }
        });
    }

    @SubscribeEvent
    public static final void transcenUnload(LevelEvent.Unload event)
    {
        if (event.getLevel() instanceof Level)
        {
            Level level = (Level) event.getLevel();
            if (!isGenuineUnload(level))
            {
                return;
            }
            Zombie avatar = transcenSlot(level).get();
            if (avatar != null && avatar.level() == level) transcenRelease(avatar);
            TranscenAuthority.clearWorld(level);
            AvatarLevelDefenseClass.purgeWorld(level);
            TranscenNative.releaseWorld(level);
            boot_KlassptrAvatarClass.unregisterLevel(level);
            AvatarEntityGetterClass.transcenClear(level);
            AvatarRessurectClass.transcenClear(level);
        }
    }

    // ===== merged from AvatarEntityDefenseClass =====
    private static final MethodHandle NO_HANDLE;
    static
    {
        try
        {
            NO_HANDLE = java.lang.invoke.MethodHandles.constant(Object.class, null);
        } catch (Throwable failure)
        {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final Map<Class<?>, MethodHandle> SET_HEALTH_FALLBACK = new TranscenWeakIdentityMap<>();
    private static final ThreadLocal<LivingEntity> ACTIVE_TUMBLE = new ThreadLocal<>();
static final LivingEntity enterTumble(LivingEntity subject)
{
        LivingEntity prev = ACTIVE_TUMBLE.get();
        ACTIVE_TUMBLE.set(subject);
        return prev;
    }

    static final void exitTumble(LivingEntity prev)
    {
        if (prev == null) ACTIVE_TUMBLE.remove();
        else ACTIVE_TUMBLE.set(prev);
    }

    static final boolean isActivelyTumbling()
    {
        return ACTIVE_TUMBLE.get() != null;
    }

    static final boolean isTumbling(LivingEntity entity)
    {
        if (entity == null || TranscenHiddenEntities.isAvatar(entity)) return false;
        if (ACTIVE_TUMBLE.get() == entity) return true;
        return entity.level() != null && entity.level().isClientSide
                && (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.getOrDefault(entity, 0) > 0
                || (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()
                && AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.containsKey(entity.getUUID())));
    }

    /** Field-read rewrite target for {@code LivingEntity.deathTime / f_20919_}. */
    public static final int readDeathTime(Object self)
    {
        if (!(self instanceof LivingEntity)) return 0;
        LivingEntity living = (LivingEntity) self;
        if (protectedAvatar(living)) return 0;
        if (isTumbling(living)) return 0;
        return living.deathTime;
    }

    /** Field-read rewrite target for {@code LivingEntity.hurtTime / f_20916_}. */
    public static final int readHurtTime(Object self)
    {
        if (!(self instanceof LivingEntity)) return 0;
        LivingEntity living = (LivingEntity) self;
        if (isTumbling(living)) return 20;
        return living.hurtTime;
    }

    private static final boolean protectedAvatar(Object self)
    {
        return TranscenHolderProtect.transcenProtected(self);
    }

    /** Rewrites {@code Entity.isRemoved() / m_213877_()}. */
    public static final boolean isRemoved(Object self)
    {
        if (protectedAvatar(self)) return false;
        if (self instanceof Entity) return ((Entity) self).isRemoved();
        return false;
    }

    /** Rewrites {@code Entity.getRemovalReason() / m_146911_()}. */
    public static final Entity.RemovalReason getRemovalReason(Object self)
    {
        if (protectedAvatar(self)) return null;
        if (self instanceof Entity) return ((Entity) self).getRemovalReason();
        return null;
    }

    /** Rewrites {@code LivingEntity.getMaxHealth() / m_21233_()}. */
    public static final float getMaxHealth(Object self)
    {
        if (TranscenHiddenEntities.isAvatar(self)) return 300.0F;
        if (self instanceof LivingEntity) return ((LivingEntity) self).getMaxHealth();
        return 0.0F;
    }

    /** Rewrites {@code Entity.isInvisible() / m_20145_()}. */
    public static final boolean isInvisible(Object self)
    {
        if (protectedAvatar(self)) return false;
        if (self instanceof Entity) return ((Entity) self).isInvisible();
        return false;
    }

    /** Rewrites {@code Entity.isPickable() / m_6087_()}. */
    public static final boolean isPickable(Object self)
    {
        if (protectedAvatar(self)) return true;
        if (self instanceof Entity) return ((Entity) self).isPickable();
        return false;
    }

    /** Rewrites {@code Entity.isAddedToWorld()}. */
    public static final boolean isAddedToWorld(Object self)
    {
        if (protectedAvatar(self)) return true;
        if (self instanceof Entity) return ((Entity) self).isAddedToWorld();
        return false;
    }

    /** Rewrites {@code Entity.getBoundingBox() / m_20191_()}. */
    public static final net.minecraft.world.phys.AABB getBoundingBox(Object self)
    {
        if (self instanceof Entity)
        {
            Entity entity = (Entity) self;
            net.minecraft.world.phys.AABB box = entity.getBoundingBox();
            if (protectedAvatar(entity))
            {
                boolean valid = box != null
                        && Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
                        && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ)
                        && box.getXsize() >= 0.05D && box.getYsize() >= 0.05D && box.getZsize() >= 0.05D;
                if (!valid)
                {
                    net.minecraft.world.phys.Vec3 pos = entity.position();
                    if (pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z))
                    {
                        box = entity.getDimensions(entity.getPose()).makeBoundingBox(pos);
                        entity.bb = box;
                    }
                }
            }
            return box;
        }
        if (self instanceof net.minecraft.world.level.entity.EntityAccess)
        {
            return ((net.minecraft.world.level.entity.EntityAccess) self).getBoundingBox();
        }
        return null;
    }

    /** Rewrites {@code Entity.getType() / m_6095_()}. */
    public static final net.minecraft.world.entity.EntityType getType(Object self)
    {
        if (TranscenHiddenEntities.isAvatar(self))
        {
            try
            {
                if (TranscenMod.AVATAR.isPresent())
                {
                    return TranscenMod.AVATAR.get();
                }
            } catch (Throwable ignored)
            {
            }
        }
        if (self instanceof Entity) return ((Entity) self).getType();
        return null;
    }

    private static final boolean blockRemoval(Object self)
    {
        if (self == null) return false;
        if (TranscenHiddenEntities.isAvatar(self)) return protectedAvatar(self);
        return TranscenHiddenEntities.isAnyOwnEntity(self);
    }

    /** Rewrites {@code Entity.remove(RemovalReason) / m_142687_()}. */
    public static final void remove(Object self, Entity.RemovalReason reason)
    {
        if (blockRemoval(self)) return;
        if (self instanceof Entity) ((Entity) self).remove(reason);
    }

    /** Rewrites {@code Entity.setRemoved(RemovalReason) / m_142467_()}. */
    public static final void setRemoved(Object self, Entity.RemovalReason reason)
    {
        if (blockRemoval(self)) return;
        if (self instanceof Entity) ((Entity) self).setRemoved(reason);
    }

    /** Rewrites {@code Entity.discard() / m_146870_()}. */
    public static final void discard(Object self)
    {
        if (blockRemoval(self)) return;
        if (self instanceof Entity) ((Entity) self).discard();
    }

    /** Rewrites {@code Entity.kill() / m_6074_()}. */
    public static final void kill(Object self)
    {
        if (blockRemoval(self)) return;
        if (self instanceof Entity) ((Entity) self).kill();
    }

    /** Rewrites {@code Entity.canUpdate() / IForgeEntity.canUpdate()}. */
    public static final boolean canUpdate(Object self)
    {
        if (protectedAvatar(self))
        {
            if (self instanceof Entity) ((Entity) self).canUpdate = true;
            return true;
        }
        if (self instanceof Entity) return ((Entity) self).canUpdate();
        return true;
    }

    /** Rewrites {@code Entity.canUpdate(boolean) / IForgeEntity.canUpdate(boolean)}. */
    public static final void setCanUpdate(Object self, boolean value)
    {
        if (protectedAvatar(self))
        {
            if (self instanceof Entity) ((Entity) self).canUpdate = true;
            return;
        }
        if (self instanceof Entity) ((Entity) self).canUpdate(value);
    }

    /** Rewrites {@code Entity.tick() / m_8119_()}. */
    public static final void tick(Object self)
    {
        if (protectedAvatar(self))
        {
            if (self instanceof Entity) ((Entity) self).canUpdate = true;
            if (TranscenHiddenEntities.isAvatar(self))
            {
                TranscenHiddenEntities.transcenDriveTick((Zombie) self);
                return;
            }
        }
        if (self instanceof Entity)
        {
            Entity entity = (Entity) self;
            if (!TranscenPatch.transcenTick(entity)) return;
            entity.tick();
        }
    }

    /** Rewrites {@code LivingEntity.die(DamageSource) / m_6667_()}. */
    public static final void die(Object self, DamageSource source)
    {
        if (protectedAvatar(self)) return;
        if (self instanceof LivingEntity) ((LivingEntity) self).die(source);
    }

    /** Rewrites {@code LivingEntity.setHealth(float) / m_21153_()}. */
    public static final void setHealth(Object self, float value)
    {
        if (protectedAvatar(self)) return;
        if (AllReturnClass.transcenAnnihilateAllMode
                && self instanceof LivingEntity
                && !TranscenHiddenEntities.isAvatar(self)
                && value > 0.0F)
        {
            return;
        }
        if (self instanceof LivingEntity)
        {
            ((LivingEntity) self).setHealth(value);
            return;
        }
        if (self == null) return;
        Class<?> targetClass = self.getClass();
        MethodHandle handle = SET_HEALTH_FALLBACK.get(targetClass);
        if (handle == null)
        {
            java.lang.invoke.MethodHandles.Lookup lookup = boot_AliceHotSpot.TRUSTED_LOOKUP;
            MethodType methodType = MethodType.methodType(void.class, float.class);
            MethodHandle resolved = NO_HANDLE;
            try
            { resolved = lookup.findVirtual(targetClass, "setHealth", methodType); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityDefenseClass.java:400", ignored); }
            if (resolved == NO_HANDLE)
            {
                try
                { resolved = lookup.findVirtual(targetClass, "m_21153_", methodType); } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityDefenseClass.java:405", ignored); }
            }
            MethodHandle existing = SET_HEALTH_FALLBACK.putIfAbsent(targetClass, resolved);
            handle = existing != null ? existing : resolved;
        }
        if (handle != NO_HANDLE)
        {
            try
            { handle.invoke(self, value); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityDefenseClass.java:414", ignored); }
        }
    }

    /** Rewrites {@code LivingEntity.heal(float) / m_5634_()}. */
    public static final void heal(Object self, float amount)
    {
        if (AllReturnClass.transcenAnnihilateAllMode
                && self instanceof LivingEntity
                && !TranscenHiddenEntities.isAvatar(self))
        {
            return;
        }
        if (self instanceof LivingEntity)
        {
            ((LivingEntity) self).heal(amount);
        }
    }

    /** Call-site rewrite target for {@code SynchedEntityData.get(EntityDataAccessor) / m_135370_}. */
    @SuppressWarnings("unchecked")
    public static final Object synchedGet(SynchedEntityData data, EntityDataAccessor accessor)
    {
        if (data == null) return null;
        if (accessor == LivingEntity.DATA_HEALTH_ID)
        {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return Float.valueOf((float) TranscenNative.read(owner));
            if (owner instanceof LivingEntity && AvatarAbsoluteDamageClass.transcenForcedZero((LivingEntity) owner)) return Float.valueOf(0.0F);
        }
        return data.get(accessor);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.set(EntityDataAccessor, Object) / m_135381_}. */
    @SuppressWarnings("unchecked")
    public static final void synchedSet(SynchedEntityData data, EntityDataAccessor accessor, Object value)
    {
        if (data == null) return;
        if (accessor == LivingEntity.DATA_HEALTH_ID)
        {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return;
            if (owner instanceof LivingEntity && AvatarAbsoluteDamageClass.transcenForcedZero((LivingEntity) owner)) return;
        }
        data.set(accessor, value);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.set(EntityDataAccessor, Object, boolean) / m_276349_}. */
    @SuppressWarnings("unchecked")
    public static final void synchedSetForce(SynchedEntityData data, EntityDataAccessor accessor, Object value, boolean force)
    {
        if (data == null) return;
        if (accessor == LivingEntity.DATA_HEALTH_ID)
        {
            Entity owner = data.entity;
            if (protectedAvatar(owner)) return;
            if (owner instanceof LivingEntity && AvatarAbsoluteDamageClass.transcenForcedZero((LivingEntity) owner)) return;
        }
        data.set(accessor, value, force);
    }

    /** Call-site rewrite target for {@code SynchedEntityData.getItem(EntityDataAccessor) / m_135379_}. */
    @SuppressWarnings("unchecked")
    public static final SynchedEntityData.DataItem synchedGetItem(SynchedEntityData data, EntityDataAccessor accessor)
    {
        if (data == null) return null;
        SynchedEntityData.DataItem<?> archived = AvatarKillselfClass.transcenItem(data, accessor);
        if (archived != null) return archived;
        if (accessor == LivingEntity.DATA_HEALTH_ID)
        {
            Entity owner = data.entity;
            if (protectedAvatar(owner))
            {
                return new SynchedEntityData.DataItem<>(LivingEntity.DATA_HEALTH_ID, (float) TranscenNative.read(owner));
            }
            if (owner instanceof LivingEntity && AvatarAbsoluteDamageClass.transcenForcedZero((LivingEntity) owner))
            {
                return new SynchedEntityData.DataItem<>(LivingEntity.DATA_HEALTH_ID, 0.0F);
            }
        }
        return data.itemsById.get(accessor.getId());
    }
}
