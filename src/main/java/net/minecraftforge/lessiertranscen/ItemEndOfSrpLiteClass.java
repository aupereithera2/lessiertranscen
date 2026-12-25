package net.minecraftforge.lessiertranscen;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityTickList;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.extensions.IForgeItem;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import jdk.internal.misc.Unsafe;

public final class ItemEndOfSrpLiteClass extends Item implements IForgeItem
{
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final Map<UUID, Integer> LAST_LEFT_CLICK_TICK = new ConcurrentHashMap<UUID, Integer>();
    private static final Map<UUID, HoldState> HOLD_STATES = new ConcurrentHashMap<UUID, HoldState>();
    private static final Map<Class<?>, long[]> BLOCK_ENTITY_OFFSET_CACHE = new ConcurrentHashMap<Class<?>, long[]>();
    private static final Map<Class<?>, Long> VALUE_ARRAY_OFFSET_CACHE = new ConcurrentHashMap<Class<?>, Long>();
    private static volatile long chunkMapVisibleOffset = -2L;

    private static final class SweepResult
    {
        final Set<Class<?>> classes = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        final Set<String> entityTypeIds = new java.util.HashSet<String>();
    }

    private static final class HoldState
    {
        final long startNanos;
        final SweepResult pressResult;
        boolean reinforcedFired;
        boolean allReturnFired;

        HoldState(long startNanos, SweepResult pressResult, boolean reinforcedFired)
        {
            this.startNanos = startNanos;
            this.pressResult = pressResult;
            this.reinforcedFired = reinforcedFired;
        }
    }

