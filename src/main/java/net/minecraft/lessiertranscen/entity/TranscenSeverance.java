package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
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
    public static final Map<UUID,Long> TRANSCEN_CLIENT_UUID_START=new java.util.concurrent.ConcurrentHashMap<>();
    public record TranscenProxy(UUID uuid,Class<?> cls,double x,double y,double z,long startMs){}
    public static final java.util.concurrent.CopyOnWriteArrayList<TranscenProxy> TRANSCEN_CLIENT_PROXIES=new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<Entity,Long> TRANSCEN_DEAD_SINCE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<net.minecraft.world.level.Level,Long> TRANSCEN_LAST_TICK_STEP=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<net.minecraft.world.level.Level,Long> TRANSCEN_LAST_TICK_WALL=Collections.synchronizedMap(new WeakHashMap<>());
    private TranscenSeverance(){}
    public static final boolean transcenForcedZero(Object value){
        if(!(value instanceof LivingEntity entity)||entity instanceof TranscenAvatarContract)return false;
        Float cap=TRANSCEN_SERVER_HEALTH.get(entity);if(cap==null)cap=TRANSCEN_CLIENT_HEALTH.get(entity);
        if(!(cap!=null&&cap<=0)&&!TranscenClosure.transcenStopped(entity)
                &&!(entity.level().isClientSide&&net.minecraft.lessiertranscen.client.TranscenClientClosure.transcenHidden(entity)))return false;
        return !TranscenDamage.transcenIgnored(entity);
    }
    public static final float transcenClampedHealth(LivingEntity entity,float original){float cap=TRANSCEN_SERVER_HEALTH.getOrDefault(entity,TRANSCEN_CLIENT_HEALTH.getOrDefault(entity,original));return cap<=0?0:Math.min(original,cap);}
    public static final boolean transcenMarked(LivingEntity entity){return TRANSCEN_SERVER_TICKS.getOrDefault(entity,TRANSCEN_CLIENT_TICKS.getOrDefault(entity,0))>0;}
    public static final boolean transcenMarkedEntity(Entity entity){return TRANSCEN_SERVER_TICKS.getOrDefault(entity,TRANSCEN_CLIENT_TICKS.getOrDefault(entity,0))>0;}
    public static final boolean transcenPending(Entity entity){return TRANSCEN_SERVER_TICKS.containsKey(entity)||TRANSCEN_CLIENT_TICKS.containsKey(entity);}
    public static final boolean hasPendingOfClass(Class<?> cls){
        if(cls==null)return false;
        synchronized(TRANSCEN_SERVER_TICKS){for(Entity e:TRANSCEN_SERVER_TICKS.keySet())if(cls.isInstance(e))return true;}
        synchronized(TRANSCEN_CLIENT_TICKS){for(Entity e:TRANSCEN_CLIENT_TICKS.keySet())if(cls.isInstance(e))return true;}
        return false;
    }
    static final void transcenCutHealth(LivingEntity attacker,LivingEntity entity,float health){
        if(entity instanceof TranscenAvatarContract||TranscenDamage.transcenIgnored(entity)||attacker!=null&&attacker.getId()==entity.getId())return;
        TranscenPatch.transcenEnsure(entity.getClass());
        transcenAccept(entity,Math.max(0,health));
        if(!entity.level().isClientSide){if(health<=0)TranscenBossSync.transcenZero(entity);TranscenPackets.transcenCut(entity,health);}
        if(attacker!=null){entity.setLastHurtByMob(attacker);entity.invulnerableTime=0;entity.hurtDuration=10;entity.hurtTime=10;entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
    }
    public static final void transcenAccept(LivingEntity entity,float health){
        if(entity instanceof TranscenAvatarContract||TranscenDamage.transcenIgnored(entity))return;
        (entity.level().isClientSide?TRANSCEN_CLIENT_HEALTH:TRANSCEN_SERVER_HEALTH).put(entity,health);
        if(health<=0){(entity.level().isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS).putIfAbsent(entity,0);TRANSCEN_DEAD_SINCE.putIfAbsent(entity,System.nanoTime());TrueHealth.set(entity,0);}
    }
    static final void transcenCutEntity(Entity entity){
        if(entity==null||entity instanceof TranscenAvatarContract||TranscenHiddenEntities.isAnyOwnEntity(entity)||TranscenDamage.transcenIgnored(entity))return;
        transcenAcceptEntity(entity);
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        if(!entity.level().isClientSide)TranscenPackets.transcenCut(entity,0);
    }
    public static final void transcenAcceptEntity(Entity entity){
        if(entity==null||entity instanceof TranscenAvatarContract||TranscenHiddenEntities.isAnyOwnEntity(entity)||TranscenDamage.transcenIgnored(entity))return;
        (entity.level().isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS).putIfAbsent(entity,0);
        TRANSCEN_DEAD_SINCE.putIfAbsent(entity,System.nanoTime());
    }
    private static final void transcenPoof(ServerLevel level,Entity entity){
        for(int i=0;i<20;i++){var random=ThreadLocalRandom.current();level.sendParticles(ParticleTypes.POOF,entity.getRandomX(1),entity.getRandomY(),entity.getRandomZ(1),1,random.nextGaussian()*.02,random.nextGaussian()*.02,random.nextGaussian()*.02,.01);}
    }
    @SubscribeEvent public static final void transcenCycle(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        transcenLevelTick(event.level);
    }
    /** Vanilla-level tick driver: completely independent of MinecraftForge.EVENT_BUS replacement/swallowing. */
    public static final void transcenLevelTick(net.minecraft.world.level.Level world){
        if(world==null)return;
        long step=world.getGameTime();
        long now=System.nanoTime();
        Long lastStep=TRANSCEN_LAST_TICK_STEP.get(world);
        Long lastWall=TRANSCEN_LAST_TICK_WALL.get(world);
        if(lastStep!=null&&lastStep.longValue()==step&&(lastWall==null||now-lastWall.longValue()<40_000_000L))return;
        TRANSCEN_LAST_TICK_STEP.put(world,step);
        TRANSCEN_LAST_TICK_WALL.put(world,now);
        var ticks=world.isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS;
        var caps=world.isClientSide?TRANSCEN_CLIENT_HEALTH:TRANSCEN_SERVER_HEALTH;
        var due=new ArrayList<Entity>();int limit=world.isClientSide?30:21;
        synchronized(ticks){
            for(var entity:new ArrayList<>(ticks.keySet())){
                if(entity.level()!=world)continue;
                long started=TRANSCEN_DEAD_SINCE.computeIfAbsent(entity,key->now-Math.max(0,ticks.get(key))*50_000_000L);
                int next=(int)Math.min(Integer.MAX_VALUE,Math.max(0,(now-started)/50_000_000L));
                ticks.put(entity,next);
                if(next>=limit)due.add(entity);
            }
        }
        if(world instanceof ServerLevel level){for(var entity:due)transcenPoof(level,entity);TranscenExecution.transcenKillBatch(level,due);}
        else if(world instanceof net.minecraft.client.multiplayer.ClientLevel clientLevel&&!due.isEmpty())net.minecraft.lessiertranscen.client.TranscenClientErase.transcenEraseBatch(clientLevel,due);
        for(var entity:due){
            ticks.remove(entity);TRANSCEN_DEAD_SINCE.remove(entity);
            if(!(entity instanceof Player))caps.remove(entity);
        }
        if(world instanceof ServerLevel server)EngenderHooks.tickForcedDeaths(server);
        ConstMethodPatcher.tickAutoRestore();
    }
}
