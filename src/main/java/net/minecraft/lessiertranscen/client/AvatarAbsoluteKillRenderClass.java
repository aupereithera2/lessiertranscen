package net.minecraft.lessiertranscen.client;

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
    static final void transcenSealLocal(Entity entity)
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
    public static final boolean transcenHidden(Entity entity)
    {return !AvatarAbsoluteKillClass.transcenExempt(entity)&&TRANSCEN_SEALS.containsKey(entity.getUUID());}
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
        AvatarAbsoluteKillClass.tickScrub();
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
    public static final void transcenEraseBatch(ClientLevel world,java.util.Collection<Entity> subjects)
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

    public static final void transcenExtras(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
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

    public static final ReportedException transcenFailure(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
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
            if (entity instanceof TranscenAvatarContract)
            {
                TranscenAvatarContract avatar = (TranscenAvatarContract) entity;
                if (avatar.transcenAsZombie().getUUID().equals(message.owner()))
                {
                    avatar.transcenOrientation(message.yaw(), message.pitch(), message.head(), message.body());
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
                public boolean test(AvatarAbsoluteDamageClass.TranscenProxy proxy)
                {
                    return message.uuid().equals(proxy.uuid());
                }
            });
        }
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return;
        Entity entity = world.getEntity(message.id());
        if (entity == null || !entity.getUUID().equals(message.uuid())) return;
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
                if (entity instanceof EntityTranscenArrowContractClass) ((EntityTranscenArrowContractClass) entity).transcenVanish(false);
                break;
            case 3:
                if (entity instanceof LivingEntity) EngenderHooks.syncKarma((LivingEntity) entity, message.value(), message.extra());
                break;
            case 4:
                if (entity instanceof TranscenAvatarContract) ((TranscenAvatarContract) entity).transcenDismiss();
                break;
            case 5:
                if (entity instanceof TranscenAvatarContract) net.minecraft.lessiertranscen.nativecore.TranscenNative.mirror(entity, Math.round(message.value()));
                break;
            default:
                break;
        }
    }
}
