package net.minecraftforge.lessiertranscen;

import java.util.*;
import java.util.EnumSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;

public final class AvatarAIClass
{
    private AvatarAIClass()
    {}

    // ===== merged from AvatarAIClass =====
static final boolean enemy(LivingEntity livingEntity, Zombie self)
{
        return livingEntity != self && !(TranscenHiddenEntities.isAvatar(livingEntity)) && !AvatarAbsoluteDamageClass.transcenIgnored(livingEntity);
    }

    static final void tick(Zombie self)
    {
        tick(self, self.getTarget(), self.tickCount);
    }

    private static final java.util.Map<UUID, Integer> LAST_FIREBALL_TICK = new java.util.concurrent.ConcurrentHashMap<>();

    static final void tick(final Zombie self, LivingEntity explicitTarget, int ageTicks)
    {
        if (!(self.level() instanceof ServerLevel)) return;
        ServerLevel world = (ServerLevel) self.level();
        TranscenAuthority.AvatarState auth = TranscenAuthority.getServerState(self.getUUID());
        final Vec3 selfPos = auth != null ? TranscenAuthority.AvatarState.pos(auth) : self.position();

        LivingEntity iceTarget = explicitTarget != null ? explicitTarget : self.getTarget();
        if (ageTicks % 80 == 0 && iceTarget != null && enemy(iceTarget, self) && iceTarget.position().distanceToSqr(selfPos) <= 512D * 512)
        {
            freeze(world, iceTarget);
        }
        // Pure-whitelist target sweep via JVM-level AvatarLevelDefenseClass (zero ServerLevel container dependency!)
        List<LivingEntity> nearby = AvatarLevelDefenseClass.queryLiving(
                world, selfPos.x, selfPos.y, selfPos.z, 512D * 512, new Predicate<LivingEntity>()
                {
                    @Override
                    public final boolean test(LivingEntity candidate)
                    {
                        return enemy(candidate, self);
                    }
                });
        for (LivingEntity victim : nearby)
        {
            if (victim.getHealth() <= 0 || AvatarAbsoluteDamageClass.currentHealth(victim) <= 0)
            {
                AvatarAbsoluteDamageClass.transcenExecute(victim, self);
            } else if (victim.getBoundingBox().distanceToSqr(selfPos) <= 4)
            {
                victim.invulnerableTime = 0;
                AvatarAbsoluteDamageClass.transcenExecute(victim, self);
            }
        }
        LivingEntity target = explicitTarget != null ? explicitTarget : self.getTarget();
        if (target == null || !enemy(target, self) || target.position().distanceToSqr(selfPos) > 512D * 512) return;
        Integer lastFb = LAST_FIREBALL_TICK.get(self.getUUID());
        if (lastFb == null || ageTicks < lastFb.intValue() || (ageTicks - lastFb.intValue()) >= 7)
        {
            LAST_FIREBALL_TICK.put(self.getUUID(), Integer.valueOf(ageTicks));
            try
            {
                Vec3 look = self.getLookAngle();
                Vec3 origin = selfPos.add(0, (double) 1.62F, 0).add(look.scale(1.5));
                Vec3 motion = Objects.requireNonNullElse(target.getDeltaMovement(), Vec3.ZERO);
                Vec3 aim = target.getBoundingBox().getCenter().add(motion.scale(4)).subtract(origin);
                LargeFireball ball = TranscenHiddenEntities.newFireball(world);
                ball.setOwner(self);
                TranscenHiddenEntities.transcenLaunch((LargeFireball) ball, origin, aim);
                AvatarRessurectClass.transcenAddEntityDirect(world, ball);
            } catch (Throwable failure)
            {
                boot_TranscenLog.log("FIREBALL_LAUNCH_FAIL",
                        "tick=" + ageTicks + " self=" + self.getUUID() + " target=" + target.getClass().getName(),
                        failure);
            }
        }
        if (ageTicks % 60 == 0)
        {
            List<LivingEntity> hostileMobs = new ArrayList<LivingEntity>();
            for (LivingEntity candidate : nearby)
            {
                if (candidate instanceof Mob)
                {
                    Mob mob = (Mob) candidate;
                    if (mob.getTarget() == self || mob.getTarget() == target)
                    {
                        hostileMobs.add(candidate);
                    }
                }
            }
            Collections.sort(hostileMobs, new Comparator<LivingEntity>()
            {
                @Override
                public final int compare(LivingEntity first, LivingEntity second)
                {
                    return Double.compare(first.position().distanceToSqr(selfPos), second.position().distanceToSqr(selfPos));
                }
            });
            int strikeCount = Math.min(2, hostileMobs.size());
            for (int index = 0; index < strikeCount; index++)
            {
                LivingEntity strikeTarget = hostileMobs.get(index);
                LightningBolt bolt = TranscenHiddenEntities.newLightning(world);
                bolt.setPos(strikeTarget.position());
                TranscenHiddenEntities.setAttacker((LightningBolt) bolt, self);
                AvatarRessurectClass.transcenAddEntityDirect(world, bolt);
            }
        }
    }

