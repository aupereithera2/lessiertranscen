package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.TranscenAnchor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;

public final class TranscenClientAnchor {
    private TranscenClientAnchor() {}

    public static final String transcenDescribe(Level level, TranscenAnchor.TranscenRecord record) {
        var world = (ClientLevel) level;
        var avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        var section = world.entityStorage.sectionStorage.sections.get(key);
        return "anchor=true,id=" + (world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar)
                + ",uuid=" + (world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar)
                + ",tick=" + (world.tickingEntities.active.get(record.transcenId) == avatar)
                + ",section=" + (section != null && section.storage.contains(avatar) && world.entityStorage.sectionStorage.sectionIds.contains(key));
    }

    public static final String transcenCamera(Zombie avatar) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        return "camera=" + camera.getPosition() + " distance=" + Math.sqrt(camera.getPosition().distanceToSqr(avatar.position()))
                + " cameraYaw=" + camera.getYRot() + " cameraPitch=" + camera.getXRot()
                + " currentWorld=" + (mc.level == avatar.level()) + " hideGui=" + mc.options.hideGui;
    }

    public static final boolean transcenComplete(Level level, TranscenAnchor.TranscenRecord record) {
        var world = (ClientLevel) level;
        var avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        var section = world.entityStorage.sectionStorage.sections.get(key);
        return world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar
                && world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar
                && world.tickingEntities.active.get(record.transcenId) == avatar
                && section != null && section.storage.contains(avatar)
                && world.entityStorage.sectionStorage.sectionIds.contains(key);
    }

    public static final void transcenRepair(Level level, TranscenAnchor.TranscenRecord record) {
        var world = (ClientLevel) level;
        var avatar = record.transcenEntity;
        var st = net.minecraft.lessiertranscen.entity.TranscenAuthority.getClientState(record.transcenUuid);
        if (st != null && avatar instanceof net.minecraft.lessiertranscen.entity.TranscenAvatarContract contract
                && !net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(avatar)) {
            net.minecraft.lessiertranscen.nativecore.TranscenNative.mirror(avatar, st.health);
            contract.transcenRelocate(st.x, st.y, st.z);
            contract.transcenOrientation(st.yaw, st.pitch, st.headYaw, st.bodyYaw);
        }
        TranscenClientDefense.sanitizeBeforeDraw(avatar);
        TranscenAnchor.transcenIndexes(world.entityStorage.entityStorage, record);
        TranscenAnchor.transcenTickStorage(world.tickingEntities, world, record);
        long key = SectionPos.asLong(avatar.blockPosition());
        var section = world.entityStorage.sectionStorage.getOrCreateSection(key);
        if (!world.entityStorage.sectionStorage.sectionIds.contains(key)) {
            world.entityStorage.sectionStorage.sectionIds.add(key);
        }
        TranscenAnchor.transcenSection(section);
        if (!section.storage.contains(avatar)) {
            net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenAttempt(avatar, "REPAIR_CLIENT_SECTION", avatar.blockPosition());
            section.add(avatar);
        }
        for (var part : record.transcenParts.entrySet()) {
            if (world.partEntities.get(part.getValue()) != part.getKey()) {
                var copy = new Int2ObjectOpenHashMap<PartEntity<?>>(world.partEntities);
                copy.put(part.getValue(), part.getKey());
                world.partEntities = copy;
            }
        }
    }

    /** Per-frame fast client repair to defeat inter-tick CustomEntityRemover / ClientRemovePacket calls. */
    static final void transcenFrameRepair(ClientLevel world) {
        TranscenAnchor.transcenMaintain(world);
    }

    public static final net.minecraft.world.level.entity.EntityLookup<net.minecraft.world.entity.Entity> transcenClientLookup(Level level) {
        return level instanceof ClientLevel world ? world.entityStorage.entityStorage : null;
    }

    public static final net.minecraft.world.level.entity.EntitySectionStorage<net.minecraft.world.entity.Entity> transcenClientSections(Level level) {
        return level instanceof ClientLevel world ? world.entityStorage.sectionStorage : null;
    }

    public static final Iterable<net.minecraft.world.entity.Entity> transcenClientEntitiesForRendering(Level level) {
        return level instanceof ClientLevel world ? world.entitiesForRendering() : java.util.List.of();
    }

    public static final net.minecraft.world.level.entity.LevelEntityGetter<net.minecraft.world.entity.Entity> transcenClientEntityGetter(Level level) {
        return level instanceof ClientLevel world && world.entityStorage != null ? world.entityStorage.getEntityGetter() : null;
    }

    public static final void transcenClientTickEntities(Level level) {
        if (level instanceof ClientLevel world) {
            world.tickEntities();
        }
    }
}
