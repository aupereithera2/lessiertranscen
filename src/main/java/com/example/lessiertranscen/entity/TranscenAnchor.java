package com.example.lessiertranscen.entity;

import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.TranscenTopology;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Captured identities plus separate repair steps for indexes, sections, ticking and tracking. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenAnchor {
    private static final Map<TranscenZombieAvatar,TranscenRecord> TRANSCEN_RECORDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<EntityTickList,Level> TRANSCEN_TICK_WORLDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final ThreadLocal<Boolean> TRANSCEN_REPAIR=ThreadLocal.withInitial(()->false);
    private TranscenAnchor(){}
    public static int transcenKey(TranscenZombieAvatar avatar){var record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getId():record.transcenId;}
    public static UUID transcenSign(TranscenZombieAvatar avatar){var record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getUUID():record.transcenUuid;}
    public static void transcenCapture(TranscenZombieAvatar avatar){TRANSCEN_RECORDS.computeIfAbsent(avatar,TranscenRecord::new);transcenMaintain(avatar.level());}
    public static List<TranscenZombieAvatar> transcenRetained(Level world){
        synchronized(TRANSCEN_RECORDS){return TRANSCEN_RECORDS.values().stream().filter(r->r.transcenWorld==world&&TranscenTopology.transcenProtected(r.transcenEntity)).map(r->r.transcenEntity).toList();}
    }
    public static void transcenForget(TranscenZombieAvatar avatar){TRANSCEN_RECORDS.remove(avatar);}
    public static boolean transcenKnownUuid(UUID uuid){synchronized(TRANSCEN_RECORDS){return TRANSCEN_RECORDS.values().stream().anyMatch(record->record.transcenUuid.equals(uuid)&&TranscenTopology.transcenProtected(record.transcenEntity));}}
    public static void transcenClear(Level world){synchronized(TRANSCEN_RECORDS){TRANSCEN_RECORDS.values().removeIf(r->r.transcenWorld==world);}TRANSCEN_TICK_WORLDS.values().removeIf(l->l==world);}
    @SubscribeEvent public static void transcenCycle(TickEvent.LevelTickEvent event){transcenMaintain(event.level);}
    public static void transcenMaintain(Level world){
        if(TRANSCEN_REPAIR.get())return;
        TRANSCEN_REPAIR.set(true);
        try{for(var avatar:transcenRetained(world)){
            var record=TRANSCEN_RECORDS.get(avatar);if(record==null)continue;
            avatar.setId(record.transcenId);avatar.setUUID(record.transcenUuid);avatar.transcenRefresh();
            if(world instanceof ServerLevel server)transcenServer(server,record);
            else if(world.isClientSide)com.example.lessiertranscen.client.TranscenClientAnchor.transcenRepair(world,record);
        }}finally{TRANSCEN_REPAIR.set(false);}
    }
    public static void transcenIndexes(EntityLookup<Entity> lookup,TranscenRecord record){
        lookup.byId=TranscenTopology.transcenIds(lookup.byId,(key,value)->TranscenTopology.transcenProtected(value));
        lookup.byUuid=TranscenTopology.transcenMap(lookup.byUuid,(key,value)->TranscenTopology.transcenProtected(value));
        var avatar=record.transcenEntity;
        if(lookup.byId.get(record.transcenId)==avatar&&lookup.byUuid.get(record.transcenUuid)==avatar)return;
        var ids=new Int2ObjectOpenHashMap<Entity>(lookup.byId);
        var uuids=new HashMap<UUID,Entity>(lookup.byUuid);
        ids.values().removeIf(e->e==avatar);uuids.values().removeIf(e->e==avatar);
        ids.put(record.transcenId,avatar);uuids.put(record.transcenUuid,avatar);
        lookup.byId=TranscenTopology.transcenIds(ids,(key,value)->TranscenTopology.transcenProtected(value));lookup.byUuid=TranscenTopology.transcenMap(uuids,(key,value)->TranscenTopology.transcenProtected(value));
    }
    public static void transcenTickStorage(EntityTickList list,Level world,TranscenRecord record){
        TRANSCEN_TICK_WORLDS.put(list,world);
        list.active=TranscenTopology.transcenIds(list.active,(key,value)->TranscenTopology.transcenProtected(value));
        if(list.active.get(record.transcenId)==record.transcenEntity)return;
        var replacement=new Int2ObjectOpenHashMap<Entity>(list.active);
        replacement.values().removeIf(e->e==record.transcenEntity);
        replacement.put(record.transcenId,record.transcenEntity);
        list.active=TranscenTopology.transcenIds(replacement,(key,value)->TranscenTopology.transcenProtected(value));
    }
    public static void transcenTickAll(EntityTickList list,Consumer<Entity> consumer){
        if(list.iterated!=null)throw new UnsupportedOperationException("Only one concurrent entity iteration supported");
        list.iterated=list.active;
        try{
            Set<Entity> visited=Collections.newSetFromMap(new IdentityHashMap<>());
            var world=TRANSCEN_TICK_WORLDS.get(list);
            if(world!=null)for(var avatar:transcenRetained(world))if(visited.add(avatar))consumer.accept(avatar);
        for(Entity entity:new ArrayList<>(list.iterated.values()))if(entity!=null&&visited.add(entity))consumer.accept(entity);
        }finally{list.iterated=null;}
    }
    private static void transcenServer(ServerLevel world,TranscenRecord record){
        var avatar=record.transcenEntity;
        var manager=world.entityManager;
        world.navigatingMobs=TranscenTopology.transcenSet(world.navigatingMobs,TranscenTopology::transcenProtected);
        manager.knownUuids=TranscenTopology.transcenSet(manager.knownUuids,id->transcenRetained(world).stream().anyMatch(a->transcenSign(a).equals(id)));
        transcenIndexes(manager.visibleEntityStorage,record);
        if(!manager.knownUuids.contains(record.transcenUuid)){var ids=new HashSet<>(manager.knownUuids);ids.add(record.transcenUuid);manager.knownUuids=ids;}
        transcenTickStorage(world.entityTickList,world,record);
        var section=manager.sectionStorage.getOrCreateSection(SectionPos.asLong(avatar.blockPosition()));
        transcenSection(section);
        if(!section.storage.contains(avatar))section.add(avatar);
        for(var part:record.transcenParts.entrySet())if(world.dragonParts.get(part.getValue())!=part.getKey()){
            var copy=new Int2ObjectOpenHashMap<PartEntity<?>>(world.dragonParts);copy.put(part.getValue(),part.getKey());world.dragonParts=copy;
        }
        ChunkMap map=world.getChunkSource().chunkMap;
        map.entityMap=TranscenTopology.transcenIds(map.entityMap,(key,value)->TranscenTopology.transcenProtected(value.entity));
        var current=map.entityMap.get(record.transcenId);
        if(current!=null&&current.entity==avatar){record.transcenTracking=current;return;}
        var copy=new Int2ObjectOpenHashMap<ChunkMap.TrackedEntity>(map.entityMap);
        copy.values().removeIf(tracked->tracked.entity==avatar);
        if(record.transcenTracking==null){
            var type=avatar.getType();
            record.transcenTracking=map.new TrackedEntity(avatar,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        }
        copy.put(record.transcenId,record.transcenTracking);map.entityMap=TranscenTopology.transcenIds(copy,(key,value)->TranscenTopology.transcenProtected(value.entity));
        record.transcenTracking.updatePlayers(world.players());
    }
    public static void transcenSection(EntitySection<Entity> section){
        var storage=section.storage;
        storage.allInstances=TranscenTopology.transcenList(storage.allInstances,TranscenTopology::transcenSectionProtected);
        storage.byClass=TranscenTopology.transcenTypes(storage.byClass);
    }
    public static final class TranscenRecord {
        public final TranscenZombieAvatar transcenEntity;
        public final Level transcenWorld;
        public final int transcenId;
        public final UUID transcenUuid;
        public final Map<PartEntity<?>,Integer> transcenParts;
        private ChunkMap.TrackedEntity transcenTracking;
        private TranscenRecord(TranscenZombieAvatar avatar){
            transcenEntity=avatar;transcenWorld=avatar.level();transcenId=avatar.getId();transcenUuid=avatar.getUUID();
            var parts=new IdentityHashMap<PartEntity<?>,Integer>();if(avatar.isMultipartEntity())for(var part:avatar.getParts())parts.put(part,part.getId());
            transcenParts=Collections.unmodifiableMap(parts);
        }
    }
}
