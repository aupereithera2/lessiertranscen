package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.network.NetworkPackets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The c5aa7d7 mark to direct destruction to strike to delayed client destruction chain. */
public final class TranscenAnnihilation
{
    private record TranscenDoom(ServerLevel world,int entity,UUID uuid,String type,Vec3 position,int started,Entity subject)
    {}
    private static final Map<UUID,TranscenDoom> TRANSCEN_PENDING=new LinkedHashMap<>();
    private record TranscenBoundary(UUID identity,String type,net.minecraft.resources.ResourceLocation world,Vec3 point)
    {
        private static final boolean transcenMatches(TranscenBoundary self, Entity entity)
        {return self.identity.equals(AvatarAbsoluteKillClass.transcenIdentity(entity))||self.identity.equals(AvatarAbsoluteKillClass.transcenRoot(entity))&&self.world.equals(entity.level().dimension().location())&&self.type.equals(entity.getClass().getName())&&self.point.distanceToSqr(entity.position())<=4;}
    }
    private static final Map<UUID,TranscenBoundary> TRANSCEN_SERVER_BANS=new ConcurrentHashMap<>();
    private static final Map<UUID,TranscenBoundary> TRANSCEN_CLIENT_BANS=new ConcurrentHashMap<>();
    private static final Set<UUID> TRANSCEN_MARKS=ConcurrentHashMap.newKeySet();
    private static boolean transcenQuiet;
    private TranscenAnnihilation()
    {}
    public static final boolean transcenRefuse(Object value)
    {
        if(!(value instanceof Entity))return false;
        Entity entity=(Entity)value;
        if(entity instanceof Player||net.minecraft.lessiertranscen.nativecore.InterceptedWhitelist.isOwn(entity.getClass()))return false;
        if(net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isEntityPermanentlyBanned(entity)
                &&!AvatarAbsoluteDamageClass.transcenPending(entity)&&!transcenDoomed(entity))return true;
        Map<UUID,TranscenBoundary> boundaries=entity.level().isClientSide?TRANSCEN_CLIENT_BANS:TRANSCEN_SERVER_BANS;
        UUID identity=AvatarAbsoluteKillClass.transcenIdentity(entity);if(identity!=null&&boundaries.containsKey(identity))return true;
        for(TranscenBoundary boundary:boundaries.values())if(TranscenBoundary.transcenMatches(boundary, entity))return true;return false;
    }
    public static final boolean transcenDoomed(Entity entity)
    {return entity.level().isClientSide?TRANSCEN_MARKS.contains(entity.getUUID()):TRANSCEN_PENDING.containsKey(entity.getUUID());}
    public static final boolean hasPendingOfClass(Class<?> cls)
    {
        if(cls==null||TRANSCEN_PENDING.isEmpty())return false;
        for(TranscenDoom doom:TRANSCEN_PENDING.values())if(doom!=null&&cls.isInstance(doom.subject))return true;
        return false;
    }
    static final void transcenBegin(Entity entity)
    {
        if(!(entity.level() instanceof ServerLevel)||entity instanceof Player||entity instanceof TranscenAvatarContract||TRANSCEN_PENDING.containsKey(entity.getUUID()))return;
        ServerLevel world=(ServerLevel)entity.level();
        transcenQuiet=false;
        TranscenDoom doom=new TranscenDoom(world,entity.getId(),entity.getUUID(),entity.getClass().getName(),entity.position(),world.getServer().getTickCount(),entity);
        TRANSCEN_SERVER_BANS.put(doom.uuid,new TranscenBoundary(doom.uuid,doom.type,world.dimension().location(),doom.position));
        TRANSCEN_PENDING.put(doom.uuid,doom);entity.setInvulnerable(true);entity.setDeltaMovement(Vec3.ZERO);if(entity instanceof Mob)((Mob)entity).setNoAi(true);
        net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(entity.getClass());
        AvatarAbsoluteKillClass.scrubImmediateForVictim(entity);
        if(entity instanceof LivingEntity)AvatarAbsoluteKillClass.transcenZero((LivingEntity)entity);
        NetworkPackets.transcenAnnihilation(world,1,doom.entity,doom.uuid,doom.type,doom.position);
        // The model stays registered until the death presentation reaches its final boundary.
    }
    static final void transcenAdvance(net.minecraft.server.MinecraftServer server)
    {
        Map<ServerLevel,List<Entity>> completed=new HashMap<ServerLevel,List<Entity>>();
        int boltsThisTick=0;
        for(Iterator<TranscenDoom> iterator=TRANSCEN_PENDING.values().iterator();iterator.hasNext();)
        {TranscenDoom doom=iterator.next();int age=server.getTickCount()-doom.started;
            if(age<10)
            {if(!transcenQuiet&&boltsThisTick<4)
            {LightningBolt bolt=TranscenHiddenEntities.newLightning(doom.world);bolt.moveTo(doom.position);AvatarRessurectClass.transcenAddEntityDirect(doom.world,bolt);boltsThisTick++;}continue;}
            if(age<40)continue;
            List<Entity> batch=completed.get(doom.world);
            if(batch==null)
            {batch=new ArrayList<Entity>();completed.put(doom.world,batch);}
            batch.add(doom.subject);
            NetworkPackets.transcenAnnihilation(doom.world,0,doom.entity,doom.uuid,doom.type,doom.position);
            doom.world.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,doom.position.x,doom.position.y+.5,doom.position.z,20,.5,.5,.5,.1);iterator.remove();
        }
        for(Map.Entry<ServerLevel,List<Entity>> entry:completed.entrySet())AvatarAbsoluteKillClass.transcenEraseBatch(entry.getKey(),entry.getValue());
    }
    public static final void transcenClient(int kind,int id,UUID uuid,String type,net.minecraft.resources.ResourceLocation dimension,Vec3 point)
    {
        if(!net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenClientMatchesDimension(dimension))return;
        Entity entity=net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenClientAnnihilationLookup(dimension,uuid);
        TRANSCEN_CLIENT_BANS.put(uuid,new TranscenBoundary(uuid,type,dimension,point));
        if(kind==1)
        {TRANSCEN_MARKS.add(uuid);if(entity instanceof LivingEntity)
        {LivingEntity living=(LivingEntity)entity;AvatarAbsoluteDamageClass.transcenAccept(living,0);net.minecraft.lessiertranscen.entity.AvatarAbsoluteDamageClass.set(living,0);living.hurtTime=10;living.deathTime=10;}return;}
        if(entity!=null){AvatarAbsoluteKillClass.transcenRemember(entity);net.minecraft.lessiertranscen.client.AvatarAbsoluteKillRenderClass.transcenErase(entity);}TRANSCEN_MARKS.remove(uuid);
    }
    public static final void transcenTint(LivingEntity living)
    {if(transcenDoomed(living))
    {living.hurtTime=10;living.deathTime=10;}}
    static final void transcenQuiet()
    {transcenQuiet=true;}
    public static final void transcenClear(boolean client)
    {if(client)
    {TRANSCEN_CLIENT_BANS.clear();TRANSCEN_MARKS.clear();}else
    {TRANSCEN_SERVER_BANS.clear();TRANSCEN_PENDING.clear();transcenQuiet=false;AvatarAbsoluteKillClass.clearTargets();}}
}
