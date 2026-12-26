package net.minecraftforge.lessiertranscen;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AvatarLevelDefenseClass
{
    private AvatarLevelDefenseClass()
    {}

    // ===== merged from AvatarLevelDefenseClass =====
// -------------------------------------------------------------------------
    // Level / ClientLevel / ServerLevel high-level query call sites
    // -------------------------------------------------------------------------

    private static final ThreadLocal<Object[]> LAST_LEVEL_GETTER = ThreadLocal.withInitial(() -> new Object[2]);
    private static final void cacheThreadLocalLevel(Object getter, Level level) {
        if (getter != null) {
            Object[] pair = LAST_LEVEL_GETTER.get();
            pair[0] = getter;
            pair[1] = level;
        }
    }
    private static volatile boolean selectorOffsetsResolved;
    private static long selectorPredOff = -1L;
    private static long selectorRangeOff = -1L;
    private static long selectorPosOff = -1L;
    private static long selectorAabbOff = -1L;
    private static long selectorOrderOff = -1L;
    private static long selectorPlayerNameOff = -1L;
    private static long selectorUuidOff = -1L;
    private static long selectorTypeOff = -1L;

    static final Level resolveThreadLocalLevel(Object getter) {
        if (getter == null) {
            return null;
        }
        Object[] pair = LAST_LEVEL_GETTER.get();
        if (pair != null && pair.length >= 2 && pair[0] == getter && pair[1] instanceof Level) {
            return (Level) pair[1];
        }
        return null;
    }

    private static final void ensureSelectorOffsets() {
        if (selectorOffsetsResolved) {
            return;
        }
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(
                    net.minecraft.commands.arguments.selector.EntitySelector.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                String fn = f.getName();
                long off = boot_DirectMemory.directObjectFieldOffset(f);
                if ("predicate".equals(fn) || "f_121114_".equals(fn)) {
                    selectorPredOff = off;
                } else if ("range".equals(fn) || "f_121115_".equals(fn)) {
                    selectorRangeOff = off;
                } else if ("position".equals(fn) || "f_121116_".equals(fn)) {
                    selectorPosOff = off;
                } else if ("aabb".equals(fn) || "f_121117_".equals(fn)) {
                    selectorAabbOff = off;
                } else if ("order".equals(fn) || "f_121118_".equals(fn)) {
                    selectorOrderOff = off;
                } else if ("playerName".equals(fn) || "f_121120_".equals(fn)) {
                    selectorPlayerNameOff = off;
                } else if ("entityUUID".equals(fn) || "f_121121_".equals(fn)) {
                    selectorUuidOff = off;
                } else if ("type".equals(fn) || "f_121122_".equals(fn)) {
                    selectorTypeOff = off;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:91", ignored); 
        }
        selectorOffsetsResolved = true;
    }

    /** Rewrites {@code EntitySelector.findEntities(CommandSourceStack) / m_121160_} at the b-layer call site. */
    @SuppressWarnings("unchecked")
    public static final List selectorFindEntities(Object receiver, net.minecraft.commands.CommandSourceStack source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!(receiver instanceof net.minecraft.commands.arguments.selector.EntitySelector)) {
            return List.of();
        }
        net.minecraft.commands.arguments.selector.EntitySelector selector =
                (net.minecraft.commands.arguments.selector.EntitySelector) receiver;
        List<? extends Entity> base;
        try {
            base = selector.findEntities(source);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException syntax) {
            throw syntax;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:110", ignored); 
            base = List.of();
        }
        if (source == null || !selector.includesEntities() || selector.isSelfSelector()) {
            return base != null ? base : List.of();
        }
        ensureSelectorOffsets();
        String playerName = selectorPlayerNameOff >= 0L ? (String) boot_DirectMemory.directGetReference(selector, selectorPlayerNameOff) : null;
        if (playerName != null) {
            return base != null ? base : List.of();
        }
        UUID targetUuid = selectorUuidOff >= 0L ? (UUID) boot_DirectMemory.directGetReference(selector, selectorUuidOff) : null;
        Predicate<Entity> pred = selectorPredOff >= 0L ? (Predicate<Entity>) boot_DirectMemory.directGetReference(selector, selectorPredOff) : null;
        net.minecraft.advancements.critereon.MinMaxBounds.Doubles range = selectorRangeOff >= 0L
                ? (net.minecraft.advancements.critereon.MinMaxBounds.Doubles) boot_DirectMemory.directGetReference(selector, selectorRangeOff) : null;
        java.util.function.Function<Vec3, Vec3> posFn = selectorPosOff >= 0L
                ? (java.util.function.Function<Vec3, Vec3>) boot_DirectMemory.directGetReference(selector, selectorPosOff) : null;
        AABB selectorAabb = selectorAabbOff >= 0L ? (AABB) boot_DirectMemory.directGetReference(selector, selectorAabbOff) : null;
        java.util.function.BiConsumer<Vec3, List<? extends Entity>> order = selectorOrderOff >= 0L
                ? (java.util.function.BiConsumer<Vec3, List<? extends Entity>>) boot_DirectMemory.directGetReference(selector, selectorOrderOff) : null;
        EntityTypeTest<Entity, ?> typeTest = selectorTypeOff >= 0L
                ? (EntityTypeTest<Entity, ?>) boot_DirectMemory.directGetReference(selector, selectorTypeOff) : null;

        Vec3 origin = source.getPosition();
        if (posFn != null && origin != null) {
            try {
                origin = posFn.apply(origin);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:138", ignored); 
            }
        }
        AABB movedBox = (selectorAabb != null && origin != null) ? selectorAabb.move(origin) : null;

        List<ServerLevel> levels = new ArrayList<ServerLevel>();
        if (targetUuid == null && (selector.isWorldLimited() || movedBox != null)) {
            ServerLevel current = source.getLevel();
            if (current != null) {
                levels.add(current);
            }
        } else if (source.getServer() != null) {
            for (ServerLevel lvl : source.getServer().getAllLevels()) {
                if (lvl != null) {
                    levels.add(lvl);
                }
            }
        } else if (source.getLevel() != null) {
            levels.add(source.getLevel());
        }

        List<Entity> missing = null;
        for (int li = 0; li < levels.size(); li++) {
            ServerLevel lvl = levels.get(li);
            List<Zombie> avatars = AvatarEntityDefenseClass.transcenAll(lvl);
            for (int ai = 0; ai < avatars.size(); ai++) {
                Zombie avatar = avatars.get(ai);
                if (avatar == null
                        || !TranscenNative.isProtected(avatar)
                        || TranscenNative.read(avatar) <= 0) {
                    continue;
                }
                if (base != null && base.contains(avatar)) {
                    continue;
                }
                if (targetUuid != null) {
                    if (!targetUuid.equals(AvatarRessurectClass.transcenSign(avatar))) {
                        continue;
                    }
                } else {
                    if (typeTest != null && typeTest.tryCast(avatar) == null) {
                        continue;
                    }
                    if (movedBox != null && !movedBox.intersects(avatar.getBoundingBox())) {
                        continue;
                    }
                    if (range != null && !range.isAny() && origin != null && !range.matchesSqr(avatar.distanceToSqr(origin))) {
                        continue;
                    }
                }
                if (missing == null) {
                    missing = new ArrayList<Entity>(2);
                }
                if (!missing.contains(avatar)) {
                    missing.add(avatar);
                }
            }
        }
        if (missing == null || missing.isEmpty()) {
            return base != null ? base : List.of();
        }
        List<Entity> merged = new ArrayList<Entity>((base != null ? base.size() : 0) + missing.size());
        if (base != null) {
            merged.addAll(base);
        }
        for (int i = 0; i < missing.size(); i++) {
            Entity add = missing.get(i);
            if (!merged.contains(add)) {
                merged.add(add);
            }
        }
        if (order != null && origin != null && merged.size() > 1) {
            try {
                order.accept(origin, merged);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:212", ignored); 
            }
        }
        int maxResults = selector.getMaxResults();
        if (maxResults > 0 && merged.size() > maxResults) {
            return new ArrayList<Entity>(merged.subList(0, maxResults));
        }
        return merged;
    }

    /** Rewrites {@code Level.getEntities() / m_142646_()}. */
    public static final LevelEntityGetter levelGetEntityGetter(Object receiver)
    {
        boot_KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            LevelEntityGetter<?> getter = server.entityManager != null ? server.entityManager.getEntityGetter() : server.getEntities();
            AvatarEntityGetterClass.transcenBind(server, getter);
            cacheThreadLocalLevel(getter, server);
            return getter;
        }
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                LevelEntityGetter<?> getter = net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenClientEntityGetter(level);
                if (getter == null) getter = level.getEntities();
                AvatarEntityGetterClass.transcenBind(level, getter);
                cacheThreadLocalLevel(getter, level);
                return getter;
            }
            LevelEntityGetter<?> getter = level.getEntities();
            cacheThreadLocalLevel(getter, level);
            return getter;
        }
        return null;
    }

    /** Rewrites {@code ServerLevel.tick(BooleanSupplier) / m_8793_()}. */
    public static final void serverLevelTick(Object receiver, BooleanSupplier hasTimeLeft)
    {
        boot_KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            boot_KlassptrAvatarClass.registerLevel(server);
            AvatarRessurectClass.sanitizeTickListNulls(server.entityTickList);
            try
            {
                server.tick(hasTimeLeft);
            } finally
            {
                boot_KlassptrAvatarClass.ensureLevelKlass(server);
                AvatarRessurectClass.transcenEnsureTicked(server);
            }
        }
    }

    /** Rewrites {@code ClientLevel.tickEntities() / m_104804_()}. */
    public static final void clientLevelTickEntities(Object receiver)
    {
        boot_KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                boot_KlassptrAvatarClass.registerLevel(level);
                try
                {
                    net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenClientTickEntities(level);
                } finally
                {
                    boot_KlassptrAvatarClass.ensureLevelKlass(level);
                    AvatarRessurectClass.transcenEnsureTicked(level);
                }
            }
        }
    }

    /** Rewrites {@code ClientLevel.entitiesForRendering() / m_104735_()}. */
    public static final Iterable entitiesForRendering(Object receiver)
    {
        boot_KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                AvatarEntityGetterClass.transcenBind(level, null);
                Iterable<Entity> base = null;
                try
                {
                    base = net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenClientEntitiesForRendering(level);
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:313", ignored); 
                }
                EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(level);
                if (isMissingDirect(base, direct))
                {
                    base = (Iterable) direct.byId.values();
                }
                return AvatarEntityGetterClass.transcenIterable(base, level);
            }
        }
        return List.of();
    }

    private static final ThreadLocal<Boolean> IN_GET_ALL_ENTITIES = new ThreadLocal<Boolean>();

    /** Rewrites {@code ServerLevel.getAllEntities() / m_8583_()}. */
    public static final Iterable getAllEntities(Object receiver)
    {
        boot_KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            AvatarEntityGetterClass.transcenBind(server, null);
            EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(server);
            if (direct != null && direct.byId != null)
            {
                return AvatarEntityGetterClass.transcenIterable((Iterable) direct.byId.values(), server);
            }
            if (Boolean.TRUE.equals(IN_GET_ALL_ENTITIES.get()))
            {
                return AvatarEntityGetterClass.transcenIterable(List.of(), server);
            }
            Iterable<Entity> base = null;
            IN_GET_ALL_ENTITIES.set(Boolean.TRUE);
            try
            {
                base = server.getAllEntities();
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:348", ignored); 
            } finally
            {
                IN_GET_ALL_ENTITIES.remove();
            }
            return AvatarEntityGetterClass.transcenIterable(base, server);
        }
        return List.of();
    }

    /** Neutralizes foreign static {@code snapshot(context, iterable)} post-call entity re-injectors on vanilla/Forge commands. */
    @SuppressWarnings("unchecked")
    public static final Iterable cleanEntityIterable(Object context, Iterable base)
    {
        if (context instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) context;
            EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(server);
            if (direct != null && direct.byId != null)
            {
                return AvatarEntityGetterClass.transcenIterable((Iterable) direct.byId.values(), server);
            }
        }
        return AvatarEntityGetterClass.transcenIterable(base, context);
    }

    /** Neutralizes foreign static {@code filterIterable(iterable)} wrappers on vanilla/Forge commands. */
    @SuppressWarnings("unchecked")
    public static final Iterable cleanEntityIterableSingle(Iterable base)
    {
        return AvatarEntityGetterClass.transcenIterable(base, null);
    }

    /** Filters erased/executed entities at Forge command {@code Iterable.forEach(Consumer)} boundaries. */
    @SuppressWarnings("unchecked")
    public static final void safeEntityForEach(Iterable iterable, Consumer consumer)
    {
        if (iterable == null || consumer == null)
        {
            return;
        }
        for (Object item : iterable)
        {
            if (item != null && AvatarAbsoluteKillClass.isErasedEntity(item))
            {
                continue;
            }
            consumer.accept(item);
        }
    }

    private static volatile java.lang.invoke.MethodHandle mhDispatcherExecute;
    private static volatile boolean dispatcherExecuteResolved;
    private static final com.mojang.brigadier.exceptions.SimpleCommandExceptionType FORGE_LIST_INVALID_FILTER =
            new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                    net.minecraft.network.chat.Component.translatable("commands.forge.entity.list.invalid"));
    private static final com.mojang.brigadier.exceptions.DynamicCommandExceptionType FORGE_LIST_INVALID_DIM =
            new com.mojang.brigadier.exceptions.DynamicCommandExceptionType(
                    dim -> net.minecraft.network.chat.Component.translatable("commands.forge.entity.list.invalidworld", dim));
    private static final com.mojang.brigadier.exceptions.SimpleCommandExceptionType FORGE_LIST_NO_ENTITIES =
            new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                    net.minecraft.network.chat.Component.translatable("commands.forge.entity.list.none"));

    /**
     * Rewrites {@code CommandDispatcher.execute(ParseResults)} inside {@code Commands.performCommand}:
     * executes the authentic Forge {@code /forge entity list} directly from clean world entity storage
     * (bypassing any third-party CommandDispatcher subclass or hijacked CommandNode lambda) and
     * bypasses foreign {@code CommandDispatcher} subclass overrides on all other commands.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final int executeCommandSafe(Object dispatcherObj, com.mojang.brigadier.ParseResults parseResults)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException
    {
        if (parseResults != null && parseResults.getContext() != null)
        {
            try
            {
                com.mojang.brigadier.context.CommandContextBuilder<?> ctx = parseResults.getContext();
                List<?> nodes = ctx.getNodes();
                if (nodes != null && nodes.size() >= 3 && ctx.getSource() instanceof net.minecraft.commands.CommandSourceStack)
                {
                    com.mojang.brigadier.context.ParsedCommandNode<?> n0 = (com.mojang.brigadier.context.ParsedCommandNode<?>) nodes.get(0);
                    com.mojang.brigadier.context.ParsedCommandNode<?> n1 = (com.mojang.brigadier.context.ParsedCommandNode<?>) nodes.get(1);
                    com.mojang.brigadier.context.ParsedCommandNode<?> n2 = (com.mojang.brigadier.context.ParsedCommandNode<?>) nodes.get(2);
                    if ("forge".equals(n0.getNode().getName())
                            && "entity".equals(n1.getNode().getName())
                            && "list".equals(n2.getNode().getName()))
                    {
                        net.minecraft.commands.CommandSourceStack source = (net.minecraft.commands.CommandSourceStack) ctx.getSource();
                        String filter = "*";
                        net.minecraft.resources.ResourceKey<Level> dim = Level.OVERWORLD;
                        Map<String, ? extends com.mojang.brigadier.context.ParsedArgument<?, ?>> args = ctx.getArguments();
                        if (args != null)
                        {
                            com.mojang.brigadier.context.ParsedArgument<?, ?> fArg = args.get("filter");
                            if (fArg != null && fArg.getResult() instanceof String)
                            {
                                filter = (String) fArg.getResult();
                            }
                            com.mojang.brigadier.context.ParsedArgument<?, ?> dArg = args.get("dim");
                            if (dArg != null)
                            {
                                Object res = dArg.getResult();
                                if (res instanceof net.minecraft.resources.ResourceLocation)
                                {
                                    dim = net.minecraft.resources.ResourceKey.create(
                                            net.minecraft.core.registries.Registries.DIMENSION,
                                            (net.minecraft.resources.ResourceLocation) res);
                                } else if (res instanceof net.minecraft.resources.ResourceKey<?>)
                                {
                                    dim = (net.minecraft.resources.ResourceKey<Level>) res;
                                }
                            }
                        }
                        return executeAuthenticForgeEntityList(source, filter, dim);
                    }
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException syntax)
            {
                throw syntax;
            } catch (Throwable ignored)
            {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:execForgeList", ignored);
            }
        }
        if (dispatcherObj instanceof com.mojang.brigadier.CommandDispatcher)
        {
            com.mojang.brigadier.CommandDispatcher disp = (com.mojang.brigadier.CommandDispatcher) dispatcherObj;
            if (disp.getClass() != com.mojang.brigadier.CommandDispatcher.class)
            {
                if (!dispatcherExecuteResolved)
                {
                    synchronized (AvatarLevelDefenseClass.class)
                    {
                        if (!dispatcherExecuteResolved)
                        {
                            try
                            {
                                mhDispatcherExecute = boot_AliceHotSpot.TRUSTED_LOOKUP.findSpecial(
                                        com.mojang.brigadier.CommandDispatcher.class,
                                        "execute",
                                        java.lang.invoke.MethodType.methodType(int.class, com.mojang.brigadier.ParseResults.class),
                                        com.mojang.brigadier.CommandDispatcher.class);
                            } catch (Throwable ignored)
                            {
                                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:dispExecMh", ignored);
                            }
                            dispatcherExecuteResolved = true;
                        }
                    }
                }
                java.lang.invoke.MethodHandle mh = mhDispatcherExecute;
                if (mh != null)
                {
                    try
                    {
                        return (int) mh.invoke(disp, parseResults);
                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException syntax)
                    {
                        throw syntax;
                    } catch (RuntimeException err)
                    {
                        throw err;
                    } catch (Error err)
                    {
                        throw err;
                    } catch (Throwable t)
                    {
                        throw new RuntimeException(t);
                    }
                }
            }
            return disp.execute(parseResults);
        }
        return 0;
    }

    /** Authentic Forge 1.20.1 {@code /forge entity list} directly over clean {@code ServerLevel} storage. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final int executeAuthenticForgeEntityList(
            net.minecraft.commands.CommandSourceStack sender,
            String filter,
            net.minecraft.resources.ResourceKey<Level> dim)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException
    {
        final String cleanFilter = filter.replace("?", ".?").replace("*", ".*?");
        Set<net.minecraft.resources.ResourceLocation> names = new TranscenOwnSet<net.minecraft.resources.ResourceLocation>();
        for (net.minecraft.resources.ResourceLocation rl : net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKeys())
        {
            if (rl != null && rl.toString().matches(cleanFilter))
            {
                names.add(rl);
            }
        }
        if (names.isEmpty())
        {
            throw FORGE_LIST_INVALID_FILTER.create();
        }
        ServerLevel world = sender.getServer().getLevel(dim);
        if (world == null)
        {
            throw FORGE_LIST_INVALID_DIM.create(dim);
        }
        Map<net.minecraft.resources.ResourceLocation, org.apache.commons.lang3.tuple.MutablePair<Integer, Map<net.minecraft.world.level.ChunkPos, Integer>>> list =
                new TranscenOwnMap<>();
        EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(world);
        Iterable<?> raw = (direct != null && direct.byId != null)
                ? (Iterable<?>) direct.byId.values()
                : world.getEntities().getAll();
        for (Object item : AvatarEntityGetterClass.transcenIterable((Iterable) raw, world))
        {
            if (!(item instanceof Entity))
            {
                continue;
            }
            Entity e = (Entity) item;
            if (AvatarAbsoluteKillClass.isErasedEntity(e))
            {
                continue;
            }
            net.minecraft.resources.ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            if (key == null)
            {
                continue;
            }
            org.apache.commons.lang3.tuple.MutablePair<Integer, Map<net.minecraft.world.level.ChunkPos, Integer>> info = list.get(key);
            if (info == null)
            {
                info = org.apache.commons.lang3.tuple.MutablePair.of(0, new TranscenOwnMap<>());
                list.put(key, info);
            }
            net.minecraft.world.level.ChunkPos chunk = new net.minecraft.world.level.ChunkPos(e.blockPosition());
            info.left++;
            Integer prevChunkCount = info.right.get(chunk);
            info.right.put(chunk, prevChunkCount == null ? 1 : (prevChunkCount.intValue() + 1));
        }
        if (names.size() == 1)
        {
            net.minecraft.resources.ResourceLocation name = names.iterator().next();
            org.apache.commons.lang3.tuple.Pair<Integer, Map<net.minecraft.world.level.ChunkPos, Integer>> info = list.get(name);
            if (info == null)
            {
                throw FORGE_LIST_NO_ENTITIES.create();
            }
            sender.sendSuccess(() -> net.minecraft.network.chat.Component.translatable(
                    "commands.forge.entity.list.single.header", name, info.getLeft()), false);
            List<Map.Entry<net.minecraft.world.level.ChunkPos, Integer>> toSort = new ArrayList<>(info.getRight().entrySet());
            toSort.sort((a, b) -> {
                if (java.util.Objects.equals(a.getValue(), b.getValue()))
                {
                    return a.getKey().toString().compareTo(b.getKey().toString());
                }
                return b.getValue() - a.getValue();
            });
            long limit = 10L;
            for (Map.Entry<net.minecraft.world.level.ChunkPos, Integer> e : toSort)
            {
                if (limit-- == 0L) break;
                sender.sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                        "  " + e.getValue() + ": " + e.getKey().x + ", " + e.getKey().z), false);
            }
            return toSort.size();
        }
        List<org.apache.commons.lang3.tuple.Pair<net.minecraft.resources.ResourceLocation, Integer>> info = new ArrayList<>();
        for (Map.Entry<net.minecraft.resources.ResourceLocation, org.apache.commons.lang3.tuple.MutablePair<Integer, Map<net.minecraft.world.level.ChunkPos, Integer>>> entry : list.entrySet())
        {
            if (names.contains(entry.getKey()))
            {
                info.add(org.apache.commons.lang3.tuple.Pair.of(entry.getKey(), entry.getValue().left));
            }
        }
        info.sort((a, b) -> {
            if (java.util.Objects.equals(a.getRight(), b.getRight()))
            {
                return a.getKey().toString().compareTo(b.getKey().toString());
            }
            return b.getRight() - a.getRight();
        });
        if (info.isEmpty())
        {
            throw FORGE_LIST_NO_ENTITIES.create();
        }
        int count = 0;
        for (org.apache.commons.lang3.tuple.Pair<net.minecraft.resources.ResourceLocation, Integer> p : info)
        {
            count += p.getRight();
        }
        final int totalCount = count;
        sender.sendSuccess(() -> net.minecraft.network.chat.Component.translatable(
                "commands.forge.entity.list.multiple.header", totalCount), false);
        for (org.apache.commons.lang3.tuple.Pair<net.minecraft.resources.ResourceLocation, Integer> p : info)
        {
            sender.sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                    "  " + p.getValue() + ": " + p.getKey()), false);
        }
        return info.size();
    }

    /** Rewrites {@code Level/ServerLevel/ClientLevel.getEntity(int) / m_6815_(int)}. */
    public static final Entity levelGetEntityById(Object receiver, int id)
    {
        if (!(receiver instanceof Level))
        {
            return null;
        }
        Level level = (Level) receiver;
        for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(level))
        {
            if (AvatarRessurectClass.transcenKey(avatar) == id)
            {
                return avatar;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(level);
        if (lookup != null)
        {
            EntityAccess found = lookup.byId.get(id);
            if (found instanceof Entity)
            {
                return (Entity) found;
            }
        }
        try
        {
            return level.getEntity(id);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:390", ignored); 
            return null;
        }
    }

    /** Rewrites {@code ServerLevel.getEntity(UUID) / m_8791_(UUID)}. */
    public static final Entity serverGetEntityByUuid(Object receiver, UUID uuid)
    {
        if (!(receiver instanceof ServerLevel))
        {
            return null;
        }
        ServerLevel server = (ServerLevel) receiver;
        if (uuid != null)
        {
            for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(server))
            {
                if (uuid.equals(AvatarRessurectClass.transcenSign(avatar)))
                {
                    return avatar;
                }
            }
            EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(server);
            if (lookup != null)
            {
                EntityAccess found = lookup.byUuid.get(uuid);
                if (found instanceof Entity)
                {
                    return (Entity) found;
                }
            }
        }
        try
        {
            return server.getEntity(uuid);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:426", ignored); 
            return null;
        }
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List, int) / m_260826_}. */
    public static final void levelGetEntitiesLimit(Object receiver, EntityTypeTest test, AABB bounds,
                                             Predicate pred, List out, int limit)
                                             {
        if (!(receiver instanceof Level) || out == null || limit <= 0)
        {
            return;
        }
        Level level = (Level) receiver;
        boolean succeeded = false;
        if (!AllReturnClass.transcenActive)
        {
            try
            {
                level.getEntities(test, bounds, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:448", ignored); 
            }
        }
        if (!succeeded)
        {
            directQueryInto(level, test, bounds, pred, out, limit);
        }
        appendMissingProtected(level, test, bounds, pred, out, limit);
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List) / m_261153_}. */
    public static final void levelGetEntitiesInto(Object receiver, EntityTypeTest test, AABB bounds,
                                            Predicate pred, List out)
                                            {
        levelGetEntitiesLimit(receiver, test, bounds, pred, out, Integer.MAX_VALUE);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate, List, int) / m_261178_}. */
    public static final void serverGetEntitiesLimit(Object receiver, EntityTypeTest test,
                                              Predicate pred, List out, int limit)
                                              {
        if (!(receiver instanceof ServerLevel) || out == null || limit <= 0)
        {
            return;
        }
        ServerLevel server = (ServerLevel) receiver;
        boolean succeeded = false;
        if (!AllReturnClass.transcenActive)
        {
            try
            {
                server.getEntities(test, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:482", ignored); 
            }
        }
        if (!succeeded)
        {
            directQueryInto(server, test, null, pred, out, limit);
        }
        appendMissingProtected(server, test, null, pred, out, limit);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate) / m_143280_}. */
    public static final List serverGetEntitiesList(Object receiver, EntityTypeTest test, Predicate pred)
    {
        List out = new ArrayList<>();
        serverGetEntitiesLimit(receiver, test, pred, out, Integer.MAX_VALUE);
        return out;
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB, Predicate) / m_6249_}. */
    @SuppressWarnings("unchecked")
    public static final List getEntitiesByEntityPred(Object receiver, final Entity except, AABB bounds, final Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        List result = null;
        if (!(receiver instanceof Level) || !AllReturnClass.transcenActive)
        {
            try
            {
                result = getter.getEntities(except, bounds, pred);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:516", ignored); 
            }
        }
        if (!(receiver instanceof Level))
        {
            return result == null ? List.of() : result;
        }
        Level level = (Level) receiver;
        Predicate filter = new Predicate()
        {
            @Override
            public final boolean test(Object entity)
            {
                return entity != except && (pred == null || pred.test(entity));
            }
        };
        if (result == null)
        {
            result = new ArrayList<>();
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, result, Integer.MAX_VALUE);
        } else if (AllReturnClass.transcenActive && result.isEmpty())
        {
            List mutable = new ArrayList<>(result);
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, mutable, Integer.MAX_VALUE);
            result = mutable;
        }
        return ensureProtectedInList(level, result, EntityTypeTest.forClass(Entity.class), bounds, except);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(EntityTypeTest, AABB, Predicate) / m_142425_}. */
    public static final List getEntitiesByTestPred(Object receiver, EntityTypeTest test, AABB bounds, Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, test, bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntities(test, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB, Predicate) / m_6443_}. */
    public static final List getEntitiesOfClassPred(Object receiver, Class type, AABB bounds, Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, EntityTypeTest.forClass(type), bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntitiesOfClass(type, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB) / m_45933_}. */
    public static final List getEntitiesByEntity(Object receiver, Entity except, AABB bounds)
    {
        return getEntitiesByEntityPred(receiver, except, bounds, EntitySelector.NO_SPECTATORS);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB) / m_45976_}. */
    public static final List getEntitiesOfClass(Object receiver, Class type, AABB bounds)
    {
        return getEntitiesOfClassPred(receiver, type, bounds, EntitySelector.NO_SPECTATORS);
    }

    // -------------------------------------------------------------------------
    // LevelEntityGetter call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code LevelEntityGetter.getAll() / m_142273_()}. */
    public static final Iterable getterGetAll(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return AvatarEntityGetterClass.transcenIterable(lookup.byId.values(), receiver);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            LevelEntityGetter<?> getter = (LevelEntityGetter<?>) receiver;
            return AvatarEntityGetterClass.transcenIterable(getter.getAll(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code LevelEntityGetter.get(int) / m_142597_(int)}. */
    public static final EntityAccess getterGetById(Object receiver, int id)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenId(null, receiver, id);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return lookup.byId.get(id);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            return ((LevelEntityGetter<?>) receiver).get(id);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(UUID) / m_142694_(UUID)}. */
    public static final EntityAccess getterGetByUuid(Object receiver, UUID uuid)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenUuid(null, receiver, uuid);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return uuid == null ? null : lookup.byUuid.get(uuid);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            return ((LevelEntityGetter<?>) receiver).get(uuid);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AbortableIterationConsumer) / m_142690_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetTyped(Object receiver, EntityTypeTest test, final AbortableIterationConsumer consumer)
    {
        if (test == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            Object cast = test.tryCast(avatar);
            if (cast != null && consumer.accept(cast).shouldAbort())
            {
                return;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null || protectedEntities.contains(entity))
                {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(test, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    return protectedEntities.contains(entity)
                            ? AbortableIterationConsumer.Continuation.CONTINUE
                            : consumer.accept(entity);
                }
            });
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(AABB, Consumer) / m_142232_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetBounded(Object receiver, AABB bounds, final Consumer consumer)
    {
        if (bounds == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            if (avatar.getBoundingBox().intersects(bounds))
            {
                consumer.accept(avatar);
            }
        }
        EntitySectionStorage sections = AvatarEntityGetterClass.transcenSections(receiver);
        if (sections != null)
        {
            sections.getEntities(bounds, AbortableIterationConsumer.forConsumer(new Consumer()
            {
                @Override
                public final void accept(Object entity)
                {
                    if (entity != null && !protectedEntities.contains(entity))
                    {
                        consumer.accept(entity);
                    }
                }
            }));
            return;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity != null && !protectedEntities.contains(entity) && entity.getBoundingBox().intersects(bounds))
                {
                    consumer.accept(entity);
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(bounds, new Consumer()
            {
                @Override
                public final void accept(Object entity)
                {
                    if (entity != null && !protectedEntities.contains(entity))
                    {
                        consumer.accept(entity);
                    }
                }
            });
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AABB, AbortableIterationConsumer) / m_142137_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetTypedBounded(Object receiver, EntityTypeTest test, AABB bounds,
                                             final AbortableIterationConsumer consumer)
                                             {
        if (test == null || bounds == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            if (avatar.getBoundingBox().intersects(bounds))
            {
                Object cast = test.tryCast(avatar);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
        }
        EntitySectionStorage sections = AvatarEntityGetterClass.transcenSections(receiver);
        if (sections != null)
        {
            sections.getEntities(test, bounds, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    if (entity == null || protectedEntities.contains(entity))
                    {
                        return AbortableIterationConsumer.Continuation.CONTINUE;
                    }
                    return consumer.accept(entity);
                }
            });
            return;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null || protectedEntities.contains(entity) || !entity.getBoundingBox().intersects(bounds))
                {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(test, bounds, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    return protectedEntities.contains(entity)
                            ? AbortableIterationConsumer.Continuation.CONTINUE
                            : consumer.accept(entity);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // EntityLookup call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code EntityLookup.getAllEntities() / m_156811_()}. */
    public static final Iterable lookupGetAll(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return AvatarEntityGetterClass.transcenIterable(lookup.byId.values(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code EntityLookup.getEntity(int) / m_156812_(int)}. */
    public static final EntityAccess lookupGetById(Object receiver, int id)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenId(null, receiver, id);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        return lookup == null ? null : lookup.byId.get(id);
    }

    /** Rewrites {@code EntityLookup.getEntity(UUID) / m_156819_(UUID)}. */
    public static final EntityAccess lookupGetByUuid(Object receiver, UUID uuid)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenUuid(null, receiver, uuid);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        return lookup == null || uuid == null ? null : lookup.byUuid.get(uuid);
    }

    /** Rewrites {@code EntityLookup.getEntities(EntityTypeTest, AbortableIterationConsumer) / m_260822_}. */
    public static final void lookupGetTyped(Object receiver, EntityTypeTest test, AbortableIterationConsumer consumer)
    {
        getterGetTyped(receiver, test, consumer);
    }

    /** Rewrites {@code EntityLookup.count() / m_156821_()}. */
    public static final int lookupCount(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup == null)
        {
            return 0;
        }
        int count = lookup.byId.size();
        for (Zombie avatar : AvatarEntityGetterClass.transcenAvatars(receiver))
        {
            if (lookup.byId.get(AvatarRessurectClass.transcenKey(avatar)) != avatar)
            {
                count++;
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // EntitySectionStorage call sites (surgical Avatar union; 0 interference on other entities)
    // -------------------------------------------------------------------------

    /** Rewrites {@code EntitySectionStorage.forEachAccessibleNonEmptySection / m_188362_}. */
    @SuppressWarnings("unchecked")
    public static final void sectionStorageForEach(Object receiver, AABB bounds, final AbortableIterationConsumer consumer)
    {
        if (!(receiver instanceof EntitySectionStorage) || bounds == null || consumer == null)
        {
            return;
        }
        EntitySectionStorage storage = (EntitySectionStorage) receiver;
        List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            storage.forEachAccessibleNonEmptySection(bounds, consumer);
            return;
        }
        final ArrayList<Object> seen = new ArrayList<Object>(4);
        final boolean[] aborted = new boolean[1];
        storage.forEachAccessibleNonEmptySection(bounds, new AbortableIterationConsumer()
        {
            @Override
            public final AbortableIterationConsumer.Continuation accept(Object section)
            {
                if (section != null)
                {
                    seen.add(section);
                }
                AbortableIterationConsumer.Continuation c = consumer.accept(section);
                if (c != null && c.shouldAbort())
                {
                    aborted[0] = true;
                }
                return c;
            }
        });
        if (aborted[0])
        {
            return;
        }
        AABB expanded = bounds.inflate(2.0D);
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar == null || !avatar.getBoundingBox().intersects(expanded))
            {
                continue;
            }
            long secKey = net.minecraft.core.SectionPos.asLong(avatar.blockPosition());
            net.minecraft.world.level.entity.EntitySection<?> sec = AvatarRessurectClass.liveAvatarSection(storage, secKey, avatar);
            if (sec != null && !seen.contains(sec))
            {
                seen.add(sec);
                AbortableIterationConsumer.Continuation c = consumer.accept(sec);
                if (c != null && c.shouldAbort())
                {
                    return;
                }
            }
        }
    }

    /** Rewrites {@code EntitySectionStorage.getEntities(AABB, AbortableIterationConsumer) / m_261111_}. */
    @SuppressWarnings("unchecked")
    public static final void sectionStorageGetEntities(Object receiver, AABB bounds, final AbortableIterationConsumer consumer)
    {
        if (!(receiver instanceof EntitySectionStorage) || bounds == null || consumer == null)
        {
            return;
        }
        EntitySectionStorage storage = (EntitySectionStorage) receiver;
        final List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            storage.getEntities(bounds, consumer);
            return;
        }
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar != null && avatar.getBoundingBox().intersects(bounds))
            {
                AbortableIterationConsumer.Continuation c = consumer.accept(avatar);
                if (c != null && c.shouldAbort())
                {
                    return;
                }
            }
        }
        storage.getEntities(bounds, new AbortableIterationConsumer()
        {
            @Override
            public final AbortableIterationConsumer.Continuation accept(Object entity)
            {
                if (entity == null || avatars.contains(entity))
                {
                    return AbortableIterationConsumer.Continuation.CONTINUE;
                }
                return consumer.accept(entity);
            }
        });
    }

    /** Rewrites {@code EntitySectionStorage.getEntities(EntityTypeTest, AABB, AbortableIterationConsumer) / m_261191_}. */
    @SuppressWarnings("unchecked")
    public static final void sectionStorageGetEntitiesTyped(Object receiver, EntityTypeTest test, AABB bounds, final AbortableIterationConsumer consumer)
    {
        if (!(receiver instanceof EntitySectionStorage) || test == null || bounds == null || consumer == null)
        {
            return;
        }
        EntitySectionStorage storage = (EntitySectionStorage) receiver;
        final List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            storage.getEntities(test, bounds, consumer);
            return;
        }
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar != null && avatar.getBoundingBox().intersects(bounds))
            {
                Object cast = test.tryCast(avatar);
                if (cast != null)
                {
                    AbortableIterationConsumer.Continuation c = consumer.accept(cast);
                    if (c != null && c.shouldAbort())
                    {
                        return;
                    }
                }
            }
        }
        storage.getEntities(test, bounds, new AbortableIterationConsumer()
        {
            @Override
            public final AbortableIterationConsumer.Continuation accept(Object entity)
            {
                if (entity == null || avatars.contains(entity))
                {
                    return AbortableIterationConsumer.Continuation.CONTINUE;
                }
                return consumer.accept(entity);
            }
        });
    }

    /** Rewrites {@code EntitySectionStorage.getSection(long) / m_156895_}. */
    @SuppressWarnings("unchecked")
    public static final net.minecraft.world.level.entity.EntitySection sectionStorageGetSection(Object receiver, long sectionKey)
    {
        if (!(receiver instanceof EntitySectionStorage))
        {
            return null;
        }
        EntitySectionStorage storage = (EntitySectionStorage) receiver;
        net.minecraft.world.level.entity.EntitySection<?> sec = storage.getSection(sectionKey);
        if (sec != null)
        {
            return sec;
        }
        List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar != null && net.minecraft.core.SectionPos.asLong(avatar.blockPosition()) == sectionKey)
            {
                return AvatarRessurectClass.liveAvatarSection(storage, sectionKey, avatar);
            }
        }
        return null;
    }

    /** Rewrites {@code EntitySectionStorage.getExistingSectionPositionsInChunk(long) / m_156861_}. */
    public static final java.util.stream.LongStream sectionStorageGetSectionPositions(Object receiver, long chunkKey)
    {
        if (!(receiver instanceof EntitySectionStorage))
        {
            return java.util.stream.LongStream.empty();
        }
        EntitySectionStorage<?> storage = (EntitySectionStorage<?>) receiver;
        java.util.stream.LongStream base = storage.getExistingSectionPositionsInChunk(chunkKey);
        List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            return base;
        }
        long[] extra = null;
        int extraCount = 0;
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar == null) continue;
            long secKey = net.minecraft.core.SectionPos.asLong(avatar.blockPosition());
            long ck = net.minecraft.world.level.ChunkPos.asLong(
                    net.minecraft.core.SectionPos.x(secKey),
                    net.minecraft.core.SectionPos.z(secKey));
            if (ck == chunkKey)
            {
                if (extra == null) extra = new long[n];
                boolean dup = false;
                for (int j = 0; j < extraCount; j++)
                {
                    if (extra[j] == secKey) { dup = true; break; }
                }
                if (!dup) extra[extraCount++] = secKey;
            }
        }
        if (extraCount == 0)
        {
            return base;
        }
        long[] slice = extraCount == extra.length ? extra : java.util.Arrays.copyOf(extra, extraCount);
        return java.util.stream.LongStream.concat(base, java.util.Arrays.stream(slice)).distinct();
    }

    /** Rewrites {@code EntitySectionStorage.getExistingSectionsInChunk(long) / m_156888_}. */
    @SuppressWarnings("unchecked")
    public static final java.util.stream.Stream sectionStorageGetSectionsInChunk(Object receiver, long chunkKey)
    {
        if (!(receiver instanceof EntitySectionStorage))
        {
            return java.util.stream.Stream.empty();
        }
        EntitySectionStorage<?> storage = (EntitySectionStorage<?>) receiver;
        java.util.stream.Stream base = storage.getExistingSectionsInChunk(chunkKey);
        List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            return base;
        }
        ArrayList<Object> extra = null;
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar == null) continue;
            long secKey = net.minecraft.core.SectionPos.asLong(avatar.blockPosition());
            long ck = net.minecraft.world.level.ChunkPos.asLong(
                    net.minecraft.core.SectionPos.x(secKey),
                    net.minecraft.core.SectionPos.z(secKey));
            if (ck == chunkKey)
            {
                Object sec = AvatarRessurectClass.liveAvatarSection(storage, secKey, avatar);
                if (sec != null)
                {
                    if (extra == null) extra = new ArrayList<Object>(2);
                    if (!extra.contains(sec)) extra.add(sec);
                }
            }
        }
        if (extra == null)
        {
            return base;
        }
        return java.util.stream.Stream.concat(base, extra.stream()).distinct();
    }

    /** Rewrites {@code EntitySectionStorage.getAllChunksWithExistingSections() / m_156857_}. */
    public static final it.unimi.dsi.fastutil.longs.LongSet sectionStorageGetAllChunks(Object receiver)
    {
        if (!(receiver instanceof EntitySectionStorage))
        {
            return it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET;
        }
        EntitySectionStorage<?> storage = (EntitySectionStorage<?>) receiver;
        it.unimi.dsi.fastutil.longs.LongSet base = storage.getAllChunksWithExistingSections();
        List<Zombie> avatars = AvatarEntityGetterClass.transcenAvatars(storage);
        if (avatars.isEmpty())
        {
            return base;
        }
        it.unimi.dsi.fastutil.longs.LongSet out = base;
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            Zombie avatar = avatars.get(i);
            if (avatar == null) continue;
            long ck = net.minecraft.world.level.ChunkPos.asLong(avatar.blockPosition());
            if (!out.contains(ck))
            {
                if (out == base)
                {
                    out = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(base);
                }
                out.add(ck);
            }
        }
        return out;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private static final boolean isMissingDirect(Iterable<?> base, EntityLookup<?> direct)
    {
        if (direct == null || direct.byId.isEmpty())
        {
            return base == null;
        }
        if (base == null)
        {
            return true;
        }
        if (base instanceof Collection<?>)
        {
            return ((Collection<?>) base).isEmpty();
        }
        return !base.iterator().hasNext();
    }

    @SuppressWarnings("unchecked")
    private static final void directQueryInto(Level level, EntityTypeTest test, AABB bounds,
                                        final Predicate pred, final List out, final int limit)
                                        {
        if (out.size() >= limit)
        {
            return;
        }
        EntityTypeTest effectiveTest = test != null ? test : EntityTypeTest.forClass(Entity.class);
        if (bounds != null)
        {
            EntitySectionStorage sections = AvatarEntityGetterClass.transcenDirectSections(level);
            if (sections != null)
            {
                sections.getEntities(effectiveTest, bounds, new AbortableIterationConsumer()
                {
                    @Override
                    public final AbortableIterationConsumer.Continuation accept(Object entity)
                    {
                        if (pred == null || pred.test(entity))
                        {
                            if (!out.contains(entity))
                            {
                                out.add(entity);
                            }
                            if (out.size() >= limit)
                            {
                                return AbortableIterationConsumer.Continuation.ABORT;
                            }
                        }
                        return AbortableIterationConsumer.Continuation.CONTINUE;
                    }
                });
                return;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(level);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null)
                {
                    continue;
                }
                if (bounds != null && !entity.getBoundingBox().intersects(bounds))
                {
                    continue;
                }
                Object cast = test == null ? entity : test.tryCast(entity);
                if (cast != null && (pred == null || pred.test(cast)))
                {
                    if (!out.contains(cast))
                    {
                        out.add(cast);
                    }
                    if (out.size() >= limit)
                    {
                        return;
                    }
                }
            }
        }
    }

    private static final void appendMissingProtected(Level level, EntityTypeTest test, AABB bounds,
                                               Predicate pred, List out, int limit)
                                               {
        if (out.size() >= limit)
        {
            return;
        }
        for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(level))
        {
            if (avatar == null
                    || !TranscenNative.isProtected(avatar)
                    || TranscenNative.read(avatar) <= 0)
            {
                continue;
            }
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds))
            {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && !out.contains(cast))
            {
                out.add(cast);
                if (out.size() >= limit)
                {
                    return;
                }
            }
        }
    }

    private static final List ensureProtectedInList(Level level, List result, EntityTypeTest test,
                                              AABB bounds, Predicate pred)
    {
        return ensureProtectedInList(level, result, test, bounds, (Entity) null);
    }

    private static final List ensureProtectedInList(Level level, List result, EntityTypeTest test,
                                              AABB bounds, Entity except)
                                              {
        List<Zombie> avatars = AvatarEntityDefenseClass.transcenAll(level);
        if (avatars.isEmpty())
        {
            return result;
        }
        List mutable = null;
        for (Zombie avatar : avatars)
        {
            if (avatar == null || avatar == except
                    || !TranscenNative.isProtected(avatar)
                    || TranscenNative.read(avatar) <= 0)
            {
                continue;
            }
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds))
            {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && !result.contains(cast))
            {
                if (mutable == null)
                {
                    mutable = new ArrayList<>(result);
                }
                mutable.add(cast);
            }
        }
        return mutable != null ? mutable : result;
    }

    // ===== merged from AvatarLevelDefenseClass =====
    private static final class WeakKey
    {
        final int hash;
        final WeakReference<LivingEntity> ref;

        WeakKey(LivingEntity entity)
        {
            this.hash = System.identityHashCode(entity);
            this.ref = new WeakReference<>(entity);
        }

        @Override
        public final int hashCode()
        {
            return hash;
        }

        @Override
        public final boolean equals(Object obj)
        {
            if (this == obj) return true;
            if (!(obj instanceof WeakKey)) return false;
            WeakKey other = (WeakKey) obj;
            LivingEntity first = this.ref.get();
            LivingEntity second = other.ref.get();
            return first != null && first == second;
        }
    }

    private static final class EntityWeakKey
    {
        final int hash;
        final WeakReference<Entity> ref;

        EntityWeakKey(Entity entity)
        {
            this.hash = System.identityHashCode(entity);
            this.ref = new WeakReference<Entity>(entity);
        }

        @Override
        public final int hashCode()
        {
            return hash;
        }

        @Override
        public final boolean equals(Object obj)
        {
            if (this == obj) return true;
            if (!(obj instanceof EntityWeakKey)) return false;
            EntityWeakKey other = (EntityWeakKey) obj;
            Entity first = this.ref.get();
            Entity second = other.ref.get();
            return first != null && first == second;
        }
    }

    private static final ConcurrentHashMap<WeakKey, Boolean> SERVER_LIVING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<WeakKey, Boolean> CLIENT_LIVING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<EntityWeakKey, Boolean> SERVER_ENTITIES = new ConcurrentHashMap<>();
    private static final long ENTITY_LEVEL_OFFSET = resolveEntityLevelOffset();
    private static volatile long lastPruneMs;

    private static final long resolveEntityLevelOffset()
    {
        try
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Entity.class))
            {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == Level.class)
                {
                    return boot_DirectMemory.directObjectFieldOffset(f);
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1133", ignored); 
        }
        return -1L;
    }

    private static final Level readRawEntityLevel(Entity entity)
    {
        if (entity == null) return null;
        if (ENTITY_LEVEL_OFFSET >= 0L)
        {
            try
            {
                Object raw = boot_DirectMemory.directGetReference(entity, ENTITY_LEVEL_OFFSET);
                if (raw instanceof Level) return (Level) raw;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1148", ignored); 
            }
        }
        try
        {
            return entity.level();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1155", ignored); 
            return null;
        }
    }

    /** Hooked at exit of {@code Entity.<init>} so foreign-container entities cannot hide from global scans. */
    public static final void registerEntity(Entity entity)
    {
        if (entity == null) return;
        Level lvl = readRawEntityLevel(entity);
        if (lvl == null || !lvl.isClientSide)
        {
            if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.hasPermanentBans()
                    && net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(entity)
                    && !AvatarAbsoluteDamageClass.transcenPending(entity)
                    && !TranscenAnnihilation.transcenDoomed(entity))
            {
                entity.removalReason = Entity.RemovalReason.DISCARDED;
                entity.canUpdate = false;
                return;
            }
            SERVER_ENTITIES.put(new EntityWeakKey(entity), Boolean.TRUE);
        }
    }

