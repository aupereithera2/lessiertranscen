package net.minecraft.lessiertranscen.entity;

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
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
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
import sun.misc.Unsafe;

@Mod.EventBusSubscriber(modid = TranscenMod.MODID)
public final class ItemEndOfSrpLiteClass extends Item implements IForgeItem
{
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final Map<UUID, Integer> LAST_LEFT_CLICK_TICK = new ConcurrentHashMap<UUID, Integer>();
    private static final Map<UUID, HoldState> HOLD_STATES = new ConcurrentHashMap<UUID, HoldState>();
    private static final Map<Class<?>, Field[]> BLOCK_ENTITY_FIELD_CACHE = new ConcurrentHashMap<Class<?>, Field[]>();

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

    public static final boolean isSrpLiteStack(ItemStack stack)
    {
        return stack != null
                && !stack.isEmpty()
                && TranscenMod.END_OF_SRP_LITE != null
                && TranscenMod.END_OF_SRP_LITE.isPresent()
                && stack.is(TranscenMod.END_OF_SRP_LITE.get());
    }

    public static final boolean isHoldingMainHand(Player player)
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
            net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenManual(false, true);
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenManualAllReturn(true);
            serverPlayer.displayClientMessage(
                    Component.literal("allReturn is on.").withStyle(net.minecraft.ChatFormatting.RED),
                    false);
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
        List<String> classNames = new ArrayList<String>(result.classes.size());
        for (Class<?> cls : result.classes)
        {
            if (cls != null)
            {
                try
                {
                    net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClassPermanent(cls);
                } catch (Throwable ignored)
                {
                }
                classNames.add(cls.getName());
            }
        }
        List<String> typeIds = new ArrayList<String>(result.entityTypeIds);
        if (!typeIds.isEmpty())
        {
            net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.banEntityTypeIdsPermanent(typeIds);
        }
        if (!classNames.isEmpty() || !typeIds.isEmpty())
        {
            net.minecraft.lessiertranscen.network.NetworkPackets.transcenPermanentNeuter(classNames, typeIds);
        }
        return result;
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
                        net.minecraft.lessiertranscen.client.EndOfSrpLiteClientClass.acceptExtensions(consumer);
                    }
                };
            }
        });
    }

    @SubscribeEvent
    public static final void onAttackEntity(AttackEntityEvent event)
    {
        if (event == null)
        {
            return;
        }
        Player player = event.getEntity();
        if (player instanceof ServerPlayer && isHoldingMainHand(player))
        {
            executeLeftClick((ServerPlayer) player);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static final void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event)
    {
        if (event == null)
        {
            return;
        }
        Player player = event.getEntity();
        if (player instanceof ServerPlayer && isHoldingMainHand(player))
        {
            executeLeftClick((ServerPlayer) player);
        }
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
            String typeKey = net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.entityTypeKeyOf(target);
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
            {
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
    public static final void executeLeftClick(ServerPlayer player)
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
        for (Entity entity : allEntities)
        {
            if (!(entity instanceof LivingEntity) || isExempt(entity, player))
            {
                continue;
            }
            LivingEntity victim = (LivingEntity) entity;
            Level victimLevel = victim.level();
            if (victimLevel == null || victimLevel.isClientSide)
            {
                continue;
            }
            float dmg;
            try
            {
                dmg = victim.getHealth();
            } catch (Throwable failure)
            {
                dmg = AvatarAbsoluteDamageClass.currentHealth(victim);
            }
            if (Float.isNaN(dmg))
            {
                dmg = AvatarAbsoluteDamageClass.currentHealth(victim);
            }
            if (Float.isInfinite(dmg))
            {
                dmg = dmg > 0.0F ? Float.MAX_VALUE : 0.0F;
            }
            if (dmg > 0.0F)
            {
                try
                {
                    DamageSource src = AvatarAbsoluteDamageClass.source(victimLevel, player, player);
                    AvatarAbsoluteDamageClass.apply(victim, src, dmg);
                } catch (Throwable ignored)
                {
                }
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
        // 1. Standard & internal world indices via AvatarAbsoluteKillClass
        try
        {
            for (Entity entity : AvatarAbsoluteKillClass.transcenEntities(world))
            {
                addExpandedEntity(entity, sink);
            }
        } catch (Throwable ignored)
        {
        }

        // 2. JVM-wide constructor-tracked Entity & LivingEntity registries (penetrates custom mod static/instance maps!)
        try
        {
            for (Entity entity : AvatarLevelDefenseClass.queryAllEntities(world))
            {
                addExpandedEntity(entity, sink);
            }
        } catch (Throwable ignored)
        {
        }
        try
        {
            for (LivingEntity living : AvatarLevelDefenseClass.queryAllLiving(world))
            {
                addExpandedEntity(living, sink);
            }
        } catch (Throwable ignored)
        {
        }

        // 3. Direct raw-field & fastutil backing Object[] penetration (bypasses tampered iterators / wrapper maps)
        try
        {
            PersistentEntitySectionManager<Entity> mgr = world.entityManager;
            if (mgr != null)
            {
                EntityLookup<Entity> lookup = mgr.visibleEntityStorage;
                if (lookup != null)
                {
                    extractFromFastutilIntMap(lookup.byId, sink);
                    extractFromMapValues(lookup.byUuid, sink);
                }
                EntitySectionStorage<Entity> sectionStorage = mgr.sectionStorage;
                if (sectionStorage != null)
                {
                    extractFromSectionStorage(sectionStorage.sections, sink);
                }
            }
        } catch (Throwable ignored)
        {
        }

        try
        {
            EntityTickList tickList = world.entityTickList;
            if (tickList != null)
            {
                extractFromFastutilIntMap(tickList.active, sink);
                extractFromFastutilIntMap(tickList.passive, sink);
                extractFromFastutilIntMap(tickList.iterated, sink);
            }
        } catch (Throwable ignored)
        {
        }

        try
        {
            ChunkMap chunkMap = world.getChunkSource().chunkMap;
            if (chunkMap != null)
            {
                extractFromFastutilIntMap(chunkMap.entityMap, sink);
                // 4. Penetrate loaded BlockEntity containers (spawners, stasis chambers, mod entity-holding blocks)
                Object rawVisible = readNamedOrTypedFieldRaw(chunkMap, "f_140130_", "visibleChunkMap", Long2ObjectMap.class);
                if (rawVisible instanceof Long2ObjectMap<?>)
                {
                    for (Object val : ((Long2ObjectMap<?>) rawVisible).values())
                    {
                        if (!(val instanceof ChunkHolder))
                        {
                            continue;
                        }
                        LevelChunk chunk = ((ChunkHolder) val).getTickingChunk();
                        if (chunk == null)
                        {
                            continue;
                        }
                        for (BlockEntity be : chunk.getBlockEntities().values())
                        {
                            extractEntitiesFromBlockEntity(be, world, sink);
                        }
                    }
                }
            }
        } catch (Throwable ignored)
        {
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
        {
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
        {
        }
    }

    private static final void extractFromSectionStorage(Long2ObjectMap<EntitySection<Entity>> sections, Set<Entity> sink)
    {
        if (sections == null)
        {
            return;
        }
        Object rawArray = readNamedFieldRaw(sections, "value");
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
        {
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
        {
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
        {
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
        {
        }
    }

    private static final void extractBackingValueArray(Object mapObj, Set<Entity> sink)
    {
        Object rawArray = readNamedFieldRaw(mapObj, "value");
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
        if (entry instanceof ChunkMap.TrackedEntity)
        {
            addExpandedEntity(((ChunkMap.TrackedEntity) entry).entity, sink);
        }
    }

    private static final Object readNamedOrTypedFieldRaw(Object target, String srgName, String mcpName, Class<?> fallbackType)
    {
        Object v = readNamedFieldRaw(target, srgName);
        if (v != null)
        {
            return v;
        }
        v = readNamedFieldRaw(target, mcpName);
        if (v != null)
        {
            return v;
        }
        if (target == null || fallbackType == null)
        {
            return null;
        }
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass())
        {
            for (Field f : c.getDeclaredFields())
            {
                if (!Modifier.isStatic(f.getModifiers()) && fallbackType.isAssignableFrom(f.getType()))
                {
                    try
                    {
                        return UNSAFE.getObject(target, UNSAFE.objectFieldOffset(f));
                    } catch (Throwable ignored)
                    {
                    }
                }
            }
        }
        return null;
    }

    private static final Object readNamedFieldRaw(Object target, String fieldName)
    {
        if (target == null)
        {
            return null;
        }
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass())
        {
            try
            {
                Field f = c.getDeclaredField(fieldName);
                if (!Modifier.isStatic(f.getModifiers()))
                {
                    return UNSAFE.getObject(target, UNSAFE.objectFieldOffset(f));
                }
            } catch (NoSuchFieldException ignored)
            {
            } catch (Throwable ignored)
            {
                return null;
            }
        }
        return null;
    }

    private static final void extractEntitiesFromBlockEntity(BlockEntity be, ServerLevel world, Set<Entity> sink)
    {
        if (be == null)
        {
            return;
        }
        Field[] fields = BLOCK_ENTITY_FIELD_CACHE.get(be.getClass());
        if (fields == null)
        {
            List<Field> interesting = new ArrayList<Field>();
            for (Class<?> c = be.getClass(); c != null && c != BlockEntity.class && c != Object.class; c = c.getSuperclass())
            {
                for (Field f : c.getDeclaredFields())
                {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive())
                    {
                        continue;
                    }
                    Class<?> ft = f.getType();
                    if (Entity.class.isAssignableFrom(ft)
                            || Entity[].class.isAssignableFrom(ft)
                            || Collection.class.isAssignableFrom(ft)
                            || Map.class.isAssignableFrom(ft)
                            || ft == Object.class)
                    {
                        interesting.add(f);
                    }
                }
            }
            fields = interesting.toArray(new Field[0]);
            BLOCK_ENTITY_FIELD_CACHE.put(be.getClass(), fields);
        }
        for (int i = 0; i < fields.length; i++)
        {
            try
            {
                Object val = UNSAFE.getObject(be, UNSAFE.objectFieldOffset(fields[i]));
                harvestBlockEntityFieldValue(val, world, sink);
            } catch (Throwable ignored)
            {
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
