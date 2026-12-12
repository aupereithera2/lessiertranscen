package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.*;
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
public final class EntityAvatarClass extends Zombie implements TranscenAvatarContract
{
    private static volatile EntityDataAccessor<Integer> TRANSCEN_SNAPSHOT;
    private static volatile EntityDataAccessor<Integer> TRANSCEN_FORM;

    @SuppressWarnings("unchecked")
    public static final synchronized void transcenBindClass(Class<?> self)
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

    private boolean transcenMovement;
    private long transcenEpoch;
    private boolean transcenRotation;
    private boolean transcenHurtVisual;
    private float transcenSentYaw = Float.NaN, transcenSentPitch, transcenSentHead, transcenSentBody;

    public EntityAvatarClass(EntityType<? extends Zombie> type, Level level)
    {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        noPhysics = true;
        try
        {
            TranscenNative.create(this, level.isClientSide);
            AvatarDefense1.transcenEntity(this, "NATIVE_CREATED");
        } catch (Throwable failure)
        {
            AvatarDefense1.transcenFatal("create avatar native health", failure);
        }
        lookControl = new EntityAvatarClassDealingHiddenthingClass(this, this);
        if (level instanceof ServerLevel)
        {
            transcenEpoch = AvatarKillselfClass.transcenCurrent((ServerLevel) level);
        }
        super.setHealth(300);
        setBaby(false);
        getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        AvatarEntityDefenseClass.transcenEnroll(this);
        if (level.isClientSide)
        {
            TranscenAuthority.enrollClientShell(this);
        }
    }

    @Override
    public final void transcenLagManifest()
    {
        EventDivinePossessionProcessClass.transcenImmediate(transcenManifestation, this, "tps_below_5_for_30_seconds");
    }

    @Override
    public final boolean transcenManifested()
    {
        if (level().isClientSide)
        {
            return net.minecraft.lessiertranscen.client.ClientDefenseAvatar.isClientManifested(getUUID());
        }
        return transcenManifestation.transcenPhase == 3;
    }

    @Override
    public final boolean transcenRotationAllowed()
    {
        return !TranscenNative.isAnchored(this) || transcenRotation || TranscenNative.isDismissed(this);
    }

    @Override
    public final void transcenSetRotationWindow(boolean open)
    {
        transcenRotation = open;
    }

    @Override
    public final boolean transcenHurtVisualAllowed()
    {
        return transcenHurtVisual || TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0;
    }

    @Override
    public final void transcenOrientation(float yaw, float pitch, float head, float body)
    {
        transcenRotation = true;
        try
        {
            super.setYRot(yaw);
            super.setXRot(pitch);
            super.setYHeadRot(head);
            super.setYBodyRot(body);
        } finally
        {
            transcenRotation = false;
        }
    }

    @Override
    public final void transcenFace(Vec3 movement)
    {
        if (movement.horizontalDistanceSqr() <= 0.001)
        {
            return;
        }
        transcenRotation = true;
        try
        {
            super.setYRot((float) (net.minecraft.util.Mth.atan2(-movement.x, movement.z) * net.minecraft.util.Mth.RAD_TO_DEG));
            super.setYBodyRot(getYRot());
        } finally
        {
            transcenRotation = false;
        }
    }

    @Override
    public final void transcenLook(LivingEntity target)
    {
        transcenRotation = true;
        try
        {
            lookControl.setLookAt(target, 35, 35);
        } finally
        {
            transcenRotation = false;
        }
    }

    @Override
    public final void transcenLook(Vec3 point)
    {
        transcenRotation = true;
        try
        {
            lookControl.setLookAt(point.x, point.y, point.z);
        } finally
        {
            transcenRotation = false;
        }
    }

    @Override
    public final boolean transcenPositionAllowed()
    {
        return !TranscenNative.isAnchored(this) || transcenMovement || TranscenNative.isDismissed(this);
    }