/** Hooked at exit of {@code LivingEntity.<init>}. */
    public static final void register(LivingEntity entity)
    {
        if (entity == null) return;
        Level lvl = readRawEntityLevel(entity);
        boolean client = lvl != null && lvl.isClientSide;
        (client ? CLIENT_LIVING : SERVER_LIVING).put(new WeakKey(entity), Boolean.TRUE);
        if (!client)
        {
            SERVER_ENTITIES.put(new EntityWeakKey(entity), Boolean.TRUE);
        }
        maybePrune();
    }

    /** Returns every non-stopped server Entity associated with {@code level}, penetrating all custom containers. */
    static final List<Entity> queryAllEntities(Level level)
    {
        if (level == null || level.isClientSide) return List.of();
        List<Entity> out = new ArrayList<Entity>();
        for (EntityWeakKey key : SERVER_ENTITIES.keySet())
        {
            Entity entity = key.ref.get();
            if (entity == null)
            {
                SERVER_ENTITIES.remove(key);
                continue;
            }
            if (readRawEntityLevel(entity) != level) continue;
            if (AvatarAbsoluteKillClass.transcenStopped(entity)) continue;
            out.add(entity);
        }
        return out;
    }

    /** Returns every non-stopped LivingEntity associated with {@code level}, penetrating all custom containers. */
    static final List<LivingEntity> queryAllLiving(Level level)
    {
        if (level == null) return List.of();
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        List<LivingEntity> out = new ArrayList<LivingEntity>();
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (readRawEntityLevel(livingEntity) != level) continue;
            if (AvatarAbsoluteKillClass.transcenStopped(livingEntity)) continue;
            out.add(livingEntity);
        }
        return out;
    }

    /** Whitelist equivalent of checking {@code level.getEntity(entity.getId()) == entity}. */
    static final boolean isPresentInWorld(LivingEntity entity, Level level)
    {
        if (entity == null || level == null) return false;
        if (entity.level() != level) return false;
        if (entity.isRemoved()) return false;
        if (AvatarAbsoluteKillClass.transcenStopped(entity) || AvatarAbsoluteDamageClass.transcenPending(entity)) return false;
        return true;
    }

    /** Queries live entities directly from our independent JVM weak-reference index (zero ServerLevel traversal). */
    static final List<LivingEntity> queryLiving(
            Level level, double x, double y, double z, double maxDistSq, Predicate<LivingEntity> filter)
            {
        if (level == null) return List.of();
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        List<LivingEntity> out = new ArrayList<>();
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (!isPresentInWorld(livingEntity, level)) continue;
            Vec3 pos = livingEntity.position();
            if (pos == null) continue;
            double deltaX = pos.x - x;
            double deltaY = pos.y - y;
            double deltaZ = pos.z - z;
            double distSq = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
            if (distSq > maxDistSq) continue;
            if (filter != null && !filter.test(livingEntity)) continue;
            out.add(livingEntity);
        }
        return out;
    }

    /**
     * Whitelist swept-box living-entity intersection check matching {@code AvatarAIClass.FlightGoal.clear}
     * and {@code AvatarAIClass.FlightGoal.transcenIdleClear} with zero {@code ServerLevel} dependency.
     */
    static final boolean hasIntersectingLiving(
            Level level, AABB sweep, LivingEntity self, AABB excludeAlreadyIntersecting)
            {
        if (level == null || sweep == null) return false;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (livingEntity == self || !isPresentInWorld(livingEntity, level) || !livingEntity.isAlive()) continue;
            AABB box = livingEntity.getBoundingBox();
            if (box == null) continue;
            if (excludeAlreadyIntersecting != null && box.intersects(excludeAlreadyIntersecting)) continue;
            if (box.intersects(sweep))
            {
                return true;
            }
        }
        return false;
    }

    /** Whitelist check whether any non-removed server entity carries {@code uuid}. */
    static final boolean containsServerUuid(UUID uuid)
    {
        if (uuid == null) return false;
        for (WeakKey key : SERVER_LIVING.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (livingEntity.isRemoved() || AvatarAbsoluteKillClass.transcenStopped(livingEntity) || AvatarAbsoluteDamageClass.transcenPending(livingEntity)) continue;
            if (uuid.equals(livingEntity.getUUID())) return true;
        }
        return false;
    }

    /** Whitelist check whether any non-removed server living entity exceeds {@code threshold} health/maxHealth. */
    static final boolean hasServerOverflowHealth(float threshold)
    {
        for (WeakKey key : SERVER_LIVING.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (livingEntity.isRemoved() || AvatarAbsoluteKillClass.transcenStopped(livingEntity) || AvatarAbsoluteDamageClass.transcenPending(livingEntity)) continue;
            try
            {
                if (livingEntity.getHealth() > threshold || livingEntity.getMaxHealth() > threshold) return true;
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1328", ignored); 
            }
        }
        return false;
    }

    /** Drops references belonging to an unloaded world. */
    static final void purgeWorld(Level level)
    {
        if (level == null) return;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null || livingEntity.level() == level)
            {
                map.remove(key);
            }
        }
        if (!level.isClientSide)
        {
            for (EntityWeakKey key : SERVER_ENTITIES.keySet())
            {
                Entity entity = key.ref.get();
                if (entity == null || readRawEntityLevel(entity) == level)
                {
                    SERVER_ENTITIES.remove(key);
                }
            }
        }
    }

    private static final void maybePrune()
    {
        long now = System.currentTimeMillis();
        if (now - lastPruneMs < 5_000L) return;
        lastPruneMs = now;
        pruneMap(SERVER_LIVING);
        pruneMap(CLIENT_LIVING);
        for (EntityWeakKey key : SERVER_ENTITIES.keySet())
        {
            if (key.ref.get() == null)
            {
                SERVER_ENTITIES.remove(key);
            }
        }
    }

    private static final void pruneMap(ConcurrentHashMap<WeakKey, Boolean> map)
    {
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
            }
        }
    }

    private static volatile boolean pesmHandlesResolved;
    private static volatile java.lang.invoke.MethodHandle mhPesmAddEntity;
    private static volatile java.lang.invoke.MethodHandle mhPesmAddEntityWithoutEvent;

    private static final void ensurePesmHandles() {
        if (pesmHandlesResolved) {
            return;
        }
        synchronized (AvatarLevelDefenseClass.class) {
            if (pesmHandlesResolved) {
                return;
            }
            try {
                java.lang.invoke.MethodHandles.Lookup lookup = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.TRUSTED_LOOKUP;
                java.lang.invoke.MethodType mt = java.lang.invoke.MethodType.methodType(boolean.class, EntityAccess.class, boolean.class);
                try {
                    mhPesmAddEntity = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "m_157538_", mt);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1406", ignored); 
                    try {
                        mhPesmAddEntity = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "addEntity", mt);
                    } catch (Throwable ignored2) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1409", ignored2); 
                    }
                }
                try {
                    mhPesmAddEntityWithoutEvent = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "addEntityWithoutEvent", mt);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1414", ignored); 
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1416", ignored); 
            }
            pesmHandlesResolved = true;
        }
    }

    private static final boolean isEntityRefused(Object value) {
        return AvatarAbsoluteKillClass.transcenClosureGate(value) || TranscenAnnihilation.transcenRefuse(value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean pesmAddNewEntity(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        return mgr.addNewEntity(entity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean pesmAddNewEntityWithoutEvent(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        return mgr.addNewEntityWithoutEvent(entity);
    }

    @SuppressWarnings("rawtypes")
    public static final boolean pesmAddEntity(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity, boolean loadedFromDisk) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        ensurePesmHandles();
        java.lang.invoke.MethodHandle mh = mhPesmAddEntity;
        if (mh == null) {
            return false;
        }
        try {
            return (boolean) mh.invoke(mgr, entity, loadedFromDisk);
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings("rawtypes")
    public static final boolean pesmAddEntityWithoutEvent(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity, boolean loadedFromDisk) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        ensurePesmHandles();
        java.lang.invoke.MethodHandle mh = mhPesmAddEntityWithoutEvent;
        if (mh == null) {
            return false;
        }
        try {
            return (boolean) mh.invoke(mgr, entity, loadedFromDisk);
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void entityLookupAdd(EntityLookup lookup, EntityAccess entity) {
        if (lookup == null || isEntityRefused(entity)) {
            return;
        }
        if (TranscenHolderProtect.transcenProtected(entity) && lookup.byUuid != null) {
            UUID uuid = entity.getUUID();
            if (uuid != null && lookup.byUuid.get(uuid) == entity) {
                if (lookup.byId != null && lookup.byId.get(entity.getId()) != entity) {
                    lookup.byId.put(entity.getId(), entity);
                }
                return;
            }
        }
        lookup.add(entity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void entitySectionAdd(net.minecraft.world.level.entity.EntitySection section, EntityAccess entity) {
        if (section == null || isEntityRefused(entity)) {
            return;
        }
        section.add(entity);
    }

    private static volatile long entityTypeFieldOffset = Long.MIN_VALUE;

    private static final long resolveEntityTypeFieldOffset() {
        long cached = entityTypeFieldOffset;
        if (cached != Long.MIN_VALUE) {
            return cached;
        }
        long found = -1L;
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Entity.class)) {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == net.minecraft.world.entity.EntityType.class) {
                    found = boot_DirectMemory.directObjectFieldOffset(f);
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        entityTypeFieldOffset = found;
        return found;
    }

    /** Self-heals wiped null {@code Entity.type} ({@code f_19847_}) so vanilla/Forge never NPEs on {@code getType()}. */
    public static final net.minecraft.world.entity.EntityType<?> guardEntityType(
            Entity entity, net.minecraft.world.entity.EntityType<?> current) {
        if (current != null) {
            return current;
        }
        net.minecraft.world.entity.EntityType<?> restored = null;
        if (entity != null) {
            TranscenHiddenEntities.Kind kind = TranscenHiddenEntities.IDENTITIES.get(entity);
            if (kind != null) {
                try {
                    switch (kind) {
                        case AVATAR: restored = TranscenMod.AVATAR.get(); break;
                        case FIREBALL: restored = TranscenMod.FIREBALL.get(); break;
                        case ARROW: restored = TranscenMod.TRANSCEN_ARROW.get(); break;
                        case KILLER_POTION: restored = TranscenMod.KILLER_SPLASH.get(); break;
                        case LIGHTNING: restored = TranscenMod.LIGHTNING.get(); break;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (restored == null) {
            restored = net.minecraft.world.entity.EntityType.MARKER;
        }
        if (entity != null) {
            long off = resolveEntityTypeFieldOffset();
            if (off >= 0L) {
                boot_DirectMemory.directPutReference(entity, off, restored);
            }
        }
        return restored;
    }

    public static final void entityTickListAdd(net.minecraft.world.level.entity.EntityTickList list, Entity entity) {
        if (list == null || isEntityRefused(entity)) {
            return;
        }
        list.add(entity);
    }

    public static final void entityTickListForEach(
            net.minecraft.world.level.entity.EntityTickList list,
            java.util.function.Consumer<Entity> consumer) {
        if (list == null || consumer == null) {
            return;
        }
        AvatarRessurectClass.transcenTickAll(list, consumer);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean multiMapAdd(net.minecraft.util.ClassInstanceMultiMap map, Object value) {
        if (map == null || isEntityRefused(value)) {
            return false;
        }
        return map.add(value);
    }

    @SuppressWarnings("rawtypes")
    public static final void sectionStorageRemove(EntitySectionStorage storage, long sectionKey) {
        if (storage == null) {
            return;
        }
        if (!net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenSectionRemoveAllowed(storage, sectionKey)) {
            return;
        }
        storage.remove(sectionKey);
    }

    private static volatile Object COMMAND_EVENT_LISTENER_LIST;
    private static volatile net.minecraft.server.MinecraftServer commandGuardServer;
    private static volatile boolean commandClassesRetransformed;

    /** Called from {@code ListenerList.register} to permanently forbid registering any listener on {@code CommandEvent}. */
    public static final boolean isBlockedListenerList(Object list)
    {
        if (list == null)
        {
            return false;
        }
        Object blocked = COMMAND_EVENT_LISTENER_LIST;
        if (blocked == null)
        {
            blocked = resolveCommandEventListenerList();
        }
        return blocked != null && list == blocked;
    }

    private static final Object resolveCommandEventListenerList()
    {
        Object cached = COMMAND_EVENT_LISTENER_LIST;
        if (cached != null)
        {
            return cached;
        }
        try
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraftforge.event.CommandEvent.class))
            {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())
                        && net.minecraftforge.eventbus.ListenerList.class.isAssignableFrom(f.getType()))
                {
                    Object base = boot_DirectMemory.directStaticFieldBase(f);
                    long off = boot_DirectMemory.directStaticFieldOffset(f);
                    Object val = boot_DirectMemory.directGetReference(base, off);
                    if (val != null)
                    {
                        COMMAND_EVENT_LISTENER_LIST = val;
                        return val;
                    }
                }
            }
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:cmdEventList", ignored);
        }
        return null;
    }

    /**
     * Permanently neuters {@code net.minecraftforge.event.CommandEvent}: unregisters all existing
     * listeners across every bus ID and forbids future registrations via {@code ListenerList.register}.
     * Also ensures {@code Commands} and {@code CommandNode} are retransformed even if loaded post-boot.
     */
    static final void neuterCommandEventPermanent()
    {
        try
        {
            Object rawList = resolveCommandEventListenerList();
            if (rawList instanceof net.minecraftforge.eventbus.ListenerList)
            {
                net.minecraftforge.eventbus.ListenerList list = (net.minecraftforge.eventbus.ListenerList) rawList;
                for (int busId = 0; busId < 16; busId++)
                {
                    try
                    {
                        net.minecraftforge.eventbus.api.IEventListener[] arr = list.getListeners(busId);
                        if (arr != null && arr.length > 0)
                        {
                            for (int i = 0; i < arr.length; i++)
                            {
                                net.minecraftforge.eventbus.api.IEventListener l = arr[i];
                                if (l != null)
                                {
                                    list.unregister(busId, l);
                                }
                            }
                        }
                    } catch (Throwable ignored)
                    {
                        // Bus ID beyond allocated capacity.
                    }
                }
            }
        } catch (Throwable ignored)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:neuterCmdEvent", ignored);
        }
        if (!commandClassesRetransformed)
        {
            commandClassesRetransformed = true;
            Class<?>[] targets = new Class<?>[] {
                net.minecraftforge.eventbus.ListenerList.class,
                com.mojang.brigadier.tree.CommandNode.class,
                net.minecraft.commands.Commands.class
            };
            boolean batchOk = false;
            try
            {
                batchOk = TranscenNative.retransformBatch(targets);
            } catch (Throwable ignored)
            {
            }
            if (batchOk)
            {
                net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("CMD_GUARD_RETRANSFORM",
                        "batch=true(3)", null);
            } else
            {
                boolean okList = false, okNode = false, okCmds = false;
                String errList = null, errNode = null, errCmds = null;
                try
                {
                    okList = TranscenNative.retransform(targets[0]);
                    if (!okList) errList = TranscenNative.retransformFailure();
                } catch (Throwable t) { errList = String.valueOf(t); }
                try
                {
                    okNode = TranscenNative.retransform(targets[1]);
                    if (!okNode) errNode = TranscenNative.retransformFailure();
                } catch (Throwable t) { errNode = String.valueOf(t); }
                try
                {
                    okCmds = TranscenNative.retransform(targets[2]);
                    if (!okCmds) errCmds = TranscenNative.retransformFailure();
                } catch (Throwable t) { errCmds = String.valueOf(t); }
                net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("CMD_GUARD_RETRANSFORM",
                        "ListenerList=" + okList + (errList != null ? "(" + errList + ")" : "")
                        + " CommandNode=" + okNode + (errNode != null ? "(" + errNode + ")" : "")
                        + " Commands=" + okCmds + (errCmds != null ? "(" + errCmds + ")" : ""), null);
            }
        }
    }

    private static volatile long lastEntityListLogMs = 0L;
    private static final String AUTOTEST_WORLD_PROP = System.getProperty("lessiertranscen.autotest.world", "");
    private static final boolean AUTOTEST_ALLRETURN = Boolean.getBoolean("lessiertranscen.autotest.allreturn");
    private static volatile int autoTestStage = 0;
    private static volatile int autoTestJoinTick = -1;

    private static final void logForgeEntityListExact(net.minecraft.server.MinecraftServer server) {
        if (server == null || server.isStopped()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastEntityListLogMs < 950L) {
            return;
        }
        lastEntityListLogMs = now;
        try {
            final StringBuilder captured = new StringBuilder(512);
            final net.minecraft.commands.CommandSource captureSource = new net.minecraft.commands.CommandSource() {
                @Override
                public void sendSystemMessage(net.minecraft.network.chat.Component component) {
                    if (component == null) return;
                    if (captured.length() > 0) captured.append('\n');
                    captured.append(component.getString());
                }
                @Override
                public boolean acceptsSuccess() { return true; }
                @Override
                public boolean acceptsFailure() { return true; }
                @Override
                public boolean shouldInformAdmins() { return false; }
            };
            net.minecraft.commands.CommandSourceStack stack = server.createCommandSourceStack()
                    .withSource(captureSource)
                    .withPermission(4);
            server.getCommands().performPrefixedCommand(stack, "forge entity list");
            if (captured.length() == 0) {
                try {
                    executeAuthenticForgeEntityList(stack, "*", Level.OVERWORLD);
                } catch (Throwable ignoredFallback) {
                }
            }
            boot_TranscenLog.log("FORGE_ENTITY_LIST", "tick=" + server.getTickCount() + "\n" + captured.toString(), null);
        } catch (Throwable failure) {
            boot_TranscenLog.log("FORGE_ENTITY_LIST_ERROR", "tick=" + server.getTickCount(), failure);
        }
    }

    private static final void tickAutoTestScenario(net.minecraft.server.MinecraftServer server) {
        if (AUTOTEST_WORLD_PROP == null || AUTOTEST_WORLD_PROP.isEmpty() || autoTestStage >= 2) {
            return;
        }
        try {
            java.util.List<net.minecraft.server.level.ServerPlayer> players = server.getPlayerList().getPlayers();
            if (players == null || players.isEmpty()) {
                return;
            }
            net.minecraft.server.level.ServerPlayer player = players.get(0);
            if (player == null || !(player.level() instanceof ServerLevel)) {
                return;
            }
            int tick = server.getTickCount();
            if (autoTestJoinTick < 0) {
                autoTestJoinTick = tick;
                boot_TranscenLog.log("AUTOTEST_STEP", "playerJoined tick=" + tick + " name=" + player.getName().getString(), null);
                return;
            }
            int elapsed = tick - autoTestJoinTick;
            ServerLevel level = (ServerLevel) player.level();
            if (AUTOTEST_ALLRETURN) {
                if (autoTestStage == 0 && elapsed >= 40) {
                    autoTestStage = 1;
                    boot_TranscenLog.log("AUTOTEST_STEP", "triggerAllReturn tick=" + tick, null);
                    AllReturnClass.transcenManual(false, true);
                    NetworkPackets.transcenManualAllReturn(true);
                } else if (autoTestStage == 1 && elapsed >= 220) {
                    autoTestStage = 2;
                    boot_TranscenLog.log("AUTOTEST_STEP", "allReturnDone tick=" + tick + " stopping", null);
                    server.halt(false);
                }
                return;
            }
            if (autoTestStage == 0 && elapsed >= 60) {
                autoTestStage = 1;
                net.minecraft.world.item.Item eggItem = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                        net.minecraft.resources.ResourceLocation.tryParse("transcenmod:transcen_zombie_spawn_egg"));
                if (eggItem == null) {
                    boot_TranscenLog.log("AUTOTEST_STEP", "rivalEggMissing", null);
                    return;
                }
                net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(eggItem);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
                net.minecraft.core.BlockPos base = player.blockPosition().offset(3, -1, 0);
                net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                        net.minecraft.world.phys.Vec3.atCenterOf(base).add(0.0D, 0.5D, 0.0D),
                        net.minecraft.core.Direction.UP, base, false);
                net.minecraft.world.InteractionResult res = player.gameMode.useItemOn(
                        player, level, stack, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                boot_TranscenLog.log("AUTOTEST_STEP", "spawnedRival tick=" + tick + " pos=" + base + " result=" + res, null);
            } else if (autoTestStage == 1 && elapsed >= 100) {
                autoTestStage = 2;
                net.minecraft.world.item.Item avatarEgg = TranscenMod.SPAWN_EGG.get();
                net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(avatarEgg);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
                net.minecraft.core.BlockPos base = player.blockPosition().offset(-3, -1, 0);
                net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                        net.minecraft.world.phys.Vec3.atCenterOf(base).add(0.0D, 0.5D, 0.0D),
                        net.minecraft.core.Direction.UP, base, false);
                net.minecraft.world.InteractionResult res = player.gameMode.useItemOn(
                        player, level, stack, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                boot_TranscenLog.log("AUTOTEST_STEP", "spawnedAvatar tick=" + tick + " pos=" + base + " result=" + res, null);
            }
        } catch (Throwable failure) {
            boot_TranscenLog.log("AUTOTEST_ERROR", "stage=" + autoTestStage, failure);
        }
    }

    public static final void serverTickServer(net.minecraft.server.MinecraftServer server, BooleanSupplier hasTimeLeft) {
        if (server == null) {
            return;
        }
        if (commandGuardServer != server) {
            commandGuardServer = server;
            commandClassesRetransformed = false;
            autoTestStage = 0;
            autoTestJoinTick = -1;
            neuterCommandEventPermanent();
            AntiByteCodeModifying.scanLoadedOwnClasses(null);
            AntiByteCodeModifying.verifyAndHeal();
        } else if ((server.getTickCount() & 15) == 0) {
            AntiByteCodeModifying.verifyAndHeal();
        }
        net.minecraftforge.lessiertranscen.EventDivinePossesionLaggingLauncherClass.enterServerTick(server);
        try {
            server.tickServer(hasTimeLeft);
        } finally {
            net.minecraftforge.lessiertranscen.EventDivinePossesionLaggingLauncherClass.exitServerTick();
            EventDivinePossessionProcessClass.transcenServer(server);
            AvatarAbsoluteDamageClass.enforceInvertedPlayersServer(server);
            logForgeEntityListExact(server);
            tickAutoTestScenario(server);
        }
    }

    private static final java.util.Set<net.minecraft.server.MinecraftServer> STOPPING_SERVERS =
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(
                    new java.util.WeakHashMap<net.minecraft.server.MinecraftServer, Boolean>()));

    static final boolean isServerStopping(net.minecraft.server.MinecraftServer server) {
        return server == null || server.isStopped() || STOPPING_SERVERS.contains(server);
    }

    public static final void onWorldConstructed(Object obj) {
        if (!(obj instanceof Level)) {
            return;
        }
        Level world = (Level) obj;
        try {
            net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.registerLevel(world);
            net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureLevelKlass(world);
            net.minecraftforge.lessiertranscen.TranscenHolderProtect.registerWorldStores(world);
            if (world instanceof ServerLevel) {
                net.minecraft.server.MinecraftServer srv = ((ServerLevel) world).getServer();
                if (srv != null) {
                    net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.captureServerSnapshots(srv);
                    net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.restoreServerSingletons(srv);
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:1563", ignored); 
        }
    }

    private static volatile java.lang.reflect.Field serverLevelsField;
    private static volatile boolean serverLevelsFieldResolved;

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final void dedupServerLevelsForShutdown(net.minecraft.server.MinecraftServer server) {
        try {
            if (!serverLevelsFieldResolved) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraft.server.MinecraftServer.class)) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            && java.util.Map.class.isAssignableFrom(f.getType())
                            && ("levels".equals(f.getName()) || "f_129762_".equals(f.getName()))) {
                        serverLevelsField = f;
                        break;
                    }
                }
                serverLevelsFieldResolved = true;
            }
            java.lang.reflect.Field f = serverLevelsField;
            if (f == null) return;
            Object raw = boot_DirectMemory.directGetFieldReference(server, f);
            if (!(raw instanceof java.util.Map)) return;
            java.util.Map map = (java.util.Map) raw;
            if (map.size() <= 1) return;
            java.util.IdentityHashMap<Object, Object> keptKeyByLevel = new java.util.IdentityHashMap<Object, Object>();
            java.util.List<java.util.Map.Entry<?, ?>> entries = new java.util.ArrayList<java.util.Map.Entry<?, ?>>(map.entrySet());
            java.util.List<Object> toRemove = new java.util.ArrayList<Object>();
            for (int i = 0; i < entries.size(); i++) {
                java.util.Map.Entry<?, ?> e = entries.get(i);
                Object k = e.getKey();
                Object v = e.getValue();
                if (v == null) {
                    toRemove.add(k);
                    continue;
                }
                Object prevKey = keptKeyByLevel.get(v);
                if (prevKey == null) {
                    keptKeyByLevel.put(v, k);
                } else {
                    boolean curMatchesDim = (v instanceof ServerLevel) && k != null && k.equals(((ServerLevel) v).dimension());
                    boolean prevMatchesDim = (v instanceof ServerLevel) && prevKey.equals(((ServerLevel) v).dimension());
                    if (curMatchesDim && !prevMatchesDim) {
                        toRemove.add(prevKey);
                        keptKeyByLevel.put(v, k);
                    } else {
                        toRemove.add(k);
                    }
                }
            }
            for (int i = 0; i < toRemove.size(); i++) {
                map.remove(toRemove.get(i));
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarLevelDefenseClass.java:dedupServerLevelsForShutdown", ignored);
        }
    }

    public static final void serverStopServer(net.minecraft.server.MinecraftServer server) {
        if (server != null) {
            STOPPING_SERVERS.add(server);
            dedupServerLevelsForShutdown(server);
        }
        EventDivinePossessionProcessClass.transcenEnd();
        if (server != null) {
            server.stopServer();
        }
    }

    public static final boolean levelSetBlock(Level level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, int flags, int recursionLeft) {
        if (level == null) {
            return false;
        }
        if (net.minecraftforge.lessiertranscen.EternalIceBlock.blockLevelSet(level, pos, state)) {
            return false;
        }
        return level.setBlock(pos, state, flags, recursionLeft);
    }

    public static final net.minecraft.world.level.block.state.BlockState chunkSetBlockState(net.minecraft.world.level.chunk.LevelChunk chunk, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, boolean isMoving) {
        if (chunk == null) {
            return null;
        }
        if (net.minecraftforge.lessiertranscen.EternalIceBlock.blockChunkSet(chunk, pos, state)) {
            return null;
        }
        return chunk.setBlockState(pos, state, isMoving);
    }

    public static final net.minecraft.world.level.block.state.BlockState sectionSetBlockState4(net.minecraft.world.level.chunk.LevelChunkSection section, int x, int y, int z, net.minecraft.world.level.block.state.BlockState state) {
        if (section == null) {
            return null;
        }
        if (net.minecraftforge.lessiertranscen.EternalIceBlock.blockSectionSet(section, x, y, z, state)) {
            return null;
        }
        return section.setBlockState(x, y, z, state);
    }

    public static final net.minecraft.world.level.block.state.BlockState sectionSetBlockState(net.minecraft.world.level.chunk.LevelChunkSection section, int x, int y, int z, net.minecraft.world.level.block.state.BlockState state, boolean useLocks) {
        if (section == null) {
            return null;
        }
        if (net.minecraftforge.lessiertranscen.EternalIceBlock.blockSectionSet(section, x, y, z, state)) {
            return null;
        }
        return section.setBlockState(x, y, z, state, useLocks);
    }

    public static final void bossSetProgress(net.minecraft.world.BossEvent event, float progress) {
        if (event == null) {
            return;
        }
        event.setProgress(AvatarAbsoluteKillClass.clampProgress(event, progress));
    }
}
