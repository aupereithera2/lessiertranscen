package com.example.lessiertranscen.entity;

import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.*;
import com.example.lessiertranscen.network.TranscenPackets;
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
    private int transcenPhase;
    private long transcenSince;
    public int transcenPhase(){return transcenPhase;}
    public boolean transcenComplete(){return transcenPhase==3;}
    public void transcenTick(TranscenZombieAvatar avatar){
        var world=(ServerLevel)avatar.level();long now=world.getGameTime();
        if(transcenPhase==0){
            var target=avatar.getTarget();if(target!=null)transcenLocks.putIfAbsent(target.getUUID(),now);
            for(var iterator=transcenLocks.entrySet().iterator();iterator.hasNext();){var lock=iterator.next();
                if(now-lock.getValue()<600)continue;
                boolean exists=false;for(var dimension:world.getServer().getAllLevels())if(dimension.getEntity(lock.getKey())!=null){exists=true;break;}
                if(!exists){iterator.remove();continue;}
                transcenPhase=1;transcenSince=now;transcenLocks.clear();transcenSend(avatar);break;
            }
        }else if(transcenPhase==1&&now-transcenSince>=20){transcenPhase=2;transcenSince=now;transcenSend(avatar);}
        if(transcenPhase==2){
            long age=now-transcenSince;
            if(age<5){for(int i=0;i<20;i++){var lightning=new LessierTranscenLightning(TranscenMod.LIGHTNING.get(),world);lightning.setAttacker(avatar);lightning.moveTo(avatar.position());world.addFreshEntity(lightning);}}
            else{transcenPhase=3;transcenSince=now;avatar.setDeltaMovement(Vec3.ZERO);avatar.getNavigation().stop();transcenSend(avatar);TranscenAllReturn.transcenSet(false,true);}
        }
        if(transcenPhase>0&&avatar.tickCount%20==0)transcenSend(avatar);
    }
    public void transcenSend(TranscenZombieAvatar avatar){TranscenPackets.transcenForm(avatar,transcenPhase,transcenSince);}
    public void transcenSave(CompoundTag tag){
        tag.putInt("TranscenManifestPhase",transcenPhase);tag.putLong("TranscenManifestSince",transcenSince);
        var locks=new ListTag();transcenLocks.forEach((uuid,since)->{var entry=new CompoundTag();entry.putUUID("Owner",uuid);entry.putLong("Since",since);locks.add(entry);});tag.put("TranscenManifestLocks",locks);
    }
    public void transcenLoad(CompoundTag tag){
        transcenPhase=Math.max(0,Math.min(3,tag.getInt("TranscenManifestPhase")));transcenSince=tag.getLong("TranscenManifestSince");transcenLocks.clear();
        for(var entry:tag.getList("TranscenManifestLocks",Tag.TAG_COMPOUND))if(entry instanceof CompoundTag lock&&lock.hasUUID("Owner"))transcenLocks.put(lock.getUUID("Owner"),lock.getLong("Since"));
    }
    @SubscribeEvent public static void transcenSweep(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        transcenServer(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
    }
    /** Vanilla-server tail fallback: independent of a replaced/cancelled Forge event bus. */
    public static void transcenServer(net.minecraft.server.MinecraftServer server){
        if(server==null||transcenSweeping||transcenServerOwner==server&&transcenServerTick==server.getTickCount())return;
        transcenServerOwner=server;transcenServerTick=server.getTickCount();transcenSweeping=true;
        try{transcenCore(server);}finally{transcenSweeping=false;}
    }
    private static void transcenCore(net.minecraft.server.MinecraftServer server){
        for(var world:server.getAllLevels())TranscenAnchor.transcenMaintain(world);
        boolean active=false;
        for(var world:server.getAllLevels())if(TranscenPresence.transcenAll(world).stream().anyMatch(avatar->avatar.transcenManifested()&&!avatar.transcenDismissed()&&avatar.getHealth()>0)){active=true;break;}
        TranscenAllReturn.transcenSet(false,active);if(server.getTickCount()%20==0)TranscenPackets.transcenAllState(active);if(!active)return;
        // One global pass per server tick, regardless of how many manifestations exist.
        for(var world:server.getAllLevels()){
            var targets=new ArrayList<Entity>();world.getAllEntities().forEach(targets::add);var erased=new ArrayList<Entity>();
            for(var entity:targets){
                if(entity instanceof TranscenZombieAvatar||entity instanceof LessierTranscenLightning||TranscenDamage.transcenIgnored(entity))continue;
                if(entity instanceof LivingEntity living){
                    if(TranscenSeverance.TRANSCEN_SERVER_HEALTH.containsKey(living)&&living instanceof ServerPlayer)continue;
                    TranscenWeave.transcenEnsure(living.getClass());TranscenBossSync.transcenRemember(living);living.setSilent(true);
                    float health=Math.max(0,TranscenDamage.currentHealth(living));if(health>0)EngenderHooks.applyKarmaHit(living,health);
                    TranscenSeverance.TRANSCEN_SERVER_HEALTH.put(living,0F);TranscenSeverance.TRANSCEN_SERVER_TICKS.remove(living);RawHealth.set(living,0);living.dead=true;
                    TranscenBossSync.transcenZero(living);TranscenPackets.transcenCut(living,0);
                    if(living instanceof ServerPlayer player){player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHealthPacket(0,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));player.dead=false;player.die(world.damageSources().genericKill());continue;}
                }
                erased.add(entity);
            }
            TranscenExecution.transcenEraseBatch(world,erased);
        }
    }
    public static boolean transcenAllowAdd(net.minecraft.world.level.entity.EntityAccess value){
        return !TranscenAllReturn.transcenServerActive()||!(value instanceof Entity entity)||entity.level().isClientSide||entity instanceof TranscenZombieAvatar||entity instanceof LessierTranscenLightning||entity instanceof net.minecraft.world.entity.player.Player;
    }
    public static void transcenEnd(){transcenServerOwner=null;transcenServerTick=Integer.MIN_VALUE;TranscenAllReturn.transcenSet(false,false);}
    @SubscribeEvent public static void transcenStopped(ServerStoppedEvent event){transcenEnd();}
}
