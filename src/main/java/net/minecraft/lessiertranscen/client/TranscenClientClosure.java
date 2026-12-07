package net.minecraft.lessiertranscen.client;

import java.util.*;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Terminal rendering authority and a bounded, rotating client reconciliation queue. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class TranscenClientClosure{
    private record TranscenSeal(UUID root,int id,UUID target){}
    private static final Map<UUID,TranscenSeal> TRANSCEN_SEALS=new LinkedHashMap<>();
    private static final Map<UUID,java.lang.ref.WeakReference<Entity>> TRANSCEN_WITNESSES=new HashMap<>();
    private static final Set<UUID> TRANSCEN_ROOTS=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.ConcurrentMap<UUID,UUID> TRANSCEN_ROOT_INDEX=new java.util.concurrent.ConcurrentHashMap<>();
    private static long transcenFrameAt;private static Object transcenConnection;private static ClientLevel transcenWorld;private static int transcenCursor,transcenTicks;
    private TranscenClientClosure(){}
    public static final void transcenAccept(TranscenPackets.TranscenSeal packet){
        var world=Minecraft.getInstance().level;if(world==null||!world.dimension().location().equals(packet.world()))return;
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);transcenWorld=world;
        // Visibility is constrained immediately; batch structural retirement on the next frame.
        TRANSCEN_SEALS.put(packet.target(),new TranscenSeal(packet.root(),packet.id(),packet.target()));TRANSCEN_ROOTS.add(packet.root());TRANSCEN_ROOT_INDEX.put(packet.target(),packet.root());
    }
    static final void transcenSealLocal(Entity entity){
        if(TranscenClosure.transcenExempt(entity))return;Object connection=Minecraft.getInstance().getConnection();
        transcenSession(connection);
        TRANSCEN_SEALS.putIfAbsent(entity.getUUID(),new TranscenSeal(entity.getUUID(),entity.getId(),entity.getUUID()));UUID root=TRANSCEN_SEALS.get(entity.getUUID()).root();TRANSCEN_ROOTS.add(root);TRANSCEN_ROOT_INDEX.put(entity.getUUID(),root);TRANSCEN_WITNESSES.put(entity.getUUID(),new java.lang.ref.WeakReference<>(entity));
    }
    private static final void transcenSession(Object connection){if(connection!=transcenConnection){transcenClear();transcenConnection=connection;}}
    public static final UUID transcenRoot(UUID id){UUID root=TRANSCEN_ROOT_INDEX.get(id);return root!=null?root:TRANSCEN_ROOTS.contains(id)?id:null;}
    public static final boolean transcenHidden(Entity entity){return !TranscenClosure.transcenExempt(entity)&&TRANSCEN_SEALS.containsKey(entity.getUUID());}
    @SubscribeEvent public static final void transcenTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;transcenFrame();
    }
    public static final void transcenFrame(){
        TranscenDirectRenderer.beginFrame();
        TranscenClientDefense.onClientRenderFrame();
        long now=System.nanoTime();if(now-transcenFrameAt<50_000_000L)return;transcenFrameAt=now;
        TranscenManifestVisual.transcenTickDirect();
        TranscenRefScrubber.tickScrub();
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);
        var world=Minecraft.getInstance().level;transcenWorld=world;
        if(world==null||TRANSCEN_SEALS.isEmpty())return;transcenTicks++;
        var values=new ArrayList<>(TRANSCEN_SEALS.values());var batch=new ArrayList<TranscenSeal>();for(int i=0;i<Math.min(32,values.size());i++)batch.add(values.get(Math.floorMod(transcenCursor+i,values.size())));transcenCursor+=32;
        transcenReconcile(world,batch);
    }
    private static final void transcenReconcile(ClientLevel world,List<TranscenSeal> seals){
        var selected=new HashMap<UUID,TranscenSeal>();for(var seal:seals)selected.put(seal.target(),seal);
        Set<Entity> stale=Collections.newSetFromMap(new IdentityHashMap<>());
        java.util.function.Consumer<Entity> collect=entity->{if(selected.containsKey(entity.getUUID())&&!TranscenClosure.transcenExempt(entity))stale.add(entity);};
        // One pass through each index for the whole batch. A weak witness is not proof of retention.
        world.entityStorage.entityStorage.byId.values().forEach(collect);world.entityStorage.entityStorage.byUuid.values().forEach(collect);
        world.tickingEntities.active.values().forEach(collect);world.tickingEntities.passive.values().forEach(collect);if(world.tickingEntities.iterated!=null)world.tickingEntities.iterated.values().forEach(collect);
        for(var section:world.entityStorage.sectionStorage.sections.values())section.storage.allInstances.forEach(collect);
        world.partEntities.values().forEach(part->collect.accept(part.getParent()));
        for(var entity:stale)TRANSCEN_WITNESSES.put(entity.getUUID(),new java.lang.ref.WeakReference<>(entity));
        TranscenClientErase.transcenEraseBatch(world,stale);
        var witnesses=new ArrayList<Entity>();TRANSCEN_WITNESSES.values().removeIf(reference->reference.get()==null);
        for(var reference:TRANSCEN_WITNESSES.values()){var entity=reference.get();if(entity!=null)witnesses.add(entity);}
        if(transcenTicks%20==0)for(var entity:witnesses)TranscenMirrors.transcenRenderOwners(entity);
        TranscenMirrors.transcenScan(witnesses,16);
        if(transcenTicks%20==0){
            var masks=new HashMap<UUID,Integer>();selected.keySet().forEach(id->masks.put(id,31));
            java.util.function.BiConsumer<Entity,Integer> present=(entity,bit)->masks.computeIfPresent(entity.getUUID(),(id,mask)->mask&~bit);
            world.entityStorage.entityStorage.byUuid.values().forEach(entity->present.accept(entity,1));world.entityStorage.entityStorage.byId.values().forEach(entity->present.accept(entity,1));
            world.tickingEntities.active.values().forEach(entity->present.accept(entity,2));world.tickingEntities.passive.values().forEach(entity->present.accept(entity,2));if(world.tickingEntities.iterated!=null)world.tickingEntities.iterated.values().forEach(entity->present.accept(entity,2));
            for(var section:world.entityStorage.sectionStorage.sections.values())section.storage.allInstances.forEach(entity->present.accept(entity,4));
            world.partEntities.values().forEach(part->present.accept(part.getParent(),8));
            for(var seal:seals)TranscenPackets.transcenReceipt(seal.root(),seal.target(),masks.get(seal.target()));
        }
    }
    public static final void transcenClear(){TRANSCEN_SEALS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_ROOTS.clear();TRANSCEN_ROOT_INDEX.clear();transcenWorld=null;transcenConnection=null;transcenFrameAt=0;transcenCursor=transcenTicks=0;TranscenAnnihilation.transcenClear(true);TranscenMirrors.transcenReset();}
}
