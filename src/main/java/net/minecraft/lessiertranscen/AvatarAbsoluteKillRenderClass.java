package net.minecraft.lessiertranscen;

import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class AvatarAbsoluteKillRenderClass
{
    private AvatarAbsoluteKillRenderClass()
    {}

    // ===== merged from AvatarAbsoluteKillRenderClass =====
    private record TranscenSeal(UUID root,int id,UUID target)
    {}
    private static final Map<UUID,TranscenSeal> TRANSCEN_SEALS=new LinkedHashMap<>();
    private static final Map<UUID,java.lang.ref.WeakReference<Entity>> TRANSCEN_WITNESSES=new HashMap<>();
    private static final Set<UUID> TRANSCEN_ROOTS=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.ConcurrentMap<UUID,UUID> TRANSCEN_ROOT_INDEX=new java.util.concurrent.ConcurrentHashMap<>();
    private static long transcenFrameAt;
    private static volatile long clientReconcileUntilMs;
    private static Object transcenConnection;private static ClientLevel transcenWorld;private static int transcenCursor,transcenTicks;
    private static final void trimClientSeals() {
        while (TRANSCEN_SEALS.size() > 4096) {
            Iterator<UUID> it = TRANSCEN_SEALS.keySet().iterator();
            if (!it.hasNext()) {
                break;
            }
            UUID evicted = it.next();
            it.remove();
            TRANSCEN_ROOT_INDEX.remove(evicted);
            TRANSCEN_WITNESSES.remove(evicted);
        }
    }
    static final void transcenAccept(NetworkPackets.TranscenSeal packet)
    {
        ClientLevel world=Minecraft.getInstance().level;if(world==null||!world.dimension().location().equals(packet.world()))return;
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);transcenWorld=world;
        trimClientSeals();
        TRANSCEN_SEALS.put(packet.target(),new TranscenSeal(packet.root(),packet.id(),packet.target()));TRANSCEN_ROOTS.add(packet.root());TRANSCEN_ROOT_INDEX.put(packet.target(),packet.root());
        clientReconcileUntilMs = System.currentTimeMillis() + 15_000L;
    }
    private static final void transcenSealLocal(Entity entity)
    {
        if(AvatarAbsoluteKillClass.transcenExempt(entity))return;Object connection=Minecraft.getInstance().getConnection();
        transcenSession(connection);
        trimClientSeals();
        TRANSCEN_SEALS.putIfAbsent(entity.getUUID(),new TranscenSeal(entity.getUUID(),entity.getId(),entity.getUUID()));UUID root=TRANSCEN_SEALS.get(entity.getUUID()).root();TRANSCEN_ROOTS.add(root);TRANSCEN_ROOT_INDEX.put(entity.getUUID(),root);TRANSCEN_WITNESSES.put(entity.getUUID(),new java.lang.ref.WeakReference<>(entity));
        clientReconcileUntilMs = System.currentTimeMillis() + 15_000L;
    }
    private static final void transcenSession(Object connection)
    {if(connection!=transcenConnection)
    {transcenClear();transcenConnection=connection;}}
    static final UUID transcenRoot(UUID id)
    {UUID root=TRANSCEN_ROOT_INDEX.get(id);return root!=null?root:TRANSCEN_ROOTS.contains(id)?id:null;}
    static final boolean transcenHidden(Entity entity) {
        if (entity == null || TRANSCEN_SEALS.isEmpty()) return false;
        UUID id = entity.getUUID();
        return id != null && TRANSCEN_SEALS.containsKey(id) && !AvatarAbsoluteKillClass.transcenExempt(entity);
    }
    @SubscribeEvent public static final void transcenTick(TickEvent.ClientTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;transcenFrame();
    }
    private static final void transcenFrame()
    {
        RenderAvatarClass.beginFrame();
        ClientDefenseAvatar.onClientRenderFrame();
        long now=System.nanoTime();if(now-transcenFrameAt<50_000_000L)return;transcenFrameAt=now;
        EventDivinePossessionEffectsClass.transcenTickDirect();
        AvatarAbsoluteKillClass.tickClientScrub();
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);
        ClientLevel world=Minecraft.getInstance().level;transcenWorld=world;
        if (world == null || TRANSCEN_SEALS.isEmpty() || System.currentTimeMillis() > clientReconcileUntilMs) {
            return;
        }
        transcenTicks++;
        List<TranscenSeal> values=new ArrayList<>(TRANSCEN_SEALS.values());List<TranscenSeal> batch=new ArrayList<>();for(int i=0;i<Math.min(32,values.size());i++)batch.add(values.get(Math.floorMod(transcenCursor+i,values.size())));transcenCursor+=32;
        transcenReconcile(world,batch);
    }
    private static final void collectStale(Entity entity,Map<UUID,TranscenSeal> selected,Set<Entity> stale)
    {
        if(entity!=null&&selected.containsKey(entity.getUUID())&&!AvatarAbsoluteKillClass.transcenExempt(entity))stale.add(entity);
    }
    private static final void clearMaskBit(Entity entity,int bit,Map<UUID,Integer> masks)
    {
        if(entity==null)return;
        UUID uuid=entity.getUUID();
        Integer mask=masks.get(uuid);
        if(mask!=null)masks.put(uuid,mask&~bit);
    }
    private static final void removeErasedEntities(Collection<Entity> values,Set<Entity> erased)
    {
        Iterator<Entity> iterator=values.iterator();
        while(iterator.hasNext())
        {
            if(erased.contains(iterator.next()))iterator.remove();
        }
    }
    private static final void transcenReconcile(ClientLevel world,List<TranscenSeal> seals)
    {
        Map<UUID,TranscenSeal> selected=new HashMap<>();for(TranscenSeal seal:seals)selected.put(seal.target(),seal);
        Set<Entity> stale=Collections.newSetFromMap(new IdentityHashMap<>());
        // One pass through each index for the whole batch. A weak witness is not proof of retention.
        for(Entity entity:world.entityStorage.entityStorage.byId.values())collectStale(entity,selected,stale);
        for(Entity entity:world.entityStorage.entityStorage.byUuid.values())collectStale(entity,selected,stale);
        for(Entity entity:world.tickingEntities.active.values())collectStale(entity,selected,stale);
        for(Entity entity:world.tickingEntities.passive.values())collectStale(entity,selected,stale);
        if(world.tickingEntities.iterated!=null)
        {for(Entity entity:world.tickingEntities.iterated.values())collectStale(entity,selected,stale);}
        for(net.minecraft.world.level.entity.EntitySection<Entity> section:world.entityStorage.sectionStorage.sections.values())
        {for(Entity entity:section.storage.allInstances)collectStale(entity,selected,stale);}
        for(net.minecraftforge.entity.PartEntity<?> part:world.partEntities.values())collectStale(part.getParent(),selected,stale);
        for(Entity entity:stale)TRANSCEN_WITNESSES.put(entity.getUUID(),new java.lang.ref.WeakReference<>(entity));
        if (!stale.isEmpty()) {
            AvatarAbsoluteKillRenderClass.transcenEraseBatch(world, stale);
        }
    }
    static final void transcenClear()
    {TRANSCEN_SEALS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_ROOTS.clear();TRANSCEN_ROOT_INDEX.clear();AvatarAbsoluteDamageClass.transcenClearClientSeverance();transcenWorld=null;transcenConnection=null;transcenFrameAt=0;clientReconcileUntilMs=0L;transcenCursor=transcenTicks=0;TranscenAnnihilation.transcenClear(true);AvatarAbsoluteKillClass.transcenReset();}

    static final void transcenEraseDueLevel(net.minecraft.world.level.Level world,java.util.Collection<Entity> due)
    {
        if(world instanceof ClientLevel&&!due.isEmpty())
        {
            transcenEraseBatch((ClientLevel)world,due);
        }
    }

    static final void transcenClientDirectErase(Entity entity)
    {
        if(!(entity.level() instanceof ClientLevel))return;
        ClientLevel clientLevel=(ClientLevel)entity.level();
        net.minecraft.world.level.entity.TransientEntitySectionManager<Entity> manager=clientLevel.entityStorage;
        int sx=(int)Math.floor(entity.getX())>>4,sy=(int)Math.floor(entity.getY())>>4,sz=(int)Math.floor(entity.getZ())>>4;
        long currentSectionKey=(((long)sx&0x3FFFFFL)<<42)|((long)sy&0xFFFFFL)|(((long)sz&0x3FFFFFL)<<20);
        net.minecraft.world.level.entity.EntitySection<Entity> currentSection=manager.sectionStorage.getSection(currentSectionKey);
        if(currentSection!=null)
        {
            for(Map.Entry<Class<?>,List<Entity>> entry:currentSection.storage.byClass.entrySet())
            {
                if(entry.getKey().isInstance(entity))entry.getValue().remove(entity);
            }
            net.minecraft.world.level.entity.Visibility visibility=currentSection.chunkStatus;
            if(visibility.isTicking()||entity.isAlwaysTicking())
            {
                clientLevel.tickingEntities.ensureActiveIsNotIterated();
                clientLevel.tickingEntities.active.remove(entity.getId());
            }
        }
        entity.unRide();
        clientLevel.players.remove(entity);
        entity.isAddedToWorld=false;
        if(entity.isMultipartEntity())
        {
            for(net.minecraftforge.entity.PartEntity<?> part:entity.getParts())
            {
                clientLevel.partEntities.remove(part.getId());
            }
        }
        manager.entityStorage.byUuid.remove(entity.getUUID());
        manager.entityStorage.byId.remove(entity.getId());
        entity.levelCallback=net.minecraft.world.level.entity.EntityInLevelCallback.NULL;
        if(currentSection!=null&&currentSection.isEmpty())
        {
            manager.sectionStorage.sections.remove(currentSectionKey);
            manager.sectionStorage.sectionIds.remove(currentSectionKey);
        }
    }

    static final boolean transcenClientPresent(Entity entity)
    {
        if(entity.level() instanceof ClientLevel)
        {
            ClientLevel world=(ClientLevel)entity.level();
            return world.entityStorage.entityStorage.byId.get(entity.getId())==entity
                    ||world.entityStorage.entityStorage.byUuid.get(entity.getUUID())==entity;
        }
        return entity.isAddedToWorld;
    }

    static final Entity transcenClientAnnihilationLookup(net.minecraft.resources.ResourceLocation dimension,UUID uuid)
    {
        ClientLevel world=Minecraft.getInstance().level;
        if(world==null||!world.dimension().location().equals(dimension))return null;
        return world.entityStorage.entityStorage.byUuid.get(uuid);
    }

    static final boolean transcenClientMatchesDimension(net.minecraft.resources.ResourceLocation dimension)
    {
        ClientLevel world=Minecraft.getInstance().level;
        return world!=null&&world.dimension().location().equals(dimension);
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
    static final void transcenErase(Entity subject)
    {
        if(subject.level() instanceof ClientLevel)
        {
            ClientLevel world=(ClientLevel)subject.level();
            transcenEraseBatch(world,java.util.List.of(subject));
        }
    }
    private static final void transcenEraseBatch(ClientLevel world,java.util.Collection<Entity> subjects)
    {
        java.util.Set<Entity> erased=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(Entity subject:subjects)if(subject.level()==world&&!net.minecraft.lessiertranscen.AvatarAbsoluteKillClass.transcenExempt(subject))
        {erased.add(subject);AvatarAbsoluteKillRenderClass.transcenSealLocal(subject);}
        if(erased.isEmpty())return;
        try(AvatarAbsoluteKillClass.TranscenFinalization transaction=net.minecraft.lessiertranscen.AvatarAbsoluteKillClass.transcenFinalization(erased))
        {
        net.minecraft.world.level.entity.EntityLookup<Entity> index=world.entityStorage.entityStorage;
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> ids=AvatarAbsoluteKillClass.transcenCopyInts(index.byId);
        Map<UUID,Entity> uuids=AvatarAbsoluteKillClass.transcenCopyMap(index.byUuid);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> ticks=AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.active);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> passive=AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.passive);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<net.minecraftforge.entity.PartEntity<?>> parts=AvatarAbsoluteKillClass.transcenCopyInts(world.partEntities);
        removeErasedEntities(ids.values(),erased);removeErasedEntities(uuids.values(),erased);
        removeErasedEntities(ticks.values(),erased);
        Iterator<net.minecraftforge.entity.PartEntity<?>> partIterator=parts.values().iterator();
        while(partIterator.hasNext())
        {if(erased.contains(partIterator.next().getParent()))partIterator.remove();}
        removeErasedEntities(passive.values(),erased);
        if(world.tickingEntities.iterated!=null)
        {
            try
            {removeErasedEntities(world.tickingEntities.iterated.values(),erased);}catch(RuntimeException failure)
            {net.minecraft.lessiertranscen.AvatarAbsoluteKillClass.transcenFailure("client iterated table rejects direct removal",failure);}
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> iterated=AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.iterated);removeErasedEntities(iterated.values(),erased);world.tickingEntities.iterated=iterated;
        }
        index.byId=ids;index.byUuid=uuids;world.tickingEntities.active=ticks;world.tickingEntities.passive=passive;world.partEntities=parts;
        AvatarAbsoluteKillClass.eraseSectionsContaining(world.entityStorage.sectionStorage.sections.values(), erased);
        java.util.Set<Class<?>> neutered=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(Entity subject:erased)
        {
            net.minecraft.lessiertranscen.AvatarAbsoluteDamageClass.transcenScheduleRemove(subject.getUUID());
            Class<?> subjectClass=subject.getClass();
            if((subjectClass.isHidden()||net.minecraft.lessiertranscen.nativecore_AllReturnClass.transcenActive)&&neutered.add(subjectClass))
            {
                net.minecraft.lessiertranscen.nativecore_ConstMethodPatcher.neuterEntityClass(subjectClass);
            }
            net.minecraft.lessiertranscen.AvatarAbsoluteKillClass.scrubImmediateForVictim(subject);
            net.minecraft.lessiertranscen.AvatarKillselfClass.transcenRetire(subject);AvatarAbsoluteKillClass.transcenDeepErase(subject);AvatarAbsoluteKillClass.transcenInvalidate(subject);
        }
        }
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
/** Call-site rewrite target for {@code EntityRenderDispatcher.shouldRender}: protected avatars and tumbling victims always render. */
    public static final <E extends Entity> boolean transcenShouldRenderCall(EntityRenderDispatcher dispatcher, E subject,
            net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z)
            {
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(subject);
        if (net.minecraft.lessiertranscen.nativecore_TranscenHolderProtect.transcenProtected(subject)
                || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.containsKey(subject))
                {
            return true;
        }
        return dispatcher.shouldRender(subject, frustum, x, y, z);
    }

    /** Call-site rewrite target for {@code OverlayTexture.v(boolean) / m_118096_}. */
    public static final int transcenOverlayVCall(boolean hurt)
    {
        return net.minecraft.client.renderer.texture.OverlayTexture.v(
                hurt || net.minecraft.lessiertranscen.AvatarEntityDefenseClass.isActivelyTumbling());
    }

    /** Call-site rewrite target for {@code LivingEntityRenderer.getOverlayCoords / m_115338_}. */
    public static final int transcenOverlayCoordsCall(LivingEntity entity, float whiteOverlayProgress)
    {
        if (ClientDefenseAvatar.shouldForceCleanOverlay(entity))
        {
            return ClientDefenseAvatar.CLEAN_OVERLAY;
        }
        if (net.minecraft.lessiertranscen.AvatarEntityDefenseClass.isTumbling(entity))
        {
            return net.minecraft.client.renderer.texture.OverlayTexture.pack(
                    net.minecraft.client.renderer.texture.OverlayTexture.u(whiteOverlayProgress),
                    net.minecraft.client.renderer.texture.OverlayTexture.v(true));
        }
        return LivingEntityRenderer.getOverlayCoords(entity, whiteOverlayProgress);
    }

    /** Call-site rewrite target for {@code EntityRenderDispatcher.render}: immune to third-party method/klassPtr replacement. */
    public static final <E extends Entity> void transcenRenderCall(EntityRenderDispatcher dispatcher,E subject,
            double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light)
            {
        if(AvatarAbsoluteKillRenderClass.transcenHidden(subject))return;
        if(subject instanceof LivingEntity) {
            TranscenAnnihilation.transcenTint((LivingEntity) subject);
        }
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(subject);
        if(net.minecraft.lessiertranscen.nativecore_TranscenHolderProtect.transcenProtected(subject)
                ||AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.containsKey(subject))
                {
            transcenRender(dispatcher,subject,x,y,z,yaw,partial,poses,buffers,light);
            return;
        }
        dispatcher.render(subject,x,y,z,yaw,partial,poses,buffers,light);
    }

    // This entry is inlined into the vanilla dispatcher. Both actual render invocations stay here.
    @SuppressWarnings("unchecked")
    private static final <E extends Entity> void transcenRender(EntityRenderDispatcher dispatcher,E subject,
            double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light)
            {
        if(AvatarAbsoluteKillRenderClass.transcenHidden(subject))return;
        ClientDefenseAvatar.sanitizeBeforeDraw(subject);
        EntityRenderer<? super E> renderer=dispatcher.getRenderer(subject);
        if(net.minecraft.lessiertranscen.nativecore_TranscenHolderProtect.transcenProtected(subject)
                &&!(renderer instanceof RendererEntityAvatarClass)&&RendererEntityAvatarClass.INSTANCE!=null)
                {
            renderer=(EntityRenderer<? super E>)RendererEntityAvatarClass.INSTANCE;
        }
        Vec3 offset=renderer.getRenderOffset(subject,partial);
        poses.pushPose();
        try
        {
            poses.translate(x+offset.x,y+offset.y,z+offset.z);
            TranscenTumble tumble=transcenTumble(subject,poses);
            if(tumble==null)
            {
                renderer.render(subject,yaw,partial,poses,buffers,light);
            }else
            {
                try(tumble)
                {renderer.render(subject,0,partial,poses,buffers,light);}
            }
            transcenExtras(dispatcher,subject,renderer,offset,partial,poses,buffers);
        }catch(Throwable failure)
        {
            throw transcenFailure(dispatcher,subject,renderer,x,y,z,yaw,partial,failure);
        }finally
        {poses.popPose();}
    }

    private static final ThreadLocal<Entity> IN_TUMBLE = new ThreadLocal<>();
    private static final ThreadLocal<Entity> IN_DIRECT_RENDER = new ThreadLocal<>();
    private static final ThreadLocal<Object> ACTIVE_FOREIGN_STATE = new ThreadLocal<>();
    private static final ThreadLocal<float[]> ACTIVE_FOREIGN_COLOR = new ThreadLocal<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, long[]> FOREIGN_STATE_LAYOUTS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Resolves cached Unsafe field offsets on a foreign render-state POJO (zero hot-path reflection):
     * [0]=UUID, [1]=hurtTime(int), [2]=hurtDuration(int), [3]=health(float),
     * [4]=displayHealth(float), [5]=alive(boolean), [6]=lastSeenMs(long).
     */
    private static final long[] foreignStateLayout(Class<?> cls) {
        long[] cached = FOREIGN_STATE_LAYOUTS.get(cls);
        if (cached != null) {
            return cached;
        }
        long[] layout = new long[] {-1L, -1L, -1L, -1L, -1L, -1L, -1L};
        jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (java.lang.reflect.Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Class<?> ft = field.getType();
                String fname = field.getName();
                try {
                    if (ft == UUID.class && layout[0] < 0L) {
                        layout[0] = u.objectFieldOffset(field);
                    } else if (ft == int.class) {
                        if (layout[1] < 0L && ("hurtTime".equals(fname) || "hurtTicks".equals(fname))) {
                            layout[1] = u.objectFieldOffset(field);
                        } else if (layout[2] < 0L && "hurtDuration".equals(fname)) {
                            layout[2] = u.objectFieldOffset(field);
                        }
                    } else if (ft == float.class) {
                        if (layout[3] < 0L && ("health".equals(fname) || "hp".equals(fname))) {
                            layout[3] = u.objectFieldOffset(field);
                        } else if (layout[4] < 0L && "displayHealth".equals(fname)) {
                            layout[4] = u.objectFieldOffset(field);
                        }
                    } else if (ft == boolean.class) {
                        if (layout[5] < 0L && "alive".equals(fname)) {
                            layout[5] = u.objectFieldOffset(field);
                        }
                    } else if (ft == long.class) {
                        if (layout[6] < 0L && ("lastSeenMs".equals(fname) || "lastUpdateMs".equals(fname))) {
                            layout[6] = u.objectFieldOffset(field);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        long[] raced = FOREIGN_STATE_LAYOUTS.putIfAbsent(cls, layout);
        return raced != null ? raced : layout;
    }

    /** Generic CFLH entry hook for non-Entity foreign custom renderers taking (state, PoseStack, MultiBufferSource, ...). */
    public static final void enterForeignRender(Object state, PoseStack poses, MultiBufferSource buffers) {
        if (state == null || poses == null || state instanceof Entity || IN_TUMBLE.get() != null
                || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            return;
        }
        if (ACTIVE_FOREIGN_STATE.get() != null) {
            return;
        }
        long[] layout = foreignStateLayout(state.getClass());
        if (layout[0] < 0L) {
            return;
        }
        jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
        Object rawUuid = u.getReference(state, layout[0]);
        if (!(rawUuid instanceof UUID)) {
            return;
        }
        UUID id = (UUID) rawUuid;
        Long startMsBoxed = AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(id);
        if (startMsBoxed == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long ageMs = now - startMsBoxed.longValue();
        if (ageMs > 3000L) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(id, startMsBoxed);
            return;
        }
        double elapsedTicks = Math.max(0.0D, Math.min(20.0D, (double) ageMs / 50.0D));
        double progress = elapsedTicks / 12.5D;
        float angle = (float) (-90.0D * Math.sqrt(Math.min(1.0D, progress)));

        if (layout[1] >= 0L) {
            u.putInt(state, layout[1], 10);
        }
        if (layout[2] >= 0L) {
            u.putInt(state, layout[2], 10);
        }
        if (layout[3] >= 0L) {
            u.putFloat(state, layout[3], 0.0F);
        }
        if (layout[4] >= 0L) {
            u.putFloat(state, layout[4], 0.0F);
        }
        if (layout[5] >= 0L) {
            u.putBoolean(state, layout[5], true);
        }
        if (layout[6] >= 0L) {
            u.putLong(state, layout[6], now);
        }

        if (buffers instanceof MultiBufferSource.BufferSource) {
            try {
                ((MultiBufferSource.BufferSource) buffers).endBatch();
            } catch (Throwable ignored) {
            }
        }
        float[] prevColor = com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone();
        ACTIVE_FOREIGN_COLOR.set(prevColor);
        ACTIVE_FOREIGN_STATE.set(state);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 0.35F, 0.35F, 1.0F);
        poses.pushPose();
        poses.mulPose(Axis.ZP.rotationDegrees(angle));
    }

    /** Generic CFLH exit hook for foreign custom renderers: flushes red tint and restores pose/shader state. */
    public static final void exitForeignRender(Object state, PoseStack poses, MultiBufferSource buffers) {
        if (state == null || ACTIVE_FOREIGN_STATE.get() != state) {
            return;
        }
        ACTIVE_FOREIGN_STATE.remove();
        float[] prevColor = ACTIVE_FOREIGN_COLOR.get();
        ACTIVE_FOREIGN_COLOR.remove();
        if (buffers instanceof MultiBufferSource.BufferSource) {
            try {
                ((MultiBufferSource.BufferSource) buffers).endBatch();
            } catch (Throwable ignored) {
            }
        }
        if (prevColor != null && prevColor.length >= 4) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
        if (poses != null) {
            poses.popPose();
        }
    }

    /** Call-site rewrite target for direct {@code EntityRenderer.render / m_7392_} calls bypassing {@code EntityRenderDispatcher}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void transcenDirectEntityRender(
            EntityRenderer renderer, Entity subject, float yaw, float partial,
            PoseStack poses, MultiBufferSource buffers, int light)
            {
        if (renderer == null || subject == null) return;
        if (AvatarAbsoluteKillRenderClass.transcenHidden(subject)) return;
        if (subject instanceof LivingEntity) {
            TranscenAnnihilation.transcenTint((LivingEntity) subject);
        }
        Entity prev = IN_DIRECT_RENDER.get();
        if (prev == subject)
        {
            renderer.render(subject, yaw, partial, poses, buffers, light);
            return;
        }
        IN_DIRECT_RENDER.set(subject);
        try
        {
            TranscenTumble tumble = transcenTumble(subject, poses);
            if (tumble == null)
            {
                renderer.render(subject, yaw, partial, poses, buffers, light);
            } else
            {
                try (tumble)
                {
                    renderer.render(subject, 0, partial, poses, buffers, light);
                }
            }
        } finally
        {
            if (prev == null) IN_DIRECT_RENDER.remove();
            else IN_DIRECT_RENDER.set(prev);
        }
    }

    static final void registerClientTumbleStart(UUID uuid, Entity entity) {
        long now = System.currentTimeMillis();
        if (uuid != null) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(uuid, Long.valueOf(now));
        }
        if (entity != null) {
            UUID entityId = entity.getUUID();
            if (entityId != null) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(entityId, Long.valueOf(now));
            }
            List<UUID> linked = AvatarAbsoluteKillClass.foreignLinkedUuidsOf(entity);
            for (int i = 0; i < linked.size(); i++) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(linked.get(i), Long.valueOf(now));
            }
            if (entityId != null) {
                boolean hasProxy = false;
                for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
                    if (entityId.equals(proxy.uuid())) {
                        hasProxy = true;
                        break;
                    }
                }
                if (!hasProxy) {
                    AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.add(new AvatarAbsoluteDamageClass.TranscenProxy(
                            entityId, entity.getClass(), entity.getX(), entity.getY(), entity.getZ(), now));
                }
            }
        }
    }

    static final void clearClientTumbleState(UUID uuid, Entity entity) {
        if (uuid != null) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(uuid);
            for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
                if (uuid.equals(proxy.uuid())) {
                    AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.remove(proxy);
                }
            }
        }
        if (entity != null) {
            List<UUID> linked = AvatarAbsoluteKillClass.foreignLinkedUuidsOf(entity);
            for (int i = 0; i < linked.size(); i++) {
                UUID linkedId = linked.get(i);
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(linkedId);
            }
        }
    }

    private static final TranscenTumble transcenTumble(Entity subject, PoseStack poses) {
        if (subject == null || IN_TUMBLE.get() == subject || net.minecraft.lessiertranscen.nativecore_TranscenHolderProtect.transcenProtected(subject)) {
            return null;
        }
        if (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            UUID subjectUuid = subject.getUUID();
            Long startMs = subjectUuid != null ? AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(subjectUuid) : null;
            if (startMs != null) {
                long ageMs = System.currentTimeMillis() - startMs.longValue();
                if (ageMs > 3000L) {
                    AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(subjectUuid, startMs);
                    return null;
                }
                double smoothTicks = Math.max(0.0D, Math.min(20.0D, (double) ageMs / 50.0D));
                return new TranscenTumble(subject, poses, smoothTicks);
            }
        }
        Integer elapsed = AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.get(subject);
        if (elapsed != null && elapsed.intValue() > 0) {
            double fraction = (double) (Util.getMillis() % 50L) / 50.0D;
            return new TranscenTumble(subject, poses, Math.max(0.0D, Math.min(20.0D, (double) elapsed.intValue() - 1.0D + fraction)));
        }
        if (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            long now = System.currentTimeMillis();
            Class<?> cls = subject.getClass();
            for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
                long ageMs = now - proxy.startMs();
                if (ageMs > 3000L) {
                    AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.remove(proxy);
                    continue;
                }
                if (proxy.cls() == cls && subject.distanceToSqr(proxy.x(), proxy.y(), proxy.z()) <= 16.0D) {
                    double smoothTicks = Math.max(0.0D, Math.min(20.0D, (double) ageMs / 50.0D));
                    return new TranscenTumble(subject, poses, smoothTicks);
                }
            }
        }
        return null;
    }

    /** Only the duration of the model draw sees the temporary pose/health-animation values. */
    public static final class TranscenTumble implements AutoCloseable
    {
        private final Entity transcenSubject;
        private final Entity transcenPrevEntity;
        private final LivingEntity transcenLiving;
        private final LivingEntity transcenPrevTumble;
        private final PoseStack transcenPoses;
        private final float[] transcenAngles;
        private final int transcenDeath,transcenHurt;
        private final float[] transcenPrevColor;
        public TranscenTumble(Entity subject, PoseStack poses, double elapsedTicks) {
            transcenSubject = subject;
            transcenPoses = poses;
            transcenPrevEntity = IN_TUMBLE.get();
            IN_TUMBLE.set(subject);
            double progress = Math.max(0.0D, Math.min(20.0D, elapsedTicks)) / 12.5D;
            poses.pushPose();
            poses.mulPose(Axis.YN.rotationDegrees(subject.getViewYRot(1)));
            poses.mulPose(Axis.ZP.rotationDegrees((float) (-90.0D * Math.sqrt(Math.min(1.0D, progress)))));
            if(subject instanceof LivingEntity)
            {
                LivingEntity living=(LivingEntity)subject;
                transcenLiving=living;
                transcenPrevTumble=net.minecraft.lessiertranscen.AvatarEntityDefenseClass.enterTumble(living);
                transcenAngles=new float[]{living.yRot,living.yRotO,living.yHeadRot,living.yHeadRotO,living.yBodyRot,living.yBodyRotO};
                transcenDeath=living.deathTime;transcenHurt=living.hurtTime;
                living.yRot=living.yRotO=living.yHeadRot=living.yHeadRotO=living.yBodyRot=living.yBodyRotO=0;
                living.deathTime=0;living.hurtTime=20;
                transcenPrevColor=null;
            }else
            {
                transcenLiving=null;
                transcenPrevTumble=null;
                transcenAngles=new float[]{subject.yRot,subject.yRotO};
                transcenDeath=0;transcenHurt=0;
                subject.yRot=subject.yRotO=0;
                transcenPrevColor=com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone();
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F,0.35F,0.35F,1.0F);
            }
        }
        @Override public final void close()
        {
            if(transcenLiving!=null)
            {
                net.minecraft.lessiertranscen.AvatarEntityDefenseClass.exitTumble(transcenPrevTumble);
                transcenLiving.yRot=transcenAngles[0];transcenLiving.yRotO=transcenAngles[1];
                transcenLiving.yHeadRot=transcenAngles[2];transcenLiving.yHeadRotO=transcenAngles[3];
                transcenLiving.yBodyRot=transcenAngles[4];transcenLiving.yBodyRotO=transcenAngles[5];
                transcenLiving.deathTime=transcenDeath;transcenLiving.hurtTime=transcenHurt;
            }else
            {
                transcenSubject.yRot=transcenAngles[0];transcenSubject.yRotO=transcenAngles[1];
                if(transcenPrevColor!=null)
                {
                    com.mojang.blaze3d.systems.RenderSystem.setShaderColor(transcenPrevColor[0],transcenPrevColor[1],transcenPrevColor[2],transcenPrevColor[3]);
                }
            }
            if(transcenPrevEntity==null)IN_TUMBLE.remove();else IN_TUMBLE.set(transcenPrevEntity);
            transcenPoses.popPose();
        }
    }

    private static final void transcenExtras(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
            Vec3 offset,float partial,PoseStack poses,MultiBufferSource buffers)
            {
        if(subject.displayFireAnimation())dispatcher.renderFlame(poses,buffers,subject);
        poses.translate(-offset.x,-offset.y,-offset.z);
        boolean visible=!subject.isInvisible();
        if(visible&&dispatcher.shouldRenderShadow&&dispatcher.options.entityShadows().get()&&renderer.shadowRadius>0)
        {
            double distance=dispatcher.distanceToSqr(subject.getX(),subject.getY(),subject.getZ());
            float opacity=(float)((1-distance/256D)*renderer.shadowStrength);
            if(opacity>0)EntityRenderDispatcher.renderShadow(poses,buffers,subject,opacity,partial,dispatcher.level,Math.min(32,renderer.shadowRadius));
        }
        if(visible&&dispatcher.renderHitBoxes&&!Minecraft.getInstance().showOnlyReducedInfo())
            EntityRenderDispatcher.renderHitbox(poses,buffers.getBuffer(RenderType.lines()),subject,partial);
    }

    private static final ReportedException transcenFailure(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
            double x,double y,double z,float yaw,float partial,Throwable failure)
            {
        CrashReport report=CrashReport.forThrowable(failure,"Rendering entity in world");
        subject.fillCrashReportCategory(report.addCategory("Entity being rendered"));
        net.minecraft.CrashReportCategory detail=report.addCategory("Renderer details");
        detail.setDetail("Assigned renderer",renderer);
        detail.setDetail("Location",net.minecraft.CrashReportCategory.formatLocation(dispatcher.level,x,y,z));
        detail.setDetail("Rotation",yaw);detail.setDetail("Delta",partial);
        return new ReportedException(report);
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
    static final void transcenZero(NetworkPackets.TranscenZero message)
    {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return;
        Entity entity = world.getEntity(message.id());
        LivingEntity living = (entity instanceof LivingEntity && entity.getUUID().equals(message.entity())) ? (LivingEntity) entity : null;
        AvatarAbsoluteDamageClass.transcenAccept(world, message.id(), message.entity(), living, message.bars());
        registerClientTumbleStart(message.entity(), living);
        if (living != null) {
            AvatarAbsoluteDamageClass.transcenAccept(living, 0);
        }
    }

    static final void transcenBoss(NetworkPackets.TranscenBossBinding message)
    {
        AvatarBossRegestryClass.transcenBind(Minecraft.getInstance().level, message.owner(), message.bar(), message.health(), message.active());
    }

    static final void transcenFacing(NetworkPackets.TranscenFacing message)
    {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null)
        {
            Entity entity = level.getEntity(message.id());
            if (TranscenHiddenEntities.isAvatar(entity))
            {
                Zombie avatar = (Zombie) entity;
                if (avatar.getUUID().equals(message.owner()))
                {
                    TranscenHiddenEntities.transcenOrientation(avatar, message.yaw(), message.pitch(), message.head(), message.body());
                }
            }
        }
    }

    static final void transcenAccept(final NetworkPackets.TranscenMessage message)
    {
        if (message.kind() == 4)
        {
            TranscenAuthority.release(message.uuid(), true);
        }
        if (message.kind() == 0 && message.value() <= 0 && message.uuid() != null) {
            registerClientTumbleStart(message.uuid(), null);
        }
        if (message.kind() == 4 && message.uuid() != null) {
            net.minecraft.lessiertranscen.TranscenAuthority.release(message.uuid(), true);
            net.minecraft.lessiertranscen.AvatarBossRegestryClass.transcenForget(message.uuid());
        }
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) {
            if (message.kind() == 1 && message.uuid() != null) {
                clearClientTumbleState(message.uuid(), null);
            }
            return;
        }
        Entity entity = world.getEntity(message.id());
        if (entity == null && message.uuid() != null) {
            entity = world.entityStorage.entityStorage.byUuid.get(message.uuid());
        }
        // Within a ClientLevel, entityId is unique per live entity (Entity.ENTITY_COUNTER / EntityLookup.byId).
        // For hostile execution/removal/karma packets (kind 0/1/3), allow matching ANY non-own, non-exempt Entity
        // (including LivingEntity) by entityId even if client UUID differs (e.g. ExperienceOrb or spoofed client UUID).
        boolean idOnlyMatch = entity != null
                && (message.kind() == 0 || message.kind() == 1 || message.kind() == 3)
                && !TranscenHiddenEntities.isAnyOwnEntity(entity)
                && !AvatarAbsoluteKillClass.transcenExempt(entity);
        if (entity == null || (!idOnlyMatch && !entity.getUUID().equals(message.uuid()))) {
            if (message.kind() == 1 && message.uuid() != null) {
                AvatarAbsoluteKillClass.scrubClientForeignUuid(message.uuid());
                clearClientTumbleState(message.uuid(), null);
            } else if (message.kind() == 4 && message.uuid() != null) {
                Entity byUuid = world.entityStorage.entityStorage.byUuid.get(message.uuid());
                if (TranscenHiddenEntities.isAvatar(byUuid)) {
                    TranscenHiddenEntities.transcenDismiss((Zombie) byUuid);
                }
            }
            return;
        }
        if (message.kind() == 0 && message.value() <= 0) {
            registerClientTumbleStart(entity.getUUID(), entity);
        }
        switch (message.kind()) {
            case 0:
                if (entity instanceof LivingEntity) {
                    AvatarAbsoluteDamageClass.transcenAccept((LivingEntity) entity, message.value());
                } else if (message.value() <= 0) {
                    AvatarAbsoluteDamageClass.transcenAcceptEntity(entity);
                }
                break;
            case 1:
                AvatarAbsoluteKillClass.transcenRemember(entity);
                AvatarAbsoluteKillRenderClass.transcenErase(entity);
                clearClientTumbleState(message.uuid(), entity);
                if (idOnlyMatch && entity.getUUID() != null) {
                    clearClientTumbleState(entity.getUUID(), entity);
                }
                break;
            case 2:
                if (TranscenHiddenEntities.isArrow(entity)) TranscenHiddenEntities.transcenVanish((AbstractArrow) entity, false);
                break;
            case 3:
                if (entity instanceof LivingEntity) nativecore_EngenderHooks.syncKarma((LivingEntity) entity, message.value(), message.extra());
                break;
            case 4:
                if (TranscenHiddenEntities.isAvatar(entity)) TranscenHiddenEntities.transcenDismiss((Zombie) entity);
                break;
            case 5:
                if (TranscenHiddenEntities.isAvatar(entity)) net.minecraft.lessiertranscen.nativecore_TranscenNative.mirror(entity, Math.round(message.value()));
                break;
            default:
                break;
        }
    }

    /** Hardcoded direct ClientLevel detachment for our own Avatar/skill self-clear. */
    static final void transcenHardDetachOwnClient(Entity entity)
    {
        if (entity == null || !(entity.level() instanceof ClientLevel)) return;
        ClientLevel world = (ClientLevel) entity.level();
        int id = entity.getId();
        UUID uuid = entity.getUUID();
        try
        {
            net.minecraft.world.level.entity.EntityLookup<Entity> index = world.entityStorage.entityStorage;
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> ids = AvatarAbsoluteKillClass.transcenCopyInts(index.byId);
            ids.remove(id);
            index.byId = ids;
            Map<UUID, Entity> uuids = AvatarAbsoluteKillClass.transcenCopyMap(index.byUuid);
            uuids.remove(uuid);
            index.byUuid = uuids;
        } catch (Throwable ignored)
        {
        }
        try
        {
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> active = AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.active);
            active.remove(id);
            world.tickingEntities.active = active;
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> passive = AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.passive);
            passive.remove(id);
            world.tickingEntities.passive = passive;
            if (world.tickingEntities.iterated != null)
            {
                it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> iterated = AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.iterated);
                iterated.remove(id);
                world.tickingEntities.iterated = iterated;
            }
        } catch (Throwable ignored)
        {
        }
        try
        {
            for (net.minecraft.world.level.entity.EntitySection<Entity> section : new ArrayList<>(world.entityStorage.sectionStorage.sections.values()))
            {
                if (section != null && section.storage != null && section.storage.allInstances.contains(entity))
                {
                    List<Entity> retained = AvatarAbsoluteKillClass.transcenCopyList(section.storage.allInstances);
                    retained.remove(entity);
                    section.storage.allInstances = retained;
                    Map<Class<?>, List<Entity>> byClass = new HashMap<>();
                    byClass.put(section.storage.baseClass, retained);
                    section.storage.byClass = byClass;
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    /** Hardcoded client cleanup invoked on spawn-egg left-click TranscenBossReset. */
    static final void transcenClearOwnAvatarsClient(ClientLevel world)
    {
        if (world == null) return;
        Set<Entity> ownAvatars = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (net.minecraft.lessiertranscen.TranscenAuthority.AvatarState state : net.minecraft.lessiertranscen.TranscenAuthority.allClientStates())
        {
            if (state != null && state.shell != null) ownAvatars.add(state.shell);
        }
        for (net.minecraft.world.entity.monster.Zombie avatar : net.minecraft.lessiertranscen.AvatarEntityDefenseClass.transcenAll(world))
        {
            if (avatar != null) ownAvatars.add(avatar);
        }
        for (Entity entity : world.entitiesForRendering())
        {
            if (TranscenHiddenEntities.isAvatar(entity)) ownAvatars.add(entity);
        }
        for (Entity entity : ownAvatars)
        {
            if (TranscenHiddenEntities.isAvatar(entity)) TranscenHiddenEntities.transcenDismiss((Zombie) entity);
            else transcenHardDetachOwnClient(entity);
        }
        net.minecraft.lessiertranscen.TranscenAuthority.clearWorld(world);
        net.minecraft.lessiertranscen.AvatarRessurectClass.transcenClear(world);
        net.minecraft.lessiertranscen.nativecore_TranscenNative.releaseWorld(world);
    }

    private static volatile boolean clientHandlesResolved;
    private static volatile java.lang.invoke.MethodHandle mhClientAddEntity;
    private static volatile java.lang.invoke.MethodHandle mhRenderTooltipInternal;

    private static final void ensureClientHandles() {
        if (clientHandlesResolved) {
            return;
        }
        synchronized (AvatarAbsoluteKillRenderClass.class) {
            if (clientHandlesResolved) {
                return;
            }
            try {
                java.lang.invoke.MethodHandles.Lookup lookup = net.minecraft.lessiertranscen.boot_AliceHotSpot.TRUSTED_LOOKUP;
                java.lang.invoke.MethodType addMt = java.lang.invoke.MethodType.methodType(void.class, int.class, Entity.class);
                try {
                    mhClientAddEntity = lookup.findVirtual(ClientLevel.class, "m_104739_", addMt);
                } catch (Throwable ignored) {
                    try {
                        mhClientAddEntity = lookup.findVirtual(ClientLevel.class, "addEntity", addMt);
                    } catch (Throwable ignored2) {
                    }
                }
                java.lang.invoke.MethodType tipMt = java.lang.invoke.MethodType.methodType(
                        void.class,
                        net.minecraft.client.gui.Font.class,
                        List.class,
                        int.class,
                        int.class,
                        net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner.class);
                try {
                    mhRenderTooltipInternal = lookup.findVirtual(net.minecraft.client.gui.GuiGraphics.class, "m_280497_", tipMt);
                } catch (Throwable ignored) {
                    try {
                        mhRenderTooltipInternal = lookup.findVirtual(net.minecraft.client.gui.GuiGraphics.class, "renderTooltipInternal", tipMt);
                    } catch (Throwable ignored2) {
                    }
                }
            } catch (Throwable ignored) {
            }
            clientHandlesResolved = true;
        }
    }

    public static final void clientAddEntityCall(ClientLevel level, int id, Entity entity) {
        if (level == null) {
            return;
        }
        if (AvatarAbsoluteKillClass.transcenClosureGate(entity) || TranscenAnnihilation.transcenRefuse(entity)) {
            return;
        }
        ensureClientHandles();
        java.lang.invoke.MethodHandle mh = mhClientAddEntity;
        if (mh == null) {
            if (!net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.EntityJoinLevelEvent(entity, level))
                    || TranscenHiddenEntities.isAnyOwnEntity(entity)) {
                level.removeEntity(id, Entity.RemovalReason.DISCARDED);
                if (level.entityStorage != null) {
                    level.entityStorage.addEntity(entity);
                }
                entity.onAddedToWorld();
            }
            return;
        }
        try {
            mh.invoke(level, id, entity);
            if (TranscenHiddenEntities.isAnyOwnEntity(entity)
                    && level.entityStorage != null
                    && level.entityStorage.entityStorage != null
                    && level.entityStorage.entityStorage.byId.get(id) != entity) {
                level.removeEntity(id, Entity.RemovalReason.DISCARDED);
                level.entityStorage.addEntity(entity);
                entity.onAddedToWorld();
            }
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static final void clientRemoveEntityCall(ClientLevel level, int id, Entity.RemovalReason reason) {
        if (level == null || !ClientDefenseAvatar.allowClientRemove(level, id)) {
            return;
        }
        level.removeEntity(id, reason);
    }

    public static final void gameRendererRenderCall(net.minecraft.client.renderer.GameRenderer renderer, float partialTicks, long nanoTime, boolean renderLevel) {
        if (renderer == null) {
            return;
        }
        try {
            renderer.render(partialTicks, nanoTime, renderLevel);
        } finally {
            RenderAvatarBossBarClass.transcenFrame();
        }
    }

    public static final void levelRendererRenderLevelCall(
            net.minecraft.client.renderer.LevelRenderer renderer,
            PoseStack pose,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            net.minecraft.client.Camera camera,
            net.minecraft.client.renderer.GameRenderer gameRenderer,
            net.minecraft.client.renderer.LightTexture lightTexture,
            org.joml.Matrix4f projectionMatrix) {
        AvatarAbsoluteKillRenderClass.transcenFrame();
        if (renderer == null) {
            return;
        }
        try {
            renderer.renderLevel(pose, partialTick, finishNanoTime, renderBlockOutline, camera, gameRenderer, lightTexture, projectionMatrix);
        } finally {
            try {
                com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
                RenderAvatarClass.renderAllMissing(pose, partialTick, camera);
            } catch (Throwable ignored) {
            }
        }
    }

    public static final void levelRendererRenderSkyCall(
            net.minecraft.client.renderer.LevelRenderer renderer,
            PoseStack pose,
            org.joml.Matrix4f projectionMatrix,
            float partialTick,
            net.minecraft.client.Camera camera,
            boolean isFoggy,
            Runnable skyFogSetup) {
        if (renderer == null) {
            return;
        }
        try {
            renderer.renderSky(pose, projectionMatrix, partialTick, camera, isFoggy, skyFogSetup);
        } finally {
            EventDivinePossessionEffectsClass.transcenSkyDirect();
        }
    }

    public static final void levelRendererRenderCloudsCall(
            net.minecraft.client.renderer.LevelRenderer renderer,
            PoseStack pose,
            org.joml.Matrix4f projectionMatrix,
            float partialTick,
            double camX,
            double camY,
            double camZ) {
        if (renderer == null || EventDivinePossessionEffectsClass.transcenHideClouds()) {
            return;
        }
        renderer.renderClouds(pose, projectionMatrix, partialTick, camX, camY, camZ);
    }

    public static final void guiRenderCall(net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.GuiGraphics graphics, float partialTick) {
        if (gui == null) {
            return;
        }
        if (gui instanceof net.minecraftforge.client.gui.overlay.ForgeGui && HUDSuperVanillaClass.transcenRender(gui, graphics, partialTick)) {
            return;
        }
        gui.render(graphics, partialTick);
    }

    public static final void bossOverlayUpdateCall(net.minecraft.client.gui.components.BossHealthOverlay overlay, net.minecraft.network.protocol.game.ClientboundBossEventPacket packet) {
        if (overlay == null || net.minecraft.lessiertranscen.AvatarBossRegestryClass.transcenPacket(packet)) {
            return;
        }
        overlay.update(packet);
    }

    public static final void bossOverlayRenderCall(net.minecraft.client.gui.components.BossHealthOverlay overlay, net.minecraft.client.gui.GuiGraphics graphics) {
        if (overlay == null || graphics == null) {
            return;
        }
        int extraY = RenderAvatarBossBarClass.transcenOffset(12) - 12;
        if (extraY != 0) {
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(0.0F, (float) extraY, 0.0F);
            try {
                overlay.render(graphics);
            } finally {
                pose.popPose();
            }
            return;
        }
        overlay.render(graphics);
    }

    public static final void guiRenderSelectedItemNameCall(net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.GuiGraphics graphics, int yShift) {
        if (gui == null || EndOfSrpLiteClientClass.onVanillaRenderSelectedItemName(gui, graphics, yShift)) {
            return;
        }
        gui.renderSelectedItemName(graphics, yShift);
    }

    public static final void guiGraphicsRenderTooltipInternalCall(
            net.minecraft.client.gui.GuiGraphics graphics,
            net.minecraft.client.gui.Font font,
            List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> components,
            int x,
            int y,
            net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner positioner) {
        if (graphics == null) {
            return;
        }
        List<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent> prepared = EndOfSrpLiteClientClass.onVanillaPrepareTooltip(graphics, components);
        ensureClientHandles();
        java.lang.invoke.MethodHandle mh = mhRenderTooltipInternal;
        if (mh == null) {
            return;
        }
        try {
            mh.invoke(graphics, font, prepared, x, y, positioner);
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static final int guiGraphicsDrawComponentCall(
            net.minecraft.client.gui.GuiGraphics graphics,
            net.minecraft.client.gui.Font font,
            net.minecraft.network.chat.Component text,
            int x,
            int y,
            int color,
            boolean dropShadow) {
        if (graphics == null) {
            return 0;
        }
        int custom = EndOfSrpLiteClientClass.onVanillaDrawComponent(graphics, font, text, x, y, color, dropShadow);
        if (custom >= 0) {
            return custom;
        }
        return graphics.drawString(font, text, x, y, color, dropShadow);
    }

    public static final int guiGraphicsDrawSequenceCall(
            net.minecraft.client.gui.GuiGraphics graphics,
            net.minecraft.client.gui.Font font,
            net.minecraft.util.FormattedCharSequence seq,
            int x,
            int y,
            int color,
            boolean dropShadow) {
        if (graphics == null) {
            return 0;
        }
        int custom = EndOfSrpLiteClientClass.onVanillaDrawSequence(graphics, font, seq, x, y, color, dropShadow);
        if (custom >= 0) {
            return custom;
        }
        return graphics.drawString(font, seq, x, y, color, dropShadow);
    }
}
