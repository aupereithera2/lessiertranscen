package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.*;

public final class TranscenCombat {
    private TranscenCombat() {}

    public static final boolean enemy(LivingEntity e, Zombie self) {
        return e != self && !(e instanceof TranscenAvatarContract) && !TranscenDamage.transcenIgnored(e);
    }

    public static final void tick(Zombie self) {
        tick(self, self.getTarget(), self.tickCount);
    }

    public static final void tick(Zombie self, LivingEntity explicitTarget, int ageTicks) {
        if (!(self.level() instanceof ServerLevel world)) return;
        var auth = TranscenAuthority.getServerState(self.getUUID());
        final Vec3 selfPos = auth != null ? auth.pos() : self.position();

        LivingEntity iceTarget = explicitTarget != null ? explicitTarget : self.getTarget();
        if (ageTicks % 80 == 0 && iceTarget != null && enemy(iceTarget, self) && iceTarget.position().distanceToSqr(selfPos) <= 512D * 512) {
            freeze(world, iceTarget);
        }
        // Pure-whitelist target sweep via JVM-level TranscenLivingIndex (zero ServerLevel container dependency!)
        List<LivingEntity> nearby = TranscenLivingIndex.queryLiving(
                world, selfPos.x, selfPos.y, selfPos.z, 512D * 512, e -> enemy(e, self));
        for (LivingEntity victim : nearby) {
            if (victim.getHealth() <= 0 || TranscenDamage.currentHealth(victim) <= 0) {
                TranscenDamage.transcenExecute(victim, self);
            } else if (victim.getBoundingBox().distanceToSqr(selfPos) <= 4) {
                victim.invulnerableTime = 0;
                TranscenDamage.transcenExecute(victim, self);
            }
        }
        LivingEntity target = explicitTarget != null ? explicitTarget : self.getTarget();
        if (target == null || !enemy(target, self) || target.position().distanceToSqr(selfPos) > 512D * 512) return;
        if (ageTicks % 7 == 0) {
            Vec3 look = self.getLookAngle();
            Vec3 origin = selfPos.add(0, (double) 1.62F, 0).add(look.scale(1.5));
            Vec3 motion = Objects.requireNonNullElse(target.getDeltaMovement(), Vec3.ZERO);
            Vec3 aim = target.getBoundingBox().getCenter().add(motion.scale(4)).subtract(origin);
            var ball = TranscenHiddenEntities.newFireball(world);
            ball.setOwner(self);
            ((TranscenFireballContract) ball).transcenLaunch(origin, aim);
            TranscenAnchor.transcenAddEntityDirect(world, ball);
        }
        if (ageTicks % 60 == 0) {
            nearby.stream()
                    .filter(e -> e instanceof Mob m && (m.getTarget() == self || m.getTarget() == target))
                    .sorted(Comparator.comparingDouble(e -> e.position().distanceToSqr(selfPos)))
                    .limit(2)
                    .forEach(e -> {
                        var bolt = TranscenHiddenEntities.newLightning(world);
                        bolt.setPos(e.position());
                        ((TranscenLightningContract) bolt).setAttacker(self);
                        TranscenAnchor.transcenAddEntityDirect(world, bolt);
                    });
        }
    }

    private static final void freeze(ServerLevel world, LivingEntity target) {
        AABB box = target.getBoundingBox();
        long count = TranscenDamage.iceCount(box.getXsize() * box.getYsize() * box.getZsize());
        BlockPos center = BlockPos.containing(box.getCenter());
        long placed = 0;
        for (int radius = 0; placed < count && radius < 64; radius++) {
            for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
                if (radius > 0 && Math.max(Math.max(Math.abs(p.getX() - center.getX()), Math.abs(p.getY() - center.getY())), Math.abs(p.getZ() - center.getZ())) != radius) continue;
                if (!world.isInWorldBounds(p) || !world.hasChunkAt(p)) continue;
                var state = world.getBlockState(p);
                if (state.getBlock() == TranscenMod.ETERNAL_ICE.get() || state.hasBlockEntity() || state.getDestroySpeed(world, p) < 0) continue;
                if (world.setBlock(p, TranscenMod.ETERNAL_ICE.get().defaultBlockState(), 3)) placed++;
                if (placed >= count) break;
            }
        }
    }
}
