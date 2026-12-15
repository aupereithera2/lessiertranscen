package net.minecraft.lessiertranscen;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.SectionPos;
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
    static final String transcenDescribe(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        net.minecraft.world.level.entity.EntitySection<Entity> section = world.entityStorage.sectionStorage.sections.get(key);
        return "anchor=true,id=" + (world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar)
                + ",uuid=" + (world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar)
                + ",tick=" + (world.tickingEntities.active.get(record.transcenId) == avatar)
                + ",section=" + (AvatarRessurectClass.sectionContainsDirect(section, avatar) && world.entityStorage.sectionStorage.sectionIds.contains(key));
    }

    static final String transcenCamera(Zombie avatar)
    {
        Minecraft minecraft = Minecraft.getInstance();
        net.minecraft.client.Camera camera = minecraft.gameRenderer.getMainCamera();
        return "camera=" + camera.getPosition() + " distance=" + Math.sqrt(camera.getPosition().distanceToSqr(avatar.position()))
                + " cameraYaw=" + camera.getYRot() + " cameraPitch=" + camera.getXRot()
                + " currentWorld=" + (minecraft.level == avatar.level()) + " hideGui=" + minecraft.options.hideGui;
    }

    static final boolean transcenComplete(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        long key = SectionPos.asLong(avatar.blockPosition());
        net.minecraft.world.level.entity.EntitySection<Entity> section = world.entityStorage.sectionStorage.sections.get(key);
        return world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar
                && world.entityStorage.entityStorage.byUuid.get(record.transcenUuid) == avatar
                && world.tickingEntities.active.get(record.transcenId) == avatar
                && AvatarRessurectClass.sectionContainsDirect(section, avatar)
                && world.entityStorage.sectionStorage.sectionIds.contains(key);
    }

    static final boolean isActiveClientLevel(Level level) {
        return level != null && Minecraft.getInstance().level == level;
    }

    static final void guardClientSingletons() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            boot_KlassptrAvatarClass.registerCoreSingleton(mc, Minecraft.class);
            if (mc.getEntityRenderDispatcher() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(
                        mc.getEntityRenderDispatcher(),
                        net.minecraft.client.renderer.entity.EntityRenderDispatcher.class);
            }
            if (mc.getConnection() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(
                        mc.getConnection(),
                        net.minecraft.client.multiplayer.ClientPacketListener.class);
            }
            if (mc.player != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(
                        mc.player,
                        net.minecraft.client.player.LocalPlayer.class);
            }
            if (mc.level != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.level, ClientLevel.class);
                net.minecraft.world.level.entity.TransientEntitySectionManager<Entity> manager = mc.level.entityStorage;
                if (manager != null) {
                    boot_KlassptrAvatarClass.registerCoreSingleton(
                            manager,
                            net.minecraft.world.level.entity.TransientEntitySectionManager.class);
                    if (manager.entityStorage != null) {
                        boot_KlassptrAvatarClass.registerCoreSingleton(
                                manager.entityStorage,
                                net.minecraft.world.level.entity.EntityLookup.class);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("ClientDefenseAvatar.java:94", ignored); 
        }
    }

    static final void registerClientStores(Level level) {
        guardClientSingletons();
        if (!(level instanceof ClientLevel)) {
            return;
        }
        ClientLevel world = (ClientLevel) level;
        net.minecraft.world.level.entity.TransientEntitySectionManager<Entity> manager = world.entityStorage;
        nativecore_TranscenHolderProtect.registerClientLevelStores(
                world,
                manager,
                manager != null ? manager.entityStorage : null,
                manager != null ? manager.sectionStorage : null,
                world.tickingEntities);
    }

    static final void transcenRepair(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        registerClientStores(world);
        Zombie avatar = record.transcenEntity;
        net.minecraft.lessiertranscen.TranscenAuthority.AvatarState avatarState = net.minecraft.lessiertranscen.TranscenAuthority.getClientState(record.transcenUuid);
        if (avatarState != null && TranscenHiddenEntities.isAvatar(avatar)
                && !net.minecraft.lessiertranscen.nativecore_TranscenNative.isDismissed(avatar))
                {
            long preKey = SectionPos.asLong(avatar.blockPosition());
            net.minecraft.world.level.entity.EntitySection<Entity> preSec = world.entityStorage.sectionStorage.getOrCreateSection(preKey);
            if (!AvatarRessurectClass.sectionContainsDirect(preSec, avatar)) {
                AvatarRessurectClass.sectionAddDirect(preSec, avatar);
            }
            nativecore_TranscenHolderProtect.syncEntitySectionCallback(avatar, preKey, preSec);
            Zombie contract = (Zombie) avatar;
            net.minecraft.lessiertranscen.nativecore_TranscenNative.mirror(avatar, avatarState.health);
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
        if (!AvatarRessurectClass.sectionContainsDirect(section, avatar)) {
            net.minecraft.lessiertranscen.nativecore_AvatarDefense1.transcenAttempt(avatar, "REPAIR_CLIENT_SECTION", avatar.blockPosition());
            AvatarRessurectClass.sectionAddDirect(section, avatar);
        }
        nativecore_TranscenHolderProtect.syncEntitySectionCallback(avatar, key, section);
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
        boot_TranscenLog.heartbeatRender();
        AvatarRessurectClass.transcenMaintain(world);
    }

    static final net.minecraft.world.level.entity.EntityLookup<net.minecraft.world.entity.Entity> transcenClientLookup(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entityStorage.entityStorage;
        }
        return null;
    }

    static final net.minecraft.world.level.entity.EntitySectionStorage<net.minecraft.world.entity.Entity> transcenClientSections(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entityStorage.sectionStorage;
        }
        return null;
    }

    static final Iterable<net.minecraft.world.entity.Entity> transcenClientEntitiesForRendering(Level level)
    {
        if (level instanceof ClientLevel)
        {
            return ((ClientLevel) level).entitiesForRendering();
        }
        return java.util.List.of();
    }

    static final net.minecraft.world.level.entity.LevelEntityGetter<net.minecraft.world.entity.Entity> transcenClientEntityGetter(Level level)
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

    static final void transcenClientTickEntities(Level level)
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
        if (TranscenHiddenEntities.isAvatar(entity) && nativecore_TranscenHolderProtect.transcenProtected(entity))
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
        if (nativecore_TranscenHolderProtect.transcenProtected(entity))
        {
            if (canceled)
            {
                nativecore_AvatarDefense1.transcenAttempt(entity, "client.RenderLivingEvent.Pre.cancel", null);
            }
            sanitizeBeforeDraw(entity);
            return false;
        }
        if (net.minecraft.lessiertranscen.AvatarEntityDefenseClass.isTumbling(entity))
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
        if (!nativecore_TranscenHolderProtect.transcenProtected(entity))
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
        if (nativecore_TranscenHolderProtect.transcenProtected(entity))
        {
            nativecore_AvatarDefense1.transcenAttempt(entity, "client.removeEntity", entityId);
            return false;
        }
        Zombie clientAvatar = AvatarEntityDefenseClass.TRANSCEN_CLIENT.get();
        if (clientAvatar != null && clientAvatar.level() == level && clientAvatar.getId() == entityId
                && nativecore_TranscenHolderProtect.transcenProtected(clientAvatar))
                {
            nativecore_AvatarDefense1.transcenAttempt(clientAvatar, "client.removeEntity.retained", entityId);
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

    static final boolean isOnClientRenderThread()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.isSameThread();
    }

    static final boolean isIntegratedServerPaused()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.isPaused();
    }

    static final boolean hasLocalSingleplayerClient()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.level != null && minecraft.hasSingleplayerServer();
    }

    static final boolean isClientManifested(java.util.UUID uuid)
    {
        return EventDivinePossessionEffectsClass.transcenForm(uuid);
    }

    static final boolean isClientManifesting(java.util.UUID uuid)
    {
        return EventDivinePossessionEffectsClass.transcenFormActive(uuid);
    }
}
