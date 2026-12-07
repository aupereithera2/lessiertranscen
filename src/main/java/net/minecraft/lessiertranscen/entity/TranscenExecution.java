package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.entity.PartEntity;
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=net.minecraft.lessiertranscen.TranscenMod.MODID)
public final class TranscenExecution {
    private static final Map<Entity,UUID> TRANSCEN_ERASED=Collections.synchronizedMap(new WeakHashMap<>());
    public static final void transcenRemember(Entity entity){TRANSCEN_ERASED.put(entity,TranscenClosure.transcenIdentity(entity));}
    @net.minecraftforge.eventbus.api.SubscribeEvent public static final void transcenJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event){
        if(TranscenClosure.transcenRefuse(event.getEntity())){event.setCanceled(true);return;}
        var entity=event.getEntity();if(entity instanceof TranscenAvatarContract||TranscenDamage.transcenIgnored(entity))return;
        UUID erased=TRANSCEN_ERASED.get(entity);if(erased!=null&&erased.equals(TranscenClosure.transcenIdentity(entity))){event.setCanceled(true);entity.removalReason=Entity.RemovalReason.DISCARDED;}
    }
    private TranscenExecution(){}
    /** Silent manifestation purge: copy each world index once, rather than once per entity. */
    public static final void transcenEraseBatch(ServerLevel world,Collection<Entity> entities){
        transcenEraseBatch(world,entities,false);
    }
    static final void transcenPurgeBatch(ServerLevel world,Collection<Entity> entities){transcenEraseBatch(world,entities,true);}
    private static final void transcenEraseBatch(ServerLevel world,Collection<Entity> entities,boolean purge){
        if(entities.isEmpty())return;
        Set<Entity> erased=Collections.newSetFromMap(new IdentityHashMap<>());erased.addAll(entities);
        erased.removeIf(entity->entity.level()!=world||!TranscenWorldPurge.transcenAllowed(entity)&&(entity instanceof TranscenAvatarContract||entity instanceof Player||TranscenDamage.transcenIgnored(entity)));
        if(erased.isEmpty())return;
        try(var transaction=TranscenClosure.transcenFinalization(erased)){
        Set<UUID> uuids=new HashSet<>();
        Set<Class<?>> neutered=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var entity:erased){
            TranscenPackets.transcenRemove(entity,false);
            Class<?> ecls=entity.getClass();
            if(neutered.add(ecls)){
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(ecls);
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterKakikuHotspots(ecls.getClassLoader());
            }
            TranscenRefScrubber.scrubImmediateForVictim(entity);
            if(purge)TranscenClosure.transcenMarkPurge(entity);else TranscenClosure.transcenMark(entity);TranscenClosure.transcenSeal(entity);
            if(!purge)transcenRemember(entity);uuids.add(entity.getUUID());
        }
        var tracking=transcenCopyInts(world.getChunkSource().chunkMap.entityMap);tracking.values().removeIf(entry->erased.contains(entry.entity));
        var byId=transcenCopyInts(world.entityManager.visibleEntityStorage.byId);byId.values().removeIf(erased::contains);
        var byUuid=transcenCopyMap(world.entityManager.visibleEntityStorage.byUuid);byUuid.values().removeIf(erased::contains);
        var known=transcenCopySet(world.entityManager.knownUuids);known.removeAll(uuids);
        var active=transcenCopyInts(world.entityTickList.active);active.values().removeIf(erased::contains);
        var passive=transcenCopyInts(world.entityTickList.passive);passive.values().removeIf(erased::contains);
        // Mutate the old iterated table too: a running forEach may still hold that exact object.
        if(world.entityTickList.iterated!=null){
            try{world.entityTickList.iterated.values().removeIf(erased::contains);}catch(RuntimeException failure){TranscenClosure.transcenFailure("iterated table rejects direct removal",failure);}
            var iterated=transcenCopyInts(world.entityTickList.iterated);iterated.values().removeIf(erased::contains);world.entityTickList.iterated=iterated;
        }
        var navigating=transcenCopySet(world.navigatingMobs);navigating.removeIf(erased::contains);
        var parts=transcenCopyInts(world.dragonParts);parts.values().removeIf(part->erased.contains(part.getParent()));
        world.getChunkSource().chunkMap.entityMap=tracking;world.entityManager.visibleEntityStorage.byId=byId;world.entityManager.visibleEntityStorage.byUuid=byUuid;
        world.entityManager.knownUuids=known;world.entityTickList.active=active;world.entityTickList.passive=passive;world.navigatingMobs=navigating;world.dragonParts=parts;
        for(var section:new ArrayList<>(world.entityManager.sectionStorage.sections.values())){
            var remaining=transcenCopyList(section.storage.allInstances);remaining.removeIf(erased::contains);
            var classes=new HashMap<Class<?>,List<Entity>>();classes.put(section.storage.baseClass,remaining);section.storage.allInstances=remaining;section.storage.byClass=classes;
        }
        for(var entity:erased){if(entity instanceof LivingEntity living)TranscenBossSync.transcenRetire(living);TranscenDissolution.transcenRetire(entity);transcenDeepErase(entity);transcenInvalidate(entity);for(var player:world.players())entity.stopSeenByPlayer(player);
            if(entity instanceof EnderDragon dragon&&world.getDragonFight()!=null)world.getDragonFight().setDragonKilled(dragon);
        }
        }
    }
    static final void transcenKill(Entity entity){
        if(entity==null||entity instanceof TranscenAvatarContract||entity instanceof Player)return;
        if(entity.level() instanceof ServerLevel server&&entity instanceof LivingEntity living)server.getServer().execute(()->{try{living.dropAllDeathLoot(server.damageSources().generic());}catch(Throwable ignored){}});
        transcenErase(entity);
    }
    static final void transcenKillBatch(ServerLevel level,Collection<Entity> entities){
        var victims=new ArrayList<Entity>();
        for(var entity:entities){if(entity==null||entity instanceof Player||entity instanceof TranscenAvatarContract)continue;victims.add(entity);
            if(entity instanceof LivingEntity living)level.getServer().execute(()->{try{living.dropAllDeathLoot(level.damageSources().generic());}catch(Throwable failure){TranscenClosure.transcenFailure("death loot",failure);}});
        }
        transcenEraseBatch(level,victims);
    }
    public static final <T> Int2ObjectMap<T> transcenCopyInts(Int2ObjectMap<T> source){return new Int2ObjectOpenHashMap<>(source);}
    private static final <T> Set<T> transcenCopySet(Set<T> source){return new HashSet<>(source);}
    public static final <K,V> Map<K,V> transcenCopyMap(Map<K,V> source){return new HashMap<>(source);}
    public static final <T> List<T> transcenCopyList(List<T> source){return new ArrayList<>(source);}
    public static final void transcenDeepErase(Entity entity){
        try{TranscenOblivion.transcenErase(entity);}
        catch(RuntimeException failure){com.mojang.logging.LogUtils.getLogger().warn("Extended entity cleanup failed; continuing replacement-index removal: "+entity.getUUID(),failure);}
    }
    public static final void transcenErase(Entity entity){
        if(entity==null||entity instanceof TranscenAvatarContract||TranscenDamage.transcenIgnored(entity))return;
        if(entity.level() instanceof ServerLevel world){
            transcenEraseBatch(world,List.of(entity));
            return;
        }
        transcenRemember(entity);transcenInvalidate(entity);
        if(entity.level().isClientSide)net.minecraft.lessiertranscen.client.TranscenClientErase.transcenErase(entity);
    }
    public static final void transcenInvalidate(Entity entity){
        entity.isAddedToWorld=true;entity.removalReason=Entity.RemovalReason.DISCARDED;
        entity.noPhysics=true;entity.invulnerable=false;entity.canUpdate=false;
        entity.passengers=ImmutableList.of();entity.levelCallback=EntityInLevelCallback.NULL;
        entity.bb=new AABB(entity.getX(),entity.getY(),entity.getZ(),entity.getX(),entity.getY(),entity.getZ());
        if(entity instanceof LivingEntity living){living.dead=true;living.deathTime=0;}
    }
}
