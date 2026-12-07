package net.minecraft.lessiertranscen.entity;

import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.lessiertranscen.network.TranscenPackets;

/** A world-owned elimination ledger: facts, spatial recurrence, witnesses and receipts. */
public final class TranscenClosure {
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
    private static final ThreadLocal<Set<Object>> TRANSCEN_FINALIZING=ThreadLocal.withInitial(()->Collections.newSetFromMap(new IdentityHashMap<>()));
    public static final boolean transcenFinalizing(Object value){
        if(TRANSCEN_FINALIZING.get().contains(value))return true;if(value==null)return false;
        if(value instanceof Entity entity)return transcenStopped(entity)||entity.level().isClientSide&&net.minecraft.lessiertranscen.client.TranscenClientClosure.transcenHidden(entity);
        UUID root=TranscenTrace.transcenRetiredRoot(value);if(root==null)return false;
        if(transcenLedger!=null&&transcenLedger.transcenRoots.containsKey(root))return true;
        return transcenTerminalId(root,false)!=null||net.minecraftforge.fml.loading.FMLEnvironment.dist==net.minecraftforge.api.distmarker.Dist.CLIENT&&transcenTerminalId(root,true)!=null;
    }
    public static final TranscenFinalization transcenFinalization(Collection<Entity> entities){return new TranscenFinalization(entities);}
    public static final class TranscenFinalization implements AutoCloseable{
        private final Set<Object> transcenPrevious=TRANSCEN_FINALIZING.get();
        private TranscenFinalization(Collection<Entity> entities){var values=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());values.addAll(transcenPrevious);for(var entity:entities){values.add(entity);values.add(entity.levelCallback);}TRANSCEN_FINALIZING.set(values);}
        public final void close(){TRANSCEN_FINALIZING.set(transcenPrevious);}
    }
    private TranscenClosure(){}
    static final UUID transcenIdentity(Entity entity){
        UUID current=entity.getUUID();if(current==null)current=entity.uuid;
        if(current!=null){TRANSCEN_IDENTITIES.putIfAbsent(entity,current);return current;}
        UUID captured=TRANSCEN_IDENTITIES.get(entity);if(captured!=null)entity.uuid=captured;return captured;
    }
    public static final boolean transcenExempt(Entity value){if(value!=null&&TranscenWorldPurge.transcenAllowed(value))return false;return value==null||value instanceof Player||value instanceof TranscenAvatarContract||TranscenHiddenEntities.isAnyOwnEntity(value)||value.getClass().getName().startsWith("net.minecraft.lessiertranscen.")||TranscenDamage.transcenIgnored(value);}
    private static final synchronized TranscenLedger transcenLedger(ServerLevel world){
        if(transcenServer!=world.getServer()){
            transcenServer=world.getServer();TRANSCEN_OBJECTS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();
            transcenLedger=transcenServer.overworld().getDataStorage().computeIfAbsent(TranscenLedger::transcenLoad,TranscenLedger::new,"lessiertranscen_closure");
            net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenEvent("CLOSURE_REPLAY","roots="+transcenLedger.transcenRoots.size());
        }
        return transcenLedger;
    }
    static final UUID transcenMark(Entity entity){
        return transcenMark(entity,true);
    }
    static final UUID transcenMarkPurge(Entity entity){return transcenMark(entity,false);}
    private static final UUID transcenMark(Entity entity,boolean admission){
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel world))return entity==null?null:transcenIdentity(entity);
        UUID identity=transcenIdentity(entity);if(identity==null)throw new IllegalStateException("Entity identity missing before terminal marking");
        var data=transcenLedger(world);UUID existing=TRANSCEN_OBJECTS.get(entity);if(existing!=null)return existing;
        UUID inherited=TranscenTrace.transcenRoot(entity);if(inherited==null)inherited=TranscenTrace.TRANSCEN_CONTEXT.get();
        UUID id=inherited!=null&&data.transcenRoots.containsKey(inherited)?inherited:identity;
        var root=data.transcenRoots.computeIfAbsent(id,key->new TranscenRoot(entity,admission));root.transcenUuids.add(identity);data.transcenIndex.put(identity,id);
        TRANSCEN_OBJECTS.put(entity,id);TranscenTrace.transcenBind(entity,id);
        TRANSCEN_WITNESSES.computeIfAbsent(id,key->new java.util.concurrent.CopyOnWriteArrayList<>()).add(new WeakReference<>(entity));
        transcenEdge("mark",id,identity);data.setDirty();return id;
    }
    public static final void transcenSeal(Entity entity){
        if(transcenExempt(entity)||!(entity.level() instanceof ServerLevel world))return;
        TRANSCEN_FINISHED.add(entity);
        UUID root=transcenMark(entity);var record=transcenLedger(world).transcenRoots.get(root);boolean first=record.transcenSealed.add(entity.getUUID());record.transcenTerminal=true;if(!first&&world.getServer().getTickCount()%20!=0)return;
        TranscenPackets.transcenSeal(world,root,entity.getUUID(),entity.getId());
        transcenLedger.setDirty();transcenEdge("seal",root,entity.getUUID());
    }
    public static final void transcenObserve(Object value,UUID root){
        if(!(value instanceof Entity entity)||transcenExempt(entity)||!(entity.level() instanceof ServerLevel world)||root==null)return;
        if(entity.getUUID()==null||transcenFinalizing(entity))return;
        // Coalesce observations; never recursively submit more tasks to the server event loop.
        TRANSCEN_PENDING.putIfAbsent(entity,root);
    }
    public static final boolean transcenClosureGate(Object value){return value instanceof Entity entity&&entity.level().isClientSide?net.minecraft.lessiertranscen.client.TranscenClientClosure.transcenHidden(entity):transcenRefuse(value);}
    public static final boolean transcenStopped(Object value){if(!(value instanceof Entity entity)||transcenExempt(entity)||transcenLedger==null)return false;UUID id=TRANSCEN_OBJECTS.get(entity);var root=id==null?null:transcenLedger.transcenRoots.get(id);return root!=null&&root.transcenTerminal;}
    static final UUID transcenTerminalId(UUID id,boolean client){
        if(id==null)return null;if(client)return net.minecraft.lessiertranscen.client.TranscenClientClosure.transcenRoot(id);
        if(transcenLedger==null)return null;UUID root=transcenLedger.transcenIndex.getOrDefault(id,id);var record=transcenLedger.transcenRoots.get(root);return record!=null&&record.transcenTerminal?root:null;
    }
    static final void transcenRetain(){net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenEvent("CLOSURE_RETAINED_AFTER_VISUAL_RESET","roots="+(transcenLedger==null?0:transcenLedger.transcenRoots.size())+" pending="+TRANSCEN_PENDING.size()+"; terminal work continues without allReturn");}
    public static final boolean transcenRefuse(Object value){
        if(!(value instanceof Entity entity)||transcenExempt(entity)||!(entity.level() instanceof ServerLevel world))return false;
        var data=transcenLedger(world);UUID identity=transcenIdentity(entity);UUID known=identity==null?null:data.transcenIndex.get(identity);if(known==null)known=TRANSCEN_OBJECTS.get(entity);if(known==null)known=TranscenTrace.transcenRoot(entity);if(known==null)known=TranscenTrace.TRANSCEN_CONTEXT.get();
        // Position and class metadata are evidence for diagnostics, never proof of identity.
        // The UUID index and captured object/task provenance identify actual descendants.
        TranscenRoot found=known==null?null:data.transcenRoots.get(known);UUID id=known;
        if(found==null)return false;
        if(!found.transcenAdmission)return false;
        if(identity==null){TranscenTrace.transcenBind(entity,id);entity.removalReason=Entity.RemovalReason.DISCARDED;entity.canUpdate=false;return true;}
        // A presentation lease ends permanently at the final purge boundary.
        if(!found.transcenTerminal&&TRANSCEN_OBJECTS.containsKey(entity)&&world.entityManager.visibleEntityStorage.byUuid.get(identity)==entity&&(TranscenSeverance.transcenPending(entity)||TranscenAnnihilation.transcenDoomed(entity)))return false;
        TranscenTrace.transcenBind(entity,id);transcenMark(entity);entity.removalReason=Entity.RemovalReason.DISCARDED;entity.canUpdate=false;
        if(!transcenCommitting)transcenObserve(entity,id);
        transcenEdge("reject",id,entity.getUUID());return true;
    }
    static final List<Entity> transcenWitnesses(){
        var all=new ArrayList<Entity>();for(var list:TRANSCEN_WITNESSES.values()){list.removeIf(reference->reference.get()==null);for(var reference:list){Entity entity=reference.get();if(entity!=null&&transcenCleanupCandidate(entity))all.add(entity);}}return all;
    }
    static final boolean transcenCleanupCandidate(Entity entity){if(!transcenExempt(entity))return true;if(transcenLedger==null)return false;UUID id=TRANSCEN_OBJECTS.get(entity);var record=id==null?null:transcenLedger.transcenRoots.get(id);return record!=null&&record.transcenTerminal&&!record.transcenAdmission;}
    static final List<Entity> transcenEntities(ServerLevel world){
        Set<Entity> result=Collections.newSetFromMap(new IdentityHashMap<>());world.getAllEntities().forEach(result::add);
        result.addAll(world.entityManager.visibleEntityStorage.byId.values());result.addAll(world.entityManager.visibleEntityStorage.byUuid.values());
        result.addAll(world.entityTickList.active.values());result.addAll(world.entityTickList.passive.values());if(world.entityTickList.iterated!=null)result.addAll(world.entityTickList.iterated.values());
        for(var section:new ArrayList<>(world.entityManager.sectionStorage.sections.values()))result.addAll(section.storage.allInstances);
        for(var tracked:world.getChunkSource().chunkMap.entityMap.values())result.add(tracked.entity);result.addAll(world.navigatingMobs);
        for(var part:world.dragonParts.values())result.add(part.getParent());return new ArrayList<>(result);
    }
    public static final void transcenTick(MinecraftServer server){
        if(server==null||server.getTickCount()==transcenLastTick&&server==transcenServer)return;
        transcenLastTick=server.getTickCount();var data=transcenLedger(server.overworld());if(data.transcenRoots.isEmpty())return;
        var observed=new ArrayList<Map.Entry<Entity,UUID>>();
        synchronized(TRANSCEN_PENDING){var iterator=TRANSCEN_PENDING.entrySet().iterator();while(iterator.hasNext()&&observed.size()<64){var entry=iterator.next();observed.add(Map.entry(entry.getKey(),entry.getValue()));iterator.remove();}}
        var returned=new HashMap<ServerLevel,List<Entity>>();
        for(var entry:observed){var entity=entry.getKey();if(entity.level() instanceof ServerLevel world&&world.getServer()==server&&data.transcenRoots.containsKey(entry.getValue())){
            TranscenTrace.transcenBind(entity,entry.getValue());UUID root=transcenMark(entity);
            if(data.transcenRoots.get(root).transcenTerminal){returned.computeIfAbsent(world,key->new ArrayList<>()).add(entity);continue;}
            if(entity instanceof LivingEntity living){if(!TranscenSeverance.transcenPending(living))TranscenDamage.transcenExecute(living,null);}else TranscenExecution.transcenErase(entity);
        }}
        returned.forEach(TranscenExecution::transcenEraseBatch);
        var witnesses=transcenWitnesses();var retired=new ArrayList<Entity>();
        for(var entity:witnesses)if(TRANSCEN_FINISHED.contains(entity))retired.add(entity);
        transcenCommitting=true;
        try{
            if(!retired.isEmpty()&&server.getTickCount()%5==0){
                int size=retired.size();var batch=new ArrayList<Entity>();for(int i=0;i<Math.min(64,size);i++)batch.add(retired.get(Math.floorMod(transcenMaintenanceCursor+i,size)));transcenMaintenanceCursor+=64;
                for(var world:server.getAllLevels()){var same=batch.stream().filter(entity->entity.level()==world&&transcenRetained(world,entity)).toList();TranscenExecution.transcenEraseBatch(world,same);}
            }
            if(!retired.isEmpty())TranscenMirrors.transcenScan(retired,16);
            if(server.getTickCount()%10==0)for(var world:server.getAllLevels()){
                var remnants=new ArrayList<Entity>();for(var entity:transcenEntities(world)){
                    if(transcenExempt(entity)||TranscenSeverance.transcenPending(entity)||TranscenAnnihilation.transcenDoomed(entity))continue;UUID id=TRANSCEN_OBJECTS.get(entity);var root=id==null?null:data.transcenRoots.get(id);
                    if(root!=null&&!root.transcenTerminal)continue;if(transcenRefuse(entity))remnants.add(entity);
                }
                TranscenExecution.transcenEraseBatch(world,remnants);
            }
        }finally{transcenCommitting=false;}
        if(server.getTickCount()%100==0)net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDetail("CLOSURE_AUDIT","roots="+data.transcenRoots.size()+" witnesses="+witnesses.size()+" receipts="+TRANSCEN_RECEIPTS.size()+" edges="+TRANSCEN_EDGES.size());
    }
    private static final boolean transcenRetained(ServerLevel world,Entity entity){
        int id=entity.getId();UUID uuid=entity.getUUID();return world.entityManager.visibleEntityStorage.byId.get(id)==entity||world.entityManager.visibleEntityStorage.byUuid.get(uuid)==entity||world.entityTickList.active.get(id)==entity||world.entityTickList.passive.get(id)==entity||world.entityTickList.iterated!=null&&world.entityTickList.iterated.get(id)==entity||world.entityManager.knownUuids.contains(uuid)||world.getChunkSource().chunkMap.entityMap.containsKey(id);
    }
    public static final void transcenReceipt(ServerPlayer player,UUID root,UUID target,int mask){
        if(transcenLedger==null)return;var entry=transcenLedger.transcenRoots.get(root);if(entry==null||!entry.transcenUuids.contains(target))return;
        Integer previous=TRANSCEN_RECEIPTS.computeIfAbsent(target,key->new HashMap<>()).put(player.getUUID(),mask);
        if(previous==null||previous!=mask)net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDetail("CLOSURE_CLIENT_RECEIPT","root="+root+" target="+target+" player="+player.getUUID()+" mask="+mask);
    }
    private static final synchronized void transcenEdge(String kind,UUID root,UUID object){if(TRANSCEN_EDGES.size()>=8192)TRANSCEN_EDGES.removeFirst();TRANSCEN_EDGES.addLast(kind+":"+root+":"+object);}
    private static final String transcenFamily(Entity entity){return entity.getClass().getName().replaceAll("(?i)(?:[/_$](?:0x)?[0-9a-f]{6,}|[_$][0-9]{3,})+$","");}
    private static final String transcenOrigin(Entity entity){try{var source=entity.getClass().getProtectionDomain().getCodeSource();return source==null||source.getLocation()==null?"":source.getLocation().toExternalForm();}catch(SecurityException failure){transcenFailure("source metadata",failure);return "";}}
    public static final synchronized void transcenFailure(String stage,Throwable failure){if(TRANSCEN_FAILURES.add(stage))com.mojang.logging.LogUtils.getLogger().warn("Closure stage incomplete: "+stage,failure);}
    public static final void transcenReset(MinecraftServer server){
        if(server!=null){var data=transcenLedger(server.overworld());data.transcenRoots.clear();data.transcenIndex.clear();data.setDirty();}
        TRANSCEN_OBJECTS.clear();TRANSCEN_IDENTITIES.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_RECEIPTS.clear();TRANSCEN_EDGES.clear();TRANSCEN_PENDING.clear();TRANSCEN_FINISHED.clear();TranscenTrace.transcenClear();TranscenMirrors.transcenReset();
    }
    public static final void transcenStop(){transcenReset(null);transcenServer=null;transcenLedger=null;transcenLastTick=-1;}
    private static final class TranscenRoot{
        final Set<UUID> transcenUuids=java.util.concurrent.ConcurrentHashMap.newKeySet(),transcenSealed=java.util.concurrent.ConcurrentHashMap.newKeySet();String transcenType,transcenDimension,transcenFamily,transcenOrigin;net.minecraft.world.phys.Vec3 transcenPoint;double transcenRadius=2;long transcenDeadline,transcenCreated;boolean transcenTerminal,transcenAdmission=true;
        TranscenRoot(Entity entity,boolean admission){transcenAdmission=admission;transcenType=entity.getType().toString();transcenDimension=entity.level().dimension().location().toString();transcenPoint=entity.position();transcenCreated=System.currentTimeMillis();transcenDeadline=transcenCreated+4000;transcenFamily=TranscenClosure.transcenFamily(entity);transcenOrigin=TranscenClosure.transcenOrigin(entity);transcenUuids.add(entity.getUUID());}
        TranscenRoot(CompoundTag tag){transcenAdmission=!tag.contains("Admission")||tag.getBoolean("Admission");transcenFamily=tag.getString("Family");transcenOrigin=tag.getString("Origin");transcenCreated=tag.getLong("Created");transcenType=tag.getString("Type");transcenDimension=tag.getString("Dimension");transcenPoint=new net.minecraft.world.phys.Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));transcenRadius=tag.getDouble("Radius");transcenDeadline=tag.getLong("Deadline");transcenTerminal=tag.getBoolean("Terminal");for(var value:tag.getList("Objects",8))transcenUuids.add(UUID.fromString(value.getAsString()));}
        final CompoundTag transcenSave(UUID id){var tag=new CompoundTag();tag.putBoolean("Admission",transcenAdmission);tag.putString("Family",transcenFamily);tag.putString("Origin",transcenOrigin);tag.putLong("Created",transcenCreated);tag.putUUID("Root",id);tag.putString("Type",transcenType);tag.putString("Dimension",transcenDimension);tag.putDouble("X",transcenPoint.x);tag.putDouble("Y",transcenPoint.y);tag.putDouble("Z",transcenPoint.z);tag.putDouble("Radius",transcenRadius);tag.putLong("Deadline",transcenDeadline);tag.putBoolean("Terminal",transcenTerminal);var list=new ListTag();for(UUID uuid:transcenUuids)list.add(StringTag.valueOf(uuid.toString()));tag.put("Objects",list);return tag;}
    }
    public static final class TranscenLedger extends SavedData{
        private final Map<UUID,TranscenRoot> transcenRoots=new java.util.concurrent.ConcurrentHashMap<>();private final Map<UUID,UUID> transcenIndex=new java.util.concurrent.ConcurrentHashMap<>();
        private static final TranscenLedger transcenLoad(CompoundTag tag){var data=new TranscenLedger();for(var value:tag.getList("Roots",10)){var root=(CompoundTag)value;var record=new TranscenRoot(root);UUID id=root.getUUID("Root");data.transcenRoots.put(id,record);for(UUID uuid:record.transcenUuids)data.transcenIndex.put(uuid,id);}return data;}
        public final CompoundTag save(CompoundTag tag){var list=new ListTag();transcenRoots.forEach((id,root)->list.add(root.transcenSave(id)));tag.put("Roots",list);return tag;}
    }
}