    @Override
    public final void transcenDismiss()
    {
        if (!TranscenNative.isOwnCaller())
        {
            return;
        }
        AvatarDefense1.transcenEntity(this, "DISMISS_REQUEST");
        if (!level().isClientSide)
        {
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenForm(this, 0, 0);
            EventDivinePossesionLauncherClass.transcenForget(getUUID());
        }
        TranscenNative.dismiss(this);
        TranscenAuthority.release(getUUID(), level().isClientSide);
        AvatarEntityDefenseClass.transcenRelease(this);
        AvatarRessurectClass.transcenForget(this);
        AvatarBossRegestryClass.transcenForget(getUUID());
        if (!level().isClientSide)
        {
            for (ServerPlayer player : java.util.List.copyOf(transcenBoss.getPlayers()))
            {
                net.minecraft.lessiertranscen.network.NetworkPackets.transcenBoss(this, transcenBoss, player, false);
            }
        }
        transcenBoss.removeAllPlayers();
        if (!level().isClientSide)
        {
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenDismiss(this);
        }
        AvatarKillselfClass.transcenHardDetachOwn(this);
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
        if (!TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0 && !transcenHurtVisual)
        {
            return;
        }
        super.animateHurt(yaw);
    }

    @Override
    public final void handleEntityEvent(byte id)
    {
        if (!TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0)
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

    @Override
    public final void transcenSanitizeClient()
    {
        if (TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0)
        {
            return;
        }
        try
        { revive(); } catch (Throwable ignored)
        {}
        try
        { reviveCaps(); } catch (Throwable ignored)
        {}
        removalReason = null;
        isAddedToWorld = true;
        canUpdate = true;
        deathTime = 0;
        dead = false;
        hurtTime = 0;
        hurtDuration = 0;
        hurtMarked = false;
        fallDistance = 0;
        setInvisible(false);
        setInvulnerable(true);
        super.setNoAi(false);
        super.clearFire();
    }

    @Override
    public final void transcenRefresh()
    {
        if (TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0)
        {
            return;
        }
        try
        { revive(); } catch (Throwable ignored)
        {}
        try
        { reviveCaps(); } catch (Throwable ignored)
        {}
        removalReason = null;
        isAddedToWorld = true;
        canUpdate = true;
        super.setHealth(TranscenNative.read(this));
        getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        deathTime = 0;
        dead = false;
        invulnerableTime = 20;
        hurtTime = 0;
        hurtDuration = 0;
        hurtMarked = false;
        fallDistance = 0;
        setInvulnerable(true);
        setInvisible(false);
        super.setNoAi(false);
        removeAllEffects();
        super.clearFire();
        entityData.set(LivingEntity.DATA_EFFECT_COLOR_ID, 0);
    }

    @Override
    public final void die(DamageSource source)
    {
        if (TranscenNative.read(this) <= 0)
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
        if (!TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0)
        {
            return Pose.STANDING;
        }
        return super.getPose();
    }

    @Override
    public final void setXRot(float value)
    {
        if (transcenRotationAllowed())
        {
            super.setXRot(value);
        }
    }

    @Override
    public final void setYRot(float value)
    {
        if (transcenRotationAllowed())
        {
            super.setYRot(value);
        }
    }

    @Override
    public final void setYHeadRot(float value)
    {
        if (transcenRotationAllowed())
        {
            super.setYHeadRot(value);
        }
    }

    @Override
    public final void setYBodyRot(float value)
    {
        if (transcenRotationAllowed())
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
        if (!TranscenNative.isAnchored(this) || transcenMovement)
        {
            super.setPos(x, y, z);
        } else if (x != getX() || y != getY() || z != getZ())
        {
            AvatarDefense1.transcenAttempt(this, "setPos", new Vec3(x, y, z));
        }
    }

    @Override
    public final void setPosRaw(double x, double y, double z)
    {
        if (transcenPositionAllowed())
        {
            super.setPosRaw(x, y, z);
        } else if (x != getX() || y != getY() || z != getZ())
        {
            AvatarDefense1.transcenAttempt(this, "setPosRaw", new Vec3(x, y, z));
        }
    }

    @Override
    public final void transcenRelocate(double x, double y, double z)
    {
        transcenMovement = true;
        try
        {
            xo = getX();
            yo = getY();
            zo = getZ();
            super.setPos(x, y, z);
        } finally
        {
            transcenMovement = false;
        }
    }

    @Override
    public final void transcenAdvance(Vec3 movement)
    {
        transcenMovement = true;
        try
        {
            super.move(MoverType.SELF, movement);
        } finally
        {
            transcenMovement = false;
        }
    }

    @Override
    public final void onAddedToWorld()
    {
        if (TranscenNative.isDismissed(this))
        {
            super.remove(RemovalReason.DISCARDED);
            return;
        }
        if (level() instanceof ServerLevel)
        {
            ServerLevel serverLevel = (ServerLevel) level();
            if (serverLevel.getServer() == null || !serverLevel.getServer().isRunning())
            {
                super.onAddedToWorld();
                return;
            }
        }
        String transcenStage = "ADD_BEGIN";
        try
        {
            AvatarDefense1.transcenEntity(this, transcenStage);
            transcenStage = "WAIT_GUARDS";
            TranscenPatch.transcenAwait();
            AvatarDefense1.transcenEntity(this, "GUARDS_READY");
            transcenStage = "VANILLA_ADD";
            super.onAddedToWorld();
            AvatarEntityDefenseClass.transcenEnroll(this);
            if (!level().isClientSide)
            {
                EventDivinePossessionProcessClass.transcenPublish(transcenManifestation, this);
            }
            transcenStage = "INITIAL_POSITION";
            net.minecraft.world.entity.player.Player transcenPlayer = level().getNearestPlayer(this, -1D);
            if (!transcenManifested() && transcenPlayer != null)
            {
                if (!(level() instanceof ServerLevel) || ((ServerLevel) level()).hasChunk(transcenPlayer.blockPosition().getX() >> 4, transcenPlayer.blockPosition().getZ() >> 4))
                {
                    transcenRelocate(transcenPlayer.getX(), transcenPlayer.getY(), transcenPlayer.getZ());
                }
            }
            if (!transcenManifested() && level() instanceof ServerLevel && getTarget() == null)
            {
                ServerLevel serverLevel = (ServerLevel) level();
                if (serverLevel.hasChunk(getBlockX() >> 4, getBlockZ() >> 4))
                {
                    double floor = serverLevel.getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            getBlockX(), getBlockZ()) + 10D;
                    if (getY() < floor)
                    {
                        transcenRelocate(getX(), floor, getZ());
                    }
                }
            }
            TranscenNative.anchor(this, level());
            if (level().isClientSide)
            {
                TranscenAuthority.enrollClientShell(this);
            } else
            {
                TranscenAuthority.enrollServer(this);
                TranscenAuthority.forceServerPos(getUUID(), getX(), getY(), getZ());
            }
            AvatarDefense1.transcenEntity(this, "POSITION_LOCKED");
            transcenStage = "QUERY_BIND";
            AvatarEntityGetterClass.transcenBind(level(), level().getEntities());
            transcenStage = "ANCHOR_CAPTURE";
            AvatarRessurectClass.transcenCapture(this);
            AvatarDefense1.transcenEntity(this, "ANCHOR_CAPTURED");
            transcenStage = "NATIVE_ACTIVATE";
            TranscenNative.activate(this);
            if (!TranscenNative.activated(this) || (TranscenNative.read(this) > 0 && !TranscenHolderProtect.transcenProtected(this)))
            {
                throw new IllegalStateException("Avatar mandatory defense registration incomplete");
            }
            AvatarDefense1.transcenEntity(this, "ADD_COMPLETE");
        } catch (Throwable failure)
        {
            AvatarDefense1.transcenFatal(
                    "avatar onAddedToWorld stage=" + transcenStage + " uuid=" + getUUID() + " client=" + level().isClientSide,
                    failure);
        }
    }

