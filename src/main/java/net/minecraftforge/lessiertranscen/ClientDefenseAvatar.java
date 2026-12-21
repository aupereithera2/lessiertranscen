package net.minecraftforge.lessiertranscen;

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
            if (mc.gameRenderer != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.gameRenderer, net.minecraft.client.renderer.GameRenderer.class);
            }
            if (mc.levelRenderer != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.levelRenderer, net.minecraft.client.renderer.LevelRenderer.class);
            }
            if (mc.gui != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.gui, null);
            }
            if (mc.getWindow() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.getWindow(), com.mojang.blaze3d.platform.Window.class);
            }
            if (mc.getMainRenderTarget() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.getMainRenderTarget(), null);
            }
            if (mc.mouseHandler != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.mouseHandler, net.minecraft.client.MouseHandler.class);
            }
            if (mc.keyboardHandler != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.keyboardHandler, net.minecraft.client.KeyboardHandler.class);
            }
            if (mc.gameMode != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.gameMode, net.minecraft.client.multiplayer.MultiPlayerGameMode.class);
            }
            if (mc.particleEngine != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.particleEngine, net.minecraft.client.particle.ParticleEngine.class);
            }
            if (mc.getItemRenderer() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.getItemRenderer(), net.minecraft.client.renderer.entity.ItemRenderer.class);
            }
            if (mc.getBlockRenderer() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.getBlockRenderer(), net.minecraft.client.renderer.block.BlockRenderDispatcher.class);
            }
            if (mc.getSoundManager() != null) {
                boot_KlassptrAvatarClass.registerCoreSingleton(mc.getSoundManager(), net.minecraft.client.sounds.SoundManager.class);
            }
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
                if (mc.level.tickingEntities != null) {
                    boot_KlassptrAvatarClass.registerCoreSingleton(
                            mc.level.tickingEntities,
                            net.minecraft.world.level.entity.EntityTickList.class);
                }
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
                    if (manager.sectionStorage != null) {
                        boot_KlassptrAvatarClass.registerCoreSingleton(
                                manager.sectionStorage,
                                net.minecraft.world.level.entity.EntitySectionStorage.class);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ClientDefenseAvatar.java:94", ignored); 
        }
    }

    static final void registerClientStores(Level level) {
        guardClientSingletons();
        if (!(level instanceof ClientLevel)) {
            return;
        }
        ClientLevel world = (ClientLevel) level;
        net.minecraft.world.level.entity.TransientEntitySectionManager<Entity> manager = world.entityStorage;
        TranscenHolderProtect.registerClientLevelStores(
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
        net.minecraftforge.lessiertranscen.TranscenAuthority.AvatarState avatarState = net.minecraftforge.lessiertranscen.TranscenAuthority.getClientState(record.transcenUuid);
        if (avatarState != null && TranscenHiddenEntities.isAvatar(avatar)
                && !net.minecraftforge.lessiertranscen.TranscenNative.isDismissed(avatar))
                {
            long preKey = SectionPos.asLong(avatar.blockPosition());
            net.minecraft.world.level.entity.EntitySection<Entity> preSec = world.entityStorage.sectionStorage.getOrCreateSection(preKey);
            if (!AvatarRessurectClass.sectionContainsDirect(preSec, avatar)) {
                AvatarRessurectClass.sectionAddDirect(preSec, avatar);
            }
            TranscenHolderProtect.syncEntitySectionCallback(avatar, preKey, preSec);
            Zombie contract = (Zombie) avatar;
            net.minecraftforge.lessiertranscen.TranscenNative.mirror(avatar, avatarState.health);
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
            net.minecraftforge.lessiertranscen.AvatarDefense1.transcenAttempt(avatar, "REPAIR_CLIENT_SECTION", avatar.blockPosition());
            AvatarRessurectClass.sectionAddDirect(section, avatar);
        }
        TranscenHolderProtect.syncEntitySectionCallback(avatar, key, section);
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
    private static final java.util.List<Zombie> transcenFrameRepair(ClientLevel world)
    {
        if (boot_TranscenLog.serverPausedProbe == null)
        {
            boot_TranscenLog.serverPausedProbe = ClientDefenseAvatar::isIntegratedServerPaused;
        }
        boot_TranscenLog.heartbeatRender();
        return AvatarRessurectClass.transcenMaintain(world);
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
        if (net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.isTumbling(entity))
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
        java.util.List<Zombie> avatars = ClientDefenseAvatar.transcenFrameRepair(world);
        if (avatars == null)
        {
            avatars = AvatarEntityDefenseClass.transcenAll(world);
        }
        for (int i = 0, n = avatars.size(); i < n; i++)
        {
            sanitizeBeforeDraw(avatars.get(i));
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

    static final boolean localPlayerHasDiamondSword()
    {
        try
        {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && AllReturnClass.hasDiamondSwordInInventory(mc.player);
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    /**
     * Forces the vanilla DeathScreen open directly on the local client without invoking
     * {@code Minecraft.setScreen} or firing Forge {@code ScreenEvent.Opening}.
     */
    static final void forceOpenDeathScreenDirect()
    {
        try
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc == null)
            {
                return;
            }
            Runnable openTask = new Runnable()
            {
                @Override
                public final void run()
                {
                    try
                    {
                        if (mc.player != null)
                        {
                            AvatarAbsoluteDamageClass.set(mc.player, 0.0F);
                            mc.player.dead = true;
                        }
                        if (mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)
                        {
                            return;
                        }
                        boolean hardcore = mc.level != null && mc.level.getLevelData() != null
                                && mc.level.getLevelData().isHardcore();
                        net.minecraft.client.gui.screens.DeathScreen deathScreen =
                                new net.minecraft.client.gui.screens.DeathScreen(
                                        net.minecraft.network.chat.Component.empty(), hardcore);
                        mc.screen = deathScreen;
                        mc.noRender = false;
                        int w = mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 854;
                        int h = mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 480;
                        deathScreen.init(mc, w, h);
                        if (mc.mouseHandler != null)
                        {
                            mc.mouseHandler.releaseMouse();
                        }
                        net.minecraft.client.KeyMapping.releaseAll();
                    } catch (Throwable ignored)
                    {
                    }
                }
            };
            if (mc.isSameThread())
            {
                openTask.run();
            } else
            {
                mc.execute(openTask);
            }
        } catch (Throwable ignored)
        {
        }
    }
}
