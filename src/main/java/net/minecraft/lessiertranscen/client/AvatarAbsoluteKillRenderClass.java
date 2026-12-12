package net.minecraft.lessiertranscen.client;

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
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass;
import net.minecraft.lessiertranscen.entity.AvatarAbsoluteDamageClass;
import net.minecraft.lessiertranscen.nativecore.EngenderHooks;
import net.minecraft.lessiertranscen.network.NetworkPackets;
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
    private static long transcenFrameAt;private static Object transcenConnection;private static ClientLevel transcenWorld;private static int transcenCursor,transcenTicks;
    public static final void transcenAccept(NetworkPackets.TranscenSeal packet)
    {
        ClientLevel world=Minecraft.getInstance().level;if(world==null||!world.dimension().location().equals(packet.world()))return;
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);transcenWorld=world;
        // Visibility is constrained immediately; batch structural retirement on the next frame.
        TRANSCEN_SEALS.put(packet.target(),new TranscenSeal(packet.root(),packet.id(),packet.target()));TRANSCEN_ROOTS.add(packet.root());TRANSCEN_ROOT_INDEX.put(packet.target(),packet.root());
    }
    private static final void transcenSealLocal(Entity entity)
    {
        if(AvatarAbsoluteKillClass.transcenExempt(entity))return;Object connection=Minecraft.getInstance().getConnection();
        transcenSession(connection);
        TRANSCEN_SEALS.putIfAbsent(entity.getUUID(),new TranscenSeal(entity.getUUID(),entity.getId(),entity.getUUID()));UUID root=TRANSCEN_SEALS.get(entity.getUUID()).root();TRANSCEN_ROOTS.add(root);TRANSCEN_ROOT_INDEX.put(entity.getUUID(),root);TRANSCEN_WITNESSES.put(entity.getUUID(),new java.lang.ref.WeakReference<>(entity));
    }
    private static final void transcenSession(Object connection)
    {if(connection!=transcenConnection)
    {transcenClear();transcenConnection=connection;}}
    public static final UUID transcenRoot(UUID id)
    {UUID root=TRANSCEN_ROOT_INDEX.get(id);return root!=null?root:TRANSCEN_ROOTS.contains(id)?id:null;}
    public static final boolean transcenHidden(Entity entity) {
        if (entity == null || TRANSCEN_SEALS.isEmpty()) return false;
        UUID id = entity.getUUID();
        return id != null && TRANSCEN_SEALS.containsKey(id) && !AvatarAbsoluteKillClass.transcenExempt(entity);
    }
    @SubscribeEvent public static final void transcenTick(TickEvent.ClientTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;transcenFrame();
    }
    public static final void transcenFrame()
    {
        RenderAvatarClass.beginFrame();
        ClientDefenseAvatar.onClientRenderFrame();
        long now=System.nanoTime();if(now-transcenFrameAt<50_000_000L)return;transcenFrameAt=now;
        EventDivinePossessionEffectsClass.transcenTickDirect();
        AvatarAbsoluteKillClass.tickClientScrub();
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);
        ClientLevel world=Minecraft.getInstance().level;transcenWorld=world;
        if(world==null||TRANSCEN_SEALS.isEmpty())return;transcenTicks++;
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
        AvatarAbsoluteKillRenderClass.transcenEraseBatch(world,stale);
        List<Entity> witnesses=new ArrayList<>();
        Iterator<java.lang.ref.WeakReference<Entity>> witnessIterator=TRANSCEN_WITNESSES.values().iterator();
        while(witnessIterator.hasNext())
        {
            Entity entity=witnessIterator.next().get();
            if(entity==null)witnessIterator.remove();
            else witnesses.add(entity);
        }
        if(transcenTicks%20==0)for(Entity entity:witnesses)AvatarAbsoluteKillClass.transcenRenderOwners(entity);
        AvatarAbsoluteKillClass.transcenScan(witnesses,16);
        if(transcenTicks%20==0)
        {
            Map<UUID,Integer> masks=new HashMap<>();for(UUID id:selected.keySet())masks.put(id,31);
            for(Entity entity:world.entityStorage.entityStorage.byUuid.values())clearMaskBit(entity,1,masks);
            for(Entity entity:world.entityStorage.entityStorage.byId.values())clearMaskBit(entity,1,masks);
            for(Entity entity:world.tickingEntities.active.values())clearMaskBit(entity,2,masks);
            for(Entity entity:world.tickingEntities.passive.values())clearMaskBit(entity,2,masks);
            if(world.tickingEntities.iterated!=null)
            {for(Entity entity:world.tickingEntities.iterated.values())clearMaskBit(entity,2,masks);}
            for(net.minecraft.world.level.entity.EntitySection<Entity> section:world.entityStorage.sectionStorage.sections.values())
            {for(Entity entity:section.storage.allInstances)clearMaskBit(entity,4,masks);}
            for(net.minecraftforge.entity.PartEntity<?> part:world.partEntities.values())clearMaskBit(part.getParent(),8,masks);
            for(TranscenSeal seal:seals)NetworkPackets.transcenReceipt(seal.root(),seal.target(),masks.get(seal.target()));
        }
    }
    public static final void transcenClear()
    {TRANSCEN_SEALS.clear();TRANSCEN_WITNESSES.clear();TRANSCEN_ROOTS.clear();TRANSCEN_ROOT_INDEX.clear();AvatarAbsoluteDamageClass.transcenClearClientSeverance();transcenWorld=null;transcenConnection=null;transcenFrameAt=0;transcenCursor=transcenTicks=0;TranscenAnnihilation.transcenClear(true);AvatarAbsoluteKillClass.transcenReset();}

    public static final void transcenEraseDueLevel(net.minecraft.world.level.Level world,java.util.Collection<Entity> due)
    {
        if(world instanceof ClientLevel&&!due.isEmpty())
        {
            transcenEraseBatch((ClientLevel)world,due);
        }
    }

    public static final void transcenClientDirectErase(Entity entity)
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

    public static final boolean transcenClientPresent(Entity entity)
    {
        if(entity.level() instanceof ClientLevel)
        {
            ClientLevel world=(ClientLevel)entity.level();
            return world.entityStorage.entityStorage.byId.get(entity.getId())==entity
                    ||world.entityStorage.entityStorage.byUuid.get(entity.getUUID())==entity;
        }
        return entity.isAddedToWorld;
    }

    public static final Entity transcenClientAnnihilationLookup(net.minecraft.resources.ResourceLocation dimension,UUID uuid)
    {
        ClientLevel world=Minecraft.getInstance().level;
        if(world==null||!world.dimension().location().equals(dimension))return null;
        return world.entityStorage.entityStorage.byUuid.get(uuid);
    }

    public static final boolean transcenClientMatchesDimension(net.minecraft.resources.ResourceLocation dimension)
    {
        ClientLevel world=Minecraft.getInstance().level;
        return world!=null&&world.dimension().location().equals(dimension);
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
    public static final void transcenErase(Entity subject)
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
        for(Entity subject:subjects)if(subject.level()==world&&!net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass.transcenExempt(subject))
        {erased.add(subject);AvatarAbsoluteKillRenderClass.transcenSealLocal(subject);}
        if(erased.isEmpty())return;
        try(AvatarAbsoluteKillClass.TranscenFinalization transaction=net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass.transcenFinalization(erased))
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
            {net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass.transcenFailure("client iterated table rejects direct removal",failure);}
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> iterated=AvatarAbsoluteKillClass.transcenCopyInts(world.tickingEntities.iterated);removeErasedEntities(iterated.values(),erased);world.tickingEntities.iterated=iterated;
        }
        index.byId=ids;index.byUuid=uuids;world.tickingEntities.active=ticks;world.tickingEntities.passive=passive;world.partEntities=parts;
        for(net.minecraft.world.level.entity.EntitySection<Entity> section:new java.util.ArrayList<>(world.entityStorage.sectionStorage.sections.values()))
        {
            List<Entity> retained=AvatarAbsoluteKillClass.transcenCopyList(section.storage.allInstances);removeErasedEntities(retained,erased);
            section.storage.allInstances=retained;Map<Class<?>,List<Entity>> classes=new HashMap<>();classes.put(section.storage.baseClass,retained);section.storage.byClass=classes;
        }
        java.util.Set<Class<?>> neutered=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(Entity subject:erased)
        {
            net.minecraft.lessiertranscen.entity.AvatarAbsoluteDamageClass.transcenScheduleRemove(subject.getUUID());
            Class<?> subjectClass=subject.getClass();
            if((subjectClass.isHidden()||net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenActive)&&neutered.add(subjectClass))
            {
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(subjectClass);
            }
            net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass.scrubImmediateForVictim(subject);
            net.minecraft.lessiertranscen.entity.AvatarKillselfClass.transcenRetire(subject);AvatarAbsoluteKillClass.transcenDeepErase(subject);AvatarAbsoluteKillClass.transcenInvalidate(subject);
        }
        }
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
/** Call-site rewrite target for {@code EntityRenderDispatcher.shouldRender}: protected avatars and tumbling victims always render. */
    public static final <E extends Entity> boolean transcenShouldRenderCall(EntityRenderDispatcher dispatcher, E subject,
            net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z)
            {
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureAvatarKlass(subject);
        if (net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenProtected(subject)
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
                hurt || net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.isActivelyTumbling());
    }

    /** Call-site rewrite target for {@code LivingEntityRenderer.getOverlayCoords / m_115338_}. */
    public static final int transcenOverlayCoordsCall(LivingEntity entity, float whiteOverlayProgress)
    {
        if (ClientDefenseAvatar.shouldForceCleanOverlay(entity))
        {
            return ClientDefenseAvatar.CLEAN_OVERLAY;
        }
        if (net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.isTumbling(entity))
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
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.ensureAvatarKlass(subject);
        if(net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenProtected(subject)
                ||AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.containsKey(subject))
                {
            transcenRender(dispatcher,subject,x,y,z,yaw,partial,poses,buffers,light);
            return;
        }
        dispatcher.render(subject,x,y,z,yaw,partial,poses,buffers,light);
    }

    // This entry is inlined into the vanilla dispatcher. Both actual render invocations stay here.
    @SuppressWarnings("unchecked")
    public static final <E extends Entity> void transcenRender(EntityRenderDispatcher dispatcher,E subject,
            double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light)
            {
        if(AvatarAbsoluteKillRenderClass.transcenHidden(subject))return;
        ClientDefenseAvatar.sanitizeBeforeDraw(subject);
        EntityRenderer<? super E> renderer=dispatcher.getRenderer(subject);
        if(net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenProtected(subject)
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

    public static final TranscenTumble transcenTumble(Entity subject,PoseStack poses)
    {
        if(subject==null||IN_TUMBLE.get()==subject||net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenProtected(subject))return null;
        Integer elapsed=AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.get(subject);
        if(elapsed!=null&&elapsed>0)return new TranscenTumble(subject,poses,elapsed);
        if(!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty())
        {
            Long startMs=AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(subject.getUUID());
            if(startMs!=null)
            {
                long ageMs=System.currentTimeMillis()-startMs;
                if(ageMs>2500L)
                {AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(subject.getUUID(),startMs);return null;}
                int ticks=Math.max(1,Math.min(20,(int)(ageMs/50L)+1));
                return new TranscenTumble(subject,poses,ticks);
            }
        }
        if(!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty())
        {
            long now=System.currentTimeMillis();
            Class<?> cls=subject.getClass();
            for(AvatarAbsoluteDamageClass.TranscenProxy proxy:AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES)
            {
                long ageMs=now-proxy.startMs();
                if(ageMs>2500L)
                {AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.remove(proxy);continue;}
                if(proxy.cls()==cls&&subject.distanceToSqr(proxy.x(),proxy.y(),proxy.z())<=16.0D)
                {
                    int ticks=Math.max(1,Math.min(20,(int)(ageMs/50L)+1));
                    return new TranscenTumble(subject,poses,ticks);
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
        public TranscenTumble(Entity subject,PoseStack poses,int elapsed)
        {
            transcenSubject=subject;transcenPoses=poses;
            transcenPrevEntity=IN_TUMBLE.get();IN_TUMBLE.set(subject);
            double fraction=(Util.getMillis()%50L)/50D;
            double progress=Math.max(0,Math.min(20,elapsed)-1+fraction)/12.5D;
            poses.pushPose();
            poses.mulPose(Axis.YN.rotationDegrees(subject.getViewYRot(1)));
            poses.mulPose(Axis.ZP.rotationDegrees((float)(-90*Math.sqrt(Math.min(1,progress)))));
            if(subject instanceof LivingEntity)
            {
                LivingEntity living=(LivingEntity)subject;
                transcenLiving=living;
                transcenPrevTumble=net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.enterTumble(living);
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
                net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.exitTumble(transcenPrevTumble);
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
    public static final void transcenZero(NetworkPackets.TranscenZero message)
    {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return;
        Entity entity = world.getEntity(message.id());
        LivingEntity living = (entity instanceof LivingEntity && entity.getUUID().equals(message.entity())) ? (LivingEntity) entity : null;
        AvatarAbsoluteDamageClass.transcenAccept(world, message.id(), message.entity(), living, message.bars());
        if (message.entity() != null) AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(message.entity(), System.currentTimeMillis());
        if (living != null)
        {
            AvatarAbsoluteDamageClass.transcenAccept(living, 0);
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.add(new AvatarAbsoluteDamageClass.TranscenProxy(living.getUUID(), living.getClass(), living.getX(), living.getY(), living.getZ(), System.currentTimeMillis()));
        }
    }

    public static final void transcenBoss(NetworkPackets.TranscenBossBinding message)
    {
        AvatarBossRegestryClass.transcenBind(Minecraft.getInstance().level, message.owner(), message.bar(), message.health(), message.active());
    }

    public static final void transcenFacing(NetworkPackets.TranscenFacing message)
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

    public static final void transcenAccept(final NetworkPackets.TranscenMessage message)
    {
        if (message.kind() == 4)
        {
            TranscenAuthority.release(message.uuid(), true);
        }
        if (message.kind() == 0 && message.value() <= 0 && message.uuid() != null)
        {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(message.uuid(), System.currentTimeMillis());
        } else if (message.kind() == 1 && message.uuid() != null)
        {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.remove(message.uuid());
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.removeIf(new java.util.function.Predicate<AvatarAbsoluteDamageClass.TranscenProxy>()
            {
                @Override
                public final boolean test(AvatarAbsoluteDamageClass.TranscenProxy proxy)
                {
                    return message.uuid().equals(proxy.uuid());
                }
            });
        }
        if (message.kind() == 4 && message.uuid() != null)
        {
            net.minecraft.lessiertranscen.entity.TranscenAuthority.release(message.uuid(), true);
            net.minecraft.lessiertranscen.entity.AvatarBossRegestryClass.transcenForget(message.uuid());
        }
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return;
        Entity entity = world.getEntity(message.id());
        if (entity == null || !entity.getUUID().equals(message.uuid()))
        {
            if (message.kind() == 4 && message.uuid() != null)
            {
                Entity byUuid = world.entityStorage.entityStorage.byUuid.get(message.uuid());
                if (TranscenHiddenEntities.isAvatar(byUuid)) TranscenHiddenEntities.transcenDismiss((Zombie) byUuid);
            }
            return;
        }
        switch (message.kind())
        {
            case 0:
                if (entity instanceof LivingEntity) AvatarAbsoluteDamageClass.transcenAccept((LivingEntity) entity, message.value());
                else if (message.value() <= 0) AvatarAbsoluteDamageClass.transcenAcceptEntity(entity);
                if (message.value() <= 0) AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.add(new AvatarAbsoluteDamageClass.TranscenProxy(entity.getUUID(), entity.getClass(), entity.getX(), entity.getY(), entity.getZ(), System.currentTimeMillis()));
                break;
            case 1:
                AvatarAbsoluteKillClass.transcenRemember(entity);
                AvatarAbsoluteKillRenderClass.transcenErase(entity);
                break;
            case 2:
                if (TranscenHiddenEntities.isArrow(entity)) TranscenHiddenEntities.transcenVanish((AbstractArrow) entity, false);
                break;
            case 3:
                if (entity instanceof LivingEntity) EngenderHooks.syncKarma((LivingEntity) entity, message.value(), message.extra());
                break;
            case 4:
                if (TranscenHiddenEntities.isAvatar(entity)) TranscenHiddenEntities.transcenDismiss((Zombie) entity);
                break;
            case 5:
                if (TranscenHiddenEntities.isAvatar(entity)) net.minecraft.lessiertranscen.nativecore.TranscenNative.mirror(entity, Math.round(message.value()));
                break;
            default:
                break;
        }
    }

    /** Hardcoded direct ClientLevel detachment for our own Avatar/skill self-clear. */
    public static final void transcenHardDetachOwnClient(Entity entity)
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
    public static final void transcenClearOwnAvatarsClient(ClientLevel world)
    {
        if (world == null) return;
        Set<Entity> ownAvatars = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (net.minecraft.lessiertranscen.entity.TranscenAuthority.AvatarState state : net.minecraft.lessiertranscen.entity.TranscenAuthority.allClientStates())
        {
            if (state != null && state.shell != null) ownAvatars.add(state.shell);
        }
        for (net.minecraft.world.entity.monster.Zombie avatar : net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass.transcenAll(world))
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
        net.minecraft.lessiertranscen.entity.TranscenAuthority.clearWorld(world);
        net.minecraft.lessiertranscen.entity.AvatarRessurectClass.transcenClear(world);
        net.minecraft.lessiertranscen.nativecore.TranscenNative.releaseWorld(world);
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
                java.lang.invoke.MethodHandles.Lookup lookup = net.minecraft.lessiertranscen.boot.AliceHotSpot.trustedLookup();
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
            return;
        }
        try {
            mh.invoke(level, id, entity);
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
        if (overlay == null || net.minecraft.lessiertranscen.entity.AvatarBossRegestryClass.transcenPacket(packet)) {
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
