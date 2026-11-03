package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.*;
import com.example.lessiertranscen.network.TranscenPackets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
/** Cutter left-click: health cap, death ticks, tick/death hooks, two-side sync and final purge. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenSeverance {
    public static final Map<Entity,Float> TRANSCEN_SERVER_HEALTH=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Integer> TRANSCEN_SERVER_TICKS=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Float> TRANSCEN_CLIENT_HEALTH=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Integer> TRANSCEN_CLIENT_TICKS=Collections.synchronizedMap(new WeakHashMap<>());
    private TranscenSeverance(){}
    public static float transcenClampedHealth(LivingEntity entity,float original){return Math.min(original,TRANSCEN_SERVER_HEALTH.getOrDefault(entity,TRANSCEN_CLIENT_HEALTH.getOrDefault(entity,original)));}
    public static boolean transcenMarked(LivingEntity entity){return TRANSCEN_SERVER_TICKS.getOrDefault(entity,TRANSCEN_CLIENT_TICKS.getOrDefault(entity,0))>0;}
    public static boolean transcenPending(Entity entity){return TRANSCEN_SERVER_TICKS.containsKey(entity)||TRANSCEN_CLIENT_TICKS.containsKey(entity);}
    public static void transcenCutHealth(LivingEntity attacker,LivingEntity entity,float health){
        if(entity instanceof TranscenZombieAvatar||TranscenDamage.transcenIgnored(entity)||attacker!=null&&attacker.getId()==entity.getId())return;
        TranscenWeave.transcenEnsure(entity.getClass());
        transcenAccept(entity,Math.max(0,health));
        if(!entity.level().isClientSide){if(health<=0)TranscenBossSync.transcenZero(entity);TranscenPackets.transcenCut(entity,health);}
        if(attacker!=null){entity.setLastHurtByMob(attacker);entity.invulnerableTime=0;entity.hurtDuration=10;entity.hurtTime=10;entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
    }
    public static void transcenAccept(LivingEntity entity,float health){
        if(entity instanceof TranscenZombieAvatar||TranscenDamage.transcenIgnored(entity))return;
        (entity.level().isClientSide?TRANSCEN_CLIENT_HEALTH:TRANSCEN_SERVER_HEALTH).put(entity,health);
        if(health<=0){(entity.level().isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS).putIfAbsent(entity,0);RawHealth.set(entity,0);}
    }
    public static void transcenPoof(ServerLevel level,Entity entity){
        for(int i=0;i<20;i++){var random=ThreadLocalRandom.current();level.sendParticles(ParticleTypes.POOF,entity.getRandomX(1),entity.getRandomY(),entity.getRandomZ(1),1,random.nextGaussian()*.02,random.nextGaussian()*.02,random.nextGaussian()*.02,.01);}
    }
    @SubscribeEvent public static void transcenCycle(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var ticks=event.level.isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS;
        var caps=event.level.isClientSide?TRANSCEN_CLIENT_HEALTH:TRANSCEN_SERVER_HEALTH;
        synchronized(ticks){for(var iterator=ticks.entrySet().iterator();iterator.hasNext();){var entry=iterator.next();var entity=entry.getKey();if(entity.level()!=event.level)continue;int age=entry.getValue()+1;entry.setValue(age);
            if(age==(event.level.isClientSide?30:21)){if(event.level instanceof ServerLevel level)transcenPoof(level,entity);TranscenExecution.transcenKill(entity);if(!(entity instanceof Player))caps.remove(entity);iterator.remove();}
        }}
        if(event.level instanceof ServerLevel server)EngenderHooks.tickForcedDeaths(server);
    }
}
