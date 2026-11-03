package com.example.lessiertranscen.client;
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
import net.minecraft.client.multiplayer.ClientLevel;
import static com.example.lessiertranscen.entity.TranscenExecution.*;
public final class TranscenClientErase {public static void transcenErase(Entity entity){var clientWorld=(ClientLevel)entity.level();
				Int2ObjectMap<Entity> newById = transcenCopyInts(clientWorld.entityStorage.entityStorage.byId);
				newById.remove(entity.getId());
				Map<UUID, Entity> newByUuid = transcenCopyMap(clientWorld.entityStorage.entityStorage.byUuid);
				newByUuid.remove(entity.getUUID());
				EntitySection<Entity> section = clientWorld.entityStorage.sectionStorage.getSection(SectionPos.asLong(entity.blockPosition()));
				List<Entity> newAllInstances = null;
				Map<Class<?>, List<Entity>> newByClass = null;
				if (section != null) {
					newAllInstances = transcenCopyList(section.storage.allInstances);
					newAllInstances.remove(entity);
					newByClass = new HashMap<>();
					newByClass.put(section.storage.baseClass, newAllInstances);
				}
				Int2ObjectMap<Entity> newActive = transcenCopyInts(clientWorld.tickingEntities.active);
				newActive.remove(entity.getId());
				Int2ObjectMap<PartEntity<?>> newPartEntities = null;
				if (entity.isMultipartEntity()) {
					newPartEntities = transcenCopyInts(clientWorld.partEntities);
					for (PartEntity<?> part : entity.getParts()) {
						newPartEntities.remove(part.getId());
					}
				}
				clientWorld.entityStorage.entityStorage.byId = newById;
				clientWorld.entityStorage.entityStorage.byUuid = newByUuid;
				if (section != null) {
					section.storage.byClass = newByClass;
					section.storage.allInstances = newAllInstances;
				}
				clientWorld.tickingEntities.active = newActive;
				if (newPartEntities != null) {
					clientWorld.partEntities = newPartEntities;
				}
			}}
