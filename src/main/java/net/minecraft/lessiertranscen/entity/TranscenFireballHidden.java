package net.minecraft.lessiertranscen.entity;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Pure JVM hidden fireball entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class TranscenFireballHidden extends LargeFireball implements IEntityAdditionalSpawnData, TranscenFireballContract {
    private Vec3 transcenVelocity = Vec3.ZERO, transcenOrigin = Vec3.ZERO;
    private boolean transcenLocked, transcenPositioning;
    private volatile boolean transcenSpent;
    private int transcenAge;

    public TranscenFireballHidden(EntityType<? extends LargeFireball> type, Level level) {
        super(type, level);
        explosionPower = 15;
    }

    @Override
    public final boolean transcenSpent() {
        return transcenSpent || transcenAge > 200;
    }

    @Override
    public final void transcenLaunch(Vec3 origin, Vec3 direction) {
        transcenOrigin = origin;
        transcenVelocity = direction.normalize().scale(3.8);
        transcenLocked = true;
        xPower = yPower = zPower = 0;
        transcenPositioning = true;
        try {
            super.setPos(origin.x, origin.y, origin.z);
        } finally {
            transcenPositioning = false;
        }
        super.setDeltaMovement(transcenVelocity);
    }

    @Override
    public final Vec3 getDeltaMovement() {
        return transcenLocked ? transcenVelocity : super.getDeltaMovement();
    }

    @Override
    public final void setDeltaMovement(Vec3 value) {
        if (!transcenLocked) {
            super.setDeltaMovement(value);
        }
    }

    @Override
    public final void setDeltaMovement(double x, double y, double z) {
        if (!transcenLocked) {
            super.setDeltaMovement(x, y, z);
        }
    }

    @Override
    public final void setPos(double x, double y, double z) {
        if (!transcenLocked || transcenPositioning) {
            super.setPos(x, y, z);
        }
    }

    @Override
    public final void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (!transcenLocked) {
            super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
        }
    }

    @Override
    public final float getYRot() {
        return transcenLocked ? (float) Math.toDegrees(Math.atan2(transcenVelocity.x, transcenVelocity.z)) : super.getYRot();
    }

    @Override
    public final float getXRot() {
        return transcenLocked ? (float) Math.toDegrees(Math.atan2(transcenVelocity.y, transcenVelocity.horizontalDistance())) : super.getXRot();
    }

    @Override
    protected final float getInertia() {
        return 1F;
    }

    @Override
    public final boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public final void tick() {
        if (!transcenLocked) {
            super.tick();
            return;
        }
        transcenPositioning = true;
        try {
            Vec3 start = transcenOrigin.add(transcenVelocity.scale(transcenAge));
            super.setPos(start.x, start.y, start.z);
            xPower = yPower = zPower = 0;
            super.setDeltaMovement(transcenVelocity);
            super.tick();
            transcenAge++;
            if (!level().isClientSide && transcenAge > 200) {
                transcenSpent = true;
                super.setRemoved(RemovalReason.DISCARDED);
            }
        } finally {
            transcenPositioning = false;
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason) {
        if (transcenSpent || transcenAge > 200 || level().isClientSide) {
            super.setRemoved(reason);
        }
    }

    @Override
    public final void writeSpawnData(net.minecraft.network.FriendlyByteBuf out) {
        out.writeDouble(transcenOrigin.x);
        out.writeDouble(transcenOrigin.y);
        out.writeDouble(transcenOrigin.z);
        out.writeDouble(transcenVelocity.x);
        out.writeDouble(transcenVelocity.y);
        out.writeDouble(transcenVelocity.z);
        out.writeVarInt(transcenAge);
    }

    @Override
    public final void readSpawnData(net.minecraft.network.FriendlyByteBuf in) {
        Vec3 origin = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
        Vec3 velocity = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
        int age = in.readVarInt();
        transcenLaunch(origin, velocity);
        transcenAge = age;
    }

    @Override
    public final void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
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
    public final void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.getBoolean("TranscenLocked")) {
            transcenLaunch(
                    new Vec3(tag.getDouble("TranscenOriginX"), tag.getDouble("TranscenOriginY"), tag.getDouble("TranscenOriginZ")),
                    new Vec3(tag.getDouble("TranscenVelocityX"), tag.getDouble("TranscenVelocityY"), tag.getDouble("TranscenVelocityZ")));
            transcenAge = tag.getInt("TranscenAge");
        }
    }

    @Override
    protected final boolean canHitEntity(Entity entity) {
        return !(entity instanceof TranscenAvatarContract)
                && !(entity instanceof TranscenFireballContract)
                && super.canHitEntity(entity);
    }

    @Override
    protected final void onHit(HitResult hit) {
        java.util.List<LivingEntity> impacted = java.util.List.of();
        if (!level().isClientSide) {
            LivingEntity direct = hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity living ? living : null;
            impacted = level().getEntitiesOfClass(LivingEntity.class, new AABB(hit.getLocation(), hit.getLocation()).inflate(30));
            for (LivingEntity victim : impacted) {
                if (victim instanceof TranscenAvatarContract) {
                    continue;
                }
                double d = victim.position().distanceTo(hit.getLocation());
                float damage = victim == direct
                        ? TranscenDamage.direct(TranscenDamage.currentHealth(victim))
                        : TranscenDamage.splash(d, TranscenDamage.currentHealth(victim));
                if (damage > 0) {
                    victim.invulnerableTime = 0;
                    TranscenDamage.apply(victim, TranscenDamage.source(level(), this, getOwner()), damage);
                    victim.invulnerableTime = 0;
                }
            }
        }
        transcenSpent = true;
        java.util.List<net.minecraft.world.entity.player.Player> shielded = java.util.List.of();
        java.util.List<Vec3> shieldedVel = java.util.List.of();
        if (!level().isClientSide) {
            var players = level().players();
            if (!players.isEmpty()) {
                shielded = new java.util.ArrayList<>(players.size());
                shieldedVel = new java.util.ArrayList<>(players.size());
                for (int i = 0, n = players.size(); i < n; i++) {
                    var p = players.get(i);
                    if (!p.isInvulnerable() && TranscenDamage.transcenIgnored(p)) {
                        p.setInvulnerable(true);
                        shielded.add(p);
                        shieldedVel.add(p.getDeltaMovement());
                    }
                }
            }
        }
        try {
            super.onHit(hit);
        } finally {
            for (int i = 0, n = shielded.size(); i < n; i++) {
                var p = shielded.get(i);
                p.setInvulnerable(false);
                p.setDeltaMovement(shieldedVel.get(i));
                p.hurtMarked = false;
            }
        }
        for (LivingEntity victim : impacted) {
            if (!(victim instanceof TranscenAvatarContract)
                    && !TranscenDamage.transcenIgnored(victim)
                    && (victim.getHealth() <= 0 || TranscenDamage.currentHealth(victim) <= 0)) {
                TranscenDamage.transcenExecute(victim, getOwner() instanceof LivingEntity owner ? owner : null);
            }
            TranscenBossSync.update(victim);
        }
        if (!level().isClientSide) {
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
            float resistance) {
        if (state.is(net.minecraft.world.level.block.Blocks.BEDROCK) && pos.getY() >= -64 && pos.getY() <= -61) {
            return resistance;
        }
        if (state.getBlock() == net.minecraft.lessiertranscen.block.EternalIceBlock.INSTANCE) {
            return resistance;
        }
        return 0.0F;
    }

    @Override
    public final Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
