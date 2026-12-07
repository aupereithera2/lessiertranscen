package net.minecraft.lessiertranscen.entity;

import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;

/** Stateful curved roaming with swept-box living-entity avoidance; blocks are ignored. */
public final class TranscenFlightGoal extends Goal {
    private final Zombie avatar;
    private final TranscenAvatarContract contract;
    private Vec3 waypoint;
    private Vec3 drift = Vec3.ZERO;
    private int chooseIn;
    private int driftIn;
    private java.util.UUID stagedTarget;
    private boolean staged;
    private Vec3 transcenIdleCenter;
    private final java.util.Map<Long, Integer> transcenIdleGround = new java.util.HashMap<>();

    public TranscenFlightGoal(Zombie avatar) {
        this.avatar = avatar;
        this.contract = (TranscenAvatarContract) avatar;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public final boolean canUse() { return avatar.isAlive(); }
    public final boolean requiresUpdateEveryTick() { return true; }
    public final void stop() { avatar.setDeltaMovement(Vec3.ZERO); waypoint = null; stagedTarget = null; staged = false; transcenIdleCenter = null; }

    public final void tick() {
        if (contract.transcenManifested()) { avatar.setDeltaMovement(Vec3.ZERO); return; }
        LivingEntity target = avatar.getTarget();
        if (target == null || !TranscenCombat.enemy(target, avatar)) { transcenIdle(); return; }
        transcenIdleCenter = null;
        if (!java.util.Objects.equals(stagedTarget, target.getUUID())) { stagedTarget = target.getUUID(); staged = false; waypoint = null; }
        var random = avatar.getRandom();
        int surface = avatar.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getBlockX(), target.getBlockZ());
        boolean elevated = target.getY() - surface > 32;
        double ceiling = elevated ? target.getY() : target.getY() + 32;
        if (avatar.getY() >= ceiling - 2) staged = true;
        if (!staged) {
            waypoint = new Vec3(avatar.getX() + Math.sin(avatar.tickCount * .13) * 8, ceiling, avatar.getZ() + Math.cos(avatar.tickCount * .11) * 8);
            chooseIn = 15;
        } else if (waypoint == null || --chooseIn <= 0 || avatar.position().distanceToSqr(waypoint) < 16) {
            double x = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double z = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double y = target.getY() - 10 + random.nextDouble() * (elevated ? 10 : 30);
            waypoint = new Vec3(target.getX() + x, y, target.getZ() + z);
            chooseIn = 35 + random.nextInt(50);
        }
        if (--driftIn <= 0) { drift = new Vec3(random.nextDouble() - .5, (random.nextDouble() - .5) * .6, random.nextDouble() - .5).scale(.9); driftIn = 6 + random.nextInt(9); }
        Vec3 desired = waypoint.subtract(avatar.position()).normalize().add(drift).normalize().scale(1.089);
        Vec3 next = avatar.getDeltaMovement().lerp(desired, .18);
        if (avatar.getY() > ceiling && next.y > 0) next = new Vec3(next.x, 0, next.z);
        if (!clear(next)) {
            Vec3 alternate = Vec3.ZERO;
            for (int i = 0; i < 18; i++) {
                Vec3 candidate = new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(.8);
                if (avatar.getY() + candidate.y <= ceiling && clear(candidate)) { alternate = candidate; break; }
            }
            next = alternate;
            chooseIn = 0;
        }
        avatar.setDeltaMovement(next);
        contract.transcenFace(next);
        contract.transcenLook(target);
    }

    private final Vec3 transcenIdleBound(Vec3 movement) {
        Vec3 end = avatar.position().add(movement), offset = end.subtract(transcenIdleCenter);
        if (offset.lengthSqr() > 1024) end = transcenIdleCenter.add(offset.normalize().scale(31.99));
        end = new Vec3(end.x, Math.max(end.y, transcenIdleFloor(end.x, end.z)), end.z);
        return end.distanceToSqr(transcenIdleCenter) > 1024 ? Vec3.ZERO : end.subtract(avatar.position());
    }

    private final double transcenIdleFloor(double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        long key = net.minecraft.core.BlockPos.asLong(bx, 0, bz);
        return transcenIdleGround.computeIfAbsent(key, ignored -> avatar.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz)) + 10D;
    }

    private final boolean transcenIdleClear(Vec3 movement) {
        var start = avatar.position();
        for (int i = 0; i <= 4; i++) {
            var point = start.add(movement.scale(i / 4D));
            if (point.distanceToSqr(transcenIdleCenter) > 1024.001 || point.y + 1.0e-6 < transcenIdleFloor(point.x, point.z)) return false;
        }
        AABB current = avatar.getBoundingBox(), sweep = current.expandTowards(movement).inflate(.35);
        return avatar.level().getEntitiesOfClass(LivingEntity.class, sweep, e -> e != avatar && e.isAlive() && !e.getBoundingBox().intersects(current)).isEmpty();
    }

    private final void transcenIdle() {
        var random = avatar.getRandom();
        transcenIdleGround.clear();
        if (avatar.getY() < transcenIdleFloor(avatar.getX(), avatar.getZ())) {
            contract.transcenRelocate(avatar.getX(), transcenIdleFloor(avatar.getX(), avatar.getZ()), avatar.getZ());
        }
        if (transcenIdleCenter == null) { transcenIdleCenter = avatar.position(); waypoint = null; chooseIn = 0; stagedTarget = null; staged = false; }
        if (waypoint == null || --chooseIn <= 0 || avatar.position().distanceToSqr(waypoint) < 4) {
            waypoint = transcenIdleCenter;
            for (int attempt = 0; attempt < 8; attempt++) {
                Vec3 offset = new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(3 + random.nextDouble() * 25);
                var point = transcenIdleCenter.add(offset);
                point = new Vec3(point.x, Math.max(point.y, transcenIdleFloor(point.x, point.z)), point.z);
                if (point.distanceToSqr(transcenIdleCenter) <= 1024) { waypoint = point; break; }
            }
            chooseIn = 25 + random.nextInt(35);
        }
        if (--driftIn <= 0) { drift = new Vec3(random.nextDouble() - .5, (random.nextDouble() - .5) * .6, random.nextDouble() - .5).scale(.6); driftIn = 6 + random.nextInt(9); }
        Vec3 desired = waypoint.subtract(avatar.position()).normalize().add(drift).normalize().scale(1.089);
        Vec3 next = transcenIdleBound(avatar.getDeltaMovement().lerp(desired, .18));
        if (!transcenIdleClear(next)) {
            next = Vec3.ZERO;
            for (int i = 0; i < 18; i++) {
                Vec3 candidate = transcenIdleBound(new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(.8));
                if (transcenIdleClear(candidate)) { next = candidate; break; }
            }
            chooseIn = 0;
        }
        avatar.setDeltaMovement(next);
        contract.transcenFace(next);
        if (next.lengthSqr() > .0001) {
            contract.transcenLook(new Vec3(avatar.getX() + next.x * 8, avatar.getEyeY() + next.y * 8, avatar.getZ() + next.z * 8));
        }
    }

    private final boolean clear(Vec3 movement) {
        AABB sweep = avatar.getBoundingBox().expandTowards(movement).inflate(.35);
        return avatar.level().getEntitiesOfClass(LivingEntity.class, sweep, e -> e != avatar && e.isAlive()).isEmpty();
    }
}
