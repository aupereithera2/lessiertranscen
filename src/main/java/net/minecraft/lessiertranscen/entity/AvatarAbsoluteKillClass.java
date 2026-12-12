package net.minecraft.lessiertranscen.entity;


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
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import net.minecraft.lessiertranscen.network.NetworkPackets;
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
import sun.misc.Unsafe;

@Mod.EventBusSubscriber(modid=net.minecraft.lessiertranscen.TranscenMod.MODID)
public final class AvatarAbsoluteKillClass
{
    private AvatarAbsoluteKillClass()
    {}

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final Map<Entity,UUID> TRANSCEN_ERASED=Collections.synchronizedMap(new WeakHashMap<>());
    public static final void transcenRemember(Entity entity)
    {TRANSCEN_ERASED.put(entity,AvatarAbsoluteKillClass.transcenIdentity(entity));}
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
        Set<Entity> erased=Collections.newSetFromMap(new IdentityHashMap<>());erased.addAll(entities);
        for(Iterator<Entity> iterator=erased.iterator();iterator.hasNext();)
        {
            Entity candidate=iterator.next();
            if(candidate.level()!=world||(!AvatarKillselfClass.transcenAllowed(candidate)&&(TranscenHiddenEntities.isAvatar(candidate)||candidate instanceof Player||AvatarAbsoluteDamageClass.transcenIgnored(candidate))))
            {
                iterator.remove();
            }
        }
        if(erased.isEmpty())return;
        try(TranscenFinalization transaction=AvatarAbsoluteKillClass.transcenFinalization(erased))
        {
        Set<UUID> uuids=new HashSet<>();
        Set<Class<?>> neutered=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Entity entity:erased)
        {
            NetworkPackets.transcenRemove(entity,false);
            Class<?> entityClass=entity.getClass();
            if(neutered.add(entityClass))
            {
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(entityClass);
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterKakikuHotspots(entityClass.getClassLoader());
            }
            AvatarAbsoluteKillClass.scrubImmediateForVictim(entity);
            if(purge)AvatarAbsoluteKillClass.transcenMarkPurge(entity);else AvatarAbsoluteKillClass.transcenMark(entity);AvatarAbsoluteKillClass.transcenSeal(entity);
            if(!purge)transcenRemember(entity);uuids.add(entity.getUUID());
        }
        Int2ObjectMap<ChunkMap.TrackedEntity> tracking=transcenCopyInts(world.getChunkSource().chunkMap.entityMap);
        for(Iterator<ChunkMap.TrackedEntity> iterator=tracking.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next().entity))iterator.remove();}
        Int2ObjectMap<Entity> byId=transcenCopyInts(world.entityManager.visibleEntityStorage.byId);
        for(Iterator<Entity> iterator=byId.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next()))iterator.remove();}
        Map<UUID,Entity> byUuid=transcenCopyMap(world.entityManager.visibleEntityStorage.byUuid);
        for(Iterator<Entity> iterator=byUuid.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next()))iterator.remove();}
        Set<UUID> known=transcenCopySet(world.entityManager.knownUuids);known.removeAll(uuids);
        Int2ObjectMap<Entity> active=transcenCopyInts(world.entityTickList.active);
        for(Iterator<Entity> iterator=active.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next()))iterator.remove();}
        Int2ObjectMap<Entity> passive=transcenCopyInts(world.entityTickList.passive);
        for(Iterator<Entity> iterator=passive.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next()))iterator.remove();}
        // Mutate the old iterated table too: a running forEach may still hold that exact object.
        if(world.entityTickList.iterated!=null)
        {
            try
            {for(Iterator<Entity> iterator=world.entityTickList.iterated.values().iterator();iterator.hasNext();)
            {if(erased.contains(iterator.next()))iterator.remove();}}catch(RuntimeException failure)
            {AvatarAbsoluteKillClass.transcenFailure("iterated table rejects direct removal",failure);}
            Int2ObjectMap<Entity> iterated=transcenCopyInts(world.entityTickList.iterated);
            for(Iterator<Entity> iterator=iterated.values().iterator();iterator.hasNext();)
            {if(erased.contains(iterator.next()))iterator.remove();}
            world.entityTickList.iterated=iterated;
        }
        Set<Mob> navigating=transcenCopySet(world.navigatingMobs);
        for(Iterator<Mob> iterator=navigating.iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next()))iterator.remove();}
        Int2ObjectMap<PartEntity<?>> parts=transcenCopyInts(world.dragonParts);
        for(Iterator<PartEntity<?>> iterator=parts.values().iterator();iterator.hasNext();)
        {if(erased.contains(iterator.next().getParent()))iterator.remove();}
        world.getChunkSource().chunkMap.entityMap=tracking;world.entityManager.visibleEntityStorage.byId=byId;world.entityManager.visibleEntityStorage.byUuid=byUuid;
        world.entityManager.knownUuids=known;world.entityTickList.active=active;world.entityTickList.passive=passive;world.navigatingMobs=navigating;world.dragonParts=parts;
        for(EntitySection<Entity> section:new ArrayList<EntitySection<Entity>>(world.entityManager.sectionStorage.sections.values()))
        {
            List<Entity> remaining=transcenCopyList(section.storage.allInstances);
            for(Iterator<Entity> iterator=remaining.iterator();iterator.hasNext();)
            {if(erased.contains(iterator.next()))iterator.remove();}
            HashMap<Class<?>,List<Entity>> classes=new HashMap<Class<?>,List<Entity>>();classes.put(section.storage.baseClass,remaining);section.storage.allInstances=remaining;section.storage.byClass=classes;
        }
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
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||entity instanceof Player)return;
        if(entity.level() instanceof ServerLevel&&entity instanceof LivingEntity)
        {
            final ServerLevel server=(ServerLevel)entity.level();
            final LivingEntity living=(LivingEntity)entity;
            server.getServer().execute(new Runnable()
            {
                @Override public final void run()
                {try
                {living.dropAllDeathLoot(server.damageSources().generic());}catch(Throwable ignored)
                {}}
            });
        }
        transcenErase(entity);
    }
    static final void transcenKillBatch(final ServerLevel level,Collection<Entity> entities)
    {
        List<Entity> victims=new ArrayList<Entity>();
        for(Entity entity:entities)
        {
            if(entity==null||entity instanceof Player||TranscenHiddenEntities.isAvatar(entity))continue;
            victims.add(entity);
            if(entity instanceof LivingEntity)
            {
                final LivingEntity living=(LivingEntity)entity;
                level.getServer().execute(new Runnable()
                {
                    @Override public final void run()
                    {try
                    {living.dropAllDeathLoot(level.damageSources().generic());}catch(Throwable failure)
                    {AvatarAbsoluteKillClass.transcenFailure("death loot",failure);}}
                });
            }
        }
        transcenEraseBatch(level,victims);
    }
    public static final <T> Int2ObjectMap<T> transcenCopyInts(Int2ObjectMap<T> source)
    {return new Int2ObjectOpenHashMap<>(source);}
    private static final <T> Set<T> transcenCopySet(Set<T> source)
    {return new HashSet<>(source);}
    public static final <K,V> Map<K,V> transcenCopyMap(Map<K,V> source)
    {return new HashMap<>(source);}
    public static final <T> List<T> transcenCopyList(List<T> source)
    {return new ArrayList<>(source);}
    public static final void transcenDeepErase(Entity entity)
    {
        try
        {transcenDirectErase(entity);}
        catch(RuntimeException failure)
        {net.minecraft.lessiertranscen.nativecore.AvatarDefense1.logToFile("DEEP_ERASE_FAIL","uuid="+entity.getUUID(),failure);}
    }
    public static final void transcenErase(Entity entity)
    {
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        if(entity.level() instanceof ServerLevel)
        {
            transcenEraseBatch((ServerLevel)entity.level(),List.of(entity));
            return;
        }
        transcenRemember(entity);
        if(entity.level().isClientSide)net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenErase(entity);
        transcenInvalidate(entity);
    }
    public static final void transcenInvalidate(Entity entity)
    {
        entity.isAddedToWorld=true;entity.removalReason=Entity.RemovalReason.DISCARDED;
        entity.noPhysics=true;entity.invulnerable=false;entity.canUpdate=false;
        entity.passengers=ImmutableList.of();entity.levelCallback=EntityInLevelCallback.NULL;
        entity.bb=new AABB(entity.getX(),entity.getY(),entity.getZ(),entity.getX(),entity.getY(),entity.getZ());
        if(entity instanceof LivingEntity)
        {LivingEntity living=(LivingEntity)entity;living.dead=true;living.deathTime=0;}
    }

    // ===== merged from TranscenOblivion =====
private static final void transcenDirectErase(Entity entity)
    {
        if(entity instanceof net.minecraft.world.entity.player.Player || TranscenHiddenEntities.isAvatar(entity)) return;
        entity.removalReason = Entity.RemovalReason.KILLED;
        entity.stopRiding();
        for (Entity passenger : entity.getPassengers())
        {
            passenger.stopRiding();
        }
        if (entity.level().isClientSide)
        {
            net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenClientDirectErase(entity);
        }
        else
        {
            ServerLevel serverLevel = (ServerLevel) entity.level();
            PersistentEntitySectionManager<Entity> manager = serverLevel.entityManager;
            long currentSectionKey = transcenSectionKey(entity);
            EntitySection<Entity> currentSection = manager.sectionStorage.getSection(currentSectionKey);
            if (currentSection != null)
            {
                transcenSectionErase(currentSection, entity);
                Visibility visibility = entity.isAlwaysTicking()
                        ? Visibility.TICKING : currentSection.chunkStatus;
                if (visibility.isTicking())
                {
                    serverLevel.entityTickList.ensureActiveIsNotIterated();
                    serverLevel.entityTickList.active.remove(entity.getId());
                }
            }
            if (entity instanceof ServerPlayer)
            {
                ServerPlayer serverplayer = (ServerPlayer) entity;
                serverLevel.getChunkSource().chunkMap.updatePlayerStatus(serverplayer, false);
                for (ChunkMap.TrackedEntity chunkmap$trackedentity
                        : serverLevel.getChunkSource().chunkMap.entityMap.values())
                {
                    if (chunkmap$trackedentity.seenBy.remove(serverplayer.connection))
                    {
                        entity.stopSeenByPlayer(serverplayer);
                    }
                }
            }
            ChunkMap.TrackedEntity chunkmap$trackedentity1 =
                    serverLevel.getChunkSource().chunkMap.entityMap.remove(entity.getId());
            if (chunkmap$trackedentity1 != null)
            {
                for (ServerPlayerConnection serverplayerconnection : chunkmap$trackedentity1.seenBy)
                {
                    entity.stopSeenByPlayer(serverplayerconnection.getPlayer());
                }
            }
            if (entity instanceof ServerPlayer)
            {
                ServerPlayer serverplayer = (ServerPlayer) entity;
                serverLevel.players.remove(serverplayer);
                serverLevel.updateSleepingPlayerList();
            }
            if (entity instanceof Mob)
            {
                Mob mob = (Mob) entity;
                serverLevel.navigatingMobs.remove(mob);
            }
            if (entity.isMultipartEntity())
            {
                for (PartEntity<?> enderdragonpart : entity.getParts())
                {
                    serverLevel.dragonParts.remove(enderdragonpart.getId());
                }
            }
            entity.updateDynamicGameEventListener(new java.util.function.BiConsumer<DynamicGameEventListener<?>, ServerLevel>()
            {
                @Override
                public final void accept(DynamicGameEventListener<?> listener, ServerLevel level)
                {
                    listener.remove(level);
                }
            });
            entity.isAddedToWorld = false;
            // EntityLookup.remove written out: the guard mixin stops the method for this mod's
            // entities, and this remover is the one path that must still be able to remove them
            manager.visibleEntityStorage.byUuid.remove(entity.uuid);
            manager.visibleEntityStorage.byId.remove(entity.id);
            serverLevel.getScoreboard().entityRemoved(entity);
            manager.knownUuids.remove(entity.getUUID());
            entity.levelCallback = EntityInLevelCallback.NULL;
            if (currentSection != null && currentSection.isEmpty())
            {
                manager.sectionStorage.sections.remove(currentSectionKey);
                manager.sectionStorage.sectionIds.remove(currentSectionKey);
            }
        }
        net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenReleaseCaps(entity);
        if (entity instanceof LivingEntity)
        {
            LivingEntity living = (LivingEntity) entity;
            living.brain.clearMemories();
        }
    }

    private static final long transcenSectionKey(Entity entity)
    {
        int x=(int)Math.floor(entity.position.x)>>4,y=(int)Math.floor(entity.position.y)>>4,z=(int)Math.floor(entity.position.z)>>4;
        return ((long)x&0x3FFFFFL)<<42 | ((long)y&0xFFFFFL) | ((long)z&0x3FFFFFL)<<20;
    }
    // EntitySection.remove / ClassInstanceMultiMap.remove written out, so the removal guard mixins
    // never touch this path
    private static final void transcenSectionErase(EntitySection<Entity> section, Entity entity)
    {
        for (Map.Entry<Class<?>, List<Entity>> entry : section.storage.byClass.entrySet())
        {
            if (entry.getKey().isInstance(entity))
            {
                entry.getValue().remove(entity);
            }
        }
    }

    // ===== merged from TranscenMirrors =====
    private static final Unsafe TRANSCEN_UNSAFE;
    private static final MethodHandles.Lookup TRANSCEN_LOOKUP;
    private static final ThreadLocal<TranscenQueue> TRANSCEN_WORK = new ThreadLocal<>() {
        @Override
        protected final TranscenQueue initialValue() {
            return new TranscenQueue();
        }
    };
    private static final java.util.concurrent.ConcurrentMap<Field,TranscenAccess> TRANSCEN_ACCESS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.function.Function<Field,TranscenAccess> CREATE_TRANSCEN_ACCESS=new java.util.function.Function<Field,TranscenAccess>()
    {
        @Override public final TranscenAccess apply(Field field)
        {return new TranscenAccess(field);}
    };
    private static final ClassValue<List<Field>> TRANSCEN_FIELDS=new ClassValue<>()
    {
        protected final List<Field> computeValue(Class<?> type)
        {List<Field> result=new ArrayList<Field>();for(Class<?> clazz=type;clazz!=null&&clazz!=Object.class;clazz=clazz.getSuperclass())for(Field field:clazz.getDeclaredFields())if(!field.getType().isPrimitive())result.add(field);return result;}
    };
    static
    {
        try
        {Field field=Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);TRANSCEN_UNSAFE=(Unsafe)field.get(null);
            Field lookup=MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");TRANSCEN_LOOKUP=(MethodHandles.Lookup)TRANSCEN_UNSAFE.getObject(TRANSCEN_UNSAFE.staticFieldBase(lookup),TRANSCEN_UNSAFE.staticFieldOffset(lookup));
        }catch(ReflectiveOperationException failure)
        {throw new ExceptionInInitializerError(failure);}
    }
