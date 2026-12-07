package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenManifestation {
    private final Map<UUID,Long> transcenLocks=new LinkedHashMap<>();
    private static net.minecraft.server.MinecraftServer transcenServerOwner;
    private static int transcenServerTick=Integer.MIN_VALUE;
    private static boolean transcenSweeping;
    public volatile int transcenPhase;
    private volatile long transcenSince;
    private long transcenFirstCombat=-1,transcenNextOverflow=-1;
    private long transcenRestoredCombat=-1,transcenRestoredOverflow=-1;
    private final Map<UUID,Long> transcenRestoredLocks=new HashMap<>();
    public final long transcenCombatAge(long worldTime){return transcenRestoredCombat>=0?transcenRestoredCombat:transcenFirstCombat<0?-1:Math.max(0,worldTime-transcenFirstCombat)*50_000_000L;}
    public final long transcenOverflowWait(long worldTime){return transcenRestoredOverflow>=0?transcenRestoredOverflow:transcenNextOverflow>=0?Math.max(0,transcenNextOverflow-worldTime)*50_000_000L:Math.max(0,30_000_000_000L-Math.max(0,transcenCombatAge(worldTime)));}
    public final Map<UUID,Long> transcenLockAges(long worldTime){var result=new HashMap<UUID,Long>();transcenLocks.forEach((id,time)->result.put(id,transcenRestoredLocks.getOrDefault(id,Math.max(0,worldTime-time)*50_000_000L)));return result;}
    private static final float TRANSCEN_OVERFLOW_HEALTH=2_100_000_000F;
    public final void transcenTick(net.minecraft.world.entity.monster.Zombie avatar){
        var world=(ServerLevel)avatar.level();long now=world.getGameTime();var target=avatar.getTarget();
        if(target!=null&&!TranscenDamage.transcenIgnored(target)){transcenLocks.putIfAbsent(target.getUUID(),now);if(transcenFirstCombat<0)transcenFirstCombat=now;}
        var pl=world.getServer().getPlayerList();
        transcenLocks.keySet().removeIf(id->{var p=pl.getPlayer(id);return p!=null&&TranscenDamage.transcenIgnored(p);});
        var existing=new HashSet<UUID>();
        for(UUID id:transcenLocks.keySet()){if(TranscenLivingIndex.containsServerUuid(id)){existing.add(id);continue;}for(var dimension:world.getServer().getAllLevels())if(dimension.entityManager.visibleEntityStorage.byUuid.containsKey(id)){existing.add(id);break;}}
        TranscenManifestClock.transcenPublish(avatar,this,existing,null);
        int pulses=TranscenManifestClock.transcenBolts(avatar.getUUID());
        for(int pulse=0;pulse<pulses;pulse++)for(int i=0;i<20;i++){var lightning=TranscenHiddenEntities.newLightning(world);((TranscenLightningContract)lightning).setAttacker(avatar);lightning.moveTo(avatar.position());TranscenAnchor.transcenAddEntityDirect(world,lightning);}
        if(transcenPhase==3){avatar.setDeltaMovement(Vec3.ZERO);avatar.getNavigation().stop();}
        if(transcenPhase>0&&avatar.tickCount%20==0)transcenSend(avatar);
    }
    public final void transcenPublish(net.minecraft.world.entity.monster.Zombie avatar){
        if(avatar.level().isClientSide)return;var target=avatar.getTarget();if(target!=null&&TranscenDamage.transcenIgnored(target))target=null;
        var finalTarget=target;var tracked=TranscenManifestClock.transcenLocks(avatar.getUUID());if(tracked!=null)transcenLocks.keySet().removeIf(id->!tracked.contains(id)&&(finalTarget==null||!finalTarget.getUUID().equals(id)));
        var pl=avatar.getServer().getPlayerList();
        transcenLocks.keySet().removeIf(id->{var p=pl.getPlayer(id);return p!=null&&TranscenDamage.transcenIgnored(p);});
        var existing=new HashSet<UUID>();
        if(target!=null){transcenLocks.putIfAbsent(target.getUUID(),avatar.level().getGameTime());if(transcenFirstCombat<0)transcenFirstCombat=avatar.level().getGameTime();existing.add(target.getUUID());}
        for(UUID id:transcenLocks.keySet()){if(TranscenLivingIndex.containsServerUuid(id)){existing.add(id);continue;}for(var world:avatar.getServer().getAllLevels())if(world.entityManager.visibleEntityStorage.byUuid.containsKey(id)){existing.add(id);break;}}
        TranscenManifestClock.transcenPublish(avatar,this,existing,null);
    }
    public final void transcenClockPhase(int phase,long token){transcenPhase=phase;transcenSince=token;}
    final void transcenImmediate(net.minecraft.world.entity.monster.Zombie avatar,String reason){transcenPublish(avatar);TranscenManifestClock.transcenRequest(avatar.getUUID(),reason);}
    private static final boolean transcenOverflow(ServerLevel world){
        if(TranscenLivingIndex.hasServerOverflowHealth(TRANSCEN_OVERFLOW_HEALTH))return true;
        var server=world.getServer();if(server==null)return false;
        for(var level:server.getAllLevels())for(var entity:level.getAllEntities())
            if(entity instanceof LivingEntity living&&(living.getHealth()>TRANSCEN_OVERFLOW_HEALTH||living.getMaxHealth()>TRANSCEN_OVERFLOW_HEALTH))return true;
        return false;
    }
    public final void transcenSend(net.minecraft.world.entity.monster.Zombie avatar){TranscenPackets.transcenForm(avatar,transcenPhase,transcenSince);}
    public final void transcenSave(CompoundTag tag){
        TranscenManifestClock.transcenSave(this,tag);
        tag.putInt("TranscenManifestPhase",transcenPhase);tag.putLong("TranscenManifestSince",transcenSince);
        tag.putLong("TranscenFirstCombat",transcenFirstCombat);tag.putLong("TranscenNextOverflow",transcenNextOverflow);
        var locks=new ListTag();transcenLocks.forEach((uuid,since)->{var entry=new CompoundTag();entry.putUUID("Owner",uuid);entry.putLong("Since",since);locks.add(entry);});tag.put("TranscenManifestLocks",locks);
    }
    final void transcenLoad(CompoundTag tag){
        transcenRestoredCombat=tag.contains("TranscenClockCombat")?tag.getLong("TranscenClockCombat"):-1;transcenRestoredOverflow=tag.contains("TranscenClockOverflow")?tag.getLong("TranscenClockOverflow"):-1;
        transcenRestoredLocks.clear();for(var value:tag.getList("TranscenClockLocks",10)){var entry=(CompoundTag)value;transcenRestoredLocks.put(entry.getUUID("Owner"),entry.getLong("Age"));}
        transcenPhase=Math.max(0,Math.min(3,tag.getInt("TranscenManifestPhase")));transcenSince=tag.getLong("TranscenManifestSince");transcenLocks.clear();
        transcenFirstCombat=tag.contains("TranscenFirstCombat")?tag.getLong("TranscenFirstCombat"):-1;
        transcenNextOverflow=tag.contains("TranscenNextOverflow")?tag.getLong("TranscenNextOverflow"):-1;
        for(var entry:tag.getList("TranscenManifestLocks",Tag.TAG_COMPOUND))if(entry instanceof CompoundTag lock&&lock.hasUUID("Owner"))transcenLocks.put(lock.getUUID("Owner"),lock.getLong("Since"));
    }
    @SubscribeEvent public static final void transcenSweep(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        transcenServer(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
    }
    /** Vanilla-server tail fallback: independent of a replaced/cancelled Forge event bus. */
    public static final void transcenServer(net.minecraft.server.MinecraftServer server){
        if(server==null||transcenSweeping||transcenServerOwner==server&&transcenServerTick==server.getTickCount())return;
        transcenServerOwner=server;transcenServerTick=server.getTickCount();transcenSweeping=true;
        try{TranscenClosure.transcenTick(server);TranscenRefScrubber.tickScrub();transcenCore(server);}finally{transcenSweeping=false;}
    }
    private static final void transcenCore(net.minecraft.server.MinecraftServer server){
        boolean eligible=false;
        for(var world:server.getAllLevels()){
            TranscenSeverance.transcenLevelTick(world);
            TranscenAnchor.transcenMaintain(world);
            if(TranscenPresence.transcenAll(world).stream().anyMatch(avatar->avatar instanceof TranscenAvatarContract c&&!c.transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0))eligible=true;
        }
        TranscenLagWatch.transcenObserve(server,eligible);
        if(TranscenLagWatch.transcenSevere(server))for(var world:server.getAllLevels())for(var avatar:TranscenPresence.transcenAll(world))
            if(avatar instanceof TranscenAvatarContract c&&!c.transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)c.transcenLagManifest();
        boolean active=false;
        for(var world:server.getAllLevels())if(TranscenPresence.transcenAll(world).stream().anyMatch(avatar->avatar instanceof TranscenAvatarContract c&&c.transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)){active=true;break;}
        if(server.getTickCount()%20==0)TranscenPackets.transcenAllState(TranscenAllReturn.transcenServer);if(!active){TranscenAnnihilation.transcenAdvance(server);return;}
        // One global pass per server tick, regardless of how many manifestations exist.
        for(var world:server.getAllLevels()){
            var targets=TranscenClosure.transcenEntities(world);
            for(var entity:targets){
                if(entity instanceof TranscenAvatarContract||entity instanceof TranscenLightningContract||TranscenDamage.transcenIgnored(entity)||TranscenAnnihilation.transcenDoomed(entity))continue;
                if(entity instanceof LivingEntity living){
                    if(TranscenSeverance.TRANSCEN_SERVER_HEALTH.containsKey(living)&&living instanceof ServerPlayer)continue;
                    TranscenPatch.transcenEnsure(living.getClass());TranscenBossSync.transcenRemember(living);living.setSilent(true);
                    float health;try{health=Math.max(0,TranscenDamage.currentHealth(living));}catch(RuntimeException failure){health=Math.max(0,TrueHealth.get(living));TranscenClosure.transcenFailure("manifestation health getter",failure);}
                    UUID root=TranscenClosure.transcenMark(living);TranscenSeverance.transcenAccept(living,0);
                    try(var scope=TranscenTrace.transcenEnter(root)){if(health>0)EngenderHooks.applyKarmaHit(living,health);}catch(RuntimeException failure){TranscenClosure.transcenFailure("manifestation karma callback",failure);}
                    TranscenSeverance.TRANSCEN_SERVER_HEALTH.put(living,0F);TranscenSeverance.TRANSCEN_SERVER_TICKS.remove(living);TrueHealth.set(living,0);living.dead=true;
                    TranscenBossSync.update(living);
                    if(living instanceof ServerPlayer player){TranscenBossSync.transcenZero(living);TranscenPackets.transcenCut(living,0);player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHealthPacket(0,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));player.dead=false;player.die(world.damageSources().genericKill());continue;}
                }
                TranscenAnnihilation.transcenBegin(entity);
            }
        }
        TranscenAnnihilation.transcenAdvance(server);
    }
    public static final boolean transcenAllowAdd(net.minecraft.world.level.entity.EntityAccess value){
        if(TranscenClosure.transcenRefuse(value))return false;
        if(TranscenAnnihilation.transcenRefuse(value))return false;
        if(!TranscenAllReturn.transcenActive&&value instanceof Entity entity
                &&!TranscenSeverance.transcenPending(entity)&&!TranscenAnnihilation.transcenDoomed(entity)
                &&net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isClassNeutered(entity.getClass())){
            net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreClass(entity.getClass());
        }
        return !TranscenAllReturn.transcenServer||!(value instanceof Entity entity)||entity.level().isClientSide||entity instanceof TranscenAvatarContract||entity instanceof TranscenLightningContract||entity instanceof net.minecraft.world.entity.player.Player;
    }
    public static final void transcenEnd(){TranscenManifestClock.transcenReset();TranscenClosure.transcenStop();TranscenLagWatch.transcenStop();TranscenAnnihilation.transcenClear(false);net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreAll();transcenServerOwner=null;transcenServerTick=Integer.MIN_VALUE;TranscenAllReturn.transcenSet(false,false);}
    @SubscribeEvent public static final void transcenStopped(ServerStoppedEvent event){transcenEnd();}
}
