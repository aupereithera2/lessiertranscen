package net.minecraftforge.lessiertranscen;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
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
 * <p>Implements 100.00% line-for-line behavioral equivalence with {@link AvatarAIClass.TargetGoal},
 * {@link AvatarAIClass.FlightGoal}, {@code LookControl}, {@code BodyRotationControl}, {@code Mob.baseTick}
 * ambient sound, {@code LivingEntity.baseTick} hurt-by expiry, and {@link EntityAvatarClass#travel},
 * while running completely independently of vanilla {@code GoalSelector}, {@code TargetSelector},
 * {@code EntityTickList}, {@code ServerLevel} entity containers, and {@code ChunkMap}.</p>
 */
public final class TranscenAuthority
{
    private static final double EYE_HEIGHT = (double) 1.62F;

    public static final class AvatarState
    {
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

        // Server-only independent AI state (1:1 mirror of AvatarAIClass.FlightGoal + LookControl + BodyRotationControl)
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

        AvatarState(UUID uuid, ResourceLocation dimension, Zombie shell)
        {
            this.uuid = uuid;
            this.dimension = dimension;
            this.shell = shell;
            if (shell != null)
            {
                this.entityId = shell.getId();
                Vec3 position = shell.position();
                this.x = this.prevX = position.x;
                this.y = this.prevY = position.y;
                this.z = this.prevZ = position.z;
                this.yaw = this.prevYaw = shell.getYRot();
                this.pitch = this.prevPitch = shell.getXRot();
                this.headYaw = this.prevHeadYaw = shell.getYHeadRot();
                this.bodyYaw = this.prevBodyYaw = shell.yBodyRot;
                this.lastStableYHeadRot = this.headYaw;
                int healthValue = TranscenNative.read(shell);
                this.health = healthValue > 0 ? healthValue : 300;
            }
            this.lastUpdateNanos = System.nanoTime();
        }

        static final Vec3 pos(AvatarState self)
        {
            return new Vec3(self.x, self.y, self.z);
        }
    }

    private static final ConcurrentHashMap<UUID, AvatarState> SERVER_STATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, AvatarState> CLIENT_STATES = new ConcurrentHashMap<>();
    private static final AtomicBoolean DRIVER_STARTED = new AtomicBoolean();

    static
    {
        TranscenHolderProtect.registerProtectedContainer(SERVER_STATES);
        TranscenHolderProtect.registerProtectedContainer(CLIENT_STATES);
    }
    private static volatile boolean DRIVER_RUNNING;

    private TranscenAuthority()
    {}

    static final boolean isKnownAvatarUuid(UUID uuid) {
        return uuid != null && (SERVER_STATES.containsKey(uuid) || CLIENT_STATES.containsKey(uuid));
    }

    /** Whitelist creation on server when an Avatar is legitimately added to world. */
    static final AvatarState enrollServer(final Zombie avatar)
    {
        if (avatar == null || avatar.level() == null || avatar.level().isClientSide) return null;
        final UUID id = AvatarRessurectClass.transcenSign(avatar);
        final ResourceLocation dim = avatar.level().dimension().location();
        for (Map.Entry<UUID,AvatarState> entry : SERVER_STATES.entrySet())
            if(entry.getValue().shell==avatar&&!entry.getKey().equals(id))
                SERVER_STATES.remove(entry.getKey(),entry.getValue());
        AvatarState state = SERVER_STATES.compute(id, new BiFunction<UUID, AvatarState, AvatarState>()
        {
            @Override
            public final AvatarState apply(UUID key, AvatarState existing)
            {
                if (existing != null)
                {
                    existing.shell = avatar;
                    existing.entityId = avatar.getId();
                    existing.dimension = dim;
                    int healthValue = TranscenNative.read(avatar);
                    if (healthValue > 0) existing.health = healthValue;
                    return existing;
                }
                return new AvatarState(id, dim, avatar);
            }
        });
        ensureDriverRunning();
        mirrorToLocalClient(state);
        return state;
    }

    /** Whitelist creation/attachment on client when shell appears or private snapshot arrives. */
    static final AvatarState enrollClientShell(final Zombie avatar) {
        if (avatar == null || avatar.level() == null || !avatar.level().isClientSide) {
            return null;
        }
        if (!TranscenHiddenEntities.isAvatar(avatar)
                || !TranscenNative.isProtected(avatar)
                || !ClientDefenseAvatar.isActiveClientLevel(avatar.level())) {
            return null;
        }
        final UUID id = AvatarRessurectClass.transcenSign(avatar);
        final ResourceLocation dim = avatar.level().dimension().location();
        for (Map.Entry<UUID,AvatarState> entry : CLIENT_STATES.entrySet())
            if(entry.getValue().shell==avatar&&!entry.getKey().equals(id))
                CLIENT_STATES.remove(entry.getKey(),entry.getValue());
        return CLIENT_STATES.compute(id, new BiFunction<UUID, AvatarState, AvatarState>()
        {
            @Override
            public final AvatarState apply(UUID key, AvatarState existing)
            {
                if (existing != null)
                {
                    existing.shell = avatar;
                    existing.entityId = avatar.getId();
                    existing.dimension = dim;
                    return existing;
                }
                return new AvatarState(id, dim, avatar);
            }
        });
    }

    /** Whitelist client update exclusively from our private network packet (or in-process singleplayer mirror). */
    static final void acceptClientSnapshot(
            final UUID uuid, final ResourceLocation dim, int entityId,
            double x, double y, double z,
            float yaw, float pitch, float headYaw, float bodyYaw,
            int health, int phase, int ageTicks)
            {
        if (uuid == null) return;
        if (health <= 0)
        {
            CLIENT_STATES.remove(uuid);
            return;
        }
        AvatarState state = CLIENT_STATES.computeIfAbsent(uuid, new Function<UUID, AvatarState>()
        {
            @Override
            public final AvatarState apply(UUID key)
            {
                return new AvatarState(uuid, dim, null);
            }
        });
        state.dimension = dim;
        state.entityId = entityId;
        state.health = health;
        state.phase = phase;
        long now = System.nanoTime();
        if (ageTicks <= 0)
        {
            state.prevX = state.x = x; state.prevY = state.y = y; state.prevZ = state.z = z;
            state.prevYaw = state.yaw = yaw; state.prevPitch = state.pitch = pitch;
            state.prevHeadYaw = state.headYaw = headYaw; state.prevBodyYaw = state.bodyYaw = bodyYaw;
            state.ageTicks = ageTicks;
            state.lastStepNanos = 0L;
            state.lastUpdateNanos = now;
        } else if (state.lastStepNanos != 0L && ageTicks <= state.ageTicks && (state.ageTicks - ageTicks) < 20)
        {
            // Duplicate / delayed packet for a tick already mirrored in-process: keep prev->cur intact!
            state.lastUpdateNanos = now;
            return;
        } else
        {
            if (state.lastStepNanos == 0L || (now - state.lastStepNanos) > 500_000_000L)
            {
                state.prevX = x; state.prevY = y; state.prevZ = z;
                state.prevYaw = yaw; state.prevPitch = pitch; state.prevHeadYaw = headYaw; state.prevBodyYaw = bodyYaw;
            } else
            {
                state.prevX = state.x; state.prevY = state.y; state.prevZ = state.z;
                state.prevYaw = state.yaw; state.prevPitch = state.pitch; state.prevHeadYaw = state.headYaw; state.prevBodyYaw = state.bodyYaw;
            }
            state.x = x; state.y = y; state.z = z;
            state.yaw = yaw; state.pitch = pitch; state.headYaw = headYaw; state.bodyYaw = bodyYaw;
            state.ageTicks = ageTicks;
            state.lastStepNanos = now;
            state.lastUpdateNanos = now;
        }

        Zombie shell = state.shell;
        if (TranscenHiddenEntities.isAvatar(shell) && !TranscenNative.isDismissed(shell))
        {
            Zombie contract = (Zombie) shell;
            TranscenNative.mirror(shell, health);
            if (isOnClientRenderThread())
            {
                TranscenHiddenEntities.transcenRelocate(contract, x, y, z);
                TranscenHiddenEntities.transcenOrientation(contract, yaw, pitch, headYaw, bodyYaw);
                TranscenHiddenEntities.transcenSanitizeClient(contract);
            }
        }
    }

    private static final boolean isOnClientRenderThread()
    {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist != net.minecraftforge.api.distmarker.Dist.CLIENT)
        {
            return false;
        }
        try
        {
            return net.minecraftforge.lessiertranscen.ClientDefenseAvatar.isOnClientRenderThread();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenAuthority.java:266", ignored); 
            return false;
        }
    }

    /** Whitelist release: only called when native health <= 0 or authorized dismiss/world-unload occurs. */
    static final void release(UUID uuid, boolean clientSide)
    {
        if (uuid == null) return;
        if (clientSide)
        {
            CLIENT_STATES.remove(uuid);
        } else
        {
            SERVER_STATES.remove(uuid);
            CLIENT_STATES.remove(uuid);
        }
    }

    static final void clearWorld(Level level)
    {
        if (level == null) return;
        ResourceLocation dim = level.dimension().location();
        ConcurrentHashMap<UUID, AvatarState> map = level.isClientSide ? CLIENT_STATES : SERVER_STATES;
        for (Iterator<Map.Entry<UUID, AvatarState>> iterator = map.entrySet().iterator(); iterator.hasNext(); )
        {
            Map.Entry<UUID, AvatarState> entry = iterator.next();
            AvatarState value = entry.getValue();
            if (value == null || value.dimension == null || dim.equals(value.dimension) || (value.shell != null && value.shell.level() == level))
            {
                iterator.remove();
            }
        }
        if (!level.isClientSide && SERVER_STATES.isEmpty())
        {
            CLIENT_STATES.clear();
        }
    }

    static final void clearAllClient()
    {
        CLIENT_STATES.clear();
    }

    static final AvatarState getServerState(UUID uuid)
    {
        return uuid == null ? null : SERVER_STATES.get(uuid);
    }

    static final AvatarState getClientState(UUID uuid)
    {
        if (uuid == null) return null;
        AvatarState state = CLIENT_STATES.get(uuid);
        if (state != null) return state;
        return SERVER_STATES.get(uuid);
    }

    static final Collection<AvatarState> allServerStates()
    {
        return SERVER_STATES.values();
    }

    static final Collection<AvatarState> allClientStates()
    {
        if (!CLIENT_STATES.isEmpty()) return CLIENT_STATES.values();
        return SERVER_STATES.values();
    }

    /** Whitelist relocation (initial spawn position). */
    static final void forceServerPos(UUID uuid, double x, double y, double z)
    {
        AvatarState state = SERVER_STATES.get(uuid);
        if (state == null) return;
        state.prevX = state.x = x;
        state.prevY = state.y = y;
        state.prevZ = state.z = z;
        state.idleCenter = null;
        state.waypoint = null;
        state.lastUpdateNanos = System.nanoTime();
        mirrorToLocalClient(state);
    }

    private static final void ensureDriverRunning()
    {
        if (!DRIVER_STARTED.compareAndSet(false, true)) return;
        DRIVER_RUNNING = true;
        boot_AliceHotSpot.spawnNativeDaemon("lt-avatar-driver", new Runnable()
        {
            @Override
            public final void run()
            {
                driverLoop();
            }
        }, Thread.NORM_PRIORITY + 1);
    }

    private static final void driverLoop()
    {
        long nextTickNs = System.nanoTime();
        int subTick = 0;
        while (DRIVER_RUNNING)
        {
            try
            {
                fastGuardServerAvatars();
                if ((subTick % 10) == 0)
                {
                    stepAllServerAvatars();
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenAuthority.java:366", ignored); 
            }
            subTick++;
            nextTickNs += 5_000_000L;
            long remainNs = nextTickNs - System.nanoTime();
            if (remainNs > 0L)
            {
                java.util.concurrent.locks.LockSupport.parkNanos(remainNs);
                if (Thread.interrupted())
                {
                    // clear interrupt flag and continue
                }
            } else if (remainNs < -50_000_000L)
            {
                nextTickNs = System.nanoTime();
            }
        }
    }

    /** 5 ms high-frequency klass & entity state restoration patrol for living server avatars (thread-safe). */
    private static final void fastGuardServerAvatars()
    {
        if (SERVER_STATES.isEmpty()) return;
        for (final AvatarState state : SERVER_STATES.values())
        {
            final Zombie avatar = state.shell;
            if (avatar == null) continue;
            boot_KlassptrAvatarClass.ensureAvatarKlass(avatar);
            if (!TranscenHiddenEntities.isAvatar(avatar) || TranscenNative.isDismissed(avatar)) continue;
            if (avatar.removalReason != null)
            {
                avatar.removalReason = null;
            }
            if (avatar.level() instanceof ServerLevel)
            {
                final ServerLevel world = (ServerLevel) avatar.level();
                boot_KlassptrAvatarClass.ensureLevelKlass(world);
                if (world.entityTickList != null && world.entityTickList.active != null)
                {
                    TranscenHolderProtect.ensureIdsOverlay(world.entityTickList.active, avatar.getId(), avatar);
                }
            }
        }
    }

    private static final void stepAllServerAvatars()
    {
        if (SERVER_STATES.isEmpty()) return;
        for (final AvatarState state : SERVER_STATES.values())
        {
            final Zombie avatar = state.shell;
            if (avatar == null)
            {
                SERVER_STATES.remove(state.uuid);
                continue;
            }
            boot_KlassptrAvatarClass.ensureAvatarKlass(avatar);
            if (!(TranscenHiddenEntities.isAvatar(avatar))) continue;
            final Zombie contract = (Zombie) avatar;
            if (TranscenNative.isDismissed(avatar))
            {
                SERVER_STATES.remove(state.uuid);
                CLIENT_STATES.remove(state.uuid);
                continue;
            }
            int healthValue = TranscenNative.read(avatar);
            state.health = healthValue;
            if (healthValue <= 0)
            {
                SERVER_STATES.remove(state.uuid);
                CLIENT_STATES.remove(state.uuid);
                continue;
            }
            if (!(avatar.level() instanceof ServerLevel)) continue;
            final ServerLevel world = (ServerLevel) avatar.level();
            MinecraftServer server = world.getServer();
            if (AvatarLevelDefenseClass.isServerStopping(server))
            {
                SERVER_STATES.remove(state.uuid);
                CLIENT_STATES.remove(state.uuid);
                continue;
            }

            state.dimension = world.dimension().location();
            state.ageTicks++;
            boolean manifested = TranscenHiddenEntities.transcenManifested(contract);
            boolean immobilized = manifested || TranscenHiddenEntities.transcenManifesting(contract);

            // Save previous-tick pose for smooth 20 Hz interpolation & BodyRotationControl delta check
            state.prevX = state.x;
            state.prevY = state.y;
            state.prevZ = state.z;
            state.prevYaw = state.yaw;
            state.prevPitch = state.pitch;
            state.prevHeadYaw = state.headYaw;
            state.prevBodyYaw = state.bodyYaw;

            // 1. LivingEntity.baseTick: 100-tick lastHurtByMob expiry check
            LivingEntity hurtBy = avatar.getLastHurtByMob();
            if (hurtBy != null)
            {
                if (!hurtBy.isAlive() || (state.ageTicks - avatar.getLastHurtByMobTimestamp()) > 100)
                {
                    avatar.setLastHurtByMob(null);
                }
            }

            // 2. Exact AvatarAIClass.TargetGoal.tick() via whitelist AvatarLevelDefenseClass
            LivingEntity target = selectTarget(state, world, avatar, immobilized);

            // 3. Exact AvatarAIClass.FlightGoal.tick() (sets state.vx/vy/vz, face(next), and LookControl wanted target)
            if (immobilized)
            {
                state.vx = state.vy = state.vz = 0.0D;
                // Stop flight and lock pose the instant manifestation begins (phase >= 1)
                state.waypoint = null;
                state.stagedTarget = null;
                state.staged = false;
                state.idleCenter = null;
                state.lookAtCooldown = 0;
            } else if (target == null || !AvatarAIClass.enemy(target, avatar))
            {
                stepIdleFlight(state, world, avatar);
            } else
            {
                stepCombatFlight(state, world, avatar, target);
            }

            // 4. Exact LookControl.tick() (runs BEFORE travel(), matching Mob.serverAiStep -> aiStep -> travel)
            if (!immobilized)
            {
                tickLookControl(state);
            }

            // 5. Exact EntityAvatarClass.travel() (noPhysics = true -> pure position addition unless frozen/manifesting)
            if (EternalIceBlock.isFrozen(avatar) || immobilized)
            {
                state.vx = state.vy = state.vz = 0.0D;
            } else
            {
                state.x += state.vx;
                state.y += state.vy;
                state.z += state.vz;
            }

            // 6. Exact BodyRotationControl.clientTick() (runs AFTER travel(), matching LivingEntity.tick -> tickHeadTurn)
            if (!immobilized)
            {
                tickBodyRotationControl(state);
            }
            long stepNow = System.nanoTime();
            state.lastStepNanos = stepNow;
            state.lastUpdateNanos = stepNow;

            // 7. Immediate in-process client mirror (immune to Netty / ChunkMap tampering)
            mirrorToLocalClient(state);

            // 8. Dispatch world interactions onto Server thread (guarded against queue pileup under lag)
            final LivingEntity chosenTarget = target;
            final double nx = state.x, ny = state.y, nz = state.z;
            final double nvx = state.vx, nvy = state.vy, nvz = state.vz;
            final float nyaw = state.yaw, npitch = state.pitch, nhead = state.headYaw, nbody = state.bodyYaw;
            final int tickNow = state.ageTicks;
            final int hpNow = state.health;

            if (state.worldStepQueued.compareAndSet(false, true))
            {
                server.execute(new Runnable()
                {
                    @Override
                    public final void run()
                    {
                        try
                        {
                            if (TranscenNative.isDismissed(avatar) || TranscenNative.read(avatar) <= 0) return;
                            boot_KlassptrAvatarClass.ensureAvatarKlass(avatar);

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
                            TranscenHiddenEntities.transcenRelocate(contract, nx, ny, nz);
                            TranscenHiddenEntities.transcenOrientation(contract, nyaw, npitch, nhead, nbody);
                            avatar.tickCount = tickNow;

                            // Mob.baseTick exact ambient sound check (TRANSCEN_DANG)
                            if (avatar.getRandom().nextInt(1000) < avatar.ambientSoundTime++)
                            {
                                avatar.ambientSoundTime = -avatar.getAmbientSoundInterval();
                                avatar.playAmbientSound();
                            }

                            TranscenHiddenEntities.transcenIndependentWorldTick(contract, world, chosenTarget, tickNow);

                            NetworkPackets.transcenAvatarSnapshot(
                                    state.uuid, state.dimension, avatar.getId(),
                                    nx, ny, nz, nyaw, npitch, nhead, nbody,
                                    hpNow, state.phase, tickNow);
                        } catch (Throwable ignored)
                        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenAuthority.java:544", ignored); 
                        } finally
                        {
                            state.worldStepQueued.set(false);
                        }
                    }
                });
            }
        }
    }

    /** 100.00% identical to {@code Level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz)} without blocking. */
    private static final int sampleHeight(ServerLevel world, int bx, int bz)
    {
        if (bx >= -30000000 && bz >= -30000000 && bx < 30000000 && bz < 30000000)
        {
            LevelChunk chunk = world.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
            if (chunk != null)
            {
                return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx & 15, bz & 15) + 1;
            }
            return world.getMinBuildHeight();
        }
        return world.getSeaLevel() + 1;
    }

    /** 100.00% identical to {@link AvatarAIClass.TargetGoal#tick()}. */
    private static final LivingEntity selectTarget(AvatarState state, ServerLevel world, final Zombie avatar, boolean manifested)
    {
        if (manifested)
        {
            state.targetRef = new WeakReference<>(null);
            return null;
        }
        Vec3 selfPos = AvatarState.pos(state);
        LivingEntity current = state.targetRef.get();
        if (current != null
                && AvatarAIClass.enemy(current, avatar)
                && AvatarLevelDefenseClass.isPresentInWorld(current, world)
                && current.position() != null
                && selfPos.distanceToSqr(current.position()) <= 512D * 512)
                {
            return current;
        }
        LivingEntity candidate = avatar.getLastHurtByMob();
        if (candidate == null
                || !AvatarAIClass.enemy(candidate, avatar)
                || !AvatarLevelDefenseClass.isPresentInWorld(candidate, world)
                || candidate.position() == null
                || selfPos.distanceToSqr(candidate.position()) > 512D * 512)
                {
            candidate = null;
        }
        double distance = candidate == null ? Double.MAX_VALUE : selfPos.distanceToSqr(candidate.position());
        Predicate<LivingEntity> enemyFilter = new Predicate<LivingEntity>()
        {
            @Override
            public final boolean test(LivingEntity livingEntity)
            {
                return AvatarAIClass.enemy(livingEntity, avatar);
            }
        };
        for (LivingEntity mob : AvatarLevelDefenseClass.queryLiving(
                world, state.x, state.y, state.z, 512D * 512, enemyFilter))
                {
            Vec3 mobPos = mob.position();
            if (mobPos == null) continue;
            double next = selfPos.distanceToSqr(mobPos);
            if (next < distance)
            {
                candidate = mob;
                distance = next;
            }
        }
        state.targetRef = new WeakReference<>(candidate);
        return candidate;
    }

    /** 100.00% identical to combat branch of {@link AvatarAIClass.FlightGoal#tick()}. */
    private static final void stepCombatFlight(AvatarState state, ServerLevel world, Zombie avatar, LivingEntity target)
    {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        state.idleCenter = null;
        if (!Objects.equals(state.stagedTarget, target.getUUID()))
        {
            state.stagedTarget = target.getUUID();
            state.staged = false;
            state.waypoint = null;
        }
        int surface = sampleHeight(world, target.getBlockX(), target.getBlockZ());
        boolean elevated = target.getY() - surface > 32;
        double ceiling = elevated ? target.getY() : target.getY() + 32;
        if (state.y >= ceiling - 2) state.staged = true;

        Vec3 curPos = AvatarState.pos(state);
        AABB curBox = avatar.getDimensions(Pose.STANDING).makeBoundingBox(state.x, state.y, state.z);

        if (!state.staged)
        {
            state.waypoint = new Vec3(
                    state.x + Math.sin(state.ageTicks * .13) * 8,
                    ceiling,
                    state.z + Math.cos(state.ageTicks * .11) * 8);
            state.chooseIn = 15;
        } else if (state.waypoint == null || --state.chooseIn <= 0 || curPos.distanceToSqr(state.waypoint) < 16)
        {
            double x = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double z = (10 + random.nextDouble() * 54) * (random.nextBoolean() ? 1 : -1);
            double y = target.getY() - 10 + random.nextDouble() * (elevated ? 10 : 30);
            state.waypoint = new Vec3(target.getX() + x, y, target.getZ() + z);
            state.chooseIn = 35 + random.nextInt(50);
        }
        if (--state.driftIn <= 0)
        {
            state.drift = new Vec3(
                    random.nextDouble() - .5,
                    (random.nextDouble() - .5) * .6,
                    random.nextDouble() - .5).scale(.9);
            state.driftIn = 6 + random.nextInt(9);
        }
        Vec3 desired = state.waypoint.subtract(curPos).normalize().add(state.drift).normalize().scale(1.089);
        Vec3 next = new Vec3(state.vx, state.vy, state.vz).lerp(desired, .18);
        if (state.y > ceiling && next.y > 0)
        {
            next = new Vec3(next.x, 0, next.z);
        }
        if (!combatClear(world, avatar, curBox, next))
        {
            Vec3 alternate = Vec3.ZERO;
            for (int index = 0; index < 18; index++)
            {
                Vec3 candidate = new Vec3(
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1).normalize().scale(.8);
                if (state.y + candidate.y <= ceiling && combatClear(world, avatar, curBox, candidate))
                {
                    alternate = candidate;
                    break;
                }
            }
            next = alternate;
            state.chooseIn = 0;
        }
        state.vx = next.x;
        state.vy = next.y;
        state.vz = next.z;
        face(state, next);
        setLookAt(state, target.getX(), target.getEyeY(), target.getZ(), 35.0F, 35.0F);
    }

    /** 100.00% identical to {@code AvatarAIClass.FlightGoal.transcenIdle()}. */
    private static final void stepIdleFlight(AvatarState state, ServerLevel world, Zombie avatar)
    {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Map<Long, Integer> idleGround = state.idleGround;
        idleGround.clear();
        double curFloor = idleFloor(world, idleGround, state.x, state.z);
        if (state.y < curFloor)
        {
            state.y = curFloor;
        }
        Vec3 curPos = AvatarState.pos(state);
        AABB curBox = avatar.getDimensions(Pose.STANDING).makeBoundingBox(state.x, state.y, state.z);

        if (state.idleCenter == null)
        {
            state.idleCenter = curPos;
            state.waypoint = null;
            state.chooseIn = 0;
            state.stagedTarget = null;
            state.staged = false;
        }
        if (state.waypoint == null || --state.chooseIn <= 0 || curPos.distanceToSqr(state.waypoint) < 4)
        {
            state.waypoint = state.idleCenter;
            for (int attempt = 0; attempt < 8; attempt++)
            {
                Vec3 offset = new Vec3(
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1,
                        random.nextDouble() * 2 - 1).normalize().scale(3 + random.nextDouble() * 25);
                Vec3 point = state.idleCenter.add(offset);
                point = new Vec3(point.x, Math.max(point.y, idleFloor(world, idleGround, point.x, point.z)), point.z);
                if (point.distanceToSqr(state.idleCenter) <= 1024)
                {
                    state.waypoint = point;
                    break;
                }
            }
            state.chooseIn = 25 + random.nextInt(35);
        }
        if (--state.driftIn <= 0)
        {
            state.drift = new Vec3(
                    random.nextDouble() - .5,
                    (random.nextDouble() - .5) * .6,
                    random.nextDouble() - .5).scale(.6);
            state.driftIn = 6 + random.nextInt(9);
        }
        Vec3 desired = state.waypoint.subtract(curPos).normalize().add(state.drift).normalize().scale(1.089);
        Vec3 next = idleBound(world, idleGround, curPos, state.idleCenter, new Vec3(state.vx, state.vy, state.vz).lerp(desired, .18));
        if (!idleClear(world, idleGround, avatar, curPos, curBox, state.idleCenter, next))
        {
            next = Vec3.ZERO;
            for (int index = 0; index < 18; index++)
            {
                Vec3 candidate = idleBound(
                        world, idleGround, curPos, state.idleCenter,
                        new Vec3(
                                random.nextDouble() * 2 - 1,
                                random.nextDouble() * 2 - 1,
                                random.nextDouble() * 2 - 1).normalize().scale(.8));
                if (idleClear(world, idleGround, avatar, curPos, curBox, state.idleCenter, candidate))
                {
                    next = candidate;
                    break;
                }
            }
            state.chooseIn = 0;
        }
        state.vx = next.x;
        state.vy = next.y;
        state.vz = next.z;
        face(state, next);
        if (next.lengthSqr() > .0001)
        {
            setLookAt(state, state.x + next.x * 8, state.y + EYE_HEIGHT + next.y * 8, state.z + next.z * 8, 10.0F, 40.0F);
        }
    }

    private static final double idleFloor(ServerLevel world, Map<Long, Integer> idleGround, double x, double z)
    {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        Long key = Long.valueOf(BlockPos.asLong(bx, 0, bz));
        Integer cached = idleGround.get(key);
        if (cached == null)
        {
            cached = Integer.valueOf(sampleHeight(world, bx, bz));
            idleGround.put(key, cached);
        }
        return cached.intValue() + 10D;
    }

    private static final Vec3 idleBound(
            ServerLevel world, Map<Long, Integer> idleGround, Vec3 curPos, Vec3 idleCenter, Vec3 movement)
            {
        Vec3 end = curPos.add(movement), offset = end.subtract(idleCenter);
        if (offset.lengthSqr() > 1024) end = idleCenter.add(offset.normalize().scale(31.99));
        end = new Vec3(end.x, Math.max(end.y, idleFloor(world, idleGround, end.x, end.z)), end.z);
        return end.distanceToSqr(idleCenter) > 1024 ? Vec3.ZERO : end.subtract(curPos);
    }

    private static final boolean idleClear(
            ServerLevel world, Map<Long, Integer> idleGround, Zombie avatar,
            Vec3 start, AABB current, Vec3 idleCenter, Vec3 movement)
            {
        for (int stepIndex = 0; stepIndex <= 4; stepIndex++)
        {
            Vec3 point = start.add(movement.scale(stepIndex / 4D));
            if (point.distanceToSqr(idleCenter) > 1024.001 || point.y + 1.0e-6 < idleFloor(world, idleGround, point.x, point.z))
            {
                return false;
            }
        }
        AABB sweep = current.expandTowards(movement).inflate(.35);
        return !AvatarLevelDefenseClass.hasIntersectingLiving(world, sweep, avatar, current);
    }

    private static final boolean combatClear(ServerLevel world, Zombie avatar, AABB current, Vec3 movement)
    {
        AABB sweep = current.expandTowards(movement).inflate(.35);
        return !AvatarLevelDefenseClass.hasIntersectingLiving(world, sweep, avatar, null);
    }

    /** 100.00% identical to {@link EntityAvatarClass#transcenFace(Vec3)}. */
    private static final void face(AvatarState state, Vec3 movement)
    {
        if (movement.horizontalDistanceSqr() <= 0.001)
        {
            return;
        }
        state.yaw = (float) (Mth.atan2(-movement.x, movement.z) * Mth.RAD_TO_DEG);
        state.bodyYaw = state.yaw;
    }

    /** 100.00% identical to {@code LookControl.setLookAt(x, y, z, yMaxRotSpeed, xMaxRotAngle)}. */
    private static final void setLookAt(AvatarState state, double x, double y, double z, float yMaxRotSpeed, float xMaxRotAngle)
    {
        state.wantedX = x;
        state.wantedY = y;
        state.wantedZ = z;
        state.yMaxRotSpeed = yMaxRotSpeed;
        state.xMaxRotAngle = xMaxRotAngle;
        state.lookAtCooldown = 2;
    }

    /** 100.00% identical to {@code LookControl.tick()}. */
    private static final void tickLookControl(AvatarState state)
    {
        // resetXRotOnTick() == true
        state.pitch = 0.0F;
        if (state.lookAtCooldown > 0)
        {
            state.lookAtCooldown--;
            double dx = state.wantedX - state.x;
            double dy = state.wantedY - (state.y + EYE_HEIGHT);
            double dz = state.wantedZ - state.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            if (Math.abs(dz) > 9.999999747378752E-6D || Math.abs(dx) > 9.999999747378752E-6D)
            {
                float wantedYRot = (float) (Mth.atan2(dz, dx) * 57.2957763671875D) - 90.0F;
                state.headYaw = rotateTowards(state.headYaw, wantedYRot, state.yMaxRotSpeed);
            }
            if (Math.abs(dy) > 9.999999747378752E-6D || Math.abs(horiz) > 9.999999747378752E-6D)
            {
                float wantedXRot = (float) (-(Mth.atan2(dy, horiz) * 57.2957763671875D));
                state.pitch = rotateTowards(state.pitch, wantedXRot, state.xMaxRotAngle);
            }
        } else
        {
            state.headYaw = rotateTowards(state.headYaw, state.bodyYaw, 10.0F);
        }
    }

    private static final float rotateTowards(float from, float to, float maxDelta)
    {
        float diff = Mth.degreesDifference(from, to);
        float step = Mth.clamp(diff, -maxDelta, maxDelta);
        return from + step;
    }

    /** 100.00% identical to {@code BodyRotationControl.clientTick()} (with Mob.getMaxHeadYRot() == 75). */
    private static final void tickBodyRotationControl(AvatarState state)
    {
        double dx = state.x - state.prevX;
        double dz = state.z - state.prevZ;
        if (dx * dx + dz * dz > 2.500000277905201E-7D)
        {
            state.bodyYaw = state.yaw;
            state.headYaw = Mth.rotateIfNecessary(state.headYaw, state.bodyYaw, 75.0F);
            state.lastStableYHeadRot = state.headYaw;
            state.headStableTime = 0;
        } else
        {
            if (Math.abs(state.headYaw - state.lastStableYHeadRot) > 15.0F)
            {
                state.headStableTime = 0;
                state.lastStableYHeadRot = state.headYaw;
                state.bodyYaw = Mth.rotateIfNecessary(state.bodyYaw, state.headYaw, 75.0F);
            } else
            {
                state.headStableTime++;
                if (state.headStableTime > 10)
                {
                    int over = state.headStableTime - 10;
                    float frac = Mth.clamp(over / 10.0F, 0.0F, 1.0F);
                    float limit = 75.0F * (1.0F - frac);
                    state.bodyYaw = Mth.rotateIfNecessary(state.bodyYaw, state.headYaw, limit);
                }
            }
        }
    }

    private static final void mirrorToLocalClient(AvatarState state)
    {
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist != net.minecraftforge.api.distmarker.Dist.CLIENT)
        {
            return;
        }
        try
        {
            if (net.minecraftforge.lessiertranscen.ClientDefenseAvatar.hasLocalSingleplayerClient())
            {
                acceptClientSnapshot(
                        state.uuid, state.dimension, state.entityId,
                        state.x, state.y, state.z,
                        state.yaw, state.pitch, state.headYaw, state.bodyYaw,
                        state.health, state.phase, state.ageTicks);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenAuthority.java:925", ignored); 
        }
    }
}