private static final boolean transcenContains(Object value,Entity target,int depth,Set<Object> visited)
{
        TranscenSearch search=new TranscenSearch(value,target,depth);search.visited.addAll(visited);while(!TranscenSearch.transcenStep(search))
        {}visited.addAll(search.visited);return search.found;
    }
    public static final int transcenScan(List<Entity> targets, int budget) {
        if (targets.isEmpty()) return 0;
        TranscenQueue queue = TRANSCEN_WORK.get();
        for (int index = 0; index < Math.min(budget, targets.size()) && queue.instanceJobs.size() < budget; index++) {
            Entity target = targets.get((int) Math.floorMod(queue.instanceCursor++, targets.size()));
            UUID targetId = safeUuid(target);
            if (targetId == null || !queue.discovered.add(targetId)) continue;
            // Hand off full-JVM static scanning to the unified background pure-Unsafe scanner.
            enqueue(targetId, target);
            TranscenWork work = new TranscenWork(target);
            work.instance = true;
            work.ops.add(new TranscenFields(target, target.getClass(), 3));
            queue.instanceJobs.addLast(work);
        }
        if (queue.renderJobs.isEmpty() && queue.instanceJobs.isEmpty()) return 0;
        long now = System.nanoTime();
        long until = now + 500_000L;
        int removed = 0;
        int steps = 0;
        while ((!queue.renderJobs.isEmpty() || !queue.instanceJobs.isEmpty()) && steps++ < 512 && System.nanoTime() < until) {
            ArrayDeque<TranscenWork> jobs = (queue.turn++ & 1) == 0 ? queue.renderJobs : queue.instanceJobs;
            if (jobs.isEmpty()) jobs = queue.renderJobs.isEmpty() ? queue.instanceJobs : queue.renderJobs;
            TranscenWork work = jobs.removeFirst();
            if (!AvatarAbsoluteKillClass.transcenCleanupCandidate(work.target)) {
                if (work.rendering) queue.rendering.remove(work.target);
                continue;
            }
            TranscenOp op = work.ops.removeFirst();
            try {
                final boolean done;
                if (op instanceof TranscenFields fields) done = TranscenFields.transcenStep(fields, work);
                else if (op instanceof TranscenContainer container) done = TranscenContainer.transcenStep(container, work);
                else if (op instanceof TranscenRenderOwners owners) done = TranscenRenderOwners.transcenStep(owners, work);
                else throw new IllegalStateException("Unknown operation " + op.getClass().getName());
                if (!done) work.ops.addLast(op);
            } catch (RuntimeException | LinkageError failure) {
                AvatarAbsoluteKillClass.transcenFailure("reference slice " + op.getClass().getSimpleName(), failure);
            }
            removed += work.removed;
            work.removed = 0;
            if (!work.ops.isEmpty()) {
                jobs.addLast(work);
            } else if (work.rendering) {
                queue.rendering.remove(work.target);
                queue.renderCompleted++;
            } else {
                queue.instanceCompleted++;
            }
        }
        if (now - queue.reportAt >= 5_000_000_000L) {
            queue.reportAt = now;
            AvatarDefense1.transcenDetail("CLOSURE_SCAN_PROGRESS",
                    "client=" + targets.get(0).level().isClientSide
                            + " renderCompleted=" + queue.renderCompleted
                            + " renderPending=" + queue.renderJobs.size()
                            + " instanceCompleted=" + queue.instanceCompleted
                            + " instancePending=" + queue.instanceJobs.size()
                            + " steps=" + steps + " removed=" + removed);
        }
        return removed;
    }
    public static final void transcenReset()
    {TRANSCEN_WORK.remove();}
    private interface TranscenOp {}
    private static final class TranscenQueue {
        final ArrayDeque<TranscenWork> renderJobs = new ArrayDeque<>();
        final ArrayDeque<TranscenWork> instanceJobs = new ArrayDeque<>();
        final Set<Entity> rendering = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<UUID> discovered = new HashSet<>();
        int turn;
        long renderCompleted;
        long instanceCompleted;
        long reportAt;
        long instanceCursor;
    }
    private static final class TranscenWork
    {
        final Entity target;final UUID root;final ArrayDeque<TranscenOp> ops=new ArrayDeque<>();final Set<Object> containers=Collections.newSetFromMap(new IdentityHashMap<>());int removed;boolean rendering,instance;
        TranscenWork(Entity target)
        {this.target=target;root=AvatarAbsoluteKillClass.transcenMark(target);}
        private static final void transcenContainer(TranscenWork self, Object value)
        {if(self.containers.add(value))self.ops.addLast(new TranscenContainer(value));}
        private static final void transcenField(TranscenWork self, Field field,Object holder,int depth)
        {
            java.util.Objects.requireNonNull(self);
            // Keep vanilla identity metadata valid for late readers and respawn admission checks.
            if(holder instanceof Entity&&field.getDeclaringClass()==Entity.class&&(field.getType()==UUID.class||field.getType()==String.class||net.minecraft.world.level.Level.class.isAssignableFrom(field.getType())||net.minecraft.world.entity.EntityType.class.isAssignableFrom(field.getType())))return;
            Object value=transcenRead(field,holder);
            UUID terminal=transcenMatchRoot(value,self.target);
            if(terminal!=null)
            {if(value instanceof Entity)AvatarAbsoluteKillClass.transcenRetireOwner(holder,terminal);transcenWrite(field,holder,null);self.removed++;}
            else if(value instanceof Map||value instanceof Collection||value instanceof Object[])transcenContainer(self, value);
            else if(value!=null&&depth>0&&transcenForeign(value.getClass()))self.ops.addLast(new TranscenFields(value,value.getClass(),depth-1));
        }
    }
    private static final class TranscenFields implements TranscenOp
    {
        final Object holder;final List<Field> fields;final int depth;int at;
        TranscenFields(Object holder,Class<?> type,int depth)
        {this.holder=holder;fields=TRANSCEN_FIELDS.get(type);this.depth=depth;}
        private static final boolean transcenStep(TranscenFields self, TranscenWork work)
        {
            if(self.at>=self.fields.size())return true;Field field=self.fields.get(self.at++);
            if(Modifier.isStatic(field.getModifiers())==(self.holder==null))try
            {TranscenWork.transcenField(work, field,self.holder,self.holder==null?self.depth+1:self.depth);}catch(RuntimeException|LinkageError failure)
            {AvatarAbsoluteKillClass.transcenFailure("reference field "+field,failure);}
            return self.at>=self.fields.size();
        }
    }
    private static final boolean isContainerInternal(Object value)
    {
        if(value==null||value instanceof Entity||value instanceof UUID||value instanceof String||value instanceof Number||value instanceof Boolean||value instanceof Enum<?>||value instanceof Class<?>||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.server.MinecraftServer||value instanceof net.minecraft.world.entity.EntityType<?>||value instanceof Thread||value instanceof ClassLoader||value instanceof Throwable)return false;
        if(value instanceof Object[]||value instanceof Map||value instanceof Collection||value instanceof Map.Entry)return true;
        String name=value.getClass().getName();
        if(name.startsWith("java.util."))
        {
            return !name.startsWith("java.util.regex.")&&!name.startsWith("java.util.zip.")&&!name.startsWith("java.util.jar.")&&!name.startsWith("java.util.logging.")&&!name.equals("java.util.Locale");
        }
        return name.startsWith("it.unimi.dsi.fastutil.")||name.startsWith("com.google.common.collect.");
    }
    /** Pure-Unsafe container/array scanner: never calls Java .iterator() or foreign container methods. */
    private static final class TranscenContainer implements TranscenOp
    {
        final Object container;
        final List<Field> fields;
        int at;
        TranscenSearch search;
        TranscenContainer(Object container)
        {
            this.container=container;
            this.fields=(container==null||container instanceof Object[])?null:TRANSCEN_FIELDS.get(container.getClass());
        }
        private static final boolean transcenStep(TranscenContainer self, TranscenWork work) {
            if (self.container == null) return true;
            if (self.at == 0) {
                int kind = containerKindOf(self.container);
                if (kind != 0) {
                    work.removed += unlinkRecognizedContainer(self.container, kind, work.target);
                    return true;
                }
            }
            if (self.container instanceof Map.Entry) return true;
            if (self.container instanceof Object[]) {
                Object[] array = (Object[]) self.container;
                if (self.at >= array.length) return true;
                int base = UNSAFE.arrayBaseOffset(Object[].class);
                int scale = UNSAFE.arrayIndexScale(Object[].class);
                long offset = (long) base + (long) self.at * (long) scale;
                Object value = UNSAFE.getObject(array, offset);
                if (value == null) {
                    self.at++;
                    return false;
                }
                if (self.search == null) {
                    if (isContainerInternal(value)) {
                        TranscenWork.transcenContainer(work, value);
                        self.at++;
                        return false;
                    }
                    self.search = new TranscenSearch(value, work.target, 3, true);
                }
                if (!TranscenSearch.transcenStep(self.search)) return false;
                if (self.search.found) {
                    if (transcenMatchRoot(value, work.target) != null || transcenExclusiveOwner(value, self.search.matchRoot)) {
                        AvatarAbsoluteKillClass.transcenBind(value, self.search.matchRoot);
                        UNSAFE.putObject(array, offset, null);
                        work.removed++;
                    } else if (!(value instanceof Entity)) {
                        work.ops.addLast(new TranscenFields(value, value.getClass(), 3));
                    }
                }
                self.search = null;
                self.at++;
                return false;
            }
            if (self.fields == null || self.at >= self.fields.size()) return true;
            Field field = self.fields.get(self.at);
            if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                self.at++;
                return false;
            }
            Object value = transcenRead(field, self.container);
            if (value == null) {
                self.at++;
                return false;
            }
            if (self.search == null) {
                if (isContainerInternal(value)) {
                    TranscenWork.transcenContainer(work, value);
                    self.at++;
                    return false;
                }
                self.search = new TranscenSearch(value, work.target, 3, true);
            }
            if (!TranscenSearch.transcenStep(self.search)) return false;
            if (self.search.found) {
                if (transcenMatchRoot(value, work.target) != null || transcenExclusiveOwner(value, self.search.matchRoot)) {
                    AvatarAbsoluteKillClass.transcenBind(value, self.search.matchRoot);
                    try {
                        UNSAFE.putObject(self.container, UNSAFE.objectFieldOffset(field), null);
                        work.removed++;
                    } catch (Throwable ignored) {
                    }
                } else if (!(value instanceof Entity)) {
                    work.ops.addLast(new TranscenFields(value, value.getClass(), 3));
                }
            }
            self.search = null;
            self.at++;
            return false;
        }
    }
    private record TranscenNode(Object value,int depth)
    {}
    private static final class TranscenChildren
    {
        final Object source;final int depth;int at;final List<Field> fields;
        TranscenChildren(Object source,int depth)
        {
            this.source=source;this.depth=depth;
            this.fields=(source==null||source instanceof Object[])?null:TRANSCEN_FIELDS.get(source.getClass());
        }
    }
    private static final class TranscenSearch
    {
        final Entity target;final UUID uuid;final String text;final boolean allTerminal;final ArrayDeque<Object> pending=new ArrayDeque<>();
        final Set<Object> visited=Collections.newSetFromMap(new IdentityHashMap<>());boolean found;UUID matchRoot;
        TranscenSearch(Object value,Entity target,int depth)
        {this(value,target,depth,false);}
        TranscenSearch(Object value,Entity target,int depth,boolean allTerminal)
        {this.target=target;this.allTerminal=allTerminal;uuid=AvatarAbsoluteKillClass.transcenIdentity(target);text=uuid==null?null:uuid.toString();pending.add(new TranscenNode(value,depth));}
        private static final boolean transcenStep(TranscenSearch self)
        {
            if(self.found||self.pending.isEmpty())return true;Object action=self.pending.removeLast();
            if(action instanceof TranscenNode)
            {
                TranscenNode node=(TranscenNode)action;
                Object value=node.value();
                if(self.allTerminal)self.matchRoot=transcenMatchRoot(value,self.target);
                else if(value==self.target||(self.uuid!=null&&((value instanceof Entity&&self.uuid.equals(AvatarAbsoluteKillClass.transcenIdentity((Entity)value)))||(value instanceof UUID&&value.equals(self.uuid))||(value instanceof String&&value.equals(self.text)))))self.matchRoot=self.uuid==null?AvatarAbsoluteKillClass.transcenRoot(self.target):self.uuid;
                if(self.matchRoot!=null)
                {self.found=true;return true;}
                if(value==null||value instanceof Entity||node.depth()<=0||!self.visited.add(value))return self.pending.isEmpty();
                if(value instanceof java.lang.ref.Reference<?>)self.pending.add(new TranscenNode(((java.lang.ref.Reference<?>)value).get(),node.depth()-1));
                else if(isContainerInternal(value)||transcenForeign(value.getClass())||value.getClass().isHidden())self.pending.add(new TranscenChildren(value,node.depth()-1));
            }else if(action instanceof TranscenChildren)
            {
                TranscenChildren children=(TranscenChildren)action;
                try
                {
                    if(children.source instanceof Object[])
                    {
                        Object[] values=(Object[])children.source;
                        if(children.at<values.length)
                        {
                            int base=UNSAFE.arrayBaseOffset(Object[].class);
                            int scale=UNSAFE.arrayIndexScale(Object[].class);
                            Object elem=UNSAFE.getObject(values,(long)base+(long)(children.at++)*(long)scale);
                            self.pending.add(children);
                            if(elem!=null)self.pending.add(new TranscenNode(elem,children.depth));
                        }
                    }else if(children.fields!=null&&children.at<children.fields.size())
                    {
                        Field field=children.fields.get(children.at++);
                        self.pending.add(children);
                        if(!Modifier.isStatic(field.getModifiers())&&!field.getType().isPrimitive())
                        {
                            Object child=transcenRead(field,children.source);
                            if(self.allTerminal&&child instanceof Entity)
                            {UUID terminal=transcenMatchRoot(child,self.target);if(terminal!=null)AvatarAbsoluteKillClass.transcenRetireOwner(children.source,terminal);}
                            if(child!=null)self.pending.add(new TranscenNode(child,children.depth));
                        }
                    }
                }catch(RuntimeException|LinkageError failure)
                {AvatarAbsoluteKillClass.transcenFailure("reference search "+children.source.getClass().getName(),failure);}
            }
            return self.found||self.pending.isEmpty();
        }
    }
    /** Match every terminal root, so a replaced proxy cannot make an older search lose its owner. */
    private static final UUID transcenMatchRoot(Object value,Entity target)
    {
        if(value==null||value instanceof Map||value instanceof Collection||value instanceof Object[]||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.world.entity.EntityType<?>)return null;UUID id=AvatarAbsoluteKillClass.transcenIdentity(target),known=AvatarAbsoluteKillClass.transcenRoot(value);
        if(value==target||(id!=null&&((value instanceof Entity&&id.equals(AvatarAbsoluteKillClass.transcenIdentity((Entity)value)))||(value instanceof UUID&&value.equals(id))||(value instanceof String&&value.equals(id.toString())))))return known==null?id:known;
        boolean client=target.level().isClientSide;UUID terminal=AvatarAbsoluteKillClass.transcenTerminalId(known,client);if(terminal!=null)return terminal;
        if(value instanceof Entity&&!AvatarAbsoluteKillClass.transcenExempt((Entity)value))return AvatarAbsoluteKillClass.transcenTerminalId(((Entity)value).getUUID(),client);
        if(value instanceof UUID)return AvatarAbsoluteKillClass.transcenTerminalId((UUID)value,client);
        if(value instanceof String&&((String)value).length()==36)try
        {return AvatarAbsoluteKillClass.transcenTerminalId(UUID.fromString((String)value),client);}catch(IllegalArgumentException ignored)
        {}
        return null;
    }
    public static final void transcenDiscoverTask(Object task)
    {
        if(task==null||AvatarAbsoluteKillClass.transcenRoot(task)!=null)return;
        UUID captured=AvatarAbsoluteKillClass.TRANSCEN_CONTEXT.get();if(captured!=null)
        {AvatarAbsoluteKillClass.transcenBind(task,captured);return;}
        for(Entity target:AvatarAbsoluteKillClass.transcenWitnesses())try
        {
            if(transcenContains(task,target,4,Collections.newSetFromMap(new IdentityHashMap<>())))
            {AvatarAbsoluteKillClass.transcenBind(task,AvatarAbsoluteKillClass.transcenMark(target));return;}
        }catch(RuntimeException failure)
        {AvatarAbsoluteKillClass.transcenFailure("task provenance",failure);}
    }
    public static final void transcenRenderOwners(Entity target)
    {
        TranscenQueue queue=TRANSCEN_WORK.get();if(!queue.rendering.add(target))return;
        TranscenWork work=new TranscenWork(target);work.rendering=true;work.ops.add(new TranscenRenderOwners());queue.renderJobs.addLast(work);
    }
    private static final ClassValue<Boolean> TRANSCEN_RENDER_TYPES=new ClassValue<>()
    {
        protected final Boolean computeValue(Class<?> type)
        {for(Method method:type.getDeclaredMethods())for(Class<?> parameter:method.getParameterTypes())if(parameter.getName().startsWith("net.minecraftforge.client.event.Render")||parameter.getName().startsWith("net.minecraftforge.client.event.ViewportEvent"))return true;return false;}
    };
    private static final class TranscenRenderOwners implements TranscenOp
    {
        Map<?,?> owners;Iterator<?> cursor;final Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        Object owner;List<Field> fields;int at;TranscenSearch search;
        private static final boolean transcenStep(TranscenRenderOwners self, TranscenWork work)
        {
            net.minecraftforge.eventbus.api.IEventBus bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
            if(self.owners==null)
            {try
            {Object obj=transcenRead(net.minecraftforge.eventbus.EventBus.class.getDeclaredField("listeners"),bus);if(!(obj instanceof Map<?,?>))return true;self.owners=(Map<?,?>)obj;self.cursor=self.owners.keySet().iterator();}catch(ReflectiveOperationException failure)
            {throw new IllegalStateException("Cannot inspect Forge render owners",failure);}return false;}
            if(self.owner==null)
            {
                try
                {if(!self.cursor.hasNext())return true;Object next=self.cursor.next();if(next==null||!self.seen.add(next))return false;
                    Class<?> type=next instanceof Class<?>?(Class<?>)next:next.getClass();if(!transcenForeign(type)||!TRANSCEN_RENDER_TYPES.get(type))return false;self.owner=next;self.at=0;
                    if(self.owner instanceof Class<?>)self.fields=TRANSCEN_FIELDS.get(type);else self.search=new TranscenSearch(self.owner,work.target,4,true);
                }catch(ConcurrentModificationException retry)
                {self.cursor=self.owners.keySet().iterator();}return false;
            }
            if(self.search==null)
            {
                if(self.at>=self.fields.size())
                {self.owner=null;self.fields=null;return false;}Field field=self.fields.get(self.at++);
                if(Modifier.isStatic(field.getModifiers()))try
                {self.search=new TranscenSearch(transcenRead(field,null),work.target,4,true);}catch(RuntimeException|LinkageError failure)
                {AvatarAbsoluteKillClass.transcenFailure("render reference field "+field,failure);}return false;
            }
            if(!TranscenSearch.transcenStep(self.search))return false;
            boolean holds=self.search.found;UUID searchRoot=self.search.matchRoot;self.search=null;
            // Static render listeners serve unrelated living entities too. Retire only a private owner.
            if(holds&&!(self.owner instanceof Class<?>)&&transcenExclusiveOwner(self.owner,searchRoot))
            {bus.unregister(self.owner);AvatarDefense1.transcenDetail("CLOSURE_RENDER_OWNER_REMOVED","owner="+self.owner.getClass().getName()+" target="+work.target.getUUID());}
            if(holds||!(self.owner instanceof Class<?>))
            {self.owner=null;self.fields=null;}return false;
        }
    }
    private static final boolean transcenExclusiveOwner(Object owner,UUID root)
    {
        if(owner==null||root==null||owner instanceof Class<?>||owner instanceof Entity||owner instanceof Map||owner instanceof Collection||owner instanceof Object[])return false;
        boolean direct=false;for(Field field:TRANSCEN_FIELDS.get(owner.getClass()))if(!Modifier.isStatic(field.getModifiers()))
        {
            Object value=transcenRead(field,owner);
            if(value instanceof Map||value instanceof Collection||value instanceof Object[])return false;
            if(value instanceof Entity)
            {Entity entity=(Entity)value;UUID linked=AvatarAbsoluteKillClass.transcenRoot(entity);if(linked==null)linked=AvatarAbsoluteKillClass.transcenTerminalId(AvatarAbsoluteKillClass.transcenIdentity(entity),entity.level().isClientSide);if(!root.equals(linked))return false;direct=true;}
        }return direct;
    }
    private static final Object transcenRead(Field field,Object holder)
    {
        return TranscenAccess.transcenGet(TRANSCEN_ACCESS.computeIfAbsent(field,CREATE_TRANSCEN_ACCESS), holder);
    }
    private static final class TranscenAccess
    {
        final Field field;final boolean shared;final Object base;final long offset;final MethodHandle getter;
        TranscenAccess(Field field)
        {this.field=field;shared=Modifier.isStatic(field.getModifiers());Object location=null;long displacement=-1;MethodHandle fallback=null;
            try
            {if(shared)
            {location=TRANSCEN_UNSAFE.staticFieldBase(field);displacement=TRANSCEN_UNSAFE.staticFieldOffset(field);}else displacement=TRANSCEN_UNSAFE.objectFieldOffset(field);}
            catch(UnsupportedOperationException unavailable)
            {try
            {fallback=TRANSCEN_LOOKUP.unreflectGetter(field);}catch(IllegalAccessException failure)
            {throw new IllegalStateException("Cannot prepare reference field "+field,failure);}}
            base=location;offset=displacement;getter=fallback;
        }
        private static final Object transcenGet(TranscenAccess self, Object holder)
        {if(self.getter==null)return TRANSCEN_UNSAFE.getObjectVolatile(self.shared?self.base:holder,self.offset);try
        {return self.shared?self.getter.invokeWithArguments():self.getter.invokeWithArguments(holder);}catch(Throwable failure)
        {throw new IllegalStateException("Cannot inspect reference field "+self.field,failure);}}
    }
    private static final void transcenWrite(Field field,Object holder,Object value)
    {if(Modifier.isStatic(field.getModifiers()))TRANSCEN_UNSAFE.putObjectVolatile(TRANSCEN_UNSAFE.staticFieldBase(field),TRANSCEN_UNSAFE.staticFieldOffset(field),value);else TRANSCEN_UNSAFE.putObjectVolatile(holder,TRANSCEN_UNSAFE.objectFieldOffset(field),value);}
    private static final boolean transcenForeign(Class<?> type)
    {
        if(type==null||type.isArray()||type.isPrimitive()||type.getClassLoader()==null||type.isHidden())return false;
        return net.minecraft.lessiertranscen.nativecore.InterceptedWhitelist.isForeign(type);
    }

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final ReferenceQueue<Object> TRANSCEN_QUEUE=new ReferenceQueue<>();
    private static final Map<TranscenIdentity,UUID> TRANSCEN_LINKS=new HashMap<>();
    private static final Map<TranscenIdentity,UUID> TRANSCEN_RETIRED=new HashMap<>();
    private static volatile boolean transcenEnabled;
    private static final ClassValue<java.util.concurrent.atomic.AtomicBoolean> TRANSCEN_TYPES=new ClassValue<>()
    {protected final java.util.concurrent.atomic.AtomicBoolean computeValue(Class<?> type)
    {return new java.util.concurrent.atomic.AtomicBoolean();}};
    static final ThreadLocal<UUID> TRANSCEN_CONTEXT=new ThreadLocal<>();
