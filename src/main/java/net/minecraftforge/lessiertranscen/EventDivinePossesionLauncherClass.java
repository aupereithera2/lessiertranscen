package net.minecraftforge.lessiertranscen;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Independent monotonic decisions; only immutable observations and network writes leave the world thread. */
public final class EventDivinePossesionLauncherClass
{
    private static final Object TRANSCEN_GATE=new Object();
    private static final Map<UUID,TranscenSlot> TRANSCEN_SLOTS=new TranscenOwnMap<>();
    private static volatile long transcenEpoch=System.currentTimeMillis();private static long transcenSequence;
    static
    {
        net.minecraftforge.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("LessierTranscen-manifest-clock",new Runnable()
        {
            @Override
            public final void run()
            {
                while(true)
                {
                    try
                    {
                        Thread.sleep(50L);
                        transcenAdvance();
                    }catch(InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    }catch(Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EventDivinePossesionLauncherClass.java:31", ignored); }
                }
            }
        });
    }
    private record TranscenViewer(ServerPlayer player,UUID uuid)
    {}
    private record TranscenDelivery(TranscenSlot slot,int phase)
    {}
    private static final class TranscenSlot
    {
        final UUID owner;final ResourceLocation world;final MinecraftServer server;final EventDivinePossessionProcessClass state;final long token,epoch;
        final Map<UUID,Long> locks=new TranscenOwnMap<>();final Set<UUID> ready=new TranscenOwnSet<>();
        List<TranscenViewer> viewers=List.of();Set<UUID> existing=Set.of();
        long time,previous=System.nanoTime(),combat=Long.MIN_VALUE,overflowDue=-1,stageSince,lastDiamondCheckNs;
        int phase,bolts,issued;boolean target;final boolean overflow,probe;String requested;
        TranscenSlot(net.minecraft.world.entity.monster.Zombie avatar,EventDivinePossessionProcessClass state)
        {
            overflow=false;probe=false;
            owner=avatar.getUUID();world=avatar.level().dimension().location();server=avatar.getServer();this.state=state;token=++transcenSequence;epoch=transcenEpoch;
            if(state.transcenPhase>0)requested="restore_phase";
            long age=EventDivinePossessionProcessClass.transcenCombatAge(state, avatar.level().getGameTime());
            if(age>=0)
            {combat=-age;overflowDue=EventDivinePossessionProcessClass.transcenOverflowWait(state, avatar.level().getGameTime());}
            for(Map.Entry<UUID,Long> lockEntry:EventDivinePossessionProcessClass.transcenLockAges(state, avatar.level().getGameTime()).entrySet())
            {
                locks.put(lockEntry.getKey(),-lockEntry.getValue());
            }
        }
    }
    private EventDivinePossesionLauncherClass()
    {}
    static final void transcenPublish(net.minecraft.world.entity.monster.Zombie avatar,EventDivinePossessionProcessClass state,Set<UUID> existing,Boolean overflow)
    {
        if(avatar.level().isClientSide)return;
        if(TranscenNative.isDismissed(avatar)||TranscenNative.read(avatar)<=0)
        {transcenForget(avatar.getUUID());return;}
        MinecraftServer server = avatar.getServer();
        if (server == null) {
            return;
        }
        List<TranscenViewer> viewers=new ArrayList<>();
        if (server.getPlayerList() != null) {
            for(ServerPlayer player:List.copyOf(server.getPlayerList().getPlayers())) {
                viewers.add(new TranscenViewer(player,player.getUUID()));
            }
        }
        net.minecraft.world.entity.LivingEntity currentTarget=avatar.getTarget();
        UUID target=(currentTarget==null||AvatarAbsoluteDamageClass.transcenIgnored(currentTarget))?null:currentTarget.getUUID();
        List<TranscenViewer> joining=new ArrayList<>();TranscenSlot published;
        synchronized(TRANSCEN_GATE)
        {
            TranscenSlot slot=TRANSCEN_SLOTS.get(avatar.getUUID());
            if(slot==null)
            {
                slot=new TranscenSlot(avatar,state);
                TRANSCEN_SLOTS.put(avatar.getUUID(),slot);
            }
            published=slot;
            if(slot.phase>0)
            {
                for(TranscenViewer viewer:viewers)
                {
                    boolean seen=false;
                    for(TranscenViewer previousViewer:slot.viewers)
                    {
                        if(previousViewer.player==viewer.player)
                        {seen=true;break;}
                    }
                    if(!seen)
                    {joining.add(viewer);slot.ready.remove(viewer.uuid);}
                }
            }
            slot.viewers=List.copyOf(viewers);slot.existing=Set.copyOf(existing);slot.target=target!=null;
            if(target!=null)
            {slot.locks.putIfAbsent(target,slot.time);if(slot.combat==Long.MIN_VALUE)
            {slot.combat=slot.time;}}
        }
        for(TranscenViewer viewer:joining)NetworkPackets.transcenAwakening(viewer.player,published.owner,published.world,published.token,published.epoch,published.phase);
        if(state.transcenPhase<3)EventDivinePossesionLaggingLauncherClass.transcenEnroll(avatar.getServer());
    }
    static final Set<UUID> transcenLocks(UUID owner)
    {synchronized(TRANSCEN_GATE)
    {TranscenSlot slot=TRANSCEN_SLOTS.get(owner);return slot==null?null:Set.copyOf(slot.locks.keySet());}}
    private static final boolean transcenProbe(UUID owner)
    {synchronized(TRANSCEN_GATE)
    {TranscenSlot slot=TRANSCEN_SLOTS.get(owner);return slot!=null&&slot.probe;}}
    static final void transcenRequest(UUID owner,String reason)
    {synchronized(TRANSCEN_GATE)
    {TranscenSlot slot=TRANSCEN_SLOTS.get(owner);if(slot!=null&&slot.phase==0)slot.requested=reason;}}
    static final void transcenRequestAll(MinecraftServer server,String reason)
    {synchronized(TRANSCEN_GATE)
    {for(TranscenSlot slot:TRANSCEN_SLOTS.values())if(slot.server==server&&slot.phase==0)slot.requested=reason;}}
    static final int transcenBolts(UUID owner)
    {synchronized(TRANSCEN_GATE)
    {TranscenSlot slot=TRANSCEN_SLOTS.get(owner);if(slot==null)return 0;int pulses=Math.min(1,slot.bolts);slot.bolts-=pulses;return pulses;}}
    static final void transcenAck(ServerPlayer sender,UUID owner,long token,long epoch)
    {
        synchronized(TRANSCEN_GATE)
        {TranscenSlot slot=TRANSCEN_SLOTS.get(owner);if(slot==null||slot.token!=token||slot.epoch!=epoch)return;for(TranscenViewer viewer:slot.viewers)if(viewer.player==sender)
        {slot.ready.add(viewer.uuid);return;}}
    }
    static final void transcenSave(EventDivinePossessionProcessClass state,net.minecraft.nbt.CompoundTag tag)
    {
        synchronized(TRANSCEN_GATE)
        {
            for(TranscenSlot slot:TRANSCEN_SLOTS.values())
            {
                if(slot.state==state)
                {
                    tag.putLong("TranscenClockCombat",slot.combat==Long.MIN_VALUE?-1:slot.time-slot.combat);
                    tag.putLong("TranscenClockOverflow",Math.max(0,slot.overflowDue-slot.time));
                    net.minecraft.nbt.ListTag locks=new net.minecraft.nbt.ListTag();
                    for(Map.Entry<UUID,Long> lockEntry:slot.locks.entrySet())
                    {
                        net.minecraft.nbt.CompoundTag entry=new net.minecraft.nbt.CompoundTag();
                        entry.putUUID("Owner",lockEntry.getKey());
                        entry.putLong("Age",slot.time-lockEntry.getValue());
                        locks.add(entry);
                    }
                    tag.put("TranscenClockLocks",locks);
                    return;
                }
            }
        }
    }
    private static final boolean transcenReady(TranscenSlot slot)
    {for(TranscenViewer viewer:slot.viewers)if(viewer.player.connection.connection.isConnected()&&!slot.ready.contains(viewer.uuid))return false;return true;}
    private static final void transcenAdvance()
    {
        try
        {
            List<TranscenDelivery> outgoing=new ArrayList<>();long now=System.nanoTime();
            synchronized(TRANSCEN_GATE)
            {
                boolean active=false;
                boolean clockPaused = EventDivinePossesionLaggingLauncherClass.isEffectivelyPaused();
                for(TranscenSlot slot:TRANSCEN_SLOTS.values())
                {
                    long elapsed=Math.max(0,now-slot.previous);slot.previous=now;if(clockPaused)
                    {active|=slot.phase>=1;continue;}slot.time+=elapsed;
                    if ((slot.requested != null || slot.phase > 0) && slot.server != null && slot.server.getPlayerList() != null) {
                        try {
                            List<ServerPlayer> currentPlayers = List.copyOf(slot.server.getPlayerList().getPlayers());
                            if (!currentPlayers.isEmpty()) {
                                List<TranscenViewer> refreshed = new ArrayList<>();
                                for (ServerPlayer player : currentPlayers) {
                                    if (player != null) {
                                        refreshed.add(new TranscenViewer(player, player.getUUID()));
                                    }
                                }
                                slot.viewers = List.copyOf(refreshed);
                            }
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EventDivinePossesionLauncherClass.java:185", ignored); 
                        }
                    }
                    if(slot.phase==0)
                    {
                        if(slot.requested==null&&(slot.lastDiamondCheckNs==0L||now-slot.lastDiamondCheckNs>=1_000_000_000L))
                        {
                            slot.lastDiamondCheckNs=now;
                            if(EventDivinePossessionProcessClass.serverHasPlayersWithoutDiamondSword(slot.server))
                            {slot.requested="no_diamond_sword";}
                        }
                        if(slot.combat!=Long.MIN_VALUE&&slot.time-slot.combat>=30_000_000_000L&&ThreadLocalRandom.current().nextInt(slot.target?5400:26000)==0)slot.requested="combat_random";
                        for(Iterator<Map.Entry<UUID,Long>> iterator=slot.locks.entrySet().iterator();iterator.hasNext();)
                        {Map.Entry<UUID,Long> lock=iterator.next();if(slot.time-lock.getValue()<30_000_000_000L)continue;if(slot.existing.contains(lock.getKey()))
                        {slot.requested="target_persisted";break;}iterator.remove();}
                        if(slot.requested!=null)
                        {slot.phase=1;slot.stageSince=slot.time;EventDivinePossessionProcessClass.transcenClockPhase(slot.state, 1,slot.token);outgoing.add(new TranscenDelivery(slot,1));}
                    }else if(slot.phase==1&&slot.time-slot.stageSince>=1_000_000_000L)
                    {slot.phase=2;slot.stageSince=slot.time;EventDivinePossessionProcessClass.transcenClockPhase(slot.state, 2,slot.token);outgoing.add(new TranscenDelivery(slot,2));}
                    if(slot.phase==2)
                    {
                        int pulses=(int)Math.min(5,1+(slot.time-slot.stageSince)/50_000_000L);slot.bolts+=Math.max(0,pulses-slot.issued);slot.issued=pulses;
                        boolean lowTpsTimeout = slot.requested != null && slot.requested.startsWith("tps_below_")
                                && slot.time - slot.stageSince >= 5_000_000_000L;
                        if(slot.time-slot.stageSince>=250_000_000L&&(transcenReady(slot)||lowTpsTimeout))
                        {slot.phase=3;EventDivinePossessionProcessClass.transcenClockPhase(slot.state, 3,slot.token);outgoing.add(new TranscenDelivery(slot,3));
                            if (AllReturnClass.transcenActive && !AllReturnClass.transcenAnnihilateAllMode) {
                                AllReturnClass.recheckDiamondSwordAndAnnihilateIfActive();
                            }
                        }
                    }
                    active|=slot.phase>=1;
                }
                if (active) {
                    AllReturnClass.transcenClockSwitch(true);
                }
            }
            for(TranscenDelivery delivery:outgoing)
            {TranscenSlot slot=delivery.slot;if(slot.epoch!=transcenEpoch)continue;for(TranscenViewer viewer:slot.viewers)NetworkPackets.transcenAwakening(viewer.player,slot.owner,slot.world,slot.token,slot.epoch,delivery.phase);
                AvatarDefense1.transcenEvent("MANIFEST_CLOCK_STAGE","owner="+slot.owner+" phase="+delivery.phase+" reason="+slot.requested+" token="+slot.token);
            }
        }catch(Throwable failure)
        {AvatarDefense1.transcenFatal("independent manifestation clock",failure);}
    }
    static final void transcenForget(UUID owner)
    {
        TranscenSlot removed;
        synchronized(TRANSCEN_GATE)
        {
            removed=TRANSCEN_SLOTS.remove(owner);
        }
        if(removed!=null)for(TranscenViewer viewer:removed.viewers)NetworkPackets.transcenAwakening(viewer.player,owner,removed.world,removed.token,removed.epoch,0);
    }
    static final void transcenReset()
    {
        Set<ServerPlayer> viewers=new HashSet<>();long epoch;
        synchronized(TRANSCEN_GATE)
        {for(TranscenSlot slot:TRANSCEN_SLOTS.values())for(TranscenViewer viewer:slot.viewers)viewers.add(viewer.player);TRANSCEN_SLOTS.clear();epoch=++transcenEpoch;}
        for(ServerPlayer viewer:viewers)NetworkPackets.transcenAwakening(viewer,new UUID(0,0),viewer.level().dimension().location(),0,epoch,0);
    }
}