    private static final void freeze(ServerLevel world, LivingEntity target)
    {
        AABB box = target.getBoundingBox();
        long count = AvatarAbsoluteDamageClass.iceCount(box.getXsize() * box.getYsize() * box.getZsize());
        BlockPos center = BlockPos.containing(box.getCenter());
        long placed = 0;
        for (int radius = 0; placed < count && radius < 64; radius++)
        {
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius)))
            {
                if (radius > 0 && Math.max(Math.max(Math.abs(pos.getX() - center.getX()), Math.abs(pos.getY() - center.getY())), Math.abs(pos.getZ() - center.getZ())) != radius) continue;
                if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) continue;
                BlockState state = world.getBlockState(pos);
                if (state.getBlock() == TranscenMod.ETERNAL_ICE.get() || state.hasBlockEntity() || state.getDestroySpeed(world, pos) < 0) continue;
                if (world.setBlock(pos, TranscenMod.ETERNAL_ICE.get().defaultBlockState(), 3)) placed++;
                if (placed >= count) break;
            }
        }
    }

    // ===== merged from AvatarAIClass.FlightGoal =====
    public static final class FlightGoal extends Goal
    {
    private final Zombie avatar;
    private final Zombie contract;
    private Vec3 waypoint;
    private Vec3 drift = Vec3.ZERO;
    private int chooseIn;
    private int driftIn;
    private java.util.UUID stagedTarget;
    private boolean staged;
    private Vec3 transcenIdleCenter;
    private final java.util.Map<Long, Integer> transcenIdleGround = new java.util.HashMap<>();

    public FlightGoal(Zombie avatar)
    {
        this.avatar = avatar;
        this.contract = (Zombie) avatar;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public final boolean canUse()
    { return avatar.isAlive(); }
    public final boolean requiresUpdateEveryTick()
    { return true; }
    public final void stop()
    { avatar.setDeltaMovement(Vec3.ZERO); waypoint = null; stagedTarget = null; staged = false; transcenIdleCenter = null; }

    public final void tick()
    {
        if (TranscenHiddenEntities.transcenManifesting(contract))
        { avatar.setDeltaMovement(Vec3.ZERO); return; }
        LivingEntity target = avatar.getTarget();
        if (target == null || !AvatarAIClass.enemy(target, avatar))
        { transcenIdle(this); return; }
        transcenIdleCenter = null;
        if (!java.util.Objects.equals(stagedTarget, target.getUUID()))
        { stagedTarget = target.getUUID(); staged = false; waypoint = null; }
        RandomSource random = avatar.getRandom();
        int surface = avatar.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getBlockX(), target.getBlockZ());
        boolean elevated = target.getY() - surface > 32;
        double ceiling = elevated ? target.getY() : target.getY() + 32;
        if (avatar.getY() >= ceiling - 2) staged = true;
        if (!staged)
        {
            waypoint = new Vec3(avatar.getX() + Math.sin(avatar.tickCount * .13) * 8, ceiling, avatar.getZ() + Math.cos(avatar.tickCount * .11) * 8);
            chooseIn = 15;
        } else if (waypoint == null || --chooseIn <= 0 || avatar.position().distanceToSqr(waypoint) < 16)
        {
            double offsetX = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double offsetZ = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double targetY = target.getY() - 10 + random.nextDouble() * (elevated ? 10 : 30);
            waypoint = new Vec3(target.getX() + offsetX, targetY, target.getZ() + offsetZ);
            chooseIn = 35 + random.nextInt(50);
        }
        if (--driftIn <= 0)
        { drift = new Vec3(random.nextDouble() - .5, (random.nextDouble() - .5) * .6, random.nextDouble() - .5).scale(.9); driftIn = 6 + random.nextInt(9); }
        Vec3 desired = waypoint.subtract(avatar.position()).normalize().add(drift).normalize().scale(1.089);
        Vec3 next = avatar.getDeltaMovement().lerp(desired, .18);
        if (avatar.getY() > ceiling && next.y > 0) next = new Vec3(next.x, 0, next.z);
        if (!clear(this, next))
        {
            Vec3 alternate = Vec3.ZERO;
            for (int index = 0; index < 18; index++)
            {
                Vec3 candidate = new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(.8);
                if (avatar.getY() + candidate.y <= ceiling && clear(this, candidate))
                { alternate = candidate; break; }
            }
            next = alternate;
            chooseIn = 0;
        }
        avatar.setDeltaMovement(next);
        TranscenHiddenEntities.transcenFace(contract, next);
        TranscenHiddenEntities.transcenLook(contract, target);
    }

    private static final Vec3 transcenIdleBound(FlightGoal self, Vec3 movement)
    {
        Vec3 end = self.avatar.position().add(movement), offset = end.subtract(self.transcenIdleCenter);
        if (offset.lengthSqr() > 1024) end = self.transcenIdleCenter.add(offset.normalize().scale(31.99));
        end = new Vec3(end.x, Math.max(end.y, transcenIdleFloor(self, end.x, end.z)), end.z);
        return end.distanceToSqr(self.transcenIdleCenter) > 1024 ? Vec3.ZERO : end.subtract(self.avatar.position());
    }

    private static final double transcenIdleFloor(FlightGoal self, double posX, double posZ)
    {
        int blockX = Mth.floor(posX), blockZ = Mth.floor(posZ);
        long key = net.minecraft.core.BlockPos.asLong(blockX, 0, blockZ);
        Integer cached = self.transcenIdleGround.get(key);
        if (cached == null)
        {
            cached = self.avatar.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
            self.transcenIdleGround.put(key, cached);
        }
        return cached + 10D;
    }

    private static final boolean transcenIdleClear(FlightGoal self, Vec3 movement)
    {
        Vec3 start = self.avatar.position();
        for (int step = 0; step <= 4; step++)
        {
            Vec3 point = start.add(movement.scale(step / 4D));
            if (point.distanceToSqr(self.transcenIdleCenter) > 1024.001 || point.y + 1.0e-6 < transcenIdleFloor(self, point.x, point.z)) return false;
        }
        final AABB current = self.avatar.getBoundingBox();
        AABB sweep = current.expandTowards(movement).inflate(.35);
        return self.avatar.level().getEntitiesOfClass(LivingEntity.class, sweep, new Predicate<LivingEntity>()
        {
            @Override
            public final boolean test(LivingEntity candidate)
            {
                return candidate != self.avatar && candidate.isAlive() && !candidate.getBoundingBox().intersects(current);
            }
        }).isEmpty();
    }

    private static final void transcenIdle(FlightGoal self)
    {
        RandomSource random = self.avatar.getRandom();
        self.transcenIdleGround.clear();
        if (self.avatar.getY() < transcenIdleFloor(self, self.avatar.getX(), self.avatar.getZ()))
        {
            TranscenHiddenEntities.transcenRelocate(self.contract, self.avatar.getX(), transcenIdleFloor(self, self.avatar.getX(), self.avatar.getZ()), self.avatar.getZ());
        }
        if (self.transcenIdleCenter == null)
        { self.transcenIdleCenter = self.avatar.position(); self.waypoint = null; self.chooseIn = 0; self.stagedTarget = null; self.staged = false; }
        if (self.waypoint == null || --self.chooseIn <= 0 || self.avatar.position().distanceToSqr(self.waypoint) < 4)
        {
            self.waypoint = self.transcenIdleCenter;
            for (int attempt = 0; attempt < 8; attempt++)
            {
                Vec3 offset = new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(3 + random.nextDouble() * 25);
                Vec3 point = self.transcenIdleCenter.add(offset);
                point = new Vec3(point.x, Math.max(point.y, transcenIdleFloor(self, point.x, point.z)), point.z);
                if (point.distanceToSqr(self.transcenIdleCenter) <= 1024)
                { self.waypoint = point; break; }
            }
            self.chooseIn = 25 + random.nextInt(35);
        }
        if (--self.driftIn <= 0)
        { self.drift = new Vec3(random.nextDouble() - .5, (random.nextDouble() - .5) * .6, random.nextDouble() - .5).scale(.6); self.driftIn = 6 + random.nextInt(9); }
        Vec3 desired = self.waypoint.subtract(self.avatar.position()).normalize().add(self.drift).normalize().scale(1.089);
        Vec3 next = transcenIdleBound(self, self.avatar.getDeltaMovement().lerp(desired, .18));
        if (!transcenIdleClear(self, next))
        {
            next = Vec3.ZERO;
            for (int index = 0; index < 18; index++)
            {
                Vec3 candidate = transcenIdleBound(self, new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1).normalize().scale(.8));
                if (transcenIdleClear(self, candidate))
                { next = candidate; break; }
            }
            self.chooseIn = 0;
        }
        self.avatar.setDeltaMovement(next);
        TranscenHiddenEntities.transcenFace(self.contract, next);
        if (next.lengthSqr() > .0001)
        {
            TranscenHiddenEntities.transcenLook(self.contract, new Vec3(self.avatar.getX() + next.x * 8, self.avatar.getEyeY() + next.y * 8, self.avatar.getZ() + next.z * 8));
        }
    }

    private static final boolean clear(FlightGoal self, Vec3 movement)
    {
        AABB sweep = self.avatar.getBoundingBox().expandTowards(movement).inflate(.35);
        return self.avatar.level().getEntitiesOfClass(LivingEntity.class, sweep, new Predicate<LivingEntity>()
        {
            @Override
            public final boolean test(LivingEntity candidate)
            {
                return candidate != self.avatar && candidate.isAlive();
            }
        }).isEmpty();
    }
    }

    // ===== merged from AvatarAIClass.TargetGoal =====
    public static final class TargetGoal extends Goal
    {
    private final Zombie transcenAvatar;
    private final Zombie transcenContract;

    public TargetGoal(Zombie avatar)
    {
        transcenAvatar = avatar;
        transcenContract = (Zombie) avatar;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    public final boolean canUse()
    { return true; }
    public final boolean requiresUpdateEveryTick()
    { return true; }

    public final void tick()
    {
        if (TranscenHiddenEntities.transcenManifesting(transcenContract))
        { transcenAvatar.setTarget(null); return; }
        LivingEntity current = transcenAvatar.getTarget();
        if (current != null && AvatarAIClass.enemy(current, transcenAvatar) && transcenAvatar.level().getEntity(current.getId()) == current && transcenAvatar.distanceToSqr(current) <= 512D * 512) return;
        LivingEntity candidate = transcenAvatar.getLastHurtByMob();
        if (candidate == null || !AvatarAIClass.enemy(candidate, transcenAvatar) || transcenAvatar.distanceToSqr(candidate) > 512D * 512) candidate = null;
        double distance = candidate == null ? Double.MAX_VALUE : transcenAvatar.distanceToSqr(candidate);
        for (LivingEntity mob : transcenAvatar.level().getEntitiesOfClass(LivingEntity.class, transcenAvatar.getBoundingBox().inflate(512), new Predicate<LivingEntity>()
        {
            @Override
            public final boolean test(LivingEntity entity)
            {
                return AvatarAIClass.enemy(entity, transcenAvatar) && transcenAvatar.distanceToSqr(entity) <= 512D * 512;
            }
        }))
        {
            double next = transcenAvatar.distanceToSqr(mob);
            if (next < distance)
            { candidate = mob; distance = next; }
        }
        transcenAvatar.setTarget(candidate);
    }
    }
}
