package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The c5aa7d7 mark -> direct destruction -> strike -> delayed client destruction chain. */
public final class TranscenAnnihilation {
    private record TranscenDoom(ServerLevel world,int entity,UUID uuid,String type,Vec3 position,int started,Entity subject){}
    private static final Map<UUID,TranscenDoom> TRANSCEN_PENDING=new LinkedHashMap<>();
    private record TranscenBoundary(UUID identity,String type,net.minecraft.resources.ResourceLocation world,Vec3 point){
        final boolean transcenMatches(Entity entity){return identity.equals(TranscenClosure.transcenIdentity(entity))||identity.equals(TranscenTrace.transcenRoot(entity))&&world.equals(entity.level().dimension().location())&&type.equals(entity.getClass().getName())&&point.distanceToSqr(entity.position())<=4;}
    }
    private static final Map<UUID,TranscenBoundary> TRANSCEN_SERVER_BANS=new ConcurrentHashMap<>();
    private static final Map<UUID,TranscenBoundary> TRANSCEN_CLIENT_BANS=new ConcurrentHashMap<>();
    private static final Set<UUID> TRANSCEN_MARKS=ConcurrentHashMap.newKeySet();
    private static boolean transcenQuiet;
    private TranscenAnnihilation(){}
    public static final boolean transcenRefuse(Object value){
        if(!(value instanceof Entity entity)||entity instanceof Player||entity.getClass().getName().startsWith("net.minecraft.lessiertranscen."))return false;
        var boundaries=entity.level().isClientSide?TRANSCEN_CLIENT_BANS:TRANSCEN_SERVER_BANS;
        UUID identity=TranscenClosure.transcenIdentity(entity);if(identity!=null&&boundaries.containsKey(identity))return true;
        for(var boundary:boundaries.values())if(boundary.transcenMatches(entity))return true;return false;
    }
    public static final boolean transcenDoomed(Entity entity){return entity.level().isClientSide?TRANSCEN_MARKS.contains(entity.getUUID()):TRANSCEN_PENDING.containsKey(entity.getUUID());}
    public static final boolean hasPendingOfClass(Class<?> cls){
        if(cls==null||TRANSCEN_PENDING.isEmpty())return false;
        for(var doom:TRANSCEN_PENDING.values())if(doom!=null&&cls.isInstance(doom.subject))return true;
        return false;
    }
    static final void transcenBegin(Entity entity){
        if(!(entity.level() instanceof ServerLevel world)||entity instanceof Player||entity instanceof TranscenAvatarContract||TRANSCEN_PENDING.containsKey(entity.getUUID()))return;
        transcenQuiet=false;
        var doom=new TranscenDoom(world,entity.getId(),entity.getUUID(),entity.getClass().getName(),entity.position(),world.getServer().getTickCount(),entity);
        TRANSCEN_SERVER_BANS.put(doom.uuid,new TranscenBoundary(doom.uuid,doom.type,world.dimension().location(),doom.position));
        TRANSCEN_PENDING.put(doom.uuid,doom);entity.setInvulnerable(true);entity.setDeltaMovement(Vec3.ZERO);if(entity instanceof Mob mob)mob.setNoAi(true);
        net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(entity.getClass());
        TranscenRefScrubber.scrubImmediateForVictim(entity);
        if(entity instanceof LivingEntity living)TranscenBossSync.transcenZero(living);
        TranscenPackets.transcenAnnihilation(world,1,doom.entity,doom.uuid,doom.type,doom.position);
        // The model stays registered until the death presentation reaches its final boundary.
    }
    public static final void transcenAdvance(net.minecraft.server.MinecraftServer server){
        var completed=new java.util.HashMap<ServerLevel,java.util.List<Entity>>();
        int boltsThisTick=0;
        for(var iterator=TRANSCEN_PENDING.values().iterator();iterator.hasNext();){var doom=iterator.next();int age=server.getTickCount()-doom.started;
            if(age<10){if(!transcenQuiet&&boltsThisTick<4){var bolt=TranscenHiddenEntities.newLightning(doom.world);bolt.moveTo(doom.position);TranscenAnchor.transcenAddEntityDirect(doom.world,bolt);boltsThisTick++;}continue;}
            if(age<40)continue;
            completed.computeIfAbsent(doom.world,key->new java.util.ArrayList<>()).add(doom.subject);
            TranscenPackets.transcenAnnihilation(doom.world,0,doom.entity,doom.uuid,doom.type,doom.position);
            doom.world.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,doom.position.x,doom.position.y+.5,doom.position.z,20,.5,.5,.5,.1);iterator.remove();
        }
        completed.forEach(TranscenExecution::transcenEraseBatch);
    }
    public static final void transcenClient(int kind,int id,UUID uuid,String type,net.minecraft.resources.ResourceLocation dimension,Vec3 point){
        var world=net.minecraft.client.Minecraft.getInstance().level;if(world==null||!world.dimension().location().equals(dimension))return;
        Entity entity=world.entityStorage.entityStorage.byUuid.get(uuid);
        TRANSCEN_CLIENT_BANS.put(uuid,new TranscenBoundary(uuid,type,dimension,point));
        if(kind==1){TRANSCEN_MARKS.add(uuid);if(entity instanceof LivingEntity living){TranscenSeverance.transcenAccept(living,0);net.minecraft.lessiertranscen.entity.TrueHealth.set(living,0);living.hurtTime=10;living.deathTime=10;}return;}
        if(entity!=null)TranscenExecution.transcenErase(entity);TRANSCEN_MARKS.remove(uuid);
    }
    public static final void transcenTint(LivingEntity living){if(transcenDoomed(living)){living.hurtTime=10;living.deathTime=10;}}
    public static final void transcenQuiet(){transcenQuiet=true;}
    public static final void transcenClear(boolean client){if(client){TRANSCEN_CLIENT_BANS.clear();TRANSCEN_MARKS.clear();}else{TRANSCEN_SERVER_BANS.clear();TRANSCEN_PENDING.clear();transcenQuiet=false;TranscenRefScrubber.clearTargets();}}
}
