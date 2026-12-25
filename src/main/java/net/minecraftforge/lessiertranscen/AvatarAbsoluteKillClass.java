package net.minecraftforge.lessiertranscen;


import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import java.lang.ref.WeakReference;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.ints.AbstractInt2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.lang.invoke.*;
import java.lang.ref.*;
import java.lang.reflect.*;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=net.minecraftforge.lessiertranscen.TranscenMod.MODID)
public final class AvatarAbsoluteKillClass
{
    private AvatarAbsoluteKillClass()
    {}

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final long OBJ_ARRAY_BASE = boot_DirectMemory.directArrayBaseOffset(Object[].class);
    private static final long OBJ_ARRAY_SCALE = boot_DirectMemory.directArrayIndexScale(Object[].class);
    private static final Map<Entity,UUID> TRANSCEN_ERASED=new TranscenWeakIdentityMap<>();
    private static final Set<UUID> TRANSCEN_ERASED_UUIDS=ConcurrentHashMap.newKeySet();
    static final void transcenRemember(Entity entity)
    {
        UUID id=AvatarAbsoluteKillClass.transcenIdentity(entity);
        TRANSCEN_ERASED.put(entity,id);
        if(id!=null)
        {
            if(TRANSCEN_ERASED_UUIDS.size()>4096)TRANSCEN_ERASED_UUIDS.clear();
            TRANSCEN_ERASED_UUIDS.add(id);
        }
    }
    static final boolean isErasedEntity(Object obj)
    {
        if(!(obj instanceof Entity))return false;
        Entity entity=(Entity)obj;
        if(TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return false;
        if(AvatarAbsoluteKillClass.transcenRefuse(entity))return true;
        if(!TRANSCEN_ERASED.isEmpty()&&TRANSCEN_ERASED.containsKey(entity))return true;
        if(!TRANSCEN_ERASED_UUIDS.isEmpty())
        {
            UUID id=safeUuid(entity);
            if(id!=null&&TRANSCEN_ERASED_UUIDS.contains(id))return true;
        }
        return false;
    }
    @net.minecraftforge.eventbus.api.SubscribeEvent public static final void transcenJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event)
    {
        if(AvatarAbsoluteKillClass.transcenRefuse(event.getEntity()))
        {event.setCanceled(true);return;}
        Entity entity=event.getEntity();if(TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        UUID erased=TRANSCEN_ERASED.get(entity);if(erased!=null&&erased.equals(AvatarAbsoluteKillClass.transcenIdentity(entity)))
        {event.setCanceled(true);entity.removalReason=Entity.RemovalReason.DISCARDED;}
    }
/** Silent manifestation purge: copy each world index once, rather than once per entity. */
    static final void transcenEraseBatch(ServerLevel world,Collection<Entity> entities)
    {
        transcenEraseBatch(world,entities,false);
    }
    static final void transcenPurgeBatch(ServerLevel world,Collection<Entity> entities)
    {transcenEraseBatch(world,entities,true);}
    private static final void transcenEraseBatch(ServerLevel world,Collection<Entity> entities,boolean purge)
    {
        if(entities.isEmpty())return;
        Set<Entity> erased=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Entity candidate:entities)
        {
            if(candidate!=null&&candidate.level()==world&&(AvatarKillselfClass.transcenAllowed(candidate)||(!TranscenHiddenEntities.isAvatar(candidate)&&!AvatarAbsoluteDamageClass.transcenIgnored(candidate))))
            {
                erased.add(candidate);
            }
        }
        if(erased.isEmpty())return;
        try(TranscenFinalization transaction=AvatarAbsoluteKillClass.transcenFinalization(erased))
        {
        Set<UUID> uuids=new HashSet<>();
        Set<Class<?>> neutered=Collections.newSetFromMap(new IdentityHashMap<>());
        for (Entity entity : erased) {
            Class<?> entityClass = entity.getClass();
            if (neutered.add(entityClass)) {
                net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClass(entityClass);
            }
            AvatarAbsoluteKillClass.scrubImmediateForVictim(entity);
            NetworkPackets.transcenRemove(entity, false);
            List<UUID> linkedForRemove = foreignLinkedUuidsOf(entity);
            for (int li = 0; li < linkedForRemove.size(); li++) {
                NetworkPackets.sendLinkedForeignRemove(world, entity.getId(), linkedForRemove.get(li));
            }
            if (purge) {
                AvatarAbsoluteKillClass.transcenMarkPurge(entity);
            } else {
                AvatarAbsoluteKillClass.transcenMark(entity);
            }
            AvatarAbsoluteKillClass.transcenSeal(entity);
            if (!purge) {
                transcenRemember(entity);
            }
            UUID entityUuid = entity.getUUID();
            uuids.add(entityUuid);
            EngenderHooks.clearForcedDead(entityUuid);
        }
        Int2ObjectMap<ChunkMap.TrackedEntity> tracking=transcenFilterTrackedInts(world.getChunkSource().chunkMap.entityMap,erased);
        int[] removeIds = new int[erased.size()];
        int removeCount = 0;
        for (Entity entity : erased) {
            if (!TranscenHiddenEntities.isAnyOwnEntity(entity)) {
                removeIds[removeCount++] = entity.getId();
            }
        }
        if (removeCount > 0) {
            int[] packetIds = removeCount == removeIds.length ? removeIds : Arrays.copyOf(removeIds, removeCount);
            net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket removePacket =
                    new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(packetIds);
            for (ServerPlayer player : world.players()) {
                try {
                    if (player != null && player.connection != null) {
                        player.connection.send(removePacket);
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:169", ignored); 
                }
            }
        }
        Int2ObjectMap<Entity> byId=transcenFilterEntityInts(world.entityManager.visibleEntityStorage.byId,erased);
        Map<UUID,Entity> byUuid=transcenFilterEntityMap(world.entityManager.visibleEntityStorage.byUuid,erased);
        Set<UUID> known=transcenFilterUuidSet(world.entityManager.knownUuids,uuids);
        Int2ObjectMap<Entity> active=transcenFilterEntityInts(world.entityTickList.active,erased);
        Int2ObjectMap<Entity> passive=transcenFilterEntityInts(world.entityTickList.passive,erased);
        // Replace iterated with a filtered copy first, then attempt bounded key removal on the old table (zero iterator.remove spin).
        Int2ObjectMap<Entity> oldIterated=world.entityTickList.iterated;
        if(oldIterated!=null)
        {
            world.entityTickList.iterated=transcenFilterEntityInts(oldIterated,erased);
            transcenRemoveErasedKeysBounded(oldIterated,erased,"iterated table rejects direct removal");
        }
        Set<Mob> navigating=transcenFilterMobSet(world.navigatingMobs,erased);
        Int2ObjectMap<PartEntity<?>> parts=transcenFilterPartInts(world.dragonParts,erased);
        world.getChunkSource().chunkMap.entityMap=tracking;world.entityManager.visibleEntityStorage.byId=byId;world.entityManager.visibleEntityStorage.byUuid=byUuid;
        world.entityManager.knownUuids=known;world.entityTickList.active=active;world.entityTickList.passive=passive;world.navigatingMobs=navigating;world.dragonParts=parts;
        eraseSectionsContaining(world.entityManager.sectionStorage.sections.values(), erased);
        for(Entity entity:erased)
        {
            if(entity instanceof LivingEntity)AvatarAbsoluteKillClass.transcenRetire((LivingEntity)entity);
            AvatarKillselfClass.transcenRetire(entity);transcenDeepErase(entity);transcenInvalidate(entity);
            for(ServerPlayer player:world.players())entity.stopSeenByPlayer(player);
            if(entity instanceof EnderDragon&&world.getDragonFight()!=null)world.getDragonFight().setDragonKilled((EnderDragon)entity);
        }
        }
    }
    private static final void transcenKill(Entity entity)
    {
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        if(entity.level() instanceof ServerLevel&&entity instanceof LivingEntity)
        {
            final ServerLevel server=(ServerLevel)entity.level();
            final LivingEntity living=(LivingEntity)entity;
            server.getServer().execute(new Runnable()
            {
                @Override public final void run()
                {try
                {living.dropAllDeathLoot(server.damageSources().generic());}catch(Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:227", ignored); }}
            });
        }
        transcenErase(entity);
    }
    static final void transcenKillBatch(final ServerLevel level,Collection<Entity> entities)
    {
        List<Entity> victims=new ArrayList<Entity>();
        for(Entity entity:entities)
        {
            if(entity==null||AvatarAbsoluteDamageClass.transcenIgnored(entity)||TranscenHiddenEntities.isAvatar(entity))continue;
            victims.add(entity);
            if(entity instanceof LivingEntity)
            {
                final LivingEntity living=(LivingEntity)entity;
                level.getServer().execute(new Runnable()
                {
                    @Override public final void run()
                    {try
                    {living.dropAllDeathLoot(level.damageSources().generic());}catch(Throwable failure)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:247", failure); AvatarAbsoluteKillClass.transcenFailure("death loot",failure);}}
                });
            }
        }
        transcenEraseBatch(level,victims);
    }
    static final <T> Int2ObjectMap<T> transcenCopyInts(Int2ObjectMap<T> source)
    {return new Int2ObjectOpenHashMap<>(source);}
    private static final <T> Set<T> transcenCopySet(Set<T> source)
    {return new HashSet<>(source);}
    static final <K,V> Map<K,V> transcenCopyMap(Map<K,V> source)
    {return new HashMap<>(source);}
    static final <T> List<T> transcenCopyList(List<T> source)
    {return new ArrayList<>(source);}

    static final Int2ObjectMap<Entity> transcenFilterEntityInts(Int2ObjectMap<Entity> source, Set<Entity> erased)
    {
        Int2ObjectOpenHashMap<Entity> out = new Int2ObjectOpenHashMap<Entity>(source != null ? Math.max(4, source.size()) : 4);
        if (source != null)
        {
            for (Int2ObjectMap.Entry<Entity> entry : source.int2ObjectEntrySet())
            {
                Entity val = entry.getValue();
                if (!erased.contains(val))
                {
                    out.put(entry.getIntKey(), val);
                }
            }
        }
        return out;
    }

    static final Int2ObjectMap<ChunkMap.TrackedEntity> transcenFilterTrackedInts(Int2ObjectMap<ChunkMap.TrackedEntity> source, Set<Entity> erased)
    {
        Int2ObjectOpenHashMap<ChunkMap.TrackedEntity> out = new Int2ObjectOpenHashMap<ChunkMap.TrackedEntity>(source != null ? Math.max(4, source.size()) : 4);
        if (source != null)
        {
            for (Int2ObjectMap.Entry<ChunkMap.TrackedEntity> entry : source.int2ObjectEntrySet())
            {
                ChunkMap.TrackedEntity val = entry.getValue();
                if (val == null || !erased.contains(val.entity))
                {
                    out.put(entry.getIntKey(), val);
                }
            }
        }
        return out;
    }

    static final Int2ObjectMap<PartEntity<?>> transcenFilterPartInts(Int2ObjectMap<PartEntity<?>> source, Set<Entity> erased)
    {
        Int2ObjectOpenHashMap<PartEntity<?>> out = new Int2ObjectOpenHashMap<PartEntity<?>>(source != null ? Math.max(4, source.size()) : 4);
        if (source != null)
        {
            for (Int2ObjectMap.Entry<PartEntity<?>> entry : source.int2ObjectEntrySet())
            {
                PartEntity<?> val = entry.getValue();
                if (val == null || !erased.contains(val.getParent()))
                {
                    out.put(entry.getIntKey(), val);
                }
            }
        }
        return out;
    }

    static final Map<UUID, Entity> transcenFilterEntityMap(Map<UUID, Entity> source, Set<Entity> erased)
    {
        HashMap<UUID, Entity> out = new HashMap<UUID, Entity>(source != null ? Math.max(8, source.size() * 2) : 8);
        if (source != null)
        {
            for (Map.Entry<UUID, Entity> entry : source.entrySet())
            {
                Entity val = entry.getValue();
                if (!erased.contains(val))
                {
                    out.put(entry.getKey(), val);
                }
            }
        }
        return out;
    }

    private static final Set<UUID> transcenFilterUuidSet(Set<UUID> source, Set<UUID> removed)
    {
        HashSet<UUID> out = new HashSet<UUID>(source != null ? Math.max(8, source.size() * 2) : 8);
        if (source != null)
        {
            for (UUID u : source)
            {
                if (!removed.contains(u))
                {
                    out.add(u);
                }
            }
        }
        return out;
    }

    private static final Set<Mob> transcenFilterMobSet(Set<Mob> source, Set<Entity> erased)
    {
        HashSet<Mob> out = new HashSet<Mob>(source != null ? Math.max(8, source.size() * 2) : 8);
        if (source != null)
        {
            for (Mob m : source)
            {
                if (!erased.contains(m))
                {
                    out.add(m);
                }
            }
        }
        return out;
    }

    static final List<Entity> transcenFilterList(List<Entity> source, Set<Entity> erased)
    {
        int n = source != null ? source.size() : 0;
        ArrayList<Entity> out = new ArrayList<Entity>(n);
        for (int i = 0; i < n; i++)
        {
            Entity item = source.get(i);
            if (!erased.contains(item))
            {
                out.add(item);
            }
        }
        return out;
    }

    static final void transcenRemoveErasedKeysBounded(Int2ObjectMap<Entity> table, Set<Entity> erased, String failureTag)
    {
        if (table == null || erased == null || erased.isEmpty())
        {
            return;
        }
        try
        {
            int[] keys = new int[Math.min(Math.max(4, erased.size()), 64)];
            int count = 0;
            for (Int2ObjectMap.Entry<Entity> entry : table.int2ObjectEntrySet())
            {
                if (erased.contains(entry.getValue()))
                {
                    if (count == keys.length)
                    {
                        keys = Arrays.copyOf(keys, keys.length * 2);
                    }
                    keys[count++] = entry.getIntKey();
                }
            }
            for (int i = 0; i < count; i++)
            {
                table.remove(keys[i]);
            }
        } catch (RuntimeException failure)
        {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:boundedRemove", failure);
            AvatarAbsoluteKillClass.transcenFailure(failureTag, failure);
        }
    }
    static final void transcenDeepErase(Entity entity)
    {
        try
        {transcenDirectErase(entity);}
        catch(RuntimeException failure)
        {net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("DEEP_ERASE_FAIL","uuid="+entity.getUUID(),failure);}
    }
    static final void transcenErase(Entity entity)
    {
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        if(entity.level() instanceof ServerLevel)
        {
            transcenEraseBatch((ServerLevel)entity.level(),List.of(entity));
            return;
        }
        transcenRemember(entity);
        if(entity.level().isClientSide)net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenErase(entity);
        transcenInvalidate(entity);
    }
    static final void transcenInvalidate(Entity entity)
    {
        entity.isAddedToWorld=true;entity.removalReason=Entity.RemovalReason.DISCARDED;
        entity.noPhysics=true;entity.invulnerable=false;entity.canUpdate=false;
        entity.passengers=ImmutableList.of();entity.levelCallback=EntityInLevelCallback.NULL;
        entity.bb=new AABB(entity.getX(),entity.getY(),entity.getZ(),entity.getX(),entity.getY(),entity.getZ());
        if(entity instanceof LivingEntity)
        {LivingEntity living=(LivingEntity)entity;living.dead=true;living.deathTime=0;}
    }

    static final void eraseSectionsContaining(Collection<EntitySection<Entity>> sections, Set<Entity> erased) {
        if (sections == null || erased == null || erased.isEmpty()) {
            return;
        }
        for (EntitySection<Entity> section : new ArrayList<EntitySection<Entity>>(sections)) {
            if (section == null || section.storage == null || section.storage.allInstances == null) {
                continue;
            }
            List<Entity> currentAll = section.storage.allInstances;
            boolean hit = false;
            for (int i = 0, n = currentAll.size(); i < n; i++) {
                if (erased.contains(currentAll.get(i))) {
                    hit = true;
                    break;
                }
            }
            if (!hit) {
                continue;
            }
            List<Entity> remaining = transcenFilterList(currentAll, erased);
            HashMap<Class<?>, List<Entity>> classes = new HashMap<Class<?>, List<Entity>>();
            classes.put(section.storage.baseClass, remaining);
            if (section.storage.byClass != null) {
                for (Map.Entry<Class<?>, List<Entity>> entry : section.storage.byClass.entrySet()) {
                    Class<?> key = entry.getKey();
                    List<Entity> bucket = entry.getValue();
                    if (key == null || key == section.storage.baseClass || bucket == null) {
                        continue;
                    }
                    classes.put(key, transcenFilterList(bucket, erased));
                }
            }
            section.storage.allInstances = remaining;
            section.storage.byClass = classes;
        }
    }

    // ===== Non-container detachment extras =====
    private static final void transcenDirectErase(Entity entity) {
        if (AvatarAbsoluteDamageClass.transcenIgnored(entity) || TranscenHiddenEntities.isAvatar(entity)) {
            return;
        }
        entity.stopRiding();
        for (Entity passenger : new ArrayList<Entity>(entity.getPassengers())) {
            passenger.stopRiding();
        }
        if (entity.level() instanceof ServerLevel) {
            ServerLevel serverLevel = (ServerLevel) entity.level();
            entity.updateDynamicGameEventListener(new java.util.function.BiConsumer<DynamicGameEventListener<?>, ServerLevel>() {
                @Override
                public final void accept(DynamicGameEventListener<?> listener, ServerLevel level) {
                    listener.remove(level);
                }
            });
            serverLevel.getScoreboard().entityRemoved(entity);
        } else if (entity.level() != null && entity.level().isClientSide) {
            entity.unRide();
        }
        net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenReleaseCaps(entity);
        if (entity instanceof LivingEntity) {
            LivingEntity living = (LivingEntity) entity;
            living.brain.clearMemories();
        }
    }

    private static final boolean isContainerInternal(Object value) {
        if (value == null || value instanceof Entity || value instanceof UUID || value instanceof String
                || value instanceof Number || value instanceof Boolean || value instanceof Enum<?>
                || value instanceof Class<?> || value instanceof net.minecraft.world.level.Level
                || value instanceof net.minecraft.server.MinecraftServer
                || value instanceof net.minecraft.world.entity.EntityType<?>
                || value instanceof Thread || value instanceof ClassLoader || value instanceof Throwable) {
            return false;
        }
        if (value instanceof Object[] || value instanceof Map || value instanceof Collection || value instanceof Map.Entry) {
            return true;
        }
        String name = value.getClass().getName();
        if (name.startsWith("java.util.")) {
            return !name.startsWith("java.util.regex.") && !name.startsWith("java.util.zip.")
                    && !name.startsWith("java.util.jar.") && !name.startsWith("java.util.logging.")
                    && !name.equals("java.util.Locale");
        }
        return name.startsWith("it.unimi.dsi.fastutil.") || name.startsWith("com.google.common.collect.");
    }

    static final void transcenReset() {
    }

    public static final void transcenDiscoverTask(Object task) {
    }

    // ===== Lock-free per-instance provenance & controller freeze snapshot =====
    private static final Object LINK_MUTATION_LOCK = new Object();
    private static volatile Object[] linkedObjectRefs = new Object[0];
    private static volatile Object[] retiredControllerRefs = new Object[0];
    private static volatile boolean transcenEnabled;
    private static final ClassValue<java.util.concurrent.atomic.AtomicBoolean> TRANSCEN_TYPES = new ClassValue<java.util.concurrent.atomic.AtomicBoolean>() {
        @Override
        protected final java.util.concurrent.atomic.AtomicBoolean computeValue(Class<?> type) {
            return new java.util.concurrent.atomic.AtomicBoolean();
        }
    };
    static final ThreadLocal<UUID> TRANSCEN_CONTEXT = new ThreadLocal<UUID>();

    private static final Object[] appendWeakPair(Object[] current, Object key, UUID root, int maxPairs) {
        int livePairs = 0;
        for (int i = 0; i + 1 < current.length; i += 2) {
            Object target = ((WeakReference<?>) current[i]).get();
            if (target == key) {
                Object[] updated = current.clone();
                updated[i + 1] = root;
                return updated;
            }
            if (target != null) {
                livePairs++;
            }
        }
        int keepPairs = Math.min(livePairs, maxPairs - 1);
        int skipPairs = livePairs - keepPairs;
        Object[] next = new Object[(keepPairs + 1) * 2];
        int write = 0;
        for (int i = 0; i + 1 < current.length; i += 2) {
            WeakReference<?> ref = (WeakReference<?>) current[i];
            if (ref.get() == null) {
                continue;
            }
            if (skipPairs > 0) {
                skipPairs--;
                continue;
            }
            if (write + 1 < next.length - 2) {
                next[write++] = ref;
                next[write++] = current[i + 1];
            }
        }
        next[write++] = new WeakReference<Object>(key);
        next[write] = root;
        return next;
    }

    private static final UUID lookupWeakPair(Object[] snapshot, Object key) {
        for (int i = 0; i + 1 < snapshot.length; i += 2) {
            WeakReference<?> ref = (WeakReference<?>) snapshot[i];
            if (ref != null && ref.get() == key) {
                return (UUID) snapshot[i + 1];
            }
        }
        return null;
    }

    private static final void transcenBind(Object value, UUID root) {
        if (value == null || root == null || (value instanceof net.minecraft.world.entity.Entity && AvatarAbsoluteKillClass.transcenExempt((net.minecraft.world.entity.Entity) value))) {
            return;
        }
        if (value instanceof String || value instanceof Number || value instanceof Enum<?> || value instanceof Class<?>
                || value instanceof UUID || value instanceof Map || value instanceof Collection || value instanceof Object[]
                || value instanceof net.minecraft.world.level.Level || value instanceof net.minecraft.world.entity.EntityType<?>
                || value instanceof net.minecraft.server.MinecraftServer) {
            return;
        }
        TRANSCEN_TYPES.get(value.getClass()).set(true);
        synchronized (LINK_MUTATION_LOCK) {
            linkedObjectRefs = appendWeakPair(linkedObjectRefs, value, root, 512);
            transcenEnabled = true;
        }
    }

    static final UUID transcenRoot(Object value) {
        if (!transcenEnabled || value == null || !TRANSCEN_TYPES.get(value.getClass()).get()) {
            return null;
        }
        return lookupWeakPair(linkedObjectRefs, value);
    }

    private static final void transcenFreezeController(Object owner, UUID root) {
        if (owner == null || root == null) {
            return;
        }
        TRANSCEN_TYPES.get(owner.getClass()).set(true);
        synchronized (LINK_MUTATION_LOCK) {
            linkedObjectRefs = appendWeakPair(linkedObjectRefs, owner, root, 512);
            retiredControllerRefs = appendWeakPair(retiredControllerRefs, owner, root, 256);
            transcenEnabled = true;
        }
    }

    private static final UUID transcenRetiredRoot(Object value) {
        if (!transcenEnabled || value == null || !TRANSCEN_TYPES.get(value.getClass()).get()) {
            return null;
        }
        return lookupWeakPair(retiredControllerRefs, value);
    }

    static final TranscenScope transcenEnter(UUID root) {
        return new TranscenScope(root);
    }

    public static final class TranscenScope implements AutoCloseable {
        private final UUID transcenPrevious = TRANSCEN_CONTEXT.get();
        private TranscenScope(UUID root) {
            if (root == null) {
                TRANSCEN_CONTEXT.remove();
            } else {
                TRANSCEN_CONTEXT.set(root);
            }
        }
        public final void close() {
            if (transcenPrevious == null) {
                TRANSCEN_CONTEXT.remove();
            } else {
                TRANSCEN_CONTEXT.set(transcenPrevious);
            }
        }
    }

    public static final void transcenLink(Object owner, Object value) {
    }

    public static final Runnable transcenRunnable(final Runnable task) {
        return task;
    }

    public static final <T> Callable<T> transcenCallable(final Callable<T> task) {
        return task;
    }

    public static final <T> java.util.function.Supplier<T> transcenSupplier(final java.util.function.Supplier<T> task) {
        return task;
    }

    public static final <T> java.util.function.Consumer<T> transcenConsumer(final java.util.function.Consumer<T> task) {
        return task;
    }

    public static final <T, R> java.util.function.Function<T, R> transcenFunction(final java.util.function.Function<T, R> task) {
        return task;
    }

    public static final <T, U> java.util.function.BiConsumer<T, U> transcenBiConsumer(final java.util.function.BiConsumer<T, U> task) {
        return task;
    }

    public static final <T, U, R> java.util.function.BiFunction<T, U, R> transcenBiFunction(final java.util.function.BiFunction<T, U, R> task) {
        return task;
    }

    private static final void transcenClear() {
        synchronized (LINK_MUTATION_LOCK) {
            linkedObjectRefs = new Object[0];
            retiredControllerRefs = new Object[0];
            transcenEnabled = false;
        }
        TRANSCEN_CONTEXT.remove();
    }

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final int MAX_MAP = 1024;
    private static final int MAX_CHAIN = 256;
    private static final int SYNC_SCRUB_DEPTH = 2;
    private static final int SYNC_SCRUB_BUDGET = 512;
    private static final int MAX_NESTED_CAP = 128;
    private static final int HIT_FIELD = 1;
    private static final int HIT_HASH_MAP = 2;
    private static final int HIT_CONCURRENT_MAP = 3;
    private static final int HIT_WEAK_MAP = 4;
    private static final int HIT_IDENTITY_MAP = 5;
    private static final int HIT_ARRAY_LIST = 6;
    private static final int HIT_COW_LIST = 7;
    private static final int HIT_LINKED_LIST = 8;
    private static final int HIT_ARRAY_DEQUE = 9;
    private static final int HIT_CUSTOM_MAP = 10;

    private static final class CustomMapLayout {
        static final CustomMapLayout NONE = new CustomMapLayout(-1L, -1L, null, null);
        final long tableOff;
        final long sizeOff;
        final Object tombstone;
        final MethodHandle removeHandle;

        CustomMapLayout(long tableOff, long sizeOff, Object tombstone, MethodHandle removeHandle) {
            this.tableOff = tableOff;
            this.sizeOff = sizeOff;
            this.tombstone = tombstone;
            this.removeHandle = removeHandle;
        }
    }

    private static final class CustomEntryLayout {
        static final CustomEntryLayout NONE = new CustomEntryLayout(-1L, -1L, -1L);
        final long keyOff;
        final long valOff;
        final long nextOff;

        CustomEntryLayout(long keyOff, long valOff, long nextOff) {
            this.keyOff = keyOff;
            this.valOff = valOff;
            this.nextOff = nextOff;
        }
    }

    private static final Map<Class<?>, CustomMapLayout> CUSTOM_MAP_LAYOUTS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, CustomEntryLayout> CUSTOM_ENTRY_LAYOUTS = new TranscenWeakIdentityMap<>();

    private static final Set<UUID> TARGET_UUIDS = ConcurrentHashMap.newKeySet();
    private static final Set<Entity> TARGET_ENTITIES = Collections.newSetFromMap(new TranscenWeakIdentityMap<>());
    private static final Set<Object> TARGET_OBJECTS = Collections.newSetFromMap(new TranscenWeakIdentityMap<>());
    private static final Object TARGET_SNAP_LOCK = new Object();
    private static volatile Entity[] targetEntitySnapshot = new Entity[0];
    private static volatile Object[] targetObjectSnapshot = new Object[0];

    private static final Map<Class<?>, List<Field>> STATIC_FIELDS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, List<Slot>> CLASS_STATIC_SLOTS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, long[]> WRAPPER_REF_OFFSETS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, long[]> CONTAINER_REF_OFFSETS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, long[]> OWN_FOREIGN_REF_OFFSETS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, long[]> OWN_FOREIGN_UUID_OFFSETS = new TranscenWeakIdentityMap<>();
    private static final Map<Class<?>, Boolean> NETWORK_PACKET_CLASS_CACHE = new TranscenWeakIdentityMap<>();
    private static final Map<UUID, String> TUMBLING_FOREIGN_PREFIX = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> SKIP_TUMBLING_CLIENT_UUIDS = new ThreadLocal<>();
    private static final Set<String> ACTIVE_TARGET_PREFIXES = ConcurrentHashMap.newKeySet();
    private static volatile Map<String, List<Slot>> PREFIX_CONTAINER_SLOTS = Map.of();
    private static volatile Map<String, Set<Class<?>>> PREFIX_NATIVE_CLASSES = Map.of();
    private static final Map<String, Set<Class<?>>> DISCOVERED_BODY_CLASSES = new ConcurrentHashMap<>();
    private static final Set<UUID> HOT_UUIDS = ConcurrentHashMap.newKeySet();
    private static final CopyOnWriteArrayList<Slot> SERVER_HOT_SLOTS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Slot> CLIENT_HOT_SLOTS = new CopyOnWriteArrayList<>();
    private static volatile int serverHotTickMod;
    private static volatile int clientHotTickMod;
    private static volatile int serverHotQuietTicks;
    private static volatile int clientHotQuietTicks;
    private static final int MAX_HOT_SLOTS = 16;
    private static final int MAX_HOT_QUIET_TICKS = 30;
    private static final ThreadLocal<Boolean> HARVESTED_NEW_UUID = new ThreadLocal<>();

    private static volatile boolean containerOffsetsReady;
    private static long hmTableOff = -1L;
    private static long hmSizeOff = -1L;
    private static Class<?> hmNodeClass;
    private static long hmNodeHashOff = -1L;
    private static long hmNodeKeyOff = -1L;
    private static long hmNodeValOff = -1L;
    private static long hmNodeNextOff = -1L;
    private static long lhmHeadOff = -1L;
    private static long lhmTailOff = -1L;
    private static Class<?> lhmEntryClass;
    private static long lhmEntryBeforeOff = -1L;
    private static long lhmEntryAfterOff = -1L;
    private static long chmTableOff = -1L;
    private static long chmBaseCountOff = -1L;
    private static Class<?> chmNodeClass;
    private static long chmNodeHashOff = -1L;
    private static long chmNodeKeyOff = -1L;
    private static long chmNodeValOff = -1L;
    private static long chmNodeNextOff = -1L;
    private static Class<?> chmTreeBinClass;
    private static long chmTreeBinFirstOff = -1L;
    private static long whmTableOff = -1L;
    private static long whmSizeOff = -1L;
    private static long whmEntryValOff = -1L;
    private static long whmEntryNextOff = -1L;
    private static long refReferentOff = -1L;
    private static long ihmTableOff = -1L;
    private static long ihmSizeOff = -1L;
    private static long alDataOff = -1L;
    private static long alSizeOff = -1L;
    private static long cowArrayOff = -1L;
    private static long llSizeOff = -1L;
    private static long llFirstOff = -1L;
    private static long llLastOff = -1L;
    private static long llNodeItemOff = -1L;
    private static long llNodeNextOff = -1L;
    private static long llNodePrevOff = -1L;
    private static long adElemsOff = -1L;
    private static long adHeadOff = -1L;
    private static long adTailOff = -1L;

    private static volatile int remainingScrubPasses;
    private static volatile int emptyScrubPasses;
    private static volatile long scanEpoch;
    private static volatile boolean serverTickActive;
    private static volatile boolean clientTickActive;
    private static final ConcurrentLinkedQueue<Object[]> SERVER_COMMIT_QUEUE = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<Object[]> CLIENT_COMMIT_QUEUE = new ConcurrentLinkedQueue<>();
    private static final Object SCAN_WAKE_LOCK = new Object();
    private static final AtomicBoolean SCANNER_STARTED = new AtomicBoolean();

    private record Slot(Object base, long offset, Class<?> fieldType, String owner, String name, Class<?> ownerClass)
    {}
    static final void warmupIndex() {
        // Lazy per-mod-prefix indexing on actual foreign kill only; never scan all loaded mods at boot.
    }

    static final List<UUID> foreignLinkedUuidsOf(Entity victim) {
        if (victim == null || AvatarAbsoluteDamageClass.transcenIgnored(victim) || TranscenHiddenEntities.isAvatar(victim)) {
            return List.of();
        }
        return extractOwnForeignUuids(victim, safeUuid(victim));
    }

    /**
     * Freezes 1-to-1 bidirectional foreign controller POJOs (e.g. non-Entity controller <-> proxy Entity)
     * and notifies clients of linked foreign owner UUIDs so custom renderers play the forced 20-tick
     * tumble + red flash before final erasure.
     */
    static final void freezeVictimAtTickZero(Entity victim) {
        if (victim == null || AvatarAbsoluteDamageClass.transcenIgnored(victim) || TranscenHiddenEntities.isAvatar(victim)) {
            return;
        }
        scrubEventBusDirect(victim);
        Class<?> cls = victim.getClass();
        // Class-wide ConstMethod neutering mutates every instance of cls and its non-vanilla superclasses
        // (e.g. BossEntity). Only invoke it at tick 0 for hidden/unmodifiable classes or during allReturn;
        // regular modifiable classes are frozen per-instance via CFLH transcenTick/transcenFinalizing +
        // Unsafe backing-health writes without corrupting sibling live instances.
        if (cls.isHidden() || !TranscenNative.isModifiable(cls) || AllReturnClass.transcenActive) {
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClass(cls);
        }
    }

    static final void freezeLinkedControllersForTumble(Entity victim, UUID root) {
        if (victim == null || root == null || AvatarAbsoluteDamageClass.transcenIgnored(victim) || TranscenHiddenEntities.isAvatar(victim)) {
            return;
        }
        UUID selfId = safeUuid(victim);
        String victimPrefix = foreignPackagePrefix(victim.getClass());
        List<UUID> foreignUuids = extractOwnForeignUuids(victim, selfId);
        for (int i = 0; i < foreignUuids.size(); i++) {
            UUID linkedId = foreignUuids.get(i);
            if (victimPrefix != null) {
                TUMBLING_FOREIGN_PREFIX.put(linkedId, victimPrefix);
                freezeServerBodiesForUuid(victimPrefix, linkedId, root);
            }
            if (victim.level() != null && !victim.level().isClientSide) {
                NetworkPackets.sendLinkedForeignCut(victim.level(), victim.getId(), linkedId);
            }
        }
        for (Object owner : extractOwnForeignOwners(victim)) {
            recordDiscoveredBodyClass(owner.getClass());
            retireOwnerBossEvents(owner);
            for (long off : wrapperRefOffsets(owner.getClass())) {
                if (boot_DirectMemory.directGetReference(owner, off) == victim) {
                    AvatarAbsoluteKillClass.transcenFreezeController(owner, root);
                    break;
                }
            }
        }
    }

    private static final void freezeServerBodiesForUuid(String prefix, UUID linkedId, UUID root) {
        if (prefix == null || linkedId == null || root == null) {
            return;
        }
        List<Slot> slots = PREFIX_CONTAINER_SLOTS.get(prefix);
        if (slots == null) {
            slots = indexSinglePrefix(prefix);
        }
        if (slots == null || slots.isEmpty()) {
            return;
        }
        ensureContainerOffsets();
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (isClientOwnerName(slot.owner)) {
                continue;
            }
            try {
                Object val = boot_DirectMemory.directGetReference(slot.base, slot.offset);
                if (val == null) {
                    continue;
                }
                Object mapped = lookupMapValueByUuidUnsafe(val, linkedId);
                if (isForeignBodyCandidate(mapped) && !isClientOwnerName(mapped.getClass().getName())) {
                    transcenFreezeController(mapped, root);
                    recordDiscoveredBodyClass(mapped.getClass());
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:747", ignored); 
            }
        }
    }

    private static final Object lookupMapValueByUuidUnsafe(Object container, UUID keyUuid) {
        if (container == null || keyUuid == null) {
            return null;
        }
        int kind = containerKindOf(container);
        if (kind == HIT_CONCURRENT_MAP && chmTableOff >= 0L && chmNodeKeyOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReferenceVolatile(container, chmTableOff);
            if (!(tableObj instanceof Object[])) {
                return null;
            }
            Object[] table = (Object[]) tableObj;
            int n = table.length;
            if (n == 0) {
                return null;
            }
            int h = keyUuid.hashCode();
            int spread = (h ^ (h >>> 16)) & 0x7fffffff;
            Object head = boot_DirectMemory.directGetReferenceVolatile(table, (long) OBJ_ARRAY_BASE + (long) (spread & (n - 1)) * (long) OBJ_ARRAY_SCALE);
            if (head == null) {
                return null;
            }
            Object cur = (chmTreeBinClass != null && chmTreeBinClass.isInstance(head))
                    ? (chmTreeBinFirstOff >= 0L ? boot_DirectMemory.directGetReferenceVolatile(head, chmTreeBinFirstOff) : null) : head;
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object k = boot_DirectMemory.directGetReference(cur, chmNodeKeyOff);
                if (keyUuid.equals(k)) {
                    return boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeValOff);
                }
                cur = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeNextOff);
            }
            return null;
        }
        if (kind == HIT_HASH_MAP && hmTableOff >= 0L && hmNodeKeyOff >= 0L && hmNodeValOff >= 0L && hmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReference(container, hmTableOff);
            if (!(tableObj instanceof Object[])) {
                return null;
            }
            Object[] table = (Object[]) tableObj;
            int n = table.length;
            if (n == 0) {
                return null;
            }
            int h = keyUuid.hashCode();
            int spread = h ^ (h >>> 16);
            Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) (spread & (n - 1)) * (long) OBJ_ARRAY_SCALE);
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object k = boot_DirectMemory.directGetReference(cur, hmNodeKeyOff);
                if (keyUuid.equals(k)) {
                    return boot_DirectMemory.directGetReference(cur, hmNodeValOff);
                }
                cur = boot_DirectMemory.directGetReference(cur, hmNodeNextOff);
            }
        }
        return null;
    }

    /** Client-side immediate cleanup for a non-Entity body UUID once its 20-tick forced death tumble completes. */
    static final void scrubClientForeignUuid(UUID linkedUuid) {
        if (linkedUuid == null || isProtectedUuid(linkedUuid, null)) {
            return;
        }
        String prefix = TUMBLING_FOREIGN_PREFIX.remove(linkedUuid);
        TARGET_UUIDS.add(linkedUuid);
        HOT_UUIDS.add(linkedUuid);
        if (prefix != null) {
            ACTIVE_TARGET_PREFIXES.add(prefix);
            scrubPrefixSlots(prefix, true);
        } else if (!CLIENT_HOT_SLOTS.isEmpty()) {
            scrubHotSlots(CLIENT_HOT_SLOTS, true);
        }
        if (!ACTIVE_TARGET_PREFIXES.isEmpty()) {
            remainingScrubPasses = 1;
            emptyScrubPasses = 0;
            wakeBackgroundScanner();
        }
    }

    /**
     * Marks a killed/erased entity, extracts both 1-hop foreign owner POJOs and foreign owner UUIDs,
     * directly scrubs static containers across the victim's mod root package with pure-Unsafe structural
     * unlinking, captures discovered non-Entity body objects/managers, and wakes the background scanner.
     */
    static final void scrubImmediateForVictim(Entity victim) {
        if (victim == null || AvatarAbsoluteDamageClass.transcenIgnored(victim) || TranscenHiddenEntities.isAvatar(victim)) {
            return;
        }
        UUID id = safeUuid(victim);
        if (id != null) {
            TARGET_UUIDS.add(id);
            HOT_UUIDS.add(id);
        }
        TARGET_ENTITIES.add(victim);

        // O(1) direct removal from MinecraftForge.EVENT_BUS (bypasses unregister hooks).
        scrubEventBusDirect(victim);

        // O(1) pure-Unsafe foreign UUID link extraction (e.g. proxy Entity -> ownerId UUID -> non-Entity body in static Map).
        List<UUID> linkedUuids = extractOwnForeignUuids(victim, id);
        for (int i = 0; i < linkedUuids.size(); i++) {
            UUID linkedId = linkedUuids.get(i);
            TARGET_UUIDS.add(linkedId);
            HOT_UUIDS.add(linkedId);
        }

        // O(1) 1-hop linked-owner extraction: captures proxy->owner POJOs (e.g. proxy Entity -> non-Entity controller)
        // declared on the victim's own foreign class hierarchy without scanning any other classes.
        List<Object> linkedOwners = extractOwnForeignOwners(victim);
        List<Entity> linkedProxies = null;
        for (Object owner : linkedOwners) {
            TARGET_OBJECTS.add(owner);
            scrubEventBusDirect(owner);
            retireOwnerBossEvents(owner);
            recordDiscoveredBodyClass(owner.getClass());
            linkedProxies = collectOwnerEntities(owner, victim, linkedProxies);
        }
        refreshTargetSnapshots();

        boolean isClient = victim.level() != null && victim.level().isClientSide;
        String victimPrefix = foreignPackagePrefix(victim.getClass());
        boolean hasForeignScope = victimPrefix != null;
        if (!isClient && victimPrefix != null && victim.level() instanceof ServerLevel) {
            scrubForeignSavedDataAndCloseables((ServerLevel) victim.level(), victim, victimPrefix);
        }
        boolean scrubbedMod = false;
        HARVESTED_NEW_UUID.set(Boolean.FALSE);
        try {
            if (victimPrefix != null) {
                ACTIVE_TARGET_PREFIXES.add(victimPrefix);
                scrubbedMod = scrubPrefixSlots(victimPrefix, isClient);
                String rootPrefix = modRootPrefix(victim.getClass());
                if (rootPrefix != null && !rootPrefix.equals(victimPrefix)) {
                    ACTIVE_TARGET_PREFIXES.add(rootPrefix);
                    scrubbedMod |= scrubPrefixSlots(rootPrefix, isClient);
                }
                if (Boolean.TRUE.equals(HARVESTED_NEW_UUID.get())) {
                    // A Map<UUID, Entity> entry yielded a new owner UUID key: run one immediate second pass
                    // over the same mod's static containers so the non-Entity body is caught in the same tick.
                    HARVESTED_NEW_UUID.set(Boolean.FALSE);
                    scrubPrefixSlots(victimPrefix, isClient);
                    if (rootPrefix != null && !rootPrefix.equals(victimPrefix)) {
                        scrubPrefixSlots(rootPrefix, isClient);
                    }
                }
            }
            for (Object owner : linkedOwners) {
                String ownerPrefix = foreignPackagePrefix(owner.getClass());
                if (ownerPrefix != null && !ownerPrefix.equals(victimPrefix)) {
                    hasForeignScope = true;
                    ACTIVE_TARGET_PREFIXES.add(ownerPrefix);
                    scrubPrefixSlots(ownerPrefix, isClient);
                }
            }
        } finally {
            HARVESTED_NEW_UUID.remove();
        }

        // Direct fallback if prefix had no container slots: inspect victim's own static fields only.
        if (!scrubbedMod && hasForeignScope) {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Class<?> clazz = victim.getClass(); clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
                for (Slot slot : directStaticSlotsOf(clazz)) {
                    try {
                        scrubSlotSync(slot, visited, isClient);
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:906", ignored); 
                    }
                }
            }
        }

        if (linkedProxies != null) {
            for (Entity proxy : linkedProxies) {
                if (proxy.level() instanceof net.minecraft.server.level.ServerLevel) {
                    AvatarAbsoluteKillClass.transcenErase(proxy);
                }
            }
        }

        if (hasForeignScope) {
            remainingScrubPasses = 1;
            emptyScrubPasses = 0;
            wakeBackgroundScanner();
        }
    }

    private static final class EventBusOffsets
    {
        private static final long LISTENERS = resolve("listeners");
        private static final long BUS_ID = resolve("busID");

        private static final long resolve(String name)
        {
            try
            {
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(EventBus.class))
                {
                    if (!Modifier.isStatic(field.getModifiers()) && name.equals(field.getName()))
                    {
                        return boot_DirectMemory.directObjectFieldOffset(field);
                    }
                }
                throw new NoSuchFieldException(name);
            } catch (Throwable failure)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:944", failure); 
                transcenFailure("EventBus." + name, failure);
                return -1L;
            }
        }
    }

    private static final void scrubEventBusDirect(Object victim)
    {
        if (victim == null) return;
        try
        {
            Object bus = MinecraftForge.EVENT_BUS;
            if (bus instanceof EventBus && EventBusOffsets.LISTENERS >= 0L && EventBusOffsets.BUS_ID >= 0L)
            {
                Object listenersValue = boot_DirectMemory.directGetReference(bus, EventBusOffsets.LISTENERS);
                if (listenersValue instanceof ConcurrentHashMap<?, ?>)
                {
                    ConcurrentHashMap<?, ?> listenersMap = (ConcurrentHashMap<?, ?>) listenersValue;
                    int busId = boot_DirectMemory.directGetObjInt(bus, EventBusOffsets.BUS_ID);
                    Object removed = listenersMap.remove(victim);
                    if (removed instanceof List<?>)
                    {
                        List<?> list = (List<?>) removed;
                        for (Object item : list)
                        {
                            if (item instanceof IEventListener)
                            {
                                ListenerList.unregisterAll(busId, (IEventListener) item);
                            }
                        }
                    }
                    return;
                }
            }
            MinecraftForge.EVENT_BUS.unregister(victim);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:981", ignored); 
        }
    }

    private static final List<Slot> directStaticSlotsOf(Class<?> type)
    {
        return CLASS_STATIC_SLOTS.computeIfAbsent(type, new java.util.function.Function<Class<?>, List<Slot>>()
        {
            @Override
            public final List<Slot> apply(Class<?> key)
            {
                List<Field> fields = staticFieldsOf(key);
                if (fields.isEmpty()) return List.of();
                List<Slot> out = new ArrayList<>(fields.size());
                for (Field field : fields)
                {
                    try
                    {
                        out.add(new Slot(boot_DirectMemory.directStaticFieldBase(field), boot_DirectMemory.directStaticFieldOffset(field), field.getType(), key.getName(), field.getName(), key));
                    } catch (Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1001", ignored); 
                    }
                }
                return out.isEmpty() ? List.of() : out;
            }
        });
    }

    private static final void enqueue(UUID id, Entity victim) {
        if (AvatarAbsoluteDamageClass.transcenIgnored(victim) || TranscenHiddenEntities.isAvatar(victim)) return;
        boolean added = false;
        if (id != null && TARGET_UUIDS.add(id)) {
            added = true;
        }
        if (victim != null && TARGET_ENTITIES.add(victim)) {
            added = true;
        }
        if (added) {
            refreshTargetSnapshots();
        }
        remainingScrubPasses = 3;
        emptyScrubPasses = 0;
        wakeBackgroundScanner();
    }

    private static final void refreshTargetSnapshots() {
        synchronized (TARGET_SNAP_LOCK) {
            List<Entity> entities = new ArrayList<>();
            synchronized (TARGET_ENTITIES) {
                for (Entity entity : TARGET_ENTITIES) {
                    if (entity != null) entities.add(entity);
                }
            }
            targetEntitySnapshot = entities.toArray(new Entity[0]);

            List<Object> objs = new ArrayList<>();
            synchronized (TARGET_OBJECTS) {
                for (Object obj : TARGET_OBJECTS) {
                    if (obj != null) objs.add(obj);
                }
            }
            targetObjectSnapshot = objs.toArray(new Object[0]);
        }
    }

    private static final boolean hasActiveTargets() {
        return !TARGET_UUIDS.isEmpty() || targetEntitySnapshot.length > 0 || targetObjectSnapshot.length > 0;
    }

    private static final void clearBackgroundTargets() {
        TARGET_UUIDS.clear();
        TARGET_ENTITIES.clear();
        TARGET_OBJECTS.clear();
        ACTIVE_TARGET_PREFIXES.clear();
        targetEntitySnapshot = new Entity[0];
        targetObjectSnapshot = new Object[0];
        remainingScrubPasses = 0;
        emptyScrubPasses = 0;
        SERVER_COMMIT_QUEUE.clear();
        CLIENT_COMMIT_QUEUE.clear();
    }

    static final void clearTargets() {
        clearBackgroundTargets();
        HOT_UUIDS.clear();
        TUMBLING_FOREIGN_PREFIX.clear();
        SERVER_HOT_SLOTS.clear();
        CLIENT_HOT_SLOTS.clear();
        DISCOVERED_BODY_CLASSES.clear();
        serverHotTickMod = 0;
        clientHotTickMod = 0;
        serverHotQuietTicks = 0;
        clientHotQuietTicks = 0;
    }

    /** Server-thread commit step (<0.05ms): applies pre-located hits + throttled O(1) hot-slot guard. */
    static final void tickScrub() {
        serverTickActive = true;
        drainCommitQueue(SERVER_COMMIT_QUEUE, 128);
        if (!HOT_UUIDS.isEmpty() && !SERVER_HOT_SLOTS.isEmpty() && ((serverHotTickMod++ & 3) == 0)) {
            int removed = scrubHotSlots(SERVER_HOT_SLOTS, false);
            if (removed > 0) {
                serverHotQuietTicks = 0;
            } else if (++serverHotQuietTicks >= MAX_HOT_QUIET_TICKS) {
                SERVER_HOT_SLOTS.clear();
                serverHotQuietTicks = 0;
                if (CLIENT_HOT_SLOTS.isEmpty()) {
                    HOT_UUIDS.clear();
                }
            }
        }
    }

    /** Client-thread commit step (<0.02ms): applies client-owned hits + throttled O(1) hot-slot guard. */
    static final void tickClientScrub() {
        clientTickActive = true;
        drainCommitQueue(CLIENT_COMMIT_QUEUE, 128);
        if (!serverTickActive) {
            drainCommitQueue(SERVER_COMMIT_QUEUE, 128);
        }
        if (!HOT_UUIDS.isEmpty() && !CLIENT_HOT_SLOTS.isEmpty() && ((clientHotTickMod++ & 3) == 0)) {
            int removed = scrubHotSlots(CLIENT_HOT_SLOTS, true);
            if (removed > 0) {
                clientHotQuietTicks = 0;
            } else if (++clientHotQuietTicks >= MAX_HOT_QUIET_TICKS) {
                CLIENT_HOT_SLOTS.clear();
                clientHotQuietTicks = 0;
                if (SERVER_HOT_SLOTS.isEmpty()) {
                    HOT_UUIDS.clear();
                }
            }
        }
    }

    private static final int scrubHotSlots(CopyOnWriteArrayList<Slot> hotSlots, boolean clientOnly) {
        int removed = 0;
        int n = hotSlots.size();
        for (int i = 0; i < n; i++) {
            Slot slot = hotSlots.get(i);
            boolean protectTumbling = clientOnly || isClientOwnerName(slot.owner);
            Boolean prevSkip = SKIP_TUMBLING_CLIENT_UUIDS.get();
            if (protectTumbling) {
                SKIP_TUMBLING_CLIENT_UUIDS.set(Boolean.TRUE);
            }
            try {
                Object val = boot_DirectMemory.directGetReference(slot.base, slot.offset);
                if (val == null) {
                    continue;
                }
                int kind = containerKindOf(val);
                if (kind != 0) {
                    removed += unlinkRecognizedContainer(val, kind, null);
                } else if (matches(val)) {
                    scrubWrapperInPlace(val);
                    boot_DirectMemory.directPutReference(slot.base, slot.offset, null);
                    removed++;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1139", ignored); 
            } finally {
                if (protectTumbling) {
                    if (prevSkip == null) {
                        SKIP_TUMBLING_CLIENT_UUIDS.remove();
                    } else {
                        SKIP_TUMBLING_CLIENT_UUIDS.set(prevSkip);
                    }
                }
            }
        }
        return removed;
    }

    private static final void recordHotSlot(Slot slot, boolean clientSide) {
        if (slot == null) {
            return;
        }
        CopyOnWriteArrayList<Slot> target = clientSide ? CLIENT_HOT_SLOTS : SERVER_HOT_SLOTS;
        if (target.size() >= MAX_HOT_SLOTS) {
            return;
        }
        for (int i = 0; i < target.size(); i++) {
            Slot existing = target.get(i);
            if (existing.base == slot.base && existing.offset == slot.offset) {
                return;
            }
        }
        target.add(slot);
        if (clientSide) {
            clientHotQuietTicks = 0;
        } else {
            serverHotQuietTicks = 0;
        }
    }

    private static final int drainCommitQueue(ConcurrentLinkedQueue<Object[]> queue, int maxItems) {
        if (queue.isEmpty()) return 0;
        int applied = 0;
        for (int i = 0; i < maxItems; i++) {
            Object[] hit = queue.poll();
            if (hit == null) break;
            try {
                applied += applyCommitHit(hit);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1183", ignored); 
            }
        }
        return applied;
    }

    private static final int applyCommitHit(Object[] hit) {
        if (hit == null || hit.length < 2) return 0;
        int kind = ((Integer) hit[0]).intValue();
        if (kind == HIT_FIELD) {
            if (hit.length < 4) return 0;
            Object base = hit[1];
            long offset = ((Long) hit[2]).longValue();
            Object expected = hit[3];
            Object current = boot_DirectMemory.directGetReference(base, offset);
            if (current == null) return 0;
            if (current == expected || matches(current)) {
                scrubWrapperInPlace(current);
                boot_DirectMemory.directPutReference(base, offset, null);
                return 1;
            }
            return 0;
        }
        return unlinkRecognizedContainer(hit[1], kind, null);
    }

    private static final void wakeBackgroundScanner() {
        scanEpoch++;
        if (SCANNER_STARTED.compareAndSet(false, true)) {
            boot_AliceHotSpot.spawnNativeDaemon("lt-ref-scrub", new Runnable() {
                @Override
                public final void run() {
                    runBackgroundScrubLoop();
                }
            }, Thread.MIN_PRIORITY);
        }
        synchronized (SCAN_WAKE_LOCK) {
            SCAN_WAKE_LOCK.notifyAll();
        }
    }

    private static final void runBackgroundScrubLoop() {
        IdentityHashMap<Object, Boolean> visitedMap = new IdentityHashMap<>(512);
        Set<Object> visited = Collections.newSetFromMap(visitedMap);
        IdentityHashMap<Object, Boolean> queuedMap = new IdentityHashMap<>(32);
        Set<Object> queuedContainers = Collections.newSetFromMap(queuedMap);
        int[] yieldBox = new int[1];
        while (true) {
            try {
                synchronized (SCAN_WAKE_LOCK) {
                    while (remainingScrubPasses <= 0 || !hasActiveTargets() || ACTIVE_TARGET_PREFIXES.isEmpty()) {
                        SCAN_WAKE_LOCK.wait(2000L);
                    }
                }
                long startEpoch = scanEpoch;
                List<Slot> scopedSlots = collectActivePrefixSlots();
                if (scopedSlots.isEmpty()) {
                    remainingScrubPasses = 0;
                    clearBackgroundTargets();
                    continue;
                }
                visited.clear();
                queuedContainers.clear();
                yieldBox[0] = 0;
                int passHits = runBackgroundPass(scopedSlots, visited, queuedContainers, yieldBox);
                visited.clear();
                queuedContainers.clear();

                if (passHits == 0) {
                    emptyScrubPasses++;
                } else {
                    emptyScrubPasses = 0;
                }
                remainingScrubPasses--;
                if (remainingScrubPasses <= 0 || emptyScrubPasses >= 1) {
                    synchronized (SCAN_WAKE_LOCK) {
                        if (scanEpoch == startEpoch) {
                            SCAN_WAKE_LOCK.wait(150L);
                        }
                    }
                    if (scanEpoch == startEpoch && SERVER_COMMIT_QUEUE.isEmpty() && CLIENT_COMMIT_QUEUE.isEmpty()) {
                        clearBackgroundTargets();
                    }
                } else {
                    synchronized (SCAN_WAKE_LOCK) {
                        if (scanEpoch == startEpoch) {
                            SCAN_WAKE_LOCK.wait(400L);
                        }
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.interrupted();
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1275", ignored); 
                visited.clear();
                queuedContainers.clear();
            }
        }
    }

    private static final List<Slot> collectActivePrefixSlots() {
        if (ACTIVE_TARGET_PREFIXES.isEmpty()) {
            return List.of();
        }
        List<Slot> out = new ArrayList<>(32);
        for (String prefix : ACTIVE_TARGET_PREFIXES) {
            List<Slot> slots = PREFIX_CONTAINER_SLOTS.get(prefix);
            if (slots == null) {
                slots = indexSinglePrefix(prefix);
            }
            if (slots != null && !slots.isEmpty()) {
                out.addAll(slots);
            }
        }
        return out;
    }

    private static final int runBackgroundPass(List<Slot> slots, Set<Object> visited, Set<Object> queuedContainers, int[] yieldBox) {
        int hits = 0;
        int size = slots.size();
        for (int i = 0; i < size; i++) {
            if (!hasActiveTargets()) {
                break;
            }
            if ((i & 0x3F) == 63) {
                Thread.yield();
            }
            Slot slot = slots.get(i);
            try {
                Object value = boot_DirectMemory.directGetReference(slot.base, slot.offset);
                if (value == null) {
                    continue;
                }
                boolean clientSlot = clientTickActive && isClientOwnerName(slot.owner);
                if (matches(value)) {
                    enqueueCommit(clientSlot, new Object[] {Integer.valueOf(HIT_FIELD), slot.base, Long.valueOf(slot.offset), value});
                    hits++;
                } else if (isContainerInternal(value) || !skipClass(value.getClass())) {
                    hits += scanObjectReadOnly(value, SYNC_SCRUB_DEPTH, visited, queuedContainers, clientSlot, yieldBox);
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1322", ignored); 
            }
        }
        return hits;
    }

    private static final void enqueueCommit(boolean clientSlot, Object[] hit) {
        if (clientSlot) {
            CLIENT_COMMIT_QUEUE.offer(hit);
        } else {
            SERVER_COMMIT_QUEUE.offer(hit);
        }
    }

    private static final boolean isClientOwnerName(String className) {
        if (className == null) return false;
        return className.contains(".client.") || className.endsWith("Renderer") || className.endsWith("Model")
                || className.endsWith("Overlay") || className.endsWith("Screen") || className.endsWith("Hud");
    }

    private static final boolean hasNativeMethods(Class<?> type) {
        if (type == null || type.isInterface() || type.isArray() || type.isPrimitive()) {
            return false;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(type);
            for (int i = 0; i < methods.length; i++) {
                long m = methods[i];
                if (m != 0L && (boot_AliceHotSpot.getMethodAccessFlags(m) & Modifier.NATIVE) != 0) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1354", ignored); 
        }
        return false;
    }

    private static final boolean isContainerOrForeignSlot(Class<?> fieldType) {
        if (fieldType == null || fieldType.isPrimitive() || isPureLeafType(fieldType)) return false;
        if (Collection.class.isAssignableFrom(fieldType) || Map.class.isAssignableFrom(fieldType)) return true;
        if (fieldType.isArray() && !fieldType.getComponentType().isPrimitive()) return true;
        return !skipClass(fieldType);
    }

    private static final boolean isPureLeafType(Class<?> ft) {
        if (ft == null || ft.isPrimitive()) {
            return true;
        }
        if (ft.isArray() && ft.getComponentType().isPrimitive()) {
            return true;
        }
        if (ft.isEnum()) {
            return true;
        }
        if (ft == String.class || ft == Boolean.class || ft == Character.class
                || ft == Byte.class || ft == Short.class || ft == Integer.class
                || ft == Long.class || ft == Float.class || ft == Double.class
                || ft == Class.class || ft == java.util.regex.Pattern.class || ft == Locale.class
                || ft == Method.class || ft == Field.class || ft == Constructor.class
                || ft == MethodHandle.class || ft == MethodType.class
                || ft == net.minecraft.resources.ResourceLocation.class
                || ft == net.minecraft.resources.ResourceKey.class
                || ft == net.minecraft.tags.TagKey.class
                || ft == net.minecraft.sounds.SoundEvent.class
                || ft == net.minecraft.core.BlockPos.class
                || ft == net.minecraft.world.phys.Vec3.class
                || ft == net.minecraft.world.phys.AABB.class
                || ft == net.minecraft.nbt.CompoundTag.class
                || ft == net.minecraft.world.item.ItemStack.class
                || ft == net.minecraft.world.level.block.state.BlockState.class
                || ft == net.minecraft.world.entity.EntityType.class
                || ft == net.minecraftforge.registries.DeferredRegister.class
                || ft == net.minecraftforge.registries.RegistryObject.class) {
            return true;
        }
        String name = ft.getName();
        return name != null && (name.endsWith(".Logger") || name.equals("java.lang.Void")
                || name.startsWith("org.joml.") || name.startsWith("net.minecraft.network.chat."));
    }

    private static final boolean skipStaticSlotOwner(Class<?> type, String name) {
        if (type == null || name == null || isNetworkOrPacketClass(type)) {
            return true;
        }
        int dot = name.lastIndexOf('.');
        String simple = dot >= 0 ? name.substring(dot + 1) : name;
        return simple.contains("Gltf") || simple.contains("Mesh")
                || simple.contains("Texture") || simple.contains("Shader") || simple.contains("Sound")
                || simple.contains("Font") || simple.contains("Glyph") || simple.contains("Atlas")
                || simple.contains("Config") || simple.contains("Recipe")
                || simple.contains("Loot") || simple.contains("Tooltip")
                || simple.contains("Outline") || simple.contains("CreativeTab") || simple.contains("DataGen");
    }

    private static final boolean canHoldEntityOrUuid(Class<?> ft) {
        if (ft == null || ft.isPrimitive() || ft.isArray() || ft.isEnum()) return false;
        if (ft == Object.class || ft == UUID.class
                || Entity.class.isAssignableFrom(ft) || ft.isAssignableFrom(Entity.class)
                || java.lang.ref.Reference.class.isAssignableFrom(ft)) {
            return true;
        }
        return ft.isInterface();
    }

    private static final String exactPackageOf(String className) {
        if (className == null) return null;
        int slash = className.indexOf('/');
        if (slash > 0) className = className.substring(0, slash);
        int dot = className.lastIndexOf('.');
        return dot > 0 ? className.substring(0, dot + 1) : null;
    }

    private static final boolean scrubPrefixSlots(String prefix, boolean clientSide) {
        if (prefix == null) {
            return false;
        }
        List<Slot> slots = PREFIX_CONTAINER_SLOTS.get(prefix);
        if (slots == null) {
            slots = indexSinglePrefix(prefix);
        }
        if (slots == null || slots.isEmpty()) {
            return false;
        }
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            try {
                scrubSlotSync(slot, visited, clientSide);
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1448", ignored); 
            }
        }
        return true;
    }

    private static final List<Slot> indexSinglePrefix(String prefix) {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) {
            return List.of();
        }
        List<Slot> found = new ArrayList<>(12);
        Set<Class<?>> natives = null;
        for (int i = 0; i < classes.length; i++) {
            Class<?> type = classes[i];
            if (type == null || type.isArray() || type.isPrimitive() || boot_DirectMemory.directShouldBeInitialized(type)) {
                continue;
            }
            String name = type.getName();
            if (!name.startsWith(prefix) || skipClass(type)) {
                continue;
            }
            if (hasNativeMethods(type)) {
                if (natives == null) {
                    natives = Collections.newSetFromMap(new IdentityHashMap<>());
                }
                natives.add(type);
            }
            if (skipStaticSlotOwner(type, name)) {
                continue;
            }
            for (Field field : staticFieldsOf(type)) {
                if (!isContainerOrForeignSlot(field.getType())) {
                    continue;
                }
                try {
                    found.add(new Slot(boot_DirectMemory.directStaticFieldBase(field), boot_DirectMemory.directStaticFieldOffset(field),
                            field.getType(), name, field.getName(), type));
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1486", ignored); 
                }
            }
        }
        Map<String, List<Slot>> nextSlots = new HashMap<>(PREFIX_CONTAINER_SLOTS);
        nextSlots.put(prefix, found);
        PREFIX_CONTAINER_SLOTS = nextSlots;
        if (natives != null && !natives.isEmpty()) {
            Map<String, Set<Class<?>>> nextNatives = new HashMap<>(PREFIX_NATIVE_CLASSES);
            nextNatives.put(prefix, natives);
            PREFIX_NATIVE_CLASSES = nextNatives;
        }
        return found;
    }

    private static final boolean isProtectedUuid(UUID uid, net.minecraft.world.level.Level level) {
        if (uid == null || TranscenAuthority.isKnownAvatarUuid(uid)) {
            return true;
        }
        if (level != null) {
            try {
                if (level.getPlayerByUUID(uid) != null) {
                    return true;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1510", ignored); 
            }
        }
        MinecraftServer srv = transcenServer != null ? transcenServer : net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (srv != null && srv.getPlayerList() != null && srv.getPlayerList().getPlayer(uid) != null) {
            return true;
        }
        return false;
    }

    private static final long[] ownForeignUuidOffsets(Class<?> cls) {
        long[] cached = OWN_FOREIGN_UUID_OFFSETS.get(cls);
        if (cached != null) {
            return cached;
        }
        List<Long> list = new ArrayList<>(4);
        for (Class<?> clazz = cls; clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != UUID.class) {
                    continue;
                }
                try {
                    list.add(Long.valueOf(boot_DirectMemory.directObjectFieldOffset(field)));
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1533", ignored); 
                }
            }
        }
        long[] array = new long[list.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = list.get(i).longValue();
        }
        long[] raced = OWN_FOREIGN_UUID_OFFSETS.putIfAbsent(cls, array);
        return raced != null ? raced : array;
    }

    private static final List<UUID> extractOwnForeignUuids(Entity victim, UUID selfUuid) {
        Class<?> cls = victim.getClass();
        if (skipClass(cls)) {
            return List.of();
        }
        long[] offsets = ownForeignUuidOffsets(cls);
        if (offsets.length == 0) {
            return List.of();
        }
        net.minecraft.world.level.Level level = victim.level();
        List<UUID> out = null;
        for (int i = 0; i < offsets.length; i++) {
            Object val = boot_DirectMemory.directGetReference(victim, offsets[i]);
            if (!(val instanceof UUID)) {
                continue;
            }
            UUID uid = (UUID) val;
            if (uid.equals(selfUuid) || isProtectedUuid(uid, level)) {
                continue;
            }
            if (out == null) {
                out = new ArrayList<>(2);
            }
            out.add(uid);
        }
        return out != null ? out : List.of();
    }

    private static final boolean isNetworkOrPacketClass(Class<?> cls) {
        if (cls == null) {
            return true;
        }
        Boolean cached = NETWORK_PACKET_CLASS_CACHE.get(cls);
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean result = false;
        try {
            if (net.minecraft.network.protocol.Packet.class.isAssignableFrom(cls)) {
                result = true;
            } else {
                String name = cls.getName();
                int dot = name.lastIndexOf('.');
                String simple = dot >= 0 ? name.substring(dot + 1) : name;
                if (simple.contains("Packet") || simple.contains("Codec") || simple.contains("Channel")
                        || simple.contains("Serializer") || simple.contains("Payload")
                        || simple.endsWith("Message") || simple.endsWith("Msg")) {
                    result = true;
                } else if (!cls.isInterface() && !cls.isArray() && !cls.isPrimitive()) {
                    long[] methods = boot_AliceHotSpot.listMethods(cls);
                    for (int i = 0; i < methods.length; i++) {
                        long m = methods[i];
                        if (m == 0L) {
                            continue;
                        }
                        String desc = boot_AliceHotSpot.getMethodDesc(m);
                        if (desc != null && (desc.contains("Lnet/minecraft/network/FriendlyByteBuf;")
                                || desc.contains("Lnet/minecraftforge/network/NetworkEvent$Context;"))) {
                            result = true;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1609", ignored); 
        }
        NETWORK_PACKET_CLASS_CACHE.putIfAbsent(cls, Boolean.valueOf(result));
        return result;
    }

    private static final void recordDiscoveredBodyClass(Class<?> cls) {
        if (cls == null || skipClass(cls) || cls.isArray() || cls.isPrimitive() || cls.isInterface()
                || isNetworkOrPacketClass(cls)) {
            return;
        }
        String prefix = foreignPackagePrefix(cls);
        if (prefix != null) {
            Set<Class<?>> set = DISCOVERED_BODY_CLASSES.get(prefix);
            if (set == null) {
                Set<Class<?>> created = Collections.newSetFromMap(new ConcurrentHashMap<>());
                Set<Class<?>> raced = DISCOVERED_BODY_CLASSES.putIfAbsent(prefix, created);
                set = raced != null ? raced : created;
            }
            set.add(cls);
        }
        String rootPrefix = modRootPrefix(cls);
        if (rootPrefix != null && !rootPrefix.equals(prefix)) {
            Set<Class<?>> set = DISCOVERED_BODY_CLASSES.get(rootPrefix);
            if (set == null) {
                Set<Class<?>> created = Collections.newSetFromMap(new ConcurrentHashMap<>());
                Set<Class<?>> raced = DISCOVERED_BODY_CLASSES.putIfAbsent(rootPrefix, created);
                set = raced != null ? raced : created;
            }
            set.add(cls);
        }
    }

    private static final boolean isForeignBodyCandidate(Object val) {
        if (val == null || val instanceof Entity || val instanceof UUID
                || val instanceof Map<?, ?> || val instanceof Collection<?>
                || val instanceof String || val instanceof Number || val instanceof Boolean) {
            return false;
        }
        Class<?> cls = val.getClass();
        return !cls.isArray() && !cls.isPrimitive() && !skipClass(cls) && !isNetworkOrPacketClass(cls);
    }

    private static final void onMapEntryMatched(Object key, Object val) {
        scrubWrapperInPlace(key);
        scrubWrapperInPlace(val);
        UUID ownerUuid = null;
        if (key instanceof UUID) {
            UUID uid = (UUID) key;
            if (!isProtectedUuid(uid, null)) {
                ownerUuid = uid;
                boolean addedTarget = TARGET_UUIDS.add(uid);
                HOT_UUIDS.add(uid);
                if (addedTarget && HARVESTED_NEW_UUID.get() != null) {
                    HARVESTED_NEW_UUID.set(Boolean.TRUE);
                }
            }
        }
        if (isForeignBodyCandidate(val)) {
            captureDiscoveredBody(val, ownerUuid);
        }
    }

    private static final void captureDiscoveredBody(Object body, UUID ownerUuid) {
        Class<?> bodyCls = body.getClass();
        if (isNetworkOrPacketClass(bodyCls)) {
            return;
        }
        boolean newlyAdded = TARGET_OBJECTS.add(body);
        if (newlyAdded) {
            refreshTargetSnapshots();
            if (ownerUuid != null) {
                transcenFreezeController(body, ownerUuid);
            }
            scrubEventBusDirect(body);
            retireOwnerBossEvents(body);
            closeNestedForeignAutoCloseables(body, foreignPackagePrefix(bodyCls), 2);
        }
        if (!isClientOwnerName(bodyCls.getName())) {
            recordDiscoveredBodyClass(bodyCls);
            if (!ConstMethodPatcher.isClassNeutered(bodyCls)) {
                ConstMethodPatcher.neuterEntityClass(bodyCls);
            }
        }
    }

    /**
     * Generic guard preventing reinforced execution from neutering foreign classes that are woven
     * directly into vanilla Player/LivingEntity health, Screen, Inventory, or Input hooks
     * (whose forced 0/false/null returns would break the local player's inventory, pause screen, or HUD).
     * Never exempts actual Entity subclasses.
     */
    private static final String safeSimpleName(Class<?> cls) {
        if (cls == null) return "";
        String full = cls.getName();
        if (full == null || full.isEmpty()) return "";
        int slash = full.indexOf('/');
        if (slash > 0) full = full.substring(0, slash);
        int dot = full.lastIndexOf('.');
        String s = dot >= 0 ? full.substring(dot + 1) : full;
        int dollar = s.lastIndexOf('$');
        return dollar >= 0 ? s.substring(dollar + 1) : s;
    }

    static final boolean isVanillaPlayerOrUiHookClass(Class<?> cls) {
        if (cls == null || Entity.class.isAssignableFrom(cls)) {
            return false;
        }
        String simple = safeSimpleName(cls);
        String lower = simple.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("screen") || lower.contains("mouse") || lower.contains("keyboard")
                || lower.contains("tooltip") || lower.contains("inventory")
                || lower.contains("playerhealth") || lower.contains("healthprobe")
                || lower.contains("playerdefense") || lower.contains("playerguard")
                || lower.contains("guardbootstrap") || lower.contains("runtimeaccess")
                || lower.contains("commanddisplay")) {
            return true;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long mp = methods[i];
                if (mp == 0L) continue;
                String name = boot_AliceHotSpot.getMethodName(mp);
                String desc = boot_AliceHotSpot.getMethodDesc(mp);
                if (name == null || desc == null) continue;
                String mn = name.toLowerCase(java.util.Locale.ROOT);
                if (mn.contains("capturemouse") || mn.contains("tooltiptext")
                        || (mn.equals("allowrender") && desc.startsWith("(Ljava/lang/Object;)"))) {
                    return true;
                }
                int rp = desc.lastIndexOf(')');
                if (rp >= 0) {
                    String retDesc = desc.substring(rp + 1);
                    if (retDesc.equals("Lnet/minecraft/client/gui/screens/Screen;")
                            || retDesc.equals("Lnet/minecraft/world/item/ItemStack;")) {
                        return true;
                    }
                    String params = desc.substring(0, rp + 1);
                    if (params.contains("Lnet/minecraft/world/entity/player/Inventory;")
                            || params.contains("Lnet/minecraft/world/inventory/AbstractContainerMenu;")
                            || params.contains("Lnet/minecraft/world/inventory/ClickType;")
                            || params.contains("Lnet/minecraft/client/gui/screens/Screen;")
                            || params.contains("Lnet/minecraft/client/MouseHandler;")
                            || params.contains("Lnet/minecraft/client/KeyboardHandler;")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:uiHookCheck", ignored);
        }
        return false;
    }

    /**
     * Positive-signal filter for mod-scoped native bridge classes: only target native classes that
     * are (a) directly referenced in victim body/state containers, (b) AutoCloseable native
     * entity/session handles, or (c) native OpenGL/render drawing bridges (draw* / render*).
     */
    private static final boolean isSafeTargetNativeBridge(Class<?> cls, Set<Class<?>> discoveredBodies) {
        if (cls == null || skipClass(cls) || isNetworkOrPacketClass(cls) || isVanillaPlayerOrUiHookClass(cls)) {
            return false;
        }
        if (discoveredBodies != null && discoveredBodies.contains(cls)) {
            return true;
        }
        if (AutoCloseable.class.isAssignableFrom(cls)) {
            return true;
        }
        String lower = cls.getSimpleName().toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("render") || lower.contains("draw") || lower.contains("shader") || lower.contains("mesh")) {
            return true;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long m = methods[i];
                if (m == 0L || !Modifier.isNative(boot_AliceHotSpot.getMethodAccessFlags(m))) continue;
                String desc = boot_AliceHotSpot.getMethodDesc(m);
                if (desc == null || !desc.endsWith(")V")) continue;
                String mn = boot_AliceHotSpot.getMethodName(m).toLowerCase(java.util.Locale.ROOT);
                if (mn.startsWith("draw") || mn.startsWith("render")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:nativeBridgeCheck", ignored);
        }
        return false;
    }

    private static final boolean isPureClientUiListener(Class<?> cls) {
        if (cls == null) return false;
        String lower = safeSimpleName(cls).toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("screen") || lower.contains("mouse") || lower.contains("keyboard")
                || lower.contains("tooltip") || lower.contains("inventory")) {
            return true;
        }
        boolean hasClientUiEvent = false;
        boolean hasServerOrWorldEvent = false;
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long m = methods[i];
                if (m == 0L) continue;
                String desc = boot_AliceHotSpot.getMethodDesc(m);
                if (desc == null || !desc.startsWith("(L")) continue;
                int semi = desc.indexOf(';');
                if (semi <= 2 || semi + 1 >= desc.length() || desc.charAt(semi + 1) != ')') continue;
                String pn = desc.substring(2, semi);
                if (pn.startsWith("net/minecraftforge/client/event/ScreenEvent")
                        || pn.startsWith("net/minecraftforge/client/event/InputEvent")
                        || pn.startsWith("net/minecraftforge/event/entity/player/ItemTooltipEvent")) {
                    hasClientUiEvent = true;
                } else if (pn.startsWith("net/minecraftforge/event/TickEvent$ServerTickEvent")
                        || pn.startsWith("net/minecraftforge/event/TickEvent$LevelTickEvent")
                        || pn.startsWith("net/minecraftforge/event/TickEvent$WorldTickEvent")
                        || pn.startsWith("net/minecraftforge/event/entity/")
                        || pn.startsWith("net/minecraftforge/event/level/")
                        || pn.startsWith("net/minecraftforge/event/server/")) {
                    hasServerOrWorldEvent = true;
                }
            }
        } catch (Throwable ignored) {
        }
        return hasClientUiEvent && !hasServerOrWorldEvent;
    }

    private static final boolean matchesTargetModListener(
            Class<?> listenerCls, Set<String> prefixes, Set<String> victimModules) {
        if (listenerCls == null) return false;
        String clsName = listenerCls.getName();
        if (clsName != null) {
            for (String p : prefixes) {
                if (clsName.startsWith(p)) return true;
            }
        }
        if (victimModules != null && !victimModules.isEmpty()) {
            try {
                Module mod = listenerCls.getModule();
                if (mod != null && mod.isNamed() && victimModules.contains(mod.getName())) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Collects linked non-Entity body classes, holding manager classes, target-mod EventBus
     * listeners, and mod-scoped native bridge classes discovered via reference tracing for
     * reinforced permanent execution only.
     */
    static final Set<Class<?>> collectReinforcedLinkedClasses(Collection<Class<?>> victimClasses) {
        Set<Class<?>> out = Collections.newSetFromMap(new IdentityHashMap<>());
        if (victimClasses == null || victimClasses.isEmpty()) {
            return out;
        }
        Set<String> prefixes = new HashSet<>();
        Set<String> rootPrefixes = new HashSet<>();
        Set<String> victimModules = new HashSet<>();
        for (Class<?> cls : victimClasses) {
            String prefix = foreignPackagePrefix(cls);
            if (prefix != null) {
                prefixes.add(prefix);
            }
            String rootPrefix = modRootPrefix(cls);
            if (rootPrefix != null) {
                rootPrefixes.add(rootPrefix);
            }
            if (cls != null) {
                try {
                    Module mod = cls.getModule();
                    if (mod != null && mod.isNamed()) {
                        String mn = mod.getName();
                        if (mn != null && !mn.isEmpty()
                                && !"minecraft".equals(mn) && !"forge".equals(mn)
                                && !"lessiertranscen".equals(mn) && !mn.startsWith("java.") && !mn.startsWith("jdk.")) {
                            victimModules.add(mn);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // Synchronously scan both subpackage & 2-segment mod root static containers so entity protectors
        // located at the mod root (holding victim instances/UUIDs) are deterministically discovered with zero race.
        for (String rootPrefix : rootPrefixes) {
            if (!PREFIX_CONTAINER_SLOTS.containsKey(rootPrefix)) {
                indexSinglePrefix(rootPrefix);
            }
            if (hasActiveTargets()) {
                scrubPrefixSlots(rootPrefix, false);
            }
            Set<Class<?>> rootBodies = DISCOVERED_BODY_CLASSES.get(rootPrefix);
            if (rootBodies != null) {
                for (Class<?> c : rootBodies) {
                    if (c != null && !skipClass(c) && !isNetworkOrPacketClass(c) && !isVanillaPlayerOrUiHookClass(c)) {
                        out.add(c);
                    }
                }
            }
        }
        for (String prefix : prefixes) {
            if (!PREFIX_CONTAINER_SLOTS.containsKey(prefix)) {
                indexSinglePrefix(prefix);
            }
            Set<Class<?>> bodies = DISCOVERED_BODY_CLASSES.get(prefix);
            if (bodies != null) {
                for (Class<?> c : bodies) {
                    if (c != null && !skipClass(c) && !isNetworkOrPacketClass(c) && !isVanillaPlayerOrUiHookClass(c)) {
                        out.add(c);
                    }
                }
            }
            Set<Class<?>> natives = PREFIX_NATIVE_CLASSES.get(prefix);
            if (natives != null) {
                for (Class<?> c : natives) {
                    if (isSafeTargetNativeBridge(c, bodies)) {
                        out.add(c);
                    }
                }
            }
            collectSamePrefixSavedDataClasses(prefix, out);
        }
        // Unregister and collect target-mod Forge EVENT_BUS listeners (reinforced execution only) so
        // server tick / respawn / entity-storm drivers stop immediately.
        if (!prefixes.isEmpty() || !victimModules.isEmpty()) {
            int scrubbedListeners = 0;
            try {
                Object bus = MinecraftForge.EVENT_BUS;
                if (bus instanceof EventBus && EventBusOffsets.LISTENERS >= 0L) {
                    Object listenersValue = boot_DirectMemory.directGetReference(bus, EventBusOffsets.LISTENERS);
                    if (listenersValue instanceof ConcurrentHashMap<?, ?>) {
                        for (Object key : new ArrayList<Object>(((ConcurrentHashMap<?, ?>) listenersValue).keySet())) {
                            if (key == null) continue;
                            Class<?> listenerCls = (key instanceof Class<?>) ? (Class<?>) key : key.getClass();
                            if (skipClass(listenerCls) || isNetworkOrPacketClass(listenerCls) || isPureClientUiListener(listenerCls)) {
                                continue;
                            }
                            if (matchesTargetModListener(listenerCls, prefixes, victimModules)) {
                                scrubEventBusDirect(key);
                                out.add(listenerCls);
                                scrubbedListeners++;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            // Record permanently executed victim mod prefixes (so late-loaded shutdown/death classes
            // belonging to the executed mod are neutered immediately on load without affecting anything else)
            // and remove ONLY this victim mod's JVM Runtime shutdown hooks.
            registerPermanentExecutedPrefixes(prefixes, rootPrefixes);
            removeVictimShutdownHooks(prefixes, rootPrefixes);
            // Collect all remaining loaded classes belonging exclusively to this executed victim mod
            // (e.g. event-bus takeover / death-execution / hook dispatchers that don't hold entity fields)
            // so reinforced execution permanently disables them after vanilla hooks are stripped.
            try {
                Class<?>[] allLoaded = TranscenNative.loadedClasses();
                if (allLoaded != null) {
                    for (int li = 0; li < allLoaded.length; li++) {
                        Class<?> lc = allLoaded[li];
                        if (lc == null || lc.isPrimitive() || lc.isArray() || lc.isInterface()
                                || skipClass(lc) || isNetworkOrPacketClass(lc) || isVanillaPlayerOrUiHookClass(lc)) {
                            continue;
                        }
                        String lcn = lc.getName();
                        if (lcn == null) continue;
                        boolean ownModHit = false;
                        for (String p : prefixes) {
                            if (lcn.startsWith(p)) { ownModHit = true; break; }
                        }
                        if (!ownModHit) {
                            for (String rp : rootPrefixes) {
                                if (lcn.startsWith(rp)) { ownModHit = true; break; }
                            }
                        }
                        if (ownModHit) {
                            out.add(lc);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            // Also collect & interrupt dedicated victim-mod background daemon threads (e.g. class-defense
            // maintenance loops) so they cannot re-inject stripped ASM hooks after reinforced execution.
            try {
                Thread self = Thread.currentThread();
                ClassLoader ownLoader = AvatarAbsoluteKillClass.class.getClassLoader();
                for (Thread t : TranscenNative.allLiveThreads()) {
                    if (t == null || t == self || !t.isAlive()) continue;
                    String tn = t.getName();
                    if (tn == null || tn.equals("Render thread") || tn.equals("Server thread")
                            || tn.startsWith("Worker-") || tn.startsWith("IO-Worker")
                            || tn.startsWith("Netty") || tn.startsWith("ForkJoinPool")
                            || tn.startsWith("lt-") || tn.startsWith("LessierTranscen")) {
                        continue;
                    }
                    StackTraceElement[] st = t.getStackTrace();
                    if (st == null || st.length == 0) continue;
                    boolean victimThread = false;
                    int lim = Math.min(st.length, 16);
                    for (int si = 0; si < lim; si++) {
                        String cn = st[si].getClassName();
                        if (cn == null) continue;
                        boolean hit = false;
                        for (String p : prefixes) {
                            if (cn.startsWith(p)) {
                                hit = true;
                                break;
                            }
                        }
                        if (!hit) {
                            for (String rp : rootPrefixes) {
                                if (cn.startsWith(rp)) {
                                    hit = true;
                                    break;
                                }
                            }
                        }
                        if (hit) {
                            victimThread = true;
                            Class<?> tc = boot_AliceHotSpot.findLoadedClass(ownLoader, cn);
                            if (tc != null && !skipClass(tc) && !isNetworkOrPacketClass(tc) && !isVanillaPlayerOrUiHookClass(tc)) {
                                out.add(tc);
                            }
                        }
                    }
                    if (victimThread) {
                        try {
                            t.interrupt();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static final Set<String> GENERIC_MOD_TOKENS = Set.of(
            "com", "net", "org", "io", "dev", "me", "cn", "jp", "uk", "de",
            "mod", "mods", "core", "api", "lib", "libs", "common", "client", "server",
            "entity", "entities", "world", "content", "util", "utils", "data", "event", "events",
            "block", "blocks", "item", "items", "render", "renderer", "network", "packet",
            "minecraft", "forge", "minecraftforge", "example", "main", "impl", "internal", "native", "vault"
    );

    private static final void collectModTokensFromName(String name, Set<String> out) {
        if (name == null || name.isEmpty()) return;
        int slash = name.indexOf('/');
        if (slash > 0) name = name.substring(0, slash);
        String[] parts = name.split("[._\\-]+");
        int maxSeg = Math.min(parts.length, 4);
        for (int i = 0; i < maxSeg; i++) {
            String seg = parts[i].toLowerCase(java.util.Locale.ROOT);
            if (seg.length() >= 4 && !GENERIC_MOD_TOKENS.contains(seg)) {
                out.add(seg);
            }
        }
    }

    private static final int terminateProcessObject(Process proc) {
        if (proc == null) return 0;
        String clsName = proc.getClass().getName();
        if ("jdk.internal.misc.LtProc".equals(clsName) || clsName.contains("boot_NoCreateProcess")) {
            return 0;
        }
        long pid = 0L;
        try {
            pid = proc.pid();
        } catch (Throwable ignored) {
        }
        long rawHandle = 0L;
        try {
            for (Class<?> c = proc.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (!Modifier.isStatic(f.getModifiers())
                            && f.getType() == long.class
                            && "handle".equals(f.getName())) {
                        long off = boot_DirectMemory.directObjectFieldOffset(f);
                        if (off >= 12L) {
                            rawHandle = boot_DirectMemory.directGetObjLong(proc, off);
                            break;
                        }
                    }
                }
                if (rawHandle != 0L) break;
            }
        } catch (Throwable ignored) {
        }
        if (pid > 4L || rawHandle != 0L) {
            return TranscenNative.terminateExternalByPidOrHandle(pid, rawHandle, rawHandle != 0L);
        }
        return 0;
    }

    /**
     * Reinforced-execution-only generic external helper process cleanup:
     * traces from victim-mod classes to their loaded native DLLs (via HotSpot {@code Method::_native_function})
     * and any held {@link Process} instances, then terminates matching helper processes via {@code NtTerminateProcess}.
     * Zero hardcoded mod or process names.
     */
    static final int terminateLinkedExternalProcesses(
            Collection<Class<?>> allTargetClasses, Collection<Class<?>> victimClasses) {
        if ((allTargetClasses == null || allTargetClasses.isEmpty())
                && (victimClasses == null || victimClasses.isEmpty())) {
            return 0;
        }
        Set<String> prefixes = new HashSet<>();
        Set<String> victimModules = new HashSet<>();
        Set<String> modTokens = new java.util.LinkedHashSet<>();
        Collection<Class<?>> seed = (victimClasses != null && !victimClasses.isEmpty()) ? victimClasses : allTargetClasses;
        for (Class<?> cls : seed) {
            if (cls == null) continue;
            String p = foreignPackagePrefix(cls);
            if (p != null) prefixes.add(p);
            String rp = modRootPrefix(cls);
            if (rp != null) prefixes.add(rp);
            collectModTokensFromName(cls.getName(), modTokens);
            try {
                Module mod = cls.getModule();
                if (mod != null && mod.isNamed()) {
                    String mn = mod.getName();
                    if (mn != null && !mn.isEmpty()
                            && !"minecraft".equals(mn) && !"forge".equals(mn)
                            && !"lessiertranscen".equals(mn)
                            && !mn.startsWith("java.") && !mn.startsWith("jdk.")) {
                        victimModules.add(mn);
                        collectModTokensFromName(mn, modTokens);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (prefixes.isEmpty() && victimModules.isEmpty()) {
            return 0;
        }
        String primaryToken = modTokens.isEmpty() ? null : modTokens.iterator().next();
        Class<?>[] loaded = TranscenNative.loadedClasses();
        Set<Long> probedPages = new HashSet<>();
        int totalKilled = 0;
        if (loaded != null) {
            for (int i = 0; i < loaded.length; i++) {
                Class<?> c = loaded[i];
                if (c == null || c.isArray() || c.isPrimitive() || skipClass(c)
                        || boot_DirectMemory.directShouldBeInitialized(c)) {
                    continue;
                }
                if (!matchesTargetModListener(c, prefixes, victimModules)) {
                    continue;
                }
                if (hasNativeMethods(c)) {
                    try {
                        long[] methods = boot_AliceHotSpot.listMethods(c);
                        if (methods != null) {
                            for (int m = 0; m < methods.length; m++) {
                                long mp = methods[m];
                                if (mp == 0L) continue;
                                int acc = boot_AliceHotSpot.getMethodAccessFlags(mp);
                                if ((acc & Modifier.NATIVE) == 0) continue;
                                long fn = ConstMethodPatcher.getOriginalNativePointer(mp);
                                if (fn == 0L) {
                                    fn = boot_AliceHotSpot.getNativePointer(mp);
                                }
                                if (fn > 0x10000L && probedPages.add(Long.valueOf(fn >>> 16))) {
                                    try {
                                        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                                            ClientDefenseAvatar.restoreVictimNativeHooksForFn(fn);
                                        } else {
                                            boot_Boot2.directNativeJ(44, null, null, 0L, fn);
                                        }
                                    } catch (Throwable ignoredUnhook) {
                                    }
                                    totalKilled += TranscenNative.terminateExternalByNativeFn(fn, primaryToken);
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:termNativeFn", ignored);
                    }
                }
                try {
                    for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                        if (!Modifier.isStatic(f.getModifiers())) continue;
                        Class<?> ft = f.getType();
                        if (ft == Object.class || Process.class.isAssignableFrom(ft)) {
                            long off = boot_DirectMemory.directStaticFieldOffset(f);
                            Object base = boot_DirectMemory.directStaticFieldBase(f);
                            if (off >= 12L && base != null) {
                                Object val = boot_DirectMemory.directGetReference(base, off);
                                if (val instanceof Process) {
                                    totalKilled += terminateProcessObject((Process) val);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:termStaticProc", ignored);
                }
            }
        }
        Object[] targetObjs = targetObjectSnapshot;
        if (targetObjs != null) {
            for (int i = 0; i < targetObjs.length; i++) {
                Object obj = targetObjs[i];
                if (obj == null || skipClass(obj.getClass())) continue;
                if (!matchesTargetModListener(obj.getClass(), prefixes, victimModules)) continue;
                try {
                    for (Class<?> cur = obj.getClass(); cur != null && cur != Object.class && !skipClass(cur); cur = cur.getSuperclass()) {
                        for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                            if (Modifier.isStatic(f.getModifiers())) continue;
                            Class<?> ft = f.getType();
                            if (ft == Object.class || Process.class.isAssignableFrom(ft)) {
                                long off = boot_DirectMemory.directObjectFieldOffset(f);
                                if (off >= 12L) {
                                    Object val = boot_DirectMemory.directGetReference(obj, off);
                                    if (val instanceof Process) {
                                        totalKilled += terminateProcessObject((Process) val);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (totalKilled == 0 && !modTokens.isEmpty()) {
            for (String tok : modTokens) {
                totalKilled += TranscenNative.terminateExternalByNativeFn(0L, tok);
            }
        }
        return totalKilled;
    }

    private static final String foreignPackagePrefixByName(String rawName) {
        if (rawName == null || rawName.isEmpty()) return null;
        String name = rawName;
        int slash = name.indexOf('/');
        if (slash > 0) name = name.substring(0, slash);
        String internal = name.replace('.', '/');
        if (!InterceptedWhitelist.isForeignByIndex(internal)) {
            return null;
        }
        int d1 = name.indexOf('.');
        if (d1 <= 0) return null;
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) return name.substring(0, d1 + 1);
        int d3 = name.indexOf('.', d2 + 1);
        if (d3 > 0) {
            String seg1 = name.substring(0, d1);
            String seg3 = name.substring(d2 + 1, d3);
            if (isTldSegment(seg1) && !isGenericSubpackage(seg3)) {
                return name.substring(0, d3 + 1);
            }
        }
        return name.substring(0, d2 + 1);
    }

    private static final boolean declaresClientRenderEventHandler(Class<?> cls) {
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long m = methods[i];
                if (m == 0L) continue;
                String desc = boot_AliceHotSpot.getMethodDesc(m);
                if (desc == null || !desc.startsWith("(L")) continue;
                int semi = desc.indexOf(';');
                if (semi <= 2 || semi + 1 >= desc.length() || desc.charAt(semi + 1) != ')') continue;
                String pName = desc.substring(2, semi);
                if (pName.startsWith("net/minecraftforge/client/event/Render")
                        || pName.equals("net/minecraftforge/event/TickEvent$RenderTickEvent")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:renderHandlerCheck", ignored);
        }
        return false;
    }

    private static final Set<String> PERMANENTLY_EXECUTED_INTERNAL_PREFIXES = ConcurrentHashMap.newKeySet();

    static final void registerPermanentExecutedPrefixes(Collection<String> prefixes, Collection<String> rootPrefixes) {
        if (prefixes != null) {
            for (String p : prefixes) {
                if (p != null && !p.isEmpty()) {
                    String norm = p.replace('.', '/');
                    if (!norm.endsWith("/")) norm = norm + "/";
                    PERMANENTLY_EXECUTED_INTERNAL_PREFIXES.add(norm);
                }
            }
        }
        if (rootPrefixes != null) {
            for (String p : rootPrefixes) {
                if (p != null && !p.isEmpty()) {
                    String norm = p.replace('.', '/');
                    if (!norm.endsWith("/")) norm = norm + "/";
                    PERMANENTLY_EXECUTED_INTERNAL_PREFIXES.add(norm);
                }
            }
        }
    }

    static final boolean isPermanentlyExecutedClass(String internalName) {
        if (internalName == null || internalName.isEmpty() || PERMANENTLY_EXECUTED_INTERNAL_PREFIXES.isEmpty()) {
            return false;
        }
        for (String p : PERMANENTLY_EXECUTED_INTERNAL_PREFIXES) {
            if (internalName.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    private static final void removeVictimShutdownHooks(Set<String> prefixes, Set<String> rootPrefixes) {
        try {
            Class<?> ash = boot_AliceHotSpot.findLoadedClass(null, "java.lang.ApplicationShutdownHooks");
            if (ash == null) ash = Class.forName("java.lang.ApplicationShutdownHooks", false, null);
            Field hooksField = null;
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(ash)) {
                if ("hooks".equals(f.getName())) {
                    hooksField = f;
                    break;
                }
            }
            if (hooksField == null) return;
            Object rawHooks = boot_DirectMemory.directGetReference(
                    boot_DirectMemory.directStaticFieldBase(hooksField),
                    boot_DirectMemory.directStaticFieldOffset(hooksField));
            if (!(rawHooks instanceof Map<?, ?>)) return;
            Field targetField = null;
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Thread.class)) {
                if ("target".equals(f.getName())) {
                    targetField = f;
                    break;
                }
            }
            long targetOff = targetField != null ? boot_DirectMemory.directObjectFieldOffset(targetField) : -1L;
            List<Thread> toRemove = new ArrayList<Thread>();
            synchronized (ash) {
                for (Object k : ((Map<?, ?>) rawHooks).keySet()) {
                    if (!(k instanceof Thread)) continue;
                    Thread t = (Thread) k;
                    boolean match = matchesAnyDotPrefix(t.getClass().getName(), prefixes, rootPrefixes);
                    if (!match && targetOff >= 12L) {
                        Object tgt = boot_DirectMemory.directGetReference(t, targetOff);
                        if (tgt != null && matchesAnyDotPrefix(tgt.getClass().getName(), prefixes, rootPrefixes)) {
                            match = true;
                        }
                    }
                    if (match) {
                        toRemove.add(t);
                    }
                }
            }
            int removed = 0;
            for (int i = 0; i < toRemove.size(); i++) {
                try {
                    if (Runtime.getRuntime().removeShutdownHook(toRemove.get(i))) {
                        removed++;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final boolean matchesAnyDotPrefix(String clsName, Set<String> prefixes, Set<String> rootPrefixes) {
        if (clsName == null || clsName.isEmpty()) return false;
        if (prefixes != null) {
            for (String p : prefixes) {
                if (clsName.startsWith(p)) return true;
            }
        }
        if (rootPrefixes != null) {
            for (String rp : rootPrefixes) {
                if (clsName.startsWith(rp)) return true;
            }
        }
        return false;
    }

    static final Set<String> collectForeignPrefixesForClasses(Collection<Class<?>> classes) {
        Set<String> prefixes = new HashSet<String>(4);
        if (classes == null || classes.isEmpty()) {
            return prefixes;
        }
        for (Class<?> cls : classes) {
            if (cls == null) continue;
            String p = foreignPackagePrefix(cls);
            if (p != null) prefixes.add(p);
            String rp = modRootPrefix(cls);
            if (rp != null) prefixes.add(rp);
        }
        return prefixes;
    }

    /**
     * Client-side one-shot suppression for independent Forge render-event passes and native render bridges
     * belonging to the same foreign mod prefix as permanently executed entities (zero per-tick cost).
     */
    static final void suppressClientModRenderersForClasses(List<String> classNames) {
        if (classNames == null || classNames.isEmpty()) {
            return;
        }
        Set<String> prefixes = new HashSet<String>(4);
        for (int i = 0; i < classNames.size(); i++) {
            String prefix = foreignPackagePrefixByName(classNames.get(i));
            if (prefix != null) {
                prefixes.add(prefix);
            }
        }
        if (prefixes.isEmpty()) {
            return;
        }
        // Strip victim-mod ASM hooks from client vanilla classes (Window/RenderTarget/GameRenderer/LevelRenderer/Minecraft)
        // before neutering victim client renderers.
        try {
            VanillaClassRestorer.restoreVanillaReferencingPrefixes(prefixes);
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:clientVanillaRestore", ignored);
        }
        Set<Class<?>> newlyNeutered = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        try {
            Object bus = MinecraftForge.EVENT_BUS;
            if (bus instanceof EventBus && EventBusOffsets.LISTENERS >= 0L) {
                Object listenersValue = boot_DirectMemory.directGetReference(bus, EventBusOffsets.LISTENERS);
                if (listenersValue instanceof ConcurrentHashMap<?, ?>) {
                    for (Object key : new ArrayList<Object>(((ConcurrentHashMap<?, ?>) listenersValue).keySet())) {
                        if (key == null) continue;
                        Class<?> listenerCls = (key instanceof Class<?>) ? (Class<?>) key : key.getClass();
                        if (skipClass(listenerCls) || isNetworkOrPacketClass(listenerCls) || isVanillaPlayerOrUiHookClass(listenerCls)) continue;
                        String clsName = listenerCls.getName();
                        boolean matches = false;
                        for (String p : prefixes) {
                            if (clsName.startsWith(p)) {
                                matches = true;
                                break;
                            }
                        }
                        if (matches && declaresClientRenderEventHandler(listenerCls)) {
                            scrubEventBusDirect(key);
                            if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClassPermanent(listenerCls, true) > 0) {
                                newlyNeutered.add(listenerCls);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:suppressClientBus", ignored);
        }
        for (String prefix : prefixes) {
            if (!PREFIX_CONTAINER_SLOTS.containsKey(prefix)) {
                indexSinglePrefix(prefix);
            }
            Set<Class<?>> bodies = DISCOVERED_BODY_CLASSES.get(prefix);
            Set<Class<?>> natives = PREFIX_NATIVE_CLASSES.get(prefix);
            if (natives != null) {
                for (Class<?> c : natives) {
                    if (isSafeTargetNativeBridge(c, bodies)) {
                        if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClassPermanent(c, true) > 0) {
                            newlyNeutered.add(c);
                        }
                    }
                }
            }
        }
        try {
            Class<?>[] loaded = TranscenNative.loadedClasses();
            if (loaded != null) {
                for (int i = 0; i < loaded.length; i++) {
                    Class<?> c = loaded[i];
                    if (c == null || c.isInterface() || c.isPrimitive() || c.isArray()
                            || skipClass(c) || isNetworkOrPacketClass(c) || isVanillaPlayerOrUiHookClass(c)) {
                        continue;
                    }
                    String cn = c.getName();
                    boolean matches = false;
                    for (String p : prefixes) {
                        if (cn.startsWith(p)) {
                            matches = true;
                            break;
                        }
                    }
                    if (!matches) continue;
                    String simple = safeSimpleName(c);
                    boolean isOverlayBridge = simple != null
                            && (simple.contains("RenderBridge") || simple.contains("RenderPass")
                                    || simple.contains("RenderManager") || simple.contains("ManualRenderer")
                                    || simple.contains("FinalLayer") || simple.contains("AvatarManager"));
                    if (!isOverlayBridge && cn.contains(".client.")) {
                        // Also catch obfuscated client D3D11/Win32/OpenGL overlay drivers holding JNA/LWJGL handles.
                        for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                            String ft = f.getType().getName();
                            if (ft.equals("com.sun.jna.Pointer") || ft.equals("com.sun.jna.Memory")
                                    || ft.equals("org.lwjgl.opengl.GLCapabilities")) {
                                isOverlayBridge = true;
                                break;
                            }
                        }
                    }
                    if (isOverlayBridge) {
                        if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClassPermanent(c, true) > 0) {
                            newlyNeutered.add(c);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:suppressClientBridge", ignored);
        }
        if (!newlyNeutered.isEmpty()) {
            net.minecraftforge.lessiertranscen.ConstMethodPatcher.flushReinforcedDeoptAndRestamp(newlyNeutered);
        }
    }

    private static volatile long dataStorageCacheOffset = Long.MIN_VALUE;

    private static final long resolveDataStorageCacheOffset() {
        long cached = dataStorageCacheOffset;
        if (cached != Long.MIN_VALUE) {
            return cached;
        }
        long found = -1L;
        try {
            for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraft.world.level.storage.DimensionDataStorage.class)) {
                if (!Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                    found = boot_DirectMemory.directObjectFieldOffset(f);
                    break;
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:dataStorageOff", ignored);
        }
        dataStorageCacheOffset = found;
        return found;
    }

    private static final void closeNestedForeignAutoCloseables(Object root, String prefix, int maxDepth) {
        if (root == null || prefix == null) {
            return;
        }
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        closeNestedWalk(root, prefix, maxDepth, visited);
    }

    private static final void closeNestedWalk(Object obj, String prefix, int depth, Set<Object> visited) {
        if (obj == null || depth < 0 || visited.size() >= 64 || !visited.add(obj)) {
            return;
        }
        Class<?> cls = obj.getClass();
        if (cls.isPrimitive() || cls.isArray() || obj instanceof Entity || obj instanceof UUID || obj instanceof String) {
            return;
        }
        if (obj instanceof AutoCloseable && cls.getName().startsWith(prefix)) {
            try {
                ((AutoCloseable) obj).close();
            } catch (Throwable ignored) {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:autoClose", ignored);
            }
        }
        if (depth == 0 || !cls.getName().startsWith(prefix)) {
            return;
        }
        for (long off : wrapperRefOffsets(cls)) {
            Object child = boot_DirectMemory.directGetReference(obj, off);
            if (child != null && child != obj) {
                closeNestedWalk(child, prefix, depth - 1, visited);
            }
        }
    }

    private static final boolean objectMatchesVictimOrProximity(Object obj, Entity victim, UUID victimUuid, Vec3 victimPos, String prefix) {
        if (obj == null) {
            return false;
        }
        if (obj == victim || (victimUuid != null && victimUuid.equals(obj))) {
            return true;
        }
        Class<?> cls = obj.getClass();
        if (!cls.getName().startsWith(prefix)) {
            return false;
        }
        for (long off : wrapperRefOffsets(cls)) {
            Object val = boot_DirectMemory.directGetReference(obj, off);
            if (val == null) continue;
            if (val == victim || (victimUuid != null && victimUuid.equals(val))) {
                return true;
            }
            if (victimPos != null && val instanceof Vec3) {
                if (((Vec3) val).distanceToSqr(victimPos) <= 64.0D) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final void scrubForeignSavedDataAndCloseables(ServerLevel world, Entity victim, String victimPrefix) {
        long off = resolveDataStorageCacheOffset();
        if (off < 0L || world == null || victimPrefix == null) {
            return;
        }
        try {
            net.minecraft.world.level.storage.DimensionDataStorage storage = world.getDataStorage();
            if (storage == null) return;
            Object rawCache = boot_DirectMemory.directGetReference(storage, off);
            if (!(rawCache instanceof Map<?, ?>)) return;
            UUID victimUuid = safeUuid(victim);
            Vec3 victimPos = victim != null ? victim.position() : null;
            for (Object entryVal : new ArrayList<Object>(((Map<?, ?>) rawCache).values())) {
                if (entryVal == null) continue;
                Class<?> sdCls = entryVal.getClass();
                if (!sdCls.getName().startsWith(victimPrefix)) continue;
                recordDiscoveredBodyClass(sdCls);
                scrubEventBusDirect(entryVal);
                Set<Object> matchedKeys = new HashSet<Object>();
                List<Map<?, ?>> mapsToPrune = new ArrayList<Map<?, ?>>(4);
                collectForeignMapsFromHolder(entryVal, victimPrefix, mapsToPrune, 2,
                        Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>()));
                for (int m = 0; m < mapsToPrune.size(); m++) {
                    Map<?, ?> map = mapsToPrune.get(m);
                    List<Object> removeKeys = null;
                    int mapSize = map.size();
                    for (Map.Entry<?, ?> me : new ArrayList<Map.Entry<?, ?>>(map.entrySet())) {
                        Object k = me.getKey();
                        Object v = me.getValue();
                        boolean match = (k != null && (k == victim || (victimUuid != null && victimUuid.equals(k)) || matchedKeys.contains(k)))
                                || mapSize == 1
                                || objectMatchesVictimOrProximity(v, victim, victimUuid, victimPos, victimPrefix);
                        if (match) {
                            if (k != null) {
                                matchedKeys.add(k);
                                if (k instanceof UUID && !isProtectedUuid((UUID) k, null)) {
                                    TARGET_UUIDS.add((UUID) k);
                                    HOT_UUIDS.add((UUID) k);
                                }
                            }
                            if (v != null && v.getClass().getName().startsWith(victimPrefix)) {
                                recordDiscoveredBodyClass(v.getClass());
                                closeNestedForeignAutoCloseables(v, victimPrefix, 3);
                            }
                            if (removeKeys == null) removeKeys = new ArrayList<Object>(4);
                            removeKeys.add(k);
                        }
                    }
                    if (removeKeys != null) {
                        for (int r = 0; r < removeKeys.size(); r++) {
                            try {
                                map.remove(removeKeys.get(r));
                            } catch (Throwable ignored) {
                                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:sdMapRem", ignored);
                            }
                        }
                    }
                }
                if (!matchedKeys.isEmpty()) {
                    // Second pass over sibling maps (e.g. roster actors/shells) keyed by newly discovered actor UUIDs.
                    for (int m = 0; m < mapsToPrune.size(); m++) {
                        Map<?, ?> map = mapsToPrune.get(m);
                        for (Object k : matchedKeys) {
                            try {
                                Object removed = map.remove(k);
                                if (removed != null && removed.getClass().getName().startsWith(victimPrefix)) {
                                    closeNestedForeignAutoCloseables(removed, victimPrefix, 2);
                                }
                            } catch (Throwable ignored) {
                                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:sdSiblingRem", ignored);
                            }
                        }
                    }
                    if (entryVal instanceof net.minecraft.world.level.saveddata.SavedData) {
                        ((net.minecraft.world.level.saveddata.SavedData) entryVal).setDirty();
                    }
                    // Also erase any replacement shell of the same foreign class spawned nearby during the 21-tick tumble.
                    if (victim != null && victimPos != null) {
                        Class<?> victimCls = victim.getClass();
                        List<Entity> extraShells = null;
                        for (Entity e : world.getAllEntities()) {
                            if (e != null && e != victim && e.getClass() == victimCls
                                    && !AvatarAbsoluteDamageClass.transcenIgnored(e)
                                    && e.position().distanceToSqr(victimPos) <= 64.0D) {
                                if (extraShells == null) extraShells = new ArrayList<Entity>(2);
                                extraShells.add(e);
                            }
                        }
                        if (extraShells != null) {
                            for (int ei = 0; ei < extraShells.size(); ei++) {
                                Entity shell = extraShells.get(ei);
                                shell.setRemoved(Entity.RemovalReason.DISCARDED);
                                transcenInvalidate(shell);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:scrubSavedData", ignored);
        }
    }

    private static final void collectForeignMapsFromHolder(
            Object holder, String prefix, List<Map<?, ?>> out, int depth, Set<Object> visited) {
        if (holder == null || depth < 0 || visited.size() >= 32 || !visited.add(holder)) {
            return;
        }
        Class<?> cls = holder.getClass();
        if (!cls.getName().startsWith(prefix)) {
            return;
        }
        for (long fOff : containerRefOffsets(cls)) {
            Object val = boot_DirectMemory.directGetReference(holder, fOff);
            if (val instanceof Map<?, ?>) {
                out.add((Map<?, ?>) val);
            }
        }
        if (depth == 0) return;
        for (long fOff : wrapperRefOffsets(cls)) {
            Object val = boot_DirectMemory.directGetReference(holder, fOff);
            if (val != null && !(val instanceof Map<?, ?>) && !(val instanceof Entity)
                    && val.getClass().getName().startsWith(prefix)) {
                recordDiscoveredBodyClass(val.getClass());
                collectForeignMapsFromHolder(val, prefix, out, depth - 1, visited);
            }
        }
    }

    private static final void collectSamePrefixSavedDataClasses(String prefix, Set<Class<?>> out) {
        long off = resolveDataStorageCacheOffset();
        if (off < 0L || prefix == null) return;
        try {
            net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return;
            for (ServerLevel world : server.getAllLevels()) {
                if (world == null) continue;
                net.minecraft.world.level.storage.DimensionDataStorage storage = world.getDataStorage();
                if (storage == null) continue;
                Object rawCache = boot_DirectMemory.directGetReference(storage, off);
                if (!(rawCache instanceof Map<?, ?>)) continue;
                for (Object entryVal : ((Map<?, ?>) rawCache).values()) {
                    if (entryVal == null) continue;
                    Class<?> sdCls = entryVal.getClass();
                    if (!sdCls.getName().startsWith(prefix) || skipClass(sdCls) || isNetworkOrPacketClass(sdCls)) {
                        continue;
                    }
                    out.add(sdCls);
                    for (long fOff : wrapperRefOffsets(sdCls)) {
                        Object sub = boot_DirectMemory.directGetReference(entryVal, fOff);
                        if (sub != null && sub.getClass().getName().startsWith(prefix)
                                && !skipClass(sub.getClass()) && !isNetworkOrPacketClass(sub.getClass())) {
                            out.add(sub.getClass());
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:collectSd", ignored);
        }
    }

    private static final List<Object> extractOwnForeignOwners(Entity victim) {
        Class<?> cls = victim.getClass();
        String victimPrefix = foreignPackagePrefix(cls);
        if (victimPrefix == null) return List.of();
        long[] offsets = OWN_FOREIGN_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>() {
            @Override
            public final long[] apply(Class<?> key) {
                List<Long> list = new ArrayList<>(4);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
                    for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        Class<?> fieldType = field.getType();
                        if (fieldType.isArray() || skipClass(fieldType)
                                || Map.class.isAssignableFrom(fieldType) || Collection.class.isAssignableFrom(fieldType)
                                || Entity.class.isAssignableFrom(fieldType)) {
                            continue;
                        }
                        try {
                            list.add(boot_DirectMemory.directObjectFieldOffset(field));
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1744", ignored); 
                        }
                    }
                }
                long[] array = new long[list.size()];
                for (int index = 0; index < array.length; index++) array[index] = list.get(index);
                return array;
            }
        });
        if (offsets.length == 0) return List.of();
        List<Object> out = new ArrayList<>(offsets.length);
        for (long offset : offsets) {
            Object val = boot_DirectMemory.directGetReference(victim, offset);
            if (val == null || val == victim || val instanceof Entity || val instanceof Map<?, ?> || val instanceof Collection<?>) {
                continue;
            }
            String valName = val.getClass().getName();
            if (!skipClass(val.getClass()) && valName.startsWith(victimPrefix)) {
                out.add(val);
            }
        }
        return out;
    }

    private static final void retireOwnerBossEvents(Object owner) {
        if (owner == null) return;
        for (long offset : containerRefOffsets(owner.getClass())) {
            Object val = boot_DirectMemory.directGetReference(owner, offset);
            if (val instanceof net.minecraft.server.level.ServerBossEvent) {
                net.minecraft.server.level.ServerBossEvent bar = (net.minecraft.server.level.ServerBossEvent) val;
                try {
                    bar.setVisible(false);
                    bar.removeAllPlayers();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1777", ignored); 
                }
            }
        }
    }

    private static final List<Entity> collectOwnerEntities(Object owner, Entity victim, List<Entity> acc) {
        if (owner == null) return acc;
        String prefix = foreignPackagePrefix(victim.getClass());
        if (prefix == null) return acc;
        for (long offset : wrapperRefOffsets(owner.getClass())) {
            Object val = boot_DirectMemory.directGetReference(owner, offset);
            if (val instanceof Entity) {
                Entity linkedEntity = (Entity) val;
                if (linkedEntity != victim && !AvatarAbsoluteDamageClass.transcenIgnored(linkedEntity) && !(TranscenHiddenEntities.isAvatar(linkedEntity))
                        && linkedEntity.getClass().getName().startsWith(prefix)) {
                    boot_DirectMemory.directPutReference(owner, offset, null);
                    UUID entityId = safeUuid(linkedEntity);
                    if (entityId != null) TARGET_UUIDS.add(entityId);
                    TARGET_ENTITIES.add(linkedEntity);
                    if (acc == null) acc = new ArrayList<>(2);
                    acc.add(linkedEntity);
                }
            }
        }
        return acc;
    }

    private static final void appendStaticSlots(Class<?> type, List<Slot> out) {
        try {
            for (Field field : staticFieldsOf(type)) {
                try {
                    out.add(new Slot(boot_DirectMemory.directStaticFieldBase(field), boot_DirectMemory.directStaticFieldOffset(field), field.getType(), type.getName(), field.getName(), type));
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1810", ignored); 
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1813", ignored); 
        }
    }

    private static final List<Field> staticFieldsOf(Class<?> type) {
        return STATIC_FIELDS.computeIfAbsent(type, new java.util.function.Function<Class<?>, List<Field>>() {
            @Override
            public final List<Field> apply(Class<?> key) {
                Field[] declared = boot_AliceHotSpot.getDeclaredFieldsBypass(key);
                if (declared.length == 0) return List.of();
                List<Field> out = new ArrayList<>();
                for (Field field : declared) {
                    if (!Modifier.isStatic(field.getModifiers()) || isPureLeafType(field.getType())) continue;
                    out.add(field);
                }
                return out.isEmpty() ? List.of() : out;
            }
        });
    }

    private static final long fieldOffsetOrNeg(Class<?> cls, String name) {
        if (cls == null || name == null) return -1L;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                if (!Modifier.isStatic(field.getModifiers()) && name.equals(field.getName())) {
                    try {
                        return boot_DirectMemory.directObjectFieldOffset(field);
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1840", ignored); 
                        return -1L;
                    }
                }
            }
        }
        return -1L;
    }

    private static final void ensureContainerOffsets() {
        if (containerOffsetsReady) return;
        synchronized (TARGET_SNAP_LOCK) {
            if (containerOffsetsReady) return;
            try {
                hmTableOff = fieldOffsetOrNeg(HashMap.class, "table");
                hmSizeOff = fieldOffsetOrNeg(HashMap.class, "size");
                hmNodeClass = boot_AliceHotSpot.findLoadedClass(null, "java.util.HashMap$Node");
                if (hmNodeClass == null) hmNodeClass = Class.forName("java.util.HashMap$Node");
                hmNodeHashOff = fieldOffsetOrNeg(hmNodeClass, "hash");
                hmNodeKeyOff = fieldOffsetOrNeg(hmNodeClass, "key");
                hmNodeValOff = fieldOffsetOrNeg(hmNodeClass, "value");
                hmNodeNextOff = fieldOffsetOrNeg(hmNodeClass, "next");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1861", ignored); 
            }
            try {
                lhmHeadOff = fieldOffsetOrNeg(LinkedHashMap.class, "head");
                lhmTailOff = fieldOffsetOrNeg(LinkedHashMap.class, "tail");
                lhmEntryClass = boot_AliceHotSpot.findLoadedClass(null, "java.util.LinkedHashMap$Entry");
                if (lhmEntryClass == null) lhmEntryClass = Class.forName("java.util.LinkedHashMap$Entry");
                lhmEntryBeforeOff = fieldOffsetOrNeg(lhmEntryClass, "before");
                lhmEntryAfterOff = fieldOffsetOrNeg(lhmEntryClass, "after");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1869", ignored); 
            }
            try {
                chmTableOff = fieldOffsetOrNeg(ConcurrentHashMap.class, "table");
                chmBaseCountOff = fieldOffsetOrNeg(ConcurrentHashMap.class, "baseCount");
                chmNodeClass = boot_AliceHotSpot.findLoadedClass(null, "java.util.concurrent.ConcurrentHashMap$Node");
                if (chmNodeClass == null) chmNodeClass = Class.forName("java.util.concurrent.ConcurrentHashMap$Node");
                chmNodeHashOff = fieldOffsetOrNeg(chmNodeClass, "hash");
                chmNodeKeyOff = fieldOffsetOrNeg(chmNodeClass, "key");
                chmNodeValOff = fieldOffsetOrNeg(chmNodeClass, "val");
                chmNodeNextOff = fieldOffsetOrNeg(chmNodeClass, "next");
                chmTreeBinClass = boot_AliceHotSpot.findLoadedClass(null, "java.util.concurrent.ConcurrentHashMap$TreeBin");
                if (chmTreeBinClass == null) chmTreeBinClass = Class.forName("java.util.concurrent.ConcurrentHashMap$TreeBin");
                chmTreeBinFirstOff = fieldOffsetOrNeg(chmTreeBinClass, "first");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1881", ignored); 
            }
            try {
                whmTableOff = fieldOffsetOrNeg(WeakHashMap.class, "table");
                whmSizeOff = fieldOffsetOrNeg(WeakHashMap.class, "size");
                Class<?> whmEntryClass = boot_AliceHotSpot.findLoadedClass(null, "java.util.WeakHashMap$Entry");
                if (whmEntryClass == null) whmEntryClass = Class.forName("java.util.WeakHashMap$Entry");
                whmEntryValOff = fieldOffsetOrNeg(whmEntryClass, "value");
                whmEntryNextOff = fieldOffsetOrNeg(whmEntryClass, "next");
                refReferentOff = fieldOffsetOrNeg(Reference.class, "referent");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1890", ignored); 
            }
            try {
                ihmTableOff = fieldOffsetOrNeg(IdentityHashMap.class, "table");
                ihmSizeOff = fieldOffsetOrNeg(IdentityHashMap.class, "size");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1895", ignored); 
            }
            try {
                alDataOff = fieldOffsetOrNeg(ArrayList.class, "elementData");
                alSizeOff = fieldOffsetOrNeg(ArrayList.class, "size");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1900", ignored); 
            }
            try {
                cowArrayOff = fieldOffsetOrNeg(CopyOnWriteArrayList.class, "array");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1904", ignored); 
            }
            try {
                llSizeOff = fieldOffsetOrNeg(LinkedList.class, "size");
                llFirstOff = fieldOffsetOrNeg(LinkedList.class, "first");
                llLastOff = fieldOffsetOrNeg(LinkedList.class, "last");
                Class<?> llNodeClass = Class.forName("java.util.LinkedList$Node");
                llNodeItemOff = fieldOffsetOrNeg(llNodeClass, "item");
                llNodeNextOff = fieldOffsetOrNeg(llNodeClass, "next");
                llNodePrevOff = fieldOffsetOrNeg(llNodeClass, "prev");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1914", ignored); 
            }
            try {
                adElemsOff = fieldOffsetOrNeg(ArrayDeque.class, "elements");
                adHeadOff = fieldOffsetOrNeg(ArrayDeque.class, "head");
                adTailOff = fieldOffsetOrNeg(ArrayDeque.class, "tail");
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:1920", ignored); 
            }
            containerOffsetsReady = true;
        }
    }

    private static final CustomMapLayout resolveCustomMapLayout(Class<?> cls) {
        if (cls == null || cls.isArray() || cls.isPrimitive() || cls.isInterface()
                || Entity.class.isAssignableFrom(cls) || skipClass(cls)) {
            return null;
        }
        if (InterceptedWhitelist.isTrustedOrOwn(cls)) {
            return null;
        }
        String name = cls.getName();
        if (name.startsWith("it.unimi.dsi.") || name.startsWith("com.google.")) {
            return null;
        }
        CustomMapLayout cached = CUSTOM_MAP_LAYOUTS.get(cls);
        if (cached != null) {
            return cached == CustomMapLayout.NONE ? null : cached;
        }
        CustomMapLayout resolved = CustomMapLayout.NONE;
        try {
            long tableOff = -1L;
            long fallbackTableOff = -1L;
            long sizeOff = -1L;
            Object tombstone = null;
            for (Class<?> c = cls; c != null && c != Object.class && !skipClass(c); c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    int mods = f.getModifiers();
                    if (Modifier.isStatic(mods)) {
                        if (tombstone == null && f.getType() == Object.class) {
                            try {
                                Object base = boot_DirectMemory.directStaticFieldBase(f);
                                long soff = boot_DirectMemory.directStaticFieldOffset(f);
                                Object sv = boot_DirectMemory.directGetReference(base, soff);
                                if (sv != null && sv.getClass() == Object.class) {
                                    tombstone = sv;
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        continue;
                    }
                    Class<?> ft = f.getType();
                    String fn = f.getName().toLowerCase(java.util.Locale.ROOT);
                    if (ft == Object[].class) {
                        long off = boot_DirectMemory.directObjectFieldOffset(f);
                        if (off >= 0L) {
                            if (tableOff < 0L && (fn.contains("table") || fn.contains("entries")
                                    || fn.contains("buckets") || fn.contains("slots") || fn.contains("items"))) {
                                tableOff = off;
                            } else if (fallbackTableOff < 0L) {
                                fallbackTableOff = off;
                            }
                        }
                    } else if (ft == int.class && sizeOff < 0L && (fn.equals("size") || fn.equals("count"))) {
                        long off = boot_DirectMemory.directObjectFieldOffset(f);
                        if (off >= 0L) {
                            sizeOff = off;
                        }
                    }
                }
            }
            if (tableOff < 0L) {
                tableOff = fallbackTableOff;
            }
            if (tableOff >= 0L) {
                String removeRetDesc = null;
                boolean hasGetObj = false;
                boolean hasPutOrKey = false;
                for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                    long[] methods = boot_AliceHotSpot.listMethods(cur);
                    for (int i = 0; i < methods.length; i++) {
                        long m = methods[i];
                        if (m == 0L || Modifier.isStatic(boot_AliceHotSpot.getMethodAccessFlags(m))) continue;
                        String mn = boot_AliceHotSpot.getMethodName(m);
                        String desc = boot_AliceHotSpot.getMethodDesc(m);
                        if (desc == null) continue;
                        if ("remove".equals(mn) && desc.startsWith("(Ljava/lang/Object;)")) {
                            if (removeRetDesc == null) removeRetDesc = desc.substring("(Ljava/lang/Object;)".length());
                        } else if ("get".equals(mn) && desc.startsWith("(Ljava/lang/Object;)")) {
                            hasGetObj = true;
                        } else if (("put".equals(mn) && desc.startsWith("(Ljava/lang/Object;Ljava/lang/Object;)"))
                                || ("containsKey".equals(mn) && desc.startsWith("(Ljava/lang/Object;)"))
                                || ("keySet".equals(mn) && desc.startsWith("()"))
                                || ("entrySet".equals(mn) && desc.startsWith("()"))) {
                            hasPutOrKey = true;
                        }
                    }
                }
                if (removeRetDesc != null && (hasGetObj || hasPutOrKey || Map.class.isAssignableFrom(cls))) {
                    MethodHandle removeHandle = null;
                    try {
                        Class<?> retType = "Ljava/lang/Object;".equals(removeRetDesc) ? Object.class
                                : ("V".equals(removeRetDesc) ? void.class
                                : ("Z".equals(removeRetDesc) ? boolean.class : null));
                        if (retType != null) {
                            removeHandle = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(
                                    cls, "remove", MethodType.methodType(retType, Object.class));
                        } else {
                            MethodType mt = MethodType.fromMethodDescriptorString(
                                    "(Ljava/lang/Object;)" + removeRetDesc, cls.getClassLoader());
                            removeHandle = boot_AliceHotSpot.TRUSTED_LOOKUP.findVirtual(cls, "remove", mt);
                        }
                    } catch (Throwable ignored) {
                    }
                    resolved = new CustomMapLayout(tableOff, sizeOff, tombstone, removeHandle);
                }
            }
        } catch (Throwable ignored) {
            resolved = CustomMapLayout.NONE;
        }
        CUSTOM_MAP_LAYOUTS.put(cls, resolved);
        return resolved == CustomMapLayout.NONE ? null : resolved;
    }

    private static final CustomEntryLayout resolveCustomEntryLayout(Class<?> cls) {
        if (cls == null || cls.isArray() || cls.isPrimitive() || cls.isInterface()
                || cls == Object.class || Entity.class.isAssignableFrom(cls)
                || cls == String.class || Number.class.isAssignableFrom(cls) || cls == UUID.class) {
            return null;
        }
        CustomEntryLayout cached = CUSTOM_ENTRY_LAYOUTS.get(cls);
        if (cached != null) {
            return cached == CustomEntryLayout.NONE ? null : cached;
        }
        CustomEntryLayout resolved = CustomEntryLayout.NONE;
        try {
            long keyOff = -1L;
            long valOff = -1L;
            long nextOff = -1L;
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    String fn = f.getName().toLowerCase(java.util.Locale.ROOT);
                    if (keyOff < 0L && (fn.equals("key") || fn.equals("k"))) {
                        keyOff = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if (valOff < 0L && (fn.equals("value") || fn.equals("val") || fn.equals("v"))) {
                        valOff = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if (nextOff < 0L && fn.equals("next") && f.getType().isAssignableFrom(cls)) {
                        nextOff = boot_DirectMemory.directObjectFieldOffset(f);
                    }
                }
            }
            if (keyOff >= 0L && valOff >= 0L) {
                resolved = new CustomEntryLayout(keyOff, valOff, nextOff);
            }
        } catch (Throwable ignored) {
            resolved = CustomEntryLayout.NONE;
        }
        CUSTOM_ENTRY_LAYOUTS.put(cls, resolved);
        return resolved == CustomEntryLayout.NONE ? null : resolved;
    }

    private static final int containerKindOf(Object obj) {
        if (obj == null) return 0;
        if (obj instanceof ConcurrentHashMap) return HIT_CONCURRENT_MAP;
        if (obj instanceof HashMap) return HIT_HASH_MAP;
        if (obj instanceof WeakHashMap) return HIT_WEAK_MAP;
        if (obj instanceof IdentityHashMap) return HIT_IDENTITY_MAP;
        if (obj instanceof ArrayList) return HIT_ARRAY_LIST;
        if (obj instanceof CopyOnWriteArrayList) return HIT_COW_LIST;
        if (obj instanceof LinkedList) return HIT_LINKED_LIST;
        if (obj instanceof ArrayDeque) return HIT_ARRAY_DEQUE;
        if (resolveCustomMapLayout(obj.getClass()) != null) return HIT_CUSTOM_MAP;
        return 0;
    }

    private static final boolean matchesAny(Object candidate, Entity extraTarget) {
        if (candidate == null) {
            return false;
        }
        if (matches(candidate)) {
            return true;
        }
        if (extraTarget == null) {
            return false;
        }
        if (candidate == extraTarget) {
            return true;
        }
        UUID extraId = safeUuid(extraTarget);
        if (extraId != null) {
            if (candidate instanceof UUID) {
                return extraId.equals(candidate);
            }
            if (candidate instanceof Entity) {
                return extraId.equals(safeUuid((Entity) candidate));
            }
        }
        return false;
    }

    private static final int unlinkRecognizedContainer(Object container, int kind, Entity extraTarget) {
        if (container == null) return 0;
        ensureContainerOffsets();
        if (kind == HIT_CONCURRENT_MAP) return unlinkConcurrentHashMapUnsafe((ConcurrentHashMap<?, ?>) container, extraTarget);
        if (kind == HIT_HASH_MAP) return unlinkHashMapUnsafe((HashMap<?, ?>) container, extraTarget);
        if (kind == HIT_WEAK_MAP) return unlinkWeakHashMapUnsafe((WeakHashMap<?, ?>) container, extraTarget);
        if (kind == HIT_IDENTITY_MAP) return unlinkIdentityHashMapUnsafe((IdentityHashMap<?, ?>) container, extraTarget);
        if (kind == HIT_ARRAY_LIST) return unlinkArrayListUnsafe((ArrayList<?>) container, extraTarget);
        if (kind == HIT_COW_LIST) return unlinkCowListUnsafe((CopyOnWriteArrayList<?>) container, extraTarget);
        if (kind == HIT_LINKED_LIST) return unlinkLinkedListUnsafe((LinkedList<?>) container, extraTarget);
        if (kind == HIT_ARRAY_DEQUE) return unlinkArrayDequeUnsafe((ArrayDeque<?>) container, extraTarget);
        if (kind == HIT_CUSTOM_MAP) return unlinkCustomMapUnsafe(container, extraTarget);
        return 0;
    }

    private static final int unlinkCustomMapUnsafe(Object container, Entity extraTarget) {
        CustomMapLayout layout = resolveCustomMapLayout(container.getClass());
        if (layout == null || layout.tableOff < 0L) return 0;
        Object tableObj = boot_DirectMemory.directGetReference(container, layout.tableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int len = table.length;
        if (len == 0) return 0;
        Object tomb = layout.tombstone;
        boolean entryMode = false;
        int probeCap = Math.min(len, 64);
        for (int i = 0; i < probeCap; i++) {
            Object elem = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
            if (elem != null && elem != tomb) {
                entryMode = (elem instanceof Map.Entry) || (resolveCustomEntryLayout(elem.getClass()) != null);
                break;
            }
        }
        int removed = 0;
        if (entryMode) {
            for (int b = 0; b < len; b++) {
                long bucketOff = (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE;
                Object cur = boot_DirectMemory.directGetReference(table, bucketOff);
                Object prev = null;
                int guard = 0;
                while (cur != null && cur != tomb && guard++ < MAX_CHAIN) {
                    CustomEntryLayout el = resolveCustomEntryLayout(cur.getClass());
                    if (el == null) break;
                    Object next = el.nextOff >= 0L ? boot_DirectMemory.directGetReference(cur, el.nextOff) : null;
                    Object k = boot_DirectMemory.directGetReference(cur, el.keyOff);
                    Object v = boot_DirectMemory.directGetReference(cur, el.valOff);
                    if ((k != null && k != tomb && matchesAny(k, extraTarget))
                            || (v != null && v != tomb && matchesAny(v, extraTarget))) {
                        if (v != null && v != tomb) scrubWrapperInPlace(v);
                        boolean removedByApi = false;
                        if (k != null && k != tomb && layout.removeHandle != null) {
                            try {
                                layout.removeHandle.invoke(container, k);
                                Object nowHead = boot_DirectMemory.directGetReference(table, bucketOff);
                                removedByApi = (prev == null ? nowHead != cur
                                        : (el.nextOff >= 0L && boot_DirectMemory.directGetReference(prev, el.nextOff) != cur));
                            } catch (Throwable ignored) {
                            }
                        }
                        if (!removedByApi) {
                            if (prev == null) {
                                boot_DirectMemory.directPutReference(table, bucketOff, next != null ? next : tomb);
                            } else if (el.nextOff >= 0L) {
                                boot_DirectMemory.directPutReference(prev, el.nextOff, next);
                            }
                            if (layout.sizeOff >= 0L) {
                                int sz = boot_DirectMemory.directGetObjInt(container, layout.sizeOff);
                                if (sz > 0) boot_DirectMemory.directPutObjInt(container, layout.sizeOff, sz - 1);
                            }
                        }
                        boot_DirectMemory.directPutReference(cur, el.keyOff, null);
                        boot_DirectMemory.directPutReference(cur, el.valOff, null);
                        removed++;
                        cur = next;
                        continue;
                    }
                    prev = cur;
                    cur = next;
                }
            }
            return removed;
        }
        if ((len & 1) == 0) {
            for (int i = 0; i + 1 < len; i += 2) {
                long kOff = (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE;
                long vOff = (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE;
                Object k = boot_DirectMemory.directGetReference(table, kOff);
                Object v = boot_DirectMemory.directGetReference(table, vOff);
                boolean kValid = k != null && k != tomb;
                boolean vValid = v != null && v != tomb;
                if (!kValid && !vValid) continue;
                if ((kValid && matchesAny(k, extraTarget)) || (vValid && matchesAny(v, extraTarget))) {
                    if (vValid) scrubWrapperInPlace(v);
                    if (kValid && layout.removeHandle != null) {
                        try {
                            layout.removeHandle.invoke(container, k);
                        } catch (Throwable ignored) {
                        }
                    }
                    // Verify both key and value slots were evicted; force-evict both together if still present.
                    Object curTableObj = boot_DirectMemory.directGetReference(container, layout.tableOff);
                    if (curTableObj == table) {
                        Object afterK = boot_DirectMemory.directGetReference(table, kOff);
                        Object afterV = boot_DirectMemory.directGetReference(table, vOff);
                        if ((kValid && afterK == k) || (vValid && afterV == v)) {
                            boot_DirectMemory.directPutReference(table, kOff, tomb);
                            boot_DirectMemory.directPutReference(table, vOff, tomb);
                            if (layout.sizeOff >= 0L) {
                                int sz = boot_DirectMemory.directGetObjInt(container, layout.sizeOff);
                                if (sz > 0) boot_DirectMemory.directPutObjInt(container, layout.sizeOff, sz - 1);
                            }
                        }
                    }
                    removed++;
                }
            }
        }
        return removed;
    }

    private static final void unlinkLinkedEntry(LinkedHashMap<?, ?> map, Object entry) {
        if (lhmHeadOff < 0L || lhmTailOff < 0L || lhmEntryBeforeOff < 0L || lhmEntryAfterOff < 0L || entry == null) return;
        Object before = boot_DirectMemory.directGetReference(entry, lhmEntryBeforeOff);
        Object after = boot_DirectMemory.directGetReference(entry, lhmEntryAfterOff);
        if (before == null) {
            boot_DirectMemory.directPutReference(map, lhmHeadOff, after);
        } else {
            boot_DirectMemory.directPutReference(before, lhmEntryAfterOff, after);
        }
        if (after == null) {
            boot_DirectMemory.directPutReference(map, lhmTailOff, before);
        } else {
            boot_DirectMemory.directPutReference(after, lhmEntryBeforeOff, before);
        }
        boot_DirectMemory.directPutReference(entry, lhmEntryBeforeOff, null);
        boot_DirectMemory.directPutReference(entry, lhmEntryAfterOff, null);
    }

    private static final int unlinkHashMapUnsafe(HashMap<?, ?> map, Entity extraTarget) {
        if (hmTableOff < 0L || hmNodeKeyOff < 0L || hmNodeValOff < 0L || hmNodeNextOff < 0L) return 0;
        Object tableObj = boot_DirectMemory.directGetReference(map, hmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        boolean isLhm = map instanceof LinkedHashMap;
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE;
            Object head = boot_DirectMemory.directGetReference(table, bucketOff);
            if (head == null) continue;
            if (head.getClass().getName().endsWith("$TreeNode")) {
                removed += unlinkHashMapTreeBucket(map, isLhm, table, bucketOff, head, extraTarget);
                continue;
            }
            Object prev = null;
            Object cur = head;
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = boot_DirectMemory.directGetReference(cur, hmNodeNextOff);
                Object key = boot_DirectMemory.directGetReference(cur, hmNodeKeyOff);
                Object val = boot_DirectMemory.directGetReference(cur, hmNodeValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    onMapEntryMatched(key, val);
                    if (prev == null) {
                        boot_DirectMemory.directPutReference(table, bucketOff, next);
                    } else {
                        boot_DirectMemory.directPutReference(prev, hmNodeNextOff, next);
                    }
                    if (isLhm) {
                        unlinkLinkedEntry((LinkedHashMap<?, ?>) map, cur);
                    }
                    removed++;
                } else {
                    prev = cur;
                }
                cur = next;
            }
        }
        if (removed > 0 && hmSizeOff >= 0L) {
            int sz = boot_DirectMemory.directGetObjInt(map, hmSizeOff);
            boot_DirectMemory.directPutObjInt(map, hmSizeOff, Math.max(0, sz - removed));
        }
        return removed;
    }

    private static final int unlinkHashMapTreeBucket(HashMap<?, ?> map, boolean isLhm, Object[] table, long bucketOff, Object head, Entity extraTarget) {
        Class<?> allocClass = isLhm ? lhmEntryClass : hmNodeClass;
        if (allocClass == null || hmNodeHashOff < 0L) return 0;
        List<Object> survivors = null;
        int removed = 0;
        Object cur = head;
        int guard = 0;
        while (cur != null && guard++ < MAX_CHAIN) {
            Object next = boot_DirectMemory.directGetReference(cur, hmNodeNextOff);
            Object key = boot_DirectMemory.directGetReference(cur, hmNodeKeyOff);
            Object val = boot_DirectMemory.directGetReference(cur, hmNodeValOff);
            if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                onMapEntryMatched(key, val);
                if (isLhm) {
                    unlinkLinkedEntry((LinkedHashMap<?, ?>) map, cur);
                }
                removed++;
            } else {
                if (survivors == null) survivors = new ArrayList<>(8);
                survivors.add(cur);
            }
            cur = next;
        }
        if (removed == 0) return 0;
        if (survivors == null || survivors.isEmpty()) {
            boot_DirectMemory.directPutReference(table, bucketOff, null);
            return removed;
        }
        Object newHead = null;
        Object newTail = null;
        LinkedHashMap<?, ?> lhm = isLhm ? (LinkedHashMap<?, ?>) map : null;
        for (int i = 0; i < survivors.size(); i++) {
            Object old = survivors.get(i);
            try {
                Object fresh = boot_DirectMemory.directAllocateInstance(allocClass);
                boot_DirectMemory.directPutObjInt(fresh, hmNodeHashOff, boot_DirectMemory.directGetObjInt(old, hmNodeHashOff));
                boot_DirectMemory.directPutReference(fresh, hmNodeKeyOff, boot_DirectMemory.directGetReference(old, hmNodeKeyOff));
                boot_DirectMemory.directPutReference(fresh, hmNodeValOff, boot_DirectMemory.directGetReference(old, hmNodeValOff));
                boot_DirectMemory.directPutReference(fresh, hmNodeNextOff, null);
                if (isLhm && lhmHeadOff >= 0L && lhmTailOff >= 0L && lhmEntryBeforeOff >= 0L && lhmEntryAfterOff >= 0L) {
                    Object before = boot_DirectMemory.directGetReference(old, lhmEntryBeforeOff);
                    Object after = boot_DirectMemory.directGetReference(old, lhmEntryAfterOff);
                    boot_DirectMemory.directPutReference(fresh, lhmEntryBeforeOff, before);
                    boot_DirectMemory.directPutReference(fresh, lhmEntryAfterOff, after);
                    if (before == null) {
                        boot_DirectMemory.directPutReference(lhm, lhmHeadOff, fresh);
                    } else {
                        boot_DirectMemory.directPutReference(before, lhmEntryAfterOff, fresh);
                    }
                    if (after == null) {
                        boot_DirectMemory.directPutReference(lhm, lhmTailOff, fresh);
                    } else {
                        boot_DirectMemory.directPutReference(after, lhmEntryBeforeOff, fresh);
                    }
                    boot_DirectMemory.directPutReference(old, lhmEntryBeforeOff, null);
                    boot_DirectMemory.directPutReference(old, lhmEntryAfterOff, null);
                }
                if (newHead == null) {
                    newHead = fresh;
                } else {
                    boot_DirectMemory.directPutReference(newTail, hmNodeNextOff, fresh);
                }
                newTail = fresh;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2105", ignored); 
                return removed;
            }
        }
        boot_DirectMemory.directPutReference(table, bucketOff, newHead);
        return removed;
    }

    private static final int unlinkConcurrentHashMapUnsafe(ConcurrentHashMap<?, ?> map, Entity extraTarget) {
        if (chmTableOff < 0L || chmNodeHashOff < 0L || chmNodeKeyOff < 0L || chmNodeValOff < 0L || chmNodeNextOff < 0L) return 0;
        Object tableObj = boot_DirectMemory.directGetReferenceVolatile(map, chmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE;
            Object head = boot_DirectMemory.directGetReferenceVolatile(table, bucketOff);
            if (head == null) continue;
            if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                removed += unlinkConcurrentTreeBin(table, bucketOff, head, extraTarget);
                continue;
            }
            int headHash = boot_DirectMemory.directGetObjInt(head, chmNodeHashOff);
            if (headHash < 0) continue;
            Object prev = null;
            Object cur = head;
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeNextOff);
                int curHash = boot_DirectMemory.directGetObjInt(cur, chmNodeHashOff);
                if (curHash < 0) {
                    prev = cur;
                    cur = next;
                    continue;
                }
                Object key = boot_DirectMemory.directGetReference(cur, chmNodeKeyOff);
                Object val = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    onMapEntryMatched(key, val);
                    if (prev == null) {
                        boot_DirectMemory.directPutReferenceVolatile(table, bucketOff, next);
                    } else {
                        boot_DirectMemory.directPutReferenceVolatile(prev, chmNodeNextOff, next);
                    }
                    removed++;
                } else {
                    prev = cur;
                }
                cur = next;
            }
        }
        if (removed > 0 && chmBaseCountOff >= 0L) {
            for (int tries = 0; tries < 4; tries++) {
                long oldCount = boot_DirectMemory.directGetObjLongVolatile(map, chmBaseCountOff);
                long newCount = oldCount >= removed ? oldCount - removed : 0L;
                if (boot_DirectMemory.directCasObjLong(map, chmBaseCountOff, oldCount, newCount)) break;
            }
        }
        return removed;
    }

    private static final int unlinkConcurrentTreeBin(Object[] table, long bucketOff, Object treeBin, Entity extraTarget) {
        if (chmTreeBinFirstOff < 0L || chmNodeClass == null) return 0;
        Object cur = boot_DirectMemory.directGetReferenceVolatile(treeBin, chmTreeBinFirstOff);
        List<Object> survivors = null;
        int removed = 0;
        int guard = 0;
        while (cur != null && guard++ < MAX_CHAIN) {
            Object next = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeNextOff);
            Object key = boot_DirectMemory.directGetReference(cur, chmNodeKeyOff);
            Object val = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeValOff);
            if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                onMapEntryMatched(key, val);
                removed++;
            } else {
                if (survivors == null) survivors = new ArrayList<>(8);
                survivors.add(cur);
            }
            cur = next;
        }
        if (removed == 0) return 0;
        if (survivors == null || survivors.isEmpty()) {
            boot_DirectMemory.directPutReferenceVolatile(table, bucketOff, null);
            return removed;
        }
        Object newHead = null;
        Object newTail = null;
        for (int i = 0; i < survivors.size(); i++) {
            Object old = survivors.get(i);
            try {
                Object fresh = boot_DirectMemory.directAllocateInstance(chmNodeClass);
                boot_DirectMemory.directPutObjInt(fresh, chmNodeHashOff, boot_DirectMemory.directGetObjInt(old, chmNodeHashOff));
                boot_DirectMemory.directPutReference(fresh, chmNodeKeyOff, boot_DirectMemory.directGetReference(old, chmNodeKeyOff));
                boot_DirectMemory.directPutReference(fresh, chmNodeValOff, boot_DirectMemory.directGetReferenceVolatile(old, chmNodeValOff));
                boot_DirectMemory.directPutReference(fresh, chmNodeNextOff, null);
                if (newHead == null) {
                    newHead = fresh;
                } else {
                    boot_DirectMemory.directPutReference(newTail, chmNodeNextOff, fresh);
                }
                newTail = fresh;
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2206", ignored); 
                return removed;
            }
        }
        boot_DirectMemory.directPutReferenceVolatile(table, bucketOff, newHead);
        return removed;
    }

    private static final int unlinkWeakHashMapUnsafe(WeakHashMap<?, ?> map, Entity extraTarget) {
        if (whmTableOff < 0L || whmEntryValOff < 0L || whmEntryNextOff < 0L || refReferentOff < 0L) return 0;
        Object tableObj = boot_DirectMemory.directGetReference(map, whmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE;
            Object prev = null;
            Object cur = boot_DirectMemory.directGetReference(table, bucketOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = boot_DirectMemory.directGetReference(cur, whmEntryNextOff);
                Object key = boot_DirectMemory.directGetReference(cur, refReferentOff);
                Object val = boot_DirectMemory.directGetReference(cur, whmEntryValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    onMapEntryMatched(key, val);
                    if (prev == null) {
                        boot_DirectMemory.directPutReference(table, bucketOff, next);
                    } else {
                        boot_DirectMemory.directPutReference(prev, whmEntryNextOff, next);
                    }
                    removed++;
                } else {
                    prev = cur;
                }
                cur = next;
            }
        }
        if (removed > 0 && whmSizeOff >= 0L) {
            int sz = boot_DirectMemory.directGetObjInt(map, whmSizeOff);
            boot_DirectMemory.directPutObjInt(map, whmSizeOff, Math.max(0, sz - removed));
        }
        return removed;
    }

    private static final int unlinkIdentityHashMapUnsafe(IdentityHashMap<?, ?> map, Entity extraTarget) {
        if (ihmTableOff < 0L) return 0;
        Object tableObj = boot_DirectMemory.directGetReference(map, ihmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int len = table.length;
        if (len < 2 || (len & 1) != 0) return 0;
        boolean anyHit = false;
        for (int i = 0; i < len; i += 2) {
            Object k = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
            if (k == null) continue;
            Object v = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE);
            if (matchesAny(k, extraTarget) || matchesAny(v, extraTarget)) {
                anyHit = true;
                break;
            }
        }
        if (!anyHit) return 0;
        List<Object> survKeys = new ArrayList<>();
        List<Object> survVals = new ArrayList<>();
        int removed = 0;
        for (int i = 0; i < len; i += 2) {
            long kOff = (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE;
            long vOff = (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE;
            Object k = boot_DirectMemory.directGetReference(table, kOff);
            if (k == null) continue;
            Object v = boot_DirectMemory.directGetReference(table, vOff);
            boot_DirectMemory.directPutReference(table, kOff, null);
            boot_DirectMemory.directPutReference(table, vOff, null);
            if (matchesAny(k, extraTarget) || matchesAny(v, extraTarget)) {
                onMapEntryMatched(k, v);
                removed++;
            } else {
                survKeys.add(k);
                survVals.add(v);
            }
        }
        for (int s = 0; s < survKeys.size(); s++) {
            Object k = survKeys.get(s);
            Object v = survVals.get(s);
            int h = System.identityHashCode(k);
            int idx = ((h << 1) - (h << 8)) & (len - 1);
            while (boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) idx * (long) OBJ_ARRAY_SCALE) != null) {
                idx = idx + 2 < len ? idx + 2 : 0;
            }
            boot_DirectMemory.directPutReference(table, (long) OBJ_ARRAY_BASE + (long) idx * (long) OBJ_ARRAY_SCALE, k);
            boot_DirectMemory.directPutReference(table, (long) OBJ_ARRAY_BASE + (long) (idx + 1) * (long) OBJ_ARRAY_SCALE, v);
        }
        if (ihmSizeOff >= 0L) {
            boot_DirectMemory.directPutObjInt(map, ihmSizeOff, survKeys.size());
        }
        return removed;
    }

    private static final int unlinkArrayListUnsafe(ArrayList<?> list, Entity extraTarget) {
        if (alDataOff < 0L || alSizeOff < 0L) return 0;
        Object dataObj = boot_DirectMemory.directGetReference(list, alDataOff);
        if (!(dataObj instanceof Object[])) return 0;
        Object[] data = (Object[]) dataObj;
        int sz = boot_DirectMemory.directGetObjInt(list, alSizeOff);
        if (sz <= 0) return 0;
        int cap = Math.min(sz, data.length);
        int write = 0;
        int removed = 0;
        for (int read = 0; read < cap; read++) {
            Object elem = boot_DirectMemory.directGetReference(data, (long) OBJ_ARRAY_BASE + (long) read * (long) OBJ_ARRAY_SCALE);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
                if (extraTarget == null && isForeignBodyCandidate(elem)) {
                    captureDiscoveredBody(elem, null);
                }
                removed++;
            } else {
                if (write != read) {
                    boot_DirectMemory.directPutReference(data, (long) OBJ_ARRAY_BASE + (long) write * (long) OBJ_ARRAY_SCALE, elem);
                }
                write++;
            }
        }
        if (removed > 0) {
            for (int i = write; i < cap; i++) {
                boot_DirectMemory.directPutReference(data, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE, null);
            }
            boot_DirectMemory.directPutObjInt(list, alSizeOff, write);
        }
        return removed;
    }

    private static final int unlinkCowListUnsafe(CopyOnWriteArrayList<?> list, Entity extraTarget) {
        if (cowArrayOff < 0L) return 0;
        Object arrObj = boot_DirectMemory.directGetReferenceVolatile(list, cowArrayOff);
        if (!(arrObj instanceof Object[])) return 0;
        Object[] arr = (Object[]) arrObj;
        if (arr.length == 0) return 0;
        int removed = 0;
        for (int i = 0; i < arr.length; i++) {
            Object elem = boot_DirectMemory.directGetReference(arr, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
            if (elem != null && matchesAny(elem, extraTarget)) {
                removed++;
            }
        }
        if (removed == 0) return 0;
        Object[] next = new Object[arr.length - removed];
        int write = 0;
        for (int i = 0; i < arr.length; i++) {
            Object elem = boot_DirectMemory.directGetReference(arr, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
                if (extraTarget == null && isForeignBodyCandidate(elem)) {
                    captureDiscoveredBody(elem, null);
                }
            } else if (write < next.length) {
                next[write++] = elem;
            }
        }
        if (write < next.length) {
            next = Arrays.copyOf(next, write);
        }
        boot_DirectMemory.directPutReferenceVolatile(list, cowArrayOff, next);
        return removed;
    }

    private static final int unlinkLinkedListUnsafe(LinkedList<?> list, Entity extraTarget) {
        if (llFirstOff < 0L || llLastOff < 0L || llSizeOff < 0L || llNodeItemOff < 0L || llNodeNextOff < 0L || llNodePrevOff < 0L) return 0;
        Object cur = boot_DirectMemory.directGetReference(list, llFirstOff);
        int removed = 0;
        int guard = 0;
        while (cur != null && guard++ < MAX_MAP) {
            Object next = boot_DirectMemory.directGetReference(cur, llNodeNextOff);
            Object item = boot_DirectMemory.directGetReference(cur, llNodeItemOff);
            if (item != null && matchesAny(item, extraTarget)) {
                scrubWrapperInPlace(item);
                Object prev = boot_DirectMemory.directGetReference(cur, llNodePrevOff);
                if (prev == null) {
                    boot_DirectMemory.directPutReference(list, llFirstOff, next);
                } else {
                    boot_DirectMemory.directPutReference(prev, llNodeNextOff, next);
                }
                if (next == null) {
                    boot_DirectMemory.directPutReference(list, llLastOff, prev);
                } else {
                    boot_DirectMemory.directPutReference(next, llNodePrevOff, prev);
                }
                boot_DirectMemory.directPutReference(cur, llNodePrevOff, null);
                boot_DirectMemory.directPutReference(cur, llNodeNextOff, null);
                boot_DirectMemory.directPutReference(cur, llNodeItemOff, null);
                removed++;
            }
            cur = next;
        }
        if (removed > 0) {
            int sz = boot_DirectMemory.directGetObjInt(list, llSizeOff);
            boot_DirectMemory.directPutObjInt(list, llSizeOff, Math.max(0, sz - removed));
        }
        return removed;
    }

    private static final int unlinkArrayDequeUnsafe(ArrayDeque<?> deque, Entity extraTarget) {
        if (adElemsOff < 0L || adHeadOff < 0L || adTailOff < 0L) return 0;
        Object elemsObj = boot_DirectMemory.directGetReference(deque, adElemsOff);
        if (!(elemsObj instanceof Object[])) return 0;
        Object[] elems = (Object[]) elemsObj;
        int cap = elems.length;
        if (cap == 0) return 0;
        int head = boot_DirectMemory.directGetObjInt(deque, adHeadOff);
        int tail = boot_DirectMemory.directGetObjInt(deque, adTailOff);
        if (head == tail || head < 0 || head >= cap || tail < 0 || tail >= cap) return 0;
        boolean anyHit = false;
        int idx = head;
        int steps = 0;
        while (idx != tail && steps++ < cap) {
            Object elem = boot_DirectMemory.directGetReference(elems, (long) OBJ_ARRAY_BASE + (long) idx * (long) OBJ_ARRAY_SCALE);
            if (elem != null && matchesAny(elem, extraTarget)) {
                anyHit = true;
                break;
            }
            idx = idx + 1 < cap ? idx + 1 : 0;
        }
        if (!anyHit) return 0;
        List<Object> survivors = new ArrayList<>();
        int removed = 0;
        idx = head;
        steps = 0;
        while (idx != tail && steps++ < cap) {
            long off = (long) OBJ_ARRAY_BASE + (long) idx * (long) OBJ_ARRAY_SCALE;
            Object elem = boot_DirectMemory.directGetReference(elems, off);
            boot_DirectMemory.directPutReference(elems, off, null);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
                removed++;
            } else if (elem != null) {
                survivors.add(elem);
            }
            idx = idx + 1 < cap ? idx + 1 : 0;
        }
        for (int i = 0; i < survivors.size(); i++) {
            boot_DirectMemory.directPutReference(elems, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE, survivors.get(i));
        }
        boot_DirectMemory.directPutObjInt(deque, adHeadOff, 0);
        boot_DirectMemory.directPutObjInt(deque, adTailOff, survivors.size() < cap ? survivors.size() : 0);
        return removed;
    }

    /** Background read-only full-strength traversal: never mutates containers on the background thread. */
    private static final int scanObjectReadOnly(Object obj, int depth, Set<Object> visited, Set<Object> queuedContainers, boolean clientSlot, int[] yieldBox) {
        if (obj == null || !visited.add(obj)) return 0;
        if ((++yieldBox[0] & 0xFFF) == 0) {
            if (!hasActiveTargets()) return 0;
            Thread.yield();
        }
        int kind = containerKindOf(obj);
        if (kind != 0) {
            return scanRecognizedContainerReadOnly(obj, kind, depth, visited, queuedContainers, clientSlot, yieldBox);
        }
        int hits = 0;
        if (obj instanceof Object[]) {
            Object[] array = (Object[]) obj;
            int cap = Math.min(array.length, MAX_MAP);
            for (int index = 0; index < cap; index++) {
                long offset = (long) OBJ_ARRAY_BASE + (long) index * (long) OBJ_ARRAY_SCALE;
                Object elem = boot_DirectMemory.directGetReference(array, offset);
                if (elem == null) continue;
                if (matches(elem)) {
                    enqueueCommit(clientSlot, new Object[] {Integer.valueOf(HIT_FIELD), array, Long.valueOf(offset), elem});
                    hits++;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
            return hits;
        }
        Class<?> cls = obj.getClass();
        boolean isMapEntry = obj instanceof Map.Entry || resolveCustomEntryLayout(cls) != null;
        long[] offsets = containerRefOffsets(cls);
        for (int index = 0; index < offsets.length; index++) {
            long offset = offsets[index];
            Object child = boot_DirectMemory.directGetReference(obj, offset);
            if (child == null) continue;
            if (matches(child)) {
                if (!isMapEntry) {
                    enqueueCommit(clientSlot, new Object[] {Integer.valueOf(HIT_FIELD), obj, Long.valueOf(offset), child});
                    hits++;
                }
            } else if (depth > 0 && (isContainerInternal(child) || !skipClass(child.getClass()))) {
                int nextDepth = (child.getClass() == cls) ? depth : depth - 1;
                hits += scanObjectReadOnly(child, nextDepth, visited, queuedContainers, clientSlot, yieldBox);
            }
        }
        return hits;
    }

    private static final int scanRecognizedContainerReadOnly(Object container, int kind, int depth, Set<Object> visited, Set<Object> queuedContainers, boolean clientSlot, int[] yieldBox) {
        ensureContainerOffsets();
        int hits = 0;
        boolean directMatched = false;
        if (kind == HIT_CONCURRENT_MAP && chmTableOff >= 0L && chmNodeKeyOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReferenceVolatile(container, chmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object head = boot_DirectMemory.directGetReferenceVolatile(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                if (head == null) continue;
                Object cur;
                if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                    cur = chmTreeBinFirstOff >= 0L ? boot_DirectMemory.directGetReferenceVolatile(head, chmTreeBinFirstOff) : null;
                } else {
                    if (chmNodeHashOff >= 0L && boot_DirectMemory.directGetObjInt(head, chmNodeHashOff) < 0) continue;
                    cur = head;
                }
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = boot_DirectMemory.directGetReference(cur, chmNodeKeyOff);
                    Object val = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeNextOff);
                }
            }
        } else if (kind == HIT_HASH_MAP && hmTableOff >= 0L && hmNodeKeyOff >= 0L && hmNodeValOff >= 0L && hmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReference(container, hmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = boot_DirectMemory.directGetReference(cur, hmNodeKeyOff);
                    Object val = boot_DirectMemory.directGetReference(cur, hmNodeValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = boot_DirectMemory.directGetReference(cur, hmNodeNextOff);
                }
            }
        } else if (kind == HIT_WEAK_MAP && whmTableOff >= 0L && whmEntryValOff >= 0L && whmEntryNextOff >= 0L && refReferentOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReference(container, whmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = boot_DirectMemory.directGetReference(cur, refReferentOff);
                    Object val = boot_DirectMemory.directGetReference(cur, whmEntryValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = boot_DirectMemory.directGetReference(cur, whmEntryNextOff);
                }
            }
        } else if (kind == HIT_IDENTITY_MAP && ihmTableOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReference(container, ihmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP * 2);
            for (int i = 0; i + 1 < cap; i += 2) {
                Object k = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (k == null) continue;
                Object v = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE);
                if (matches(k) || matches(v)) {
                    directMatched = true;
                } else if (depth > 0 && v != null && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                    hits += scanObjectReadOnly(v, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_ARRAY_LIST && alDataOff >= 0L && alSizeOff >= 0L) {
            Object dataObj = boot_DirectMemory.directGetReference(container, alDataOff);
            if (!(dataObj instanceof Object[])) return 0;
            Object[] data = (Object[]) dataObj;
            int sz = boot_DirectMemory.directGetObjInt(container, alSizeOff);
            int cap = Math.min(Math.min(Math.max(sz, 0), data.length), MAX_MAP);
            for (int i = 0; i < cap; i++) {
                Object elem = boot_DirectMemory.directGetReference(data, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem == null) continue;
                if (matches(elem)) {
                    directMatched = true;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_COW_LIST && cowArrayOff >= 0L) {
            Object arrObj = boot_DirectMemory.directGetReferenceVolatile(container, cowArrayOff);
            if (!(arrObj instanceof Object[])) return 0;
            Object[] arr = (Object[]) arrObj;
            int cap = Math.min(arr.length, MAX_MAP);
            for (int i = 0; i < cap; i++) {
                Object elem = boot_DirectMemory.directGetReference(arr, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem == null) continue;
                if (matches(elem)) {
                    directMatched = true;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_LINKED_LIST && llFirstOff >= 0L && llNodeItemOff >= 0L && llNodeNextOff >= 0L) {
            Object cur = boot_DirectMemory.directGetReference(container, llFirstOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_MAP) {
                Object item = boot_DirectMemory.directGetReference(cur, llNodeItemOff);
                if (item != null) {
                    if (matches(item)) {
                        directMatched = true;
                    } else if (depth > 0 && (isContainerInternal(item) || !skipClass(item.getClass()))) {
                        hits += scanObjectReadOnly(item, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                }
                cur = boot_DirectMemory.directGetReference(cur, llNodeNextOff);
            }
        } else if (kind == HIT_ARRAY_DEQUE && adElemsOff >= 0L && adHeadOff >= 0L && adTailOff >= 0L) {
            Object elemsObj = boot_DirectMemory.directGetReference(container, adElemsOff);
            if (!(elemsObj instanceof Object[])) return 0;
            Object[] elems = (Object[]) elemsObj;
            int cap = elems.length;
            int head = boot_DirectMemory.directGetObjInt(container, adHeadOff);
            int tail = boot_DirectMemory.directGetObjInt(container, adTailOff);
            if (cap > 0 && head >= 0 && head < cap && tail >= 0 && tail < cap) {
                int idx = head;
                int steps = 0;
                int limit = Math.min(cap, MAX_MAP);
                while (idx != tail && steps++ < limit) {
                    Object elem = boot_DirectMemory.directGetReference(elems, (long) OBJ_ARRAY_BASE + (long) idx * (long) OBJ_ARRAY_SCALE);
                    if (elem != null) {
                        if (matches(elem)) {
                            directMatched = true;
                        } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                            hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                        }
                    }
                    idx = idx + 1 < cap ? idx + 1 : 0;
                }
            }
        } else if (kind == HIT_CUSTOM_MAP) {
            CustomMapLayout layout = resolveCustomMapLayout(container.getClass());
            if (layout == null || layout.tableOff < 0L) return 0;
            Object tableObj = boot_DirectMemory.directGetReference(container, layout.tableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int len = table.length;
            Object tomb = layout.tombstone;
            boolean entryMode = false;
            int probeCap = Math.min(len, 64);
            for (int i = 0; i < probeCap; i++) {
                Object elem = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem != null && elem != tomb) {
                    entryMode = (elem instanceof Map.Entry) || (resolveCustomEntryLayout(elem.getClass()) != null);
                    break;
                }
            }
            if (entryMode) {
                int cap = Math.min(len, MAX_MAP);
                for (int b = 0; b < cap; b++) {
                    Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                    int guard = 0;
                    while (cur != null && cur != tomb && guard++ < MAX_CHAIN) {
                        CustomEntryLayout el = resolveCustomEntryLayout(cur.getClass());
                        if (el == null) break;
                        Object k = boot_DirectMemory.directGetReference(cur, el.keyOff);
                        Object v = boot_DirectMemory.directGetReference(cur, el.valOff);
                        if ((k != null && k != tomb && matches(k)) || (v != null && v != tomb && matches(v))) {
                            directMatched = true;
                        } else if (depth > 0 && v != null && v != tomb && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                            hits += scanObjectReadOnly(v, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                        }
                        cur = el.nextOff >= 0L ? boot_DirectMemory.directGetReference(cur, el.nextOff) : null;
                    }
                }
            } else if ((len & 1) == 0) {
                int cap = Math.min(len, MAX_MAP * 2);
                for (int i = 0; i + 1 < cap; i += 2) {
                    Object k = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                    Object v = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE);
                    boolean kValid = k != null && k != tomb;
                    boolean vValid = v != null && v != tomb;
                    if (!kValid && !vValid) continue;
                    if ((kValid && matches(k)) || (vValid && matches(v))) {
                        directMatched = true;
                    } else if (depth > 0 && vValid && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                        hits += scanObjectReadOnly(v, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                }
            }
        }
        if (directMatched && queuedContainers.add(container)) {
            enqueueCommit(clientSlot, new Object[] {Integer.valueOf(kind), container});
            hits++;
        }
        return hits;
    }

    /** Synchronous mod-prefix pure-Unsafe scrubber used right on kill (structural unlinking, zero .iterator()). */
    private static final int scrubSlotSync(Slot slot, Set<Object> visited, boolean clientSide) {
        Object value = boot_DirectMemory.directGetReference(slot.base, slot.offset);
        if (value == null) {
            return 0;
        }
        boolean protectTumbling = isClientOwnerName(slot.owner);
        Boolean prevSkip = SKIP_TUMBLING_CLIENT_UUIDS.get();
        if (protectTumbling) {
            SKIP_TUMBLING_CLIENT_UUIDS.set(Boolean.TRUE);
        }
        int removed;
        try {
            if (matches(value)) {
                scrubWrapperInPlace(value);
                boot_DirectMemory.directPutReference(slot.base, slot.offset, null);
                removed = 1;
            } else if (isContainerInternal(value) || !skipClass(value.getClass())) {
                removed = scrubObjectUnsafe(value, SYNC_SCRUB_DEPTH, visited, new int[] {0});
            } else {
                removed = 0;
            }
        } finally {
            if (protectTumbling) {
                if (prevSkip == null) {
                    SKIP_TUMBLING_CLIENT_UUIDS.remove();
                } else {
                    SKIP_TUMBLING_CLIENT_UUIDS.set(prevSkip);
                }
            }
        }
        if (removed > 0) {
            recordHotSlot(slot, clientSide || isClientOwnerName(slot.owner));
            if (slot.ownerClass != null && !isClientOwnerName(slot.owner)) {
                recordDiscoveredBodyClass(slot.ownerClass);
            }
        }
        return removed;
    }

    private static final int scrubObjectUnsafe(Object obj, int depth, Set<Object> visited, int[] budget) {
        if (obj == null || budget[0] >= SYNC_SCRUB_BUDGET || !visited.add(obj)) {
            return 0;
        }
        budget[0]++;
        int kind = containerKindOf(obj);
        if (kind != 0) {
            int removed = unlinkRecognizedContainer(obj, kind, null);
            if (depth > 0) {
                removed += scrubNestedInContainerUnsafe(obj, kind, depth - 1, visited, budget);
            }
            return removed;
        }
        int removed = 0;
        if (obj instanceof Object[]) {
            Object[] array = (Object[]) obj;
            int cap = Math.min(array.length, MAX_NESTED_CAP);
            for (int index = 0; index < cap && budget[0] < SYNC_SCRUB_BUDGET; index++) {
                long offset = (long) OBJ_ARRAY_BASE + (long) index * (long) OBJ_ARRAY_SCALE;
                Object elem = boot_DirectMemory.directGetReference(array, offset);
                if (elem == null) {
                    continue;
                }
                if (matches(elem)) {
                    scrubWrapperInPlace(elem);
                    boot_DirectMemory.directPutReference(array, offset, null);
                    removed++;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth - 1, visited, budget);
                }
            }
            return removed;
        }
        Class<?> cls = obj.getClass();
        boolean isMapEntry = obj instanceof Map.Entry || resolveCustomEntryLayout(cls) != null;
        long[] offsets = containerRefOffsets(cls);
        for (int index = 0; index < offsets.length && budget[0] < SYNC_SCRUB_BUDGET; index++) {
            long offset = offsets[index];
            Object child = boot_DirectMemory.directGetReference(obj, offset);
            if (child == null) {
                continue;
            }
            if (matches(child)) {
                if (!isMapEntry) {
                    scrubWrapperInPlace(child);
                    boot_DirectMemory.directPutReference(obj, offset, null);
                    removed++;
                }
            } else if (depth > 0 && (isContainerInternal(child) || !skipClass(child.getClass()))) {
                removed += scrubObjectUnsafe(child, depth - 1, visited, budget);
            }
        }
        return removed;
    }

    private static final int scrubNestedInContainerUnsafe(Object container, int kind, int depth, Set<Object> visited, int[] budget) {
        ensureContainerOffsets();
        int removed = 0;
        if (kind == HIT_CONCURRENT_MAP && chmTableOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReferenceVolatile(container, chmTableOff);
            if (!(tableObj instanceof Object[])) {
                return 0;
            }
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_NESTED_CAP);
            for (int b = 0; b < cap && budget[0] < SYNC_SCRUB_BUDGET; b++) {
                Object head = boot_DirectMemory.directGetReferenceVolatile(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                if (head == null) {
                    continue;
                }
                Object cur;
                if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                    cur = chmTreeBinFirstOff >= 0L ? boot_DirectMemory.directGetReferenceVolatile(head, chmTreeBinFirstOff) : null;
                } else {
                    if (chmNodeHashOff >= 0L && boot_DirectMemory.directGetObjInt(head, chmNodeHashOff) < 0) {
                        continue;
                    }
                    cur = head;
                }
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN && budget[0] < SYNC_SCRUB_BUDGET) {
                    Object val = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeValOff);
                    if (val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        removed += scrubObjectUnsafe(val, depth, visited, budget);
                    }
                    cur = boot_DirectMemory.directGetReferenceVolatile(cur, chmNodeNextOff);
                }
            }
        } else if (kind == HIT_HASH_MAP && hmTableOff >= 0L && hmNodeValOff >= 0L && hmNodeNextOff >= 0L) {
            Object tableObj = boot_DirectMemory.directGetReference(container, hmTableOff);
            if (!(tableObj instanceof Object[])) {
                return 0;
            }
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_NESTED_CAP);
            for (int b = 0; b < cap && budget[0] < SYNC_SCRUB_BUDGET; b++) {
                Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN && budget[0] < SYNC_SCRUB_BUDGET) {
                    Object val = boot_DirectMemory.directGetReference(cur, hmNodeValOff);
                    if (val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        removed += scrubObjectUnsafe(val, depth, visited, budget);
                    }
                    cur = boot_DirectMemory.directGetReference(cur, hmNodeNextOff);
                }
            }
        } else if (kind == HIT_ARRAY_LIST && alDataOff >= 0L && alSizeOff >= 0L) {
            Object dataObj = boot_DirectMemory.directGetReference(container, alDataOff);
            if (!(dataObj instanceof Object[])) {
                return 0;
            }
            Object[] data = (Object[]) dataObj;
            int sz = Math.min(Math.max(boot_DirectMemory.directGetObjInt(container, alSizeOff), 0), data.length);
            int cap = Math.min(sz, MAX_NESTED_CAP);
            for (int i = 0; i < cap && budget[0] < SYNC_SCRUB_BUDGET; i++) {
                Object elem = boot_DirectMemory.directGetReference(data, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem != null && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth, visited, budget);
                }
            }
        } else if (kind == HIT_COW_LIST && cowArrayOff >= 0L) {
            Object arrObj = boot_DirectMemory.directGetReferenceVolatile(container, cowArrayOff);
            if (!(arrObj instanceof Object[])) {
                return 0;
            }
            Object[] arr = (Object[]) arrObj;
            int cap = Math.min(arr.length, MAX_NESTED_CAP);
            for (int i = 0; i < cap && budget[0] < SYNC_SCRUB_BUDGET; i++) {
                Object elem = boot_DirectMemory.directGetReference(arr, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem != null && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth, visited, budget);
                }
            }
        } else if (kind == HIT_LINKED_LIST && llFirstOff >= 0L && llNodeItemOff >= 0L && llNodeNextOff >= 0L) {
            Object cur = boot_DirectMemory.directGetReference(container, llFirstOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_NESTED_CAP && budget[0] < SYNC_SCRUB_BUDGET) {
                Object item = boot_DirectMemory.directGetReference(cur, llNodeItemOff);
                if (item != null && (isContainerInternal(item) || !skipClass(item.getClass()))) {
                    removed += scrubObjectUnsafe(item, depth, visited, budget);
                }
                cur = boot_DirectMemory.directGetReference(cur, llNodeNextOff);
            }
        } else if (kind == HIT_CUSTOM_MAP) {
            CustomMapLayout layout = resolveCustomMapLayout(container.getClass());
            if (layout == null || layout.tableOff < 0L) return 0;
            Object tableObj = boot_DirectMemory.directGetReference(container, layout.tableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int len = table.length;
            Object tomb = layout.tombstone;
            boolean entryMode = false;
            int probeCap = Math.min(len, 64);
            for (int i = 0; i < probeCap; i++) {
                Object elem = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) i * (long) OBJ_ARRAY_SCALE);
                if (elem != null && elem != tomb) {
                    entryMode = (elem instanceof Map.Entry) || (resolveCustomEntryLayout(elem.getClass()) != null);
                    break;
                }
            }
            if (entryMode) {
                int cap = Math.min(len, MAX_NESTED_CAP);
                for (int b = 0; b < cap && budget[0] < SYNC_SCRUB_BUDGET; b++) {
                    Object cur = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) b * (long) OBJ_ARRAY_SCALE);
                    int guard = 0;
                    while (cur != null && cur != tomb && guard++ < MAX_CHAIN && budget[0] < SYNC_SCRUB_BUDGET) {
                        CustomEntryLayout el = resolveCustomEntryLayout(cur.getClass());
                        if (el == null) break;
                        Object v = boot_DirectMemory.directGetReference(cur, el.valOff);
                        if (v != null && v != tomb && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                            removed += scrubObjectUnsafe(v, depth, visited, budget);
                        }
                        cur = el.nextOff >= 0L ? boot_DirectMemory.directGetReference(cur, el.nextOff) : null;
                    }
                }
            } else if ((len & 1) == 0) {
                int cap = Math.min(len, MAX_NESTED_CAP * 2);
                for (int i = 0; i + 1 < cap && budget[0] < SYNC_SCRUB_BUDGET; i += 2) {
                    Object v = boot_DirectMemory.directGetReference(table, (long) OBJ_ARRAY_BASE + (long) (i + 1) * (long) OBJ_ARRAY_SCALE);
                    if (v != null && v != tomb && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                        removed += scrubObjectUnsafe(v, depth, visited, budget);
                    }
                }
            }
        }
        return removed;
    }

    private static final long[] containerRefOffsets(Class<?> cls) {
        return CONTAINER_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>() {
            @Override
            public final long[] apply(Class<?> key) {
                List<Long> offsets = new ArrayList<>(12);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
                    for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || isPureLeafType(field.getType())) continue;
                        try {
                            offsets.add(boot_DirectMemory.directObjectFieldOffset(field));
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2856", ignored); 
                        }
                        if (offsets.size() >= 64) break;
                    }
                    if (offsets.size() >= 64) break;
                }
                long[] array = new long[offsets.size()];
                for (int i = 0; i < array.length; i++) array[i] = offsets.get(i);
                return array;
            }
        });
    }

    private static final boolean isActivelyTumblingClientUuid(UUID id) {
        if (id == null || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            return false;
        }
        if (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.contains(id)) {
            return false;
        }
        Long started = AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(id);
        return started != null && (System.currentTimeMillis() - started.longValue()) < 3000L;
    }

    private static final boolean matchesUuid(UUID id) {
        if (id == null) {
            return false;
        }
        if (Boolean.TRUE.equals(SKIP_TUMBLING_CLIENT_UUIDS.get()) && isActivelyTumblingClientUuid(id)) {
            return false;
        }
        return TARGET_UUIDS.contains(id) || HOT_UUIDS.contains(id);
    }

    private static final boolean matchesEntityRef(Entity entity) {
        Entity[] snap = targetEntitySnapshot;
        for (int i = 0; i < snap.length; i++) {
            if (snap[i] == entity) return true;
        }
        return matchesUuid(safeUuid(entity));
    }

    private static final boolean matches(Object candidate) {
        if (candidate == null) return false;
        Object[] objs = targetObjectSnapshot;
        for (int i = 0; i < objs.length; i++) {
            if (objs[i] == candidate) return true;
        }
        if (candidate instanceof UUID) {
            return matchesUuid((UUID) candidate);
        }
        if (candidate instanceof Entity) {
            return matchesEntityRef((Entity) candidate);
        }
        if (candidate instanceof java.lang.ref.Reference<?>) {
            Object ref = ((java.lang.ref.Reference<?>) candidate).get();
            if (ref instanceof Entity && matchesEntityRef((Entity) ref)) return true;
            if (ref instanceof UUID && matchesUuid((UUID) ref)) return true;
            return false;
        }
        // 1-level wrapper check across ALL mods (field-type pruned with zero loss).
        Class<?> cls = candidate.getClass();
        if (cls.isArray() || cls.isPrimitive() || skipClass(cls)
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>
                || candidate instanceof String || candidate instanceof Number || candidate instanceof Boolean) {
            return false;
        }
        long[] offsets = wrapperRefOffsets(cls);
        if (offsets.length == 0) return false;
        for (int i = 0; i < offsets.length; i++) {
            Object fieldVal = boot_DirectMemory.directGetReference(candidate, offsets[i]);
            if (fieldVal == null) continue;
            if (fieldVal instanceof UUID && matchesUuid((UUID) fieldVal)) return true;
            if (fieldVal instanceof Entity && matchesEntityRef((Entity) fieldVal)) return true;
            if (fieldVal instanceof java.lang.ref.Reference<?>) {
                Object ref = ((java.lang.ref.Reference<?>) fieldVal).get();
                if (ref instanceof Entity && matchesEntityRef((Entity) ref)) return true;
                if (ref instanceof UUID && matchesUuid((UUID) ref)) return true;
            }
        }
        return false;
    }

    private static final void scrubWrapperInPlace(Object candidate) {
        if (candidate == null || candidate instanceof UUID || candidate instanceof Entity
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>) return;
        if (candidate instanceof java.lang.ref.Reference<?>) {
            java.lang.ref.Reference<?> refObj = (java.lang.ref.Reference<?>) candidate;
            Object ref = refObj.get();
            if ((ref instanceof Entity && matchesEntityRef((Entity) ref))
                    || (ref instanceof UUID && matchesUuid((UUID) ref))) {
                refObj.clear();
            }
            return;
        }
        Class<?> cls = candidate.getClass();
        if (cls.isArray() || cls.isPrimitive() || skipClass(cls)) return;
        long[] offsets = wrapperRefOffsets(cls);
        for (int i = 0; i < offsets.length; i++) {
            long offset = offsets[i];
            Object fieldVal = boot_DirectMemory.directGetReference(candidate, offset);
            if (fieldVal instanceof Entity && matchesEntityRef((Entity) fieldVal)) {
                boot_DirectMemory.directPutReference(candidate, offset, null);
            } else if (fieldVal instanceof java.lang.ref.Reference<?>) {
                java.lang.ref.Reference<?> refObj = (java.lang.ref.Reference<?>) fieldVal;
                Object ref = refObj.get();
                if ((ref instanceof Entity && matchesEntityRef((Entity) ref))
                        || (ref instanceof UUID && matchesUuid((UUID) ref))) {
                    refObj.clear();
                    boot_DirectMemory.directPutReference(candidate, offset, null);
                }
            }
        }
    }

    private static final long[] wrapperRefOffsets(Class<?> cls) {
        return WRAPPER_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>() {
            @Override
            public final long[] apply(Class<?> key) {
                List<Long> offsets = new ArrayList<>(8);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
                    for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || !canHoldEntityOrUuid(field.getType())) continue;
                        try {
                            offsets.add(boot_DirectMemory.directObjectFieldOffset(field));
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2950", ignored); 
                        }
                        if (offsets.size() >= 32) break;
                    }
                    if (offsets.size() >= 32) break;
                }
                long[] array = new long[offsets.size()];
                for (int index = 0; index < array.length; index++) array[index] = offsets.get(index);
                return array;
            }
        });
    }

    private static final UUID safeUuid(Entity entity)
    {
        try
        {
            UUID uuid = entity.getUUID();
            if (uuid != null) return uuid;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2969", ignored); 
        }
        try
        {
            return AvatarAbsoluteKillClass.transcenIdentity(entity);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:2975", ignored); 
            return null;
        }
    }

    private static final boolean isTldSegment(String seg) {
        return "com".equals(seg) || "net".equals(seg) || "org".equals(seg)
                || "io".equals(seg) || "me".equals(seg) || "dev".equals(seg)
                || "cn".equals(seg) || "jp".equals(seg) || "de".equals(seg)
                || "uk".equals(seg) || "fr".equals(seg) || "ru".equals(seg)
                || "xyz".equals(seg) || "gg".equals(seg) || "top".equals(seg)
                || "app".equals(seg) || "pro".equals(seg) || "mc".equals(seg);
    }

    private static final boolean isGenericSubpackage(String seg) {
        return "entity".equals(seg) || "entities".equals(seg) || "mob".equals(seg)
                || "mobs".equals(seg) || "boss".equals(seg) || "bosses".equals(seg)
                || "content".equals(seg) || "common".equals(seg) || "client".equals(seg)
                || "server".equals(seg) || "world".equals(seg) || "event".equals(seg)
                || "events".equals(seg) || "registry".equals(seg) || "util".equals(seg)
                || "utils".equals(seg) || "api".equals(seg) || "network".equals(seg)
                || "core".equals(seg) || "coremod".equals(seg) || "mixin".equals(seg)
                || "item".equals(seg) || "items".equals(seg) || "block".equals(seg)
                || "blocks".equals(seg);
    }

    /** Returns the 2-segment mod root package (e.g. {@code com.example.}) for a foreign class. */
    private static final String modRootPrefix(Class<?> cls) {
        if (cls == null || skipClass(cls)) {
            return null;
        }
        String name = cls.getName();
        int slash = name.indexOf('/');
        if (slash > 0) {
            name = name.substring(0, slash);
        }
        int d1 = name.indexOf('.');
        if (d1 <= 0) {
            return null;
        }
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) {
            return name.substring(0, d1 + 1);
        }
        return name.substring(0, d2 + 1);
    }

    private static final String foreignPackagePrefix(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        String name = cls.getName();
        int slash = name.indexOf('/');
        if (slash > 0) {
            name = name.substring(0, slash);
        }
        if (skipClass(cls)) {
            return null;
        }
        int d1 = name.indexOf('.');
        if (d1 <= 0) {
            return null;
        }
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) {
            return name.substring(0, d1 + 1);
        }
        int d3 = name.indexOf('.', d2 + 1);
        if (d3 > 0) {
            String seg1 = name.substring(0, d1);
            String seg3 = name.substring(d2 + 1, d3);
            if (isTldSegment(seg1) && !isGenericSubpackage(seg3)) {
                return name.substring(0, d3 + 1);
            }
        }
        return name.substring(0, d2 + 1);
    }

    private static final boolean skipClass(Class<?> cls)
    {
        if (cls == null || cls.isArray() || cls.isPrimitive()) return true;
        String name = cls.getName();
        return name == null || name.contains("$$Lambda")
                || net.minecraftforge.lessiertranscen.InterceptedWhitelist.isTrustedOrOwn(cls);
    }

    // ===== merged from AvatarAbsoluteKillClass =====

    public record TranscenBar(UUID id, net.minecraft.network.chat.Component name, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay)
    {}
    private record BossSlot(long offset, boolean directBar, boolean foreignLink)
    {}
    private record BossAdapter(MethodHandle removeAll, MethodHandle setVisible, MethodHandle getPlayers)
    {}

    private static final Map<LivingEntity, List<TranscenBar>> TRANSCEN_SNAPSHOTS = new TranscenWeakIdentityMap<>();
    private static final Map<LivingEntity, Set<BossEvent>> TRANSCEN_EVENTS = new TranscenWeakIdentityMap<>();
    private static final Map<BossEvent, LivingEntity> BAR_OWNERS = new TranscenWeakIdentityMap<>();

    private static final ClassValue<BossAdapter> TRANSCEN_ADAPTERS = new ClassValue<>()
    {
        @Override
        protected final BossAdapter computeValue(Class<?> cls)
        {
            if (ServerBossEvent.class.isAssignableFrom(cls))
            {
                return new BossAdapter(null, null, null);
            }
            MethodHandles.Lookup lookup = boot_AliceHotSpot.TRUSTED_LOOKUP;
            MethodHandle removeAll = null;
            MethodHandle setVisible = null;
            MethodHandle getPlayers = null;
            try
            { removeAll = lookup.findVirtual(cls, "removeAllPlayers", MethodType.methodType(void.class)); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3068", ignored); }
            try
            { setVisible = lookup.findVirtual(cls, "setVisible", MethodType.methodType(void.class, boolean.class)); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3071", ignored); }
            try
            { getPlayers = lookup.findVirtual(cls, "getPlayers", MethodType.methodType(Collection.class)); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3074", ignored); }
            return new BossAdapter(removeAll, setVisible, getPlayers);
        }
    };

    private static final ClassValue<BossSlot[]> TRANSCEN_SLOTS = new ClassValue<>()
    {
        @Override
        protected final BossSlot[] computeValue(Class<?> cls)
        {
            List<BossSlot> out = new ArrayList<>();
            for (Class<?> type = cls; type != null && type != Object.class; type = type.getSuperclass())
            {
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(type))
                {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> fieldType = field.getType();
                    boolean direct = BossEvent.class.isAssignableFrom(fieldType);
                    boolean col = Map.class.isAssignableFrom(fieldType) || Collection.class.isAssignableFrom(fieldType);
                    boolean linked = net.minecraftforge.lessiertranscen.AllReturnClass.transcenForeign(fieldType.getName().replace('.', '/'));
                    if (!direct && !col && !linked) continue;
                    try
                    {
                        out.add(new BossSlot(boot_DirectMemory.directObjectFieldOffset(field), direct, linked));
                    } catch (Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3099", ignored); }
                }
            }
            return out.toArray(new BossSlot[0]);
        }
    };
private static final Set<BossEvent> transcenFind(LivingEntity target)
{
        Set<BossEvent> result = Collections.newSetFromMap(new IdentityHashMap<>());
        transcenCollect(target, result, Collections.newSetFromMap(new IdentityHashMap<>()), 1);
        return result;
    }

    private static final void transcenCollect(Object owner, Set<BossEvent> result, Set<Object> seen, int depth)
    {
        if (owner == null || !seen.add(owner)) return;
        for (BossSlot slot : TRANSCEN_SLOTS.get(owner.getClass()))
        {
            Object value = boot_DirectMemory.directGetReference(owner, slot.offset);
            if (value == null) continue;
            if (value instanceof BossEvent) result.add((BossEvent) value);
            else if (value instanceof Map<?, ?>)
            {
                for (Object item : ((Map<?, ?>) value).values()) if (item instanceof BossEvent) result.add((BossEvent) item);
            } else if (value instanceof Collection<?>)
            {
                for (Object item : (Collection<?>) value) if (item instanceof BossEvent) result.add((BossEvent) item);
            } else if (depth > 0 && slot.foreignLink && !(value instanceof net.minecraft.world.entity.Entity))
            {
                transcenCollect(value, result, seen, depth - 1);
            }
        }
    }

    private static final Collection<ServerPlayer> transcenViewers(BossEvent bar)
    {
        if (bar instanceof ServerBossEvent) return ((ServerBossEvent) bar).getPlayers();
        MethodHandle methodHandle = TRANSCEN_ADAPTERS.get(bar.getClass()).getPlayers;
        if (methodHandle != null)
        {
            try
            {
                Object result = methodHandle.invoke(bar);
                if (result instanceof Collection<?>)
                {
                    Collection<?> col = (Collection<?>) result;
                    List<ServerPlayer> players = new ArrayList<ServerPlayer>(col.size());
                    for (Object item : col) if (item instanceof ServerPlayer) players.add((ServerPlayer) item);
                    return players;
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3150", ignored); }
        }
        return List.of();
    }

    private static final void transcenHide(BossEvent bar)
    {
        try
        { bar.setProgress(0F); } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3159", ignored); }
        if (bar instanceof ServerBossEvent)
        {
            ServerBossEvent serverBar = (ServerBossEvent) bar;
            serverBar.removeAllPlayers();
            serverBar.setVisible(false);
            return;
        }
        BossAdapter adapter = TRANSCEN_ADAPTERS.get(bar.getClass());
        if (adapter.removeAll != null)
        {
            try
            { adapter.removeAll.invoke(bar); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3172", ignored); }
        }
        if (adapter.setVisible != null)
        {
            try
            { adapter.setVisible.invoke(bar, false); } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3178", ignored); }
        }
    }

    private static final void transcenRetire(LivingEntity target)
    {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel)) return;
        net.minecraft.server.level.ServerLevel world = (net.minecraft.server.level.ServerLevel) target.level();
        transcenBossRemember(target);
        Set<UUID> ids = new HashSet<UUID>();
        ids.add(target.getUUID());
        for (TranscenBar view : TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of())) ids.add(view.id());
        Set<ServerPlayer> viewers = Collections.newSetFromMap(new IdentityHashMap<>());
        viewers.addAll(world.players());
        for (BossEvent bar : TRANSCEN_EVENTS.getOrDefault(target, Set.of()))
        {
            ids.add(bar.getId());
            viewers.addAll(transcenViewers(bar));
            transcenHide(bar);
        }
        for (UUID id : ids)
        {
            ClientboundBossEventPacket packet = ClientboundBossEventPacket.createRemovePacket(id);
            for (ServerPlayer viewer : viewers) viewer.connection.send(packet);
        }
    }

    static final void transcenBossRemember(LivingEntity target)
    {
        Set<BossEvent> bars = transcenFind(target);
        if (bars.isEmpty()) return;
        Set<BossEvent> retained = TRANSCEN_EVENTS.computeIfAbsent(target, new java.util.function.Function<LivingEntity, Set<BossEvent>>()
        {
            @Override
            public final Set<BossEvent> apply(LivingEntity key)
            {
                return Collections.newSetFromMap(new IdentityHashMap<>());
            }
        });
        retained.addAll(bars);
        Map<UUID, TranscenBar> views = new LinkedHashMap<UUID, TranscenBar>();
        for (TranscenBar view : TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of())) views.put(view.id(), view);
        for (BossEvent bar : bars)
        {
            BAR_OWNERS.put(bar, target);
            views.put(bar.getId(), new TranscenBar(bar.getId(), bar.getName().copy(), bar.getColor(), bar.getOverlay()));
        }
        TRANSCEN_SNAPSHOTS.put(target, List.copyOf(views.values()));
    }

    static final float clampProgress(BossEvent bar, float progress)
    {
        if (bar == null || BAR_OWNERS.isEmpty()) return progress;
        LivingEntity owner = BAR_OWNERS.get(bar);
        if (owner == null || TranscenHiddenEntities.isAvatar(owner)) return progress;
        if (AvatarAbsoluteDamageClass.transcenForcedZero(owner)) return 0.0F;
        float max = owner.getMaxHealth();
        if (max > 0.0F)
        {
            float cap = net.minecraft.util.Mth.clamp(AvatarAbsoluteDamageClass.currentHealth(owner) / max, 0.0F, 1.0F);
            if (progress > cap) return cap;
        }
        return progress;
    }

    static final void transcenZero(LivingEntity target)
    {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel) || TranscenHiddenEntities.isAvatar(target) || AvatarAbsoluteDamageClass.transcenIgnored(target)) return;
        net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) target.level();
        transcenBossRemember(target);
        List<TranscenBar> views = TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of());
        net.minecraftforge.lessiertranscen.NetworkPackets.transcenZero(target, views);
        for (BossEvent bar : transcenFind(target)) send(bar, 0);
        level.getChunkSource().broadcastAndSend(target, new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(target.getId(), List.of(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID, 0F))));
    }

    static final void update(LivingEntity target)
    {
        if (target.level().isClientSide) return;
        Set<BossEvent> sent = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BossSlot slot : TRANSCEN_SLOTS.get(target.getClass()))
        {
            if (!slot.directBar) continue;
            Object slotValue = boot_DirectMemory.directGetReference(target, slot.offset);
            if (slotValue instanceof BossEvent)
            {
                BossEvent bar = (BossEvent) slotValue;
                if (sent.add(bar))
                {
                    BAR_OWNERS.put(bar, target);
                    net.minecraft.world.entity.ai.attributes.AttributeInstance max = target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
                    send(bar, AvatarAbsoluteDamageClass.currentHealth(target) / Math.max(1, max == null ? target.getMaxHealth() : (float) max.getValue()));
                }
            }
        }
    }

    static final void send(BossEvent bar, float progress)
    {
        bar.setProgress(net.minecraft.util.Mth.clamp(progress, 0, 1));
        ClientboundBossEventPacket packet = ClientboundBossEventPacket.createUpdateProgressPacket(bar);
        for (ServerPlayer player : transcenViewers(bar)) player.connection.send(packet);
    }

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final Map<Entity,UUID> TRANSCEN_OBJECTS=new TranscenWeakIdentityMap<>();
    private static final Map<Entity,UUID> TRANSCEN_IDENTITIES=new TranscenWeakIdentityMap<>();
    private static final Map<UUID,List<WeakReference<Entity>>> TRANSCEN_WITNESSES=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID,Map<UUID,Integer>> TRANSCEN_RECEIPTS=new TranscenOwnMap<>();
    private static final Set<String> TRANSCEN_FAILURES=new TranscenOwnSet<>();
    private static final ArrayDeque<String> TRANSCEN_EDGES=new ArrayDeque<>();
    private static MinecraftServer transcenServer;
    private static volatile TranscenLedger transcenLedger;
    private static volatile long activeReconcileUntilMs;
    private static int transcenLastTick=-1,transcenMaintenanceCursor;
    private static boolean transcenCommitting;
    private static final Map<Entity,UUID> TRANSCEN_PENDING=new TranscenWeakIdentityMap<>();
    private static final Set<Entity> TRANSCEN_FINISHED=Collections.newSetFromMap(new TranscenWeakIdentityMap<>());
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_FINALIZING_DEPTH = new java.util.concurrent.atomic.AtomicInteger();
    private static final ThreadLocal<Set<Object>> TRANSCEN_FINALIZING = new ThreadLocal<>() {
        @Override
        protected final Set<Object> initialValue() {
            return Collections.newSetFromMap(new IdentityHashMap<>());
        }
    };
    public static final boolean transcenFinalizing(Object value) {
        if (value == null) return false;
        if (ACTIVE_FINALIZING_DEPTH.get() > 0 && TRANSCEN_FINALIZING.get().contains(value)) return true;
        if (value instanceof Entity) {
            Entity entity = (Entity) value;
            if (transcenStopped(entity)) return true;
            net.minecraft.world.level.Level lvl = entity.level();
            return lvl != null && lvl.isClientSide && net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenHidden(entity);
        }
        if (!transcenEnabled) return false;
        UUID root = AvatarAbsoluteKillClass.transcenRetiredRoot(value);
        if (root == null) return false;
        TranscenLedger ledger = transcenLedger;
        if (ledger != null && ledger.transcenRoots.containsKey(root)) return true;
        return transcenTerminalId(root, false) != null
                || (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT && transcenTerminalId(root, true) != null);
    }
    static final TranscenFinalization transcenFinalization(Collection<Entity> entities)
    {return new TranscenFinalization(entities);}
    public static final class TranscenFinalization implements AutoCloseable {
        private final Set<Object> transcenPrevious = TRANSCEN_FINALIZING.get();
        private TranscenFinalization(Collection<Entity> entities) {
            Set<Object> values = Collections.newSetFromMap(new IdentityHashMap<>());
            values.addAll(transcenPrevious);
            for (Entity entity : entities) {
                values.add(entity);
                values.add(entity.levelCallback);
            }
            ACTIVE_FINALIZING_DEPTH.incrementAndGet();
            TRANSCEN_FINALIZING.set(values);
        }
        public final void close() {
            TRANSCEN_FINALIZING.set(transcenPrevious);
            ACTIVE_FINALIZING_DEPTH.decrementAndGet();
        }
    }
static final UUID transcenIdentity(Entity entity)
{
        UUID current=entity.getUUID();if(current==null)current=entity.uuid;
        if(current!=null)
        {TRANSCEN_IDENTITIES.putIfAbsent(entity,current);return current;}
        UUID captured=TRANSCEN_IDENTITIES.get(entity);if(captured!=null)entity.uuid=captured;return captured;
    }
    static final boolean transcenExempt(Entity value)
    {if(value!=null&&AvatarKillselfClass.transcenAllowed(value))return false;return value==null||TranscenHiddenEntities.isAvatar(value)||TranscenHiddenEntities.isAnyOwnEntity(value)||net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(value.getClass())||AvatarAbsoluteDamageClass.transcenIgnored(value);}
    private static final synchronized TranscenLedger transcenLedger(ServerLevel world) {
        if (world == null) {
            return transcenLedger;
        }
        if (transcenServer != world.getServer() || transcenLedger == null) {
            transcenServer = world.getServer();
            TRANSCEN_OBJECTS.clear();
            TRANSCEN_WITNESSES.clear();
            TRANSCEN_RECEIPTS.clear();
            transcenLedger = new TranscenLedger();
            activeReconcileUntilMs = 0L;
        }
        return transcenLedger;
    }
    private static final void bumpActiveReconcileWindow() {
        long until = System.currentTimeMillis() + 15_000L;
        if (until > activeReconcileUntilMs) {
            activeReconcileUntilMs = until;
        }
    }
    private static final void trimLedgerIfBounded(TranscenLedger data) {
        if (data.transcenRoots.size() <= 4096) {
            return;
        }
        long cutoff = System.currentTimeMillis() - 30_000L;
        for (Iterator<Map.Entry<UUID, TranscenRoot>> it = data.transcenRoots.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, TranscenRoot> entry = it.next();
            TranscenRoot root = entry.getValue();
            if (root != null && root.transcenCreated < cutoff) {
                it.remove();
                for (UUID u : root.transcenUuids) {
                    data.transcenIndex.remove(u, entry.getKey());
                }
                TRANSCEN_WITNESSES.remove(entry.getKey());
            }
        }
    }
    static final UUID transcenMark(Entity entity)
    {
        return transcenMark(entity,true);
    }
    private static final UUID transcenMarkPurge(Entity entity)
    {return transcenMark(entity,false);}
    private static final UUID transcenMark(final Entity entity,final boolean admission)
    {
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return entity==null?null:transcenIdentity(entity);
        ServerLevel world=(ServerLevel)entity.level();
        UUID identity=transcenIdentity(entity);if(identity==null)throw new IllegalStateException("Entity identity missing before terminal marking");
        TranscenLedger data=transcenLedger(world);UUID existing=TRANSCEN_OBJECTS.get(entity);if(existing!=null&&data.transcenRoots.containsKey(existing))return existing;
        trimLedgerIfBounded(data);
        UUID inherited=AvatarAbsoluteKillClass.transcenRoot(entity);if(inherited==null)inherited=AvatarAbsoluteKillClass.TRANSCEN_CONTEXT.get();
        UUID id=inherited!=null&&data.transcenRoots.containsKey(inherited)?inherited:identity;
        TranscenRoot root=data.transcenRoots.get(id);
        if (root == null) {
            TranscenRoot created = new TranscenRoot(entity, admission);
            TranscenRoot raced = data.transcenRoots.putIfAbsent(id, created);
            root = raced != null ? raced : created;
        }
        root.transcenUuids.add(identity);data.transcenIndex.put(identity,id);
        TRANSCEN_OBJECTS.put(entity,id);AvatarAbsoluteKillClass.transcenBind(entity,id);
        List<WeakReference<Entity>> witnessList = TRANSCEN_WITNESSES.get(id);
        if (witnessList == null) {
            List<WeakReference<Entity>> createdList = new java.util.concurrent.CopyOnWriteArrayList<WeakReference<Entity>>();
            List<WeakReference<Entity>> racedList = TRANSCEN_WITNESSES.putIfAbsent(id, createdList);
            witnessList = racedList != null ? racedList : createdList;
        }
        witnessList.add(new WeakReference<Entity>(entity));
        bumpActiveReconcileWindow();
        return id;
    }
    private static final void transcenSeal(Entity entity)
    {
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return;
        ServerLevel world=(ServerLevel)entity.level();
        TRANSCEN_FINISHED.add(entity);
        UUID root=transcenMark(entity);
        if(root==null)return;
        TranscenLedger ledger=transcenLedger(world);
        TranscenRoot record=ledger.transcenRoots.get(root);
        if(record==null)
        {
            TranscenRoot created=new TranscenRoot(entity,true);
            TranscenRoot raced=ledger.transcenRoots.putIfAbsent(root,created);
            record=raced!=null?raced:created;
        }
        UUID entityUuid=transcenIdentity(entity);
        boolean first=entityUuid!=null&&record.transcenSealed.add(entityUuid);
        record.transcenTerminal=true;
        bumpActiveReconcileWindow();
        if(!first&&world.getServer().getTickCount()%20!=0)return;
        NetworkPackets.transcenSeal(world,root,entityUuid!=null?entityUuid:root,entity.getId());
    }
    private static final void transcenObserve(Object value,UUID root)
    {
        if(!(value instanceof Entity))return;
        Entity entity=(Entity)value;
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel)||root==null)return;
        if(entity.getUUID()==null||transcenFinalizing(entity))return;
        // Coalesce observations; never recursively submit more tasks to the server event loop.
        TRANSCEN_PENDING.putIfAbsent(entity,root);
    }
    static final boolean transcenClosureGate(Object value)
    {
        if(net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(value)&&value instanceof Entity)
        {
            Entity banned=(Entity)value;
            if(!AvatarAbsoluteDamageClass.transcenPending(banned)&&!TranscenAnnihilation.transcenDoomed(banned))
            {
                banned.removalReason=Entity.RemovalReason.DISCARDED;
                banned.canUpdate=false;
                return true;
            }
        }
        if (value instanceof Entity) {
            net.minecraft.world.level.Level lvl = ((Entity) value).level();
            if (lvl != null && lvl.isClientSide) {
                return net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenHidden((Entity) value);
            }
        }
        return transcenRefuse(value);
    }
    static final boolean transcenStopped(Object value) {
        TranscenLedger ledger = transcenLedger;
        if (ledger == null || !(value instanceof Entity) || TRANSCEN_OBJECTS.isEmpty()) return false;
        Entity entity = (Entity) value;
        UUID id = TRANSCEN_OBJECTS.get(entity);
        if (id == null || transcenExempt(entity)) return false;
        TranscenRoot root = ledger.transcenRoots.get(id);
        return root != null && root.transcenTerminal;
    }
    private static final UUID transcenTerminalId(UUID id,boolean client)
    {
        if(id==null)return null;if(client)return net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenRoot(id);
        if(transcenLedger==null)return null;UUID root=transcenLedger.transcenIndex.getOrDefault(id,id);TranscenRoot record=transcenLedger.transcenRoots.get(root);return record!=null&&record.transcenTerminal?root:null;
    }
    static final void transcenRetain()
    {net.minecraftforge.lessiertranscen.AvatarDefense1.transcenEvent("CLOSURE_RETAINED_AFTER_VISUAL_RESET","roots="+(transcenLedger==null?0:transcenLedger.transcenRoots.size())+" pending="+TRANSCEN_PENDING.size()+"; terminal work continues without allReturn");}
    static final boolean transcenRefuse(Object value)
    {
        if(!(value instanceof Entity))return false;
        Entity entity=(Entity)value;
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return false;
        if(net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(entity)
                &&!AvatarAbsoluteDamageClass.transcenPending(entity)&&!TranscenAnnihilation.transcenDoomed(entity))
        {
            entity.removalReason=Entity.RemovalReason.DISCARDED;
            entity.canUpdate=false;
            return true;
        }
        ServerLevel world=(ServerLevel)entity.level();
        TranscenLedger data=transcenLedger(world);UUID identity=transcenIdentity(entity);UUID known=identity==null?null:data.transcenIndex.get(identity);if(known==null)known=TRANSCEN_OBJECTS.get(entity);if(known==null)known=AvatarAbsoluteKillClass.transcenRoot(entity);if(known==null)known=AvatarAbsoluteKillClass.TRANSCEN_CONTEXT.get();
        // Position and class metadata are evidence for diagnostics, never proof of identity.
        // The UUID index and captured object/task provenance identify actual descendants.
        TranscenRoot found=known==null?null:data.transcenRoots.get(known);UUID id=known;
        if(found==null)return false;
        if(!found.transcenAdmission)return false;
        if(identity==null)
        {AvatarAbsoluteKillClass.transcenBind(entity,id);entity.removalReason=Entity.RemovalReason.DISCARDED;entity.canUpdate=false;return true;}
        // A presentation lease ends permanently at the final purge boundary.
        if(!found.transcenTerminal&&TRANSCEN_OBJECTS.containsKey(entity)&&world.entityManager.visibleEntityStorage.byUuid.get(identity)==entity&&(AvatarAbsoluteDamageClass.transcenPending(entity)||TranscenAnnihilation.transcenDoomed(entity)))return false;
        AvatarAbsoluteKillClass.transcenBind(entity,id);transcenMark(entity);entity.removalReason=Entity.RemovalReason.DISCARDED;entity.canUpdate=false;
        bumpActiveReconcileWindow();
        if(!transcenCommitting)transcenObserve(entity,id);
        return true;
    }
    private static final List<Entity> transcenWitnesses()
    {
        List<Entity> all=new ArrayList<Entity>();
        for(List<WeakReference<Entity>> list:TRANSCEN_WITNESSES.values())
        {
            List<WeakReference<Entity>> stale=null;
            for(WeakReference<Entity> reference:list)
            {
                Entity entity=reference.get();
                if(entity==null)
                {if(stale==null)stale=new ArrayList<WeakReference<Entity>>();stale.add(reference);}
                else if(transcenCleanupCandidate(entity))all.add(entity);
            }
            if(stale!=null)list.removeAll(stale);
        }
        return all;
    }
    private static final boolean transcenCleanupCandidate(Entity entity)
    {if(!transcenExempt(entity))return true;if(transcenLedger==null)return false;UUID id=TRANSCEN_OBJECTS.get(entity);TranscenRoot record=id==null?null:transcenLedger.transcenRoots.get(id);return record!=null&&record.transcenTerminal&&!record.transcenAdmission;}
    static final List<Entity> transcenEntities(ServerLevel world)
    {
        Set<Entity> result=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Entity entity:world.getAllEntities())result.add(entity);
        result.addAll(world.entityManager.visibleEntityStorage.byId.values());result.addAll(world.entityManager.visibleEntityStorage.byUuid.values());
        result.addAll(world.entityTickList.active.values());result.addAll(world.entityTickList.passive.values());if(world.entityTickList.iterated!=null)result.addAll(world.entityTickList.iterated.values());
        for(EntitySection<Entity> section:new ArrayList<EntitySection<Entity>>(world.entityManager.sectionStorage.sections.values()))result.addAll(section.storage.allInstances);
        for(ChunkMap.TrackedEntity tracked:world.getChunkSource().chunkMap.entityMap.values())result.add(tracked.entity);result.addAll(world.navigatingMobs);
        for(PartEntity<?> part:world.dragonParts.values())result.add(part.getParent());return new ArrayList<>(result);
    }
    static final void transcenTick(MinecraftServer server)
    {
        if(server==null||server.getTickCount()==transcenLastTick&&server==transcenServer)return;
        ServerLevel anchor=server.overworld();
        if(anchor==null)
        {
            for(ServerLevel lvl:server.getAllLevels())
            {
                if(lvl!=null){anchor=lvl;break;}
            }
        }
        if(anchor==null)return;
        transcenLastTick=server.getTickCount();
        TranscenLedger data=transcenLedger(anchor);
        if(data==null||data.transcenRoots.isEmpty())return;
        boolean hasPending;
        synchronized (TRANSCEN_PENDING) {
            hasPending = !TRANSCEN_PENDING.isEmpty();
        }
        if (!hasPending && System.currentTimeMillis() > activeReconcileUntilMs) {
            return;
        }
        List<Map.Entry<Entity,UUID>> observed=new ArrayList<Map.Entry<Entity,UUID>>();
        if (hasPending) {
            for (Map.Entry<Entity, UUID> entry : TRANSCEN_PENDING.entrySet()) {
                if (observed.size() >= 64) break;
                if (TRANSCEN_PENDING.remove(entry.getKey(), entry.getValue())) {
                    observed.add(Map.entry(entry.getKey(), entry.getValue()));
                }
            }
        }
        Map<ServerLevel,List<Entity>> returned=new HashMap<ServerLevel,List<Entity>>();
        for(Map.Entry<Entity,UUID> entry:observed)
        {
            Entity entity=entry.getKey();
            if(entity.level() instanceof ServerLevel)
            {
                ServerLevel world=(ServerLevel)entity.level();
                if(world.getServer()==server&&data.transcenRoots.containsKey(entry.getValue()))
                {
                    AvatarAbsoluteKillClass.transcenBind(entity,entry.getValue());UUID root=transcenMark(entity);
                    if(data.transcenRoots.get(root).transcenTerminal)
                    {
                        List<Entity> worldReturned=returned.get(world);
                        if(worldReturned==null)
                        {worldReturned=new ArrayList<Entity>();returned.put(world,worldReturned);}
                        worldReturned.add(entity);
                        continue;
                    }
                    if(entity instanceof LivingEntity)
                    {LivingEntity living=(LivingEntity)entity;if(!AvatarAbsoluteDamageClass.transcenPending(living))AvatarAbsoluteDamageClass.transcenExecute(living,null);}else AvatarAbsoluteKillClass.transcenErase(entity);
                }
            }
        }
        for(Map.Entry<ServerLevel,List<Entity>> entry:returned.entrySet())AvatarAbsoluteKillClass.transcenEraseBatch(entry.getKey(),entry.getValue());
        List<Entity> witnesses=transcenWitnesses();List<Entity> retired=new ArrayList<Entity>();
        for(Entity entity:witnesses)if(TRANSCEN_FINISHED.contains(entity))retired.add(entity);
        transcenCommitting=true;
        try
        {
            if(!retired.isEmpty()&&server.getTickCount()%5==0)
            {
                int size=retired.size();List<Entity> batch=new ArrayList<Entity>();for(int index=0;index<Math.min(64,size);index++)batch.add(retired.get(Math.floorMod(transcenMaintenanceCursor+index,size)));transcenMaintenanceCursor+=64;
                for(ServerLevel world:server.getAllLevels())
                {
                    List<Entity> same=new ArrayList<Entity>();
                    for(Entity entity:batch)
                    {if(entity.level()==world&&transcenRetained(world,entity))same.add(entity);}
                    AvatarAbsoluteKillClass.transcenEraseBatch(world,same);
                }
            }
            if(server.getTickCount()%10==0)for(ServerLevel world:server.getAllLevels())
            {
                List<Entity> remnants=new ArrayList<Entity>();for(Entity entity:transcenEntities(world))
                {
                    if(transcenExempt(entity)||AvatarAbsoluteDamageClass.transcenPending(entity)||TranscenAnnihilation.transcenDoomed(entity))continue;UUID id=TRANSCEN_OBJECTS.get(entity);TranscenRoot root=id==null?null:data.transcenRoots.get(id);
                    if(root!=null&&!root.transcenTerminal)continue;if(transcenRefuse(entity))remnants.add(entity);
                }
                AvatarAbsoluteKillClass.transcenEraseBatch(world,remnants);
            }
        }finally
        {transcenCommitting=false;}
    }
    private static final boolean transcenRetained(ServerLevel world,Entity entity)
    {
        int id=entity.getId();UUID uuid=entity.getUUID();return world.entityManager.visibleEntityStorage.byId.get(id)==entity||world.entityManager.visibleEntityStorage.byUuid.get(uuid)==entity||world.entityTickList.active.get(id)==entity||world.entityTickList.passive.get(id)==entity||world.entityTickList.iterated!=null&&world.entityTickList.iterated.get(id)==entity||world.entityManager.knownUuids.contains(uuid)||world.getChunkSource().chunkMap.entityMap.containsKey(id);
    }
    static final void transcenReceipt(ServerPlayer player,UUID root,UUID target,int mask)
    {
        if(transcenLedger==null)return;TranscenRoot entry=transcenLedger.transcenRoots.get(root);if(entry==null||!entry.transcenUuids.contains(target))return;
        Map<UUID,Integer> targetReceipts=TRANSCEN_RECEIPTS.get(target);
        if(targetReceipts==null)
        {targetReceipts=new TranscenOwnMap<UUID,Integer>();TRANSCEN_RECEIPTS.put(target,targetReceipts);}
        Integer previous=targetReceipts.put(player.getUUID(),mask);
        if(previous==null||previous!=mask)net.minecraftforge.lessiertranscen.AvatarDefense1.transcenDetail("CLOSURE_CLIENT_RECEIPT","root="+root+" target="+target+" player="+player.getUUID()+" mask="+mask);
    }
    private static final synchronized void transcenEdge(String kind,UUID root,UUID object)
    {if(TRANSCEN_EDGES.size()>=8192)TRANSCEN_EDGES.removeFirst();TRANSCEN_EDGES.addLast(kind+":"+root+":"+object);}
    private static final String transcenFamily(Entity entity)
    {return entity.getClass().getName().replaceAll("(?i)(?:[/_$](?:0x)?[0-9a-f]{6,}|[_$][0-9]{3,})+$","");}
    private static final String transcenOrigin(Entity entity)
    {try
    {java.security.CodeSource source=entity.getClass().getProtectionDomain().getCodeSource();return source==null||source.getLocation()==null?"":source.getLocation().toExternalForm();}catch(SecurityException failure)
    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillClass.java:3618", failure); transcenFailure("source metadata",failure);return "";}}
    static final synchronized void transcenFailure(String stage,Throwable failure)
    {if(TRANSCEN_FAILURES.add(stage))net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("CLOSURE_INCOMPLETE","stage="+stage,failure);}
    private static final void transcenReset(MinecraftServer server)
    {
        if (transcenLedger != null) {
            transcenLedger.transcenRoots.clear();
            transcenLedger.transcenIndex.clear();
        }
        activeReconcileUntilMs = 0L;
        TRANSCEN_OBJECTS.clear();TRANSCEN_IDENTITIES.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();TRANSCEN_EDGES.clear();TRANSCEN_PENDING.clear();TRANSCEN_FINISHED.clear();TRANSCEN_ERASED.clear();TRANSCEN_SNAPSHOTS.clear();TRANSCEN_EVENTS.clear();BAR_OWNERS.clear();clearTargets();AvatarAbsoluteKillClass.transcenClear();AvatarAbsoluteKillClass.transcenReset();
    }
    static final void transcenStop()
    {transcenReset(null);transcenServer=null;transcenLedger=null;transcenLastTick=-1;}
    private static final class TranscenRoot {
        final Set<UUID> transcenUuids = new TranscenOwnSet<UUID>();
        final Set<UUID> transcenSealed = new TranscenOwnSet<UUID>();
        final long transcenCreated;
        volatile boolean transcenTerminal;
        final boolean transcenAdmission;

        TranscenRoot(Entity entity, boolean admission) {
            this.transcenAdmission = admission;
            this.transcenCreated = System.currentTimeMillis();
            UUID uid = entity == null ? null : transcenIdentity(entity);
            if (uid != null) {
                this.transcenUuids.add(uid);
            }
        }
    }

    public static final class TranscenLedger {
        private final Map<UUID, TranscenRoot> transcenRoots = new TranscenOwnMap<UUID, TranscenRoot>();
        private final Map<UUID, UUID> transcenIndex = new TranscenOwnMap<UUID, UUID>();
    }

}
