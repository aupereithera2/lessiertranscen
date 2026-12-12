package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.TranscenHiddenEntities;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.SectionPos;
import net.minecraft.lessiertranscen.entity.AvatarRessurectClass;
import net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass;
import net.minecraft.lessiertranscen.nativecore.AvatarDefense1;
import net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;

public final class ClientDefenseAvatar
{
    private ClientDefenseAvatar()
    {}

    // ===== merged from ClientDefenseAvatar =====
    public static final String transcenDescribe(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        net.minecraft.world.level.entity.EntitySection<Entity> section = world.entityStorage.sectionStorage.sections.get(key);
        return "anchor=true,id=" + (world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar)
                + ",uuid=" + (world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar)
                + ",tick=" + (world.tickingEntities.active.get(record.transcenId) == avatar)
                + ",section=" + (section != null && section.storage.contains(avatar) && world.entityStorage.sectionStorage.sectionIds.contains(key));
    }

    public static final String transcenCamera(Zombie avatar)
    {
        Minecraft minecraft = Minecraft.getInstance();
        net.minecraft.client.Camera camera = minecraft.gameRenderer.getMainCamera();
        return "camera=" + camera.getPosition() + " distance=" + Math.sqrt(camera.getPosition().distanceToSqr(avatar.position()))
                + " cameraYaw=" + camera.getYRot() + " cameraPitch=" + camera.getXRot()
                + " currentWorld=" + (minecraft.level == avatar.level()) + " hideGui=" + minecraft.options.hideGui;
    }

    public static final boolean transcenComplete(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        net.minecraft.world.level.entity.EntitySection<Entity> section = world.entityStorage.sectionStorage.sections.get(key);
        return world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar
                && world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar
                && world.tickingEntities.active.get(record.transcenId) == avatar
                && section != null && section.storage.contains(avatar)
                && world.entityStorage.sectionStorage.sectionIds.contains(key);
    }

    public static final void transcenRepair(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        net.minecraft.lessiertranscen.entity.TranscenAuthority.AvatarState avatarState = net.minecraft.lessiertranscen.entity.TranscenAuthority.getClientState(record.transcenUuid);
        if (avatarState != null && TranscenHiddenEntities.isAvatar(avatar)
                && !net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(avatar))
                {
            Zombie contract = (Zombie) avatar;
            net.minecraft.lessiertranscen.nativecore.TranscenNative.mirror(avatar, avatarState.health);
            TranscenHiddenEntities.transcenRelocate(contract, avatarState.x, avatarState.y, avatarState.z);
            TranscenHiddenEntities.transcenOrientation(contract, avatarState.yaw, avatarState.pitch, avatarState.headYaw, avatarState.bodyYaw);
        }
        ClientDefenseAvatar.sanitizeBeforeDraw(avatar);
        AvatarRessurectClass.transcenIndexes(world.entityStorage.entityStorage, record);
        AvatarRessurectClass.transcenTickStorage(world.tickingEntities, world, record);
        long key = SectionPos.asLong(avatar.blockPosition());
        net.minecraft.world.level.entity.EntitySection<Entity> section = world.entityStorage.sectionStorage.getOrCreateSection(key);
        if (!world.entityStorage.sectionStorage.sectionIds.contains(key))
        {
            world.entityStorage.sectionStorage.sectionIds.add(key);
        }
        AvatarRessurectClass.transcenSection(section);
        if (!section.storage.contains(avatar))
        {
            net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenAttempt(avatar, "REPAIR_CLIENT_SECTION", avatar.blockPosition());
            section.add(avatar);
        }
        for (java.util.Map.Entry<PartEntity<?>, Integer> part : record.transcenParts.entrySet())
        {
            if (world.partEntities.get(part.getValue()) != part.getKey())
            {
                Int2ObjectOpenHashMap<PartEntity<?>> copy = new Int2ObjectOpenHashMap<>(world.partEntities);
                copy.put(part.getValue(), part.getKey());
                world.partEntities = copy;
            }
        }
    }

    /** Per-frame fast client repair to defeat inter-tick CustomEntityRemover / ClientRemovePacket calls. */
    private static final void transcenFrameRepair(ClientLevel world)
    {
        AvatarRessurectClass.transcenMaintain(world);
    }

