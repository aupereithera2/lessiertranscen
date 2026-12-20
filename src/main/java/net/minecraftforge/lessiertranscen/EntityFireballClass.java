package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Pure JVM hidden fireball entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class EntityFireballClass extends LargeFireball implements IEntityAdditionalSpawnData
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

    { TranscenHiddenEntities.register(this, TranscenHiddenEntities.Kind.FIREBALL); }

    private static final MethodHandle SUPER_SET_REMOVED = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setRemoved", "m_142467_", net.minecraft.world.entity.Entity.RemovalReason.class);
    private static final MethodHandle SUPER_SET_POS = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setPos", "m_6034_", double.class, double.class, double.class);
    private static final MethodHandle SUPER_SET_DELTA_MOVEMENT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setDeltaMovement", "m_20256_", net.minecraft.world.phys.Vec3.class);

    private Vec3 transcenVelocity = Vec3.ZERO, transcenOrigin = Vec3.ZERO;
    private boolean transcenLocked, transcenPositioning;
    private volatile boolean transcenSpent;
    private int transcenAge;

    private EntityFireballClass(EntityType<? extends LargeFireball> type, Level level)
    {
        super(type, level);
        verifyLiveSlot();
        explosionPower = 15;
    }

    private static final boolean transcenSpent(LargeFireball base)
    {
        EntityFireballClass self = (EntityFireballClass) base;
        return self.transcenSpent || self.transcenAge > 200;
    }

    private static final void transcenDiscard(LargeFireball base) throws Throwable
    {
        EntityFireballClass self = (EntityFireballClass) base;
        self.transcenSpent = true;
        SUPER_SET_REMOVED.invokeExact(base, RemovalReason.DISCARDED);
    }

    private static final void transcenLaunch(LargeFireball base, Vec3 origin, Vec3 direction) throws Throwable
    {
        EntityFireballClass self = (EntityFireballClass) base;
        self.transcenOrigin = origin;
        self.transcenVelocity = direction.normalize().scale(3.8);
        self.transcenLocked = true;
        self.xPower = self.yPower = self.zPower = 0;
        self.transcenPositioning = true;
        try
        {
            SUPER_SET_POS.invokeExact(base, origin.x, origin.y, origin.z);
        } finally
        {
            self.transcenPositioning = false;
        }
        SUPER_SET_DELTA_MOVEMENT.invokeExact(base, self.transcenVelocity);
    }

    @Override
    public final Vec3 getDeltaMovement()
    {
        return transcenLocked ? transcenVelocity : super.getDeltaMovement();
    }

    @Override
    public final void setDeltaMovement(Vec3 value)
    {
        if (!transcenLocked)
        {
            super.setDeltaMovement(value);
        }
    }

    @Override
    public final void setDeltaMovement(double x, double y, double z)
    {
        if (!transcenLocked)
        {
            super.setDeltaMovement(x, y, z);
        }
    }

    @Override
    public final void setPos(double x, double y, double z)
    {
        if (!transcenLocked || transcenPositioning)
        {
            super.setPos(x, y, z);
        }
    }

    @Override
    public final void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport)
    {
        if (!transcenLocked)
        {
            super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
        }
    }

    @Override
    public final float getYRot()
    {
        return transcenLocked ? (float) Math.toDegrees(Math.atan2(transcenVelocity.x, transcenVelocity.z)) : super.getYRot();
    }

    @Override
    public final float getXRot()
    {
        return transcenLocked ? (float) Math.toDegrees(Math.atan2(transcenVelocity.y, transcenVelocity.horizontalDistance())) : super.getXRot();
    }

    @Override
    protected final float getInertia()
    {
        return 1F;
    }

    @Override
    public final boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount)
    {
        return false;
    }

    @Override
    public final void tick()
    {
        if (!transcenLocked)
        {
            super.tick();
            return;
        }
        transcenPositioning = true;
        try
        {
            Vec3 start = transcenOrigin.add(transcenVelocity.scale(transcenAge));
            super.setPos(start.x, start.y, start.z);
            xPower = yPower = zPower = 0;
            super.setDeltaMovement(transcenVelocity);
            super.tick();
            transcenAge++;
            if (!level().isClientSide && transcenAge > 200)
            {
                transcenSpent = true;
                super.setRemoved(RemovalReason.DISCARDED);
            }
        } finally
        {
            transcenPositioning = false;
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        if (transcenSpent || transcenAge > 200 || level().isClientSide)
        {
            super.setRemoved(reason);
        }
    }

    @Override
    public final void writeSpawnData(net.minecraft.network.FriendlyByteBuf out)
    {
        out.writeDouble(transcenOrigin.x);
        out.writeDouble(transcenOrigin.y);
        out.writeDouble(transcenOrigin.z);
        out.writeDouble(transcenVelocity.x);
        out.writeDouble(transcenVelocity.y);
        out.writeDouble(transcenVelocity.z);
        out.writeVarInt(transcenAge);
    }

    @Override
    public final void readSpawnData(net.minecraft.network.FriendlyByteBuf in)
    {
        try
        {
            Vec3 origin = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
            Vec3 velocity = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
            int age = in.readVarInt();
            TranscenHiddenEntities.transcenLaunch(this, origin, velocity);
            transcenAge = age;
        } catch (Throwable failure)
        {
            boot_TranscenLog.log("FIREBALL_CLIENT_SPAWN_FAIL", "id=" + getId(), failure);
            throw failure;
        }
    }

    @Override
    public final void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("TranscenLocked", transcenLocked);
        tag.putInt("TranscenAge", transcenAge);
        tag.putDouble("TranscenOriginX", transcenOrigin.x);
        tag.putDouble("TranscenOriginY", transcenOrigin.y);
        tag.putDouble("TranscenOriginZ", transcenOrigin.z);
        tag.putDouble("TranscenVelocityX", transcenVelocity.x);
        tag.putDouble("TranscenVelocityY", transcenVelocity.y);
        tag.putDouble("TranscenVelocityZ", transcenVelocity.z);
    }

    @Override
    public final void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        if (tag.getBoolean("TranscenLocked"))
        {
            TranscenHiddenEntities.transcenLaunch(this,
                    new Vec3(tag.getDouble("TranscenOriginX"), tag.getDouble("TranscenOriginY"), tag.getDouble("TranscenOriginZ")),
                    new Vec3(tag.getDouble("TranscenVelocityX"), tag.getDouble("TranscenVelocityY"), tag.getDouble("TranscenVelocityZ")));
            transcenAge = tag.getInt("TranscenAge");
        }
    }

    @Override
    protected final boolean canHitEntity(Entity entity)
    {
        return !(TranscenHiddenEntities.isAvatar(entity))
                && !(TranscenHiddenEntities.isFireball(entity))
                && super.canHitEntity(entity);
    }

    @Override
    protected final void onHit(HitResult hit)
    {
        java.util.List<LivingEntity> impacted = java.util.List.of();
        if (!level().isClientSide)
        {
            LivingEntity direct = null;
            if (hit instanceof EntityHitResult)
            {
                Entity hitEntity = ((EntityHitResult) hit).getEntity();
                if (hitEntity instanceof LivingEntity)
                {
                    direct = (LivingEntity) hitEntity;
                }
            }
            impacted = level().getEntitiesOfClass(LivingEntity.class, new AABB(hit.getLocation(), hit.getLocation()).inflate(30));
            for (LivingEntity victim : impacted)
            {
                if (TranscenHiddenEntities.isAvatar(victim))
                {
                    continue;
                }
                double distance = victim.position().distanceTo(hit.getLocation());
                float damage = victim == direct
                        ? AvatarAbsoluteDamageClass.direct(AvatarAbsoluteDamageClass.currentHealth(victim))
                        : AvatarAbsoluteDamageClass.splash(distance, AvatarAbsoluteDamageClass.currentHealth(victim));
                if (damage > 0)
                {
                    victim.invulnerableTime = 0;
                    AvatarAbsoluteDamageClass.apply(victim, AvatarAbsoluteDamageClass.source(level(), this, getOwner()), damage);
                    victim.invulnerableTime = 0;
                }
            }
        }
        transcenSpent = true;
        java.util.List<net.minecraft.world.entity.player.Player> shielded = java.util.List.of();
        java.util.List<Vec3> shieldedVel = java.util.List.of();
        if (!level().isClientSide)
        {
            java.util.List<? extends net.minecraft.world.entity.player.Player> players = level().players();
            if (!players.isEmpty())
            {
                shielded = new java.util.ArrayList<net.minecraft.world.entity.player.Player>(players.size());
                shieldedVel = new java.util.ArrayList<Vec3>(players.size());
                for (int index = 0, count = players.size(); index < count; index++)
                {
                    net.minecraft.world.entity.player.Player player = players.get(index);
                    if (!player.isInvulnerable() && AvatarAbsoluteDamageClass.transcenIgnored(player))
                    {
                        player.setInvulnerable(true);
                        shielded.add(player);
                        shieldedVel.add(player.getDeltaMovement());
                    }
                }
            }
        }
        try
        {
            super.onHit(hit);
        } finally
        {
            for (int index = 0, count = shielded.size(); index < count; index++)
            {
                net.minecraft.world.entity.player.Player player = shielded.get(index);
                player.setInvulnerable(false);
                player.setDeltaMovement(shieldedVel.get(index));
                player.hurtMarked = false;
            }
        }
        for (LivingEntity victim : impacted)
        {
            if (!(TranscenHiddenEntities.isAvatar(victim))
                    && !AvatarAbsoluteDamageClass.transcenIgnored(victim)
                    && (victim.getHealth() <= 0 || AvatarAbsoluteDamageClass.currentHealth(victim) <= 0))
                    {
                AvatarAbsoluteDamageClass.transcenExecute(victim, getOwner() instanceof LivingEntity ? (LivingEntity) getOwner() : null);
            }
            AvatarAbsoluteKillClass.update(victim);
        }
        if (!level().isClientSide)
        {
            super.setRemoved(RemovalReason.DISCARDED);
        }
    }

    @Override
    public final float getBlockExplosionResistance(
            net.minecraft.world.level.Explosion explosion,
            net.minecraft.world.level.BlockGetter level,
            net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.material.FluidState fluid,
            float resistance)
            {
        if (state.is(net.minecraft.world.level.block.Blocks.BEDROCK) && pos.getY() >= -64 && pos.getY() <= -61)
        {
            return resistance;
        }
        if (state.getBlock() == net.minecraftforge.lessiertranscen.EternalIceBlock.INSTANCE)
        {
            return resistance;
        }
        return 0.0F;
    }

    @Override
    public final Packet<ClientGamePacketListener> getAddEntityPacket()
    {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