    @Override
    public final void onRemovedFromWorld()
    {
        AvatarDefense1.transcenAttempt(this, "onRemovedFromWorld", null);
        if (!TranscenHolderProtect.transcenProtected(this))
        {
            super.onRemovedFromWorld();
        }
    }

    @Override
    public final void invalidateCaps()
    {
        AvatarDefense1.transcenAttempt(this, "invalidateCaps", null);
        if (!TranscenHolderProtect.transcenProtected(this))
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
        return transcenManifested() ? TranscenMod.manifestationName() : TranscenMod.avatarName();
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
        return TranscenNative.read(this);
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
        AvatarDefense1.transcenAttempt(this, "hurt",
                "amount=" + amount + " source=" + source
                        + " attacker=" + (source.getEntity() == null ? null : source.getEntity().getUUID()));
        if (level().isClientSide
                || source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                || AvatarAbsoluteDamageClass.transcenOwnImpact(this, source)
                || TranscenNative.read(this) <= 0
                || !(amount > 0))
                {
            return false;
        }
        float settled = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(
                amount, getArmorValue(), (float) getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        if (!(settled >= 1) || !TranscenNative.consume(this, settled))
        {
            return false;
        }
        float health = TranscenNative.read(this);
        if (health <= 0)
        {
            EventDivinePossesionLauncherClass.transcenForget(getUUID());
        }
        AvatarAbsoluteDamageClass.set(this, health);
        if (TRANSCEN_SNAPSHOT != null)
        {
            entityData.set(TRANSCEN_SNAPSHOT, (int) health);
        }
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenHealth(this, (int) health);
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
                net.minecraft.lessiertranscen.network.NetworkPackets.transcenBoss(this, transcenBoss, player, false);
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
        return !TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0;
    }

    @Override
    public final boolean isDeadOrDying()
    {
        return TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0;
    }

    @Override
    public final void kill()
    {
        AvatarDefense1.transcenAttempt(this, "kill", null);
        if (TranscenNative.read(this) <= 0)
        {
            super.kill();
        }
    }

    @Override
    public final void remove(RemovalReason reason)
    {
        AvatarDefense1.transcenAttempt(this, "remove", reason);
        if (TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0)
        {
            super.remove(reason);
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        AvatarDefense1.transcenAttempt(this, "setRemoved", reason);
        if (TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0)
        {
            super.setRemoved(reason);
        }
    }

    @Override
    public final boolean isRemoved()
    {
        return (TranscenNative.isDismissed(this) || TranscenNative.read(this) <= 0) && super.isRemoved();
    }

    @Override
    public final RemovalReason getRemovalReason()
    {
        return !TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0 ? null : super.getRemovalReason();
    }

    @Override
    protected final void tickDeath()
    {
        if (TranscenNative.read(this) <= 0)
        {
            super.tickDeath();
        }
    }

    @Override
    public final void travel(Vec3 input)
    {
        if (net.minecraft.lessiertranscen.block.EternalIceBlock.isFrozen(this))
        {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (transcenManifested())
        {
            setDeltaMovement(Vec3.ZERO);
        } else if (isEffectiveAi())
        {
            transcenAdvance(getDeltaMovement());
        } else
        {
            super.travel(input);
        }
        calculateEntityAnimation(false);
    }

    @Override
    public final void tick()
    {
        transcenDriveTick();
    }

    @Override
    public final void transcenDriveTick()
    {
        AvatarRessurectClass.transcenMarkTicked(this);
        canUpdate = true;
        noPhysics = true;
        setNoGravity(true);
        transcenRefresh();
        int nativeHp = TranscenNative.read(this);
        if (nativeHp <= 0)
        {
            TranscenAuthority.release(getUUID(), level().isClientSide);
            AvatarEntityDefenseClass.transcenRelease(this);
            super.tick();
            if (!level().isClientSide)
            {
                net.minecraft.lessiertranscen.network.NetworkPackets.transcenForm(this, 0, 0);
                transcenBoss.removeAllPlayers();
            }
            return;
        }
        if (level().isClientSide)
        {
            TranscenAuthority.enrollClientShell(this);
            TranscenAuthority.AvatarState state = TranscenAuthority.getClientState(getUUID());
            if (state != null)
            {
                transcenRelocate(state.x, state.y, state.z);
                transcenOrientation(state.yaw, state.pitch, state.headYaw, state.bodyYaw);
            }
            transcenSanitizeClient();
        } else if (TranscenNative.activated(this))
        {
            TranscenAuthority.enrollServer(this);
        }
    }

    @Override
    public final void transcenIndependentWorldTick(ServerLevel world, LivingEntity target, int ageTicks)
    {
        AvatarRessurectClass.transcenMarkTicked(this);
        transcenRefresh();
        int nativeHp = TranscenNative.read(this);
        if (nativeHp <= 0)
        {
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenForm(this, 0, 0);
            transcenBoss.removeAllPlayers();
            TranscenAuthority.release(getUUID(), false);
            AvatarEntityDefenseClass.transcenRelease(this);
            return;
        }
        EventDivinePossessionProcessClass.transcenPublish(transcenManifestation, this);
        EventDivinePossessionProcessClass.transcenTick(transcenManifestation, this);
        TranscenAuthority.AvatarState state = TranscenAuthority.getServerState(getUUID());
        if (state != null)
        {
            state.phase = transcenManifestation.transcenPhase;
            state.health = nativeHp;
        }
        if (TRANSCEN_FORM != null)
        {
            entityData.set(TRANSCEN_FORM, transcenManifestation.transcenPhase);
        }
        transcenBoss.setProgress(nativeHp / 300F);
        if (ageTicks % 20 == 0)
        {
            transcenBoss.setVisible(true);
            transcenBoss.setName(getName());
            transcenBoss.setColor(BossEvent.BossBarColor.RED);
            transcenBoss.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenHealth(this, nativeHp);
            for (ServerPlayer player : world.players())
            {
                transcenBoss.addPlayer(player);
                net.minecraft.lessiertranscen.network.NetworkPackets.transcenBoss(this, transcenBoss, player, true);
            }
        }
        if (transcenManifestation.transcenPhase < 2)
        {
            AvatarAIClass.tick(this, target, ageTicks);
            AvatarSkillsClass.transcenTick(transcenRain, this, target);
        }
        if (transcenSentYaw != getYRot() || transcenSentPitch != getXRot()
                || transcenSentHead != getYHeadRot() || transcenSentBody != yBodyRot)
                {
            transcenSentYaw = getYRot();
            transcenSentPitch = getXRot();
            transcenSentHead = getYHeadRot();
            transcenSentBody = yBodyRot;
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenOrientation(this);
        }
    }

    @Override
    public final void startSeenByPlayer(ServerPlayer player)
    {
        super.startSeenByPlayer(player);
        int hp = TranscenNative.read(this);
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenHealth(this, player, hp);
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenBoss(
                this, transcenBoss, player, hp > 0 && !TranscenNative.isDismissed(this));
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenOrientation(this, player);
        transcenBoss.addPlayer(player);
        EventDivinePossessionProcessClass.transcenSend(transcenManifestation, this);
    }

    @Override
    public final void stopSeenByPlayer(ServerPlayer player)
    {
        if (!TranscenNative.isDismissed(this) && TranscenNative.read(this) > 0 && player.level() == level() && distanceToSqr(player) <= 2048D * 2048)
        {
            return;
        }
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenBoss(this, transcenBoss, player, false);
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
                TranscenNative.save(this, uuid.getMostSignificantBits(), uuid.getLeastSignificantBits()));
        tag.remove("TranscenTrueHealth");
        tag.putLong("TranscenClearEpoch", transcenEpoch);
    }

    @Override
    public final void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        boolean alreadyLive = TranscenNative.activated(this);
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
                    if (!TranscenNative.restore(this, tag.getByteArray("TranscenNativeHealth"),
                            uuid.getMostSignificantBits(), uuid.getLeastSignificantBits()))
                            {
                        throw new IllegalStateException("Native health restore rejected");
                    }
                } catch (Throwable failure)
                {
                    AvatarDefense1.transcenFatal("restore avatar native health uuid=" + getUUID(), failure);
                }
            }
        }
        int health = TranscenNative.read(this);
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
            transcenDismiss();
        }
    }
}
