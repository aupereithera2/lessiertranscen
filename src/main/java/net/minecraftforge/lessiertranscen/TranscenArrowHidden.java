package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Pure JVM hidden arrow entity defined via JNA {@code JVM_LookupDefineClass}; zero lambdas. */
public final class TranscenArrowHidden extends AbstractArrow implements IEntityAdditionalSpawnData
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

    { TranscenHiddenEntities.register(this, TranscenHiddenEntities.Kind.ARROW); }

    private static final MethodHandle SUPER_SET_POS = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setPos", "m_146884_", net.minecraft.world.phys.Vec3.class);
    private static final MethodHandle SUPER_SET_DELTA_MOVEMENT = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setDeltaMovement", "m_20256_", net.minecraft.world.phys.Vec3.class);
    private static final MethodHandle SUPER_SET_REMOVED = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setRemoved", "m_142467_", net.minecraft.world.entity.Entity.RemovalReason.class);

    private Vec3 transcenOrigin = Vec3.ZERO;
    private Vec3 transcenVelocity = Vec3.ZERO;
    private int transcenAge;
    private boolean transcenLocked, transcenPositioning, transcenGone;
    private final Set<UUID> transcenHits = new HashSet<>();

    private TranscenArrowHidden(EntityType<? extends AbstractArrow> type, Level level)
    {
        super(type, level);
        verifyLiveSlot();
        noPhysics = true;
        setNoGravity(true);
        pickup = Pickup.DISALLOWED;
    }

    private static final void transcenLaunch(AbstractArrow base, Vec3 position, Vec3 velocity) throws Throwable
    {
        TranscenArrowHidden self = (TranscenArrowHidden) base;
        self.transcenOrigin = position;
        self.transcenVelocity = velocity;
        self.transcenLocked = true;
        self.transcenPositioning = true;
        try
        {
            SUPER_SET_POS.invokeExact(base, position);
        } finally
        {
            self.transcenPositioning = false;
        }
        SUPER_SET_DELTA_MOVEMENT.invokeExact(base, velocity);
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

    private static final Vec3 transcenDirection(AbstractArrow base)
    {
        TranscenArrowHidden self = (TranscenArrowHidden) base;
        return self.transcenVelocity;
    }

    private static final int transcenLifetime(AbstractArrow base)
    {
        TranscenArrowHidden self = (TranscenArrowHidden) base;
        return self.transcenAge;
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
    public final void setDeltaMovement(Vec3 velocity)
    {
        if (!transcenLocked)
        {
            super.setDeltaMovement(velocity);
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
    public final Vec3 getDeltaMovement()
    {
        return transcenLocked ? transcenVelocity : super.getDeltaMovement();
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
    public final boolean hurt(DamageSource source, float amount)
    {
        return false;
    }

    @Override
    public final boolean isPushable()
    {
        return false;
    }

    @Override
    public final boolean isPickable()
    {
        return false;
    }

    @Override
    public final boolean canBeCollidedWith()
    {
        return false;
    }

    @Override
    public final boolean isNoGravity()
    {
        return true;
    }

    @Override
    protected final ItemStack getPickupItem()
    {
        return new ItemStack(Items.ARROW);
    }

    @Override
    public final void remove(RemovalReason reason)
    {}

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        if (transcenGone)
        {
            super.setRemoved(reason);
        }
    }

    @Override
    public final void onAddedToWorld()
    {
        super.onAddedToWorld();
        TranscenArrowLifetime.transcenTrack(this);
    }

    private static final void transcenVanish(AbstractArrow base, boolean network) throws Throwable
    {
        TranscenArrowHidden self = (TranscenArrowHidden) base;
        if (self.transcenGone)
        {
            return;
        }
        self.transcenGone = true;
        TranscenArrowLifetime.transcenForget(self);
        if (network && !self.level().isClientSide)
        {
            NetworkPackets.transcenRemove(self, true);
        }
        SUPER_SET_REMOVED.invokeExact(base, RemovalReason.DISCARDED);
    }

    @Override
    public final void tick()
    {
        if (transcenGone)
        {
            return;
        }
        baseTick();
        noPhysics = true;
        setNoGravity(true);
        Vec3 start = transcenOrigin.add(transcenVelocity.scale(transcenAge));
        Vec3 end = transcenOrigin.add(transcenVelocity.scale(++transcenAge));
        if (!level().isClientSide)
        {
            AABB sweep = new AABB(start, end).inflate(1);
            for (LivingEntity target : level().getEntitiesOfClass(LivingEntity.class, sweep))
            {
                if (TranscenHiddenEntities.isAvatar(target) || AvatarAbsoluteDamageClass.transcenIgnored(target))
                {
                    continue;
                }
                AABB box = target.getBoundingBox().inflate(0.3);
                if ((box.contains(start) || box.clip(start, end).isPresent()) && transcenHits.add(target.getUUID()))
                {
                    AvatarAbsoluteDamageClass.apply(target, AvatarAbsoluteDamageClass.source(level(), this, getOwner()), 100);
                }
            }
        }
        transcenPositioning = true;
        try
        {
            super.setPos(end.x, end.y, end.z);
        } finally
        {
            transcenPositioning = false;
        }
        if (transcenAge >= 20)
        {
            TranscenHiddenEntities.transcenVanish(this, true);
        }
    }

    @Override
    public final void writeSpawnData(FriendlyByteBuf data)
    {
        data.writeDouble(transcenOrigin.x);
        data.writeDouble(transcenOrigin.y);
        data.writeDouble(transcenOrigin.z);
        data.writeDouble(transcenVelocity.x);
        data.writeDouble(transcenVelocity.y);
        data.writeDouble(transcenVelocity.z);
        data.writeVarInt(transcenAge);
    }

    @Override
    public final void readSpawnData(FriendlyByteBuf data)
    {
        Vec3 origin = new Vec3(data.readDouble(), data.readDouble(), data.readDouble());
        Vec3 velocity = new Vec3(data.readDouble(), data.readDouble(), data.readDouble());
        transcenAge = data.readVarInt();
        TranscenHiddenEntities.transcenLaunch(this, origin, velocity);
    }

    @Override
    public final Packet<ClientGamePacketListener> getAddEntityPacket()
    {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
