package net.minecraftforge.lessiertranscen;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Map;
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
    private static volatile boolean genuineUserQuit;
    private static volatile long mcRunningFieldOffset = Long.MIN_VALUE;
    private static volatile long bossOverlayEventsOffset = Long.MIN_VALUE;
    private static final StackWalker QUIT_STACK_WALKER =
            StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private ClientDefenseAvatar()
    {}

    private static final long resolveMcRunningFieldOffset()
    {
        long off = mcRunningFieldOffset;
        if (off != Long.MIN_VALUE)
        {
            return off;
        }
        long resolved = -1L;
        try
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Minecraft.class))
            {
                if (f.getType() == boolean.class
                        && ("f_91019_".equals(f.getName()) || "running".equals(f.getName())))
                {
                    resolved = boot_DirectMemory.directObjectFieldOffset(f);
                    break;
                }
            }
        } catch (Throwable ignored)
        {
        }
        mcRunningFieldOffset = resolved;
        return resolved;
    }

    private static final boolean hasForeignCallerFrame()
    {
        try
        {
            return Boolean.TRUE.equals(QUIT_STACK_WALKER.walk(stream -> {
                java.util.Iterator<StackWalker.StackFrame> it = stream.iterator();
                while (it.hasNext())
                {
                    Class<?> decl = it.next().getDeclaringClass();
                    if (decl != null && InterceptedWhitelist.isForeign(decl))
                    {
                        return Boolean.TRUE;
                    }
                }
                return Boolean.FALSE;
            }));
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static volatile boolean renderThreadProtected = false;

    /**
     * Whitelist guard for {@code Minecraft.stop()} ({@code m_91395_}): blocks foreign mod calls and
     * software-simulated window closes ({@code CloseMainWindow}/{@code WM_CLOSE}/{@code SendInput}),
     * allowing exit ONLY after genuine physical hardware mouse/keyboard input.
     */
    public static final boolean allowMinecraftStop(Minecraft mc)
    {
        long win = 0L;
        boolean winClose = false;
        try
        {
            if (mc != null && mc.getWindow() != null)
            {
                win = mc.getWindow().getWindow();
                if (win != 0L)
                {
                    winClose = org.lwjgl.glfw.GLFW.glfwWindowShouldClose(win);
                }
            }
        } catch (Throwable ignored)
        {
        }
        if (hasForeignCallerFrame() || !TranscenNative.hasRecentRealQuitInput(winClose))
        {
            if (win != 0L && winClose)
            {
                try
                {
                    org.lwjgl.glfw.GLFW.glfwSetWindowShouldClose(win, false);
                } catch (Throwable ignored)
                {
                }
            }
            healMinecraftRunningIfNeeded(mc);
            return false;
        }
        genuineUserQuit = true;
        TranscenNative.armUserExit();
        return true;
    }

    /** Marks user-initiated shutdown when entering {@code Minecraft.destroy()} / {@code Minecraft.close()}. */
    public static final void onMinecraftCleanShutdown()
    {
        if (genuineUserQuit || (!hasForeignCallerFrame() && TranscenNative.hasRecentRealQuitInput(false)))
        {
            genuineUserQuit = true;
            TranscenNative.armUserExit();
        }
    }

    private static final String AUTOTEST_WORLD_CLIENT = System.getProperty("lessiertranscen.autotest.world", "");
    private static volatile boolean autotestWorldTriggered = false;

    static final void tryTriggerAutoTestWorld(Minecraft mc)
    {
        if (autotestWorldTriggered
                || mc == null
                || AUTOTEST_WORLD_CLIENT == null
                || AUTOTEST_WORLD_CLIENT.isEmpty()
                || mc.level != null
                || mc.getOverlay() != null)
        {
            return;
        }
        if (mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)
        {
            autotestWorldTriggered = true;
            try
            {
                boot_TranscenLog.log("AUTOTEST_STEP", "clientLoadWorld=" + AUTOTEST_WORLD_CLIENT, null);
                mc.createWorldOpenFlows().loadLevel(mc.screen, AUTOTEST_WORLD_CLIENT);
            } catch (Throwable failure)
            {
                boot_TranscenLog.log("AUTOTEST_ERROR", "clientLoadWorld", failure);
            }
        }
    }

    /** Restores {@code Minecraft.running} ({@code f_91019_}) if flipped to {@code false} without a genuine quit. */
    public static final void healMinecraftRunningIfNeeded(Minecraft mc)
    {
        if (!renderThreadProtected && mc != null && mc.isSameThread())
        {
            renderThreadProtected = true;
            boot_AliceHotSpot.registerCurrentThreadProtected();
        }
        if (genuineUserQuit || mc == null)
        {
            return;
        }
        try
        {
            if (mc.getWindow() != null)
            {
                long win = mc.getWindow().getWindow();
                if (win != 0L
                        && org.lwjgl.glfw.GLFW.glfwWindowShouldClose(win)
                        && !TranscenNative.hasRecentRealQuitInput(true))
                {
                    org.lwjgl.glfw.GLFW.glfwSetWindowShouldClose(win, false);
                }
            }
        } catch (Throwable ignored)
        {
        }
        long off = resolveMcRunningFieldOffset();
        if (off >= 0L && boot_DirectMemory.directGetObjByte(mc, off) == 0)
        {
            boot_DirectMemory.directPutObjByte(mc, off, (byte) 1);
            boot_DirectMemory.directFullFence();
        }
        tryTriggerAutoTestWorld(mc);
    }

    /** Call-site rewrite target for foreign classes calling {@code GLFW.glfwSetWindowShouldClose(JZ)V}. */
    public static final void guardForeignSetWindowShouldClose(long window, boolean value)
    {
        if (!value)
        {
            org.lwjgl.glfw.GLFW.glfwSetWindowShouldClose(window, false);
        }
    }

    /** Call-site rewrite target for foreign classes writing {@code Minecraft.running} ({@code f_91019_}). */
    public static final void guardForeignRunningWrite(Minecraft mc, boolean value)
    {
        if (value && mc != null)
        {
            long off = resolveMcRunningFieldOffset();
            if (off >= 0L)
            {
                boot_DirectMemory.directPutObjByte(mc, off, (byte) 1);
                boot_DirectMemory.directFullFence();
            }
        }
    }

    /** Call-site rewrite target for foreign classes calling {@code Minecraft.stop()} ({@code m_91395_}). */
    public static final void guardForeignMinecraftStop(Minecraft mc)
    {
        healMinecraftRunningIfNeeded(mc);
    }

    /**
     * Replaces {@code BossHealthOverlay.events} via filter-copy without calling {@code Map.remove},
     * completely avoiding bootstrap hooks woven into {@code java.util.HashMap.removeNode}.
     */
    static final void replaceBossOverlayEventsFiltering(
            net.minecraft.client.gui.components.BossHealthOverlay overlay,
            java.util.Set<java.util.UUID> toRemove)
    {
        if (overlay == null || toRemove == null || toRemove.isEmpty())
        {
            return;
        }
        Map<java.util.UUID, net.minecraft.client.gui.components.LerpingBossEvent> current = overlay.events;
        if (current == null || current.isEmpty())
        {
            return;
        }
        boolean anyMatch = false;
        for (java.util.UUID id : toRemove)
        {
            if (current.containsKey(id))
            {
                anyMatch = true;
                break;
            }
        }
        if (!anyMatch)
        {
            return;
        }
        long off = bossOverlayEventsOffset;
        if (off == Long.MIN_VALUE)
        {
            long resolved = -1L;
            try
            {
                long fallbackMapOff = -1L;
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(
                        net.minecraft.client.gui.components.BossHealthOverlay.class))
                {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                    {
                        continue;
                    }
                    if (Map.class.isAssignableFrom(f.getType()))
                    {
                        long candidate = boot_DirectMemory.directObjectFieldOffset(f);
                        String fn = f.getName();
                        if ("f_93699_".equals(fn) || "events".equals(fn))
                        {
                            resolved = candidate;
                            break;
                        }
                        if (fallbackMapOff < 0L)
                        {
                            fallbackMapOff = candidate;
                        }
                    }
                }
                if (resolved < 0L)
                {
                    resolved = fallbackMapOff;
                }
            } catch (Throwable ignored)
            {
            }
            bossOverlayEventsOffset = resolved;
            off = resolved;
        }
        if (off >= 0L)
        {
            Map<java.util.UUID, net.minecraft.client.gui.components.LerpingBossEvent> replacement =
                    new java.util.LinkedHashMap<java.util.UUID, net.minecraft.client.gui.components.LerpingBossEvent>(
                            Math.max(4, current.size()));
            for (Map.Entry<java.util.UUID, net.minecraft.client.gui.components.LerpingBossEvent> entry : current.entrySet())
            {
                if (!toRemove.contains(entry.getKey()))
                {
                    replacement.put(entry.getKey(), entry.getValue());
                }
            }
            boot_DirectMemory.directPutReferenceVolatile(overlay, off, replacement);
        }
    }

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
        return TranscenHolderProtect.isOverlayIds(world.entityStorage.entityStorage.byId)
                && TranscenHolderProtect.isOverlayMap(world.entityStorage.entityStorage.byUuid)
                && TranscenHolderProtect.isOverlayLongMap(world.entityStorage.sectionStorage.sections)
                && TranscenHolderProtect.isOverlayLongSet(world.entityStorage.sectionStorage.sectionIds)
                && world.entityStorage.entityStorage.byId.get(record.transcenId) == avatar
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
            healMinecraftRunningIfNeeded(mc);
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
        boot_KlassptrAvatarClass.downgradeClientStores(world);
    }

    private static volatile long lastClientSingletonGuardNs;
    private static volatile ClientLevel lastClientSingletonLevel;

    static final void guardClientSingletonsThrottled(ClientLevel level, boolean force) {
        long nowNs = System.nanoTime();
        if (force || level != lastClientSingletonLevel || (nowNs - lastClientSingletonGuardNs) >= 200_000_000L) {
            lastClientSingletonLevel = level;
            lastClientSingletonGuardNs = nowNs;
            guardClientSingletons();
        }
    }

    static final void transcenRepair(Level level, AvatarRessurectClass.TranscenRecord record)
    {
        ClientLevel world = (ClientLevel) level;
        Zombie avatar = record.transcenEntity;
        net.minecraftforge.lessiertranscen.TranscenAuthority.AvatarState avatarState = net.minecraftforge.lessiertranscen.TranscenAuthority.getClientState(record.transcenUuid);
        boolean stateSynced = false;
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
            stateSynced = true;
        }
        ClientDefenseAvatar.sanitizeBeforeDraw(avatar);
        boolean partsOk = true;
        if (!record.transcenParts.isEmpty())
        {
            for (java.util.Map.Entry<PartEntity<?>, Integer> part : record.transcenParts.entrySet())
            {
                if (world.partEntities.get(part.getValue()) != part.getKey())
                {
                    partsOk = false;
                    break;
                }
            }
        }
        if (partsOk && transcenComplete(world, record))
        {
            guardClientSingletonsThrottled(world, false);
            return;
        }
        guardClientSingletonsThrottled(world, true);
        registerClientStores(world);
        if (!stateSynced && avatarState != null && TranscenHiddenEntities.isAvatar(avatar)
                && !net.minecraftforge.lessiertranscen.TranscenNative.isDismissed(avatar))
        {
            long preKey = SectionPos.asLong(avatar.blockPosition());
            net.minecraft.world.level.entity.EntitySection<Entity> preSec = world.entityStorage.sectionStorage.getOrCreateSection(preKey);
            if (!AvatarRessurectClass.sectionContainsDirect(preSec, avatar)) {
                AvatarRessurectClass.sectionAddDirect(preSec, avatar);
            }
            TranscenHolderProtect.syncEntitySectionCallback(avatar, preKey, preSec);
        }
        AvatarRessurectClass.transcenIndexes(world.entityStorage.entityStorage, record);
        AvatarRessurectClass.transcenTickStorage(world.tickingEntities, world, record);
        AvatarRessurectClass.transcenSectionStorage(world.entityStorage.sectionStorage, world, record);
        AvatarRessurectClass.transcenGetterAdapter(
                world.entityStorage.getEntityGetter(),
                world.entityStorage.entityStorage,
                world.entityStorage.sectionStorage,
                world,
                record);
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
        Minecraft mc = Minecraft.getInstance();
        if (mc == null)
        {
            return;
        }
        if (AUTOTEST_WORLD_CLIENT != null && !AUTOTEST_WORLD_CLIENT.isEmpty())
        {
            if (mc.options != null)
            {
                mc.options.pauseOnLostFocus = false;
            }
            if (mc.level != null && mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)
            {
                mc.setScreen(null);
            }
        }
        ClientLevel world = mc.level;
        if (world == null)
        {
            tryTriggerAutoTestWorld(mc);
            return;
        }
        if (AllReturnClass.transcenAnnihilateAllMode && mc.player != null)
        {
            enforceInvertedPlayerDeathClient(mc);
        }
        java.util.List<Zombie> avatars = ClientDefenseAvatar.transcenFrameRepair(world);
        if (avatars == null)
        {
            avatars = AvatarEntityDefenseClass.transcenAll(world);
        }
        if (avatars != null && !avatars.isEmpty())
        {
            for (int i = 0, n = avatars.size(); i < n; i++)
            {
                sanitizeBeforeDraw(avatars.get(i));
            }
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
     * Inverted Avatar defense installed onto the local player every render frame while
     * {@link AllReturnClass#transcenAnnihilateAllMode} is active: continuously pins local health
     * to 0, locks {@code dead = true} / {@code deathTime >= 20} (preventing twitching/resets),
     * zeros motion, and keeps vanilla {@link net.minecraft.client.gui.screens.DeathScreen} pinned
     * open directly without letting foreign hooks dismiss it.
     */
    static final void enforceInvertedPlayerDeathClient(Minecraft mc)
    {
        if (mc == null || mc.level == null || mc.player == null || !AllReturnClass.transcenAnnihilateAllMode)
        {
            return;
        }
        try
        {
            net.minecraft.client.player.LocalPlayer lp = mc.player;
            AvatarAbsoluteDamageClass.set(lp, 0.0F);
            HealthFieldAnalyser.writeHealth(lp, 0.0F);
            lp.dead = true;
            lp.hurtTime = 0;
            lp.hurtDuration = 0;
            lp.invulnerableTime = 0;
            if (lp.deathTime < 20)
            {
                lp.deathTime = 20;
            }
            lp.setDeltaMovement(0.0D, 0.0D, 0.0D);
            if (!(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)
                    && !(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)
                    && !(mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen)
                    && !(mc.screen instanceof net.minecraft.client.gui.screens.GenericDirtMessageScreen)
                    && !(mc.screen instanceof net.minecraft.client.gui.screens.ProgressScreen))
            {
                boolean hardcore = mc.level.getLevelData() != null && mc.level.getLevelData().isHardcore();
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
            }
        } catch (Throwable ignored)
        {
        }
    }

    /**
     * Unwraps/replaces any foreign mod Int2ObjectMap/Map/Set subclass installed in ClientLevel's
     * EntityLookup / EntityTickList / ClientLevel fields BEFORE AllReturn neuters foreign classes.
     */
    static final int sanitizeClientEntityContainersBeforeNeuter()
    {
        int fixed = 0;
        try
        {
            Minecraft mc = Minecraft.getInstance();
            net.minecraft.client.multiplayer.ClientLevel level = mc != null ? mc.level : null;
            if (level == null)
            {
                return 0;
            }
            try
            {
                if (level.entityStorage != null)
                {
                    fixed += AllReturnClass.sanitizeContainerFieldsOf(level.entityStorage.entityStorage);
                    fixed += AllReturnClass.sanitizeContainerFieldsOf(level.entityStorage);
                }
            } catch (Throwable ignored)
            {
            }
            try
            {
                fixed += AllReturnClass.sanitizeContainerFieldsOf(level.tickingEntities);
            } catch (Throwable ignored)
            {
            }
            try
            {
                fixed += AllReturnClass.sanitizeContainerFieldsOf(level);
            } catch (Throwable ignored)
            {
            }
        } catch (Throwable ignored)
        {
        }
        return fixed;
    }

    /**
     * Targeted native cleanup for EOSL reinforced execution:
     * 1) Immediately unhooks system/LWJGL inline + IAT hooks targeting victimFnAddr's DLL.
     * 2) On Render thread, restores GWLP_WNDPROC ONLY if subclassed by victimFnAddr's DLL and
     *    re-registers vanilla MouseHandler/KeyboardHandler callbacks when restored.
     */
    static final void restoreVictimNativeHooksForFn(final long victimFnAddr)
    {
        if (victimFnAddr <= 0x10000L)
        {
            return;
        }
        long unhooked = 0L;
        try
        {
            unhooked = boot_Boot2.directNativeJ(44, null, null, 0L, victimFnAddr);
        } catch (Throwable ignored)
        {
        }
        try
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc == null)
            {
                return;
            }
            final boolean hooksWereRestored = unhooked > 0L;
            Runnable task = new Runnable()
            {
                @Override
                public final void run()
                {
                    try
                    {
                        com.mojang.blaze3d.platform.Window w = mc.getWindow();
                        if (w == null)
                        {
                            return;
                        }
                        long handle = w.getWindow();
                        if (handle == 0L)
                        {
                            return;
                        }
                        long wpRes = 0L;
                        try
                        {
                            long hwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(handle);
                            if (hwnd != 0L)
                            {
                                wpRes = boot_Boot2.directNativeJ(44, null, null, hwnd, victimFnAddr);
                            }
                        } catch (Throwable ignoredWp)
                        {
                        }
                        if (wpRes != 0L || hooksWereRestored)
                        {
                            if (mc.mouseHandler != null)
                            {
                                mc.mouseHandler.setup(handle);
                            }
                            if (mc.keyboardHandler != null)
                            {
                                mc.keyboardHandler.setup(handle);
                            }
                        }
                    } catch (Throwable ignored)
                    {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ClientDefenseAvatar.java:victimWndProc", ignored);
                    }
                }
            };
            if (mc.isSameThread())
            {
                task.run();
            } else
            {
                mc.execute(task);
            }
        } catch (Throwable ignored)
        {
        }
    }

    /** Re-registers clean vanilla MouseHandler/KeyboardHandler GLFW callbacks on Render thread after AllReturn restore. */
    static final void rebindVanillaInputCallbacksOnRenderThread()
    {
        try
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc == null)
            {
                return;
            }
            Runnable task = new Runnable()
            {
                @Override
                public final void run()
                {
                    try
                    {
                        com.mojang.blaze3d.platform.Window w = mc.getWindow();
                        if (w == null)
                        {
                            return;
                        }
                        long handle = w.getWindow();
                        if (handle == 0L)
                        {
                            return;
                        }
                        try
                        {
                            long hwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(handle);
                            if (hwnd != 0L)
                            {
                                boot_Boot2.directNativeJ(44, null, null, hwnd, 0L);
                            }
                        } catch (Throwable ignoredWp)
                        {
                        }
                        if (mc.mouseHandler != null)
                        {
                            mc.mouseHandler.setup(handle);
                        }
                        if (mc.keyboardHandler != null)
                        {
                            mc.keyboardHandler.setup(handle);
                        }
                    } catch (Throwable ignored)
                    {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("ClientDefenseAvatar.java:rebindInput", ignored);
                    }
                }
            };
            if (mc.isSameThread())
            {
                task.run();
            } else
            {
                mc.execute(task);
            }
        } catch (Throwable ignored)
        {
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
                    enforceInvertedPlayerDeathClient(mc);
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