    public static final net.minecraft.world.level.entity.EntityLookup<net.minecraft.world.entity.Entity> transcenClientLookup(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entityStorage.entityStorage;
        }
        return null;
    }

    public static final net.minecraft.world.level.entity.EntitySectionStorage<net.minecraft.world.entity.Entity> transcenClientSections(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entityStorage.sectionStorage;
        }
        return null;
    }

    public static final Iterable<net.minecraft.world.entity.Entity> transcenClientEntitiesForRendering(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entitiesForRendering();
        }
        return java.util.List.of();
    }

    public static final net.minecraft.world.level.entity.LevelEntityGetter<net.minecraft.world.entity.Entity> transcenClientEntityGetter(Level level)
    {
        if (level instanceof ClientLevel)
        {
            ClientLevel world = (ClientLevel) level;
            if (world.entityStorage != null)
            {
                return world.entityStorage.getEntityGetter();
            }
        }
        return null;
    }

    public static final void transcenClientTickEntities(Level level)
    {
        if (level instanceof ClientLevel)
        {
            ((ClientLevel) level).tickEntities();
        }
    }

    // ===== merged from ClientDefenseAvatar =====
    public static final int CLEAN_OVERLAY = OverlayTexture.NO_OVERLAY;
    /** Immediately clears any forged hurt/death/removal visual state before rendering. */
    static final void sanitizeBeforeDraw(Entity entity)
    {
        if (TranscenHiddenEntities.isAvatar(entity) && TranscenHolderProtect.transcenProtected(entity))
        {
            TranscenHiddenEntities.transcenSanitizeClient((Zombie) entity);
        }
    }

    /**
     * Invoked inside {@code LivingEntityRenderer.render} immediately after {@code RenderLivingEvent.Pre}
     * finishes posting. Cancels any foreign attempt to hide our avatar and wipes any hurtTime/deathTime
     * mutation written by Pre-render listeners before {@code setupRotations} or {@code getOverlayCoords}.
     */
    private static final boolean afterRenderPre(boolean canceled, LivingEntity entity)
    {
        if (TranscenHolderProtect.transcenProtected(entity))
        {
            if (canceled)
            {
                AvatarDefense1.transcenAttempt(entity, "client.RenderLivingEvent.Pre.cancel", null);
            }
            sanitizeBeforeDraw(entity);
            return false;
        }
        if (net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.isTumbling(entity))
        {
            entity.deathTime = 0;
            entity.hurtTime = 20;
            return false;
        }
        return canceled;
    }

    /**
     * Invoked at entry of {@code LivingEntityRenderer.getOverlayCoords}. Forces {@link OverlayTexture#NO_OVERLAY}
     * for live protected avatars unless a legitimate server-confirmed hurt flash is active, neutralizing
     * even Unsafe/JNI field writes to {@code hurtTime}/{@code deathTime}.
     */
    static final boolean shouldForceCleanOverlay(LivingEntity entity)
    {
        if (!TranscenHolderProtect.transcenProtected(entity))
        {
            return false;
        }
        if (TranscenHiddenEntities.isAvatar(entity))
        {
            Zombie avatar = (Zombie) entity;
            if (!TranscenHiddenEntities.transcenHurtVisualAllowed(avatar))
            {
                TranscenHiddenEntities.transcenSanitizeClient(avatar);
                return true;
            }
        }
        return false;
    }

    /**
     * Invoked at entry of {@code ClientLevel.removeEntity(int, RemovalReason)}. Refuses to remove
     * a protected alive avatar from the client world.
     */
    static final boolean allowClientRemove(ClientLevel level, int entityId)
    {
        if (level == null)
        {
            return true;
        }
        Entity entity = level.getEntity(entityId);
        if (TranscenHolderProtect.transcenProtected(entity))
        {
            AvatarDefense1.transcenAttempt(entity, "client.removeEntity", entityId);
            return false;
        }
        Zombie clientAvatar = AvatarEntityDefenseClass.TRANSCEN_CLIENT.get();
        if (clientAvatar != null && clientAvatar.level() == level && clientAvatar.getId() == entityId
                && TranscenHolderProtect.transcenProtected(clientAvatar))
                {
            AvatarDefense1.transcenAttempt(clientAvatar, "client.removeEntity.retained", entityId);
            return false;
        }
        return true;
    }

    /** Runs every client render frame before entity draw to repair inter-tick client removal/tampering. */
    static final void onClientRenderFrame()
    {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null)
        {
            return;
        }
        ClientDefenseAvatar.transcenFrameRepair(world);
        for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(world))
        {
            sanitizeBeforeDraw(avatar);
        }
    }

    public static final boolean isOnClientRenderThread()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.isSameThread();
    }

    public static final boolean isIntegratedServerPaused()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.isPaused();
    }

    public static final boolean hasLocalSingleplayerClient()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.level != null && minecraft.hasSingleplayerServer();
    }

    public static final boolean isClientManifested(java.util.UUID uuid)
    {
        return EventDivinePossessionEffectsClass.transcenForm(uuid);
    }
}
