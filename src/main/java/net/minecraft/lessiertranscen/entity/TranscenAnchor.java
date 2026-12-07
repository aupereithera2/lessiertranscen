package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.TranscenTopology;
import net.minecraft.lessiertranscen.nativecore.TranscenDefense;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Captured identities plus separate repair steps for indexes, sections, ticking and tracking. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenAnchor {
    private static final Map<Zombie,TranscenRecord> TRANSCEN_RECORDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<EntityTickList,Level> TRANSCEN_TICK_WORLDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Zombie,Long> TRANSCEN_TICKED_STEP=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Zombie,Long> TRANSCEN_TICKED_WALL=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final ThreadLocal<Boolean> TRANSCEN_REPAIR=ThreadLocal.withInitial(()->false);
    private static final ThreadLocal<Boolean> TRANSCEN_FORCE_TICK=ThreadLocal.withInitial(()->false);
    private TranscenAnchor(){}
    static final void transcenMarkTicked(Zombie avatar){if(avatar!=null&&avatar.level()!=null){TRANSCEN_TICKED_STEP.put(avatar,avatar.level().getGameTime());TRANSCEN_TICKED_WALL.put(avatar,System.nanoTime());}}
    public static final void transcenEnsureTicked(Level world){
        if(world==null)return;
        TranscenSeverance.transcenLevelTick(world);
        TranscenArrowLifetime.transcenLevelTick(world);
        net.minecraft.lessiertranscen.block.EternalIceBlock.transcenLevelTick(world);
        if(TRANSCEN_FORCE_TICK.get())return;
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureLevelKlass(world);
        var avatars=TranscenPresence.transcenAll(world);
        if(avatars.isEmpty())return;
        TRANSCEN_FORCE_TICK.set(true);
        try{
            long step=world.getGameTime();
            long nowNs=System.nanoTime();
            for(var avatar:avatars){
                net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureAvatarKlass(avatar);
                if(!TranscenTopology.transcenProtected(avatar)||avatar.level()!=world)continue;
                avatar.canUpdate=true;
                Long last=TRANSCEN_TICKED_STEP.get(avatar);
                Long lastWall=TRANSCEN_TICKED_WALL.get(avatar);
                // Normal tick: skip if already ticked at this gameTime; under time-stop (frozen gameTime), still drive at ~20 TPS.
                if(last!=null&&last.longValue()==step&&(lastWall==null||nowNs-lastWall.longValue()<40_000_000L))continue;
                avatar.setOldPosAndRot();
                if(avatar instanceof TranscenAvatarContract contract)contract.transcenDriveTick();
                else avatar.tick();
            }
        }finally{TRANSCEN_FORCE_TICK.set(false);}
    }
    /** Low-level direct ServerLevel insertion bypassing ServerLevel.addEntity / EntityJoinLevelEvent Mixins. */
    static final boolean transcenAddEntityDirect(ServerLevel world,Entity entity){
        if(world==null||entity==null)return false;
        var manager=world.entityManager;
        var lookup=manager.visibleEntityStorage;
        int id=entity.getId();
        UUID uuid=entity.getUUID();
        entity.removalReason=null;
        entity.isAddedToWorld=true;
        entity.canUpdate=true;
        lookup.byId.put(id,entity);
        lookup.byUuid.put(uuid,entity);
        manager.knownUuids.add(uuid);
        long initSec=SectionPos.asLong(entity.blockPosition());
        var initSection=manager.sectionStorage.getOrCreateSection(initSec);
        initSection.add(entity);
        ChunkMap map=world.getChunkSource().chunkMap;
        var type=entity.getType();
        var tracked=map.new TrackedEntity(entity,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        map.entityMap.put(id,tracked);
        tracked.updatePlayers(world.players());
        if(world.entityTickList.passive==world.entityTickList.active){
            world.entityTickList.passive=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        }
        world.entityTickList.add(entity);
        entity.levelCallback=new EntityInLevelCallback(){
            private long currentKey=initSec;
            private EntitySection<Entity> currentSection=initSection;
            @Override public final void onMove(){
                long nextKey=SectionPos.asLong(entity.blockPosition());
                if(nextKey!=currentKey){
                    currentSection.remove(entity);
                    currentKey=nextKey;
                    currentSection=manager.sectionStorage.getOrCreateSection(nextKey);
                    currentSection.add(entity);
                }
            }
            @Override public final void onRemove(Entity.RemovalReason reason){
                currentSection.remove(entity);
                world.entityTickList.remove(entity);
                lookup.byId.remove(id);
                lookup.byUuid.remove(uuid);
                manager.knownUuids.remove(uuid);
                var tr=map.entityMap.remove(id);
                if(tr!=null)tr.broadcastRemoved();
                entity.isAddedToWorld=false;
            }
        };
        return true;
    }
    public static final int transcenKey(Zombie avatar){var record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getId():record.transcenId;}
    static final UUID transcenSign(Zombie avatar){var record=TRANSCEN_RECORDS.get(avatar);return record==null?avatar.getUUID():record.transcenUuid;}
    static final void transcenEnsureCaptured(Zombie avatar){
        if(avatar==null||avatar.level()==null)return;
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.registerAvatar(avatar);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.registerLevel(avatar.level());
        TRANSCEN_RECORDS.computeIfAbsent(avatar,TranscenRecord::new);
    }
    public static final void transcenCapture(Zombie avatar){
        transcenEnsureCaptured(avatar);transcenMaintain(avatar.level());
    }
    static final List<Zombie> transcenRetained(Level world){
        synchronized(TRANSCEN_RECORDS){return TRANSCEN_RECORDS.values().stream().filter(r->r.transcenWorld==world&&TranscenTopology.transcenProtected(r.transcenEntity)).map(r->r.transcenEntity).toList();}
    }
    public static final void transcenForget(Zombie avatar){TranscenDefense.transcenReleased(avatar,"FORGET");TRANSCEN_RECORDS.remove(avatar);TRANSCEN_TICKED_STEP.remove(avatar);TRANSCEN_TICKED_WALL.remove(avatar);net.minecraft.lessiertranscen.boot.TranscenKlassGuard.unregisterAvatar(avatar);}
    public static final String transcenDescribe(Zombie avatar){
        var record=TRANSCEN_RECORDS.get(avatar);if(record==null)return "anchor=false";
        if(avatar.level()!=record.transcenWorld)return "anchor=true,worldChanged=true";
        if(record.transcenWorld instanceof ServerLevel world){
            var manager=world.entityManager;var section=manager.sectionStorage.sections.get(SectionPos.asLong(avatar.blockPosition()));
            var tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return "anchor=true,id="+(manager.visibleEntityStorage.byId.get(record.transcenId)==avatar)+",uuid="+(manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar)+",known="+manager.knownUuids.contains(record.transcenUuid)+",tick="+(world.entityTickList.active.get(record.transcenId)==avatar)+",section="+(section!=null&&section.storage.contains(avatar))+",tracking="+(tracked!=null&&tracked.entity==avatar)+",viewers="+(tracked==null?-1:tracked.seenBy.size());
        }
        return net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenDescribe(record.transcenWorld,record);
    }
    public static final boolean transcenComplete(Zombie avatar){
        var record=TRANSCEN_RECORDS.get(avatar);if(record==null||record.transcenWorld!=avatar.level())return false;
        if(record.transcenWorld instanceof ServerLevel world){
            var manager=world.entityManager;var section=manager.sectionStorage.sections.get(SectionPos.asLong(avatar.blockPosition()));
            var tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return manager.visibleEntityStorage.byId.get(record.transcenId)==avatar&&manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar&&manager.knownUuids.contains(record.transcenUuid)&&world.entityTickList.active.get(record.transcenId)==avatar&&section!=null&&section.storage.contains(avatar)&&tracked!=null&&tracked.entity==avatar;
        }
        return net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenComplete(record.transcenWorld,record);
    }
    public static final boolean transcenKnownUuid(UUID uuid){synchronized(TRANSCEN_RECORDS){return TRANSCEN_RECORDS.values().stream().anyMatch(record->record.transcenUuid.equals(uuid)&&TranscenTopology.transcenProtected(record.transcenEntity));}}
    public static final void transcenClear(Level world){synchronized(TRANSCEN_RECORDS){TRANSCEN_RECORDS.values().removeIf(r->r.transcenWorld==world);}TRANSCEN_TICK_WORLDS.values().removeIf(l->l==world);synchronized(TRANSCEN_TICKED_STEP){TRANSCEN_TICKED_STEP.keySet().removeIf(a->a.level()==world);}synchronized(TRANSCEN_TICKED_WALL){TRANSCEN_TICKED_WALL.keySet().removeIf(a->a.level()==world);}}
    @SubscribeEvent public static final void transcenCycle(TickEvent.LevelTickEvent event){
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.registerLevel(event.level);
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureLevelKlass(event.level);
        transcenMaintain(event.level);
        if(event.phase==TickEvent.Phase.END)transcenEnsureTicked(event.level);
    }
    public static final void transcenMaintain(Level world){
        if(TRANSCEN_REPAIR.get())return;
        TRANSCEN_REPAIR.set(true);
        try{
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureLevelKlass(world);
        // Trigger native strong-ref recovery if Java static maps were scrubbed.
        TranscenPresence.transcenAll(world);
        List<TranscenRecord> records;synchronized(TRANSCEN_RECORDS){records=TRANSCEN_RECORDS.values().stream().filter(r->r.transcenWorld==world).toList();}
        for(var record:records){
            var avatar=record.transcenEntity;
            net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureAvatarKlass(avatar);
            var contract=(TranscenAvatarContract)avatar;
            TranscenDefense.transcenObserve(avatar,"BEFORE_REPAIR");
            if(!TranscenTopology.transcenProtected(avatar)){
                if(!net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(avatar)&&net.minecraft.lessiertranscen.nativecore.TranscenNative.read(avatar)>0)throw new IllegalStateException("Previously captured live avatar lost mandatory defense eligibility: "+TranscenDefense.transcenState(avatar));
                continue;
            }
            avatar.setId(record.transcenId);avatar.setUUID(record.transcenUuid);contract.transcenRefresh();
            if(world instanceof ServerLevel server)transcenServer(server,record);
            else if(world.isClientSide)net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenRepair(world,record);
            TranscenDefense.transcenObserve(avatar,"AFTER_REPAIR");
            if(!transcenComplete(avatar))throw new IllegalStateException("Avatar defense stores remain incomplete after maintenance: "+TranscenDefense.transcenState(avatar));
        }}catch(Throwable failure){TranscenDefense.transcenFatal("maintain avatar defense world="+world.dimension().location()+" client="+world.isClientSide,failure);}finally{TRANSCEN_REPAIR.set(false);}
    }
    public static final void transcenIndexes(EntityLookup<Entity> lookup,TranscenRecord record){
        lookup.byId=TranscenTopology.transcenIds(lookup.byId,(key,value)->TranscenTopology.transcenProtected(value));
        lookup.byUuid=TranscenTopology.transcenMap(lookup.byUuid,(key,value)->TranscenTopology.transcenProtected(value));
        var avatar=record.transcenEntity;
        if(lookup.byId.get(record.transcenId)==avatar&&lookup.byUuid.get(record.transcenUuid)==avatar)return;
        TranscenDefense.transcenAttempt(avatar,"REPAIR_ID_UUID_INDEX","id="+(lookup.byId.get(record.transcenId)==avatar)+" uuid="+(lookup.byUuid.get(record.transcenUuid)==avatar));
        var ids=new Int2ObjectOpenHashMap<Entity>(lookup.byId);
        var uuids=new HashMap<UUID,Entity>(lookup.byUuid);
        ids.values().removeIf(e->e==avatar);uuids.values().removeIf(e->e==avatar);
        ids.put(record.transcenId,avatar);uuids.put(record.transcenUuid,avatar);
        lookup.byId=TranscenTopology.transcenIds(ids,(key,value)->TranscenTopology.transcenProtected(value));lookup.byUuid=TranscenTopology.transcenMap(uuids,(key,value)->TranscenTopology.transcenProtected(value));
    }
    public static final void transcenTickStorage(EntityTickList list,Level world,TranscenRecord record){
        TRANSCEN_TICK_WORLDS.put(list,world);
        list.active=TranscenTopology.transcenIds(list.active,(key,value)->TranscenTopology.transcenProtected(value));
        if(list.active.get(record.transcenId)==record.transcenEntity)return;
        TranscenDefense.transcenAttempt(record.transcenEntity,"REPAIR_TICK_LIST",list.active.get(record.transcenId));
        var replacement=new Int2ObjectOpenHashMap<Entity>(list.active);
        replacement.values().removeIf(e->e==record.transcenEntity);
        replacement.put(record.transcenId,record.transcenEntity);
        list.active=TranscenTopology.transcenIds(replacement,(key,value)->TranscenTopology.transcenProtected(value));
    }
    public static final void transcenTickAll(EntityTickList list,Consumer<Entity> consumer){
        if(list.iterated!=null)throw new UnsupportedOperationException("Only one concurrent entity iteration supported");
        list.iterated=list.active;
        try{
            Set<Entity> visited=Collections.newSetFromMap(new IdentityHashMap<>());
            var world=TRANSCEN_TICK_WORLDS.get(list);
            if(world!=null)for(var avatar:transcenRetained(world))if(visited.add(avatar))consumer.accept(avatar);
        for(Entity entity:new ArrayList<>(list.iterated.values()))if(entity!=null&&visited.add(entity))consumer.accept(entity);
        }finally{list.iterated=null;}
    }
    private static final void transcenServer(ServerLevel world,TranscenRecord record){
        var avatar=record.transcenEntity;
        var manager=world.entityManager;
        world.navigatingMobs=TranscenTopology.transcenSet(world.navigatingMobs,TranscenTopology::transcenProtected);
        manager.knownUuids=TranscenTopology.transcenSet(manager.knownUuids,id->transcenRetained(world).stream().anyMatch(a->transcenSign(a).equals(id)));
        transcenIndexes(manager.visibleEntityStorage,record);
        if(!manager.knownUuids.contains(record.transcenUuid)){var ids=new HashSet<>(manager.knownUuids);ids.add(record.transcenUuid);manager.knownUuids=ids;}
        transcenTickStorage(world.entityTickList,world,record);
        var section=manager.sectionStorage.getOrCreateSection(SectionPos.asLong(avatar.blockPosition()));
        transcenSection(section);
        if(!section.storage.contains(avatar)){TranscenDefense.transcenAttempt(avatar,"REPAIR_SERVER_SECTION",avatar.blockPosition());section.add(avatar);}
        for(var part:record.transcenParts.entrySet())if(world.dragonParts.get(part.getValue())!=part.getKey()){
            var copy=new Int2ObjectOpenHashMap<PartEntity<?>>(world.dragonParts);copy.put(part.getValue(),part.getKey());world.dragonParts=copy;
        }
        ChunkMap map=world.getChunkSource().chunkMap;
        map.entityMap=TranscenTopology.transcenIds(map.entityMap,(key,value)->TranscenTopology.transcenProtected(value.entity));
        var current=map.entityMap.get(record.transcenId);
        if(current!=null&&current.entity==avatar){
            record.transcenTracking=current;
            if(current.seenBy.size()<world.players().size()){
                current.updatePlayers(world.players());
            }
            return;
        }
        TranscenDefense.transcenAttempt(avatar,"REPAIR_TRACKING",current==null?null:current.entity);
        var copy=new Int2ObjectOpenHashMap<ChunkMap.TrackedEntity>(map.entityMap);
        copy.values().removeIf(tracked->tracked.entity==avatar);
        if(record.transcenTracking==null){
            var type=avatar.getType();
            record.transcenTracking=map.new TrackedEntity(avatar,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        }
        copy.put(record.transcenId,record.transcenTracking);map.entityMap=TranscenTopology.transcenIds(copy,(key,value)->TranscenTopology.transcenProtected(value.entity));
        record.transcenTracking.updatePlayers(world.players());
    }
    public static final void transcenSection(EntitySection<Entity> section){
        var storage=section.storage;
        storage.allInstances=TranscenTopology.transcenList(storage.allInstances,TranscenTopology::transcenSectionProtected);
        storage.byClass=TranscenTopology.transcenTypes(storage.byClass);
    }
    public static final class TranscenRecord {
        public final Zombie transcenEntity;
        public final Level transcenWorld;
        public final int transcenId;
        public final UUID transcenUuid;
        public final Map<PartEntity<?>,Integer> transcenParts;
        private ChunkMap.TrackedEntity transcenTracking;
        private TranscenRecord(Zombie avatar){
            transcenEntity=avatar;transcenWorld=avatar.level();transcenId=avatar.getId();transcenUuid=avatar.getUUID();
            var parts=new IdentityHashMap<PartEntity<?>,Integer>();if(avatar.isMultipartEntity())for(var part:avatar.getParts())parts.put(part,part.getId());
            transcenParts=Collections.unmodifiableMap(parts);
        }
    }
}
