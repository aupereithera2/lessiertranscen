package net.minecraft.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Pure JVM hidden entity implementation defined solely through JNA {@code JVM_LookupDefineClass}.
 * Must never contain {@code Self.class} literals, inner classes, or capturing lambdas.
 */
public final class EntityAvatarClass extends Zombie
{
    @SuppressWarnings("unused")
    private static int __guard;

    static
    {
        rawLiveSlot();
    }

    private static final Object rawLiveSlot()
    {
        return "__LT_LIVE_OBJ_SLOT__";
    }

    private static final void verifyLiveSlot()
    {
        Object[] live = (Object[]) rawLiveSlot();
        if (live == null || live.length == 0 || !(live[0] instanceof Class))
        {
            throw new ClassCastException();
        }
    }

    { TranscenHiddenEntities.register(this, TranscenHiddenEntities.Kind.AVATAR); }

    private static final MethodHandle SUPER_SET_YROT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setYRot", "m_146922_", float.class);
    private static final MethodHandle SUPER_SET_XROT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setXRot", "m_146926_", float.class);
    private static final MethodHandle SUPER_SET_YHEAD_ROT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setYHeadRot", "m_5616_", float.class);
    private static final MethodHandle SUPER_SET_YBODY_ROT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setYBodyRot", "m_5618_", float.class);
    private static final MethodHandle SUPER_SET_NO_AI = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setNoAi", "m_21557_", boolean.class);
    private static final MethodHandle SUPER_CLEAR_FIRE = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "clearFire", "m_20095_");
    private static final MethodHandle SUPER_SET_HEALTH = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setHealth", "m_21153_", float.class);
    private static final MethodHandle SUPER_SET_POS = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setPos", "m_6034_", double.class, double.class, double.class);
    private static final MethodHandle SUPER_MOVE = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "move", "m_6478_", net.minecraft.world.entity.MoverType.class, net.minecraft.world.phys.Vec3.class);
    private static final MethodHandle SUPER_TICK = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "tick", "m_8119_");

    private static volatile EntityDataAccessor<Integer> TRANSCEN_SNAPSHOT;
    private static volatile EntityDataAccessor<Integer> TRANSCEN_FORM;

    @SuppressWarnings("unchecked")
    private static final synchronized void transcenBindClass(Class<?> self)
    {
        if (TRANSCEN_SNAPSHOT != null)
        {
            return;
        }
        Class<? extends Entity> entityClass = (Class<? extends Entity>) self;
        TRANSCEN_SNAPSHOT = SynchedEntityData.defineId(entityClass, EntityDataSerializers.INT);
        TRANSCEN_FORM = SynchedEntityData.defineId(entityClass, EntityDataSerializers.INT);
    }

    private final ServerBossEvent transcenBoss = new ServerBossEvent(
            TranscenMod.avatarName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    private final AvatarSkillsClass transcenRain = new AvatarSkillsClass();
    private final EventDivinePossessionProcessClass transcenManifestation = new EventDivinePossessionProcessClass();

    private final ThreadLocal<Boolean> transcenMovement = new ThreadLocal<>();
    private final long transcenEpoch;
    private final ThreadLocal<Boolean> transcenRotation = new ThreadLocal<>();
    private final boolean transcenHurtVisual;
    private float transcenSentYaw = Float.NaN, transcenSentPitch, transcenSentHead, transcenSentBody;

    private EntityAvatarClass(EntityType<? extends Zombie> type, Level level)
    {
        super(type, level);
        verifyLiveSlot();
        boot_KlassptrAvatarClass.restoreAllCoreSingletons();
        transcenHurtVisual = false;
        setPersistenceRequired();
        setNoGravity(true);
        noPhysics = true;
        try
        {
            nativecore_TranscenNative.create(this, level.isClientSide);
            nativecore_AvatarDefense1.transcenEntity(this, "NATIVE_CREATED");
        } catch (Throwable failure)
        {
            nativecore_AvatarDefense1.transcenFatal("create avatar native health", failure);
        }
        lookControl = new EntityAvatarClassDealingHiddenthingClass(this, this);
        if (level instanceof ServerLevel)
        {
            transcenEpoch = AvatarKillselfClass.transcenCurrent((ServerLevel) level);
        } else
        {
            transcenEpoch = 0L;
        }
        super.setHealth(300);
        setBaby(false);
        getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        AvatarEntityDefenseClass.transcenEnroll(this);
    }

    private static final void transcenLagManifest(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        EventDivinePossessionProcessClass.transcenImmediate(self.transcenManifestation, self, "tps_below_5_for_30_seconds");
    }

    private static final boolean transcenManifested(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if (self.level().isClientSide)
        {
            return net.minecraft.lessiertranscen.ClientDefenseAvatar.isClientManifested(self.getUUID());
        }
        return self.transcenManifestation.transcenPhase == 3;
    }

    private static final boolean transcenManifesting(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if (self.level().isClientSide)
        {
            return net.minecraft.lessiertranscen.ClientDefenseAvatar.isClientManifesting(self.getUUID());
        }
        return self.transcenManifestation.transcenPhase >= 1;
    }

    private static final boolean transcenRotationAllowed(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        return !nativecore_TranscenNative.isAnchored(self) || Boolean.TRUE.equals(self.transcenRotation.get()) || nativecore_TranscenNative.isDismissed(self);
    }

    private static final void transcenSetRotationWindow(Zombie base, boolean open)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if(open)self.transcenRotation.set(Boolean.TRUE);else self.transcenRotation.remove();
    }

    private static final boolean transcenHurtVisualAllowed(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        return self.transcenHurtVisual || nativecore_TranscenNative.isDismissed(self) || nativecore_TranscenNative.read(self) <= 0;
    }

    private static final void transcenOrientation(Zombie base, float yaw, float pitch, float head, float body) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        self.transcenRotation.set(Boolean.TRUE);
        try
        {
            SUPER_SET_YROT.invokeExact(base, yaw);
            SUPER_SET_XROT.invokeExact(base, pitch);
            SUPER_SET_YHEAD_ROT.invokeExact(base, head);
            SUPER_SET_YBODY_ROT.invokeExact(base, body);
        } finally
        {
            self.transcenRotation.remove();
        }
    }

    private static final void transcenFace(Zombie base, Vec3 movement) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if (movement.horizontalDistanceSqr() <= 0.001)
        {
            return;
        }
        self.transcenRotation.set(Boolean.TRUE);
        try
        {
            SUPER_SET_YROT.invokeExact(base, (float) (net.minecraft.util.Mth.atan2(-movement.x, movement.z) * net.minecraft.util.Mth.RAD_TO_DEG));
            SUPER_SET_YBODY_ROT.invokeExact(base, self.getYRot());
        } finally
        {
            self.transcenRotation.remove();
        }
    }

    private static final void transcenLook(Zombie base, LivingEntity target)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        self.transcenRotation.set(Boolean.TRUE);
        try
        {
            self.lookControl.setLookAt(target, 35, 35);
        } finally
        {
            self.transcenRotation.remove();
        }
    }

    private static final void transcenLook(Zombie base, Vec3 point)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        self.transcenRotation.set(Boolean.TRUE);
        try
        {
            self.lookControl.setLookAt(point.x, point.y, point.z);
        } finally
        {
            self.transcenRotation.remove();
        }
    }

    private static final boolean transcenPositionAllowed(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        return !nativecore_TranscenNative.isAnchored(self) || Boolean.TRUE.equals(self.transcenMovement.get()) || nativecore_TranscenNative.isDismissed(self);
    }

    private static final void transcenDismiss(Zombie base)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        nativecore_AvatarDefense1.transcenEntity(self, "DISMISS_REQUEST");
        if (!self.level().isClientSide)
        {
            net.minecraft.lessiertranscen.NetworkPackets.transcenForm(self, 0, 0);
            nativecore_EventDivinePossesionLauncherClass.transcenForget(self.getUUID());
        }
        nativecore_TranscenNative.dismiss(self);
        TranscenAuthority.release(self.getUUID(), self.level().isClientSide);
        AvatarEntityDefenseClass.transcenRelease(self);
        AvatarRessurectClass.transcenForget(self);
        AvatarBossRegestryClass.transcenForget(self.getUUID());
        if (!self.level().isClientSide)
        {
            for (ServerPlayer player : java.util.List.copyOf(self.transcenBoss.getPlayers()))
            {
                net.minecraft.lessiertranscen.NetworkPackets.transcenBoss(self, self.transcenBoss, player, false);
            }
        }
        self.transcenBoss.removeAllPlayers();
        if (!self.level().isClientSide)
        {
            net.minecraft.lessiertranscen.NetworkPackets.transcenDismiss(self);
        }
        AvatarKillselfClass.transcenHardDetachOwn(self);
    }

    @Override
    protected final void defineSynchedData()
    {
        super.defineSynchedData();
        if (TRANSCEN_SNAPSHOT != null)
        {
            entityData.define(TRANSCEN_SNAPSHOT, 300);
        }
        if (TRANSCEN_FORM != null)
        {
            entityData.define(TRANSCEN_FORM, 0);
        }
    }

    @Override
    protected final void registerGoals()
    {
        // Pure-whitelist independent AI runs on the protected native daemon thread (TranscenAuthority).
        // Deliberately registers zero vanilla GoalSelector / TargetSelector goals.
    }

    @Override
    protected final boolean isSunSensitive()
    {
        return false;
    }

    @Override
    protected final boolean convertsInWater()
    {
        return false;
    }

    @Override
    public final void setBaby(boolean value)
    {
        super.setBaby(false);
    }

    @Override
    public final boolean killedEntity(ServerLevel world, LivingEntity target)
    {
        return false;
    }

    @Override
    public final net.minecraft.sounds.SoundEvent getAmbientSound()
    {
        return TranscenMod.TRANSCEN_DANG.get();
    }

    @Override
    public final net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source)
    {
        return TranscenMod.TRANSCEN_DANG.get();
    }

    @Override
    public final net.minecraft.sounds.SoundEvent getDeathSound()
    {
        return TranscenMod.TRANSCEN_DANG.get();
    }

    @Override
    public final float getVoicePitch()
    {
        return 1F;
    }

    @Override
    protected final void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state)
    {}

    @Override
    public final boolean fireImmune()
    {
        return true;
    }

    @Override
    public final boolean isOnFire()
    {
        return false;
    }

    @Override
    public final void setSecondsOnFire(int seconds)
    {
        super.clearFire();
    }

    @Override
    protected final boolean supportsBreakDoorGoal()
    {
        return false;
    }

    @Override
    public final void setCanBreakDoors(boolean value)
    {
        super.setCanBreakDoors(false);
    }

    @Override
    public final void setCanPickUpLoot(boolean value)
    {
        super.setCanPickUpLoot(false);
    }

    @Override
    protected final void randomizeReinforcementsChance()
    {
        getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
    }

    @Override
    public final boolean canAttackType(EntityType<?> type)
    {
        return type != TranscenMod.AVATAR.get();
    }

    @Override
    public final boolean doHurtTarget(Entity target)
    {
        return false;
    }

    @Override
    public final void setNoAi(boolean noAi)
    {
        super.setNoAi(false);
    }

    @Override
    public final void animateHurt(float yaw)
    {
        if (!nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0 && !transcenHurtVisual)
        {
            return;
        }
        super.animateHurt(yaw);
    }

    @Override
    public final void handleEntityEvent(byte id)
    {
        if (!nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0)
        {
            // Refuse spoofed death / poof / unconfirmed hurt events on client.
            if (id == 3 || id == 60)
            {
                return;
            }
            if (id == 2 && !transcenHurtVisual)
            {
                return;
            }
        }
        super.handleEntityEvent(id);
    }

    private static final void transcenSanitizeClient(Zombie base) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if (nativecore_TranscenNative.isDismissed(self) || nativecore_TranscenNative.read(self) <= 0)
        {
            return;
        }
        try
        { self.revive(); } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("EntityAvatarClass.java:423", ignored); }
        try
        { self.reviveCaps(); } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("EntityAvatarClass.java:426", ignored); }
        self.removalReason = null;
        self.isAddedToWorld = true;
        self.canUpdate = true;
        self.deathTime = 0;
        self.dead = false;
        self.hurtTime = 0;
        self.hurtDuration = 0;
        self.hurtMarked = false;
        self.fallDistance = 0;
        self.setInvisible(false);
        self.setInvulnerable(true);
        SUPER_SET_NO_AI.invokeExact(base, false);
        SUPER_CLEAR_FIRE.invokeExact(base);
    }

    private static final void transcenRefresh(Zombie base) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        if (nativecore_TranscenNative.isDismissed(self) || nativecore_TranscenNative.read(self) <= 0)
        {
            return;
        }
        try
        { self.revive(); } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("EntityAvatarClass.java:451", ignored); }
        try
        { self.reviveCaps(); } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("EntityAvatarClass.java:454", ignored); }
        self.removalReason = null;
        self.isAddedToWorld = true;
        self.canUpdate = true;
        SUPER_SET_HEALTH.invokeExact(base, (float) nativecore_TranscenNative.read(self));
        self.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        self.deathTime = 0;
        self.dead = false;
        self.invulnerableTime = 20;
        self.hurtTime = 0;
        self.hurtDuration = 0;
        self.hurtMarked = false;
        self.fallDistance = 0;
        self.setInvulnerable(true);
        self.setInvisible(false);
        SUPER_SET_NO_AI.invokeExact(base, false);
        self.removeAllEffects();
        SUPER_CLEAR_FIRE.invokeExact(base);
        self.entityData.set(LivingEntity.DATA_EFFECT_COLOR_ID, 0);
    }

    @Override
    public final void die(DamageSource source)
    {
        if (nativecore_TranscenNative.read(this) <= 0)
        {
            super.die(source);
        }
    }

    @Override
    public final boolean isNoAi()
    {
        return false;
    }

    @Override
    public final boolean isNoGravity()
    {
        return true;
    }

    @Override
    public final boolean isInvisible()
    {
        return false;
    }

    @Override
    public final Pose getPose()
    {
        if (!nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0)
        {
            return Pose.STANDING;
        }
        return super.getPose();
    }

    @Override
    public final void setXRot(float value)
    {
        if (transcenRotationAllowed(this))
        {
            super.setXRot(value);
        }
    }

    @Override
    public final void setYRot(float value)
    {
        if (transcenRotationAllowed(this))
        {
            super.setYRot(value);
        }
    }

    @Override
    public final void setYHeadRot(float value)
    {
        if (transcenRotationAllowed(this))
        {
            super.setYHeadRot(value);
        }
    }

    @Override
    public final void setYBodyRot(float value)
    {
        if (transcenRotationAllowed(this))
        {
            super.setYBodyRot(value);
        }
    }

    @Override
    public final boolean shouldRender(double x, double y, double z)
    {
        return true;
    }

    @Override
    public final boolean shouldRenderAtSqrDistance(double distance)
    {
        return true;
    }

    @Override
    public final boolean broadcastToPlayer(ServerPlayer player)
    {
        return true;
    }

    @Override
    public final EntityType<?> getType()
    {
        return TranscenMod.AVATAR.get();
    }

    @Override
    public final float getStandingEyeHeight(Pose pose, EntityDimensions dimensions)
    {
        return 1.62F;
    }

    @Override
    public final net.minecraft.world.phys.AABB getBoundingBoxForCulling()
    {
        return getBoundingBox();
    }

    @Override
    public final void setPos(double x, double y, double z)
    {
        if (!nativecore_TranscenNative.isAnchored(this) || Boolean.TRUE.equals(transcenMovement.get()))
        {
            super.setPos(x, y, z);
        } else if (x != getX() || y != getY() || z != getZ())
        {
            nativecore_AvatarDefense1.transcenAttempt(this, "setPos", new Vec3(x, y, z));
        }
    }

    @Override
    public final void setPosRaw(double x, double y, double z)
    {
        if (transcenPositionAllowed(this))
        {
            super.setPosRaw(x, y, z);
        } else if (x != getX() || y != getY() || z != getZ())
        {
            nativecore_AvatarDefense1.transcenAttempt(this, "setPosRaw", new Vec3(x, y, z));
        }
    }

    private static final void transcenRelocate(Zombie base, double x, double y, double z) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        self.transcenMovement.set(Boolean.TRUE);
        try
        {
            self.xo = self.getX();
            self.yo = self.getY();
            self.zo = self.getZ();
            SUPER_SET_POS.invokeExact(base, x, y, z);
        } finally
        {
            self.transcenMovement.remove();
        }
    }

    private static final void transcenAdvance(Zombie base, Vec3 movement) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        self.transcenMovement.set(Boolean.TRUE);
        try
        {
            SUPER_MOVE.invokeExact(base, MoverType.SELF, movement);
        } finally
        {
            self.transcenMovement.remove();
        }
    }

    @Override
    public final void onAddedToWorld()
    {
        if (nativecore_TranscenNative.isDismissed(this))
        {
            super.remove(RemovalReason.DISCARDED);
            return;
        }
        if (level() instanceof ServerLevel)
        {
            ServerLevel serverLevel = (ServerLevel) level();
            if (AvatarLevelDefenseClass.isServerStopping(serverLevel.getServer()))
            {
                super.onAddedToWorld();
                return;
            }
        }
        String transcenStage = "ADD_BEGIN";
        try
        {
            nativecore_AvatarDefense1.transcenEntity(this, transcenStage);
            transcenStage = "WAIT_GUARDS";
            nativecore_TranscenPatch.transcenAwait();
            nativecore_AvatarDefense1.transcenEntity(this, "GUARDS_READY");
            transcenStage = "VANILLA_ADD";
            super.onAddedToWorld();
            AvatarEntityDefenseClass.transcenEnroll(this);
            if (!level().isClientSide)
            {
                EventDivinePossessionProcessClass.transcenPublish(transcenManifestation, this);
            }
            transcenStage = "INITIAL_POSITION";
            net.minecraft.world.entity.player.Player transcenPlayer = level().getNearestPlayer(this, -1D);
            if (!transcenManifesting(this) && transcenPlayer != null)
            {
                if (!(level() instanceof ServerLevel) || ((ServerLevel) level()).hasChunk(transcenPlayer.blockPosition().getX() >> 4, transcenPlayer.blockPosition().getZ() >> 4))
                {
                    TranscenHiddenEntities.transcenRelocate(this, transcenPlayer.getX(), transcenPlayer.getY(), transcenPlayer.getZ());
                }
            }
            if (!transcenManifesting(this) && level() instanceof ServerLevel && getTarget() == null)
            {
                ServerLevel serverLevel = (ServerLevel) level();
                if (serverLevel.hasChunk(getBlockX() >> 4, getBlockZ() >> 4))
                {
                    double floor = serverLevel.getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            getBlockX(), getBlockZ()) + 10D;
                    if (getY() < floor)
                    {
                        TranscenHiddenEntities.transcenRelocate(this, getX(), floor, getZ());
                    }
                }
            }
            nativecore_TranscenNative.anchor(this, level());
            if (level().isClientSide)
            {
                TranscenAuthority.enrollClientShell(this);
            } else
            {
                TranscenAuthority.enrollServer(this);
                TranscenAuthority.forceServerPos(getUUID(), getX(), getY(), getZ());
            }
            nativecore_AvatarDefense1.transcenEntity(this, "POSITION_LOCKED");
            transcenStage = "QUERY_BIND";
            AvatarEntityGetterClass.transcenBind(level(), level().getEntities());
            transcenStage = "ANCHOR_CAPTURE";
            AvatarRessurectClass.transcenCapture(this);
            nativecore_AvatarDefense1.transcenEntity(this, "ANCHOR_CAPTURED");
            transcenStage = "NATIVE_ACTIVATE";
            nativecore_TranscenNative.activate(this);
            if (!nativecore_TranscenNative.activated(this) || (nativecore_TranscenNative.read(this) > 0 && !nativecore_TranscenHolderProtect.transcenProtected(this)))
            {
                throw new IllegalStateException("Avatar mandatory defense registration incomplete");
            }
            nativecore_AvatarDefense1.transcenEntity(this, "ADD_COMPLETE");
        } catch (Throwable failure)
        {
            nativecore_AvatarDefense1.transcenFatal(
                    "avatar onAddedToWorld stage=" + transcenStage + " uuid=" + getUUID() + " client=" + level().isClientSide,
                    failure);
        }
    }

    @Override
    public final void onRemovedFromWorld()
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "onRemovedFromWorld", null);
        if (!nativecore_TranscenHolderProtect.transcenProtected(this))
        {
            super.onRemovedFromWorld();
        }
    }

    @Override
    public final void invalidateCaps()
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "invalidateCaps", null);
        if (!nativecore_TranscenHolderProtect.transcenProtected(this))
        {
            super.invalidateCaps();
        }
    }

    @Override
    public final boolean removeWhenFarAway(double distance)
    {
        return false;
    }

    @Override
    public final boolean canChangeDimensions()
    {
        return false;
    }

    @Override
    public final Component getName()
    {
        return transcenManifested(this) ? TranscenMod.manifestationName() : TranscenMod.avatarName();
    }

    @Override
    public final Component getDisplayName()
    {
        return getName();
    }

    @Override
    public final float getHealth()
    {
        lastDamageSource = null;
        return nativecore_TranscenNative.read(this);
    }

    @Override
    public final void onSyncedDataUpdated(EntityDataAccessor<?> key)
    {
        super.onSyncedDataUpdated(key);
        // Never mirror client native health from SynchedEntityData: generic DataItem zeroing cannot touch native HP.
    }

    @Override
    public final float getMaxHealth()
    {
        return 300;
    }

    @Override
    public final boolean isPushable()
    {
        return false;
    }

    @Override
    public final boolean canBeCollidedWith()
    {
        return false;
    }

    @Override
    public final boolean hurt(DamageSource source, float amount)
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "hurt",
                "amount=" + amount + " source=" + source
                        + " attacker=" + (source.getEntity() == null ? null : source.getEntity().getUUID()));
        if (level().isClientSide
                || source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                || AvatarAbsoluteDamageClass.transcenOwnImpact(this, source)
                || nativecore_TranscenNative.read(this) <= 0
                || !(amount > 0))
                {
            return false;
        }
        float settled = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(
                amount, getArmorValue(), (float) getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        if (!(settled >= 1) || !nativecore_TranscenNative.consume(this, settled))
        {
            return false;
        }
        float health = nativecore_TranscenNative.read(this);
        if (health <= 0)
        {
            nativecore_EventDivinePossesionLauncherClass.transcenForget(getUUID());
        }
        AvatarAbsoluteDamageClass.set(this, health);
        if (TRANSCEN_SNAPSHOT != null)
        {
            entityData.set(TRANSCEN_SNAPSHOT, (int) health);
        }
        net.minecraft.lessiertranscen.NetworkPackets.transcenHealth(this, (int) health);
        if (source.getEntity() instanceof LivingEntity)
        {
            setLastHurtByMob((LivingEntity) source.getEntity());
        }
        level().broadcastEntityEvent(this, (byte) 2);
        playSound(getHurtSound(source), getSoundVolume(), 1F);
        AvatarAbsoluteKillClass.send(transcenBoss, health / 300F);
        if (health <= 0)
        {
            TranscenAuthority.release(getUUID(), false);
            AvatarBossRegestryClass.transcenForget(getUUID());
            for (ServerPlayer player : java.util.List.copyOf(transcenBoss.getPlayers()))
            {
                net.minecraft.lessiertranscen.NetworkPackets.transcenBoss(this, transcenBoss, player, false);
            }
            die(source);
        }
        return true;
    }

    @Override
    public final boolean isInvulnerableTo(DamageSource source)
    {
        return true;
    }

    @Override
    public final void actuallyHurt(DamageSource source, float amount)
    {}

    @Override
    public final boolean isAlive()
    {
        return !nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0;
    }

    @Override
    public final boolean isDeadOrDying()
    {
        return nativecore_TranscenNative.isDismissed(this) || nativecore_TranscenNative.read(this) <= 0;
    }

    @Override
    public final void kill()
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "kill", null);
        if (nativecore_TranscenNative.read(this) <= 0)
        {
            super.kill();
        }
    }

    @Override
    public final void remove(RemovalReason reason)
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "remove", reason);
        if (nativecore_TranscenNative.isDismissed(this) || nativecore_TranscenNative.read(this) <= 0)
        {
            super.remove(reason);
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        nativecore_AvatarDefense1.transcenAttempt(this, "setRemoved", reason);
        if (nativecore_TranscenNative.isDismissed(this) || nativecore_TranscenNative.read(this) <= 0)
        {
            super.setRemoved(reason);
        }
    }

    @Override
    public final boolean isRemoved()
    {
        return (nativecore_TranscenNative.isDismissed(this) || nativecore_TranscenNative.read(this) <= 0) && super.isRemoved();
    }

    @Override
    public final RemovalReason getRemovalReason()
    {
        return !nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0 ? null : super.getRemovalReason();
    }

    @Override
    protected final void tickDeath()
    {
        if (nativecore_TranscenNative.read(this) <= 0)
        {
            super.tickDeath();
        }
    }

    @Override
    public final void travel(Vec3 input)
    {
        if (net.minecraft.lessiertranscen.EternalIceBlock.isFrozen(this))
        {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (transcenManifesting(this))
        {
            setDeltaMovement(Vec3.ZERO);
        } else if (isEffectiveAi())
        {
            TranscenHiddenEntities.transcenAdvance(this, getDeltaMovement());
        } else
        {
            super.travel(input);
        }
        calculateEntityAnimation(false);
    }

    @Override
    public final void tick()
    {
        TranscenHiddenEntities.transcenDriveTick(this);
    }

    private static final void transcenDriveTick(Zombie base) throws Throwable
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        AvatarRessurectClass.transcenMarkTicked(self);
        self.canUpdate = true;
        self.noPhysics = true;
        self.setNoGravity(true);
        transcenRefresh(self);
        int nativeHp = nativecore_TranscenNative.read(self);
        if (nativeHp <= 0)
        {
            TranscenAuthority.release(self.getUUID(), self.level().isClientSide);
            AvatarEntityDefenseClass.transcenRelease(self);
            SUPER_TICK.invokeExact(base);
            if (!self.level().isClientSide)
            {
                net.minecraft.lessiertranscen.NetworkPackets.transcenForm(self, 0, 0);
                self.transcenBoss.removeAllPlayers();
            }
            return;
        }
        if (self.level().isClientSide)
        {
            TranscenAuthority.enrollClientShell(self);
            TranscenAuthority.AvatarState state = TranscenAuthority.getClientState(self.getUUID());
            if (state != null)
            {
                transcenRelocate(self, state.x, state.y, state.z);
                transcenOrientation(self, state.yaw, state.pitch, state.headYaw, state.bodyYaw);
            }
            transcenSanitizeClient(self);
        } else if (nativecore_TranscenNative.activated(self))
        {
            TranscenAuthority.enrollServer(self);
        }
    }

    private static final void transcenIndependentWorldTick(Zombie base, ServerLevel world, LivingEntity target, int ageTicks)
    {
        EntityAvatarClass self = (EntityAvatarClass) base;
        AvatarRessurectClass.transcenMarkTicked(self);
        TranscenHiddenEntities.transcenRefresh(self);
        int nativeHp = nativecore_TranscenNative.read(self);
        if (nativeHp <= 0)
        {
            net.minecraft.lessiertranscen.NetworkPackets.transcenForm(self, 0, 0);
            self.transcenBoss.removeAllPlayers();
            TranscenAuthority.release(self.getUUID(), false);
            AvatarEntityDefenseClass.transcenRelease(self);
            return;
        }
        EventDivinePossessionProcessClass.transcenPublish(self.transcenManifestation, self);
        EventDivinePossessionProcessClass.transcenTick(self.transcenManifestation, self);
        TranscenAuthority.AvatarState state = TranscenAuthority.getServerState(self.getUUID());
        if (state != null)
        {
            state.phase = self.transcenManifestation.transcenPhase;
            state.health = nativeHp;
        }
        if (TRANSCEN_FORM != null)
        {
            self.entityData.set(TRANSCEN_FORM, self.transcenManifestation.transcenPhase);
        }
        self.transcenBoss.setProgress(nativeHp / 300F);
        if (ageTicks % 20 == 0)
        {
            self.transcenBoss.setVisible(true);
            self.transcenBoss.setName(self.getName());
            self.transcenBoss.setColor(BossEvent.BossBarColor.RED);
            self.transcenBoss.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
            net.minecraft.lessiertranscen.NetworkPackets.transcenHealth(self, nativeHp);
            for (ServerPlayer player : world.players())
            {
                self.transcenBoss.addPlayer(player);
                net.minecraft.lessiertranscen.NetworkPackets.transcenBoss(self, self.transcenBoss, player, true);
            }
        }
        if (self.transcenManifestation.transcenPhase == 0)
        {
            AvatarAIClass.tick(self, target, ageTicks);
            AvatarSkillsClass.transcenTick(self.transcenRain, self, target);
        }
        if (self.transcenSentYaw != self.getYRot() || self.transcenSentPitch != self.getXRot()
                || self.transcenSentHead != self.getYHeadRot() || self.transcenSentBody != self.yBodyRot)
                {
            self.transcenSentYaw = self.getYRot();
            self.transcenSentPitch = self.getXRot();
            self.transcenSentHead = self.getYHeadRot();
            self.transcenSentBody = self.yBodyRot;
            net.minecraft.lessiertranscen.NetworkPackets.transcenOrientation(self);
        }
    }

    @Override
    public final void startSeenByPlayer(ServerPlayer player)
    {
        super.startSeenByPlayer(player);
        int hp = nativecore_TranscenNative.read(this);
        net.minecraft.lessiertranscen.NetworkPackets.transcenHealth(this, player, hp);
        net.minecraft.lessiertranscen.NetworkPackets.transcenBoss(
                this, transcenBoss, player, hp > 0 && !nativecore_TranscenNative.isDismissed(this));
        net.minecraft.lessiertranscen.NetworkPackets.transcenOrientation(this, player);
        transcenBoss.addPlayer(player);
        EventDivinePossessionProcessClass.transcenSend(transcenManifestation, this);
    }

    @Override
    public final void stopSeenByPlayer(ServerPlayer player)
    {
        if (!nativecore_TranscenNative.isDismissed(this) && nativecore_TranscenNative.read(this) > 0 && player.level() == level() && distanceToSqr(player) <= 2048D * 2048)
        {
            return;
        }
        net.minecraft.lessiertranscen.NetworkPackets.transcenBoss(this, transcenBoss, player, false);
        super.stopSeenByPlayer(player);
        transcenBoss.removePlayer(player);
    }

    @Override
    public final void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        EventDivinePossessionProcessClass.transcenSave(transcenManifestation, tag);
        java.util.UUID uuid = getUUID();
        tag.putByteArray("TranscenNativeHealth",
                nativecore_TranscenNative.save(this, uuid.getMostSignificantBits(), uuid.getLeastSignificantBits()));
        tag.remove("TranscenTrueHealth");
        tag.putLong("TranscenClearEpoch", transcenEpoch);
    }

    @Override
    public final void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        boolean alreadyLive = nativecore_TranscenNative.activated(this);
        if (!alreadyLive)
        {
            EventDivinePossessionProcessClass.transcenLoad(transcenManifestation, tag);
            if (TRANSCEN_FORM != null)
            {
                entityData.set(TRANSCEN_FORM, transcenManifestation.transcenPhase);
            }
            if (tag.contains("TranscenNativeHealth") && !level().isClientSide)
            {
                try
                {
                    java.util.UUID uuid = getUUID();
                    if (!nativecore_TranscenNative.restore(this, tag.getByteArray("TranscenNativeHealth"),
                            uuid.getMostSignificantBits(), uuid.getLeastSignificantBits()))
                    {
                        throw new IllegalStateException("Native health restore rejected");
                    }
                } catch (Throwable failure)
                {
                    nativecore_AvatarDefense1.transcenFatal("restore avatar native health uuid=" + getUUID(), failure);
                }
            }
        }
        int health = nativecore_TranscenNative.read(this);
        AvatarAbsoluteDamageClass.set(this, health);
        if (TRANSCEN_SNAPSHOT != null)
        {
            entityData.set(TRANSCEN_SNAPSHOT, health);
        }
        setNoGravity(true);
        noPhysics = true;
        setBaby(false);
        if (!alreadyLive && level() instanceof ServerLevel
                && tag.contains("TranscenClearEpoch")
                && tag.getLong("TranscenClearEpoch") < AvatarKillselfClass.transcenCurrent((ServerLevel) level()))
                {
            TranscenHiddenEntities.transcenDismiss(this);
        }
    }
}
