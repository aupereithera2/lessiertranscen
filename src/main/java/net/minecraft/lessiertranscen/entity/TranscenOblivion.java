package net.minecraft.lessiertranscen.entity;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.entity.PartEntity;

import java.util.List;
import java.util.Map;

// the faithful removal path: every storage step the vanilla destroy does, written out, with no forge
// event and no virtual method another mod can have overridden or frozen.
//
// this class keeps working after the removal guard mixins are installed only because of one rule: it
// never calls a method a guard covers. the visible lookup, the section list, the ticking list and the
// uuid set are all changed through their fields/maps directly, and section keys are computed by the
// same bit arithmetic SectionPos uses. the two places that are still method calls are the scoreboard
// notification and the dynamic game event listener, both of which the guards do not touch.
public final class TranscenOblivion
{

    private TranscenOblivion() {}

    public static final void transcenErase(Entity entity)
    {
        if(entity instanceof net.minecraft.world.entity.player.Player || entity instanceof TranscenAvatarContract) return;
        entity.removalReason = Entity.RemovalReason.KILLED;
        entity.stopRiding();
        entity.getPassengers().forEach(Entity::stopRiding);
        if (entity.level().isClientSide)
        {
            ClientLevel clientLevel = (ClientLevel) entity.level();
            TransientEntitySectionManager<Entity> manager = clientLevel.entityStorage;
            long currentSectionKey = transcenSectionKey(entity);
            EntitySection<Entity> currentSection = manager.sectionStorage.getSection(currentSectionKey);
            if (currentSection != null)
            {
                transcenSectionErase(currentSection, entity);
                Visibility visibility = currentSection.chunkStatus;
                if (visibility.isTicking() || entity.isAlwaysTicking())
                {
                    clientLevel.tickingEntities.ensureActiveIsNotIterated();
                    clientLevel.tickingEntities.active.remove(entity.getId());
                }
            }
            entity.unRide();
            clientLevel.players.remove(entity);
            entity.isAddedToWorld = false;
            if (entity.isMultipartEntity())
            {
                for (PartEntity<?> part : entity.getParts())
                {
                    clientLevel.partEntities.remove(part.getId());
                }
            }
            manager.entityStorage.byUuid.remove(entity.getUUID());
            manager.entityStorage.byId.remove(entity.getId());
            entity.levelCallback = EntityInLevelCallback.NULL;
            if (currentSection != null && currentSection.isEmpty())
            {
                manager.sectionStorage.sections.remove(currentSectionKey);
                manager.sectionStorage.sectionIds.remove(currentSectionKey);
            }
        }
        else
        {
            ServerLevel serverLevel = (ServerLevel) entity.level();
            PersistentEntitySectionManager<Entity> manager = serverLevel.entityManager;
            long currentSectionKey = transcenSectionKey(entity);
            EntitySection<Entity> currentSection = manager.sectionStorage.getSection(currentSectionKey);
            if (currentSection != null)
            {
                transcenSectionErase(currentSection, entity);
                Visibility visibility = entity.isAlwaysTicking()
                        ? Visibility.TICKING : currentSection.chunkStatus;
                if (visibility.isTicking())
                {
                    serverLevel.entityTickList.ensureActiveIsNotIterated();
                    serverLevel.entityTickList.active.remove(entity.getId());
                }
            }
            if (entity instanceof ServerPlayer)
            {
                ServerPlayer serverplayer = (ServerPlayer) entity;
                serverLevel.getChunkSource().chunkMap.updatePlayerStatus(serverplayer, false);
                for (ChunkMap.TrackedEntity chunkmap$trackedentity
                        : serverLevel.getChunkSource().chunkMap.entityMap.values())
                {
                    if (chunkmap$trackedentity.seenBy.remove(serverplayer.connection))
                    {
                        entity.stopSeenByPlayer(serverplayer);
                    }
                }
            }
            ChunkMap.TrackedEntity chunkmap$trackedentity1 =
                    serverLevel.getChunkSource().chunkMap.entityMap.remove(entity.getId());
            if (chunkmap$trackedentity1 != null)
            {
                for (ServerPlayerConnection serverplayerconnection : chunkmap$trackedentity1.seenBy)
                {
                    entity.stopSeenByPlayer(serverplayerconnection.getPlayer());
                }
            }
            if (entity instanceof ServerPlayer)
            {
                ServerPlayer serverplayer = (ServerPlayer) entity;
                serverLevel.players.remove(serverplayer);
                serverLevel.updateSleepingPlayerList();
            }
            if (entity instanceof Mob)
            {
                Mob mob = (Mob) entity;
                serverLevel.navigatingMobs.remove(mob);
            }
            if (entity.isMultipartEntity())
            {
                for (PartEntity<?> enderdragonpart : entity.getParts())
                {
                    serverLevel.dragonParts.remove(enderdragonpart.getId());
                }
            }
            entity.updateDynamicGameEventListener(DynamicGameEventListener::remove);
            entity.isAddedToWorld = false;
            // EntityLookup.remove written out: the guard mixin stops the method for this mod's
            // entities, and this remover is the one path that must still be able to remove them
            manager.visibleEntityStorage.byUuid.remove(entity.uuid);
            manager.visibleEntityStorage.byId.remove(entity.id);
            serverLevel.getScoreboard().entityRemoved(entity);
            manager.knownUuids.remove(entity.getUUID());
            entity.levelCallback = EntityInLevelCallback.NULL;
            if (currentSection != null && currentSection.isEmpty())
            {
                manager.sectionStorage.sections.remove(currentSectionKey);
                manager.sectionStorage.sectionIds.remove(currentSectionKey);
            }
        }
        net.minecraft.lessiertranscen.nativecore.TranscenTopology.transcenReleaseCaps(entity);
        if (entity instanceof LivingEntity)
        {
            LivingEntity living = (LivingEntity) entity;
            living.brain.clearMemories();
        }
    }

    private static final long transcenSectionKey(Entity entity){
        int x=(int)Math.floor(entity.position.x)>>4,y=(int)Math.floor(entity.position.y)>>4,z=(int)Math.floor(entity.position.z)>>4;
        return ((long)x&0x3FFFFFL)<<42 | ((long)y&0xFFFFFL) | ((long)z&0x3FFFFFL)<<20;
    }
    // EntitySection.remove / ClassInstanceMultiMap.remove written out, so the removal guard mixins
    // never touch this path
    private static final void transcenSectionErase(EntitySection<Entity> section, Entity entity)
    {
        for (Map.Entry<Class<?>, List<Entity>> entry : section.storage.byClass.entrySet())
        {
            if (entry.getKey().isInstance(entity))
            {
                entry.getValue().remove(entity);
            }
        }
    }
}
