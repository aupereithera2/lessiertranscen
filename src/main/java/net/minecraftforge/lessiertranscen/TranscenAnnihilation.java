package net.minecraftforge.lessiertranscen;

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
    private static final Map<UUID,TranscenDoom> TRANSCEN_PENDING=new TranscenOwnMap<>();
    private record TranscenBoundary(UUID identity,String type,net.minecraft.resources.ResourceLocation world,Vec3 point)
    {
        private static final boolean transcenMatches(TranscenBoundary self, Entity entity) {
            if (entity == null) {
                return false;
            }
            if (self.identity.equals(AvatarAbsoluteKillClass.transcenIdentity(entity))) {
                return true;
            }
            net.minecraft.world.level.Level lvl = entity.level();
            return lvl != null
                    && self.identity.equals(AvatarAbsoluteKillClass.transcenRoot(entity))
                    && self.world.equals(lvl.dimension().location())
                    && self.type.equals(entity.getClass().getName())
                    && self.point.distanceToSqr(entity.position()) <= 4;
        }
    }
    private static final Map<UUID,TranscenBoundary> TRANSCEN_SERVER_BANS=new ConcurrentHashMap<>();
    private static final Map<UUID,TranscenBoundary> TRANSCEN_CLIENT_BANS=new ConcurrentHashMap<>();
    private static final Set<UUID> TRANSCEN_MARKS=ConcurrentHashMap.newKeySet();
    static boolean transcenQuiet;
    static {
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_SERVER_BANS);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_CLIENT_BANS);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_MARKS);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_PENDING);
    }
    private TranscenAnnihilation()
    {}
    static final boolean transcenRefuse(Object value) {
        if (!(value instanceof Entity)) {
            return false;
        }
        Entity entity = (Entity) value;
        if (AvatarAbsoluteDamageClass.transcenIgnored(entity) || net.minecraftforge.lessiertranscen.InterceptedWhitelist.isOwn(entity.getClass())) {
            return false;
        }
        if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(entity)
                && !AvatarAbsoluteDamageClass.transcenPending(entity) && !transcenDoomed(entity)) {
            return true;
        }
        net.minecraft.world.level.Level lvl = entity.level();
        UUID identity = AvatarAbsoluteKillClass.transcenIdentity(entity);
        if (lvl == null) {
            return identity != null && (TRANSCEN_SERVER_BANS.containsKey(identity) || TRANSCEN_CLIENT_BANS.containsKey(identity));
        }
        Map<UUID, TranscenBoundary> boundaries = lvl.isClientSide ? TRANSCEN_CLIENT_BANS : TRANSCEN_SERVER_BANS;
        if (identity != null && boundaries.containsKey(identity)) {
            return true;
        }
        UUID rootId = AvatarAbsoluteKillClass.transcenRoot(entity);
        if (rootId != null) {
            TranscenBoundary byRoot = boundaries.get(rootId);
            if (byRoot != null && TranscenBoundary.transcenMatches(byRoot, entity)) {
                return true;
            }
        }
        return false;
    }
    static final boolean transcenDoomed(Entity entity) {
        if (entity == null) {
            return false;
        }
        UUID id = entity.getUUID();
        if (id == null) {
            return false;
        }
        net.minecraft.world.level.Level lvl = entity.level();
        if (lvl == null) {
            return TRANSCEN_PENDING.containsKey(id) || TRANSCEN_MARKS.contains(id);
        }
        return lvl.isClientSide ? TRANSCEN_MARKS.contains(id) : TRANSCEN_PENDING.containsKey(id);
    }
    static final boolean hasPendingOfClass(Class<?> cls)
    {
        if(cls==null||TRANSCEN_PENDING.isEmpty())return false;
        for(TranscenDoom doom:TRANSCEN_PENDING.values())if(doom!=null&&cls.isInstance(doom.subject))return true;
        return false;
    }
    static final void transcenBegin(Entity entity)
    {
        if(!(entity.level() instanceof ServerLevel)||AvatarAbsoluteDamageClass.transcenIgnored(entity)||TranscenHiddenEntities.isAvatar(entity)||TRANSCEN_PENDING.containsKey(entity.getUUID()))return;
        ServerLevel world=(ServerLevel)entity.level();
        transcenQuiet=false;
        TranscenDoom doom=new TranscenDoom(world,entity.getId(),entity.getUUID(),entity.getClass().getName(),entity.position(),world.getServer().getTickCount(),entity);
        if (TRANSCEN_SERVER_BANS.size() > 2048) {
            TRANSCEN_SERVER_BANS.clear();
        }
        TRANSCEN_SERVER_BANS.put(doom.uuid,new TranscenBoundary(doom.uuid,doom.type,world.dimension().location(),doom.position));
        TRANSCEN_PENDING.put(doom.uuid,doom);entity.setInvulnerable(true);entity.setDeltaMovement(Vec3.ZERO);if(entity instanceof Mob)((Mob)entity).setNoAi(true);
        AvatarAbsoluteKillClass.freezeLinkedControllersForTumble(entity, doom.uuid);
        AvatarAbsoluteKillClass.freezeVictimAtTickZero(entity);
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
    static final void transcenClient(int kind, int id, UUID uuid, String type, net.minecraft.resources.ResourceLocation dimension, Vec3 point) {
        if (!net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenClientMatchesDimension(dimension)) {
            return;
        }
        Entity entity = net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenClientAnnihilationLookup(dimension, uuid);
        if (TRANSCEN_CLIENT_BANS.size() > 2048) {
            TRANSCEN_CLIENT_BANS.clear();
        }
        TRANSCEN_CLIENT_BANS.put(uuid, new TranscenBoundary(uuid, type, dimension, point));
        if (kind == 1) {
            TRANSCEN_MARKS.add(uuid);
            AvatarAbsoluteKillRenderClass.registerClientTumbleStart(uuid, entity);
            if (entity instanceof LivingEntity) {
                LivingEntity living = (LivingEntity) entity;
                AvatarAbsoluteDamageClass.transcenAccept(living, 0);
                net.minecraftforge.lessiertranscen.AvatarAbsoluteDamageClass.set(living, 0);
                living.hurtTime = 10;
                living.deathTime = 10;
            }
            return;
        }
        if (entity != null) {
            List<UUID> linked = AvatarAbsoluteKillClass.foreignLinkedUuidsOf(entity);
            AvatarAbsoluteKillClass.transcenRemember(entity);
            net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenErase(entity);
            for (int i = 0; i < linked.size(); i++) {
                UUID linkedId = linked.get(i);
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.add(linkedId);
                AvatarAbsoluteKillClass.scrubClientForeignUuid(linkedId);
            }
        } else {
            AvatarAbsoluteKillClass.scrubClientForeignUuid(uuid);
        }
        AvatarAbsoluteKillRenderClass.clearClientTumbleState(uuid, entity);
        TRANSCEN_MARKS.remove(uuid);
    }
    static final void transcenTint(LivingEntity living)
    {if(transcenDoomed(living))
    {living.hurtTime=10;living.deathTime=10;}}
    static final void transcenClear(boolean client)
    {if(client)
    {TRANSCEN_CLIENT_BANS.clear();TRANSCEN_MARKS.clear();}else
    {TRANSCEN_SERVER_BANS.clear();TRANSCEN_PENDING.clear();transcenQuiet=false;AvatarAbsoluteKillClass.clearTargets();}}
}