private static final class TranscenIdentity extends WeakReference<Object>
{
        final int transcenHash;
        TranscenIdentity(Object value,boolean queued)
        {super(value,queued?TRANSCEN_QUEUE:null);transcenHash=System.identityHashCode(value);}
        public final int hashCode()
        {return transcenHash;}
        public final boolean equals(Object value)
        {return this==value||(value instanceof TranscenIdentity&&get()!=null&&get()==((TranscenIdentity)value).get());}
    }
    private static final synchronized void transcenBind(Object value,UUID root)
    {
        if(value==null||root==null||(value instanceof net.minecraft.world.entity.Entity&&AvatarAbsoluteKillClass.transcenExempt((net.minecraft.world.entity.Entity)value)))return;
        if(value instanceof String||value instanceof Number||value instanceof Enum<?>||value instanceof Class<?>||value instanceof UUID||value instanceof Map||value instanceof Collection||value instanceof Object[]||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.world.entity.EntityType<?>||value instanceof net.minecraft.server.MinecraftServer)return;
        transcenEnabled=true;TRANSCEN_TYPES.get(value.getClass()).set(true);
        Reference<?> old;while((old=TRANSCEN_QUEUE.poll())!=null)
        {TRANSCEN_LINKS.remove(old);TRANSCEN_RETIRED.remove(old);}
        TRANSCEN_LINKS.put(new TranscenIdentity(value,true),root);
    }
    static final UUID transcenRoot(Object value)
    {if(!transcenEnabled||value==null||!TRANSCEN_TYPES.get(value.getClass()).get())return null;synchronized(AvatarAbsoluteKillClass.class)
    {return TRANSCEN_LINKS.get(new TranscenIdentity(value,false));}}
    private static final synchronized void transcenRetireOwner(Object owner,UUID root)
    {if(!AvatarAbsoluteKillClass.transcenExclusiveOwner(owner,root))return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    private static final synchronized void transcenFreezeController(Object owner,UUID root)
    {if(owner==null||root==null)return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    private static final UUID transcenRetiredRoot(Object value)
    {if(!transcenEnabled||value==null||!TRANSCEN_TYPES.get(value.getClass()).get())return null;synchronized(AvatarAbsoluteKillClass.class)
    {return TRANSCEN_RETIRED.get(new TranscenIdentity(value,false));}}
    static final TranscenScope transcenEnter(UUID root)
    {return new TranscenScope(root);}
    public static final class TranscenScope implements AutoCloseable
    {
        private final UUID transcenPrevious=TRANSCEN_CONTEXT.get();
        private TranscenScope(UUID root)
        {if(root==null)TRANSCEN_CONTEXT.remove();else TRANSCEN_CONTEXT.set(root);}
        public final void close()
        {if(transcenPrevious==null)TRANSCEN_CONTEXT.remove();else TRANSCEN_CONTEXT.set(transcenPrevious);}
    }
    public static final void transcenLink(Object owner,Object value)
    {
        if(!transcenEnabled)return;
        UUID root=transcenRoot(owner);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root!=null)
        {
            // Referencing an already loaded combat target does not make it a respawn descendant.
            if(value instanceof net.minecraft.world.entity.Entity&&transcenRoot(value)==null&&transcenPresent((net.minecraft.world.entity.Entity)value))return;
            transcenBind(value,root);AvatarAbsoluteKillClass.transcenObserve(value,root);
        }
    }
    private static final boolean transcenPresent(net.minecraft.world.entity.Entity entity)
    {
        if(entity.level() instanceof net.minecraft.server.level.ServerLevel)
        {
            net.minecraft.server.level.ServerLevel world=(net.minecraft.server.level.ServerLevel)entity.level();
            return world.entityManager.visibleEntityStorage.byId.get(entity.getId())==entity||world.entityManager.visibleEntityStorage.byUuid.get(entity.uuid)==entity;
        }
        if(entity.level().isClientSide)
        {
            return net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenClientPresent(entity);
        }
        return entity.isAddedToWorld;
    }
    public static final Runnable transcenRunnable(final Runnable task)
    {
        if(task==null)return null;UUID root=transcenRoot(task);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root==null)return task;final UUID captured=root;transcenBind(task,root);
        return new Runnable()
        {
            @Override public final void run()
            {try(TranscenScope scope=transcenEnter(captured))
            {task.run();}}
        };
    }
    public static final <T> Callable<T> transcenCallable(final Callable<T> task)
    {
        if(task==null)return null;UUID root=transcenRoot(task);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root==null)return task;final UUID captured=root;transcenBind(task,root);
        return new Callable<T>()
        {
            @Override public final T call() throws Exception
            {try(TranscenScope scope=transcenEnter(captured))
            {return task.call();}}
        };
    }
    private static final UUID transcenCapture(Object task)
    {UUID root=transcenRoot(task);return root==null?TRANSCEN_CONTEXT.get():root;}
    public static final <T> java.util.function.Supplier<T> transcenSupplier(final java.util.function.Supplier<T> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.Supplier<T>()
        {
            @Override public final T get()
            {try(TranscenScope scope=transcenEnter(root))
            {return task.get();}}
        };
    }
    public static final <T> java.util.function.Consumer<T> transcenConsumer(final java.util.function.Consumer<T> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.Consumer<T>()
        {
            @Override public final void accept(T value)
            {try(TranscenScope scope=transcenEnter(root))
            {task.accept(value);}}
        };
    }
    public static final <T,R> java.util.function.Function<T,R> transcenFunction(final java.util.function.Function<T,R> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.Function<T,R>()
        {
            @Override public final R apply(T value)
            {try(TranscenScope scope=transcenEnter(root))
            {return task.apply(value);}}
        };
    }
    public static final <T,U> java.util.function.BiConsumer<T,U> transcenBiConsumer(final java.util.function.BiConsumer<T,U> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.BiConsumer<T,U>()
        {
            @Override public final void accept(T first,U second)
            {try(TranscenScope scope=transcenEnter(root))
            {task.accept(first,second);}}
        };
    }
    public static final <T,U,R> java.util.function.BiFunction<T,U,R> transcenBiFunction(final java.util.function.BiFunction<T,U,R> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.BiFunction<T,U,R>()
        {
            @Override public final R apply(T first,U second)
            {try(TranscenScope scope=transcenEnter(root))
            {return task.apply(first,second);}}
        };
    }
    private static final synchronized void transcenClear()
    {TRANSCEN_LINKS.clear();TRANSCEN_RETIRED.clear();TRANSCEN_CONTEXT.remove();transcenEnabled=false;}

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final int MAX_MAP = 16384;
    private static final int MAX_CHAIN = 4096;
    private static final long REDISCOVER_MS = 60_000L;
    private static final int HIT_FIELD = 1;
    private static final int HIT_HASH_MAP = 2;
    private static final int HIT_CONCURRENT_MAP = 3;
    private static final int HIT_WEAK_MAP = 4;
    private static final int HIT_IDENTITY_MAP = 5;
    private static final int HIT_ARRAY_LIST = 6;
    private static final int HIT_COW_LIST = 7;
    private static final int HIT_LINKED_LIST = 8;
    private static final int HIT_ARRAY_DEQUE = 9;

    private static final Set<UUID> TARGET_UUIDS = ConcurrentHashMap.newKeySet();
    private static final Set<Entity> TARGET_ENTITIES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Object> TARGET_OBJECTS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Object TARGET_SNAP_LOCK = new Object();
    private static volatile Entity[] targetEntitySnapshot = new Entity[0];
    private static volatile Object[] targetObjectSnapshot = new Object[0];

    private static final Map<Class<?>, List<Field>> STATIC_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, List<Slot>> CLASS_STATIC_SLOTS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> WRAPPER_REF_OFFSETS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> CONTAINER_REF_OFFSETS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> OWN_FOREIGN_REF_OFFSETS = new ConcurrentHashMap<>();
    private static volatile Map<String, List<Slot>> EXACT_PKG_CONTAINER_SLOTS = Map.of();

    private static volatile boolean eventBusOffsetsResolved;
    private static long eventBusListenersOffset = -1L;
    private static long eventBusIdOffset = -1L;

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

    private static volatile List<Slot> candidates;
    private static volatile long candidatesAt;
    private static volatile int remainingScrubPasses;
    private static volatile int emptyScrubPasses;
    private static volatile long scanEpoch;
    private static volatile boolean serverTickActive;
    private static volatile boolean clientTickActive;
    private static final ConcurrentLinkedQueue<Object[]> SERVER_COMMIT_QUEUE = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<Object[]> CLIENT_COMMIT_QUEUE = new ConcurrentLinkedQueue<>();
    private static final Object SCAN_WAKE_LOCK = new Object();
    private static final AtomicBoolean SCANNER_STARTED = new AtomicBoolean();
    private static final AtomicBoolean INDEXING = new AtomicBoolean();

    private static final java.util.concurrent.LinkedBlockingQueue<Runnable> INDEX_QUEUE = new java.util.concurrent.LinkedBlockingQueue<>();
    private static final AtomicBoolean INDEXER_STARTED = new AtomicBoolean();
    private static final java.util.concurrent.Executor INDEXER = new java.util.concurrent.Executor() {
        @Override
        public final void execute(Runnable task) {
            if (task == null) return;
            INDEX_QUEUE.offer(task);
            if (INDEXER_STARTED.compareAndSet(false, true)) {
                AliceHotSpot.spawnNativeDaemon("lt-static-index", new Runnable() {
                    @Override
                    public final void run() {
                        while (true) {
                            try {
                                Runnable next = INDEX_QUEUE.take();
                                next.run();
                            } catch (InterruptedException interrupted) {
                                Thread.interrupted();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }, Thread.MIN_PRIORITY);
            }
        }
    };

    private record Slot(Object base, long offset, Class<?> fieldType, String owner, String name)
    {}
    public static final void warmupIndex() {
        if (candidates == null) {
            requestIndex();
        }
    }

    /**
     * Freezes 1-to-1 bidirectional foreign controller POJOs (e.g. non-Entity controller <-> proxy Entity)
     * immediately when the proxy enters its 21-tick forced death tumble so the controller neither moves away
     * nor spawns replacement proxies before final erasure.
     */
    static final void freezeLinkedControllersForTumble(Entity victim, UUID root) {
        if (victim == null || root == null || victim instanceof Player || TranscenHiddenEntities.isAvatar(victim)) return;
        for (Object owner : extractOwnForeignOwners(victim)) {
            for (long off : wrapperRefOffsets(owner.getClass())) {
                if (UNSAFE.getObject(owner, off) == victim) {
                    AvatarAbsoluteKillClass.transcenFreezeController(owner, root);
                    break;
                }
            }
        }
    }

    /**
     * Marks a killed/erased entity, removes it in O(1) from Forge's EventBus,
     * directly scrubs static containers in the victim's exact package with pure-Unsafe structural unlinking,
     * and wakes the dedicated background read-only full-strength scanner.
     */
    public static final void scrubImmediateForVictim(Entity victim) {
        if (victim == null || victim instanceof Player || TranscenHiddenEntities.isAvatar(victim)) return;
        UUID id = safeUuid(victim);
        if (id != null) {
            TARGET_UUIDS.add(id);
        }
        TARGET_ENTITIES.add(victim);

        // O(1) direct removal from MinecraftForge.EVENT_BUS (bypasses unregister hooks).
        scrubEventBusDirect(victim);

        // O(1) 1-hop linked-owner extraction: captures proxy->owner POJOs (e.g. proxy Entity -> non-Entity controller)
        // declared on the victim's own foreign class hierarchy without scanning any other classes.
        List<Object> linkedOwners = extractOwnForeignOwners(victim);
        List<Entity> linkedProxies = null;
        for (Object owner : linkedOwners) {
            TARGET_OBJECTS.add(owner);
            scrubEventBusDirect(owner);
            retireOwnerBossEvents(owner);
            linkedProxies = collectOwnerEntities(owner, victim, linkedProxies);
        }
        refreshTargetSnapshots();

        // O(1) pre-indexed exact-package container scrub: hits static Collection/Map/array registries
        // in the exact package of the victim and its 1-hop linked owner(s) with zero full-JVM scan.
        Map<String, List<Slot>> byPkg = EXACT_PKG_CONTAINER_SLOTS;
        String victimPkg = exactPackageOf(victim.getClass().getName());
        boolean scrubbedPkg = scrubExactPackageSlots(byPkg, victimPkg);
        for (Object owner : linkedOwners) {
            String ownerPkg = exactPackageOf(owner.getClass().getName());
            if (ownerPkg != null && !ownerPkg.equals(victimPkg)) {
                scrubExactPackageSlots(byPkg, ownerPkg);
            }
        }

        // Direct fallback if startup index has not finished populating yet: inspect victim's own static fields.
        if (!scrubbedPkg) {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Class<?> clazz = victim.getClass(); clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
                for (Slot slot : directStaticSlotsOf(clazz)) {
                    try {
                        scrubSlotSync(slot, visited);
                    } catch (Throwable ignored) {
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

        remainingScrubPasses = 3;
        emptyScrubPasses = 0;
        wakeBackgroundScanner();
    }

    private static final boolean ensureEventBusOffsets()
    {
        if (!eventBusOffsetsResolved)
        {
            try
            {
                long listenersOff = -1L;
                long busIdOff = -1L;
                for (Field field : AliceHotSpot.getDeclaredFieldsBypass(EventBus.class))
                {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    String name = field.getName();
                    if ("listeners".equals(name))
                    {
                        listenersOff = UNSAFE.objectFieldOffset(field);
                    } else if ("busID".equals(name))
                    {
                        busIdOff = UNSAFE.objectFieldOffset(field);
                    }
                }
                eventBusListenersOffset = listenersOff;
                eventBusIdOffset = busIdOff;
            } catch (Throwable ignored)
            {
                eventBusListenersOffset = -1L;
                eventBusIdOffset = -1L;
            }
            eventBusOffsetsResolved = true;
        }
        return eventBusListenersOffset >= 0L && eventBusIdOffset >= 0L;
    }

    private static final void scrubEventBusDirect(Object victim)
    {
        if (victim == null) return;
        try
        {
            Object bus = MinecraftForge.EVENT_BUS;
            if (bus instanceof EventBus && ensureEventBusOffsets())
            {
                Object listenersValue = UNSAFE.getObject(bus, eventBusListenersOffset);
                if (listenersValue instanceof ConcurrentHashMap<?, ?>)
                {
                    ConcurrentHashMap<?, ?> listenersMap = (ConcurrentHashMap<?, ?>) listenersValue;
                    int busId = UNSAFE.getInt(bus, eventBusIdOffset);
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
        {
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
                        Object base = UNSAFE.staticFieldBase(field);
                        long offset = UNSAFE.staticFieldOffset(field);
                        out.add(new Slot(base, offset, field.getType(), key.getName(), field.getName()));
                    } catch (Throwable ignored)
                    {
                    }
                }
                return out.isEmpty() ? List.of() : out;
            }
        });
    }

    private static final void enqueue(UUID id, Entity victim) {
        if (victim instanceof Player || TranscenHiddenEntities.isAvatar(victim)) return;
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

    static final void clearTargets() {
        TARGET_UUIDS.clear();
        TARGET_ENTITIES.clear();
        TARGET_OBJECTS.clear();
        targetEntitySnapshot = new Entity[0];
        targetObjectSnapshot = new Object[0];
        remainingScrubPasses = 0;
        emptyScrubPasses = 0;
        SERVER_COMMIT_QUEUE.clear();
        CLIENT_COMMIT_QUEUE.clear();
    }

    /** Server-thread commit step (<0.05ms): applies pre-located hits via pure-Unsafe structural unlinking. */
    static final void tickScrub() {
        serverTickActive = true;
        drainCommitQueue(SERVER_COMMIT_QUEUE, 128);
    }

    /** Client-thread commit step (<0.02ms): applies client-owned hits on the client thread safely. */
    public static final void tickClientScrub() {
        clientTickActive = true;
        drainCommitQueue(CLIENT_COMMIT_QUEUE, 128);
        if (!serverTickActive) {
            drainCommitQueue(SERVER_COMMIT_QUEUE, 128);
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
            } catch (Throwable ignored) {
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
            Object current = UNSAFE.getObject(base, offset);
            if (current == null) return 0;
            if (current == expected || matches(current)) {
                scrubWrapperInPlace(current);
                UNSAFE.putObject(base, offset, null);
                return 1;
            }
            return 0;
        }
        return unlinkRecognizedContainer(hit[1], kind, null);
    }

    private static final void wakeBackgroundScanner() {
        scanEpoch++;
        if (SCANNER_STARTED.compareAndSet(false, true)) {
            AliceHotSpot.spawnNativeDaemon("lt-ref-scrub", new Runnable() {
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
        IdentityHashMap<Object, Boolean> visitedMap = new IdentityHashMap<>(4096);
        Set<Object> visited = Collections.newSetFromMap(visitedMap);
        IdentityHashMap<Object, Boolean> queuedMap = new IdentityHashMap<>(64);
        Set<Object> queuedContainers = Collections.newSetFromMap(queuedMap);
        int[] yieldBox = new int[1];
        while (true) {
            try {
                synchronized (SCAN_WAKE_LOCK) {
                    while (remainingScrubPasses <= 0 || !hasActiveTargets()) {
                        SCAN_WAKE_LOCK.wait(2000L);
                    }
                }
                long startEpoch = scanEpoch;
                long now = System.currentTimeMillis();
                if (candidates == null || now - candidatesAt > REDISCOVER_MS) {
                    buildIndex();
                }
                List<Slot> slots = candidates;
                if (slots == null || slots.isEmpty()) {
                    remainingScrubPasses = 0;
                    clearTargets();
                    continue;
                }
                visited.clear();
                queuedContainers.clear();
                yieldBox[0] = 0;
                int passHits = runBackgroundPass(slots, visited, queuedContainers, yieldBox);
                visited.clear();
                queuedContainers.clear();

                if (passHits == 0) {
                    emptyScrubPasses++;
                } else {
                    emptyScrubPasses = 0;
                }
                remainingScrubPasses--;
                if (remainingScrubPasses <= 0 || emptyScrubPasses >= 2) {
                    synchronized (SCAN_WAKE_LOCK) {
                        if (scanEpoch == startEpoch) {
                            SCAN_WAKE_LOCK.wait(150L);
                        }
                    }
                    if (scanEpoch == startEpoch && SERVER_COMMIT_QUEUE.isEmpty() && CLIENT_COMMIT_QUEUE.isEmpty()) {
                        clearTargets();
                    }
                } else {
                    synchronized (SCAN_WAKE_LOCK) {
                        if (scanEpoch == startEpoch) {
                            SCAN_WAKE_LOCK.wait(500L);
                        }
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.interrupted();
            } catch (Throwable ignored) {
                visited.clear();
                queuedContainers.clear();
            }
        }
    }

    private static final int runBackgroundPass(List<Slot> slots, Set<Object> visited, Set<Object> queuedContainers, int[] yieldBox) {
        int hits = 0;
        int size = slots.size();
        for (int i = 0; i < size; i++) {
            if (!hasActiveTargets()) break;
            if ((i & 0xFF) == 255) {
                Thread.yield();
            }
            Slot slot = slots.get(i);
            try {
                Object value = UNSAFE.getObject(slot.base, slot.offset);
                if (value == null) continue;
                boolean clientSlot = clientTickActive && isClientOwnerName(slot.owner);
                if (matches(value)) {
                    enqueueCommit(clientSlot, new Object[] {Integer.valueOf(HIT_FIELD), slot.base, Long.valueOf(slot.offset), value});
                    hits++;
                } else if (isContainerInternal(value) || !skipClass(value.getClass())) {
                    hits += scanObjectReadOnly(value, 5, visited, queuedContainers, clientSlot, yieldBox);
                }
            } catch (Throwable ignored) {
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

    private static final void requestIndex() {
        if (!INDEXING.compareAndSet(false, true)) return;
        INDEXER.execute(new Runnable() {
            @Override
            public final void run() {
                try {
                    buildIndex();
                } catch (Throwable ignored) {
                } finally {
                    INDEXING.set(false);
                }
            }
        });
    }

    private static final void buildIndex() {
        synchronized (INDEXING) {
            if (candidates != null && System.currentTimeMillis() - candidatesAt <= REDISCOVER_MS) {
                return;
            }
            Class<?>[] classes = TranscenNative.loadedClasses();
            if (classes == null) return;
            List<Slot> out = new ArrayList<>(512);
            Map<String, List<Slot>> byPkg = new HashMap<>(256);
            for (Class<?> type : classes) {
                if (type == null || type.isArray() || type.isPrimitive() || skipClass(type) || UNSAFE.shouldBeInitialized(type)) continue;
                int before = out.size();
                appendStaticSlots(type, out);
                if (out.size() > before) {
                    String pkg = exactPackageOf(type.getName());
                    if (pkg != null) {
                        for (int index = before; index < out.size(); index++) {
                            Slot slot = out.get(index);
                            if (isContainerOrForeignSlot(slot.fieldType)) {
                                List<Slot> pkgSlots = byPkg.get(pkg);
                                if (pkgSlots == null) {
                                    pkgSlots = new ArrayList<>(4);
                                    byPkg.put(pkg, pkgSlots);
                                }
                                pkgSlots.add(slot);
                            }
                        }
                    }
                }
            }
            candidates = out;
            EXACT_PKG_CONTAINER_SLOTS = byPkg;
            candidatesAt = System.currentTimeMillis();
        }
    }

    private static final boolean isContainerOrForeignSlot(Class<?> fieldType) {
        if (fieldType == null || fieldType.isPrimitive() || isPureLeafType(fieldType)) return false;
        if (Collection.class.isAssignableFrom(fieldType) || Map.class.isAssignableFrom(fieldType)) return true;
        if (fieldType.isArray() && !fieldType.getComponentType().isPrimitive()) return true;
        return !skipClass(fieldType);
    }

    private static final boolean isPureLeafType(Class<?> ft) {
        if (ft == null || ft.isPrimitive()) return true;
        if (ft.isArray() && ft.getComponentType().isPrimitive()) return true;
        if (ft.isEnum()) return true;
        if (ft == String.class || ft == Boolean.class || ft == Character.class
                || ft == Byte.class || ft == Short.class || ft == Integer.class
                || ft == Long.class || ft == Float.class || ft == Double.class
                || ft == Class.class || ft == java.util.regex.Pattern.class || ft == Locale.class
                || ft == Method.class || ft == Field.class || ft == Constructor.class
                || ft == MethodHandle.class || ft == MethodType.class
                || ft == net.minecraft.resources.ResourceLocation.class
                || ft == net.minecraft.tags.TagKey.class
                || ft == net.minecraft.sounds.SoundEvent.class
                || ft == net.minecraft.core.BlockPos.class
                || ft == net.minecraft.world.phys.Vec3.class) {
            return true;
        }
        String name = ft.getName();
        return name != null && (name.endsWith(".Logger") || name.equals("java.lang.Void"));
    }

    private static final boolean canHoldEntityOrUuid(Class<?> ft) {
        if (ft == null || ft.isPrimitive() || ft.isArray() || ft.isEnum()) return false;
        if (ft == Object.class || ft == UUID.class || Entity.class.isAssignableFrom(ft) || ft.isAssignableFrom(Entity.class)) {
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

    private static final boolean scrubExactPackageSlots(Map<String, List<Slot>> byPkg, String pkg) {
        if (pkg == null) return false;
        List<Slot> slots = byPkg.get(pkg);
        if (slots == null) {
            slots = indexSingleExactPackage(pkg);
        }
        if (slots == null || slots.isEmpty()) return false;
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Slot slot : slots) {
            try {
                scrubSlotSync(slot, visited);
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    private static final List<Slot> indexSingleExactPackage(String pkg) {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return List.of();
        List<Slot> found = new ArrayList<>(4);
        for (Class<?> type : classes) {
            if (type == null || type.isArray() || type.isPrimitive() || UNSAFE.shouldBeInitialized(type)) continue;
            String name = type.getName();
            if (!name.startsWith(pkg) || name.indexOf('.', pkg.length()) >= 0 || skipClass(type)) continue;
            for (Field field : staticFieldsOf(type)) {
                if (!isContainerOrForeignSlot(field.getType())) continue;
                try {
                    found.add(new Slot(UNSAFE.staticFieldBase(field), UNSAFE.staticFieldOffset(field),
                            field.getType(), name, field.getName()));
                } catch (Throwable ignored) {
                }
            }
        }
        Map<String, List<Slot>> next = new HashMap<>(EXACT_PKG_CONTAINER_SLOTS);
        next.put(pkg, found);
        EXACT_PKG_CONTAINER_SLOTS = next;
        return found;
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
                    for (Field field : AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        Class<?> fieldType = field.getType();
                        if (fieldType.isArray() || skipClass(fieldType)
                                || Map.class.isAssignableFrom(fieldType) || Collection.class.isAssignableFrom(fieldType)
                                || Entity.class.isAssignableFrom(fieldType)) {
                            continue;
                        }
                        try {
                            list.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored) {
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
            Object val = UNSAFE.getObject(victim, offset);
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
            Object val = UNSAFE.getObject(owner, offset);
            if (val instanceof net.minecraft.server.level.ServerBossEvent) {
                net.minecraft.server.level.ServerBossEvent bar = (net.minecraft.server.level.ServerBossEvent) val;
                try {
                    bar.setVisible(false);
                    bar.removeAllPlayers();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static final List<Entity> collectOwnerEntities(Object owner, Entity victim, List<Entity> acc) {
        if (owner == null) return acc;
        String prefix = foreignPackagePrefix(victim.getClass());
        if (prefix == null) return acc;
        for (long offset : wrapperRefOffsets(owner.getClass())) {
            Object val = UNSAFE.getObject(owner, offset);
            if (val instanceof Entity) {
                Entity linkedEntity = (Entity) val;
                if (linkedEntity != victim && !(linkedEntity instanceof Player) && !(TranscenHiddenEntities.isAvatar(linkedEntity))
                        && linkedEntity.getClass().getName().startsWith(prefix)) {
                    UNSAFE.putObject(owner, offset, null);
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
                    Object base = UNSAFE.staticFieldBase(field);
                    long offset = UNSAFE.staticFieldOffset(field);
                    out.add(new Slot(base, offset, field.getType(), type.getName(), field.getName()));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final List<Field> staticFieldsOf(Class<?> type) {
        return STATIC_FIELDS.computeIfAbsent(type, new java.util.function.Function<Class<?>, List<Field>>() {
            @Override
            public final List<Field> apply(Class<?> key) {
                Field[] declared = AliceHotSpot.getDeclaredFieldsBypass(key);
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
            for (Field field : AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                if (!Modifier.isStatic(field.getModifiers()) && name.equals(field.getName())) {
                    try {
                        return UNSAFE.objectFieldOffset(field);
                    } catch (Throwable ignored) {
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
                hmNodeClass = Class.forName("java.util.HashMap$Node");
                hmNodeHashOff = fieldOffsetOrNeg(hmNodeClass, "hash");
                hmNodeKeyOff = fieldOffsetOrNeg(hmNodeClass, "key");
                hmNodeValOff = fieldOffsetOrNeg(hmNodeClass, "value");
                hmNodeNextOff = fieldOffsetOrNeg(hmNodeClass, "next");
            } catch (Throwable ignored) {
            }
            try {
                lhmHeadOff = fieldOffsetOrNeg(LinkedHashMap.class, "head");
                lhmTailOff = fieldOffsetOrNeg(LinkedHashMap.class, "tail");
                lhmEntryClass = Class.forName("java.util.LinkedHashMap$Entry");
                lhmEntryBeforeOff = fieldOffsetOrNeg(lhmEntryClass, "before");
                lhmEntryAfterOff = fieldOffsetOrNeg(lhmEntryClass, "after");
            } catch (Throwable ignored) {
            }
            try {
                chmTableOff = fieldOffsetOrNeg(ConcurrentHashMap.class, "table");
                chmBaseCountOff = fieldOffsetOrNeg(ConcurrentHashMap.class, "baseCount");
                chmNodeClass = Class.forName("java.util.concurrent.ConcurrentHashMap$Node");
                chmNodeHashOff = fieldOffsetOrNeg(chmNodeClass, "hash");
                chmNodeKeyOff = fieldOffsetOrNeg(chmNodeClass, "key");
                chmNodeValOff = fieldOffsetOrNeg(chmNodeClass, "val");
                chmNodeNextOff = fieldOffsetOrNeg(chmNodeClass, "next");
                chmTreeBinClass = Class.forName("java.util.concurrent.ConcurrentHashMap$TreeBin");
                chmTreeBinFirstOff = fieldOffsetOrNeg(chmTreeBinClass, "first");
            } catch (Throwable ignored) {
            }
            try {
                whmTableOff = fieldOffsetOrNeg(WeakHashMap.class, "table");
                whmSizeOff = fieldOffsetOrNeg(WeakHashMap.class, "size");
                Class<?> whmEntryClass = Class.forName("java.util.WeakHashMap$Entry");
                whmEntryValOff = fieldOffsetOrNeg(whmEntryClass, "value");
                whmEntryNextOff = fieldOffsetOrNeg(whmEntryClass, "next");
                refReferentOff = fieldOffsetOrNeg(Reference.class, "referent");
            } catch (Throwable ignored) {
            }
            try {
                ihmTableOff = fieldOffsetOrNeg(IdentityHashMap.class, "table");
                ihmSizeOff = fieldOffsetOrNeg(IdentityHashMap.class, "size");
            } catch (Throwable ignored) {
            }
            try {
                alDataOff = fieldOffsetOrNeg(ArrayList.class, "elementData");
                alSizeOff = fieldOffsetOrNeg(ArrayList.class, "size");
            } catch (Throwable ignored) {
            }
            try {
                cowArrayOff = fieldOffsetOrNeg(CopyOnWriteArrayList.class, "array");
            } catch (Throwable ignored) {
            }
            try {
                llSizeOff = fieldOffsetOrNeg(LinkedList.class, "size");
                llFirstOff = fieldOffsetOrNeg(LinkedList.class, "first");
                llLastOff = fieldOffsetOrNeg(LinkedList.class, "last");
                Class<?> llNodeClass = Class.forName("java.util.LinkedList$Node");
                llNodeItemOff = fieldOffsetOrNeg(llNodeClass, "item");
                llNodeNextOff = fieldOffsetOrNeg(llNodeClass, "next");
                llNodePrevOff = fieldOffsetOrNeg(llNodeClass, "prev");
            } catch (Throwable ignored) {
            }
            try {
                adElemsOff = fieldOffsetOrNeg(ArrayDeque.class, "elements");
                adHeadOff = fieldOffsetOrNeg(ArrayDeque.class, "head");
                adTailOff = fieldOffsetOrNeg(ArrayDeque.class, "tail");
            } catch (Throwable ignored) {
            }
            containerOffsetsReady = true;
        }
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
        return 0;
    }

    private static final boolean matchesAny(Object candidate, Entity extraTarget) {
        if (candidate == null) return false;
        if (matches(candidate)) return true;
        return extraTarget != null && transcenMatchRoot(candidate, extraTarget) != null;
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
        return 0;
    }

    private static final void unlinkLinkedEntry(LinkedHashMap<?, ?> map, Object entry) {
        if (lhmHeadOff < 0L || lhmTailOff < 0L || lhmEntryBeforeOff < 0L || lhmEntryAfterOff < 0L || entry == null) return;
        Object before = UNSAFE.getObject(entry, lhmEntryBeforeOff);
        Object after = UNSAFE.getObject(entry, lhmEntryAfterOff);
        if (before == null) {
            UNSAFE.putObject(map, lhmHeadOff, after);
        } else {
            UNSAFE.putObject(before, lhmEntryAfterOff, after);
        }
        if (after == null) {
            UNSAFE.putObject(map, lhmTailOff, before);
        } else {
            UNSAFE.putObject(after, lhmEntryBeforeOff, before);
        }
        UNSAFE.putObject(entry, lhmEntryBeforeOff, null);
        UNSAFE.putObject(entry, lhmEntryAfterOff, null);
    }

    private static final int unlinkHashMapUnsafe(HashMap<?, ?> map, Entity extraTarget) {
        if (hmTableOff < 0L || hmNodeKeyOff < 0L || hmNodeValOff < 0L || hmNodeNextOff < 0L) return 0;
        Object tableObj = UNSAFE.getObject(map, hmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        boolean isLhm = map instanceof LinkedHashMap;
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) base + (long) b * (long) scale;
            Object head = UNSAFE.getObject(table, bucketOff);
            if (head == null) continue;
            if (head.getClass().getName().endsWith("$TreeNode")) {
                removed += unlinkHashMapTreeBucket(map, isLhm, table, bucketOff, head, extraTarget);
                continue;
            }
            Object prev = null;
            Object cur = head;
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = UNSAFE.getObject(cur, hmNodeNextOff);
                Object key = UNSAFE.getObject(cur, hmNodeKeyOff);
                Object val = UNSAFE.getObject(cur, hmNodeValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    scrubWrapperInPlace(key);
                    scrubWrapperInPlace(val);
                    if (prev == null) {
                        UNSAFE.putObject(table, bucketOff, next);
                    } else {
                        UNSAFE.putObject(prev, hmNodeNextOff, next);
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
            int sz = UNSAFE.getInt(map, hmSizeOff);
            UNSAFE.putInt(map, hmSizeOff, Math.max(0, sz - removed));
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
            Object next = UNSAFE.getObject(cur, hmNodeNextOff);
            Object key = UNSAFE.getObject(cur, hmNodeKeyOff);
            Object val = UNSAFE.getObject(cur, hmNodeValOff);
            if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                scrubWrapperInPlace(key);
                scrubWrapperInPlace(val);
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
            UNSAFE.putObject(table, bucketOff, null);
            return removed;
        }
        Object newHead = null;
        Object newTail = null;
        LinkedHashMap<?, ?> lhm = isLhm ? (LinkedHashMap<?, ?>) map : null;
        for (int i = 0; i < survivors.size(); i++) {
            Object old = survivors.get(i);
            try {
                Object fresh = UNSAFE.allocateInstance(allocClass);
                UNSAFE.putInt(fresh, hmNodeHashOff, UNSAFE.getInt(old, hmNodeHashOff));
                UNSAFE.putObject(fresh, hmNodeKeyOff, UNSAFE.getObject(old, hmNodeKeyOff));
                UNSAFE.putObject(fresh, hmNodeValOff, UNSAFE.getObject(old, hmNodeValOff));
                UNSAFE.putObject(fresh, hmNodeNextOff, null);
                if (isLhm && lhmHeadOff >= 0L && lhmTailOff >= 0L && lhmEntryBeforeOff >= 0L && lhmEntryAfterOff >= 0L) {
                    Object before = UNSAFE.getObject(old, lhmEntryBeforeOff);
                    Object after = UNSAFE.getObject(old, lhmEntryAfterOff);
                    UNSAFE.putObject(fresh, lhmEntryBeforeOff, before);
                    UNSAFE.putObject(fresh, lhmEntryAfterOff, after);
                    if (before == null) {
                        UNSAFE.putObject(lhm, lhmHeadOff, fresh);
                    } else {
                        UNSAFE.putObject(before, lhmEntryAfterOff, fresh);
                    }
                    if (after == null) {
                        UNSAFE.putObject(lhm, lhmTailOff, fresh);
                    } else {
                        UNSAFE.putObject(after, lhmEntryBeforeOff, fresh);
                    }
                    UNSAFE.putObject(old, lhmEntryBeforeOff, null);
                    UNSAFE.putObject(old, lhmEntryAfterOff, null);
                }
                if (newHead == null) {
                    newHead = fresh;
                } else {
                    UNSAFE.putObject(newTail, hmNodeNextOff, fresh);
                }
                newTail = fresh;
            } catch (Throwable ignored) {
                return removed;
            }
        }
        UNSAFE.putObject(table, bucketOff, newHead);
        return removed;
    }

    private static final int unlinkConcurrentHashMapUnsafe(ConcurrentHashMap<?, ?> map, Entity extraTarget) {
        if (chmTableOff < 0L || chmNodeHashOff < 0L || chmNodeKeyOff < 0L || chmNodeValOff < 0L || chmNodeNextOff < 0L) return 0;
        Object tableObj = UNSAFE.getObjectVolatile(map, chmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) base + (long) b * (long) scale;
            Object head = UNSAFE.getObjectVolatile(table, bucketOff);
            if (head == null) continue;
            if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                removed += unlinkConcurrentTreeBin(table, bucketOff, head, extraTarget);
                continue;
            }
            int headHash = UNSAFE.getInt(head, chmNodeHashOff);
            if (headHash < 0) continue;
            Object prev = null;
            Object cur = head;
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = UNSAFE.getObjectVolatile(cur, chmNodeNextOff);
                int curHash = UNSAFE.getInt(cur, chmNodeHashOff);
                if (curHash < 0) {
                    prev = cur;
                    cur = next;
                    continue;
                }
                Object key = UNSAFE.getObject(cur, chmNodeKeyOff);
                Object val = UNSAFE.getObjectVolatile(cur, chmNodeValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    scrubWrapperInPlace(key);
                    scrubWrapperInPlace(val);
                    if (prev == null) {
                        UNSAFE.putObjectVolatile(table, bucketOff, next);
                    } else {
                        UNSAFE.putObjectVolatile(prev, chmNodeNextOff, next);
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
                long oldCount = UNSAFE.getLongVolatile(map, chmBaseCountOff);
                long newCount = oldCount >= removed ? oldCount - removed : 0L;
                if (UNSAFE.compareAndSwapLong(map, chmBaseCountOff, oldCount, newCount)) break;
            }
        }
        return removed;
    }

    private static final int unlinkConcurrentTreeBin(Object[] table, long bucketOff, Object treeBin, Entity extraTarget) {
        if (chmTreeBinFirstOff < 0L || chmNodeClass == null) return 0;
        Object cur = UNSAFE.getObjectVolatile(treeBin, chmTreeBinFirstOff);
        List<Object> survivors = null;
        int removed = 0;
        int guard = 0;
        while (cur != null && guard++ < MAX_CHAIN) {
            Object next = UNSAFE.getObjectVolatile(cur, chmNodeNextOff);
            Object key = UNSAFE.getObject(cur, chmNodeKeyOff);
            Object val = UNSAFE.getObjectVolatile(cur, chmNodeValOff);
            if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                scrubWrapperInPlace(key);
                scrubWrapperInPlace(val);
                removed++;
            } else {
                if (survivors == null) survivors = new ArrayList<>(8);
                survivors.add(cur);
            }
            cur = next;
        }
        if (removed == 0) return 0;
        if (survivors == null || survivors.isEmpty()) {
            UNSAFE.putObjectVolatile(table, bucketOff, null);
            return removed;
        }
        Object newHead = null;
        Object newTail = null;
        for (int i = 0; i < survivors.size(); i++) {
            Object old = survivors.get(i);
            try {
                Object fresh = UNSAFE.allocateInstance(chmNodeClass);
                UNSAFE.putInt(fresh, chmNodeHashOff, UNSAFE.getInt(old, chmNodeHashOff));
                UNSAFE.putObject(fresh, chmNodeKeyOff, UNSAFE.getObject(old, chmNodeKeyOff));
                UNSAFE.putObject(fresh, chmNodeValOff, UNSAFE.getObjectVolatile(old, chmNodeValOff));
                UNSAFE.putObject(fresh, chmNodeNextOff, null);
                if (newHead == null) {
                    newHead = fresh;
                } else {
                    UNSAFE.putObject(newTail, chmNodeNextOff, fresh);
                }
                newTail = fresh;
            } catch (Throwable ignored) {
                return removed;
            }
        }
        UNSAFE.putObjectVolatile(table, bucketOff, newHead);
        return removed;
    }

    private static final int unlinkWeakHashMapUnsafe(WeakHashMap<?, ?> map, Entity extraTarget) {
        if (whmTableOff < 0L || whmEntryValOff < 0L || whmEntryNextOff < 0L || refReferentOff < 0L) return 0;
        Object tableObj = UNSAFE.getObject(map, whmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        int removed = 0;
        for (int b = 0; b < table.length; b++) {
            long bucketOff = (long) base + (long) b * (long) scale;
            Object prev = null;
            Object cur = UNSAFE.getObject(table, bucketOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_CHAIN) {
                Object next = UNSAFE.getObject(cur, whmEntryNextOff);
                Object key = UNSAFE.getObject(cur, refReferentOff);
                Object val = UNSAFE.getObject(cur, whmEntryValOff);
                if (matchesAny(key, extraTarget) || matchesAny(val, extraTarget)) {
                    scrubWrapperInPlace(key);
                    scrubWrapperInPlace(val);
                    if (prev == null) {
                        UNSAFE.putObject(table, bucketOff, next);
                    } else {
                        UNSAFE.putObject(prev, whmEntryNextOff, next);
                    }
                    removed++;
                } else {
                    prev = cur;
                }
                cur = next;
            }
        }
        if (removed > 0 && whmSizeOff >= 0L) {
            int sz = UNSAFE.getInt(map, whmSizeOff);
            UNSAFE.putInt(map, whmSizeOff, Math.max(0, sz - removed));
        }
        return removed;
    }

    private static final int unlinkIdentityHashMapUnsafe(IdentityHashMap<?, ?> map, Entity extraTarget) {
        if (ihmTableOff < 0L) return 0;
        Object tableObj = UNSAFE.getObject(map, ihmTableOff);
        if (!(tableObj instanceof Object[])) return 0;
        Object[] table = (Object[]) tableObj;
        int len = table.length;
        if (len < 2 || (len & 1) != 0) return 0;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        boolean anyHit = false;
        for (int i = 0; i < len; i += 2) {
            Object k = UNSAFE.getObject(table, (long) base + (long) i * (long) scale);
            if (k == null) continue;
            Object v = UNSAFE.getObject(table, (long) base + (long) (i + 1) * (long) scale);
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
            long kOff = (long) base + (long) i * (long) scale;
            long vOff = (long) base + (long) (i + 1) * (long) scale;
            Object k = UNSAFE.getObject(table, kOff);
            if (k == null) continue;
            Object v = UNSAFE.getObject(table, vOff);
            UNSAFE.putObject(table, kOff, null);
            UNSAFE.putObject(table, vOff, null);
            if (matchesAny(k, extraTarget) || matchesAny(v, extraTarget)) {
                scrubWrapperInPlace(k);
                scrubWrapperInPlace(v);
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
            while (UNSAFE.getObject(table, (long) base + (long) idx * (long) scale) != null) {
                idx = idx + 2 < len ? idx + 2 : 0;
            }
            UNSAFE.putObject(table, (long) base + (long) idx * (long) scale, k);
            UNSAFE.putObject(table, (long) base + (long) (idx + 1) * (long) scale, v);
        }
        if (ihmSizeOff >= 0L) {
            UNSAFE.putInt(map, ihmSizeOff, survKeys.size());
        }
        return removed;
    }

    private static final int unlinkArrayListUnsafe(ArrayList<?> list, Entity extraTarget) {
        if (alDataOff < 0L || alSizeOff < 0L) return 0;
        Object dataObj = UNSAFE.getObject(list, alDataOff);
        if (!(dataObj instanceof Object[])) return 0;
        Object[] data = (Object[]) dataObj;
        int sz = UNSAFE.getInt(list, alSizeOff);
        if (sz <= 0) return 0;
        int cap = Math.min(sz, data.length);
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        int write = 0;
        int removed = 0;
        for (int read = 0; read < cap; read++) {
            Object elem = UNSAFE.getObject(data, (long) base + (long) read * (long) scale);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
                removed++;
            } else {
                if (write != read) {
                    UNSAFE.putObject(data, (long) base + (long) write * (long) scale, elem);
                }
                write++;
            }
        }
        if (removed > 0) {
            for (int i = write; i < cap; i++) {
                UNSAFE.putObject(data, (long) base + (long) i * (long) scale, null);
            }
            UNSAFE.putInt(list, alSizeOff, write);
        }
        return removed;
    }

    private static final int unlinkCowListUnsafe(CopyOnWriteArrayList<?> list, Entity extraTarget) {
        if (cowArrayOff < 0L) return 0;
        Object arrObj = UNSAFE.getObjectVolatile(list, cowArrayOff);
        if (!(arrObj instanceof Object[])) return 0;
        Object[] arr = (Object[]) arrObj;
        if (arr.length == 0) return 0;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        int removed = 0;
        for (int i = 0; i < arr.length; i++) {
            Object elem = UNSAFE.getObject(arr, (long) base + (long) i * (long) scale);
            if (elem != null && matchesAny(elem, extraTarget)) {
                removed++;
            }
        }
        if (removed == 0) return 0;
        Object[] next = new Object[arr.length - removed];
        int write = 0;
        for (int i = 0; i < arr.length; i++) {
            Object elem = UNSAFE.getObject(arr, (long) base + (long) i * (long) scale);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
            } else if (write < next.length) {
                next[write++] = elem;
            }
        }
        if (write < next.length) {
            next = Arrays.copyOf(next, write);
        }
        UNSAFE.putObjectVolatile(list, cowArrayOff, next);
        return removed;
    }

    private static final int unlinkLinkedListUnsafe(LinkedList<?> list, Entity extraTarget) {
        if (llFirstOff < 0L || llLastOff < 0L || llSizeOff < 0L || llNodeItemOff < 0L || llNodeNextOff < 0L || llNodePrevOff < 0L) return 0;
        Object cur = UNSAFE.getObject(list, llFirstOff);
        int removed = 0;
        int guard = 0;
        while (cur != null && guard++ < MAX_MAP) {
            Object next = UNSAFE.getObject(cur, llNodeNextOff);
            Object item = UNSAFE.getObject(cur, llNodeItemOff);
            if (item != null && matchesAny(item, extraTarget)) {
                scrubWrapperInPlace(item);
                Object prev = UNSAFE.getObject(cur, llNodePrevOff);
                if (prev == null) {
                    UNSAFE.putObject(list, llFirstOff, next);
                } else {
                    UNSAFE.putObject(prev, llNodeNextOff, next);
                }
                if (next == null) {
                    UNSAFE.putObject(list, llLastOff, prev);
                } else {
                    UNSAFE.putObject(next, llNodePrevOff, prev);
                }
                UNSAFE.putObject(cur, llNodePrevOff, null);
                UNSAFE.putObject(cur, llNodeNextOff, null);
                UNSAFE.putObject(cur, llNodeItemOff, null);
                removed++;
            }
            cur = next;
        }
        if (removed > 0) {
            int sz = UNSAFE.getInt(list, llSizeOff);
            UNSAFE.putInt(list, llSizeOff, Math.max(0, sz - removed));
        }
        return removed;
    }

    private static final int unlinkArrayDequeUnsafe(ArrayDeque<?> deque, Entity extraTarget) {
        if (adElemsOff < 0L || adHeadOff < 0L || adTailOff < 0L) return 0;
        Object elemsObj = UNSAFE.getObject(deque, adElemsOff);
        if (!(elemsObj instanceof Object[])) return 0;
        Object[] elems = (Object[]) elemsObj;
        int cap = elems.length;
        if (cap == 0) return 0;
        int head = UNSAFE.getInt(deque, adHeadOff);
        int tail = UNSAFE.getInt(deque, adTailOff);
        if (head == tail || head < 0 || head >= cap || tail < 0 || tail >= cap) return 0;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        boolean anyHit = false;
        int idx = head;
        int steps = 0;
        while (idx != tail && steps++ < cap) {
            Object elem = UNSAFE.getObject(elems, (long) base + (long) idx * (long) scale);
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
            long off = (long) base + (long) idx * (long) scale;
            Object elem = UNSAFE.getObject(elems, off);
            UNSAFE.putObject(elems, off, null);
            if (elem != null && matchesAny(elem, extraTarget)) {
                scrubWrapperInPlace(elem);
                removed++;
            } else if (elem != null) {
                survivors.add(elem);
            }
            idx = idx + 1 < cap ? idx + 1 : 0;
        }
        for (int i = 0; i < survivors.size(); i++) {
            UNSAFE.putObject(elems, (long) base + (long) i * (long) scale, survivors.get(i));
        }
        UNSAFE.putInt(deque, adHeadOff, 0);
        UNSAFE.putInt(deque, adTailOff, survivors.size() < cap ? survivors.size() : 0);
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
            int base = UNSAFE.arrayBaseOffset(Object[].class);
            int scale = UNSAFE.arrayIndexScale(Object[].class);
            for (int index = 0; index < cap; index++) {
                long offset = (long) base + (long) index * (long) scale;
                Object elem = UNSAFE.getObject(array, offset);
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
        boolean isMapEntry = obj instanceof Map.Entry;
        long[] offsets = containerRefOffsets(cls);
        for (int index = 0; index < offsets.length; index++) {
            long offset = offsets[index];
            Object child = UNSAFE.getObject(obj, offset);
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
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        if (kind == HIT_CONCURRENT_MAP && chmTableOff >= 0L && chmNodeKeyOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L) {
            Object tableObj = UNSAFE.getObjectVolatile(container, chmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object head = UNSAFE.getObjectVolatile(table, (long) base + (long) b * (long) scale);
                if (head == null) continue;
                Object cur;
                if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                    cur = chmTreeBinFirstOff >= 0L ? UNSAFE.getObjectVolatile(head, chmTreeBinFirstOff) : null;
                } else {
                    if (chmNodeHashOff >= 0L && UNSAFE.getInt(head, chmNodeHashOff) < 0) continue;
                    cur = head;
                }
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = UNSAFE.getObject(cur, chmNodeKeyOff);
                    Object val = UNSAFE.getObjectVolatile(cur, chmNodeValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = UNSAFE.getObjectVolatile(cur, chmNodeNextOff);
                }
            }
        } else if (kind == HIT_HASH_MAP && hmTableOff >= 0L && hmNodeKeyOff >= 0L && hmNodeValOff >= 0L && hmNodeNextOff >= 0L) {
            Object tableObj = UNSAFE.getObject(container, hmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object cur = UNSAFE.getObject(table, (long) base + (long) b * (long) scale);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = UNSAFE.getObject(cur, hmNodeKeyOff);
                    Object val = UNSAFE.getObject(cur, hmNodeValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = UNSAFE.getObject(cur, hmNodeNextOff);
                }
            }
        } else if (kind == HIT_WEAK_MAP && whmTableOff >= 0L && whmEntryValOff >= 0L && whmEntryNextOff >= 0L && refReferentOff >= 0L) {
            Object tableObj = UNSAFE.getObject(container, whmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap; b++) {
                Object cur = UNSAFE.getObject(table, (long) base + (long) b * (long) scale);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN) {
                    Object key = UNSAFE.getObject(cur, refReferentOff);
                    Object val = UNSAFE.getObject(cur, whmEntryValOff);
                    if (matches(key) || matches(val)) {
                        directMatched = true;
                    } else if (depth > 0 && val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        hits += scanObjectReadOnly(val, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                    cur = UNSAFE.getObject(cur, whmEntryNextOff);
                }
            }
        } else if (kind == HIT_IDENTITY_MAP && ihmTableOff >= 0L) {
            Object tableObj = UNSAFE.getObject(container, ihmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP * 2);
            for (int i = 0; i + 1 < cap; i += 2) {
                Object k = UNSAFE.getObject(table, (long) base + (long) i * (long) scale);
                if (k == null) continue;
                Object v = UNSAFE.getObject(table, (long) base + (long) (i + 1) * (long) scale);
                if (matches(k) || matches(v)) {
                    directMatched = true;
                } else if (depth > 0 && v != null && (isContainerInternal(v) || !skipClass(v.getClass()))) {
                    hits += scanObjectReadOnly(v, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_ARRAY_LIST && alDataOff >= 0L && alSizeOff >= 0L) {
            Object dataObj = UNSAFE.getObject(container, alDataOff);
            if (!(dataObj instanceof Object[])) return 0;
            Object[] data = (Object[]) dataObj;
            int sz = UNSAFE.getInt(container, alSizeOff);
            int cap = Math.min(Math.min(Math.max(sz, 0), data.length), MAX_MAP);
            for (int i = 0; i < cap; i++) {
                Object elem = UNSAFE.getObject(data, (long) base + (long) i * (long) scale);
                if (elem == null) continue;
                if (matches(elem)) {
                    directMatched = true;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_COW_LIST && cowArrayOff >= 0L) {
            Object arrObj = UNSAFE.getObjectVolatile(container, cowArrayOff);
            if (!(arrObj instanceof Object[])) return 0;
            Object[] arr = (Object[]) arrObj;
            int cap = Math.min(arr.length, MAX_MAP);
            for (int i = 0; i < cap; i++) {
                Object elem = UNSAFE.getObject(arr, (long) base + (long) i * (long) scale);
                if (elem == null) continue;
                if (matches(elem)) {
                    directMatched = true;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    hits += scanObjectReadOnly(elem, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                }
            }
        } else if (kind == HIT_LINKED_LIST && llFirstOff >= 0L && llNodeItemOff >= 0L && llNodeNextOff >= 0L) {
            Object cur = UNSAFE.getObject(container, llFirstOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_MAP) {
                Object item = UNSAFE.getObject(cur, llNodeItemOff);
                if (item != null) {
                    if (matches(item)) {
                        directMatched = true;
                    } else if (depth > 0 && (isContainerInternal(item) || !skipClass(item.getClass()))) {
                        hits += scanObjectReadOnly(item, depth - 1, visited, queuedContainers, clientSlot, yieldBox);
                    }
                }
                cur = UNSAFE.getObject(cur, llNodeNextOff);
            }
        } else if (kind == HIT_ARRAY_DEQUE && adElemsOff >= 0L && adHeadOff >= 0L && adTailOff >= 0L) {
            Object elemsObj = UNSAFE.getObject(container, adElemsOff);
            if (!(elemsObj instanceof Object[])) return 0;
            Object[] elems = (Object[]) elemsObj;
            int cap = elems.length;
            int head = UNSAFE.getInt(container, adHeadOff);
            int tail = UNSAFE.getInt(container, adTailOff);
            if (cap > 0 && head >= 0 && head < cap && tail >= 0 && tail < cap) {
                int idx = head;
                int steps = 0;
                int limit = Math.min(cap, MAX_MAP);
                while (idx != tail && steps++ < limit) {
                    Object elem = UNSAFE.getObject(elems, (long) base + (long) idx * (long) scale);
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
        }
        if (directMatched && queuedContainers.add(container)) {
            enqueueCommit(clientSlot, new Object[] {Integer.valueOf(kind), container});
            hits++;
        }
        return hits;
    }

    /** Synchronous exact-package pure-Unsafe scrubber used right on kill (structural unlinking, zero .iterator()). */
    private static final int scrubSlotSync(Slot slot, Set<Object> visited) {
        Object value = UNSAFE.getObject(slot.base, slot.offset);
        if (value == null) return 0;
        if (matches(value)) {
            scrubWrapperInPlace(value);
            UNSAFE.putObject(slot.base, slot.offset, null);
            return 1;
        }
        if (isContainerInternal(value) || !skipClass(value.getClass())) {
            return scrubObjectUnsafe(value, 5, visited, new int[] {0});
        }
        return 0;
    }

    private static final int scrubObjectUnsafe(Object obj, int depth, Set<Object> visited, int[] budget) {
        if (obj == null || budget[0] >= 4096 || !visited.add(obj)) return 0;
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
            int cap = Math.min(array.length, MAX_MAP);
            int base = UNSAFE.arrayBaseOffset(Object[].class);
            int scale = UNSAFE.arrayIndexScale(Object[].class);
            for (int index = 0; index < cap && budget[0] < 4096; index++) {
                long offset = (long) base + (long) index * (long) scale;
                Object elem = UNSAFE.getObject(array, offset);
                if (elem == null) continue;
                if (matches(elem)) {
                    scrubWrapperInPlace(elem);
                    UNSAFE.putObject(array, offset, null);
                    removed++;
                } else if (depth > 0 && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth - 1, visited, budget);
                }
            }
            return removed;
        }
        Class<?> cls = obj.getClass();
        boolean isMapEntry = obj instanceof Map.Entry;
        long[] offsets = containerRefOffsets(cls);
        for (int index = 0; index < offsets.length && budget[0] < 4096; index++) {
            long offset = offsets[index];
            Object child = UNSAFE.getObject(obj, offset);
            if (child == null) continue;
            if (matches(child)) {
                if (!isMapEntry) {
                    scrubWrapperInPlace(child);
                    UNSAFE.putObject(obj, offset, null);
                    removed++;
                }
            } else if (depth > 0 && (isContainerInternal(child) || !skipClass(child.getClass()))) {
                int nextDepth = (child.getClass() == cls) ? depth : depth - 1;
                removed += scrubObjectUnsafe(child, nextDepth, visited, budget);
            }
        }
        return removed;
    }

    private static final int scrubNestedInContainerUnsafe(Object container, int kind, int depth, Set<Object> visited, int[] budget) {
        ensureContainerOffsets();
        int removed = 0;
        int base = UNSAFE.arrayBaseOffset(Object[].class);
        int scale = UNSAFE.arrayIndexScale(Object[].class);
        if (kind == HIT_CONCURRENT_MAP && chmTableOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L) {
            Object tableObj = UNSAFE.getObjectVolatile(container, chmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap && budget[0] < 4096; b++) {
                Object head = UNSAFE.getObjectVolatile(table, (long) base + (long) b * (long) scale);
                if (head == null) continue;
                Object cur;
                if (chmTreeBinClass != null && chmTreeBinClass.isInstance(head)) {
                    cur = chmTreeBinFirstOff >= 0L ? UNSAFE.getObjectVolatile(head, chmTreeBinFirstOff) : null;
                } else {
                    if (chmNodeHashOff >= 0L && UNSAFE.getInt(head, chmNodeHashOff) < 0) continue;
                    cur = head;
                }
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN && budget[0] < 4096) {
                    Object val = UNSAFE.getObjectVolatile(cur, chmNodeValOff);
                    if (val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        removed += scrubObjectUnsafe(val, depth, visited, budget);
                    }
                    cur = UNSAFE.getObjectVolatile(cur, chmNodeNextOff);
                }
            }
        } else if (kind == HIT_HASH_MAP && hmTableOff >= 0L && hmNodeValOff >= 0L && hmNodeNextOff >= 0L) {
            Object tableObj = UNSAFE.getObject(container, hmTableOff);
            if (!(tableObj instanceof Object[])) return 0;
            Object[] table = (Object[]) tableObj;
            int cap = Math.min(table.length, MAX_MAP);
            for (int b = 0; b < cap && budget[0] < 4096; b++) {
                Object cur = UNSAFE.getObject(table, (long) base + (long) b * (long) scale);
                int guard = 0;
                while (cur != null && guard++ < MAX_CHAIN && budget[0] < 4096) {
                    Object val = UNSAFE.getObject(cur, hmNodeValOff);
                    if (val != null && (isContainerInternal(val) || !skipClass(val.getClass()))) {
                        removed += scrubObjectUnsafe(val, depth, visited, budget);
                    }
                    cur = UNSAFE.getObject(cur, hmNodeNextOff);
                }
            }
        } else if (kind == HIT_ARRAY_LIST && alDataOff >= 0L && alSizeOff >= 0L) {
            Object dataObj = UNSAFE.getObject(container, alDataOff);
            if (!(dataObj instanceof Object[])) return 0;
            Object[] data = (Object[]) dataObj;
            int sz = Math.min(Math.max(UNSAFE.getInt(container, alSizeOff), 0), data.length);
            int cap = Math.min(sz, MAX_MAP);
            for (int i = 0; i < cap && budget[0] < 4096; i++) {
                Object elem = UNSAFE.getObject(data, (long) base + (long) i * (long) scale);
                if (elem != null && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth, visited, budget);
                }
            }
        } else if (kind == HIT_COW_LIST && cowArrayOff >= 0L) {
            Object arrObj = UNSAFE.getObjectVolatile(container, cowArrayOff);
            if (!(arrObj instanceof Object[])) return 0;
            Object[] arr = (Object[]) arrObj;
            int cap = Math.min(arr.length, MAX_MAP);
            for (int i = 0; i < cap && budget[0] < 4096; i++) {
                Object elem = UNSAFE.getObject(arr, (long) base + (long) i * (long) scale);
                if (elem != null && (isContainerInternal(elem) || !skipClass(elem.getClass()))) {
                    removed += scrubObjectUnsafe(elem, depth, visited, budget);
                }
            }
        } else if (kind == HIT_LINKED_LIST && llFirstOff >= 0L && llNodeItemOff >= 0L && llNodeNextOff >= 0L) {
            Object cur = UNSAFE.getObject(container, llFirstOff);
            int guard = 0;
            while (cur != null && guard++ < MAX_MAP && budget[0] < 4096) {
                Object item = UNSAFE.getObject(cur, llNodeItemOff);
                if (item != null && (isContainerInternal(item) || !skipClass(item.getClass()))) {
                    removed += scrubObjectUnsafe(item, depth, visited, budget);
                }
                cur = UNSAFE.getObject(cur, llNodeNextOff);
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
                    for (Field field : AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || isPureLeafType(field.getType())) continue;
                        try {
                            offsets.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored) {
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

    private static final boolean matchesEntityRef(Entity entity) {
        Entity[] snap = targetEntitySnapshot;
        for (int i = 0; i < snap.length; i++) {
            if (snap[i] == entity) return true;
        }
        UUID id = safeUuid(entity);
        return id != null && TARGET_UUIDS.contains(id);
    }

    private static final boolean matches(Object candidate) {
        if (candidate == null) return false;
        Object[] objs = targetObjectSnapshot;
        for (int i = 0; i < objs.length; i++) {
            if (objs[i] == candidate) return true;
        }
        if (candidate instanceof UUID) {
            return TARGET_UUIDS.contains((UUID) candidate);
        }
        if (candidate instanceof Entity) {
            return matchesEntityRef((Entity) candidate);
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
            Object fieldVal = UNSAFE.getObject(candidate, offsets[i]);
            if (fieldVal == null) continue;
            if (fieldVal instanceof UUID && TARGET_UUIDS.contains((UUID) fieldVal)) return true;
            if (fieldVal instanceof Entity && matchesEntityRef((Entity) fieldVal)) return true;
        }
        return false;
    }

    private static final void scrubWrapperInPlace(Object candidate) {
        if (candidate == null || candidate instanceof UUID || candidate instanceof Entity
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>) return;
        Class<?> cls = candidate.getClass();
        if (cls.isArray() || cls.isPrimitive() || skipClass(cls)) return;
        long[] offsets = wrapperRefOffsets(cls);
        for (int i = 0; i < offsets.length; i++) {
            long offset = offsets[i];
            Object fieldVal = UNSAFE.getObject(candidate, offset);
            if (fieldVal instanceof Entity && matchesEntityRef((Entity) fieldVal)) {
                UNSAFE.putObject(candidate, offset, null);
            }
        }
    }

    private static final long[] wrapperRefOffsets(Class<?> cls) {
        return WRAPPER_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>() {
            @Override
            public final long[] apply(Class<?> key) {
                List<Long> offsets = new ArrayList<>(8);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class && !skipClass(clazz); clazz = clazz.getSuperclass()) {
                    for (Field field : AliceHotSpot.getDeclaredFieldsBypass(clazz)) {
                        if (Modifier.isStatic(field.getModifiers()) || !canHoldEntityOrUuid(field.getType())) continue;
                        try {
                            offsets.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored) {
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
        {
        }
        try
        {
            return AvatarAbsoluteKillClass.transcenIdentity(entity);
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    private static final String foreignPackagePrefix(Class<?> cls)
    {
        if (cls == null) return null;
        String name = cls.getName();
        int slash = name.indexOf('/');
        if (slash > 0) name = name.substring(0, slash);
        if (skipClass(cls)) return null;
        int d1 = name.indexOf('.');
        if (d1 <= 0) return null;
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) return name.substring(0, d1 + 1);
        int d3 = name.indexOf('.', d2 + 1);
        return d3 > 0 ? name.substring(0, d3 + 1) : name.substring(0, d2 + 1);
    }

    private static final boolean skipClass(Class<?> cls)
    {
        if (cls == null || cls.isArray() || cls.isPrimitive()) return true;
        String name = cls.getName();
        return name == null || name.contains("$$Lambda")
                || net.minecraft.lessiertranscen.nativecore.InterceptedWhitelist.isTrustedOrOwn(cls);
    }

    // ===== merged from AvatarAbsoluteKillClass =====

    public record TranscenBar(UUID id, net.minecraft.network.chat.Component name, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay)
    {}
    private record BossSlot(long offset, boolean directBar, boolean foreignLink)
    {}
    private record BossAdapter(MethodHandle removeAll, MethodHandle setVisible, MethodHandle getPlayers)
    {}

    private static final Map<LivingEntity, List<TranscenBar>> TRANSCEN_SNAPSHOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Set<BossEvent>> TRANSCEN_EVENTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BossEvent, LivingEntity> BAR_OWNERS = Collections.synchronizedMap(new WeakHashMap<>());

    private static final ClassValue<BossAdapter> TRANSCEN_ADAPTERS = new ClassValue<>()
    {
        @Override
        protected final BossAdapter computeValue(Class<?> cls)
        {
            if (ServerBossEvent.class.isAssignableFrom(cls))
            {
                return new BossAdapter(null, null, null);
            }
            MethodHandles.Lookup lookup = AliceHotSpot.trustedLookup();
            MethodHandle removeAll = null;
            MethodHandle setVisible = null;
            MethodHandle getPlayers = null;
            try
            { removeAll = lookup.findVirtual(cls, "removeAllPlayers", MethodType.methodType(void.class)); } catch (Throwable ignored)
            {}
            try
            { setVisible = lookup.findVirtual(cls, "setVisible", MethodType.methodType(void.class, boolean.class)); } catch (Throwable ignored)
            {}
            try
            { getPlayers = lookup.findVirtual(cls, "getPlayers", MethodType.methodType(Collection.class)); } catch (Throwable ignored)
            {}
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
                for (Field field : AliceHotSpot.getDeclaredFieldsBypass(type))
                {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> fieldType = field.getType();
                    boolean direct = BossEvent.class.isAssignableFrom(fieldType);
                    boolean col = Map.class.isAssignableFrom(fieldType) || Collection.class.isAssignableFrom(fieldType);
                    boolean linked = net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenForeign(fieldType.getName().replace('.', '/'));
                    if (!direct && !col && !linked) continue;
                    try
                    {
                        out.add(new BossSlot(UNSAFE.objectFieldOffset(field), direct, linked));
                    } catch (Throwable ignored)
                    {}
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
            Object value = UNSAFE.getObject(owner, slot.offset);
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
            {}
        }
        return List.of();
    }

    private static final void transcenHide(BossEvent bar)
    {
        try
        { bar.setProgress(0F); } catch (Throwable ignored)
        {}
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
            {}
        }
        if (adapter.setVisible != null)
        {
            try
            { adapter.setVisible.invoke(bar, false); } catch (Throwable ignored)
            {}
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
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenZero(target, views);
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
            Object slotValue = UNSAFE.getObject(target, slot.offset);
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
    private static final Map<Entity,UUID> TRANSCEN_OBJECTS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity,UUID> TRANSCEN_IDENTITIES=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<UUID,List<WeakReference<Entity>>> TRANSCEN_WITNESSES=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID,Map<UUID,Integer>> TRANSCEN_RECEIPTS=new HashMap<>();
    private static final Set<String> TRANSCEN_FAILURES=new HashSet<>();
    private static final ArrayDeque<String> TRANSCEN_EDGES=new ArrayDeque<>();
    private static MinecraftServer transcenServer;
    private static volatile TranscenLedger transcenLedger;
    private static int transcenLastTick=-1,transcenMaintenanceCursor;
    private static boolean transcenCommitting;
    private static final Map<Entity,UUID> TRANSCEN_PENDING=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Set<Entity> TRANSCEN_FINISHED=Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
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
            return lvl != null && lvl.isClientSide && net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenHidden(entity);
        }
        if (!transcenEnabled) return false;
        UUID root = AvatarAbsoluteKillClass.transcenRetiredRoot(value);
        if (root == null) return false;
        TranscenLedger ledger = transcenLedger;
        if (ledger != null && ledger.transcenRoots.containsKey(root)) return true;
        return transcenTerminalId(root, false) != null
                || (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT && transcenTerminalId(root, true) != null);
    }
    public static final TranscenFinalization transcenFinalization(Collection<Entity> entities)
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
    public static final boolean transcenExempt(Entity value)
    {if(value!=null&&AvatarKillselfClass.transcenAllowed(value))return false;return value==null||value instanceof Player||TranscenHiddenEntities.isAvatar(value)||TranscenHiddenEntities.isAnyOwnEntity(value)||net.minecraft.lessiertranscen.nativecore.InterceptedWhitelist.isOwn(value.getClass())||AvatarAbsoluteDamageClass.transcenIgnored(value);}
    private static final synchronized TranscenLedger transcenLedger(ServerLevel world)
    {
        if(transcenServer!=world.getServer())
        {
            transcenServer=world.getServer();TRANSCEN_OBJECTS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();
            transcenLedger=transcenServer.overworld().getDataStorage().computeIfAbsent(
                new java.util.function.Function<CompoundTag,TranscenLedger>()
                {
                    @Override public final TranscenLedger apply(CompoundTag tag)
                    {return TranscenLedger.transcenLoad(tag);}
                },
                new java.util.function.Supplier<TranscenLedger>()
                {
                    @Override public final TranscenLedger get()
                    {return new TranscenLedger();}
                },
                "lessiertranscen_closure");
            net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenEvent("CLOSURE_REPLAY","roots="+transcenLedger.transcenRoots.size());
        }
        return transcenLedger;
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
        TranscenLedger data=transcenLedger(world);UUID existing=TRANSCEN_OBJECTS.get(entity);if(existing!=null)return existing;
        UUID inherited=AvatarAbsoluteKillClass.transcenRoot(entity);if(inherited==null)inherited=AvatarAbsoluteKillClass.TRANSCEN_CONTEXT.get();
        UUID id=inherited!=null&&data.transcenRoots.containsKey(inherited)?inherited:identity;
        TranscenRoot root=data.transcenRoots.computeIfAbsent(id,new java.util.function.Function<UUID,TranscenRoot>()
        {
            @Override public final TranscenRoot apply(UUID key)
            {return new TranscenRoot(entity,admission);}
        });
        root.transcenUuids.add(identity);data.transcenIndex.put(identity,id);
        TRANSCEN_OBJECTS.put(entity,id);AvatarAbsoluteKillClass.transcenBind(entity,id);
        TRANSCEN_WITNESSES.computeIfAbsent(id,new java.util.function.Function<UUID,List<WeakReference<Entity>>>()
        {
            @Override public final List<WeakReference<Entity>> apply(UUID key)
            {return new java.util.concurrent.CopyOnWriteArrayList<>();}
        }).add(new WeakReference<>(entity));
        transcenEdge("mark",id,identity);data.setDirty();return id;
    }
    private static final void transcenSeal(Entity entity)
    {
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return;
        ServerLevel world=(ServerLevel)entity.level();
        TRANSCEN_FINISHED.add(entity);
        UUID root=transcenMark(entity);TranscenRoot record=transcenLedger(world).transcenRoots.get(root);boolean first=record.transcenSealed.add(entity.getUUID());record.transcenTerminal=true;if(!first&&world.getServer().getTickCount()%20!=0)return;
        NetworkPackets.transcenSeal(world,root,entity.getUUID(),entity.getId());
        transcenLedger.setDirty();transcenEdge("seal",root,entity.getUUID());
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
    public static final boolean transcenClosureGate(Object value)
    {
        if(net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isEntityPermanentlyBanned(value)&&value instanceof Entity)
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
                return net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenHidden((Entity) value);
            }
        }
        return transcenRefuse(value);
    }
    public static final boolean transcenStopped(Object value) {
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
        if(id==null)return null;if(client)return net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenRoot(id);
        if(transcenLedger==null)return null;UUID root=transcenLedger.transcenIndex.getOrDefault(id,id);TranscenRoot record=transcenLedger.transcenRoots.get(root);return record!=null&&record.transcenTerminal?root:null;
    }
    static final void transcenRetain()
    {net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenEvent("CLOSURE_RETAINED_AFTER_VISUAL_RESET","roots="+(transcenLedger==null?0:transcenLedger.transcenRoots.size())+" pending="+TRANSCEN_PENDING.size()+"; terminal work continues without allReturn");}
    static final boolean transcenRefuse(Object value)
    {
        if(!(value instanceof Entity))return false;
        Entity entity=(Entity)value;
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return false;
        if(net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isEntityPermanentlyBanned(entity)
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
        if(!transcenCommitting)transcenObserve(entity,id);
        transcenEdge("reject",id,entity.getUUID());return true;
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
        transcenLastTick=server.getTickCount();TranscenLedger data=transcenLedger(server.overworld());if(data.transcenRoots.isEmpty())return;
        List<Map.Entry<Entity,UUID>> observed=new ArrayList<Map.Entry<Entity,UUID>>();
        synchronized(TRANSCEN_PENDING)
        {Iterator<Map.Entry<Entity,UUID>> iterator=TRANSCEN_PENDING.entrySet().iterator();while(iterator.hasNext()&&observed.size()<64)
        {Map.Entry<Entity,UUID> entry=iterator.next();observed.add(Map.entry(entry.getKey(),entry.getValue()));iterator.remove();}}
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
            if(!retired.isEmpty())AvatarAbsoluteKillClass.transcenScan(retired,16);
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
        if(server.getTickCount()%100==0)net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenDetail("CLOSURE_AUDIT","roots="+data.transcenRoots.size()+" witnesses="+witnesses.size()+" receipts="+TRANSCEN_RECEIPTS.size()+" edges="+TRANSCEN_EDGES.size());
    }
    private static final boolean transcenRetained(ServerLevel world,Entity entity)
    {
        int id=entity.getId();UUID uuid=entity.getUUID();return world.entityManager.visibleEntityStorage.byId.get(id)==entity||world.entityManager.visibleEntityStorage.byUuid.get(uuid)==entity||world.entityTickList.active.get(id)==entity||world.entityTickList.passive.get(id)==entity||world.entityTickList.iterated!=null&&world.entityTickList.iterated.get(id)==entity||world.entityManager.knownUuids.contains(uuid)||world.getChunkSource().chunkMap.entityMap.containsKey(id);
    }
    public static final void transcenReceipt(ServerPlayer player,UUID root,UUID target,int mask)
    {
        if(transcenLedger==null)return;TranscenRoot entry=transcenLedger.transcenRoots.get(root);if(entry==null||!entry.transcenUuids.contains(target))return;
        Map<UUID,Integer> targetReceipts=TRANSCEN_RECEIPTS.get(target);
        if(targetReceipts==null)
        {targetReceipts=new HashMap<UUID,Integer>();TRANSCEN_RECEIPTS.put(target,targetReceipts);}
        Integer previous=targetReceipts.put(player.getUUID(),mask);
        if(previous==null||previous!=mask)net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenDetail("CLOSURE_CLIENT_RECEIPT","root="+root+" target="+target+" player="+player.getUUID()+" mask="+mask);
    }
    private static final synchronized void transcenEdge(String kind,UUID root,UUID object)
    {if(TRANSCEN_EDGES.size()>=8192)TRANSCEN_EDGES.removeFirst();TRANSCEN_EDGES.addLast(kind+":"+root+":"+object);}
    private static final String transcenFamily(Entity entity)
    {return entity.getClass().getName().replaceAll("(?i)(?:[/_$](?:0x)?[0-9a-f]{6,}|[_$][0-9]{3,})+$","");}
    private static final String transcenOrigin(Entity entity)
    {try
    {java.security.CodeSource source=entity.getClass().getProtectionDomain().getCodeSource();return source==null||source.getLocation()==null?"":source.getLocation().toExternalForm();}catch(SecurityException failure)
    {transcenFailure("source metadata",failure);return "";}}
    public static final synchronized void transcenFailure(String stage,Throwable failure)
    {if(TRANSCEN_FAILURES.add(stage))net.minecraft.lessiertranscen.nativecore.AvatarDefense1.logToFile("CLOSURE_INCOMPLETE","stage="+stage,failure);}
    private static final void transcenReset(MinecraftServer server)
    {
        if(server!=null)
        {TranscenLedger data=transcenLedger(server.overworld());data.transcenRoots.clear();data.transcenIndex.clear();data.setDirty();}
        TRANSCEN_OBJECTS.clear();TRANSCEN_IDENTITIES.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();TRANSCEN_EDGES.clear();TRANSCEN_PENDING.clear();TRANSCEN_FINISHED.clear();TRANSCEN_ERASED.clear();TRANSCEN_SNAPSHOTS.clear();TRANSCEN_EVENTS.clear();BAR_OWNERS.clear();clearTargets();AvatarAbsoluteKillClass.transcenClear();AvatarAbsoluteKillClass.transcenReset();
    }
    static final void transcenStop()
    {transcenReset(null);transcenServer=null;transcenLedger=null;transcenLastTick=-1;}
    private static final class TranscenRoot
    {
        final Set<UUID> transcenUuids=java.util.concurrent.ConcurrentHashMap.newKeySet(),transcenSealed=java.util.concurrent.ConcurrentHashMap.newKeySet();final String transcenType,transcenDimension,transcenFamily,transcenOrigin;final net.minecraft.world.phys.Vec3 transcenPoint;double transcenRadius=2;final long transcenDeadline,transcenCreated;boolean transcenTerminal,transcenAdmission=true;
        TranscenRoot(Entity entity,boolean admission)
        {transcenAdmission=admission;transcenType=entity.getType().toString();transcenDimension=entity.level().dimension().location().toString();transcenPoint=entity.position();transcenCreated=System.currentTimeMillis();transcenDeadline=transcenCreated+4000;transcenFamily=AvatarAbsoluteKillClass.transcenFamily(entity);transcenOrigin=AvatarAbsoluteKillClass.transcenOrigin(entity);transcenUuids.add(entity.getUUID());}
        TranscenRoot(CompoundTag tag)
        {transcenAdmission=!tag.contains("Admission")||tag.getBoolean("Admission");transcenFamily=tag.getString("Family");transcenOrigin=tag.getString("Origin");transcenCreated=tag.getLong("Created");transcenType=tag.getString("Type");transcenDimension=tag.getString("Dimension");transcenPoint=new net.minecraft.world.phys.Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));transcenRadius=tag.getDouble("Radius");transcenDeadline=tag.getLong("Deadline");transcenTerminal=tag.getBoolean("Terminal");for(Tag value:tag.getList("Objects",8))transcenUuids.add(UUID.fromString(value.getAsString()));}
        private static final CompoundTag transcenSave(TranscenRoot self, UUID id)
        {java.util.Objects.requireNonNull(self);CompoundTag tag=new CompoundTag();tag.putBoolean("Admission",self.transcenAdmission);tag.putString("Family",self.transcenFamily);tag.putString("Origin",self.transcenOrigin);tag.putLong("Created",self.transcenCreated);tag.putUUID("Root",id);tag.putString("Type",self.transcenType);tag.putString("Dimension",self.transcenDimension);tag.putDouble("X",self.transcenPoint.x);tag.putDouble("Y",self.transcenPoint.y);tag.putDouble("Z",self.transcenPoint.z);tag.putDouble("Radius",self.transcenRadius);tag.putLong("Deadline",self.transcenDeadline);tag.putBoolean("Terminal",self.transcenTerminal);ListTag list=new ListTag();for(UUID uuid:self.transcenUuids)list.add(StringTag.valueOf(uuid.toString()));tag.put("Objects",list);return tag;}
    }
    public static final class TranscenLedger extends SavedData
    {
        private final Map<UUID,TranscenRoot> transcenRoots=new java.util.concurrent.ConcurrentHashMap<>();private final Map<UUID,UUID> transcenIndex=new java.util.concurrent.ConcurrentHashMap<>();
        private static final TranscenLedger transcenLoad(CompoundTag tag)
        {TranscenLedger data=new TranscenLedger();for(Tag value:tag.getList("Roots",10))
        {CompoundTag root=(CompoundTag)value;TranscenRoot record=new TranscenRoot(root);UUID id=root.getUUID("Root");data.transcenRoots.put(id,record);for(UUID uuid:record.transcenUuids)data.transcenIndex.put(uuid,id);}return data;}
        public final CompoundTag save(CompoundTag tag)
        {ListTag list=new ListTag();for(Map.Entry<UUID,TranscenRoot> entry:transcenRoots.entrySet())list.add(TranscenRoot.transcenSave(entry.getValue(), entry.getKey()));tag.put("Roots",list);return tag;}
    }

}