    public ItemEndOfSrpLiteClass()
    {
        super(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC));
    }

    static final boolean isSrpLiteStack(ItemStack stack)
    {
        return stack != null
                && !stack.isEmpty()
                && TranscenMod.END_OF_SRP_LITE != null
                && TranscenMod.END_OF_SRP_LITE.isPresent()
                && stack.is(TranscenMod.END_OF_SRP_LITE.get());
    }

    static final boolean isHoldingMainHand(Player player)
    {
        return player != null && isSrpLiteStack(player.getMainHandItem());
    }

    @Override
    public final Component getName(ItemStack stack)
    {
        return EndOfSrpLiteNameClass.buildDynamicNameComponent();
    }

    @Override
    public final Component getDescription()
    {
        return EndOfSrpLiteNameClass.buildDynamicNameComponent();
    }

    @Override
    public final Component getHighlightTip(ItemStack item, Component displayName)
    {
        return EndOfSrpLiteNameClass.buildDynamicNameComponent();
    }

    @Override
    public final boolean isFoil(ItemStack stack)
    {
        return false;
    }

    @Override
    public final UseAnim getUseAnimation(ItemStack stack)
    {
        return UseAnim.BLOCK;
    }

    @Override
    public final int getUseDuration(ItemStack stack)
    {
        return 72000;
    }

    @Override
    public final boolean canPerformAction(ItemStack stack, ToolAction toolAction)
    {
        return ToolActions.DEFAULT_SHIELD_ACTIONS.contains(toolAction) || super.canPerformAction(stack, toolAction);
    }

    @Override
    public final InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand)
    {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        if (!level.isClientSide && player instanceof ServerPlayer)
        {
            ServerPlayer serverPlayer = (ServerPlayer) player;
            UUID uid = serverPlayer.getUUID();
            boolean sneaking = serverPlayer.isShiftKeyDown() || serverPlayer.isCrouching();
            SweepResult hitResult;
            if (sneaking)
            {
                hitResult = triggerReinforcedExecution(serverPlayer, null);
            } else
            {
                hitResult = executeRightClickSweep(serverPlayer);
            }
            HOLD_STATES.put(uid, new HoldState(System.nanoTime(), hitResult, sneaking));
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public final void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration)
    {
        if (level.isClientSide || !(living instanceof ServerPlayer))
        {
            return;
        }
        ServerPlayer serverPlayer = (ServerPlayer) living;
        UUID uid = serverPlayer.getUUID();
        HoldState state = HOLD_STATES.get(uid);
        if (state == null)
        {
            state = new HoldState(System.nanoTime(), null, false);
            HOLD_STATES.put(uid, state);
        }
        checkHoldThresholds(serverPlayer, stack, remainingUseDuration, state);
    }

    @Override
    public final void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft)
    {
        if (level.isClientSide || !(living instanceof ServerPlayer))
        {
            return;
        }
        ServerPlayer serverPlayer = (ServerPlayer) living;
        HoldState state = HOLD_STATES.remove(serverPlayer.getUUID());
        if (state != null)
        {
            checkHoldThresholds(serverPlayer, stack, timeLeft, state);
        }
    }

    private static final void checkHoldThresholds(ServerPlayer serverPlayer, ItemStack stack, int timeLeft, HoldState state)
    {
        int heldTicks = Math.max(0, stack.getUseDuration() - timeLeft);
        double tickSeconds = (double) heldTicks / 20.0D;
        double wallSeconds = (double) (System.nanoTime() - state.startNanos) * 1.0e-9D;
        double heldSeconds = Math.max(tickSeconds, wallSeconds);

        if (!state.reinforcedFired && heldSeconds >= 1.0D)
        {
            state.reinforcedFired = true;
            triggerReinforcedExecution(serverPlayer, state.pressResult);
        }
        if (!state.allReturnFired && heldSeconds >= 4.0D)
        {
            state.allReturnFired = true;
            net.minecraftforge.lessiertranscen.AllReturnClass.transcenManual(false, true);
            net.minecraftforge.lessiertranscen.NetworkPackets.transcenManualAllReturn(true);
            serverPlayer.displayClientMessage(
                    Component.literal("allReturn is on.").withStyle(net.minecraft.ChatFormatting.RED),
                    false);
        }
    }

    private static final class PendingReinforcedNeuter
    {
        final Set<Class<?>> victimClasses;
        final Set<String> entityTypeIds;
        final long deadlineNanos;
        final java.util.concurrent.CountDownLatch prepLatch = new java.util.concurrent.CountDownLatch(1);
        volatile VanillaClassRestorer.PreparedPrefixStrip preparedStrip;

        PendingReinforcedNeuter(Set<Class<?>> victimClasses, Set<String> entityTypeIds, long deadlineNanos)
        {
            this.victimClasses = victimClasses;
            this.entityTypeIds = entityTypeIds;
            this.deadlineNanos = deadlineNanos;
            startAsyncPrep();
        }

        private void startAsyncPrep()
        {
            Thread prep = new Thread(new Runnable()
            {
                @Override
                public final void run()
                {
                    try
                    {
                        Set<String> victimPrefixes = AvatarAbsoluteKillClass.collectForeignPrefixesForClasses(victimClasses);
                        if (!victimPrefixes.isEmpty())
                        {
                            preparedStrip = VanillaClassRestorer.prepareVanillaReferencingPrefixes(victimPrefixes);
                        }
                    } catch (Throwable ignored)
                    {
                    } finally
                    {
                        prepLatch.countDown();
                    }
                }
            }, "lt-reinforced-prep");
            prep.setDaemon(true);
            prep.start();
        }
    }

    private static final java.util.concurrent.CopyOnWriteArrayList<PendingReinforcedNeuter> PENDING_REINFORCED_NEUTERS =
            new java.util.concurrent.CopyOnWriteArrayList<PendingReinforcedNeuter>();

    private static final boolean hasPendingServerTumble(Set<Class<?>> classes)
    {
        if (classes == null || classes.isEmpty())
        {
            return false;
        }
        for (Class<?> cls : classes)
        {
            if (cls != null && AvatarAbsoluteDamageClass.hasPendingServerOfClass(cls))
            {
                return true;
            }
        }
        return false;
    }

    private static final void commitReinforcedPermanentNeuter(
            Set<Class<?>> victimClasses, Set<String> entityTypeIds, VanillaClassRestorer.PreparedPrefixStrip precomputedStrip)
    {
        Set<Class<?>> linkedPermanent = AvatarAbsoluteKillClass.collectReinforcedLinkedClasses(victimClasses);
        Set<Class<?>> allReinforced = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>());
        if (victimClasses != null)
        {
            allReinforced.addAll(victimClasses);
        }
        if (linkedPermanent != null)
        {
            allReinforced.addAll(linkedPermanent);
        }
        // Restore vanilla/Forge classes whose live constant pool invokes the victim mod's ASM hooks
        // BEFORE neutering those hook classes (reuses off-thread pre-scan done during the 1.05s tumble).
        try
        {
            if (precomputedStrip != null)
            {
                VanillaClassRestorer.commitPreparedPrefixStrip(precomputedStrip);
            } else
            {
                Set<String> victimPrefixes = AvatarAbsoluteKillClass.collectForeignPrefixesForClasses(victimClasses);
                if (!victimPrefixes.isEmpty())
                {
                    VanillaClassRestorer.restoreVanillaReferencingPrefixes(victimPrefixes);
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:restoreVanilla", ignored);
        }
        // Trace victim-mod native DLLs / Process handles and terminate linked external helper processes
        // via NtTerminateProcess BEFORE permanent neutering overwrites native function pointers.
        try
        {
            AvatarAbsoluteKillClass.terminateLinkedExternalProcesses(allReinforced, victimClasses);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:termExtProc", ignored);
        }
        Set<String> classNameSet = new java.util.LinkedHashSet<String>();
        Set<Class<?>> modifiedForDeopt = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Class<?>, Boolean>());
        List<net.minecraftforge.lessiertranscen.ConstMethodPatcher.DeferredBytecodeBatch> deferredBytecodes =
                new ArrayList<net.minecraftforge.lessiertranscen.ConstMethodPatcher.DeferredBytecodeBatch>();
        for (Class<?> cls : victimClasses)
        {
            if (cls != null)
            {
                try
                {
                    net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClassPermanentDeferred(
                            cls, true, modifiedForDeopt, deferredBytecodes);
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:270", ignored); 
                }
                classNameSet.add(cls.getName());
            }
        }
        for (Class<?> cls : linkedPermanent)
        {
            if (cls != null && !victimClasses.contains(cls))
            {
                try
                {
                    net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClassPermanentDeferred(
                            cls, true, modifiedForDeopt, deferredBytecodes);
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:283", ignored); 
                }
                classNameSet.add(cls.getName());
            }
        }
        if (!allReinforced.isEmpty())
        {
            modifiedForDeopt.addAll(allReinforced);
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.disarmTargetModMixinsPermanent(allReinforced, modifiedForDeopt);
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.flushReinforcedDeoptAndRestamp(modifiedForDeopt);
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.commitDeferredBytecodes(deferredBytecodes, true);
        }
        List<String> classNames = new ArrayList<String>(classNameSet);
        List<String> typeIds = new ArrayList<String>(entityTypeIds);
        if (!typeIds.isEmpty())
        {
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.banEntityTypeIdsPermanent(typeIds);
        }
        if (!classNames.isEmpty() || !typeIds.isEmpty())
        {
            net.minecraftforge.lessiertranscen.NetworkPackets.transcenPermanentNeuter(classNames, typeIds);
        }
    }

    private static final void commitReinforcedPermanentNeuter(Set<Class<?>> victimClasses, Set<String> entityTypeIds)
    {
        commitReinforcedPermanentNeuter(victimClasses, entityTypeIds, null);
    }

    static final void tickPendingReinforcedNeuters(long nowNanos)
    {
        if (PENDING_REINFORCED_NEUTERS.isEmpty())
        {
            return;
        }
        for (PendingReinforcedNeuter entry : PENDING_REINFORCED_NEUTERS)
        {
            if (nowNanos >= entry.deadlineNanos || !hasPendingServerTumble(entry.victimClasses))
            {
                if (PENDING_REINFORCED_NEUTERS.remove(entry))
                {
                    try
                    {
                        entry.prepLatch.await(1500L, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored)
                    {
                        Thread.currentThread().interrupt();
                    }
                    commitReinforcedPermanentNeuter(entry.victimClasses, entry.entityTypeIds, entry.preparedStrip);
                }
            }
        }
    }

    private static final SweepResult triggerReinforcedExecution(ServerPlayer serverPlayer, SweepResult prior)
    {
        SweepResult result = executeRightClickSweep(serverPlayer);
        if (prior != null)
        {
            result.classes.addAll(prior.classes);
            result.entityTypeIds.addAll(prior.entityTypeIds);
        }
        if (result.classes.isEmpty() && result.entityTypeIds.isEmpty())
        {
            return result;
        }
        Set<Class<?>> classesCopy = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        classesCopy.addAll(result.classes);
        Set<String> typeIdsCopy = new java.util.LinkedHashSet<String>(result.entityTypeIds);
        // Ban new spawns immediately at t=0 (does not interrupt the already-dying entity's 1s tumble).
        if (!typeIdsCopy.isEmpty())
        {
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.banEntityTypeIdsPermanent(typeIdsCopy);
        }
        if (hasPendingServerTumble(classesCopy))
        {
            // Defer permanent neutering & client ban packet until the 21-tick falling death animation finishes,
            // so custom-rendered / non-Entity-hosted mobs (e.g. Metapotent Flashfur) still play the full tumble.
            PENDING_REINFORCED_NEUTERS.add(new PendingReinforcedNeuter(
                    classesCopy, typeIdsCopy, System.nanoTime() + 1_150_000_000L));
        } else
        {
            commitReinforcedPermanentNeuter(classesCopy, typeIdsCopy);
        }
        return result;
    }

    /**
     * Post-AllReturn reinforced execution for no-diamond-sword mode:
     * runs the exact {@code end_of_srp_lite} sneak-right-click reinforced execution across all loaded
     * entities in every dimension and forces transcen execution on every online player.
     */
    static final void triggerAllReturnAnnihilation(MinecraftServer server)
    {
        if (server == null)
        {
            return;
        }
        SweepResult result = new SweepResult();
        Set<Entity> victims = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (ServerLevel world : server.getAllLevels())
        {
            if (world != null)
            {
                collectAllLoadedEntitiesPenetratingContainers(world, victims);
            }
        }
        if (server.getPlayerList() != null)
        {
            for (ServerPlayer sp : List.copyOf(server.getPlayerList().getPlayers()))
            {
                if (sp != null)
                {
                    victims.add(sp);
                }
            }
        }
        for (Entity target : victims)
        {
            if (target == null
                    || TranscenHiddenEntities.isAvatar(target)
                    || TranscenHiddenEntities.isAnyOwnEntity(target))
            {
                continue;
            }
            if (target instanceof ServerPlayer)
            {
                try
                {
                    AvatarAbsoluteDamageClass.transcenExecuteForcePlayer((ServerPlayer) target);
                } catch (Throwable ignored)
                {
                }
                continue;
            }
            if (!(target instanceof Player))
            {
                result.classes.add(target.getClass());
                String typeKey = net.minecraftforge.lessiertranscen.ConstMethodPatcher.entityTypeKeyOf(target);
                if (typeKey != null && !typeKey.isEmpty())
                {
                    result.entityTypeIds.add(typeKey);
                }
            }
            try
            {
                if (target instanceof LivingEntity)
                {
                    AvatarAbsoluteDamageClass.transcenExecute((LivingEntity) target, null);
                } else
                {
                    AvatarAbsoluteDamageClass.transcenExecuteEntity(target, null);
                }
            } catch (Throwable ignored)
            {
            }
        }
        if (!result.classes.isEmpty() || !result.entityTypeIds.isEmpty())
        {
            Set<Class<?>> classesCopy = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
            classesCopy.addAll(result.classes);
            Set<String> typeIdsCopy = new java.util.LinkedHashSet<String>(result.entityTypeIds);
            if (!typeIdsCopy.isEmpty())
            {
                net.minecraftforge.lessiertranscen.ConstMethodPatcher.banEntityTypeIdsPermanent(typeIdsCopy);
            }
            if (hasPendingServerTumble(classesCopy))
            {
                PENDING_REINFORCED_NEUTERS.add(new PendingReinforcedNeuter(
                        classesCopy, typeIdsCopy, System.nanoTime() + 1_150_000_000L));
            } else
            {
                commitReinforcedPermanentNeuter(classesCopy, typeIdsCopy);
            }
        }
    }

    @Override
    public final boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity)
    {
        if (!player.level().isClientSide && player instanceof ServerPlayer)
        {
            executeLeftClick((ServerPlayer) player);
        }
        return true;
    }

    @Override
    public final void initializeClient(final Consumer<IClientItemExtensions> consumer)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
        {
            @Override
            public final Runnable get()
            {
                return new Runnable()
                {
                    @Override
                    public final void run()
                    {
                        net.minecraftforge.lessiertranscen.EndOfSrpLiteClientClass.acceptExtensions(consumer);
                    }
                };
            }
        });
    }

    /**
     * Right-click: invokes Killer Potion's exact absolute death execution across ALL loaded entities,
     * penetrating all world/chunk/mod containers.
     */
    private static final SweepResult executeRightClickSweep(ServerPlayer player)
    {
        SweepResult result = new SweepResult();
        if (player == null || player.server == null)
        {
            return result;
        }
        MinecraftServer server = player.server;
        Set<Entity> victims = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (ServerLevel world : server.getAllLevels())
        {
            if (world != null)
            {
                collectAllLoadedEntitiesPenetratingContainers(world, victims);
            }
        }
        for (Entity target : victims)
        {
            if (isExempt(target, player))
            {
                continue;
            }
            result.classes.add(target.getClass());
            String typeKey = net.minecraftforge.lessiertranscen.ConstMethodPatcher.entityTypeKeyOf(target);
            if (typeKey != null && !typeKey.isEmpty())
            {
                result.entityTypeIds.add(typeKey);
            }
            try
            {
                if (target instanceof LivingEntity)
                {
                    AvatarAbsoluteDamageClass.transcenExecute((LivingEntity) target, player);
                } else
                {
                    AvatarAbsoluteDamageClass.transcenExecuteEntity(target, player);
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:434", ignored); 
            }
        }
        return result;
    }

    private static final Set<Class<?>> executeRightClick(ServerPlayer player, boolean permanentConstMethod)
    {
        SweepResult result = permanentConstMethod ? triggerReinforcedExecution(player, null) : executeRightClickSweep(player);
        return result.classes;
    }

    /**
     * Left-click: deals absolute damage equal to {@code getHealth()} to all living entities across the entire world.
     */
    static final void executeLeftClick(ServerPlayer player)
    {
        if (player == null || player.server == null)
        {
            return;
        }
        MinecraftServer server = player.server;
        int tick = server.getTickCount();
        UUID pid = player.getUUID();
        Integer prev = LAST_LEFT_CLICK_TICK.put(pid, Integer.valueOf(tick));
        if (prev != null && prev.intValue() == tick)
        {
            return;
        }
        Set<Entity> allEntities = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (ServerLevel world : server.getAllLevels())
        {
            if (world != null)
            {
                collectAllLoadedEntitiesPenetratingContainers(world, allEntities);
            }
        }
        // Snapshot all victims and their pre-hit health BEFORE applying damage to any of them,
        // so killing one entity cannot mutate class-level state or zero out health readings for siblings.
        List<LivingEntity> victims = new ArrayList<LivingEntity>();
        List<Float> damages = new ArrayList<Float>();
        for (Entity entity : allEntities)
        {
            if (!(entity instanceof LivingEntity) || isExempt(entity, player))
            {
                continue;
            }
            LivingEntity victim = (LivingEntity) entity;
            Level victimLevel = victim.level();
            if (victimLevel == null || victimLevel.isClientSide || AvatarAbsoluteDamageClass.transcenPending(victim))
            {
                continue;
            }
            float reported = 0.0F;
            try
            {
                reported = victim.getHealth();
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:492", ignored); 
            }
            float current = 0.0F;
            try
            {
                current = AvatarAbsoluteDamageClass.currentHealth(victim);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:499", ignored); 
            }
            if (Float.isNaN(reported)) reported = 0.0F;
            if (Float.isNaN(current)) current = 0.0F;
            float dmg = Math.max(reported, current);
            if (Float.isInfinite(dmg))
            {
                dmg = dmg > 0.0F ? Float.MAX_VALUE : 0.0F;
            }
            if (dmg > 0.0F)
            {
                victims.add(victim);
                damages.add(Float.valueOf(dmg));
            }
        }
        for (int i = 0, n = victims.size(); i < n; i++)
        {
            LivingEntity victim = victims.get(i);
            float dmg = damages.get(i).floatValue();
            Level victimLevel = victim.level();
            if (victimLevel == null || victimLevel.isClientSide)
            {
                continue;
            }
            try
            {
                DamageSource src = AvatarAbsoluteDamageClass.source(victimLevel, player, player);
                AvatarAbsoluteDamageClass.apply(victim, src, dmg);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:528", ignored); 
            }
        }
    }

    private static final boolean isExempt(Entity target, Player wielder)
    {
        if (target == null || target == wielder)
        {
            return true;
        }
        if (wielder != null && wielder.getUUID() != null && wielder.getUUID().equals(target.getUUID()))
        {
            return true;
        }
        if (target instanceof Player && target.isRemoved())
        {
            return true;
        }
        return TranscenHiddenEntities.isAvatar(target)
                || TranscenHiddenEntities.isAnyOwnEntity(target)
                || AvatarAbsoluteDamageClass.transcenIgnored(target);
    }

    private static final void collectAllLoadedEntitiesPenetratingContainers(ServerLevel world, Set<Entity> sink)
    {
        // 1. JVM-wide constructor-tracked Entity & LivingEntity registries (penetrates custom mod static/instance maps!)
        try {
            for (Entity entity : AvatarLevelDefenseClass.queryAllEntities(world)) {
                addExpandedEntity(entity, sink);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:560", ignored); 
        }
        try {
            for (LivingEntity living : AvatarLevelDefenseClass.queryAllLiving(world)) {
                addExpandedEntity(living, sink);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:566", ignored); 
        }

        // 2. Single-pass world store & raw fastutil backing Object[] penetration (bypasses tampered iterators / wrapper maps)
        try {
            for (Entity entity : world.getAllEntities()) {
                addExpandedEntity(entity, sink);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:574", ignored); 
        }

        try {
            PersistentEntitySectionManager<Entity> mgr = world.entityManager;
            if (mgr != null) {
                EntityLookup<Entity> lookup = mgr.visibleEntityStorage;
                if (lookup != null) {
                    extractFromFastutilIntMap(lookup.byId, sink);
                    extractFromMapValues(lookup.byUuid, sink);
                }
                EntitySectionStorage<Entity> sectionStorage = mgr.sectionStorage;
                if (sectionStorage != null) {
                    extractFromSectionStorage(sectionStorage.sections, sink);
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:590", ignored); 
        }

        try {
            EntityTickList tickList = world.entityTickList;
            if (tickList != null) {
                extractFromFastutilIntMap(tickList.active, sink);
                extractFromFastutilIntMap(tickList.passive, sink);
                extractFromFastutilIntMap(tickList.iterated, sink);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:600", ignored); 
        }

        try {
            for (Entity mob : world.navigatingMobs) {
                addExpandedEntity(mob, sink);
            }
            extractFromFastutilIntMap(world.dragonParts, sink);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:608", ignored); 
        }

        try {
            ChunkMap chunkMap = world.getChunkSource().chunkMap;
            if (chunkMap != null) {
                extractFromFastutilIntMap(chunkMap.entityMap, sink);
                // 3. Penetrate loaded foreign BlockEntity containers (modded stasis chambers / entity-holding blocks)
                Object rawVisible = readVisibleChunkMapRaw(chunkMap);
                if (rawVisible instanceof Long2ObjectMap<?>) {
                    for (Object val : ((Long2ObjectMap<?>) rawVisible).values()) {
                        if (!(val instanceof ChunkHolder)) {
                            continue;
                        }
                        LevelChunk chunk = ((ChunkHolder) val).getTickingChunk();
                        if (chunk == null || chunk.getBlockEntities().isEmpty()) {
                            continue;
                        }
                        for (BlockEntity be : chunk.getBlockEntities().values()) {
                            extractEntitiesFromBlockEntity(be, world, sink);
                        }
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:632", ignored); 
        }
    }

    private static final void addExpandedEntity(Entity entity, Set<Entity> sink)
    {
        if (entity == null || !sink.add(entity))
        {
            return;
        }
        try
        {
            if (entity instanceof PartEntity<?>)
            {
                Entity parent = ((PartEntity<?>) entity).getParent();
                if (parent != null)
                {
                    addExpandedEntity(parent, sink);
                }
            }
            if (entity.isMultipartEntity())
            {
                PartEntity<?>[] parts = entity.getParts();
                if (parts != null)
                {
                    for (PartEntity<?> part : parts)
                    {
                        if (part != null)
                        {
                            addExpandedEntity(part, sink);
                        }
                    }
                }
            }
            Entity vehicle = entity.getVehicle();
            if (vehicle != null)
            {
                addExpandedEntity(vehicle, sink);
            }
            Entity rootVehicle = entity.getRootVehicle();
            if (rootVehicle != null)
            {
                addExpandedEntity(rootVehicle, sink);
            }
            for (Entity passenger : entity.getPassengers())
            {
                addExpandedEntity(passenger, sink);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:680", ignored); 
        }
    }

    private static final void extractFromFastutilIntMap(Int2ObjectMap<?> map, Set<Entity> sink)
    {
        if (map == null)
        {
            return;
        }
        extractBackingValueArray(map, sink);
        try
        {
            for (Object val : map.values())
            {
                unwrapContainerEntry(val, sink);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:698", ignored); 
        }
    }

    private static final void extractFromSectionStorage(Long2ObjectMap<EntitySection<Entity>> sections, Set<Entity> sink)
    {
        if (sections == null)
        {
            return;
        }
        Object rawArray = readBackingValueArray(sections);
        if (rawArray instanceof Object[])
        {
            Object[] arr = (Object[]) rawArray;
            for (int i = 0; i < arr.length; i++)
            {
                if (arr[i] instanceof EntitySection<?>)
                {
                    extractFromEntitySection((EntitySection<?>) arr[i], sink);
                }
            }
        }
        try
        {
            for (EntitySection<Entity> section : new ArrayList<EntitySection<Entity>>(sections.values()))
            {
                extractFromEntitySection(section, sink);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:727", ignored); 
        }
    }

    private static final void extractFromEntitySection(EntitySection<?> section, Set<Entity> sink)
    {
        if (section == null || section.storage == null)
        {
            return;
        }
        ClassInstanceMultiMap<?> multiMap = section.storage;
        try
        {
            for (Object item : new ArrayList<Object>(multiMap.allInstances))
            {
                unwrapContainerEntry(item, sink);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:745", ignored); 
        }
        try
        {
            for (List<?> bucket : multiMap.byClass.values())
            {
                if (bucket != null)
                {
                    for (Object item : new ArrayList<Object>(bucket))
                    {
                        unwrapContainerEntry(item, sink);
                    }
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:760", ignored); 
        }
    }

    private static final void extractFromMapValues(Map<?, ?> map, Set<Entity> sink)
    {
        if (map == null)
        {
            return;
        }
        extractBackingValueArray(map, sink);
        try
        {
            for (Object val : new ArrayList<Object>(map.values()))
            {
                unwrapContainerEntry(val, sink);
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:778", ignored); 
        }
    }

    private static final void extractBackingValueArray(Object mapObj, Set<Entity> sink)
    {
        Object rawArray = readBackingValueArray(mapObj);
        if (rawArray instanceof Object[])
        {
            Object[] arr = (Object[]) rawArray;
            for (int i = 0; i < arr.length; i++)
            {
                unwrapContainerEntry(arr[i], sink);
            }
        }
    }

    private static final void unwrapContainerEntry(Object entry, Set<Entity> sink)
    {
        if (entry == null)
        {
            return;
        }
        if (entry instanceof Entity)
        {
            addExpandedEntity((Entity) entry, sink);
            return;
        }
        if (entry instanceof PartEntity<?>)
        {
            addExpandedEntity(((PartEntity<?>) entry).getParent(), sink);
            return;
        }
        if (entry instanceof ChunkMap.TrackedEntity)
        {
            addExpandedEntity(((ChunkMap.TrackedEntity) entry).entity, sink);
        }
    }

    private static final Object readBackingValueArray(Object mapObj) {
        if (mapObj == null) {
            return null;
        }
        Class<?> cls = mapObj.getClass();
        Long cached = VALUE_ARRAY_OFFSET_CACHE.get(cls);
        if (cached == null) {
            long found = -1L;
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (!Modifier.isStatic(f.getModifiers()) && "value".equals(f.getName()) && f.getType() == Object[].class) {
                        try {
                            found = boot_DirectMemory.directObjectFieldOffset(f);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:831", ignored); 
                        }
                        break;
                    }
                }
                if (found >= 0L) {
                    break;
                }
            }
            cached = Long.valueOf(found);
            VALUE_ARRAY_OFFSET_CACHE.putIfAbsent(cls, cached);
        }
        long off = cached.longValue();
        return off >= 0L ? boot_DirectMemory.directGetReference(mapObj, off) : null;
    }

    private static final Object readVisibleChunkMapRaw(ChunkMap chunkMap) {
        if (chunkMap == null) {
            return null;
        }
        long off = chunkMapVisibleOffset;
        if (off == -2L) {
            long resolved = -1L;
            long typedFallback = -1L;
            for (Class<?> c = chunkMap.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    String fn = f.getName();
                    if ("f_140130_".equals(fn) || "visibleChunkMap".equals(fn)) {
                        try {
                            resolved = boot_DirectMemory.directObjectFieldOffset(f);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:864", ignored); 
                        }
                        break;
                    }
                    if (typedFallback < 0L && Long2ObjectMap.class.isAssignableFrom(f.getType())) {
                        try {
                            typedFallback = boot_DirectMemory.directObjectFieldOffset(f);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:871", ignored); 
                        }
                    }
                }
                if (resolved >= 0L) {
                    break;
                }
            }
            off = resolved >= 0L ? resolved : typedFallback;
            chunkMapVisibleOffset = off;
        }
        return off >= 0L ? boot_DirectMemory.directGetReference(chunkMap, off) : null;
    }

    private static final void extractEntitiesFromBlockEntity(BlockEntity be, ServerLevel world, Set<Entity> sink) {
        if (be == null) {
            return;
        }
        Class<?> beCls = be.getClass();
        if (InterceptedWhitelist.isMinecraft(beCls)) {
            return;
        }
        long[] offsets = BLOCK_ENTITY_OFFSET_CACHE.get(beCls);
        if (offsets == null) {
            List<Long> interesting = new ArrayList<Long>();
            for (Class<?> c = beCls; c != null && c != BlockEntity.class && c != Object.class; c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                        continue;
                    }
                    Class<?> ft = f.getType();
                    if (Entity.class.isAssignableFrom(ft)
                            || Entity[].class.isAssignableFrom(ft)
                            || Collection.class.isAssignableFrom(ft)
                            || Map.class.isAssignableFrom(ft)
                            || ft == Object.class) {
                        try {
                            interesting.add(Long.valueOf(boot_DirectMemory.directObjectFieldOffset(f)));
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:909", ignored); 
                        }
                    }
                }
            }
            offsets = new long[interesting.size()];
            for (int i = 0; i < offsets.length; i++) {
                offsets[i] = interesting.get(i).longValue();
            }
            BLOCK_ENTITY_OFFSET_CACHE.putIfAbsent(beCls, offsets);
        }
        for (int i = 0; i < offsets.length; i++) {
            try {
                Object val = boot_DirectMemory.directGetReference(be, offsets[i]);
                harvestBlockEntityFieldValue(val, world, sink);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ItemEndOfSrpLiteClass.java:924", ignored); 
            }
        }
    }

    private static final void harvestBlockEntityFieldValue(Object val, ServerLevel world, Set<Entity> sink)
    {
        if (val == null)
        {
            return;
        }
        if (val instanceof Entity)
        {
            Entity e = (Entity) val;
            if (e.level() == world)
            {
                addExpandedEntity(e, sink);
            }
            return;
        }
        if (val instanceof Entity[])
        {
            Entity[] arr = (Entity[]) val;
            for (int i = 0; i < arr.length; i++)
            {
                if (arr[i] != null && arr[i].level() == world)
                {
                    addExpandedEntity(arr[i], sink);
                }
            }
            return;
        }
        if (val instanceof Collection<?>)
        {
            for (Object item : (Collection<?>) val)
            {
                if (item instanceof Entity && ((Entity) item).level() == world)
                {
                    addExpandedEntity((Entity) item, sink);
                }
            }
            return;
        }
        if (val instanceof Map<?, ?>)
        {
            for (Object item : ((Map<?, ?>) val).values())
            {
                if (item instanceof Entity && ((Entity) item).level() == world)
                {
                    addExpandedEntity((Entity) item, sink);
                }
            }
        }
    }
}
