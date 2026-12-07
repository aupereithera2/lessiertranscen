package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Independent monotonic decisions; only immutable observations and network writes leave the world thread. */
public final class TranscenManifestClock {
    private static final Object TRANSCEN_GATE=new Object();
    private static final Map<UUID,TranscenSlot> TRANSCEN_SLOTS=new HashMap<>();
    private static volatile long transcenEpoch=System.currentTimeMillis();private static long transcenSequence;
    static{net.minecraft.lessiertranscen.boot.AliceHotSpot.spawnNativeDaemon("LessierTranscen-manifest-clock",()->{while(true){try{Thread.sleep(50L);transcenAdvance();}catch(InterruptedException e){Thread.interrupted();}catch(Throwable ignored){}}});}
    private record TranscenViewer(ServerPlayer player,UUID uuid){}
    private record TranscenDelivery(TranscenSlot slot,int phase){}
    private static final class TranscenSlot{
        final UUID owner;final ResourceLocation world;final MinecraftServer server;final TranscenManifestation state;final long token,epoch;
        final Map<UUID,Long> locks=new HashMap<>();final Set<UUID> ready=new HashSet<>();
        List<TranscenViewer> viewers=List.of();Set<UUID> existing=Set.of();
        long time,previous=System.nanoTime(),combat=Long.MIN_VALUE,overflowDue=-1,stageSince;
        int phase,bolts,issued;boolean target,overflow,probe;String requested;
        TranscenSlot(net.minecraft.world.entity.monster.Zombie avatar,TranscenManifestation state){owner=avatar.getUUID();world=avatar.level().dimension().location();server=avatar.getServer();this.state=state;token=++transcenSequence;epoch=transcenEpoch;if(state.transcenPhase>0)requested="restore_phase";long age=state.transcenCombatAge(avatar.level().getGameTime());if(age>=0){combat=-age;overflowDue=state.transcenOverflowWait(avatar.level().getGameTime());}state.transcenLockAges(avatar.level().getGameTime()).forEach((id,elapsed)->locks.put(id,-elapsed));}
    }
    private TranscenManifestClock(){}
    public static final void transcenPublish(net.minecraft.world.entity.monster.Zombie avatar,TranscenManifestation state,Set<UUID> existing,Boolean overflow){
        if(avatar.level().isClientSide)return;
        if(TranscenNative.isDismissed(avatar)||TranscenNative.read(avatar)<=0){transcenForget(avatar.getUUID());return;}
        var viewers=new ArrayList<TranscenViewer>();for(var player:List.copyOf(avatar.getServer().getPlayerList().getPlayers()))viewers.add(new TranscenViewer(player,player.getUUID()));
        var rawTarget=avatar.getTarget();
        UUID target=(rawTarget==null||TranscenDamage.transcenIgnored(rawTarget))?null:rawTarget.getUUID();
        var joining=new ArrayList<TranscenViewer>();TranscenSlot published;
        synchronized(TRANSCEN_GATE){
            var slot=TRANSCEN_SLOTS.computeIfAbsent(avatar.getUUID(),key->new TranscenSlot(avatar,state));published=slot;if(slot.phase>0)for(var viewer:viewers)if(slot.viewers.stream().noneMatch(old->old.player==viewer.player)){joining.add(viewer);slot.ready.remove(viewer.uuid);}slot.viewers=List.copyOf(viewers);slot.existing=Set.copyOf(existing);slot.target=target!=null;
            if(target!=null){slot.locks.putIfAbsent(target,slot.time);if(slot.combat==Long.MIN_VALUE){slot.combat=slot.time;}}
        }
        for(var viewer:joining)TranscenPackets.transcenAwakening(viewer.player,published.owner,published.world,published.token,published.epoch,published.phase);
        if(state.transcenPhase<3)TranscenLagWatch.transcenEnroll(avatar.getServer());
    }
    public static final Set<UUID> transcenLocks(UUID owner){synchronized(TRANSCEN_GATE){var slot=TRANSCEN_SLOTS.get(owner);return slot==null?null:Set.copyOf(slot.locks.keySet());}}
    public static final boolean transcenProbe(UUID owner){synchronized(TRANSCEN_GATE){var slot=TRANSCEN_SLOTS.get(owner);return slot!=null&&slot.probe;}}
    public static final void transcenRequest(UUID owner,String reason){synchronized(TRANSCEN_GATE){var slot=TRANSCEN_SLOTS.get(owner);if(slot!=null&&slot.phase==0)slot.requested=reason;}}
    static final void transcenRequestAll(MinecraftServer server,String reason){synchronized(TRANSCEN_GATE){for(var slot:TRANSCEN_SLOTS.values())if(slot.server==server&&slot.phase==0)slot.requested=reason;}}
    public static final int transcenBolts(UUID owner){synchronized(TRANSCEN_GATE){var slot=TRANSCEN_SLOTS.get(owner);if(slot==null)return 0;int pulses=Math.min(1,slot.bolts);slot.bolts-=pulses;return pulses;}}
    public static final void transcenAck(ServerPlayer sender,UUID owner,long token,long epoch){
        synchronized(TRANSCEN_GATE){var slot=TRANSCEN_SLOTS.get(owner);if(slot==null||slot.token!=token||slot.epoch!=epoch)return;for(var viewer:slot.viewers)if(viewer.player==sender){slot.ready.add(viewer.uuid);return;}}
    }
    public static final void transcenSave(TranscenManifestation state,net.minecraft.nbt.CompoundTag tag){
        synchronized(TRANSCEN_GATE){for(var slot:TRANSCEN_SLOTS.values())if(slot.state==state){tag.putLong("TranscenClockCombat",slot.combat==Long.MIN_VALUE?-1:slot.time-slot.combat);tag.putLong("TranscenClockOverflow",Math.max(0,slot.overflowDue-slot.time));var locks=new net.minecraft.nbt.ListTag();slot.locks.forEach((id,time)->{var entry=new net.minecraft.nbt.CompoundTag();entry.putUUID("Owner",id);entry.putLong("Age",slot.time-time);locks.add(entry);});tag.put("TranscenClockLocks",locks);return;}}
    }
    private static final boolean transcenReady(TranscenSlot slot){for(var viewer:slot.viewers)if(viewer.player.connection.connection.isConnected()&&!slot.ready.contains(viewer.uuid))return false;return true;}
    private static final void transcenAdvance(){
        try{
            var outgoing=new ArrayList<TranscenDelivery>();long now=System.nanoTime();
            synchronized(TRANSCEN_GATE){
                boolean active=false;
                for(var slot:TRANSCEN_SLOTS.values()){
                    long elapsed=Math.max(0,now-slot.previous);slot.previous=now;if(TranscenLagWatch.transcenPaused){active|=slot.phase==3;continue;}slot.time+=elapsed;
                    if(slot.phase==0){
                        if(slot.combat!=Long.MIN_VALUE&&slot.time-slot.combat>=30_000_000_000L&&ThreadLocalRandom.current().nextInt(slot.target?5400:26000)==0)slot.requested="combat_random";
                        for(var iterator=slot.locks.entrySet().iterator();iterator.hasNext();){var lock=iterator.next();if(slot.time-lock.getValue()<30_000_000_000L)continue;if(slot.existing.contains(lock.getKey())){slot.requested="target_persisted";break;}iterator.remove();}
                        if(slot.requested!=null){slot.phase=1;slot.stageSince=slot.time;slot.state.transcenClockPhase(1,slot.token);outgoing.add(new TranscenDelivery(slot,1));}
                    }else if(slot.phase==1&&slot.time-slot.stageSince>=1_000_000_000L){slot.phase=2;slot.stageSince=slot.time;slot.state.transcenClockPhase(2,slot.token);outgoing.add(new TranscenDelivery(slot,2));}
                    if(slot.phase==2){
                        int pulses=(int)Math.min(5,1+(slot.time-slot.stageSince)/50_000_000L);slot.bolts+=Math.max(0,pulses-slot.issued);slot.issued=pulses;
                        if(slot.time-slot.stageSince>=250_000_000L&&transcenReady(slot)){slot.phase=3;slot.state.transcenClockPhase(3,slot.token);outgoing.add(new TranscenDelivery(slot,3));}
                    }
                    active|=slot.phase==3;
                }
                // No tick, world mutation, logging lock, or server-executor round trip is required here.
                TranscenAllReturn.transcenClockSwitch(active);
            }
            for(var delivery:outgoing){var slot=delivery.slot;if(slot.epoch!=transcenEpoch)continue;for(var viewer:slot.viewers)TranscenPackets.transcenAwakening(viewer.player,slot.owner,slot.world,slot.token,slot.epoch,delivery.phase);
                TranscenDefense.transcenEvent("MANIFEST_CLOCK_STAGE","owner="+slot.owner+" phase="+delivery.phase+" reason="+slot.requested+" token="+slot.token);
            }
        }catch(Throwable failure){TranscenDefense.transcenFatal("independent manifestation clock",failure);}
    }
    public static final void transcenForget(UUID owner){
        TranscenSlot removed;synchronized(TRANSCEN_GATE){removed=TRANSCEN_SLOTS.remove(owner);TranscenAllReturn.transcenClockSwitch(TRANSCEN_SLOTS.values().stream().anyMatch(slot->slot.phase==3));}
        if(removed!=null)for(var viewer:removed.viewers)TranscenPackets.transcenAwakening(viewer.player,owner,removed.world,removed.token,removed.epoch,0);
    }
    public static final void transcenReset(){
        var viewers=new HashSet<ServerPlayer>();long epoch;
        synchronized(TRANSCEN_GATE){for(var slot:TRANSCEN_SLOTS.values())for(var viewer:slot.viewers)viewers.add(viewer.player);TRANSCEN_SLOTS.clear();epoch=++transcenEpoch;TranscenAllReturn.transcenClockSwitch(false);}
        for(var viewer:viewers)TranscenPackets.transcenAwakening(viewer,new UUID(0,0),viewer.level().dimension().location(),0,epoch,0);
    }
}
