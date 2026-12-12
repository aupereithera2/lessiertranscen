package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect;
import net.minecraft.lessiertranscen.nativecore.AvatarDefense1;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Captured identities plus separate repair steps for indexes, sections, ticking and tracking. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class AvatarRessurectClass
{
    private static final Map<Zombie,TranscenRecord> TRANSCEN_RECORDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<EntityTickList,Level> TRANSCEN_TICK_WORLDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Zombie,Long> TRANSCEN_TICKED_STEP=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Zombie,Long> TRANSCEN_TICKED_WALL=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final ThreadLocal<Boolean> TRANSCEN_REPAIR=new ThreadLocal<Boolean>()
    {
        @Override protected final Boolean initialValue()
        {return Boolean.FALSE;}
    };
    private static final ThreadLocal<Boolean> TRANSCEN_FORCE_TICK=new ThreadLocal<Boolean>()
    {
        @Override protected final Boolean initialValue()
        {return Boolean.FALSE;}
    };
    private static final BiPredicate<Integer,Entity> PROTECTED_ID_ENTITY=new BiPredicate<Integer,Entity>()
    {
        @Override public final boolean test(Integer key,Entity value)
        {return TranscenHolderProtect.transcenProtected(value);}
    };
    private static final BiPredicate<UUID,Entity> PROTECTED_UUID_ENTITY=new BiPredicate<UUID,Entity>()
    {
        @Override public final boolean test(UUID key,Entity value)
        {return TranscenHolderProtect.transcenProtected(value);}
    };
    private static final BiPredicate<Integer,ChunkMap.TrackedEntity> PROTECTED_TRACKED_ENTITY=new BiPredicate<Integer,ChunkMap.TrackedEntity>()
    {
        @Override public final boolean test(Integer key,ChunkMap.TrackedEntity value)
        {return TranscenHolderProtect.transcenProtected(value.entity);}
    };
    private static final Predicate<Mob> PROTECTED_NAVIGATING_MOB=new Predicate<Mob>()
    {
        @Override public final boolean test(Mob mob)
        {return TranscenHolderProtect.transcenProtected(mob);}
    };
    private static final Predicate<Entity> PROTECTED_SECTION_ENTITY=new Predicate<Entity>()
    {
        @Override public final boolean test(Entity entity)
        {return TranscenHolderProtect.transcenSectionProtected(entity);}
    };
    private static final Function<Zombie,TranscenRecord> CREATE_RECORD=new Function<Zombie,TranscenRecord>()
    {
        @Override public final TranscenRecord apply(Zombie avatar)
        {return new TranscenRecord(avatar);}
    };
    private AvatarRessurectClass()
    {}
    static final void transcenMarkTicked(Zombie avatar)
    {if(avatar!=null&&avatar.level()!=null)
    {TRANSCEN_TICKED_STEP.put(avatar,avatar.level().getGameTime());TRANSCEN_TICKED_WALL.put(avatar,System.nanoTime());}}
    public static final void transcenEnsureTicked(Level world)
    {
        if(world==null)return;
        AvatarAbsoluteDamageClass.transcenLevelTick(world);
        TranscenArrowLifetime.transcenLevelTick(world);
        net.minecraft.lessiertranscen.block.EternalIceBlock.transcenLevelTick(world);
        if(TRANSCEN_FORCE_TICK.get())return;
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureLevelKlass(world);
        Collection<Zombie> avatars=AvatarEntityDefenseClass.transcenAll(world);
        if(avatars.isEmpty())return;
        TRANSCEN_FORCE_TICK.set(true);
        try
        {
            long step=world.getGameTime();
            long nowNs=System.nanoTime();
            for(Zombie avatar:avatars)
            {
                net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureAvatarKlass(avatar);
                if(!TranscenHolderProtect.transcenProtected(avatar)||avatar.level()!=world)continue;
                avatar.canUpdate=true;
                Long last=TRANSCEN_TICKED_STEP.get(avatar);
                Long lastWall=TRANSCEN_TICKED_WALL.get(avatar);
                // Normal tick: skip if already ticked at this gameTime; under time-stop (frozen gameTime), still drive at ~20 TPS.
                if(last!=null&&last.longValue()==step&&(lastWall==null||nowNs-lastWall.longValue()<40_000_000L))continue;
                avatar.setOldPosAndRot();
                if(avatar instanceof TranscenAvatarContract)
                {((TranscenAvatarContract)avatar).transcenDriveTick();}
                else avatar.tick();
            }
        }finally
        {TRANSCEN_FORCE_TICK.set(false);}
    }
    /** Low-level direct ServerLevel insertion bypassing ServerLevel.addEntity / EntityJoinLevelEvent Mixins. */
    static final boolean transcenAddEntityDirect(ServerLevel world,Entity entity)
    {
        if(world==null||entity==null)return false;
        PersistentEntitySectionManager<Entity> manager=world.entityManager;
        EntityLookup<Entity> lookup=manager.visibleEntityStorage;
        int id=entity.getId();
        UUID uuid=entity.getUUID();
        entity.removalReason=null;
        entity.isAddedToWorld=true;
        entity.canUpdate=true;
        lookup.byId.put(id,entity);
        lookup.byUuid.put(uuid,entity);
        manager.knownUuids.add(uuid);
        long initSec=SectionPos.asLong(entity.blockPosition());
        EntitySection<Entity> initSection=manager.sectionStorage.getOrCreateSection(initSec);
        initSection.add(entity);
        ChunkMap map=world.getChunkSource().chunkMap;
        EntityType<?> type=entity.getType();
        ChunkMap.TrackedEntity tracked=map.new TrackedEntity(entity,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        map.entityMap.put(id,tracked);
        tracked.updatePlayers(world.players());
        if(world.entityTickList.passive==world.entityTickList.active)
        {
            world.entityTickList.passive=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        }
        world.entityTickList.add(entity);
        entity.levelCallback=new EntityInLevelCallback()
        {
            private long currentKey=initSec;
            private EntitySection<Entity> currentSection=initSection;
            @Override public final void onMove()
            {
                long nextKey=SectionPos.asLong(entity.blockPosition());
                if(nextKey!=currentKey)
                {
                    currentSection.remove(entity);
                    currentKey=nextKey;
                    currentSection=manager.sectionStorage.getOrCreateSection(nextKey);
                    currentSection.add(entity);
                }
            }
            @Override public final void onRemove(Entity.RemovalReason reason)
            {
                currentSection.remove(entity);
                world.entityTickList.remove(entity);
                lookup.byId.remove(id);
                lookup.byUuid.remove(uuid);
                manager.knownUuids.remove(uuid);
                ChunkMap.TrackedEntity removedTracked=map.entityMap.remove(id);
                if(removedTracked!=null)removedTracked.broadcastRemoved();
                entity.isAddedToWorld=false;
            }
        };
        return true;
    }
    static final int transcenKey(Zombie avatar)
    {TranscenRecord record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getId():record.transcenId;}
    static final UUID transcenSign(Zombie avatar)
    {TranscenRecord record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getUUID():record.transcenUuid;}
    static final void transcenEnsureCaptured(Zombie avatar)
    {
        if(avatar==null||avatar.level()==null)return;
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.registerAvatar(avatar);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.registerLevel(avatar.level());
        TRANSCEN_RECORDS.computeIfAbsent(avatar,CREATE_RECORD);
    }
    static final void transcenCapture(Zombie avatar)
    {
        transcenEnsureCaptured(avatar);transcenMaintain(avatar.level());
    }
    static final List<Zombie> transcenRetained(Level world)
    {
        synchronized(TRANSCEN_RECORDS)
        {
            List<Zombie> retained=new ArrayList<Zombie>();
            for(TranscenRecord record:TRANSCEN_RECORDS.values())
            {
                if(record.transcenWorld==world&&TranscenHolderProtect.transcenProtected(record.transcenEntity))
                {
                    retained.add(record.transcenEntity);
                }
            }
            return List.copyOf(retained);
        }
    }
    static final void transcenForget(Zombie avatar)
    {AvatarDefense1.transcenReleased(avatar,"FORGET");TRANSCEN_RECORDS.remove(avatar);TRANSCEN_TICKED_STEP.remove(avatar);TRANSCEN_TICKED_WALL.remove(avatar);net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.unregisterAvatar(avatar);}
    public static final String transcenDescribe(Zombie avatar)
    {
        TranscenRecord record=TRANSCEN_RECORDS.get(avatar);if(record==null)return "anchor=false";
        if(avatar.level()!=record.transcenWorld)return "anchor=true,worldChanged=true";
        if(record.transcenWorld instanceof ServerLevel)
        {
            ServerLevel world=(ServerLevel)record.transcenWorld;
            PersistentEntitySectionManager<Entity> manager=world.entityManager;
            EntitySection<Entity> section=manager.sectionStorage.sections.get(SectionPos.asLong(avatar.blockPosition()));
            ChunkMap.TrackedEntity tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return "anchor=true,id="+(manager.visibleEntityStorage.byId.get(record.transcenId)==avatar)+",uuid="+(manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar)+",known="+manager.knownUuids.contains(record.transcenUuid)+",tick="+(world.entityTickList.active.get(record.transcenId)==avatar)+",section="+(section!=null&&section.storage.contains(avatar))+",tracking="+(tracked!=null&&tracked.entity==avatar)+",viewers="+(tracked==null?-1:tracked.seenBy.size());
        }
        return net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenDescribe(record.transcenWorld,record);
    }
    private static final boolean transcenComplete(Zombie avatar)
    {
        TranscenRecord record=TRANSCEN_RECORDS.get(avatar);if(record==null||record.transcenWorld!=avatar.level())return false;
        if(record.transcenWorld instanceof ServerLevel)
        {
            ServerLevel world=(ServerLevel)record.transcenWorld;
            PersistentEntitySectionManager<Entity> manager=world.entityManager;
            EntitySection<Entity> section=manager.sectionStorage.sections.get(SectionPos.asLong(avatar.blockPosition()));
            ChunkMap.TrackedEntity tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return manager.visibleEntityStorage.byId.get(record.transcenId)==avatar&&manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar&&manager.knownUuids.contains(record.transcenUuid)&&world.entityTickList.active.get(record.transcenId)==avatar&&section!=null&&section.storage.contains(avatar)&&tracked!=null&&tracked.entity==avatar;
        }
        return net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenComplete(record.transcenWorld,record);
    }
    public static final boolean transcenKnownUuid(UUID uuid)
    {
        synchronized(TRANSCEN_RECORDS)
        {
            for(TranscenRecord record:TRANSCEN_RECORDS.values())
            {
                if(record.transcenUuid.equals(uuid)&&TranscenHolderProtect.transcenProtected(record.transcenEntity))return true;
            }
            return false;
        }
    }
    public static final void transcenClear(Level world)
    {
        synchronized(TRANSCEN_RECORDS)
        {
            for(Iterator<TranscenRecord> iterator=TRANSCEN_RECORDS.values().iterator();iterator.hasNext();)
            {
                if(iterator.next().transcenWorld==world)iterator.remove();
            }
        }
        synchronized(TRANSCEN_TICK_WORLDS)
        {
            for(Iterator<Level> iterator=TRANSCEN_TICK_WORLDS.values().iterator();iterator.hasNext();)
            {
                if(iterator.next()==world)iterator.remove();
            }
        }
        synchronized(TRANSCEN_TICKED_STEP)
        {
            for(Iterator<Zombie> iterator=TRANSCEN_TICKED_STEP.keySet().iterator();iterator.hasNext();)
            {
                if(iterator.next().level()==world)iterator.remove();
            }
        }
        synchronized(TRANSCEN_TICKED_WALL)
        {
            for(Iterator<Zombie> iterator=TRANSCEN_TICKED_WALL.keySet().iterator();iterator.hasNext();)
            {
                if(iterator.next().level()==world)iterator.remove();
            }
        }
    }
    @SubscribeEvent public static final void transcenCycle(TickEvent.LevelTickEvent event)
    {
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.registerLevel(event.level);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureLevelKlass(event.level);
        transcenMaintain(event.level);
        if(event.phase==TickEvent.Phase.END)transcenEnsureTicked(event.level);
    }
    public static final void transcenMaintain(Level world)
    {
        if(TRANSCEN_REPAIR.get())return;
        TRANSCEN_REPAIR.set(true);
        try
        {
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureLevelKlass(world);
        // Trigger native strong-ref recovery if Java static maps were scrubbed.
        AvatarEntityDefenseClass.transcenAll(world);
        List<TranscenRecord> records=new ArrayList<TranscenRecord>();
        synchronized(TRANSCEN_RECORDS)
        {
            for(TranscenRecord record:TRANSCEN_RECORDS.values())
            {
                if(record.transcenWorld==world)records.add(record);
            }
        }
        for(TranscenRecord record:records)
        {
            Zombie avatar=record.transcenEntity;
            net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureAvatarKlass(avatar);
            TranscenAvatarContract contract=(TranscenAvatarContract)avatar;
            AvatarDefense1.transcenObserve(avatar,"BEFORE_REPAIR");
            if(!TranscenHolderProtect.transcenProtected(avatar))
            {
                if(!net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(avatar)&&net.minecraft.lessiertranscen.nativecore.TranscenNative.read(avatar)>0)throw new IllegalStateException("Previously captured live avatar lost mandatory defense eligibility: "+AvatarDefense1.transcenState(avatar));
                continue;
            }
            avatar.setId(record.transcenId);avatar.setUUID(record.transcenUuid);contract.transcenRefresh();
            if(world instanceof ServerLevel)transcenServer((ServerLevel)world,record);
            else if(world.isClientSide)net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenRepair(world,record);
            AvatarDefense1.transcenObserve(avatar,"AFTER_REPAIR");
            if(!transcenComplete(avatar))throw new IllegalStateException("Avatar defense stores remain incomplete after maintenance: "+AvatarDefense1.transcenState(avatar));
        }}catch(Throwable failure)
        {AvatarDefense1.transcenFatal("maintain avatar defense world="+world.dimension().location()+" client="+world.isClientSide,failure);}finally
        {TRANSCEN_REPAIR.set(false);}
    }
    public static final void transcenIndexes(EntityLookup<Entity> lookup,TranscenRecord record)
    {
        lookup.byId=TranscenHolderProtect.transcenIds(lookup.byId,PROTECTED_ID_ENTITY);
        lookup.byUuid=TranscenHolderProtect.transcenMap(lookup.byUuid,PROTECTED_UUID_ENTITY);
        Zombie avatar=record.transcenEntity;
        if(lookup.byId.get(record.transcenId)==avatar&&lookup.byUuid.get(record.transcenUuid)==avatar)return;
        AvatarDefense1.transcenAttempt(avatar,"REPAIR_ID_UUID_INDEX","id="+(lookup.byId.get(record.transcenId)==avatar)+" uuid="+(lookup.byUuid.get(record.transcenUuid)==avatar));
        Int2ObjectOpenHashMap<Entity> ids=new Int2ObjectOpenHashMap<Entity>(lookup.byId);
        HashMap<UUID,Entity> uuids=new HashMap<UUID,Entity>(lookup.byUuid);
        for(Iterator<Entity> iterator=ids.values().iterator();iterator.hasNext();)
        {if(iterator.next()==avatar)iterator.remove();}
        for(Iterator<Entity> iterator=uuids.values().iterator();iterator.hasNext();)
        {if(iterator.next()==avatar)iterator.remove();}
        ids.put(record.transcenId,avatar);uuids.put(record.transcenUuid,avatar);
        lookup.byId=TranscenHolderProtect.transcenIds(ids,PROTECTED_ID_ENTITY);lookup.byUuid=TranscenHolderProtect.transcenMap(uuids,PROTECTED_UUID_ENTITY);
    }
    public static final void transcenTickStorage(EntityTickList list,Level world,TranscenRecord record)
    {
        TRANSCEN_TICK_WORLDS.put(list,world);
        list.active=TranscenHolderProtect.transcenIds(list.active,PROTECTED_ID_ENTITY);
        if(list.active.get(record.transcenId)==record.transcenEntity)return;
        AvatarDefense1.transcenAttempt(record.transcenEntity,"REPAIR_TICK_LIST",list.active.get(record.transcenId));
        Int2ObjectOpenHashMap<Entity> replacement=new Int2ObjectOpenHashMap<Entity>(list.active);
        for(Iterator<Entity> iterator=replacement.values().iterator();iterator.hasNext();)
        {if(iterator.next()==record.transcenEntity)iterator.remove();}
        replacement.put(record.transcenId,record.transcenEntity);
        list.active=TranscenHolderProtect.transcenIds(replacement,PROTECTED_ID_ENTITY);
    }
    public static final void transcenTickAll(EntityTickList list,Consumer<Entity> consumer)
    {
        if(list.iterated!=null)throw new UnsupportedOperationException("Only one concurrent entity iteration supported");
        list.iterated=list.active;
        try
        {
            Set<Entity> visited=Collections.newSetFromMap(new IdentityHashMap<>());
            Level world=TRANSCEN_TICK_WORLDS.get(list);
            if(world!=null)for(Zombie avatar:transcenRetained(world))if(visited.add(avatar))consumer.accept(avatar);
        for(Entity entity:new ArrayList<>(list.iterated.values()))if(entity!=null&&visited.add(entity))consumer.accept(entity);
        }finally
        {list.iterated=null;}
    }
    private static final void transcenServer(final ServerLevel world,TranscenRecord record)
    {
        Zombie avatar=record.transcenEntity;
        PersistentEntitySectionManager<Entity> manager=world.entityManager;
        world.navigatingMobs=TranscenHolderProtect.transcenSet(world.navigatingMobs,PROTECTED_NAVIGATING_MOB);
        manager.knownUuids=TranscenHolderProtect.transcenSet(manager.knownUuids,new Predicate<UUID>()
        {
            @Override public final boolean test(UUID id)
            {
                for(Zombie retainedAvatar:transcenRetained(world))
                {
                    if(transcenSign(retainedAvatar).equals(id))return true;
                }
                return false;
            }
        });
        transcenIndexes(manager.visibleEntityStorage,record);
        if(!manager.knownUuids.contains(record.transcenUuid))
        {Set<UUID> ids=new HashSet<UUID>(manager.knownUuids);ids.add(record.transcenUuid);manager.knownUuids=ids;}
        transcenTickStorage(world.entityTickList,world,record);
        EntitySection<Entity> section=manager.sectionStorage.getOrCreateSection(SectionPos.asLong(avatar.blockPosition()));
        transcenSection(section);
        if(!section.storage.contains(avatar))
        {AvatarDefense1.transcenAttempt(avatar,"REPAIR_SERVER_SECTION",avatar.blockPosition());section.add(avatar);}
        for(Map.Entry<PartEntity<?>,Integer> part:record.transcenParts.entrySet())if(world.dragonParts.get(part.getValue())!=part.getKey())
        {
            Int2ObjectOpenHashMap<PartEntity<?>> copy=new Int2ObjectOpenHashMap<PartEntity<?>>(world.dragonParts);copy.put(part.getValue(),part.getKey());world.dragonParts=copy;
        }
        ChunkMap map=world.getChunkSource().chunkMap;
        map.entityMap=TranscenHolderProtect.transcenIds(map.entityMap,PROTECTED_TRACKED_ENTITY);
        ChunkMap.TrackedEntity current=map.entityMap.get(record.transcenId);
        if(current!=null&&current.entity==avatar)
        {
            record.transcenTracking=current;
            if(current.seenBy.size()<world.players().size())
            {
                current.updatePlayers(world.players());
            }
            return;
        }
        AvatarDefense1.transcenAttempt(avatar,"REPAIR_TRACKING",current==null?null:current.entity);
        Int2ObjectOpenHashMap<ChunkMap.TrackedEntity> copy=new Int2ObjectOpenHashMap<ChunkMap.TrackedEntity>(map.entityMap);
        for(Iterator<ChunkMap.TrackedEntity> iterator=copy.values().iterator();iterator.hasNext();)
        {if(iterator.next().entity==avatar)iterator.remove();}
        if(record.transcenTracking==null)
        {
            EntityType<?> type=avatar.getType();
            record.transcenTracking=map.new TrackedEntity(avatar,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        }
        copy.put(record.transcenId,record.transcenTracking);map.entityMap=TranscenHolderProtect.transcenIds(copy,PROTECTED_TRACKED_ENTITY);
        record.transcenTracking.updatePlayers(world.players());
    }
    public static final void transcenSection(EntitySection<Entity> section)
    {
        ClassInstanceMultiMap<Entity> storage=section.storage;
        storage.allInstances=TranscenHolderProtect.transcenList(storage.allInstances,PROTECTED_SECTION_ENTITY);
        storage.byClass=TranscenHolderProtect.transcenTypes(storage.byClass);
    }
    public static final class TranscenRecord
    {
        public final Zombie transcenEntity;
        public final Level transcenWorld;
        public final int transcenId;
        public final UUID transcenUuid;
        public final Map<PartEntity<?>,Integer> transcenParts;
        private ChunkMap.TrackedEntity transcenTracking;
        private TranscenRecord(Zombie avatar)
        {
            transcenEntity=avatar;transcenWorld=avatar.level();transcenId=avatar.getId();transcenUuid=avatar.getUUID();
            Map<PartEntity<?>,Integer> parts=new IdentityHashMap<PartEntity<?>,Integer>();if(avatar.isMultipartEntity())for(PartEntity<?> part:avatar.getParts())parts.put(part,part.getId());
            transcenParts=Collections.unmodifiableMap(parts);
        }
    }
}
