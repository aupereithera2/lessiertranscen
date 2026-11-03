package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.network.TranscenPackets;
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
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=com.example.lessiertranscen.TranscenMod.MODID)
public final class TranscenExecution {
    private static final Set<Entity> TRANSCEN_ERASED=Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<TranscenRegion> TRANSCEN_REGIONS=new ArrayList<>();
    private record TranscenRegion(EntityType<?> type,Vec3 point,long deadline){}
    public static void transcenRemember(Entity entity){TRANSCEN_ERASED.add(entity);TRANSCEN_REGIONS.add(new TranscenRegion(entity.getType(),entity.position(),System.currentTimeMillis()+4000));}
    @net.minecraftforge.eventbus.api.SubscribeEvent public static void transcenJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event){
        var entity=event.getEntity();if(entity instanceof TranscenZombieAvatar)return;long now=System.currentTimeMillis();TRANSCEN_REGIONS.removeIf(region->region.deadline<now);
        if(TRANSCEN_ERASED.contains(entity)||TRANSCEN_REGIONS.stream().anyMatch(region->region.type==entity.getType()&&region.point.distanceToSqr(entity.position())<4)){event.setCanceled(true);entity.removalReason=Entity.RemovalReason.DISCARDED;}
    }
    private TranscenExecution(){}
    /** Silent manifestation purge: copy each world index once, rather than once per entity. */
    public static void transcenEraseBatch(ServerLevel world,Collection<Entity> entities){
        if(entities.isEmpty())return;
        Set<Entity> erased=Collections.newSetFromMap(new IdentityHashMap<>());erased.addAll(entities);
        erased.removeIf(entity->entity instanceof TranscenZombieAvatar||entity instanceof Player||entity.level()!=world);
        if(erased.isEmpty())return;
        Set<UUID> uuids=new HashSet<>();Set<Long> sections=new HashSet<>();
        for(var entity:erased){
            transcenRemember(entity);TranscenPackets.transcenRemove(entity,false);uuids.add(entity.getUUID());sections.add(SectionPos.asLong(entity.blockPosition()));
            entity.removalReason=Entity.RemovalReason.DISCARDED;entity.noPhysics=true;entity.invulnerable=false;entity.canUpdate=false;
            entity.bb=new AABB(entity.getX(),entity.getY(),entity.getZ(),entity.getX(),entity.getY(),entity.getZ());
            entity.passengers=ImmutableList.of();entity.levelCallback=EntityInLevelCallback.NULL;
            if(entity instanceof LivingEntity living){living.dead=true;living.deathTime=0;}
        }
        var tracking=transcenCopyInts(world.getChunkSource().chunkMap.entityMap);tracking.values().removeIf(entry->erased.contains(entry.entity));
        var byId=transcenCopyInts(world.entityManager.visibleEntityStorage.byId);byId.values().removeIf(erased::contains);
        var byUuid=transcenCopyMap(world.entityManager.visibleEntityStorage.byUuid);byUuid.values().removeIf(erased::contains);
        var known=transcenCopySet(world.entityManager.knownUuids);known.removeAll(uuids);
        var active=transcenCopyInts(world.entityTickList.active);active.values().removeIf(erased::contains);
        var navigating=transcenCopySet(world.navigatingMobs);navigating.removeIf(erased::contains);
        var parts=transcenCopyInts(world.dragonParts);parts.values().removeIf(part->erased.contains(part.getParent()));
        world.getChunkSource().chunkMap.entityMap=tracking;world.entityManager.visibleEntityStorage.byId=byId;world.entityManager.visibleEntityStorage.byUuid=byUuid;
        world.entityManager.knownUuids=known;world.entityTickList.active=active;world.navigatingMobs=navigating;world.dragonParts=parts;
        for(long key:sections){var section=world.entityManager.sectionStorage.getSection(key);if(section==null)continue;
            var remaining=transcenCopyList(section.storage.allInstances);remaining.removeIf(erased::contains);
            var classes=new HashMap<Class<?>,List<Entity>>();classes.put(section.storage.baseClass,remaining);section.storage.allInstances=remaining;section.storage.byClass=classes;
        }
        for(var entity:erased){for(var player:world.players())entity.stopSeenByPlayer(player);
            if(entity instanceof EnderDragon dragon&&world.getDragonFight()!=null)world.getDragonFight().setDragonKilled(dragon);
        }
    }
    public static void transcenKill(Entity entity){
        if(entity==null||entity instanceof TranscenZombieAvatar||entity instanceof Player||entity instanceof ItemEntity)return;
        transcenRemember(entity);
        if(entity.level() instanceof ServerLevel server&&entity instanceof LivingEntity living)server.getServer().execute(()->{try{living.dropAllDeathLoot(server.damageSources().generic());}catch(Throwable ignored){}});
        transcenErase(entity);
    }
    public static <T> Int2ObjectMap<T> transcenCopyInts(Int2ObjectMap<T> source){return new Int2ObjectOpenHashMap<>(source);}
    public static <T> Set<T> transcenCopySet(Set<T> source){return new HashSet<>(source);}
    public static <K,V> Map<K,V> transcenCopyMap(Map<K,V> source){return new HashMap<>(source);}
    public static <T> List<T> transcenCopyList(List<T> source){return new ArrayList<>(source);}
	public static void transcenErase(Entity entity) {
		try {
			if(entity instanceof TranscenZombieAvatar)return;
            if(entity.level() instanceof ServerLevel)TranscenPackets.transcenRemove(entity,false);
			entity.isAddedToWorld = true;
			entity.removalReason = Entity.RemovalReason.DISCARDED;
			entity.noPhysics = true;
			entity.invulnerable = false;
			entity.canUpdate = false;
			entity.bb = new AABB(entity.getX(), entity.getY(), entity.getZ(), entity.getX(), entity.getY(), entity.getZ());
			entity.passengers = ImmutableList.<Entity> builder().build();
			entity.levelCallback = EntityInLevelCallback.NULL;
			if (entity instanceof LivingEntity livingEntity) {
				livingEntity.deathTime = 0;
				livingEntity.dead = true;
			}
			if (entity.level() instanceof ServerLevel serverWorld) {
				Int2ObjectMap<ChunkMap.TrackedEntity> newEntityMap = transcenCopyInts(serverWorld.getChunkSource().chunkMap.entityMap);
				newEntityMap.remove(entity.getId());
				Set<UUID> newKnownUuids = transcenCopySet(serverWorld.entityManager.knownUuids);
				newKnownUuids.remove(entity.getUUID());
				Int2ObjectMap<Entity> newById = transcenCopyInts(serverWorld.entityManager.visibleEntityStorage.byId);
				newById.remove(entity.getId());
				Map<UUID, Entity> newByUuid = transcenCopyMap(serverWorld.entityManager.visibleEntityStorage.byUuid);
				newByUuid.remove(entity.getUUID());
				EntitySection<Entity> section = serverWorld.entityManager.sectionStorage.getSection(SectionPos.asLong(entity.blockPosition()));
				List<Entity> newAllInstances = null;
				Map<Class<?>, List<Entity>> newByClass = null;
				if (section != null) {
					newAllInstances = transcenCopyList(section.storage.allInstances);
					newAllInstances.remove(entity);
					newByClass = new HashMap<>();
					newByClass.put(section.storage.baseClass, newAllInstances);
				}
				Int2ObjectMap<Entity> newActive = transcenCopyInts(serverWorld.entityTickList.active);
				newActive.remove(entity.getId());
				Int2ObjectMap<PartEntity<?>> newDragonParts = null;
				if (entity.isMultipartEntity()) {
					newDragonParts = transcenCopyInts(serverWorld.dragonParts);
					for (PartEntity<?> part : entity.getParts()) {
						newDragonParts.remove(part.getId());
					}
				}
				Set<Mob> newNavigatingMobs = new HashSet<>(serverWorld.navigatingMobs);
				newNavigatingMobs.remove(entity);
				serverWorld.getChunkSource().chunkMap.entityMap = newEntityMap;
				serverWorld.entityManager.knownUuids = newKnownUuids;
				serverWorld.entityManager.visibleEntityStorage.byId = newById;
				serverWorld.entityManager.visibleEntityStorage.byUuid = newByUuid;
				serverWorld.entityTickList.active = newActive;
				if (newDragonParts != null) {
					serverWorld.dragonParts = newDragonParts;
				}
				serverWorld.navigatingMobs = newNavigatingMobs;
				if (section != null) {
					section.storage.byClass = newByClass;
					section.storage.allInstances = newAllInstances;
				}
				for (ServerPlayer sp : serverWorld.players()) {
					entity.stopSeenByPlayer(sp);
				}
				if (entity instanceof EnderDragon dragon && serverWorld.getDragonFight() != null) {
					serverWorld.getDragonFight().setDragonKilled(dragon);
				}
			} else if(entity.level().isClientSide){com.example.lessiertranscen.client.TranscenClientErase.transcenErase(entity);}

		} catch (Throwable ex) {
			ex.printStackTrace();
		}
	}

}
