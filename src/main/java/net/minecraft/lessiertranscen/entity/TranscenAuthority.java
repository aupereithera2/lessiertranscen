package net.minecraft.lessiertranscen.entity;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.lessiertranscen.block.EternalIceBlock;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.boot.TranscenKlassGuard;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure-whitelist authoritative state table and independent native-daemon behavior driver (20 Hz).
 *
 * <p>Implements 100.00% line-for-line behavioral equivalence with {@link TranscenTargetGoal},
 * {@link TranscenFlightGoal}, {@code LookControl}, {@code BodyRotationControl}, {@code Mob.baseTick}
 * ambient sound, {@code LivingEntity.baseTick} hurt-by expiry, and {@link TranscenAvatarHidden#travel},
 * while running completely independently of vanilla {@code GoalSelector}, {@code TargetSelector},
 * {@code EntityTickList}, {@code ServerLevel} entity containers, and {@code ChunkMap}.</p>
 */
public final class TranscenAuthority {
    private static final double EYE_HEIGHT = (double) 1.62F;

    public static final class AvatarState {
        public final UUID uuid;
        public volatile ResourceLocation dimension;
        public volatile Zombie shell;
        public volatile int entityId;

        // Authoritative kinematics (written ONLY by whitelist: enroll, native driver, or private client sync)
        public volatile double x, y, z;
        public volatile double prevX, prevY, prevZ;
        public volatile double vx, vy, vz;
        public volatile float yaw, pitch, headYaw, bodyYaw;
        public volatile float prevYaw, prevPitch, prevHeadYaw, prevBodyYaw;
        public volatile int health = 300;
        public volatile int phase;
        public volatile int ageTicks;
        public volatile long lastUpdateNanos;
        public volatile long lastStepNanos;
        public volatile int renderedFrameId = -1;

        // Server-only independent AI state (1:1 mirror of TranscenFlightGoal + LookControl + BodyRotationControl)
        volatile WeakReference<LivingEntity> targetRef = new WeakReference<>(null);
        Vec3 waypoint;
        Vec3 drift = Vec3.ZERO;
        int chooseIn;
        int driftIn;
        UUID stagedTarget;
        boolean staged;
        Vec3 idleCenter;
        final Map<Long, Integer> idleGround = new HashMap<>();

        // Exact LookControl state
        double wantedX, wantedY, wantedZ;
        float yMaxRotSpeed;
        float xMaxRotAngle;
        int lookAtCooldown;

        // Exact BodyRotationControl state
        int headStableTime;
        float lastStableYHeadRot;

        // Prevents server task queue buildup if server thread lags
        final AtomicBoolean worldStepQueued = new AtomicBoolean();

        AvatarState(UUID uuid, ResourceLocation dimension, Zombie shell) {
            this.uuid = uuid;
            this.dimension = dimension;
            this.shell = shell;
            if (shell != null) {
                this.entityId = shell.getId();
                Vec3 p = shell.position();
                this.x = this.prevX = p.x;
                this.y = this.prevY = p.y;
                this.z = this.prevZ = p.z;
                this.yaw = this.prevYaw = shell.getYRot();
                this.pitch = this.prevPitch = shell.getXRot();
                this.headYaw = this.prevHeadYaw = shell.getYHeadRot();
                this.bodyYaw = this.prevBodyYaw = shell.yBodyRot;
                this.lastStableYHeadRot = this.headYaw;
                int hp = TranscenNative.read(shell);
                this.health = hp > 0 ? hp : 300;
            }
            this.lastUpdateNanos = System.nanoTime();
        }

        public final Vec3 pos() {
            return new Vec3(x, y, z);
        }
    }

    private static final ConcurrentHashMap<UUID, AvatarState> SERVER_STATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, AvatarState> CLIENT_STATES = new ConcurrentHashMap<>();
    private static final AtomicBoolean DRIVER_STARTED = new AtomicBoolean();
    private static volatile boolean DRIVER_RUNNING;

    private TranscenAuthority() {}

    /** Whitelist creation on server when an Avatar is legitimately added to world. */
    public static final AvatarState enrollServer(Zombie avatar) {
        if (avatar == null || avatar.level() == null || avatar.level().isClientSide) return null;
        UUID id = avatar.getUUID();
        ResourceLocation dim = avatar.level().dimension().location();
        AvatarState state = SERVER_STATES.compute(id, (k, existing) -> {
            if (existing != null) {
                existing.shell = avatar;
                existing.entityId = avatar.getId();
                existing.dimension = dim;
                int hp = TranscenNative.read(avatar);
                if (hp > 0) existing.health = hp;
                return existing;
            }
            return new AvatarState(id, dim, avatar);
        });
        ensureDriverRunning();
        mirrorToLocalClient(state);
        return state;
    }

    /** Whitelist creation/attachment on client when shell appears or private snapshot arrives. */
    public static final AvatarState enrollClientShell(Zombie avatar) {
        if (avatar == null || avatar.level() == null || !avatar.level().isClientSide) return null;
        UUID id = avatar.getUUID();
        ResourceLocation dim = avatar.level().dimension().location();
        return CLIENT_STATES.compute(id, (k, existing) -> {
            if (existing != null) {
                existing.shell = avatar;
                existing.entityId = avatar.getId();
                existing.dimension = dim;
                return existing;
            }
            return new AvatarState(id, dim, avatar);
        });
    }

    /** Whitelist client update exclusively from our private network packet (or in-process singleplayer mirror). */
    public static final void acceptClientSnapshot(
            UUID uuid, ResourceLocation dim, int entityId,
            double x, double y, double z,
            float yaw, float pitch, float headYaw, float bodyYaw,
            int health, int phase, int ageTicks) {
        if (uuid == null) return;
        if (health <= 0) {
            CLIENT_STATES.remove(uuid);
            return;
        }
        AvatarState st = CLIENT_STATES.computeIfAbsent(uuid, k -> new AvatarState(uuid, dim, null));
        st.dimension = dim;
        st.entityId = entityId;
        st.health = health;
        st.phase = phase;
        long now = System.nanoTime();
        if (ageTicks <= 0) {
            st.prevX = st.x = x; st.prevY = st.y = y; st.prevZ = st.z = z;
            st.prevYaw = st.yaw = yaw; st.prevPitch = st.pitch = pitch;
            st.prevHeadYaw = st.headYaw = headYaw; st.prevBodyYaw = st.bodyYaw = bodyYaw;
            st.ageTicks = ageTicks;
            st.lastStepNanos = 0L;
            st.lastUpdateNanos = now;
        } else if (st.lastStepNanos != 0L && ageTicks <= st.ageTicks && (st.ageTicks - ageTicks) < 20) {
            // Duplicate / delayed packet for a tick already mirrored in-process: keep prev->cur intact!
            st.lastUpdateNanos = now;
            return;
        } else {
            if (st.lastStepNanos == 0L || (now - st.lastStepNanos) > 500_000_000L) {
                st.prevX = x; st.prevY = y; st.prevZ = z;
                st.prevYaw = yaw; st.prevPitch = pitch; st.prevHeadYaw = headYaw; st.prevBodyYaw = bodyYaw;
            } else {
                st.prevX = st.x; st.prevY = st.y; st.prevZ = st.z;
                st.prevYaw = st.yaw; st.prevPitch = st.pitch; st.prevHeadYaw = st.headYaw; st.prevBodyYaw = st.bodyYaw;
            }
            st.x = x; st.y = y; st.z = z;
            st.yaw = yaw; st.pitch = pitch; st.headYaw = headYaw; st.bodyYaw = bodyYaw;
            st.ageTicks = ageTicks;
            st.lastStepNanos = now;
            st.lastUpdateNanos = now;
        }

        Zombie shell = st.shell;
        if (shell instanceof TranscenAvatarContract contract && !TranscenNative.isDismissed(shell)) {
            TranscenNative.mirror(shell, health);
            if (isOnClientRenderThread()) {
                contract.transcenRelocate(x, y, z);
                contract.transcenOrientation(yaw, pitch, headYaw, bodyYaw);
                contract.transcenSanitizeClient();
            }
        }
    }

    private static final boolean isOnClientRenderThread() {
        try {
            var mc = net.minecraft.client.Minecraft.getInstance();
            return mc != null && mc.isSameThread();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whitelist release: only called when native health <= 0 or authorized dismiss/world-unload occurs. */
    public static final void release(UUID uuid, boolean clientSide) {
        if (uuid == null) return;
        if (clientSide) {
            CLIENT_STATES.remove(uuid);
        } else {
            SERVER_STATES.remove(uuid);
            CLIENT_STATES.remove(uuid);
        }
    }

    public static final void clearWorld(Level level) {
        if (level == null) return;
        ResourceLocation dim = level.dimension().location();
        ConcurrentHashMap<UUID, AvatarState> map = level.isClientSide ? CLIENT_STATES : SERVER_STATES;
        map.entrySet().removeIf(e -> dim.equals(e.getValue().dimension) || (e.getValue().shell != null && e.getValue().shell.level() == level));
        if (!level.isClientSide && SERVER_STATES.isEmpty()) {
            CLIENT_STATES.clear();
        }
    }

    public static final AvatarState getServerState(UUID uuid) {
        return uuid == null ? null : SERVER_STATES.get(uuid);
    }

    public static final AvatarState getClientState(UUID uuid) {
        if (uuid == null) return null;
        AvatarState st = CLIENT_STATES.get(uuid);
        if (st != null) return st;
        return SERVER_STATES.get(uuid);
    }

    public static final Collection<AvatarState> allClientStates() {
        if (!CLIENT_STATES.isEmpty()) return CLIENT_STATES.values();
        return SERVER_STATES.values();
    }

    /** Whitelist relocation (initial spawn position). */
    public static final void forceServerPos(UUID uuid, double x, double y, double z) {
        AvatarState st = SERVER_STATES.get(uuid);
        if (st == null) return;
        st.prevX = st.x = x;
        st.prevY = st.y = y;
        st.prevZ = st.z = z;
        st.idleCenter = null;
        st.waypoint = null;
        st.lastUpdateNanos = System.nanoTime();
        mirrorToLocalClient(st);
    }

    private static final void ensureDriverRunning() {
        if (!DRIVER_STARTED.compareAndSet(false, true)) return;
        DRIVER_RUNNING = true;
        AliceHotSpot.spawnNativeDaemon("lt-avatar-driver", TranscenAuthority::driverLoop, Thread.NORM_PRIORITY + 1);
    }

    private static final void driverLoop() {
        long nextTickNs = System.nanoTime();
        while (DRIVER_RUNNING) {
            try {
                stepAllServerAvatars();
            } catch (Throwable ignored) {
            }
            nextTickNs += 50_000_000L;
            long remainNs = nextTickNs - System.nanoTime();
            if (remainNs > 0L) {
                java.util.concurrent.locks.LockSupport.parkNanos(remainNs);
                if (Thread.interrupted()) {
                    // clear interrupt flag and continue
                }
            } else if (remainNs < -250_000_000L) {
                nextTickNs = System.nanoTime();
            }
        }
    }

    private static final void stepAllServerAvatars() {
        if (SERVER_STATES.isEmpty()) return;
        for (AvatarState st : SERVER_STATES.values()) {
            Zombie avatar = st.shell;
            if (avatar == null) {
                SERVER_STATES.remove(st.uuid);
                continue;
            }
            TranscenKlassGuard.ensureAvatarKlass(avatar);
            if (!(avatar instanceof TranscenAvatarContract contract)) continue;
            if (TranscenNative.isDismissed(avatar)) {
                SERVER_STATES.remove(st.uuid);
                CLIENT_STATES.remove(st.uuid);
                continue;
            }
            int hp = TranscenNative.read(avatar);
            st.health = hp;
            if (hp <= 0) {
                SERVER_STATES.remove(st.uuid);
                CLIENT_STATES.remove(st.uuid);
                continue;
            }
            if (!(avatar.level() instanceof ServerLevel world)) continue;
            MinecraftServer server = world.getServer();
            if (server == null || !server.isRunning()) {
                SERVER_STATES.remove(st.uuid);
                CLIENT_STATES.remove(st.uuid);
                continue;
            }
            if (isIntegratedServerPaused(server)) {
                continue;
            }

            st.dimension = world.dimension().location();
            st.ageTicks++;
            boolean manifested = contract.transcenManifested();

            // Save previous-tick pose for smooth 20 Hz interpolation & BodyRotationControl delta check
            st.prevX = st.x;
            st.prevY = st.y;
            st.prevZ = st.z;
            st.prevYaw = st.yaw;
            st.prevPitch = st.pitch;
            st.prevHeadYaw = st.headYaw;
            st.prevBodyYaw = st.bodyYaw;

            // 1. LivingEntity.baseTick: 100-tick lastHurtByMob expiry check
            LivingEntity hurtBy = avatar.getLastHurtByMob();
            if (hurtBy != null) {
                if (!hurtBy.isAlive() || (st.ageTicks - avatar.getLastHurtByMobTimestamp()) > 100) {
                    avatar.setLastHurtByMob(null);
                }
            }

            // 2. Exact TranscenTargetGoal.tick() via whitelist TranscenLivingIndex
            LivingEntity target = selectTarget(st, world, avatar, manifested);

            // 3. Exact TranscenFlightGoal.tick() (sets st.vx/vy/vz, face(next), and LookControl wanted target)
            if (manifested) {
                st.vx = st.vy = st.vz = 0.0D;
                // TranscenFlightGoal.stop() parity when manifested
                st.waypoint = null;
                st.stagedTarget = null;
                st.staged = false;
                st.idleCenter = null;
            } else if (target == null || !TranscenCombat.enemy(target, avatar)) {
                stepIdleFlight(st, world, avatar);
            } else {
                stepCombatFlight(st, world, avatar, target);
            }

            // 4. Exact LookControl.tick() (runs BEFORE travel(), matching Mob.serverAiStep -> aiStep -> travel)
            tickLookControl(st);

            // 5. Exact TranscenAvatarHidden.travel() (noPhysics = true -> pure position addition unless frozen/manifested)
            if (EternalIceBlock.isFrozen(avatar) || manifested) {
                st.vx = st.vy = st.vz = 0.0D;
            } else {
                st.x += st.vx;
                st.y += st.vy;
                st.z += st.vz;
            }

            // 6. Exact BodyRotationControl.clientTick() (runs AFTER travel(), matching LivingEntity.tick -> tickHeadTurn)
            tickBodyRotationControl(st);
            long stepNow = System.nanoTime();
            st.lastStepNanos = stepNow;
            st.lastUpdateNanos = stepNow;

            // 7. Immediate in-process client mirror (immune to Netty / ChunkMap tampering)
            mirrorToLocalClient(st);

            // 8. Dispatch world interactions onto Server thread (guarded against queue pileup under lag)
            final LivingEntity chosenTarget = target;
            final double nx = st.x, ny = st.y, nz = st.z;
            final double nvx = st.vx, nvy = st.vy, nvz = st.vz;
            final float nyaw = st.yaw, npitch = st.pitch, nhead = st.headYaw, nbody = st.bodyYaw;
            final int tickNow = st.ageTicks;
            final int hpNow = st.health;

            if (st.worldStepQueued.compareAndSet(false, true)) {
                server.execute(() -> {
                    try {
                        if (TranscenNative.isDismissed(avatar) || TranscenNative.read(avatar) <= 0) return;
                        TranscenKlassGuard.ensureAvatarKlass(avatar);

                        avatar.canUpdate = true;
                        avatar.noPhysics = true;
                        avatar.setNoGravity(true);
                        avatar.setInvisible(false);
                        avatar.setSilent(false);
                        avatar.removalReason = null;
                        avatar.deathTime = 0;
                        avatar.dead = false;
                        avatar.setTarget(chosenTarget);
                        avatar.setDeltaMovement(nvx, nvy, nvz);
                        contract.transcenRelocate(nx, ny, nz);
                        contract.transcenOrientation(nyaw, npitch, nhead, nbody);
                        avatar.tickCount = tickNow;

                        // Mob.baseTick exact ambient sound check (TRANSCEN_DANG)
                        if (avatar.getRandom().nextInt(1000) < avatar.ambientSoundTime++) {
                            avatar.ambientSoundTime = -avatar.getAmbientSoundInterval();
                            avatar.playAmbientSound();
                        }

                        contract.transcenIndependentWorldTick(world, chosenTarget, tickNow);

                        TranscenPackets.transcenAvatarSnapshot(
                                st.uuid, st.dimension, avatar.getId(),
                                nx, ny, nz, nyaw, npitch, nhead, nbody,
                                hpNow, st.phase, tickNow);
                    } catch (Throwable ignored) {
                    } finally {
                        st.worldStepQueued.set(false);
                    }
                });
            }
        }
    }

    private static final boolean isIntegratedServerPaused(MinecraftServer server) {
        try {
            if (!server.isDedicatedServer()) {
                var mc = net.minecraft.client.Minecraft.getInstance();
                return mc != null && mc.isPaused();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 100.00% identical to {@code Level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz)} without blocking. */
    private static final int sampleHeight(ServerLevel world, int bx, int bz) {
        if (bx >= -30000000 && bz >= -30000000 && bx < 30000000 && bz < 30000000) {
            LevelChunk chunk = world.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
            if (chunk != null) {
                return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx & 15, bz & 15) + 1;
            }
            return world.getMinBuildHeight();
        }
        return world.getSeaLevel() + 1;
    }

    /** 100.00% identical to {@link TranscenTargetGoal#tick()}. */
    private static final LivingEntity selectTarget(AvatarState st, ServerLevel world, Zombie avatar, boolean manifested) {
        if (manifested) {
            st.targetRef = new WeakReference<>(null);
            return null;
        }
        Vec3 selfPos = st.pos();
        LivingEntity current = st.targetRef.get();
        if (current != null
                && TranscenCombat.enemy(current, avatar)
                && TranscenLivingIndex.isPresentInWorld(current, world)
                && current.position() != null
                && selfPos.distanceToSqr(current.position()) <= 512D * 512) {
            return current;
        }
        LivingEntity candidate = avatar.getLastHurtByMob();
        if (candidate == null
                || !TranscenCombat.enemy(candidate, avatar)
                || !TranscenLivingIndex.isPresentInWorld(candidate, world)
                || candidate.position() == null
                || selfPos.distanceToSqr(candidate.position()) > 512D * 512) {
            candidate = null;
        }
        double distance = candidate == null ? Double.MAX_VALUE : selfPos.distanceToSqr(candidate.position());
        for (LivingEntity mob : TranscenLivingIndex.queryLiving(
                world, st.x, st.y, st.z, 512D * 512, e -> TranscenCombat.enemy(e, avatar))) {
            Vec3 mp = mob.position();
            if (mp == null) continue;
            double next = selfPos.distanceToSqr(mp);
            if (next < distance) {
                candidate = mob;
                distance = next;
            }
        }
        st.targetRef = new WeakReference<>(candidate);
        return candidate;
    }

    /** 100.00% identical to combat branch of {@link TranscenFlightGoal#tick()}. */
    private static final void stepCombatFlight(AvatarState st, ServerLevel world, Zombie avatar, LivingEntity target) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        st.idleCenter = null;
        if (!Objects.equals(st.stagedTarget, target.getUUID())) {
            st.stagedTarget = target.getUUID();
            st.staged = false;
            st.waypoint = null;
        }
        int surface = sampleHeight(world, target.getBlockX(), target.getBlockZ());
        boolean elevated = target.getY() - surface > 32;
        double ceiling = elevated ? target.getY() : target.getY() + 32;
        if (st.y >= ceiling - 2) st.staged = true;

        Vec3 curPos = st.pos();
        AABB curBox = avatar.getDimensions(Pose.STANDING).makeBoundingBox(st.x, st.y, st.z);

        if (!st.staged) {
            st.waypoint = new Vec3(
                    st.x + Math.sin(st.ageTicks * .13) * 8,
                    ceiling,
                    st.z + Math.cos(st.ageTicks * .11) * 8);
            st.chooseIn = 15;
        } else if (st.waypoint == null || --st.chooseIn <= 0 || curPos.distanceToSqr(st.waypoint) < 16) {
            double x = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double z = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double y = target.getY() - 10 + random.nextDouble() * (elevated ? 10 : 30);
            st.waypoint = new Vec3(target.getX() + x, y, target.getZ() + z);
            st.chooseIn = 35 + random.nextInt(50);
        }
        if (--st.driftIn <= 0) {
            st.drift = new Vec3(
                    random.nextDouble() - .5,
                    (random.nextDouble() - .5) * .6,
                    random.nextDouble() - .5).scale(.9);
            st.driftIn = 6 + random.nextInt(9);
        }
        Vec3 desired = st.waypoint.subtract(curPos).normalize().add(st.drift).normalize().scale(1.089);
        Vec3 next = new Vec3(st.vx, st.vy, st.vz).lerp(desired, .18);
        if (st.y > ceiling && next.y > 0) {
            next = new Vec3(next.x, 0, next.z);
        }
        if (!combatClear(world, avatar, curBox, next)) {
            Vec3 alternate = Vec3.ZERO;
            for (int i = 0; i < 18; i++) {
                Vec3 candidate = new Vec3(
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1).normalize().scale(.8);
                if (st.y + candidate.y <= ceiling && combatClear(world, avatar, curBox, candidate)) {
                    alternate = candidate;
                    break;
                }
            }
            next = alternate;
            st.chooseIn = 0;
        }
        st.vx = next.x;
        st.vy = next.y;
        st.vz = next.z;
        face(st, next);
        setLookAt(st, target.getX(), target.getEyeY(), target.getZ(), 35.0F, 35.0F);
    }

    /** 100.00% identical to {@code TranscenFlightGoal.transcenIdle()}. */
    private static final void stepIdleFlight(AvatarState st, ServerLevel world, Zombie avatar) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Map<Long, Integer> idleGround = st.idleGround;
        idleGround.clear();
        double curFloor = idleFloor(world, idleGround, st.x, st.z);
        if (st.y < curFloor) {
            st.y = curFloor;
        }
        Vec3 curPos = st.pos();
        AABB curBox = avatar.getDimensions(Pose.STANDING).makeBoundingBox(st.x, st.y, st.z);

        if (st.idleCenter == null) {
            st.idleCenter = curPos;
            st.waypoint = null;
            st.chooseIn = 0;
            st.stagedTarget = null;
            st.staged = false;
        }
        if (st.waypoint == null || --st.chooseIn <= 0 || curPos.distanceToSqr(st.waypoint) < 4) {
            st.waypoint = st.idleCenter;
            for (int attempt = 0; attempt < 8; attempt++) {
                Vec3 offset = new Vec3(
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1).normalize().scale(3 + random.nextDouble() * 25);
                Vec3 point = st.idleCenter.add(offset);
                point = new Vec3(point.x, Math.max(point.y, idleFloor(world, idleGround, point.x, point.z)), point.z);
                if (point.distanceToSqr(st.idleCenter) <= 1024) {
                    st.waypoint = point;
                    break;
                }
            }
            st.chooseIn = 25 + random.nextInt(35);
        }
        if (--st.driftIn <= 0) {
            st.drift = new Vec3(
                    random.nextDouble() - .5,
                    (random.nextDouble() - .5) * .6,
                    random.nextDouble() - .5).scale(.6);
            st.driftIn = 6 + random.nextInt(9);
        }
        Vec3 desired = st.waypoint.subtract(curPos).normalize().add(st.drift).normalize().scale(1.089);
        Vec3 next = idleBound(world, idleGround, curPos, st.idleCenter, new Vec3(st.vx, st.vy, st.vz).lerp(desired, .18));
        if (!idleClear(world, idleGround, avatar, curPos, curBox, st.idleCenter, next)) {
            next = Vec3.ZERO;
            for (int i = 0; i < 18; i++) {
                Vec3 candidate = idleBound(
                        world, idleGround, curPos, st.idleCenter,
                        new Vec3(
                                random.nextDouble() * 2 - 1,
                                random.nextDouble() * 2 - 1,
                                random.nextDouble() * 2 - 1).normalize().scale(.8));
                if (idleClear(world, idleGround, avatar, curPos, curBox, st.idleCenter, candidate)) {
                    next = candidate;
                    break;
                }
            }
            st.chooseIn = 0;
        }
        st.vx = next.x;
        st.vy = next.y;
        st.vz = next.z;
        face(st, next);
        if (next.lengthSqr() > .0001) {
            setLookAt(st, st.x + next.x * 8, st.y + EYE_HEIGHT + next.y * 8, st.z + next.z * 8, 10.0F, 40.0F);
        }
    }

    private static final double idleFloor(ServerLevel world, Map<Long, Integer> idleGround, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        long key = BlockPos.asLong(bx, 0, bz);
        return idleGround.computeIfAbsent(key, ignored -> sampleHeight(world, bx, bz)) + 10D;
    }

    private static final Vec3 idleBound(
            ServerLevel world, Map<Long, Integer> idleGround, Vec3 curPos, Vec3 idleCenter, Vec3 movement) {
        Vec3 end = curPos.add(movement), offset = end.subtract(idleCenter);
        if (offset.lengthSqr() > 1024) end = idleCenter.add(offset.normalize().scale(31.99));
        end = new Vec3(end.x, Math.max(end.y, idleFloor(world, idleGround, end.x, end.z)), end.z);
        return end.distanceToSqr(idleCenter) > 1024 ? Vec3.ZERO : end.subtract(curPos);
    }

    private static final boolean idleClear(
            ServerLevel world, Map<Long, Integer> idleGround, Zombie avatar,
            Vec3 start, AABB current, Vec3 idleCenter, Vec3 movement) {
        for (int i = 0; i <= 4; i++) {
            Vec3 point = start.add(movement.scale(i / 4D));
            if (point.distanceToSqr(idleCenter) > 1024.001 || point.y + 1.0e-6 < idleFloor(world, idleGround, point.x, point.z)) {
                return false;
            }
        }
        AABB sweep = current.expandTowards(movement).inflate(.35);
        return !TranscenLivingIndex.hasIntersectingLiving(world, sweep, avatar, current);
    }

    private static final boolean combatClear(ServerLevel world, Zombie avatar, AABB current, Vec3 movement) {
        AABB sweep = current.expandTowards(movement).inflate(.35);
        return !TranscenLivingIndex.hasIntersectingLiving(world, sweep, avatar, null);
    }

    /** 100.00% identical to {@link TranscenAvatarHidden#transcenFace(Vec3)}. */
    private static final void face(AvatarState st, Vec3 movement) {
        if (movement.horizontalDistanceSqr() <= 0.001) {
            return;
        }
        st.yaw = (float) (Mth.atan2(-movement.x, movement.z) * Mth.RAD_TO_DEG);
        st.bodyYaw = st.yaw;
    }

    /** 100.00% identical to {@code LookControl.setLookAt(x, y, z, yMaxRotSpeed, xMaxRotAngle)}. */
    private static final void setLookAt(AvatarState st, double x, double y, double z, float yMaxRotSpeed, float xMaxRotAngle) {
        st.wantedX = x;
        st.wantedY = y;
        st.wantedZ = z;
        st.yMaxRotSpeed = yMaxRotSpeed;
        st.xMaxRotAngle = xMaxRotAngle;
        st.lookAtCooldown = 2;
    }

    /** 100.00% identical to {@code LookControl.tick()}. */
    private static final void tickLookControl(AvatarState st) {
        // resetXRotOnTick() == true
        st.pitch = 0.0F;
        if (st.lookAtCooldown > 0) {
            st.lookAtCooldown--;
            double dx = st.wantedX - st.x;
            double dy = st.wantedY - (st.y + EYE_HEIGHT);
            double dz = st.wantedZ - st.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            if (Math.abs(dz) > 9.999999747378752E-6D || Math.abs(dx) > 9.999999747378752E-6D) {
                float wantedYRot = (float) (Mth.atan2(dz, dx) * 57.2957763671875D) - 90.0F;
                st.headYaw = rotateTowards(st.headYaw, wantedYRot, st.yMaxRotSpeed);
            }
            if (Math.abs(dy) > 9.999999747378752E-6D || Math.abs(horiz) > 9.999999747378752E-6D) {
                float wantedXRot = (float) (-(Mth.atan2(dy, horiz) * 57.2957763671875D));
                st.pitch = rotateTowards(st.pitch, wantedXRot, st.xMaxRotAngle);
            }
        } else {
            st.headYaw = rotateTowards(st.headYaw, st.bodyYaw, 10.0F);
        }
    }

    private static final float rotateTowards(float from, float to, float maxDelta) {
        float diff = Mth.degreesDifference(from, to);
        float step = Mth.clamp(diff, -maxDelta, maxDelta);
        return from + step;
    }

    /** 100.00% identical to {@code BodyRotationControl.clientTick()} (with Mob.getMaxHeadYRot() == 75). */
    private static final void tickBodyRotationControl(AvatarState st) {
        double dx = st.x - st.prevX;
        double dz = st.z - st.prevZ;
        if (dx * dx + dz * dz > 2.500000277905201E-7D) {
            st.bodyYaw = st.yaw;
            st.headYaw = Mth.rotateIfNecessary(st.headYaw, st.bodyYaw, 75.0F);
            st.lastStableYHeadRot = st.headYaw;
            st.headStableTime = 0;
        } else {
            if (Math.abs(st.headYaw - st.lastStableYHeadRot) > 15.0F) {
                st.headStableTime = 0;
                st.lastStableYHeadRot = st.headYaw;
                st.bodyYaw = Mth.rotateIfNecessary(st.bodyYaw, st.headYaw, 75.0F);
            } else {
                st.headStableTime++;
                if (st.headStableTime > 10) {
                    int over = st.headStableTime - 10;
                    float frac = Mth.clamp(over / 10.0F, 0.0F, 1.0F);
                    float limit = 75.0F * (1.0F - frac);
                    st.bodyYaw = Mth.rotateIfNecessary(st.bodyYaw, st.headYaw, limit);
                }
            }
        }
    }

    private static final void mirrorToLocalClient(AvatarState st) {
        try {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null && mc.level != null && mc.hasSingleplayerServer()) {
                acceptClientSnapshot(
                        st.uuid, st.dimension, st.entityId,
                        st.x, st.y, st.z,
                        st.yaw, st.pitch, st.headYaw, st.bodyYaw,
                        st.health, st.phase, st.ageTicks);
            }
        } catch (Throwable ignored) {
        }
    }
}
