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
        Entity entity=event.getEntity();if(entity instanceof TranscenAvatarContract||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        UUID erased=TRANSCEN_ERASED.get(entity);if(erased!=null&&erased.equals(AvatarAbsoluteKillClass.transcenIdentity(entity)))
        {event.setCanceled(true);entity.removalReason=Entity.RemovalReason.DISCARDED;}
    }
/** Silent manifestation purge: copy each world index once, rather than once per entity. */
    public static final void transcenEraseBatch(ServerLevel world,Collection<Entity> entities)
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
            if(candidate.level()!=world||(!AvatarKillselfClass.transcenAllowed(candidate)&&(candidate instanceof TranscenAvatarContract||candidate instanceof Player||AvatarAbsoluteDamageClass.transcenIgnored(candidate))))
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
    static final void transcenKill(Entity entity)
    {
        if(entity==null||entity instanceof TranscenAvatarContract||entity instanceof Player)return;
        if(entity.level() instanceof ServerLevel&&entity instanceof LivingEntity)
        {
            final ServerLevel server=(ServerLevel)entity.level();
            final LivingEntity living=(LivingEntity)entity;
            server.getServer().execute(new Runnable()
            {
                @Override public void run()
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
            if(entity==null||entity instanceof Player||entity instanceof TranscenAvatarContract)continue;
            victims.add(entity);
            if(entity instanceof LivingEntity)
            {
                final LivingEntity living=(LivingEntity)entity;
                level.getServer().execute(new Runnable()
                {
                    @Override public void run()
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
        {com.mojang.logging.LogUtils.getLogger().warn("Extended entity cleanup failed; continuing replacement-index removal: "+entity.getUUID(),failure);}
    }
    public static final void transcenErase(Entity entity)
    {
        if(entity==null||entity instanceof TranscenAvatarContract||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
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
public static final void transcenDirectErase(Entity entity)
    {
        if(entity instanceof net.minecraft.world.entity.player.Player || entity instanceof TranscenAvatarContract) return;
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
                public void accept(DynamicGameEventListener<?> listener, ServerLevel level)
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
    private static volatile Class<?>[] transcenCatalog=new Class<?>[0];
    private static final ThreadLocal<long[]> TRANSCEN_CURSOR=new ThreadLocal<long[]>()
    {
        @Override protected long[] initialValue()
        {return new long[1];}
    };
    private static long transcenRefresh;
    private static final ThreadLocal<TranscenQueue> TRANSCEN_WORK=new ThreadLocal<TranscenQueue>()
    {
        @Override protected TranscenQueue initialValue()
        {return new TranscenQueue();}
    };
    private static final java.util.concurrent.ConcurrentMap<Field,TranscenAccess> TRANSCEN_ACCESS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.function.Function<Field,TranscenAccess> CREATE_TRANSCEN_ACCESS=new java.util.function.Function<Field,TranscenAccess>()
    {
        @Override public TranscenAccess apply(Field field)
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
        TranscenSearch search=new TranscenSearch(value,target,depth);search.visited.addAll(visited);while(!search.transcenStep())
        {}visited.addAll(search.visited);return search.found;
    }
    public static final int transcenScan(List<Entity> targets,int budget)
    {
        if(targets.isEmpty())return 0;
        long now=System.nanoTime();if(now-transcenRefresh>10_000_000_000L||transcenCatalog.length==0)
        {
            Class<?>[] loaded=TranscenNative.loadedClasses();if(loaded==null)throw new IllegalStateException("Cannot enumerate reference owners");
            List<Class<?>> filtered=new ArrayList<Class<?>>();
            for(Class<?> candidateClass:loaded)
            {if(transcenForeign(candidateClass))filtered.add(candidateClass);}
            transcenCatalog=filtered.toArray(new Class<?>[0]);transcenRefresh=now;
        }
        TranscenQueue queue=TRANSCEN_WORK.get();
        for(int index=0;index<Math.min(budget,targets.size())&&queue.instanceJobs.size()<budget;index++)
        {
            Entity target=targets.get((int)Math.floorMod(queue.instanceCursor++,targets.size()));if(!queue.discovered.add(target.getUUID()))continue;
            TranscenWork work=new TranscenWork(target);work.instance=true;work.ops.add(new TranscenFields(target,target.getClass(),3));queue.instanceJobs.addLast(work);
        }
        if(transcenCatalog.length!=0)for(int index=queue.staticJobs.size();index<budget;index++)
        {
            long pair=TRANSCEN_CURSOR.get()[0]++;Entity target=targets.get((int)Math.floorMod(pair,targets.size()));
            Class<?> owner=transcenCatalog[(int)Math.floorMod(queue.ownerCursor++,transcenCatalog.length)];
            if(TRANSCEN_UNSAFE.shouldBeInitialized(owner))continue;
            TranscenWork work=new TranscenWork(target);work.ops.add(new TranscenFields(null,owner,3));queue.staticJobs.add(work);queue.started++;
        }
        long until=System.nanoTime()+2_000_000L;int removed=0,steps=0;
        while((!queue.staticJobs.isEmpty()||!queue.renderJobs.isEmpty()||!queue.instanceJobs.isEmpty())&&steps++<2048&&System.nanoTime()<until)
        {
            int lane=Math.floorMod(queue.turn++,3);ArrayDeque<TranscenWork> jobs=lane==0?queue.staticJobs:lane==1?queue.renderJobs:queue.instanceJobs;
            if(jobs.isEmpty())jobs=lane==0?queue.renderJobs:lane==1?queue.instanceJobs:queue.staticJobs;
            if(jobs.isEmpty())jobs=lane==0?queue.instanceJobs:lane==1?queue.staticJobs:queue.renderJobs;
            TranscenWork work=jobs.removeFirst();if(!AvatarAbsoluteKillClass.transcenCleanupCandidate(work.target))
            {if(work.rendering)queue.rendering.remove(work.target);continue;}
            TranscenOp op=work.ops.removeFirst();try
            {if(!op.transcenStep(work))work.ops.addLast(op);}catch(RuntimeException|LinkageError failure)
            {AvatarAbsoluteKillClass.transcenFailure("reference slice "+op.getClass().getSimpleName(),failure);}
            removed+=work.removed;work.removed=0;if(!work.ops.isEmpty())jobs.addLast(work);else if(work.rendering)
            {queue.rendering.remove(work.target);queue.renderCompleted++;}else if(work.instance)queue.instanceCompleted++;else queue.completed++;
        }
        if(now-queue.reportAt>=5_000_000_000L)
        {queue.reportAt=now;AvatarDefense1.transcenDetail("CLOSURE_SCAN_PROGRESS","client="+targets.get(0).level().isClientSide+" staticStarted="+queue.started+" staticCompleted="+queue.completed+" staticPending="+queue.staticJobs.size()+" renderCompleted="+queue.renderCompleted+" renderPending="+queue.renderJobs.size()+" instanceCompleted="+queue.instanceCompleted+" instancePending="+queue.instanceJobs.size()+" steps="+steps+" removed="+removed);}
        return removed;
    }
    public static final void transcenReset()
    {TRANSCEN_WORK.remove();}
    private interface TranscenOp
    {boolean transcenStep(TranscenWork work);}
    private static final class TranscenQueue
    {
        final ArrayDeque<TranscenWork> staticJobs=new ArrayDeque<>(),renderJobs=new ArrayDeque<>(),instanceJobs=new ArrayDeque<>();final Set<Entity> rendering=Collections.newSetFromMap(new IdentityHashMap<>());final Set<UUID> discovered=new HashSet<>();
        int turn;long started,completed,renderCompleted,instanceCompleted,reportAt,ownerCursor,instanceCursor;
    }
    private static final class TranscenWork
    {
        final Entity target;final UUID root;final ArrayDeque<TranscenOp> ops=new ArrayDeque<>();final Set<Object> containers=Collections.newSetFromMap(new IdentityHashMap<>());int removed;boolean rendering,instance;
        TranscenWork(Entity target)
        {this.target=target;root=AvatarAbsoluteKillClass.transcenMark(target);}
        private final void transcenContainer(Object value)
        {if(containers.add(value))ops.addLast(new TranscenContainer(value));}
        final void transcenField(Field field,Object holder,int depth)
        {
            // Keep vanilla identity metadata valid for late readers and respawn admission checks.
            if(holder instanceof Entity&&field.getDeclaringClass()==Entity.class&&(field.getType()==UUID.class||field.getType()==String.class||net.minecraft.world.level.Level.class.isAssignableFrom(field.getType())||net.minecraft.world.entity.EntityType.class.isAssignableFrom(field.getType())))return;
            Object value=transcenRead(field,holder);
            UUID terminal=transcenMatchRoot(value,target);
            if(terminal!=null)
            {if(value instanceof Entity)AvatarAbsoluteKillClass.transcenRetireOwner(holder,terminal);transcenWrite(field,holder,null);removed++;}
            else if(value instanceof Map||value instanceof Collection||value instanceof Object[])transcenContainer(value);
            else if(value!=null&&depth>0&&transcenForeign(value.getClass()))ops.addLast(new TranscenFields(value,value.getClass(),depth-1));
        }
    }
    private static final class TranscenFields implements TranscenOp
    {
        final Object holder;final List<Field> fields;final int depth;int at;
        TranscenFields(Object holder,Class<?> type,int depth)
        {this.holder=holder;fields=TRANSCEN_FIELDS.get(type);this.depth=depth;}
        public final boolean transcenStep(TranscenWork work)
        {
            if(at>=fields.size())return true;Field field=fields.get(at++);
            if(Modifier.isStatic(field.getModifiers())==(holder==null))try
            {work.transcenField(field,holder,holder==null?depth+1:depth);}catch(RuntimeException|LinkageError failure)
            {AvatarAbsoluteKillClass.transcenFailure("reference field "+field,failure);}
            return at>=fields.size();
        }
    }
    private record TranscenEntry(Object key,Object value)
    {}
    /** Snapshot creation and each candidate's entire object search are resumable, not just the class loop. */
    private static final class TranscenContainer implements TranscenOp
    {
        final Object container;final ArrayList<TranscenEntry> entries=new ArrayList<>();
        final Set<Object> captured=Collections.newSetFromMap(new IdentityHashMap<>());
        Iterator<?> iterator;boolean gathered;int at,arrayAt;TranscenSearch search;boolean checkingValue;
        TranscenContainer(Object container)
        {this.container=container;if(container instanceof Object[])gathered=true;else iterator=container instanceof Map<?,?>?((Map<?,?>)container).entrySet().iterator():((Collection<?>)container).iterator();}
        public final boolean transcenStep(TranscenWork work)
        {
            if(!gathered)
            {
                try
                {if(iterator.hasNext())
                {Object next=iterator.next();if(next instanceof Map.Entry<?,?>&&container instanceof Map)
                {Map.Entry<?,?> entry=(Map.Entry<?,?>)next;if(captured.add(entry.getKey()))entries.add(new TranscenEntry(entry.getKey(),entry.getValue()));}else entries.add(new TranscenEntry(next,next));return false;}gathered=true;iterator=null;captured.clear();}
                catch(ConcurrentModificationException retry)
                {if(!(container instanceof Map))entries.clear();iterator=container instanceof Map<?,?>?((Map<?,?>)container).entrySet().iterator():((Collection<?>)container).iterator();}return false;
            }
            TranscenEntry entry;
            if(container instanceof Object[])
            {Object[] array=(Object[])container;if(arrayAt>=array.length)return true;entry=new TranscenEntry(arrayAt,array[arrayAt]);}
            else
            {if(at>=entries.size())return true;entry=entries.get(at);}
            // A shared bucket is not owned by every entity inside it. Visit its leaves instead.
            boolean nested=entry.value() instanceof Map||entry.value() instanceof Collection||entry.value() instanceof Object[];
            if(search==null&&nested)
            {
                UUID keyRoot=container instanceof Map?transcenMatchRoot(entry.key(),work.target):null;
                if(keyRoot==null)
                {work.transcenContainer(entry.value());at++;arrayAt++;return false;}
            }
            if(search==null)search=new TranscenSearch(container instanceof Map?entry.key():entry.value(),work.target,4,true);
            if(!search.transcenStep())return false;
            if(!search.found&&container instanceof Map&&!checkingValue)
            {checkingValue=true;search=new TranscenSearch(entry.value(),work.target,4,true);return false;}
            if(search.found)
            {
                Object matched=container instanceof Map&&!checkingValue?entry.key():entry.value();
                if(transcenMatchRoot(matched,work.target)==null&&!transcenExclusiveOwner(matched,search.matchRoot))
                {
                    // The entry owns a shared graph, not just the dead subject. Edit its leaves.
                    if(matched!=null&&!(matched instanceof Entity)&&transcenForeign(matched.getClass()))work.ops.addLast(new TranscenFields(matched,matched.getClass(),4));
                    if(container instanceof Map&&!checkingValue)
                    {checkingValue=true;search=new TranscenSearch(entry.value(),work.target,4,true);return false;}
                    search=null;checkingValue=false;at++;arrayAt++;return false;
                }
            }
            if(search.found)try
            {
                if((entry.value() instanceof Entity&&transcenMatchRoot(entry.value(),work.target)!=null)||transcenExclusiveOwner(entry.value(),search.matchRoot))AvatarAbsoluteKillClass.transcenBind(entry.value(),search.matchRoot);
                if(container instanceof Object[])
                {Object[] array=(Object[])container;if(array[arrayAt]==entry.value())array[arrayAt]=null;work.removed++;}
                else
                {transcenRemove(container,entry.key(),!(container instanceof Map),0,Collections.newSetFromMap(new IdentityHashMap<>()));if(!(container instanceof Map<?,?>)||!((Map<?,?>)container).containsKey(entry.key()))work.removed++;else AvatarAbsoluteKillClass.transcenFailure("guarded map "+container.getClass().getName(),new IllegalStateException("Reference remains after delegate/super removal"));}
            }catch(RuntimeException|LinkageError failure)
            {AvatarAbsoluteKillClass.transcenFailure("reference container "+container.getClass().getName(),failure);}
            search=null;checkingValue=false;at++;arrayAt++;return false;
        }
    }
    private record TranscenNode(Object value,int depth)
    {}
    private static final class TranscenChildren
    {
        final Object source;final int depth;final boolean map;Iterator<?> iterator;int at;List<Field> fields;
        TranscenChildren(Object source,int depth)
        {this.source=source;this.depth=depth;map=source instanceof Map;
            if(map)iterator=((Map<?,?>)source).entrySet().iterator();else if(source instanceof Collection<?>)iterator=((Collection<?>)source).iterator();else if(!(source instanceof Object[]))fields=TRANSCEN_FIELDS.get(source.getClass());}
    }
    private static final class TranscenSearch
    {
        final Entity target;final UUID uuid;final String text;final boolean allTerminal;final ArrayDeque<Object> pending=new ArrayDeque<>();
        final Set<Object> visited=Collections.newSetFromMap(new IdentityHashMap<>());boolean found;UUID matchRoot;
        TranscenSearch(Object value,Entity target,int depth)
        {this(value,target,depth,false);}
        TranscenSearch(Object value,Entity target,int depth,boolean allTerminal)
        {this.target=target;this.allTerminal=allTerminal;uuid=AvatarAbsoluteKillClass.transcenIdentity(target);text=uuid==null?null:uuid.toString();pending.add(new TranscenNode(value,depth));}
        private final boolean transcenStep()
        {
            if(found||pending.isEmpty())return true;Object action=pending.removeLast();
            if(action instanceof TranscenNode)
            {
                TranscenNode node=(TranscenNode)action;
                Object value=node.value();
                if(allTerminal)matchRoot=transcenMatchRoot(value,target);
                else if(value==target||(uuid!=null&&((value instanceof Entity&&uuid.equals(AvatarAbsoluteKillClass.transcenIdentity((Entity)value)))||(value instanceof UUID&&value.equals(uuid))||(value instanceof String&&value.equals(text)))))matchRoot=uuid==null?AvatarAbsoluteKillClass.transcenRoot(target):uuid;
                if(matchRoot!=null)
                {found=true;return true;}
                if(value==null||value instanceof Entity||node.depth()<=0||!visited.add(value))return pending.isEmpty();
                if(value instanceof java.lang.ref.Reference<?>)pending.add(new TranscenNode(((java.lang.ref.Reference<?>)value).get(),node.depth()-1));
                else if(value instanceof Map||value instanceof Collection||value instanceof Object[]||transcenForeign(value.getClass())||value.getClass().isHidden())pending.add(new TranscenChildren(value,node.depth()-1));
            }else if(action instanceof TranscenChildren)
            {
                TranscenChildren children=(TranscenChildren)action;
                try
                {
                    if(children.iterator!=null)
                    {if(children.iterator.hasNext())
                    {Object next=children.iterator.next();pending.add(children);if(children.map)
                    {Map.Entry<?,?> entry=(Map.Entry<?,?>)next;pending.add(new TranscenNode(entry.getValue(),children.depth));pending.add(new TranscenNode(entry.getKey(),children.depth));}else pending.add(new TranscenNode(next,children.depth));}}
                    else if(children.source instanceof Object[])
                    {Object[] values=(Object[])children.source;if(children.at<values.length)
                    {pending.add(children);pending.add(new TranscenNode(values[children.at++],children.depth));}}
                    else if(children.at<children.fields.size())
                    {Field field=children.fields.get(children.at++);pending.add(children);if(!Modifier.isStatic(field.getModifiers()))
                    {Object child=transcenRead(field,children.source);if(allTerminal&&child instanceof Entity)
                    {UUID terminal=transcenMatchRoot(child,target);if(terminal!=null)AvatarAbsoluteKillClass.transcenRetireOwner(children.source,terminal);}pending.add(new TranscenNode(child,children.depth));}}
                }catch(ConcurrentModificationException retry)
                {children.iterator=children.map?((Map<?,?>)children.source).entrySet().iterator():((Collection<?>)children.source).iterator();pending.add(children);}
                catch(RuntimeException|LinkageError failure)
                {AvatarAbsoluteKillClass.transcenFailure("reference search "+children.source.getClass().getName(),failure);}
            }
            return found||pending.isEmpty();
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
        public final boolean transcenStep(TranscenWork work)
        {
            net.minecraftforge.eventbus.api.IEventBus bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
            if(owners==null)
            {try
            {Object obj=transcenRead(net.minecraftforge.eventbus.EventBus.class.getDeclaredField("listeners"),bus);if(!(obj instanceof Map<?,?>))return true;owners=(Map<?,?>)obj;cursor=owners.keySet().iterator();}catch(ReflectiveOperationException failure)
            {throw new IllegalStateException("Cannot inspect Forge render owners",failure);}return false;}
            if(owner==null)
            {
                try
                {if(!cursor.hasNext())return true;Object next=cursor.next();if(next==null||!seen.add(next))return false;
                    Class<?> type=next instanceof Class<?>?(Class<?>)next:next.getClass();if(!transcenForeign(type)||!TRANSCEN_RENDER_TYPES.get(type))return false;owner=next;at=0;
                    if(owner instanceof Class<?>)fields=TRANSCEN_FIELDS.get(type);else search=new TranscenSearch(owner,work.target,4,true);
                }catch(ConcurrentModificationException retry)
                {cursor=owners.keySet().iterator();}return false;
            }
            if(search==null)
            {
                if(at>=fields.size())
                {owner=null;fields=null;return false;}Field field=fields.get(at++);
                if(Modifier.isStatic(field.getModifiers()))try
                {search=new TranscenSearch(transcenRead(field,null),work.target,4,true);}catch(RuntimeException|LinkageError failure)
                {AvatarAbsoluteKillClass.transcenFailure("render reference field "+field,failure);}return false;
            }
            if(!search.transcenStep())return false;
            boolean holds=search.found;UUID searchRoot=search.matchRoot;search=null;
            // Static render listeners serve unrelated living entities too. Retire only a private owner.
            if(holds&&!(owner instanceof Class<?>)&&transcenExclusiveOwner(owner,searchRoot))
            {bus.unregister(owner);AvatarDefense1.transcenDetail("CLOSURE_RENDER_OWNER_REMOVED","owner="+owner.getClass().getName()+" target="+work.target.getUUID());}
            if(holds||!(owner instanceof Class<?>))
            {owner=null;fields=null;}return false;
        }
    }
    static final boolean transcenExclusiveOwner(Object owner,UUID root)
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
    @SuppressWarnings("unchecked") private static final void transcenRemove(Object container,Object key,boolean collection,int depth,Set<Object> visited)
    {
        if(container==null||depth>6||!visited.add(container))return;
        try
        {if(container instanceof Map<?,?>)((Map<?,?>)container).remove(key);else if(container instanceof Collection<?>)((Collection<?>)container).remove(key);}catch(RuntimeException ignored)
        {}
        for(Class<?> type=container.getClass().getSuperclass();type!=null&&type!=Object.class;type=type.getSuperclass())for(Method method:type.getDeclaredMethods())
        {
            if(!method.getName().equals("remove")||Modifier.isStatic(method.getModifiers())||method.getParameterCount()!=1)continue;
            Class<?> parameter=method.getParameterTypes()[0];if(parameter.isPrimitive()||key!=null&&!parameter.isInstance(key))continue;
            try
            {TRANSCEN_LOOKUP.unreflectSpecial(method,container.getClass()).bindTo(container).invokeWithArguments(key);}catch(Throwable ignored)
            {}
        }
        for(Field field:TRANSCEN_FIELDS.get(container.getClass()))if(!Modifier.isStatic(field.getModifiers()))
        {
            Object delegate=transcenRead(field,container);if(collection?delegate instanceof Collection:delegate instanceof Map)transcenRemove(delegate,key,collection,depth+1,visited);
        }
    }
    private static final Object transcenRead(Field field,Object holder)
    {
        return TRANSCEN_ACCESS.computeIfAbsent(field,CREATE_TRANSCEN_ACCESS).transcenGet(holder);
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
        private final Object transcenGet(Object holder)
        {if(getter==null)return TRANSCEN_UNSAFE.getObjectVolatile(shared?base:holder,offset);try
        {return shared?getter.invokeWithArguments():getter.invokeWithArguments(holder);}catch(Throwable failure)
        {throw new IllegalStateException("Cannot inspect reference field "+field,failure);}}
    }
    private static final void transcenWrite(Field field,Object holder,Object value)
    {if(Modifier.isStatic(field.getModifiers()))TRANSCEN_UNSAFE.putObjectVolatile(TRANSCEN_UNSAFE.staticFieldBase(field),TRANSCEN_UNSAFE.staticFieldOffset(field),value);else TRANSCEN_UNSAFE.putObjectVolatile(holder,TRANSCEN_UNSAFE.objectFieldOffset(field),value);}
    private static final boolean transcenForeign(Class<?> type)
    {
        if(type==null||type.isArray()||type.isPrimitive()||type.getClassLoader()==null||type.isHidden())return false;
        String name=type.getName();return !name.startsWith("java.")&&!name.startsWith("javax.")&&!name.startsWith("jdk.")&&!name.startsWith("sun.")&&!name.startsWith("net.minecraft.lessiertranscen.")&&!name.startsWith("net.minecraft.")&&!name.startsWith("com.mojang.")&&!name.startsWith("org.objectweb.")&&!name.startsWith("cpw.mods.");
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
    public static final synchronized void transcenBind(Object value,UUID root)
    {
        if(value==null||root==null||(value instanceof net.minecraft.world.entity.Entity&&AvatarAbsoluteKillClass.transcenExempt((net.minecraft.world.entity.Entity)value)))return;
        if(value instanceof String||value instanceof Number||value instanceof Enum<?>||value instanceof Class<?>||value instanceof UUID||value instanceof Map||value instanceof Collection||value instanceof Object[]||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.world.entity.EntityType<?>||value instanceof net.minecraft.server.MinecraftServer)return;
        transcenEnabled=true;TRANSCEN_TYPES.get(value.getClass()).set(true);
        Reference<?> old;while((old=TRANSCEN_QUEUE.poll())!=null)
        {TRANSCEN_LINKS.remove(old);TRANSCEN_RETIRED.remove(old);}
        TRANSCEN_LINKS.put(new TranscenIdentity(value,true),root);
    }
    public static final UUID transcenRoot(Object value)
    {if(!transcenEnabled||value==null||!TRANSCEN_TYPES.get(value.getClass()).get())return null;synchronized(AvatarAbsoluteKillClass.class)
    {return TRANSCEN_LINKS.get(new TranscenIdentity(value,false));}}
    static final synchronized void transcenRetireOwner(Object owner,UUID root)
    {if(!AvatarAbsoluteKillClass.transcenExclusiveOwner(owner,root))return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    static final synchronized void transcenFreezeController(Object owner,UUID root)
    {if(owner==null||root==null)return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    static final UUID transcenRetiredRoot(Object value)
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
            @Override public void run()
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
            @Override public T call() throws Exception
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
            @Override public T get()
            {try(TranscenScope scope=transcenEnter(root))
            {return task.get();}}
        };
    }
    public static final <T> java.util.function.Consumer<T> transcenConsumer(final java.util.function.Consumer<T> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.Consumer<T>()
        {
            @Override public void accept(T value)
            {try(TranscenScope scope=transcenEnter(root))
            {task.accept(value);}}
        };
    }
    public static final <T,R> java.util.function.Function<T,R> transcenFunction(final java.util.function.Function<T,R> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.Function<T,R>()
        {
            @Override public R apply(T value)
            {try(TranscenScope scope=transcenEnter(root))
            {return task.apply(value);}}
        };
    }
    public static final <T,U> java.util.function.BiConsumer<T,U> transcenBiConsumer(final java.util.function.BiConsumer<T,U> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.BiConsumer<T,U>()
        {
            @Override public void accept(T first,U second)
            {try(TranscenScope scope=transcenEnter(root))
            {task.accept(first,second);}}
        };
    }
    public static final <T,U,R> java.util.function.BiFunction<T,U,R> transcenBiFunction(final java.util.function.BiFunction<T,U,R> task)
    {
        final UUID root=transcenCapture(task);if(root==null||task==null)return task;
        return new java.util.function.BiFunction<T,U,R>()
        {
            @Override public R apply(T first,U second)
            {try(TranscenScope scope=transcenEnter(root))
            {return task.apply(first,second);}}
        };
    }
    public static final synchronized void transcenClear()
    {TRANSCEN_LINKS.clear();TRANSCEN_RETIRED.clear();TRANSCEN_CONTEXT.remove();transcenEnabled=false;}

    // ===== merged from AvatarAbsoluteKillClass =====
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final int MAX_MAP = 16384;
    private static final long REDISCOVER_MS = 60_000L;
    private static final long SLICE_NANOS = 2_000_000L; // 2ms hard budget per tick
    private static final int SLICE_SLOTS = 1024;

    private static final Set<UUID> TARGET_UUIDS = ConcurrentHashMap.newKeySet();
    private static final Set<Entity> TARGET_ENTITIES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Object> TARGET_OBJECTS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<Class<?>, List<Field>> STATIC_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, List<Slot>> CLASS_STATIC_SLOTS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> WRAPPER_REF_OFFSETS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> OWN_FOREIGN_REF_OFFSETS = new ConcurrentHashMap<>();
    private static volatile Map<String, List<Slot>> EXACT_PKG_CONTAINER_SLOTS = Map.of();

    private static volatile boolean eventBusOffsetsResolved;
    private static long eventBusListenersOffset = -1L;
    private static long eventBusIdOffset = -1L;

    private static volatile List<Slot> candidates;
    private static volatile long candidatesAt;
    private static volatile long urgentUntil;
    private static volatile boolean pending;
    private static volatile boolean passActive;
    private static volatile int cursor;
    private static volatile long lastPassDoneMs;
    private static final AtomicBoolean SCRUBBING = new AtomicBoolean();
    private static final AtomicBoolean INDEXING = new AtomicBoolean();

    private static volatile boolean arrayListOffsetsResolved;
    private static long arrayListDataOffset = -1L;
    private static long arrayListSizeOffset = -1L;

    private static final java.util.concurrent.LinkedBlockingQueue<Runnable> INDEX_QUEUE = new java.util.concurrent.LinkedBlockingQueue<>();
    private static final AtomicBoolean INDEXER_STARTED = new AtomicBoolean();
    private static final java.util.concurrent.Executor INDEXER = new java.util.concurrent.Executor()
    {
        @Override
        public void execute(Runnable task)
        {
            if (task == null) return;
            INDEX_QUEUE.offer(task);
            if (INDEXER_STARTED.compareAndSet(false, true))
            {
                AliceHotSpot.spawnNativeDaemon("lt-static-index", new Runnable()
                {
                    @Override
                    public void run()
                    {
                        while (true)
                        {
                            try
                            {
                                Runnable next = INDEX_QUEUE.take();
                                next.run();
                            } catch (InterruptedException interrupted)
                            {
                                Thread.interrupted();
                            } catch (Throwable ignored)
                            {
                            }
                        }
                    }
                }, Thread.MIN_PRIORITY);
            }
        }
    };

    private record Slot(Object base, long offset, Class<?> fieldType, String owner, String name)
    {}
public static final void warmupIndex()
{
        if (candidates == null)
        {
            requestIndex();
        }
    }

    /**
     * Freezes 1-to-1 bidirectional foreign controller POJOs (e.g. non-Entity controller <-> proxy Entity)
     * immediately when the proxy enters its 21-tick forced death tumble so the controller neither moves away
     * nor spawns replacement proxies before final erasure.
     */
    public static final void freezeLinkedControllersForTumble(Entity victim, UUID root)
    {
        if (victim == null || root == null || victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        for (Object owner : extractOwnForeignOwners(victim))
        {
            for (long off : wrapperRefOffsets(owner.getClass()))
            {
                if (UNSAFE.getObject(owner, off) == victim)
                {
                    AvatarAbsoluteKillClass.transcenFreezeController(owner, root);
                    break;
                }
            }
        }
    }

    /**
     * Marks a killed/erased entity, removes it in O(1) from Forge's EventBus,
     * and directly scrubs the static fields declared on the victim's own foreign class hierarchy
     * (sub-microsecond fast path), then schedules the background time-sliced sweep.
     */
    public static final void scrubImmediateForVictim(Entity victim)
    {
        if (victim == null || victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        UUID id = safeUuid(victim);
        if (id != null)
        {
            TARGET_UUIDS.add(id);
        }
        TARGET_ENTITIES.add(victim);

        // O(1) direct removal from MinecraftForge.EVENT_BUS (bypasses unregister hooks).
        scrubEventBusDirect(victim);

        // O(1) 1-hop linked-owner extraction: captures proxy->owner POJOs (e.g. proxy Entity -> non-Entity controller)
        // declared on the victim's own foreign class hierarchy without scanning any other classes.
        List<Object> linkedOwners = extractOwnForeignOwners(victim);
        List<Entity> linkedProxies = null;
        for (Object owner : linkedOwners)
        {
            TARGET_OBJECTS.add(owner);
            scrubEventBusDirect(owner);
            retireOwnerBossEvents(owner);
            linkedProxies = collectOwnerEntities(owner, victim, linkedProxies);
        }

        // O(1) pre-indexed exact-package container scrub (<1us): hits static Collection/Map/array registries
        // in the exact package of the victim and its 1-hop linked owner(s) with zero class scanning.
        Map<String, List<Slot>> byPkg = EXACT_PKG_CONTAINER_SLOTS;
        String victimPkg = exactPackageOf(victim.getClass().getName());
        boolean scrubbedPkg = scrubExactPackageSlots(byPkg, victimPkg);
        for (Object owner : linkedOwners)
        {
            String ownerPkg = exactPackageOf(owner.getClass().getName());
            if (ownerPkg != null && !ownerPkg.equals(victimPkg))
            {
                scrubExactPackageSlots(byPkg, ownerPkg);
            }
        }

        // Direct fallback if startup index has not finished populating yet: inspect victim's own static fields.
        if (!scrubbedPkg)
        {
            for (Class<?> clazz = victim.getClass(); clazz != null && clazz != Object.class && !skipClass(clazz.getName()); clazz = clazz.getSuperclass())
            {
                for (Slot slot : directStaticSlotsOf(clazz))
                {
                    try
                    {
                        scrubSlot(slot);
                    } catch (Throwable ignored)
                    {
                    }
                }
            }
        }

        if (linkedProxies != null)
        {
            for (Entity proxy : linkedProxies)
            {
                if (proxy.level() instanceof net.minecraft.server.level.ServerLevel)
                {
                    AvatarAbsoluteKillClass.transcenErase(proxy);
                }
            }
        }

        long now = System.currentTimeMillis();
        pending = true;
        urgentUntil = Math.max(urgentUntil, now + 15_000L);
        if (candidates == null || now - candidatesAt > REDISCOVER_MS)
        {
            requestIndex();
        }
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
            public List<Slot> apply(Class<?> key)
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

    private static final void enqueue(UUID id, Entity victim)
    {
        if (victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        if (id != null) TARGET_UUIDS.add(id);
        if (victim != null) TARGET_ENTITIES.add(victim);
        long now = System.currentTimeMillis();
        pending = true;
        urgentUntil = Math.max(urgentUntil, now + 15_000L);
        if (candidates == null || now - candidatesAt > REDISCOVER_MS)
        {
            requestIndex();
        }
    }

    static final void clearTargets()
    {
        TARGET_UUIDS.clear();
        TARGET_ENTITIES.clear();
        TARGET_OBJECTS.clear();
        pending = false;
        passActive = false;
        cursor = 0;
    }

    @SubscribeEvent
    public static final void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        tickScrub();
    }

    @SubscribeEvent
    public static final void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        tickScrub();
    }

    public static final void tickScrub()
    {
        if (TARGET_UUIDS.isEmpty() && TARGET_ENTITIES.isEmpty() && TARGET_OBJECTS.isEmpty()) return;
        long now = System.currentTimeMillis();
        long interval = (pending || now < urgentUntil) ? 500L : 5000L;
        if (!passActive && now - lastPassDoneMs < interval)
        {
            return;
        }
        int removed = scrubSlice();
        if (removed == 0 && pending && now > urgentUntil)
        {
            pending = false;
        }
    }

    private static final void requestIndex()
    {
        if (!INDEXING.compareAndSet(false, true)) return;
        INDEXER.execute(new Runnable()
        {
            @Override
            public void run()
            {
                try
                {
                    buildIndex();
                } catch (Throwable ignored)
                {
                } finally
                {
                    INDEXING.set(false);
                }
            }
        });
    }

    private static final void buildIndex()
    {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return;
        List<Slot> out = new ArrayList<>(512);
        Map<String, List<Slot>> byPkg = new HashMap<>(256);
        for (Class<?> type : classes)
        {
            if (type == null || type.isArray() || type.isPrimitive() || skipClass(type.getName())) continue;
            int before = out.size();
            appendStaticSlots(type, out);
            if (out.size() > before)
            {
                String pkg = exactPackageOf(type.getName());
                if (pkg != null)
                {
                    for (int index = before; index < out.size(); index++)
                    {
                        Slot slot = out.get(index);
                        if (isContainerOrForeignSlot(slot.fieldType))
                        {
                            List<Slot> pkgSlots = byPkg.get(pkg);
                            if (pkgSlots == null)
                            {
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

    private static final boolean isContainerOrForeignSlot(Class<?> fieldType)
    {
        if (fieldType == null || fieldType.isPrimitive()) return false;
        if (Collection.class.isAssignableFrom(fieldType) || Map.class.isAssignableFrom(fieldType)) return true;
        if (fieldType.isArray() && !fieldType.getComponentType().isPrimitive()) return true;
        return !skipClass(fieldType.getName());
    }

    private static final String exactPackageOf(String className)
    {
        if (className == null) return null;
        int slash = className.indexOf('/');
        if (slash > 0) className = className.substring(0, slash);
        int dot = className.lastIndexOf('.');
        return dot > 0 ? className.substring(0, dot + 1) : null;
    }

    private static final boolean scrubExactPackageSlots(Map<String, List<Slot>> byPkg, String pkg)
    {
        if (pkg == null) return false;
        List<Slot> slots = byPkg.get(pkg);
        if (slots == null)
        {
            slots = indexSingleExactPackage(pkg);
        }
        if (slots == null || slots.isEmpty()) return false;
        for (Slot slot : slots)
        {
            try
            {
                scrubSlot(slot);
            } catch (Throwable ignored)
            {
            }
        }
        return true;
    }

    private static final List<Slot> indexSingleExactPackage(String pkg)
    {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return List.of();
        List<Slot> found = new ArrayList<>(4);
        for (Class<?> type : classes)
        {
            if (type == null || type.isArray() || type.isPrimitive()) continue;
            String name = type.getName();
            if (!name.startsWith(pkg) || name.indexOf('.', pkg.length()) >= 0 || skipClass(name)) continue;
            for (Field field : staticFieldsOf(type))
            {
                if (!isContainerOrForeignSlot(field.getType())) continue;
                try
                {
                    found.add(new Slot(UNSAFE.staticFieldBase(field), UNSAFE.staticFieldOffset(field),
                            field.getType(), name, field.getName()));
                } catch (Throwable ignored)
                {
                }
            }
        }
        Map<String, List<Slot>> next = new HashMap<>(EXACT_PKG_CONTAINER_SLOTS);
        next.put(pkg, found);
        EXACT_PKG_CONTAINER_SLOTS = next;
        return found;
    }

    private static final List<Object> extractOwnForeignOwners(Entity victim)
    {
        Class<?> cls = victim.getClass();
        String victimPrefix = foreignPackagePrefix(cls);
        if (victimPrefix == null) return List.of();
        long[] offsets = OWN_FOREIGN_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>()
        {
            @Override
            public long[] apply(Class<?> key)
            {
                List<Long> list = new ArrayList<>(4);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class && !skipClass(clazz.getName()); clazz = clazz.getSuperclass())
                {
                    for (Field field : AliceHotSpot.getDeclaredFieldsBypass(clazz))
                    {
                        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        Class<?> fieldType = field.getType();
                        if (fieldType.isArray() || skipClass(fieldType.getName())
                                || Map.class.isAssignableFrom(fieldType) || Collection.class.isAssignableFrom(fieldType)
                                || Entity.class.isAssignableFrom(fieldType))
                                {
                            continue;
                        }
                        try
                        {
                            list.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored)
                        {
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
        for (long offset : offsets)
        {
            Object val = UNSAFE.getObject(victim, offset);
            if (val == null || val == victim || val instanceof Entity || val instanceof Map<?, ?> || val instanceof Collection<?>)
            {
                continue;
            }
            String valName = val.getClass().getName();
            if (!skipClass(valName) && valName.startsWith(victimPrefix))
            {
                out.add(val);
            }
        }
        return out;
    }

    private static final void retireOwnerBossEvents(Object owner)
    {
        if (owner == null) return;
        for (long offset : wrapperRefOffsets(owner.getClass()))
        {
            Object val = UNSAFE.getObject(owner, offset);
            if (val instanceof net.minecraft.server.level.ServerBossEvent)
            {
                net.minecraft.server.level.ServerBossEvent bar = (net.minecraft.server.level.ServerBossEvent) val;
                try
                {
                    bar.setVisible(false);
                    bar.removeAllPlayers();
                } catch (Throwable ignored)
                {
                }
            }
        }
    }

    private static final List<Entity> collectOwnerEntities(Object owner, Entity victim, List<Entity> acc)
    {
        if (owner == null) return acc;
        String prefix = foreignPackagePrefix(victim.getClass());
        if (prefix == null) return acc;
        for (long offset : wrapperRefOffsets(owner.getClass()))
        {
            Object val = UNSAFE.getObject(owner, offset);
            if (val instanceof Entity)
            {
                Entity linkedEntity = (Entity) val;
                if (linkedEntity != victim && !(linkedEntity instanceof Player) && !(linkedEntity instanceof TranscenAvatarContract)
                        && linkedEntity.getClass().getName().startsWith(prefix))
                        {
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

    private static final List<Slot> collectSlotsForPrefix(String pkgPrefix)
    {
        List<Slot> cached = candidates;
        if (cached != null)
        {
            List<Slot> matched = new ArrayList<>(64);
            for (Slot slot : cached)
            {
                if (slot.owner.startsWith(pkgPrefix))
                {
                    matched.add(slot);
                }
            }
            if (!matched.isEmpty()) return matched;
        }
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return List.of();
        List<Slot> out = new ArrayList<>(64);
        for (Class<?> type : classes)
        {
            if (type == null || type.isArray() || type.isPrimitive()) continue;
            String name = type.getName();
            if (!name.startsWith(pkgPrefix) || skipClass(name)) continue;
            appendStaticSlots(type, out);
        }
        return out;
    }

    private static final void appendStaticSlots(Class<?> type, List<Slot> out)
    {
        try
        {
            for (Field field : staticFieldsOf(type))
            {
                try
                {
                    Object base = UNSAFE.staticFieldBase(field);
                    long offset = UNSAFE.staticFieldOffset(field);
                    out.add(new Slot(base, offset, field.getType(), type.getName(), field.getName()));
                } catch (Throwable ignored)
                {
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    private static final List<Field> staticFieldsOf(Class<?> type)
    {
        return STATIC_FIELDS.computeIfAbsent(type, new java.util.function.Function<Class<?>, List<Field>>()
        {
            @Override
            public List<Field> apply(Class<?> key)
            {
                Field[] declared = AliceHotSpot.getDeclaredFieldsBypass(key);
                if (declared.length == 0) return List.of();
                List<Field> out = new ArrayList<>();
                for (Field field : declared)
                {
                    if (!Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    out.add(field);
                }
                return out.isEmpty() ? List.of() : out;
            }
        });
    }

    private static final int scrubSlice()
    {
        if (!SCRUBBING.compareAndSet(false, true)) return 0;
        int changed = 0;
        try
        {
            List<Slot> slots = candidates;
            if (slots == null)
            {
                requestIndex();
                return 0;
            }
            long now = System.currentTimeMillis();
            if (now - candidatesAt > REDISCOVER_MS)
            {
                requestIndex();
            }
            if (slots.isEmpty())
            {
                passActive = false;
                cursor = 0;
                lastPassDoneMs = now;
                return 0;
            }
            int i = cursor;
            if (i <= 0)
            {
                passActive = true;
            }
            int limit = Math.min(slots.size(), i + SLICE_SLOTS);
            long deadline = System.nanoTime() + SLICE_NANOS;
            for (; i < limit; i++)
            {
                try
                {
                    changed += scrubSlot(slots.get(i));
                } catch (Throwable ignored)
                {
                }
                if ((i & 0x3F) == 63 && System.nanoTime() > deadline)
                {
                    i++;
                    break;
                }
            }
            if (i >= slots.size())
            {
                cursor = 0;
                passActive = false;
                lastPassDoneMs = System.currentTimeMillis();
            } else
            {
                cursor = i;
            }
        } finally
        {
            SCRUBBING.set(false);
        }
        return changed;
    }

    private static final int scrubSlot(Slot slot)
    {
        Object value = UNSAFE.getObject(slot.base, slot.offset);
        if (value == null) return 0;
        if (value instanceof Map<?, ?>)
        {
            return scrubMap(slot, null, -1, (Map<?, ?>) value);
        }
        if (value instanceof Collection<?>)
        {
            return scrubCollection(slot, null, -1, (Collection<?>) value);
        }
        if (value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive())
        {
            return scrubArray(value);
        }
        if (matches(value))
        {
            UNSAFE.putObject(slot.base, slot.offset, null);
            return 1;
        }
        return 0;
    }

    private static final int scrubArray(Object array)
    {
        int removed = 0;
        int length = Array.getLength(array);
        int cap = Math.min(length, MAX_MAP);
        for (int index = 0; index < cap; index++)
        {
            Object elem = Array.get(array, index);
            if (elem == null) continue;
            if (elem instanceof Map<?, ?>)
            {
                removed += scrubMap(null, array, index, (Map<?, ?>) elem);
            } else if (elem instanceof Collection<?>)
            {
                removed += scrubCollection(null, array, index, (Collection<?>) elem);
            } else if (matches(elem))
            {
                try
                {
                    Array.set(array, index, null);
                    removed++;
                } catch (Throwable ignored)
                {
                }
            }
        }
        return removed;
    }

    @SuppressWarnings("unchecked")
    private static final int scrubMap(Slot slot, Object parentArray, int arrayIdx, Map<?, ?> map)
    {
        int initialSize;
        try
        {
            initialSize = map.size();
        } catch (Throwable ignored)
        {
            return 0;
        }
        if (initialSize <= 0 || initialSize > MAX_MAP) return 0;

        int maxSteps = Math.max(16, initialSize * 2 + 8);
        int steps = 0;
        int removed = 0;
        boolean needsReplace = false;
        try
        {
            Iterator<? extends Map.Entry<?, ?>> iterator = map.entrySet().iterator();
            while (iterator.hasNext())
            {
                if (++steps > maxSteps)
                {
                    needsReplace = true;
                    break;
                }
                Map.Entry<?, ?> entry = iterator.next();
                Object key = entry.getKey();
                Object value = entry.getValue();
                if (!matches(key) && !matches(value)) continue;
                scrubWrapperInPlace(value);
                int before = map.size();
                iterator.remove();
                if (map.size() >= before)
                {
                    needsReplace = true;
                    break;
                }
                removed++;
            }
            if (!needsReplace)
            {
                for (Map.Entry<?, ?> entry : snapshotEntries(map))
                {
                    if (matches(entry.getKey()) || matches(entry.getValue()))
                    {
                        needsReplace = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored)
        {
            needsReplace = true;
        }

        if (needsReplace)
        {
            if (map instanceof Int2ObjectMap<?>)
            {
                Int2ObjectMap<?> intMap = (Int2ObjectMap<?>) map;
                List<Int2ObjectMap.Entry<?>> entries = snapshotIntEntries(intMap);
                int matchedCount = 0;
                for (Int2ObjectMap.Entry<?> entry : entries)
                {
                    if (matches(entry.getValue()))
                    {
                        scrubWrapperInPlace(entry.getValue());
                        matchedCount++;
                    }
                }
                if (matchedCount > 0)
                {
                    Int2ObjectMap<Object> clean = intMap instanceof Int2ObjectLinkedOpenHashMap<?>
                            ? new Int2ObjectLinkedOpenHashMap<>(Math.max(16, entries.size()))
                            : new Int2ObjectOpenHashMap<>(Math.max(16, entries.size()));
                    for (Int2ObjectMap.Entry<?> entry : entries)
                    {
                        if (!matches(entry.getValue())) clean.put(entry.getIntKey(), entry.getValue());
                    }
                    if (writeBack(slot, parentArray, arrayIdx, clean))
                    {
                        removed = Math.max(removed, matchedCount);
                    }
                }
            } else
            {
                List<Map.Entry<?, ?>> entries = snapshotEntries(map);
                int matchedCount = 0;
                for (Map.Entry<?, ?> entry : entries)
                {
                    if (matches(entry.getKey()) || matches(entry.getValue()))
                    {
                        scrubWrapperInPlace(entry.getValue());
                        matchedCount++;
                    }
                }
                if (matchedCount > 0)
                {
                    Map<Object, Object> clean = newCanonicalMap(map, entries);
                    for (Map.Entry<?, ?> entry : entries)
                    {
                        Object key = entry.getKey();
                        Object value = entry.getValue();
                        if (matches(key) || matches(value)) continue;
                        if (clean instanceof ConcurrentMap && (key == null || value == null)) continue;
                        clean.put(key, value);
                    }
                    if (writeBack(slot, parentArray, arrayIdx, clean))
                    {
                        removed = Math.max(removed, matchedCount);
                    }
                }
            }
        }
        return removed;
    }

    @SuppressWarnings("unchecked")
    private static final int scrubCollection(Slot slot, Object parentArray, int arrayIdx, Collection<?> collection)
    {
        int initialSize;
        try
        {
            initialSize = collection.size();
        } catch (Throwable ignored)
        {
            return 0;
        }
        if (initialSize <= 0 || initialSize > MAX_MAP) return 0;

        int maxSteps = Math.max(16, initialSize * 2 + 8);
        int steps = 0;
        int removed = 0;
        boolean needsReplace = false;
        try
        {
            Iterator<?> iterator = collection.iterator();
            while (iterator.hasNext())
            {
                if (++steps > maxSteps)
                {
                    needsReplace = true;
                    break;
                }
                Object elem = iterator.next();
                if (!matches(elem)) continue;
                scrubWrapperInPlace(elem);
                int before = collection.size();
                iterator.remove();
                if (collection.size() >= before)
                {
                    needsReplace = true;
                    break;
                }
                removed++;
            }
            if (!needsReplace)
            {
                for (Object elem : snapshotCollection(collection))
                {
                    if (matches(elem))
                    {
                        needsReplace = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored)
        {
            needsReplace = true;
        }

        if (needsReplace)
        {
            if (collection instanceof ArrayList<?>)
            {
                int compacted = compactArrayListInPlace((ArrayList<?>) collection);
                if (compacted > 0)
                {
                    removed = Math.max(removed, compacted);
                    boolean still = false;
                    for (Object elem : snapshotCollection(collection))
                    {
                        if (matches(elem))
                        {
                            still = true;
                            break;
                        }
                    }
                    if (!still) return removed;
                }
            }
            List<Object> elems = snapshotCollection(collection);
            int matchedCount = 0;
            for (Object elem : elems)
            {
                if (matches(elem))
                {
                    scrubWrapperInPlace(elem);
                    matchedCount++;
                }
            }
            if (matchedCount > 0)
            {
                Collection<Object> clean = newCanonicalCollection(collection, elems.size());
                for (Object elem : elems)
                {
                    if (matches(elem) || (clean instanceof ConcurrentLinkedQueue && elem == null)) continue;
                    clean.add(elem);
                }
                if (writeBack(slot, parentArray, arrayIdx, clean))
                {
                    removed = Math.max(removed, matchedCount);
                }
            }
        }
        return removed;
    }

    private static final boolean writeBack(Slot slot, Object parentArray, int arrayIdx, Object replacement)
    {
        if (slot != null)
        {
            if (slot.fieldType.isAssignableFrom(replacement.getClass()))
            {
                UNSAFE.putObject(slot.base, slot.offset, replacement);
                return true;
            }
            return false;
        }
        if (parentArray != null && arrayIdx >= 0)
        {
            try
            {
                Array.set(parentArray, arrayIdx, replacement);
                return true;
            } catch (Throwable ignored)
            {
            }
        }
        return false;
    }

    private static final boolean matches(Object candidate)
    {
        if (candidate == null) return false;
        if (TARGET_OBJECTS.contains(candidate)) return true;
        if (candidate instanceof UUID)
        {
            return TARGET_UUIDS.contains((UUID) candidate);
        }
        if (candidate instanceof Entity)
        {
            Entity entity = (Entity) candidate;
            if (TARGET_ENTITIES.contains(entity)) return true;
            UUID id = safeUuid(entity);
            return id != null && TARGET_UUIDS.contains(id);
        }
        // 1-level wrapper check (e.g. EntityInstance holding serverInstance / clientInstance / uuid)
        Class<?> cls = candidate.getClass();
        String name = cls.getName();
        if (cls.isArray() || cls.isPrimitive() || skipClass(name)
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>
                || candidate instanceof String || candidate instanceof Number || candidate instanceof Boolean)
                {
            return false;
        }
        long[] offsets = wrapperRefOffsets(cls);
        for (long offset : offsets)
        {
            Object fieldVal = UNSAFE.getObject(candidate, offset);
            if (fieldVal == null) continue;
            if (fieldVal instanceof UUID && TARGET_UUIDS.contains((UUID) fieldVal)) return true;
            if (fieldVal instanceof Entity)
            {
                Entity entity = (Entity) fieldVal;
                if (TARGET_ENTITIES.contains(entity)) return true;
                UUID entityId = safeUuid(entity);
                if (entityId != null && TARGET_UUIDS.contains(entityId)) return true;
            }
        }
        return false;
    }

    private static final void scrubWrapperInPlace(Object candidate)
    {
        if (candidate == null || candidate instanceof UUID || candidate instanceof Entity
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>) return;
        Class<?> cls = candidate.getClass();
        if (cls.isArray() || cls.isPrimitive() || skipClass(cls.getName())) return;
        long[] offsets = wrapperRefOffsets(cls);
        for (long offset : offsets)
        {
            Object fieldVal = UNSAFE.getObject(candidate, offset);
            if (fieldVal instanceof Entity)
            {
                Entity entity = (Entity) fieldVal;
                UUID entityId = safeUuid(entity);
                if (TARGET_ENTITIES.contains(entity) || (entityId != null && TARGET_UUIDS.contains(entityId)))
                {
                    UNSAFE.putObject(candidate, offset, null);
                }
            }
        }
    }

    private static final long[] wrapperRefOffsets(Class<?> cls)
    {
        return WRAPPER_REF_OFFSETS.computeIfAbsent(cls, new java.util.function.Function<Class<?>, long[]>()
        {
            @Override
            public long[] apply(Class<?> key)
            {
                List<Long> offsets = new ArrayList<>(8);
                for (Class<?> clazz = key; clazz != null && clazz != Object.class && !skipClass(clazz.getName()); clazz = clazz.getSuperclass())
                {
                    for (Field field : AliceHotSpot.getDeclaredFieldsBypass(clazz))
                    {
                        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                        try
                        {
                            offsets.add(UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored)
                        {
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

    private static final boolean ensureArrayListOffsets()
    {
        if (!arrayListOffsetsResolved)
        {
            try
            {
                Field dataField = ArrayList.class.getDeclaredField("elementData");
                Field sizeField = ArrayList.class.getDeclaredField("size");
                arrayListDataOffset = UNSAFE.objectFieldOffset(dataField);
                arrayListSizeOffset = UNSAFE.objectFieldOffset(sizeField);
            } catch (Throwable ignored)
            {
                arrayListDataOffset = -1L;
                arrayListSizeOffset = -1L;
            }
            arrayListOffsetsResolved = true;
        }
        return arrayListDataOffset >= 0L && arrayListSizeOffset >= 0L;
    }

    private static final int compactArrayListInPlace(ArrayList<?> list)
    {
        if (!ensureArrayListOffsets()) return 0;
        Object backing = UNSAFE.getObject(list, arrayListDataOffset);
        if (!(backing instanceof Object[])) return 0;
        Object[] data = (Object[]) backing;
        int size = UNSAFE.getInt(list, arrayListSizeOffset);
        if (size <= 0) return 0;
        int limit = Math.min(size, data.length);
        int write = 0;
        int removed = 0;
        for (int read = 0; read < limit; read++)
        {
            Object elem = data[read];
            if (matches(elem))
            {
                scrubWrapperInPlace(elem);
                removed++;
                continue;
            }
            if (write != read) data[write] = elem;
            write++;
        }
        if (removed > 0)
        {
            for (int index = write; index < limit; index++) data[index] = null;
            UNSAFE.putInt(list, arrayListSizeOffset, write);
        }
        return removed;
    }

    private static final Map<Object, Object> newCanonicalMap(Map<?, ?> original, List<Map.Entry<?, ?>> entries)
    {
        int cap = Math.max(16, entries.size());
        if (original instanceof ConcurrentMap<?, ?>)
        {
            boolean hasNull = false;
            for (Map.Entry<?, ?> entry : entries)
            {
                if (matches(entry.getKey()) || matches(entry.getValue())) continue;
                if (entry.getKey() == null || entry.getValue() == null)
                {
                    hasNull = true;
                    break;
                }
            }
            return hasNull ? new HashMap<>(cap) : new ConcurrentHashMap<>(cap);
        }
        if (original instanceof IdentityHashMap<?, ?>) return new IdentityHashMap<>(cap);
        if (original instanceof LinkedHashMap<?, ?>) return new LinkedHashMap<>(cap);
        return new HashMap<>(cap);
    }

    private static final Collection<Object> newCanonicalCollection(Collection<?> original, int cap)
    {
        int size = Math.max(16, cap);
        if (original instanceof Set<?>)
        {
            return original instanceof LinkedHashSet<?> ? new LinkedHashSet<>(size) : new HashSet<>(size);
        }
        if (original instanceof Queue<?>)
        {
            return original instanceof ConcurrentLinkedQueue<?> ? new ConcurrentLinkedQueue<>() : new ArrayDeque<>(size);
        }
        return original instanceof CopyOnWriteArrayList<?> ? new CopyOnWriteArrayList<>() : new ArrayList<>(size);
    }

    @SuppressWarnings("unchecked")
    private static final List<Int2ObjectMap.Entry<?>> snapshotIntEntries(Int2ObjectMap<?> map)
    {
        for (int attempt = 0; attempt < 3; attempt++)
        {
            try
            {
                return new ArrayList<>((Collection) map.int2ObjectEntrySet());
            } catch (ConcurrentModificationException ignored)
            {
            }
        }
        List<Int2ObjectMap.Entry<?>> out = new ArrayList<>();
        try
        {
            for (Object entry : map.entrySet().toArray())
            {
                if (entry instanceof Int2ObjectMap.Entry<?>)
                {
                    out.add((Int2ObjectMap.Entry<?>) entry);
                } else if (entry instanceof Map.Entry<?, ?>)
                {
                    Map.Entry<?, ?> mapEntry = (Map.Entry<?, ?>) entry;
                    if (mapEntry.getKey() instanceof Integer)
                    {
                        out.add(new AbstractInt2ObjectMap.BasicEntry<>((Integer) mapEntry.getKey(), mapEntry.getValue()));
                    }
                }
            }
        } catch (Throwable ignored)
        {
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final List<Map.Entry<?, ?>> snapshotEntries(Map<?, ?> map)
    {
        for (int attempt = 0; attempt < 3; attempt++)
        {
            try
            {
                return new ArrayList<>((Collection) map.entrySet());
            } catch (ConcurrentModificationException ignored)
            {
            }
        }
        List<Map.Entry<?, ?>> out = new ArrayList<>();
        try
        {
            for (Object entry : map.entrySet().toArray())
            {
                if (entry instanceof Map.Entry<?, ?>) out.add((Map.Entry<?, ?>) entry);
            }
        } catch (Throwable ignored)
        {
        }
        return out;
    }

    private static final List<Object> snapshotCollection(Collection<?> collection)
    {
        for (int attempt = 0; attempt < 3; attempt++)
        {
            try
            {
                return new ArrayList<>(collection);
            } catch (ConcurrentModificationException ignored)
            {
            }
        }
        try
        {
            return Arrays.asList(collection.toArray());
        } catch (Throwable ignored)
        {
            return List.of();
        }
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
        if (skipClass(name)) return null;
        int d1 = name.indexOf('.');
        if (d1 <= 0) return null;
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) return name.substring(0, d1 + 1);
        int d3 = name.indexOf('.', d2 + 1);
        return d3 > 0 ? name.substring(0, d3 + 1) : name.substring(0, d2 + 1);
    }

    private static final boolean skipClass(String name)
    {
        if (name == null) return true;
        return name.contains("$$Lambda")
                || name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.")
                || name.startsWith("net.minecraft.")
                || name.startsWith("net.minecraftforge.")
                || name.startsWith("cpw.mods.")
                || name.startsWith("com.mojang.")
                || name.startsWith("org.objectweb.")
                || name.startsWith("org.lwjgl.")
                || name.startsWith("org.apache.")
                || name.startsWith("org.slf4j.")
                || name.startsWith("io.netty.")
                || name.startsWith("it.unimi.dsi.")
                || name.startsWith("com.google.")
                || name.startsWith("net.minecraft.lessiertranscen.");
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

    static final void transcenRetire(LivingEntity target)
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

    public static final void transcenBossRemember(LivingEntity target)
    {
        Set<BossEvent> bars = transcenFind(target);
        if (bars.isEmpty()) return;
        Set<BossEvent> retained = TRANSCEN_EVENTS.computeIfAbsent(target, new java.util.function.Function<LivingEntity, Set<BossEvent>>()
        {
            @Override
            public Set<BossEvent> apply(LivingEntity key)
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

    public static final float clampProgress(BossEvent bar, float progress)
    {
        if (bar == null || BAR_OWNERS.isEmpty()) return progress;
        LivingEntity owner = BAR_OWNERS.get(bar);
        if (owner == null || owner instanceof TranscenAvatarContract) return progress;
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
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel) || target instanceof TranscenAvatarContract || AvatarAbsoluteDamageClass.transcenIgnored(target)) return;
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
    private static TranscenLedger transcenLedger;
    private static int transcenLastTick=-1,transcenMaintenanceCursor;
    private static boolean transcenCommitting;
    private static final Map<Entity,UUID> TRANSCEN_PENDING=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Set<Entity> TRANSCEN_FINISHED=Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final ThreadLocal<Set<Object>> TRANSCEN_FINALIZING=new ThreadLocal<Set<Object>>()
    {
        @Override protected Set<Object> initialValue()
        {return Collections.newSetFromMap(new IdentityHashMap<>());}
    };
    public static final boolean transcenFinalizing(Object value)
    {
        if(TRANSCEN_FINALIZING.get().contains(value))return true;if(value==null)return false;
        if(value instanceof Entity)
        {Entity entity=(Entity)value;return transcenStopped(entity)||entity.level().isClientSide&&net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenHidden(entity);}
        UUID root=AvatarAbsoluteKillClass.transcenRetiredRoot(value);if(root==null)return false;
        if(transcenLedger!=null&&transcenLedger.transcenRoots.containsKey(root))return true;
        return transcenTerminalId(root,false)!=null||net.minecraftforge.fml.loading.FMLEnvironment.dist==net.minecraftforge.api.distmarker.Dist.CLIENT&&transcenTerminalId(root,true)!=null;
    }
    public static final TranscenFinalization transcenFinalization(Collection<Entity> entities)
    {return new TranscenFinalization(entities);}
    public static final class TranscenFinalization implements AutoCloseable
    {
        private final Set<Object> transcenPrevious=TRANSCEN_FINALIZING.get();
        private TranscenFinalization(Collection<Entity> entities)
        {Set<Object> values=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());values.addAll(transcenPrevious);for(Entity entity:entities)
        {values.add(entity);values.add(entity.levelCallback);}TRANSCEN_FINALIZING.set(values);}
        public final void close()
        {TRANSCEN_FINALIZING.set(transcenPrevious);}
    }
static final UUID transcenIdentity(Entity entity)
{
        UUID current=entity.getUUID();if(current==null)current=entity.uuid;
        if(current!=null)
        {TRANSCEN_IDENTITIES.putIfAbsent(entity,current);return current;}
        UUID captured=TRANSCEN_IDENTITIES.get(entity);if(captured!=null)entity.uuid=captured;return captured;
    }
    public static final boolean transcenExempt(Entity value)
    {if(value!=null&&AvatarKillselfClass.transcenAllowed(value))return false;return value==null||value instanceof Player||value instanceof TranscenAvatarContract||TranscenHiddenEntities.isAnyOwnEntity(value)||value.getClass().getName().startsWith("net.minecraft.lessiertranscen.")||AvatarAbsoluteDamageClass.transcenIgnored(value);}
    private static final synchronized TranscenLedger transcenLedger(ServerLevel world)
    {
        if(transcenServer!=world.getServer())
        {
            transcenServer=world.getServer();TRANSCEN_OBJECTS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();
            transcenLedger=transcenServer.overworld().getDataStorage().computeIfAbsent(
                new java.util.function.Function<CompoundTag,TranscenLedger>()
                {
                    @Override public TranscenLedger apply(CompoundTag tag)
                    {return TranscenLedger.transcenLoad(tag);}
                },
                new java.util.function.Supplier<TranscenLedger>()
                {
                    @Override public TranscenLedger get()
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
    static final UUID transcenMarkPurge(Entity entity)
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
            @Override public TranscenRoot apply(UUID key)
            {return new TranscenRoot(entity,admission);}
        });
        root.transcenUuids.add(identity);data.transcenIndex.put(identity,id);
        TRANSCEN_OBJECTS.put(entity,id);AvatarAbsoluteKillClass.transcenBind(entity,id);
        TRANSCEN_WITNESSES.computeIfAbsent(id,new java.util.function.Function<UUID,List<WeakReference<Entity>>>()
        {
            @Override public List<WeakReference<Entity>> apply(UUID key)
            {return new java.util.concurrent.CopyOnWriteArrayList<>();}
        }).add(new WeakReference<>(entity));
        transcenEdge("mark",id,identity);data.setDirty();return id;
    }
    public static final void transcenSeal(Entity entity)
    {
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return;
        ServerLevel world=(ServerLevel)entity.level();
        TRANSCEN_FINISHED.add(entity);
        UUID root=transcenMark(entity);TranscenRoot record=transcenLedger(world).transcenRoots.get(root);boolean first=record.transcenSealed.add(entity.getUUID());record.transcenTerminal=true;if(!first&&world.getServer().getTickCount()%20!=0)return;
        NetworkPackets.transcenSeal(world,root,entity.getUUID(),entity.getId());
        transcenLedger.setDirty();transcenEdge("seal",root,entity.getUUID());
    }
    public static final void transcenObserve(Object value,UUID root)
    {
        if(!(value instanceof Entity))return;
        Entity entity=(Entity)value;
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel)||root==null)return;
        if(entity.getUUID()==null||transcenFinalizing(entity))return;
        // Coalesce observations; never recursively submit more tasks to the server event loop.
        TRANSCEN_PENDING.putIfAbsent(entity,root);
    }
    public static final boolean transcenClosureGate(Object value)
    {return value instanceof Entity&&((Entity)value).level().isClientSide?net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenHidden((Entity)value):transcenRefuse(value);}
    public static final boolean transcenStopped(Object value)
    {if(!(value instanceof Entity)||transcenExempt((Entity)value)||transcenLedger==null)return false;UUID id=TRANSCEN_OBJECTS.get((Entity)value);TranscenRoot root=id==null?null:transcenLedger.transcenRoots.get(id);return root!=null&&root.transcenTerminal;}
    static final UUID transcenTerminalId(UUID id,boolean client)
    {
        if(id==null)return null;if(client)return net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenRoot(id);
        if(transcenLedger==null)return null;UUID root=transcenLedger.transcenIndex.getOrDefault(id,id);TranscenRoot record=transcenLedger.transcenRoots.get(root);return record!=null&&record.transcenTerminal?root:null;
    }
    static final void transcenRetain()
    {net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenEvent("CLOSURE_RETAINED_AFTER_VISUAL_RESET","roots="+(transcenLedger==null?0:transcenLedger.transcenRoots.size())+" pending="+TRANSCEN_PENDING.size()+"; terminal work continues without allReturn");}
    public static final boolean transcenRefuse(Object value)
    {
        if(!(value instanceof Entity))return false;
        Entity entity=(Entity)value;
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel))return false;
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
    static final List<Entity> transcenWitnesses()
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
    static final boolean transcenCleanupCandidate(Entity entity)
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
    public static final void transcenTick(MinecraftServer server)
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
    {if(TRANSCEN_FAILURES.add(stage))com.mojang.logging.LogUtils.getLogger().warn("Closure stage incomplete: "+stage,failure);}
    public static final void transcenReset(MinecraftServer server)
    {
        if(server!=null)
        {TranscenLedger data=transcenLedger(server.overworld());data.transcenRoots.clear();data.transcenIndex.clear();data.setDirty();}
        TRANSCEN_OBJECTS.clear();TRANSCEN_IDENTITIES.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();TRANSCEN_EDGES.clear();TRANSCEN_PENDING.clear();TRANSCEN_FINISHED.clear();TRANSCEN_ERASED.clear();TRANSCEN_SNAPSHOTS.clear();TRANSCEN_EVENTS.clear();BAR_OWNERS.clear();clearTargets();AvatarAbsoluteKillClass.transcenClear();AvatarAbsoluteKillClass.transcenReset();
    }
    public static final void transcenStop()
    {transcenReset(null);transcenServer=null;transcenLedger=null;transcenLastTick=-1;}
    private static final class TranscenRoot
    {
        final Set<UUID> transcenUuids=java.util.concurrent.ConcurrentHashMap.newKeySet(),transcenSealed=java.util.concurrent.ConcurrentHashMap.newKeySet();String transcenType,transcenDimension,transcenFamily,transcenOrigin;net.minecraft.world.phys.Vec3 transcenPoint;double transcenRadius=2;long transcenDeadline,transcenCreated;boolean transcenTerminal,transcenAdmission=true;
        TranscenRoot(Entity entity,boolean admission)
        {transcenAdmission=admission;transcenType=entity.getType().toString();transcenDimension=entity.level().dimension().location().toString();transcenPoint=entity.position();transcenCreated=System.currentTimeMillis();transcenDeadline=transcenCreated+4000;transcenFamily=AvatarAbsoluteKillClass.transcenFamily(entity);transcenOrigin=AvatarAbsoluteKillClass.transcenOrigin(entity);transcenUuids.add(entity.getUUID());}
        TranscenRoot(CompoundTag tag)
        {transcenAdmission=!tag.contains("Admission")||tag.getBoolean("Admission");transcenFamily=tag.getString("Family");transcenOrigin=tag.getString("Origin");transcenCreated=tag.getLong("Created");transcenType=tag.getString("Type");transcenDimension=tag.getString("Dimension");transcenPoint=new net.minecraft.world.phys.Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));transcenRadius=tag.getDouble("Radius");transcenDeadline=tag.getLong("Deadline");transcenTerminal=tag.getBoolean("Terminal");for(Tag value:tag.getList("Objects",8))transcenUuids.add(UUID.fromString(value.getAsString()));}
        final CompoundTag transcenSave(UUID id)
        {CompoundTag tag=new CompoundTag();tag.putBoolean("Admission",transcenAdmission);tag.putString("Family",transcenFamily);tag.putString("Origin",transcenOrigin);tag.putLong("Created",transcenCreated);tag.putUUID("Root",id);tag.putString("Type",transcenType);tag.putString("Dimension",transcenDimension);tag.putDouble("X",transcenPoint.x);tag.putDouble("Y",transcenPoint.y);tag.putDouble("Z",transcenPoint.z);tag.putDouble("Radius",transcenRadius);tag.putLong("Deadline",transcenDeadline);tag.putBoolean("Terminal",transcenTerminal);ListTag list=new ListTag();for(UUID uuid:transcenUuids)list.add(StringTag.valueOf(uuid.toString()));tag.put("Objects",list);return tag;}
    }
    public static final class TranscenLedger extends SavedData
    {
        private final Map<UUID,TranscenRoot> transcenRoots=new java.util.concurrent.ConcurrentHashMap<>();private final Map<UUID,UUID> transcenIndex=new java.util.concurrent.ConcurrentHashMap<>();
        private static final TranscenLedger transcenLoad(CompoundTag tag)
        {TranscenLedger data=new TranscenLedger();for(Tag value:tag.getList("Roots",10))
        {CompoundTag root=(CompoundTag)value;TranscenRoot record=new TranscenRoot(root);UUID id=root.getUUID("Root");data.transcenRoots.put(id,record);for(UUID uuid:record.transcenUuids)data.transcenIndex.put(uuid,id);}return data;}
        public final CompoundTag save(CompoundTag tag)
        {ListTag list=new ListTag();for(Map.Entry<UUID,TranscenRoot> entry:transcenRoots.entrySet())list.add(entry.getValue().transcenSave(entry.getKey()));tag.put("Roots",list);return tag;}
    }

}
