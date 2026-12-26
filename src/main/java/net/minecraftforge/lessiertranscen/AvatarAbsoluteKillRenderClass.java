package net.minecraftforge.lessiertranscen;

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
    private static final Map<UUID,TranscenSeal> TRANSCEN_SEALS=new TranscenOwnMap<>();
    private static final Map<UUID,java.lang.ref.WeakReference<Entity>> TRANSCEN_WITNESSES=new TranscenOwnMap<>();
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
        warmClientTumbleClasses();
        ClientDefenseAvatar.onClientRenderFrame();
        long now=System.nanoTime();if(now-transcenFrameAt<50_000_000L)return;transcenFrameAt=now;
        boot_KlassptrAvatarClass.ensureGuardAlive();
        EventDivinePossessionEffectsClass.transcenTickDirect();
        AvatarAbsoluteKillClass.tickClientScrub();
        Object connection=Minecraft.getInstance().getConnection();transcenSession(connection);
        ClientLevel world=Minecraft.getInstance().level;transcenWorld=world;
        if (world == null || TRANSCEN_SEALS.isEmpty() || System.currentTimeMillis() > clientReconcileUntilMs) {
            return;
        }
        transcenTicks++;
        List<TranscenSeal> values=new ArrayList<>(TRANSCEN_SEALS.values());List<TranscenSeal> batch=new ArrayList<>();for(int i=0;i<Math.min(32,values.size());i++)batch.add(values.get(Math.floorMod(transcenCursor+i,values.size())));transcenCursor+=32;
        try {
            transcenReconcile(world,batch);
        } catch (Throwable t) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:transcenReconcile", t);
        }
    }
    private static volatile boolean rawScanOffsetsInit;
    private static long rawHmTableOff = -1L;
    private static long rawHmNodeValOff = -1L;
    private static long rawHmNodeNextOff = -1L;
    private static long rawAlDataOff = -1L;
    private static long rawAlSizeOff = -1L;
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Long> RAW_VALUE_ARRAY_OFF =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static final long rawFieldOffset(Class<?> cls, String name)
    {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass())
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c))
            {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && name.equals(f.getName()))
                {
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (off >= 12L) return off;
                }
            }
        }
        return -1L;
    }

    private static final void ensureRawScanOffsets()
    {
        if (rawScanOffsetsInit) return;
        synchronized (AvatarAbsoluteKillRenderClass.class)
        {
            if (rawScanOffsetsInit) return;
            try { rawHmTableOff = rawFieldOffset(HashMap.class, "table"); } catch (Throwable ignored) {}
            try {
                Class<?> nodeCls = boot_AliceHotSpot.findLoadedClass(null, "java.util.HashMap$Node");
                if (nodeCls == null) nodeCls = Class.forName("java.util.HashMap$Node");
                rawHmNodeValOff = rawFieldOffset(nodeCls, "value");
                rawHmNodeNextOff = rawFieldOffset(nodeCls, "next");
            } catch (Throwable ignored) {}
            try {
                rawAlDataOff = rawFieldOffset(ArrayList.class, "elementData");
                rawAlSizeOff = rawFieldOffset(ArrayList.class, "size");
            } catch (Throwable ignored) {}
            rawScanOffsetsInit = true;
        }
    }

    private static final long resolveFastutilValueArrayOff(Class<?> cls)
    {
        Long cached = RAW_VALUE_ARRAY_OFF.get(cls);
        if (cached != null) return cached.longValue();
        long found = -1L;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass())
        {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c))
            {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                        && f.getType() == Object[].class
                        && "value".equals(f.getName()))
                {
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (off >= 12L) { found = off; break; }
                }
            }
            if (found >= 12L) break;
        }
        RAW_VALUE_ARRAY_OFF.put(cls, Long.valueOf(found));
        return found;
    }

    private static final void forEachMapValueRaw(Object map, java.util.function.Consumer<Object> sink)
    {
        if (map == null) return;
        ensureRawScanOffsets();
        if (map instanceof HashMap && rawHmTableOff >= 12L && rawHmNodeValOff >= 12L && rawHmNodeNextOff >= 12L)
        {
            Object tableObj = boot_DirectMemory.directGetReference(map, rawHmTableOff);
            if (tableObj instanceof Object[])
            {
                Object[] table = (Object[]) tableObj;
                for (int i = 0; i < table.length; i++)
                {
                    Object node = table[i];
                    int guard = 0;
                    while (node != null && guard++ < 4096)
                    {
                        Object val = boot_DirectMemory.directGetReference(node, rawHmNodeValOff);
                        if (val != null) sink.accept(val);
                        node = boot_DirectMemory.directGetReference(node, rawHmNodeNextOff);
                    }
                }
                return;
            }
        }
        long valArrOff = resolveFastutilValueArrayOff(map.getClass());
        if (valArrOff >= 12L)
        {
            Object arrObj = boot_DirectMemory.directGetReference(map, valArrOff);
            if (arrObj instanceof Object[])
            {
                Object[] arr = (Object[]) arrObj;
                for (int i = 0; i < arr.length; i++)
                {
                    Object val = arr[i];
                    if (val != null) sink.accept(val);
                }
                return;
            }
        }
        if (map instanceof Map<?, ?>)
        {
            for (int attempt = 0; attempt < 3; attempt++)
            {
                try
                {
                    for (Object val : ((Map<?, ?>) map).values())
                    {
                        if (val != null) sink.accept(val);
                    }
                    return;
                } catch (ConcurrentModificationException ignored)
                {
                }
            }
        }
    }

    private static final void forEachListElemRaw(Object list, java.util.function.Consumer<Object> sink)
    {
        if (list == null) return;
        ensureRawScanOffsets();
        if (list instanceof ArrayList && rawAlDataOff >= 12L)
        {
            Object arrObj = boot_DirectMemory.directGetReference(list, rawAlDataOff);
            if (arrObj instanceof Object[])
            {
                Object[] arr = (Object[]) arrObj;
                int sz = rawAlSizeOff >= 12L ? boot_DirectMemory.directGetObjInt(list, rawAlSizeOff) : arr.length;
                int limit = (sz >= 0 && sz <= arr.length) ? sz : arr.length;
                for (int i = 0; i < limit; i++)
                {
                    Object val = arr[i];
                    if (val != null) sink.accept(val);
                }
                return;
            }
        }
        if (list instanceof Iterable<?>)
        {
            for (int attempt = 0; attempt < 3; attempt++)
            {
                try
                {
                    for (Object val : (Iterable<?>) list)
                    {
                        if (val != null) sink.accept(val);
                    }
                    return;
                } catch (ConcurrentModificationException ignored)
                {
                }
            }
        }
    }

    private static final void scanClientWorldEntitiesRaw(ClientLevel world, java.util.function.Consumer<Entity> sink)
    {
        if (world == null) return;
        java.util.function.Consumer<Object> entitySink = new java.util.function.Consumer<Object>()
        {
            @Override public final void accept(Object obj)
            {
                if (obj instanceof Entity) sink.accept((Entity) obj);
            }
        };
        if (world.entityStorage != null)
        {
            if (world.entityStorage.entityStorage != null)
            {
                forEachMapValueRaw(world.entityStorage.entityStorage.byId, entitySink);
                forEachMapValueRaw(world.entityStorage.entityStorage.byUuid, entitySink);
            }
            if (world.entityStorage.sectionStorage != null)
            {
                forEachMapValueRaw(world.entityStorage.sectionStorage.sections, new java.util.function.Consumer<Object>()
                {
                    @Override public final void accept(Object secObj)
                    {
                        if (secObj instanceof net.minecraft.world.level.entity.EntitySection<?>)
                        {
                            net.minecraft.world.level.entity.EntitySection<?> section =
                                    (net.minecraft.world.level.entity.EntitySection<?>) secObj;
                            if (section.storage != null)
                            {
                                forEachListElemRaw(section.storage.allInstances, entitySink);
                            }
                        }
                    }
                });
            }
        }
        if (world.tickingEntities != null)
        {
            forEachMapValueRaw(world.tickingEntities.active, entitySink);
            forEachMapValueRaw(world.tickingEntities.passive, entitySink);
            if (world.tickingEntities.iterated != null)
            {
                forEachMapValueRaw(world.tickingEntities.iterated, entitySink);
            }
        }
        forEachMapValueRaw(world.partEntities, new java.util.function.Consumer<Object>()
        {
            @Override public final void accept(Object partObj)
            {
                if (partObj instanceof net.minecraftforge.entity.PartEntity<?>)
                {
                    Entity parent = ((net.minecraftforge.entity.PartEntity<?>) partObj).getParent();
                    if (parent != null) sink.accept(parent);
                }
            }
        });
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
        // Lock-free raw backing-array scan: immune to foreign concurrent modCount CME and overridden values()/iterator().
        scanClientWorldEntitiesRaw(world, new java.util.function.Consumer<Entity>()
        {
            @Override public final void accept(Entity entity)
            {
                collectStale(entity, selected, stale);
            }
        });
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
        for(Entity subject:subjects)if(subject.level()==world&&!net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.transcenExempt(subject))
        {erased.add(subject);AvatarAbsoluteKillRenderClass.transcenSealLocal(subject);}
        if(erased.isEmpty())return;
        try(AvatarAbsoluteKillClass.TranscenFinalization transaction=net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.transcenFinalization(erased))
        {
        net.minecraft.world.level.entity.EntityLookup<Entity> index=world.entityStorage.entityStorage;
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> ids=AvatarAbsoluteKillClass.transcenFilterEntityInts(index.byId,erased);
        Map<UUID,Entity> uuids=AvatarAbsoluteKillClass.transcenFilterEntityMap(index.byUuid,erased);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> ticks=AvatarAbsoluteKillClass.transcenFilterEntityInts(world.tickingEntities.active,erased);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> passive=AvatarAbsoluteKillClass.transcenFilterEntityInts(world.tickingEntities.passive,erased);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<net.minecraftforge.entity.PartEntity<?>> parts=AvatarAbsoluteKillClass.transcenFilterPartInts(world.partEntities,erased);
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> oldIterated=world.tickingEntities.iterated;
        if(oldIterated!=null)
        {
            world.tickingEntities.iterated=AvatarAbsoluteKillClass.transcenFilterEntityInts(oldIterated,erased);
            AvatarAbsoluteKillClass.transcenRemoveErasedKeysBounded(oldIterated,erased,"client iterated table rejects direct removal");
        }
        index.byId=ids;index.byUuid=uuids;world.tickingEntities.active=ticks;world.tickingEntities.passive=passive;world.partEntities=parts;
        AvatarAbsoluteKillClass.eraseSectionsContaining(world.entityStorage.sectionStorage.sections.values(), erased);
        java.util.Set<Class<?>> neutered=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(Entity subject:erased)
        {
            net.minecraftforge.lessiertranscen.AvatarAbsoluteDamageClass.transcenScheduleRemove(subject.getUUID());
            Class<?> subjectClass=subject.getClass();
            if((subjectClass.isHidden()||net.minecraftforge.lessiertranscen.AllReturnClass.transcenActive)&&neutered.add(subjectClass))
            {
                net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterEntityClass(subjectClass);
            }
            net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.scrubImmediateForVictim(subject);
            net.minecraftforge.lessiertranscen.AvatarKillselfClass.transcenRetire(subject);AvatarAbsoluteKillClass.transcenDeepErase(subject);AvatarAbsoluteKillClass.transcenInvalidate(subject);
        }
        }
    }

    // ===== merged from AvatarAbsoluteKillRenderClass =====
    private static final boolean isClientTumbling(Entity subject) {
        if (subject == null) return false;
        if (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_TICKS.containsKey(subject)) return true;
        if (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            UUID u = subject.getUUID();
            if (u != null && AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.containsKey(u)) {
                return true;
            }
        }
        if (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            Class<?> cls = subject.getClass();
            for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
                if (proxy.cls() == cls && subject.distanceToSqr(proxy.x(), proxy.y(), proxy.z()) <= 16.0D) {
                    return true;
                }
            }
        }
        return false;
    }

/** Call-site rewrite target for {@code EntityRenderDispatcher.shouldRender}: protected avatars and tumbling victims always render. */
    public static final <E extends Entity> boolean transcenShouldRenderCall(EntityRenderDispatcher dispatcher, E subject,
            net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z)
            {
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(subject);
        if (net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenProtected(subject)
                || (!AvatarAbsoluteKillRenderClass.transcenHidden(subject) && isClientTumbling(subject)))
                {
            return true;
        }
        return dispatcher.shouldRender(subject, frustum, x, y, z);
    }

    /** Call-site rewrite target for {@code OverlayTexture.v(boolean) / m_118096_}. */
    public static final int transcenOverlayVCall(boolean hurt)
    {
        return net.minecraft.client.renderer.texture.OverlayTexture.v(
                hurt || net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.isActivelyTumbling());
    }

    /** Call-site rewrite target for {@code LivingEntityRenderer.getOverlayCoords / m_115338_}. */
    public static final int transcenOverlayCoordsCall(LivingEntity entity, float whiteOverlayProgress)
    {
        if (ClientDefenseAvatar.shouldForceCleanOverlay(entity))
        {
            return ClientDefenseAvatar.CLEAN_OVERLAY;
        }
        if (net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.isTumbling(entity))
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
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(subject);
        if(net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenProtected(subject)
                ||isClientTumbling(subject))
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
        if(net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenProtected(subject)
                &&!(renderer instanceof RendererEntityAvatarClass)&&RendererEntityAvatarClass.INSTANCE!=null)
                {
            renderer=(EntityRenderer<? super E>)RendererEntityAvatarClass.INSTANCE;
        }
        Vec3 offset=renderer.getRenderOffset(subject,partial);
        int outerPoseDepth=poseStackDepth(poses);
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
                {
                    vertexEmittedDuringTumble = false;
                    renderer.render(subject,0,partial,poses,buffers,light);
                    if (!vertexEmittedDuringTumble
                            && subject instanceof LivingEntity
                            && renderer instanceof LivingEntityRenderer
                            && System.currentTimeMillis() > lastOverlayStandinUntilMs) {
                        invokeSuperLivingRender((LivingEntityRenderer) renderer, (LivingEntity) subject, 0.0F, partial, poses, buffers, light);
                    }
                }
            }
            transcenExtras(dispatcher,subject,renderer,offset,partial,poses,buffers);
        }catch(Throwable failure)
        {
            throw transcenFailure(dispatcher,subject,renderer,x,y,z,yaw,partial,failure);
        }finally
        {restorePoseStackDepth(poses, outerPoseDepth);}
    }

    private static final ThreadLocal<Entity> IN_TUMBLE = new ThreadLocal<>();
    private static final ThreadLocal<Entity> IN_DIRECT_RENDER = new ThreadLocal<>();
    private static final ThreadLocal<Object> ACTIVE_FOREIGN_STATE = new ThreadLocal<>();
    private static final ThreadLocal<float[]> ACTIVE_FOREIGN_COLOR = new ThreadLocal<>();
    private static final ThreadLocal<String> ACTIVE_STAGE_OWNER = new ThreadLocal<>();
    private static final ThreadLocal<float[]> ACTIVE_STAGE_COLOR = new ThreadLocal<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, long[]> FOREIGN_STATE_LAYOUTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Global fast-path flag read by BufferBuilder red-tint hooks (predicted not-taken = ~0ns when idle). */
    public static volatile boolean ANY_RED_TINT_ACTIVE;
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_RED_TINT_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final ThreadLocal<Integer> RED_TINT_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_RED_TINT_REDIRECT = new ThreadLocal<>();
    private static volatile long lastOverlayExecMs;
    private static volatile long lastOverlayStandinUntilMs;
    private static boolean vertexEmittedDuringTumble;
    private static volatile java.lang.invoke.MethodHandle mhSuperLivingRender;
    private static volatile boolean superLivingRenderResolved;

    static {
        boot_AliceHotSpot.markMethodDontInline(
                AvatarAbsoluteKillRenderClass.class,
                "tryRedirectRedTintColor",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;IIII)Lcom/mojang/blaze3d/vertex/VertexConsumer;");
        boot_AliceHotSpot.markMethodDontInline(
                AvatarAbsoluteKillRenderClass.class,
                "tryRedirectRedTintVertex",
                "(Lcom/mojang/blaze3d/vertex/BufferBuilder;FFFFFFFFFIIFFF)Z");
    }

    private static volatile long poseStackDequeOff = -2L;

    private static final int poseStackDepth(PoseStack poses) {
        if (poses == null) {
            return -1;
        }
        long off = poseStackDequeOff;
        if (off == -2L) {
            long found = -1L;
            try {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(PoseStack.class)) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            && java.util.Deque.class.isAssignableFrom(f.getType())) {
                        found = boot_DirectMemory.directObjectFieldOffset(f);
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
            poseStackDequeOff = found;
            off = found;
        }
        if (off < 0L) {
            return -1;
        }
        Object raw = boot_DirectMemory.directGetReference(poses, off);
        return raw instanceof java.util.Deque<?> d ? d.size() : -1;
    }

    private static final void restorePoseStackDepth(PoseStack poses, int targetDepth) {
        if (poses == null) {
            return;
        }
        if (targetDepth < 0) {
            if (!poses.clear()) {
                poses.popPose();
            }
            return;
        }
        int guard = 0;
        while (poseStackDepth(poses) > targetDepth && !poses.clear() && guard++ < 64) {
            poses.popPose();
        }
    }

    private static final String describeBufferBuilder(com.mojang.blaze3d.vertex.BufferBuilder bb) {
        if (bb == null) {
            return "null";
        }
        boolean building = false;
        try {
            building = bb.building();
        } catch (Throwable ignored) {
        }
        String fmt = "?";
        String curElem = "?";
        int elemIdx = -1;
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(com.mojang.blaze3d.vertex.BufferBuilder.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> ft = f.getType();
                long off = boot_DirectMemory.directObjectFieldOffset(f);
                if (ft == com.mojang.blaze3d.vertex.VertexFormat.class) {
                    Object v = boot_DirectMemory.directGetReference(bb, off);
                    fmt = v == null ? "null" : (v.getClass().getName() + ":" + v);
                } else if (ft == com.mojang.blaze3d.vertex.VertexFormatElement.class) {
                    Object v = boot_DirectMemory.directGetReference(bb, off);
                    curElem = String.valueOf(v);
                } else if (ft == int.class && ("elementIndex".equals(f.getName()) || "f_85656_".equals(f.getName()))) {
                    elemIdx = boot_DirectMemory.directGetObjInt(bb, off);
                }
            }
        } catch (Throwable ignored) {
        }
        return "building=" + building + " elemIdx=" + elemIdx + " curElem=" + curElem + " fmt=" + fmt;
    }

    /**
     * Runs strictly on the Render thread at a frame boundary right after client vertex pipeline
     * restoration. Discards any half-open BufferBuilder left behind before restoration so no stale
     * vertex state leaks into subsequent GUI or screen frames.
     */
    static final void resetDirtyClientBuffersOnRenderThread() {
        try {
            com.mojang.blaze3d.vertex.Tesselator tess = com.mojang.blaze3d.vertex.Tesselator.getInstance();
            if (tess != null) {
                com.mojang.blaze3d.vertex.BufferBuilder bb = tess.getBuilder();
                if (bb != null && bb.building()) {
                    AvatarDefense1.logToFile("ALLRETURN_BUFFER_RESET_TESSELATOR", describeBufferBuilder(bb), null);
                    bb.discard();
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:resetTess", ignored);
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            net.minecraft.client.renderer.RenderBuffers rb = mc != null ? mc.renderBuffers() : null;
            net.minecraft.client.renderer.MultiBufferSource.BufferSource src = rb != null ? rb.bufferSource() : null;
            if (src == null) {
                return;
            }
            int discarded = 0;
            StringBuilder details = new StringBuilder();
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraft.client.renderer.MultiBufferSource.BufferSource.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> ft = f.getType();
                long off = boot_DirectMemory.directObjectFieldOffset(f);
                if (ft == com.mojang.blaze3d.vertex.BufferBuilder.class) {
                    Object v = boot_DirectMemory.directGetReference(src, off);
                    if (v instanceof com.mojang.blaze3d.vertex.BufferBuilder bb && bb.building()) {
                        if (details.length() < 512) {
                            details.append(" main[").append(describeBufferBuilder(bb)).append(']');
                        }
                        bb.discard();
                        discarded++;
                    }
                } else if (java.util.Set.class.isAssignableFrom(ft)) {
                    Object v = boot_DirectMemory.directGetReference(src, off);
                    if (v instanceof java.util.Set<?> set && !set.isEmpty()) {
                        for (Object elem : new ArrayList<Object>(set)) {
                            if (elem instanceof com.mojang.blaze3d.vertex.BufferBuilder bb && bb.building()) {
                                if (details.length() < 512) {
                                    details.append(" started[").append(describeBufferBuilder(bb)).append(']');
                                }
                                bb.discard();
                                discarded++;
                            }
                        }
                        set.clear();
                    }
                } else if (java.util.Map.class.isAssignableFrom(ft)) {
                    Object v = boot_DirectMemory.directGetReference(src, off);
                    if (v instanceof java.util.Map<?, ?> map) {
                        for (Object val : map.values()) {
                            if (val instanceof com.mojang.blaze3d.vertex.BufferBuilder bb && bb.building()) {
                                if (details.length() < 512) {
                                    details.append(" fixed[").append(describeBufferBuilder(bb)).append(']');
                                }
                                bb.discard();
                                discarded++;
                            }
                        }
                    }
                } else if (ft == java.util.Optional.class) {
                    Object v = boot_DirectMemory.directGetReference(src, off);
                    if (v instanceof java.util.Optional<?> opt && opt.isPresent()) {
                        if (details.length() < 512) {
                            details.append(" lastState=").append(opt.get());
                        }
                        boot_DirectMemory.directPutReference(src, off, java.util.Optional.empty());
                    }
                }
            }
            if (discarded > 0 || details.length() > 0) {
                AvatarDefense1.logToFile("ALLRETURN_BUFFER_RESET_SOURCE",
                        "discarded=" + discarded + details, null);
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:resetBufSrc", ignored);
        }
    }

    private static final void logBufferDiagnosticsOnRenderFailure(Throwable renderErr) {
        Throwable cause = renderErr;
        boolean bufferErr = false;
        for (int hop = 0; cause != null && hop < 8; hop++, cause = cause.getCause()) {
            if (cause instanceof IllegalStateException) {
                String msg = cause.getMessage();
                if (msg != null && (msg.contains("Already building") || msg.contains("Not filled all elements"))) {
                    bufferErr = true;
                    break;
                }
            }
        }
        if (!bufferErr) {
            return;
        }
        try {
            com.mojang.blaze3d.vertex.Tesselator tess = com.mojang.blaze3d.vertex.Tesselator.getInstance();
            String tessState = tess != null ? describeBufferBuilder(tess.getBuilder()) : "null";
            String mainState = "null";
            String lastState = "null";
            Minecraft mc = Minecraft.getInstance();
            net.minecraft.client.renderer.RenderBuffers rb = mc != null ? mc.renderBuffers() : null;
            net.minecraft.client.renderer.MultiBufferSource.BufferSource src = rb != null ? rb.bufferSource() : null;
            if (src != null) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraft.client.renderer.MultiBufferSource.BufferSource.class)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (f.getType() == com.mojang.blaze3d.vertex.BufferBuilder.class) {
                        Object v = boot_DirectMemory.directGetReference(src, off);
                        if (v instanceof com.mojang.blaze3d.vertex.BufferBuilder bb) {
                            mainState = describeBufferBuilder(bb);
                        }
                    } else if (f.getType() == java.util.Optional.class) {
                        lastState = String.valueOf(boot_DirectMemory.directGetReference(src, off));
                    }
                }
            }
            AvatarDefense1.logToFile("BUFFER_STATE_ON_CRASH",
                    "allRet=" + AllReturnClass.transcenActive + " tess={" + tessState + "} main={" + mainState + "} lastState=" + lastState,
                    renderErr);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("rawtypes")
    private static final void invokeSuperLivingRender(
            LivingEntityRenderer renderer, LivingEntity subject, float yaw, float partial,
            PoseStack poses, MultiBufferSource buffers, int light) {
        if (!superLivingRenderResolved) {
            synchronized (AvatarAbsoluteKillRenderClass.class) {
                if (!superLivingRenderResolved) {
                    try {
                        java.lang.invoke.MethodHandles.Lookup lk = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.TRUSTED_LOOKUP;
                        java.lang.invoke.MethodType mt = java.lang.invoke.MethodType.methodType(
                                void.class, LivingEntity.class, float.class, float.class,
                                PoseStack.class, MultiBufferSource.class, int.class);
                        try {
                            mhSuperLivingRender = lk.findSpecial(LivingEntityRenderer.class, "m_7392_", mt, LivingEntityRenderer.class);
                        } catch (Throwable ignored) {
                            mhSuperLivingRender = lk.findSpecial(LivingEntityRenderer.class, "render", mt, LivingEntityRenderer.class);
                        }
                    } catch (Throwable ignored) {
                        net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:superLivingRender", ignored);
                    }
                    superLivingRenderResolved = true;
                }
            }
        }
        java.lang.invoke.MethodHandle mh = mhSuperLivingRender;
        if (mh != null) {
            int depthBefore = poseStackDepth(poses);
            try {
                mh.invoke(renderer, subject, yaw, partial, poses, buffers, light);
            } catch (Throwable ignored) {
                net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:invokeSuperLiving", ignored);
            } finally {
                restorePoseStackDepth(poses, depthBefore);
            }
        }
    }

    static final void pushRedTint() {
        Integer cur = RED_TINT_DEPTH.get();
        int next = cur == null ? 1 : (cur.intValue() + 1);
        RED_TINT_DEPTH.set(Integer.valueOf(next));
        if (next == 1 && ACTIVE_RED_TINT_COUNT.incrementAndGet() > 0) {
            ANY_RED_TINT_ACTIVE = true;
        }
    }

    static final void popRedTint() {
        Integer cur = RED_TINT_DEPTH.get();
        if (cur == null) return;
        int next = cur.intValue() - 1;
        if (next <= 0) {
            RED_TINT_DEPTH.remove();
            if (ACTIVE_RED_TINT_COUNT.decrementAndGet() <= 0) {
                ACTIVE_RED_TINT_COUNT.set(0);
                ANY_RED_TINT_ACTIVE = false;
            }
        } else {
            RED_TINT_DEPTH.set(Integer.valueOf(next));
        }
    }

    public static final boolean isRedTintActive() {
        if (!ANY_RED_TINT_ACTIVE) return false;
        Integer cur = RED_TINT_DEPTH.get();
        if (cur != null && cur.intValue() > 0) {
            vertexEmittedDuringTumble = true;
            return true;
        }
        return false;
    }

    public static final int tintRedR(int r) {
        int v = (r * 55 + 11475) / 100;
        return v > 255 ? 255 : v;
    }

    public static final int tintRedGB(int gb) {
        return (gb * 35) / 100;
    }

    public static final float tintRedRF(float r) {
        float v = r * 0.55F + 0.45F;
        return v > 1.0F ? 1.0F : v;
    }

    public static final float tintRedGBF(float gb) {
        return gb * 0.35F;
    }

    public static final int hurtOverlayPacked() {
        return net.minecraft.client.renderer.texture.OverlayTexture.pack(
                0, net.minecraft.client.renderer.texture.OverlayTexture.v(true));
    }

    /** Cold non-inlined slow path for {@code BufferBuilder.color(IIII)} keeping hot vertex loops C2-inlined. */
    public static final com.mojang.blaze3d.vertex.VertexConsumer tryRedirectRedTintColor(
            com.mojang.blaze3d.vertex.VertexConsumer self, int r, int g, int b, int a) {
        if (Boolean.TRUE.equals(IN_RED_TINT_REDIRECT.get()) || !isRedTintActive()) {
            return null;
        }
        IN_RED_TINT_REDIRECT.set(Boolean.TRUE);
        try {
            return self.color(tintRedR(r), tintRedGB(g), tintRedGB(b), a);
        } finally {
            IN_RED_TINT_REDIRECT.set(Boolean.FALSE);
        }
    }

    /** Cold non-inlined slow path for {@code BufferBuilder.vertex(FFFFFFFFFIIFFF)} keeping hot vertex loops C2-inlined. */
    public static final boolean tryRedirectRedTintVertex(
            com.mojang.blaze3d.vertex.BufferBuilder self,
            float x, float y, float z,
            float r, float g, float b, float a,
            float u, float v, int overlay, int light,
            float nx, float ny, float nz) {
        if (Boolean.TRUE.equals(IN_RED_TINT_REDIRECT.get()) || !isRedTintActive()) {
            return false;
        }
        IN_RED_TINT_REDIRECT.set(Boolean.TRUE);
        try {
            self.vertex(x, y, z, tintRedRF(r), tintRedGBF(g), tintRedGBF(b), a, u, v, hurtOverlayPacked(), light, nx, ny, nz);
            return true;
        } finally {
            IN_RED_TINT_REDIRECT.set(Boolean.FALSE);
        }
    }

    private static volatile boolean tumbleClassesWarmed;

    private static final void warmClientTumbleClasses() {
        if (tumbleClassesWarmed) return;
        tumbleClassesWarmed = true;
        try {
            Class.forName(AvatarAbsoluteDamageClass.TranscenProxy.class.getName(), false, AvatarAbsoluteKillRenderClass.class.getClassLoader());
            Class.forName(AvatarAbsoluteKillClass.class.getName(), false, AvatarAbsoluteKillRenderClass.class.getClassLoader());
            Class.forName(org.lwjgl.glfw.GLFWNativeWin32.class.getName(), false, AvatarAbsoluteKillRenderClass.class.getClassLoader());
        } catch (Throwable ignored) {
        }
    }

    /** Triggers Win32 overlay/floating window capture, red-tint 90-deg tumble, and close on client execution immediately. */
    static final void triggerOverlayWindowExecution(boolean aggressive) {
        long now = System.currentTimeMillis();
        if (!aggressive && (now - lastOverlayExecMs) < 250L) {
            return;
        }
        lastOverlayExecMs = now;
        try {
            long mcHwnd = 0L;
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getWindow() != null) {
                long glfwWin = mc.getWindow().getWindow();
                if (glfwWin != 0L) {
                    mcHwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(glfwWin);
                }
            }
            long launched = TranscenNative.executeOverlayWindows(mcHwnd, aggressive);
            if (launched > 0L) {
                lastOverlayStandinUntilMs = System.currentTimeMillis() + 1150L;
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:overlayExec", ignored);
        }
    }

    private static final String foreignRootPrefix(String rawName) {
        if (rawName == null || rawName.isEmpty()) return null;
        String name = rawName;
        int hiddenIdx = name.indexOf("/0x");
        if (hiddenIdx > 0) name = name.substring(0, hiddenIdx);
        name = name.replace('/', '.');
        if (!InterceptedWhitelist.isForeignByIndex(name.replace('.', '/'))) {
            return null;
        }
        int d1 = name.indexOf('.');
        if (d1 <= 0) return null;
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) return name.substring(0, d1 + 1);
        int d3 = name.indexOf('.', d2 + 1);
        if (d3 > 0) {
            String seg1 = name.substring(0, d1);
            if ("com".equals(seg1) || "net".equals(seg1) || "org".equals(seg1)
                    || "io".equals(seg1) || "dev".equals(seg1) || "me".equals(seg1)
                    || "cn".equals(seg1) || "jp".equals(seg1)) {
                return name.substring(0, d3 + 1);
            }
        }
        return name.substring(0, d2 + 1);
    }

    private static final AvatarAbsoluteDamageClass.TranscenProxy findActiveProxyForPrefix(String prefix, long now) {
        if (prefix == null || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            return null;
        }
        for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
            String pPrefix = foreignRootPrefix(proxy.cls().getName());
            if (prefix.equals(pPrefix)) {
                return proxy;
            }
        }
        return null;
    }

    /**
     * Resolves cached Unsafe field offsets on a foreign render-state POJO (zero hot-path reflection):
     * [0]=UUID, [1]=hurtTime(int), [2]=hurtDuration(int), [3]=health(float),
     * [4]=displayHealth(float), [5]=alive(boolean), [6]=lastSeenMs(long),
     * [7]=Vec3 pos, [8]=double x, [9]=double y, [10]=double z.
     */
    private static final long[] foreignStateLayout(Class<?> cls) {
        long[] cached = FOREIGN_STATE_LAYOUTS.get(cls);
        if (cached != null) {
            return cached;
        }
        long[] layout = new long[] {-1L, -1L, -1L, -1L, -1L, -1L, -1L, -1L, -1L, -1L, -1L};
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (java.lang.reflect.Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Class<?> ft = field.getType();
                String fname = field.getName();
                try {
                    if (ft == UUID.class && layout[0] < 0L) {
                        layout[0] = boot_DirectMemory.directObjectFieldOffset(field);
                    } else if (ft == Vec3.class && layout[7] < 0L) {
                        layout[7] = boot_DirectMemory.directObjectFieldOffset(field);
                    } else if (ft == double.class) {
                        if (layout[8] < 0L && ("x".equals(fname) || "posX".equals(fname))) {
                            layout[8] = boot_DirectMemory.directObjectFieldOffset(field);
                        } else if (layout[9] < 0L && ("y".equals(fname) || "posY".equals(fname))) {
                            layout[9] = boot_DirectMemory.directObjectFieldOffset(field);
                        } else if (layout[10] < 0L && ("z".equals(fname) || "posZ".equals(fname))) {
                            layout[10] = boot_DirectMemory.directObjectFieldOffset(field);
                        }
                    } else if (ft == int.class) {
                        if (layout[1] < 0L && ("hurtTime".equals(fname) || "hurtTicks".equals(fname))) {
                            layout[1] = boot_DirectMemory.directObjectFieldOffset(field);
                        } else if (layout[2] < 0L && "hurtDuration".equals(fname)) {
                            layout[2] = boot_DirectMemory.directObjectFieldOffset(field);
                        }
                    } else if (ft == float.class) {
                        if (layout[3] < 0L && ("health".equals(fname) || "hp".equals(fname))) {
                            layout[3] = boot_DirectMemory.directObjectFieldOffset(field);
                        } else if (layout[4] < 0L && "displayHealth".equals(fname)) {
                            layout[4] = boot_DirectMemory.directObjectFieldOffset(field);
                        }
                    } else if (ft == boolean.class) {
                        if (layout[5] < 0L && "alive".equals(fname)) {
                            layout[5] = boot_DirectMemory.directObjectFieldOffset(field);
                        }
                    } else if (ft == long.class) {
                        if (layout[6] < 0L && ("lastSeenMs".equals(fname) || "lastUpdateMs".equals(fname))) {
                            layout[6] = boot_DirectMemory.directObjectFieldOffset(field);
                        }
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:404", ignored); 
                }
            }
        }
        long[] raced = FOREIGN_STATE_LAYOUTS.putIfAbsent(cls, layout);
        return raced != null ? raced : layout;
    }

    /** Generic CFLH entry hook for non-Entity foreign custom renderers taking (state, PoseStack, [MultiBufferSource]). */
    public static final void enterForeignRender(Object state, PoseStack poses, MultiBufferSource buffers) {
        if (state == null || poses == null || state instanceof Entity || IN_TUMBLE.get() != null
                || (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()
                        && AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty())) {
            return;
        }
        if (ACTIVE_FOREIGN_STATE.get() != null) {
            return;
        }
        long[] layout = foreignStateLayout(state.getClass());
        long now = System.currentTimeMillis();
        Long startMsBoxed = null;
        UUID matchedId = null;

        // 1. Exact UUID match
        if (layout[0] >= 0L && !AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            Object rawUuid = boot_DirectMemory.directGetReference(state, layout[0]);
            if (rawUuid instanceof UUID) {
                matchedId = (UUID) rawUuid;
                startMsBoxed = AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(matchedId);
            }
        }
        // 2. World-position proximity match (Vec3 or double x/y/z)
        if (startMsBoxed == null && !AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            double sx = Double.NaN, sy = Double.NaN, sz = Double.NaN;
            if (layout[7] >= 0L) {
                Object rawVec = boot_DirectMemory.directGetReference(state, layout[7]);
                if (rawVec instanceof Vec3) {
                    Vec3 v = (Vec3) rawVec;
                    sx = v.x; sy = v.y; sz = v.z;
                }
            } else if (layout[8] >= 0L && layout[9] >= 0L && layout[10] >= 0L) {
                sx = boot_DirectMemory.directGetObjDouble(state, layout[8]);
                sy = boot_DirectMemory.directGetObjDouble(state, layout[9]);
                sz = boot_DirectMemory.directGetObjDouble(state, layout[10]);
            }
            if (!Double.isNaN(sx)) {
                for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
                    double dx = sx - proxy.x(), dy = sy - proxy.y(), dz = sz - proxy.z();
                    if (dx * dx + dy * dy + dz * dz <= 16.0D) {
                        startMsBoxed = Long.valueOf(proxy.startMs());
                        break;
                    }
                }
            }
        }
        // 3. Same foreign mod package prefix fallback
        if (startMsBoxed == null) {
            AvatarAbsoluteDamageClass.TranscenProxy byPrefix = findActiveProxyForPrefix(
                    foreignRootPrefix(state.getClass().getName()), now);
            if (byPrefix != null) {
                startMsBoxed = Long.valueOf(byPrefix.startMs());
            }
        }
        if (startMsBoxed == null) {
            return;
        }
        long ageMs = Math.max(0L, now - startMsBoxed.longValue());
        double elapsedTicks = Math.max(0.0D, Math.min(20.0D, (double) ageMs / 50.0D));
        double progress = elapsedTicks / 12.5D;
        float angle = (float) (-90.0D * Math.sqrt(Math.min(1.0D, progress)));

        if (layout[1] >= 0L) {
            boot_DirectMemory.directPutObjInt(state, layout[1], 10);
        }
        if (layout[2] >= 0L) {
            boot_DirectMemory.directPutObjInt(state, layout[2], 10);
        }
        if (layout[3] >= 0L) {
            boot_DirectMemory.directPutObjFloat(state, layout[3], 0.0F);
        }
        if (layout[4] >= 0L) {
            boot_DirectMemory.directPutObjFloat(state, layout[4], 0.0F);
        }
        if (layout[5] >= 0L) {
            boot_DirectMemory.directPutObjBoolean(state, layout[5], true);
        }
        if (layout[6] >= 0L) {
            boot_DirectMemory.directPutObjLong(state, layout[6], now);
        }

        if (buffers instanceof MultiBufferSource.BufferSource) {
            try {
                ((MultiBufferSource.BufferSource) buffers).endBatch();
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:467", ignored); 
            }
        }
        float[] prevColor = com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone();
        ACTIVE_FOREIGN_COLOR.set(prevColor);
        ACTIVE_FOREIGN_STATE.set(state);
        pushRedTint();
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
        popRedTint();
        float[] prevColor = ACTIVE_FOREIGN_COLOR.get();
        ACTIVE_FOREIGN_COLOR.remove();
        if (buffers instanceof MultiBufferSource.BufferSource) {
            try {
                ((MultiBufferSource.BufferSource) buffers).endBatch();
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:489", ignored); 
            }
        }
        if (prevColor != null && prevColor.length >= 4) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
        if (poses != null) {
            poses.popPose();
        }
    }

    /** Generic CFLH entry/exit hook for foreign {@code RenderLevelStageEvent} handlers: applies red tint while mod has tumbling targets. */
    public static final void enterForeignRenderStage(String ownerInternal, Object event) {
        if (ownerInternal == null || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()
                || ACTIVE_STAGE_OWNER.get() != null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (findActiveProxyForPrefix(foreignRootPrefix(ownerInternal), now) == null) {
            return;
        }
        ACTIVE_STAGE_OWNER.set(ownerInternal);
        ACTIVE_STAGE_COLOR.set(com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone());
        pushRedTint();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 0.35F, 0.35F, 1.0F);
    }

    public static final void exitForeignRenderStage(String ownerInternal) {
        if (ownerInternal == null || !ownerInternal.equals(ACTIVE_STAGE_OWNER.get())) {
            return;
        }
        ACTIVE_STAGE_OWNER.remove();
        popRedTint();
        float[] prevColor = ACTIVE_STAGE_COLOR.get();
        ACTIVE_STAGE_COLOR.remove();
        if (prevColor != null && prevColor.length >= 4) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
    }

    /**
     * Post-multiplies a foreign client renderer's 4x4 column-major MVP matrix ({@code Matrix4f.get(float[16])})
     * by {@code T(pivot) * Rz(angle) * T(-pivot)} in camera-relative space so even native C++ OpenGL models
     * smoothly tip over 90 degrees around their own feet during death execution.
     */
    public static final float[] tumbleForeignMatrix4f(float[] m, String ownerInternal) {
        if (m == null || m.length < 16 || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            return m;
        }
        // Only transform genuine perspective View-Projection matrices (m[15] ~= 0, m[11] ~= -1),
        // never ortho/model/bone/identity matrices.
        if (Math.abs(m[15]) > 0.02F || Math.abs(m[11]) < 0.1F) {
            return m;
        }
        long now = System.currentTimeMillis();
        AvatarAbsoluteDamageClass.TranscenProxy proxy = findActiveProxyForPrefix(foreignRootPrefix(ownerInternal), now);
        if (proxy == null) {
            return m;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
                return m;
            }
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double ageMs = Math.max(0.0D, (double) (now - proxy.startMs()));
            double elapsedTicks = Math.min(20.0D, ageMs / 50.0D);
            double rad = -(Math.PI * 0.5D) * Math.sqrt(Math.min(1.0D, elapsedTicks / 12.5D));
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            float px = (float) (proxy.x() - cam.x);
            float py = (float) (proxy.y() - cam.y);
            float pz = (float) (proxy.z() - cam.z);

            // L = T(px,py,pz) * Rz(rad) * T(-px,-py,-pz) (column-major):
            // col0 = (cos, sin, 0, 0), col1 = (-sin, cos, 0, 0), col2 = (0, 0, 1, 0),
            // col3 = (px - cos*px + sin*py, py - sin*px - cos*py, 0, 1)
            float tx = px - cos * px + sin * py;
            float ty = py - sin * px - cos * py;
            for (int row = 0; row < 4; row++) {
                float m0 = m[row];
                float m1 = m[4 + row];
                float m3 = m[12 + row];
                m[row] = m0 * cos + m1 * sin;
                m[4 + row] = -m0 * sin + m1 * cos;
                m[12 + row] = m0 * tx + m1 * ty + m3;
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:tumbleMat4", ignored);
        }
        return m;
    }

    private static final ThreadLocal<String> ACTIVE_NATIVE_DRAW_OWNER = new ThreadLocal<>();
    private static int diffProgram;
    private static int diffVao;
    private static int diffBeforeFbo;
    private static int diffBeforeTex;
    private static int diffAfterFbo;
    private static int diffAfterTex;
    private static int diffWidth;
    private static int diffHeight;
    private static boolean diffInitFailed;

    private static final boolean ensureDiffGlResources(int w, int h) {
        if (diffInitFailed || w <= 0 || h <= 0) return false;
        try {
            if (diffProgram == 0) {
                String vsSrc = "#version 330 core\n"
                        + "out vec2 vUv;\n"
                        + "void main() {\n"
                        + "  vec2 pos = vec2((gl_VertexID == 1) ? 3.0 : -1.0, (gl_VertexID == 2) ? 3.0 : -1.0);\n"
                        + "  vUv = pos * 0.5 + 0.5;\n"
                        + "  gl_Position = vec4(pos, 0.0, 1.0);\n"
                        + "}\n";
                String fsSrc = "#version 330 core\n"
                        + "in vec2 vUv;\n"
                        + "out vec4 fragColor;\n"
                        + "uniform sampler2D uBeforeTex;\n"
                        + "uniform sampler2D uAfterTex;\n"
                        + "void main() {\n"
                        + "  vec4 b = texture(uBeforeTex, vUv);\n"
                        + "  vec4 a = texture(uAfterTex, vUv);\n"
                        + "  vec3 d = abs(a.rgb - b.rgb);\n"
                        + "  if (d.r + d.g + d.b > 0.012) {\n"
                        + "    fragColor = vec4(min(1.0, a.r * 0.52 + 0.48), a.g * 0.30, a.b * 0.30, a.a);\n"
                        + "  } else {\n"
                        + "    fragColor = a;\n"
                        + "  }\n"
                        + "}\n";
                int vs = org.lwjgl.opengl.GL20C.glCreateShader(org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER);
                org.lwjgl.opengl.GL20C.glShaderSource(vs, vsSrc);
                org.lwjgl.opengl.GL20C.glCompileShader(vs);
                int fs = org.lwjgl.opengl.GL20C.glCreateShader(org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER);
                org.lwjgl.opengl.GL20C.glShaderSource(fs, fsSrc);
                org.lwjgl.opengl.GL20C.glCompileShader(fs);
                if (org.lwjgl.opengl.GL20C.glGetShaderi(vs, org.lwjgl.opengl.GL20C.GL_COMPILE_STATUS) == 0
                        || org.lwjgl.opengl.GL20C.glGetShaderi(fs, org.lwjgl.opengl.GL20C.GL_COMPILE_STATUS) == 0) {
                    org.lwjgl.opengl.GL20C.glDeleteShader(vs);
                    org.lwjgl.opengl.GL20C.glDeleteShader(fs);
                    diffInitFailed = true;
                    return false;
                }
                int prog = org.lwjgl.opengl.GL20C.glCreateProgram();
                org.lwjgl.opengl.GL20C.glAttachShader(prog, vs);
                org.lwjgl.opengl.GL20C.glAttachShader(prog, fs);
                org.lwjgl.opengl.GL20C.glLinkProgram(prog);
                org.lwjgl.opengl.GL20C.glDeleteShader(vs);
                org.lwjgl.opengl.GL20C.glDeleteShader(fs);
                if (org.lwjgl.opengl.GL20C.glGetProgrami(prog, org.lwjgl.opengl.GL20C.GL_LINK_STATUS) == 0) {
                    org.lwjgl.opengl.GL20C.glDeleteProgram(prog);
                    diffInitFailed = true;
                    return false;
                }
                int prevProg = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL20C.GL_CURRENT_PROGRAM);
                org.lwjgl.opengl.GL20C.glUseProgram(prog);
                org.lwjgl.opengl.GL20C.glUniform1i(org.lwjgl.opengl.GL20C.glGetUniformLocation(prog, "uBeforeTex"), 0);
                org.lwjgl.opengl.GL20C.glUniform1i(org.lwjgl.opengl.GL20C.glGetUniformLocation(prog, "uAfterTex"), 1);
                org.lwjgl.opengl.GL20C.glUseProgram(prevProg);
                diffProgram = prog;
                diffVao = org.lwjgl.opengl.GL30C.glGenVertexArrays();
            }
            if (diffWidth != w || diffHeight != h || diffBeforeFbo == 0 || diffAfterFbo == 0) {
                int prevRead = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER_BINDING);
                int prevDraw = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
                int prevTex = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL11C.GL_TEXTURE_BINDING_2D);
                if (diffBeforeTex == 0) diffBeforeTex = org.lwjgl.opengl.GL11C.glGenTextures();
                if (diffAfterTex == 0) diffAfterTex = org.lwjgl.opengl.GL11C.glGenTextures();
                if (diffBeforeFbo == 0) diffBeforeFbo = org.lwjgl.opengl.GL30C.glGenFramebuffers();
                if (diffAfterFbo == 0) diffAfterFbo = org.lwjgl.opengl.GL30C.glGenFramebuffers();

                int[] texs = new int[]{ diffBeforeTex, diffAfterTex };
                int[] fbos = new int[]{ diffBeforeFbo, diffAfterFbo };
                for (int i = 0; i < 2; i++) {
                    org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, texs[i]);
                    org.lwjgl.opengl.GL11C.glTexParameteri(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, org.lwjgl.opengl.GL11C.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11C.GL_NEAREST);
                    org.lwjgl.opengl.GL11C.glTexParameteri(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, org.lwjgl.opengl.GL11C.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11C.GL_NEAREST);
                    org.lwjgl.opengl.GL11C.glTexImage2D(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11C.GL_RGBA8, w, h, 0, org.lwjgl.opengl.GL11C.GL_RGBA, org.lwjgl.opengl.GL11C.GL_UNSIGNED_BYTE, 0L);
                    org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER, fbos[i]);
                    org.lwjgl.opengl.GL30C.glFramebufferTexture2D(org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER, org.lwjgl.opengl.GL30C.GL_COLOR_ATTACHMENT0, org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, texs[i], 0);
                }
                org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, prevTex);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, prevRead);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, prevDraw);
                diffWidth = w;
                diffHeight = h;
            }
            return true;
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:diffInit", ignored);
            diffInitFailed = true;
            return false;
        }
    }

    /** Captures MC main FBO color before a foreign native OpenGL renderer draws during an active death tumble. */
    public static final void enterForeignNativeDraw(String ownerInternal) {
        if (ownerInternal == null || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()
                || ACTIVE_NATIVE_DRAW_OWNER.get() != null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (findActiveProxyForPrefix(foreignRootPrefix(ownerInternal), now) == null) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getMainRenderTarget() == null) return;
            com.mojang.blaze3d.pipeline.RenderTarget rt = mc.getMainRenderTarget();
            int w = rt.width, h = rt.height;
            if (!ensureDiffGlResources(w, h)) return;
            int prevRead = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER_BINDING);
            int prevDraw = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
            boolean prevScissor = org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
            try {
                if (prevScissor) org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, rt.frameBufferId);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, diffBeforeFbo);
                org.lwjgl.opengl.GL30C.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11C.GL_NEAREST);
            } finally {
                if (prevScissor) org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, prevRead);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, prevDraw);
            }
            ACTIVE_NATIVE_DRAW_OWNER.set(ownerInternal);
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:enterNativeDraw", ignored);
        }
    }

    /** Diffs MC main FBO color after a foreign native OpenGL draw and red-tints every pixel drawn by the DLL. */
    public static final void exitForeignNativeDraw(String ownerInternal) {
        if (ownerInternal == null || !ownerInternal.equals(ACTIVE_NATIVE_DRAW_OWNER.get())) {
            return;
        }
        ACTIVE_NATIVE_DRAW_OWNER.remove();
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getMainRenderTarget() == null || diffProgram == 0) return;
            com.mojang.blaze3d.pipeline.RenderTarget rt = mc.getMainRenderTarget();
            int w = rt.width, h = rt.height;
            if (w != diffWidth || h != diffHeight) return;

            int prevRead = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER_BINDING);
            int prevDraw = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
            int prevProg = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL20C.GL_CURRENT_PROGRAM);
            int prevVao = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_VERTEX_ARRAY_BINDING);
            int prevActiveTex = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL13C.GL_ACTIVE_TEXTURE);
            boolean prevDepth = org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_DEPTH_TEST);
            boolean prevDepthMask = org.lwjgl.opengl.GL11C.glGetBoolean(org.lwjgl.opengl.GL11C.GL_DEPTH_WRITEMASK);
            boolean prevBlend = org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_BLEND);
            boolean prevCull = org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_CULL_FACE);
            boolean prevScissor = org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
            int[] prevVp = new int[4];
            org.lwjgl.opengl.GL11C.glGetIntegerv(org.lwjgl.opengl.GL11C.GL_VIEWPORT, prevVp);
            byte[] prevColorMask = new byte[4];
            try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
                java.nio.ByteBuffer cmBuf = stack.malloc(4);
                org.lwjgl.opengl.GL11C.glGetBooleanv(org.lwjgl.opengl.GL11C.GL_COLOR_WRITEMASK, cmBuf);
                prevColorMask[0] = cmBuf.get(0);
                prevColorMask[1] = cmBuf.get(1);
                prevColorMask[2] = cmBuf.get(2);
                prevColorMask[3] = cmBuf.get(3);
            }

            org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE0);
            int prevTex0 = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL11C.GL_TEXTURE_BINDING_2D);
            org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE1);
            int prevTex1 = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL11C.GL_TEXTURE_BINDING_2D);

            try {
                org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, rt.frameBufferId);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, diffAfterFbo);
                org.lwjgl.opengl.GL30C.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11C.GL_NEAREST);

                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER, rt.frameBufferId);
                org.lwjgl.opengl.GL11C.glViewport(0, 0, w, h);
                org.lwjgl.opengl.GL11C.glColorMask(true, true, true, true);
                org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_DEPTH_TEST);
                org.lwjgl.opengl.GL11C.glDepthMask(false);
                org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_BLEND);
                org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_CULL_FACE);

                org.lwjgl.opengl.GL20C.glUseProgram(diffProgram);
                org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE0);
                org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, diffBeforeTex);
                org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE1);
                org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, diffAfterTex);
                org.lwjgl.opengl.GL30C.glBindVertexArray(diffVao);
                org.lwjgl.opengl.GL11C.glDrawArrays(org.lwjgl.opengl.GL11C.GL_TRIANGLES, 0, 3);
            } finally {
                org.lwjgl.opengl.GL11C.glColorMask(prevColorMask[0] != 0, prevColorMask[1] != 0, prevColorMask[2] != 0, prevColorMask[3] != 0);
                org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE0);
                org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, prevTex0);
                org.lwjgl.opengl.GL13C.glActiveTexture(org.lwjgl.opengl.GL13C.GL_TEXTURE1);
                org.lwjgl.opengl.GL11C.glBindTexture(org.lwjgl.opengl.GL11C.GL_TEXTURE_2D, prevTex1);
                org.lwjgl.opengl.GL13C.glActiveTexture(prevActiveTex);
                org.lwjgl.opengl.GL30C.glBindVertexArray(prevVao);
                org.lwjgl.opengl.GL20C.glUseProgram(prevProg);
                if (prevDepth) org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_DEPTH_TEST);
                else org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_DEPTH_TEST);
                org.lwjgl.opengl.GL11C.glDepthMask(prevDepthMask);
                if (prevBlend) org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_BLEND);
                else org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_BLEND);
                if (prevCull) org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_CULL_FACE);
                else org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_CULL_FACE);
                if (prevScissor) org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                else org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL11C.glViewport(prevVp[0], prevVp[1], prevVp[2], prevVp[3]);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, prevRead);
                org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, prevDraw);
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:exitNativeDraw", ignored);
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
        triggerOverlayWindowExecution(false);
        long now = System.currentTimeMillis();
        if (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.size() > 4096) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.clear();
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.clear();
        }
        if (uuid != null) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.remove(uuid);
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(uuid, Long.valueOf(now));
        }
        if (entity != null) {
            UUID entityId = entity.getUUID();
            if (entityId != null) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.remove(entityId);
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(entityId, Long.valueOf(now));
            }
            List<UUID> linked = AvatarAbsoluteKillClass.foreignLinkedUuidsOf(entity);
            for (int i = 0; i < linked.size(); i++) {
                UUID lid = linked.get(i);
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.remove(lid);
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.putIfAbsent(lid, Long.valueOf(now));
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
                    while (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.size() >= 128) {
                        AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.remove(0);
                    }
                    AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.add(new AvatarAbsoluteDamageClass.TranscenProxy(
                            entityId, entity.getClass(), entity.getX(), entity.getY(), entity.getZ(), now));
                }
            }
        }
    }

    /**
     * Releases client-container scrub hold once erasure arrives, while intentionally retaining
     * visual red-tint & 90-degree tumble entries until world disconnect so delayed/stubborn frames
     * never snap upright before disappearing.
     */
    static final void clearClientTumbleState(UUID uuid, Entity entity) {
        if (uuid != null) {
            AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.add(uuid);
        }
        if (entity != null) {
            UUID entityId = entity.getUUID();
            if (entityId != null) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.add(entityId);
            }
            List<UUID> linked = AvatarAbsoluteKillClass.foreignLinkedUuidsOf(entity);
            for (int i = 0; i < linked.size(); i++) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.add(linked.get(i));
            }
        }
    }

    private static final TranscenTumble transcenTumble(Entity subject, PoseStack poses) {
        if (subject == null || IN_TUMBLE.get() == subject || net.minecraftforge.lessiertranscen.TranscenHolderProtect.transcenProtected(subject)) {
            return null;
        }
        if (!AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.isEmpty()) {
            UUID subjectUuid = subject.getUUID();
            Long startMs = subjectUuid != null ? AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.get(subjectUuid) : null;
            if (startMs != null) {
                long ageMs = Math.max(0L, System.currentTimeMillis() - startMs.longValue());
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
                if (proxy.cls() == cls && subject.distanceToSqr(proxy.x(), proxy.y(), proxy.z()) <= 16.0D) {
                    long ageMs = Math.max(0L, now - proxy.startMs());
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
            transcenPrevColor = com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone();
            pushRedTint();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 0.35F, 0.35F, 1.0F);
            if(subject instanceof LivingEntity)
            {
                LivingEntity living=(LivingEntity)subject;
                transcenLiving=living;
                transcenPrevTumble=net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.enterTumble(living);
                transcenAngles=new float[]{living.yRot,living.yRotO,living.yHeadRot,living.yHeadRotO,living.yBodyRot,living.yBodyRotO};
                transcenDeath=living.deathTime;transcenHurt=living.hurtTime;
                living.yRot=living.yRotO=living.yHeadRot=living.yHeadRotO=living.yBodyRot=living.yBodyRotO=0;
                living.deathTime=0;living.hurtTime=20;
            }else
            {
                transcenLiving=null;
                transcenPrevTumble=null;
                transcenAngles=new float[]{subject.yRot,subject.yRotO};
                transcenDeath=0;transcenHurt=0;
                subject.yRot=subject.yRotO=0;
            }
        }
        @Override public final void close()
        {
            popRedTint();
            if(transcenPrevColor!=null)
            {
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(transcenPrevColor[0],transcenPrevColor[1],transcenPrevColor[2],transcenPrevColor[3]);
            }
            if(transcenLiving!=null)
            {
                net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.exitTumble(transcenPrevTumble);
                transcenLiving.yRot=transcenAngles[0];transcenLiving.yRotO=transcenAngles[1];
                transcenLiving.yHeadRot=transcenAngles[2];transcenLiving.yHeadRotO=transcenAngles[3];
                transcenLiving.yBodyRot=transcenAngles[4];transcenLiving.yBodyRotO=transcenAngles[5];
                transcenLiving.deathTime=transcenDeath;transcenLiving.hurtTime=transcenHurt;
            }else
            {
                transcenSubject.yRot=transcenAngles[0];transcenSubject.yRotO=transcenAngles[1];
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
            net.minecraftforge.lessiertranscen.TranscenAuthority.release(message.uuid(), true);
            net.minecraftforge.lessiertranscen.AvatarBossRegestryClass.transcenForget(message.uuid());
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
                net.minecraftforge.lessiertranscen.TranscenAuthority.release(message.uuid(), true);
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
                if (entity instanceof LivingEntity) EngenderHooks.syncKarma((LivingEntity) entity, message.value(), message.extra());
                break;
            case 4:
                if (TranscenHiddenEntities.isAvatar(entity)) TranscenHiddenEntities.transcenDismiss((Zombie) entity);
                break;
            case 5:
                if (TranscenHiddenEntities.isAvatar(entity)) net.minecraftforge.lessiertranscen.TranscenNative.mirror(entity, Math.round(message.value()));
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
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:848", ignored); 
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
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:865", ignored); 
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
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:882", ignored); 
        }
    }

    /** Hardcoded client cleanup invoked on spawn-egg left-click TranscenBossReset. */
    static final void transcenClearOwnAvatarsClient(ClientLevel world)
    {
        if (world == null) return;
        Set<Entity> ownAvatars = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        for (net.minecraftforge.lessiertranscen.TranscenAuthority.AvatarState state : net.minecraftforge.lessiertranscen.TranscenAuthority.allClientStates())
        {
            if (state != null && state.shell != null) ownAvatars.add(state.shell);
        }
        for (net.minecraft.world.entity.monster.Zombie avatar : net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.transcenAll(world))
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
        net.minecraftforge.lessiertranscen.TranscenAuthority.clearAllClient();
        net.minecraftforge.lessiertranscen.TranscenAuthority.clearWorld(world);
        net.minecraftforge.lessiertranscen.AvatarRessurectClass.transcenClear(world);
        net.minecraftforge.lessiertranscen.TranscenNative.releaseWorld(world);

        // Also sweep all remaining non-player, non-own, non-exempt client entities via lock-free raw table scan
        // so no desynced or client-only entity can stay rendered after a spawn-egg left-click global clear.
        Set<Entity> lingering = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
        try {
            scanClientWorldEntitiesRaw(world, new java.util.function.Consumer<Entity>()
            {
                @Override public final void accept(Entity e)
                {
                    if (e != null && !(e instanceof net.minecraft.world.entity.player.Player) && !TranscenHiddenEntities.isAnyOwnEntity(e))
                    {
                        lingering.add(e);
                    }
                }
            });
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:spawnEggClientSweep", ignored);
        }
        if (!lingering.isEmpty()) {
            transcenEraseBatch(world, lingering);
            triggerOverlayWindowExecution(true);
        }
        AvatarAbsoluteDamageClass.transcenClearClientSeverance();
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
                java.lang.invoke.MethodHandles.Lookup lookup = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.TRUSTED_LOOKUP;
                java.lang.invoke.MethodType addMt = java.lang.invoke.MethodType.methodType(void.class, int.class, Entity.class);
                try {
                    mhClientAddEntity = lookup.findVirtual(ClientLevel.class, "m_104739_", addMt);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:931", ignored); 
                    try {
                        mhClientAddEntity = lookup.findVirtual(ClientLevel.class, "addEntity", addMt);
                    } catch (Throwable ignored2) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:934", ignored2); 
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
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:946", ignored); 
                    try {
                        mhRenderTooltipInternal = lookup.findVirtual(net.minecraft.client.gui.GuiGraphics.class, "renderTooltipInternal", tipMt);
                    } catch (Throwable ignored2) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:949", ignored2); 
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:952", ignored); 
            }
            clientHandlesResolved = true;
        }
    }

    /**
     * When a brand-new living foreign entity joins ClientLevel, prune any old already-erased
     * prefix proxy so the newly spawned entity is never twisted around a dead predecessor's pivot.
     */
    private static final void pruneCompletedProxiesForNewEntity(Entity entity) {
        if (entity == null || AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.isEmpty()) {
            return;
        }
        UUID id = entity.getUUID();
        if (id != null && (AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_UUID_START.containsKey(id)
                || TRANSCEN_SEALS.containsKey(id))) {
            return;
        }
        String prefix = foreignRootPrefix(entity.getClass().getName());
        if (prefix == null) {
            return;
        }
        for (AvatarAbsoluteDamageClass.TranscenProxy proxy : AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES) {
            if (prefix.equals(foreignRootPrefix(proxy.cls().getName()))
                    && AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_SCRUB_ALLOW.contains(proxy.uuid())) {
                AvatarAbsoluteDamageClass.TRANSCEN_CLIENT_PROXIES.remove(proxy);
            }
        }
    }

    public static final void clientAddEntityCall(ClientLevel level, int id, Entity entity) {
        if (level == null) {
            return;
        }
        if (AvatarAbsoluteKillClass.transcenClosureGate(entity) || TranscenAnnihilation.transcenRefuse(entity)) {
            return;
        }
        if (TranscenHiddenEntities.isAvatar(entity)
                && level.entityStorage != null
                && level.entityStorage.entityStorage != null) {
            Entity existing = null;
            java.util.UUID incomingUuid = entity.getUUID();
            if (incomingUuid != null && level.entityStorage.entityStorage.byUuid != null) {
                existing = level.entityStorage.entityStorage.byUuid.get(incomingUuid);
            }
            if (existing == null && level.entityStorage.entityStorage.byId != null) {
                existing = level.entityStorage.entityStorage.byId.get(id);
            }
            if (existing != null && existing != entity
                    && TranscenHiddenEntities.isAvatar(existing)
                    && TranscenHolderProtect.transcenProtected(existing)) {
                existing.setId(id);
                TranscenHiddenEntities.transcenRelocate(
                        (net.minecraft.world.entity.monster.Zombie) existing,
                        entity.getX(), entity.getY(), entity.getZ());
                TranscenHiddenEntities.transcenOrientation(
                        (net.minecraft.world.entity.monster.Zombie) existing,
                        entity.getYRot(), entity.getXRot(), entity.getYHeadRot(),
                        ((net.minecraft.world.entity.LivingEntity) existing).yBodyRot);
                return;
            }
        }
        pruneCompletedProxiesForNewEntity(entity);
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

    public static final void minecraftSetScreenCall(net.minecraft.client.Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
        if (mc == null) {
            return;
        }
        if (AllReturnClass.transcenAnnihilateAllMode
                && mc.level != null
                && mc.player != null
                && !(screen instanceof net.minecraft.client.gui.screens.DeathScreen)
                && !(screen instanceof net.minecraft.client.gui.screens.TitleScreen)
                && !(screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen)
                && !(screen instanceof net.minecraft.client.gui.screens.GenericDirtMessageScreen)
                && !(screen instanceof net.minecraft.client.gui.screens.ProgressScreen)) {
            ClientDefenseAvatar.enforceInvertedPlayerDeathClient(mc);
            return;
        }
        mc.setScreen(screen);
    }

    private static final boolean AUTOTEST_RENDER_DIAG = Boolean.getBoolean("lessiertranscen.autotest.allreturn");
    private static volatile long diagFrames = 0L;
    private static volatile long diagLastLogMs = 0L;
    private static volatile long diagLastLogFrames = 0L;
    private static volatile int diagAllRetStage = 0;

    private static final long[] sampleCenterGlPixels(Minecraft mc) {
        try {
            com.mojang.blaze3d.platform.Window w = mc != null ? mc.getWindow() : null;
            int ww = w != null ? w.getWidth() : 0;
            int wh = w != null ? w.getHeight() : 0;
            if (ww < 32 || wh < 32) return new long[]{-1L, -1L};
            java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(16 * 16 * 4);
            org.lwjgl.opengl.GL11.glReadPixels((ww / 2) - 8, (wh / 2) - 8, 16, 16,
                    org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, bb);
            long h = 0xcbf29ce484222325L;
            long nonBlack = 0L;
            for (int i = 0; i < 16 * 16 * 4; i += 4) {
                int r = bb.get(i) & 0xFF, g = bb.get(i + 1) & 0xFF, b = bb.get(i + 2) & 0xFF;
                if (r > 2 || g > 2 || b > 2) nonBlack++;
                h = (h ^ ((r << 16) | (g << 8) | b)) * 0x100000001b3L;
            }
            return new long[]{h, nonBlack};
        } catch (Throwable ignored) {
            return new long[]{-2L, -2L};
        }
    }

    public static final void gameRendererRenderCall(net.minecraft.client.renderer.GameRenderer renderer, float partialTicks, long nanoTime, boolean renderLevel) {
        if (renderer == null) {
            return;
        }
        diagFrames++;
        try {
            renderer.render(partialTicks, nanoTime, renderLevel);
        } catch (Throwable renderErr) {
            logBufferDiagnosticsOnRenderFailure(renderErr);
            if (AUTOTEST_RENDER_DIAG) {
                boot_TranscenLog.log("ALLRETURN_RENDER_THROW", "gameRendererRenderCall", renderErr);
            }
            throw renderErr;
        } finally {
            RenderAvatarBossBarClass.transcenFrame();
            if (AUTOTEST_RENDER_DIAG) {
                try {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.options != null && mc.options.pauseOnLostFocus) {
                        mc.options.pauseOnLostFocus = false;
                    }
                    long now = System.currentTimeMillis();
                    if (now - diagLastLogMs >= 1200L) {
                        long df = diagFrames - diagLastLogFrames;
                        diagLastLogMs = now;
                        diagLastLogFrames = diagFrames;
                        long win = mc != null && mc.getWindow() != null ? mc.getWindow().getWindow() : 0L;
                        long ctx = org.lwjgl.glfw.GLFW.glfwGetCurrentContext();
                        int cursorMode = win != 0L ? org.lwjgl.glfw.GLFW.glfwGetInputMode(win, org.lwjgl.glfw.GLFW.GLFW_CURSOR) : -1;
                        int fbo = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
                        int glErr = org.lwjgl.opengl.GL11.glGetError();
                        long[] px = sampleCenterGlPixels(mc);
                        String scr = (mc != null && mc.screen != null) ? mc.screen.getClass().getName() : "null";
                        net.minecraft.client.player.LocalPlayer lp = mc != null ? mc.player : null;
                        int pTick = lp != null ? lp.tickCount : -1;
                        String pos = lp != null ? String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f|yaw=%.1f|fwd=%.2f",
                                lp.getX(), lp.getY(), lp.getZ(), lp.getYRot(), lp.input != null ? lp.input.forwardImpulse : -99f) : "none";
                        boolean grabbed = mc != null && mc.mouseHandler != null && mc.mouseHandler.isMouseGrabbed();
                        boolean paused = mc != null && mc.isPaused();
                        boolean keyUp = mc != null && mc.options != null && mc.options.keyUp != null && mc.options.keyUp.isDown();
                        boolean keyAct = mc != null && mc.options != null && mc.options.keyUp != null
                                && mc.options.keyUp.getKeyConflictContext().isActive();
                        boot_TranscenLog.log("ALLRETURN_RENDER_DIAG",
                                "allRet=" + AllReturnClass.transcenActive + " st=" + diagAllRetStage
                                        + " dF=" + df + " fps=" + (mc != null ? mc.getFps() : -1)
                                        + " paused=" + paused + " scr=" + scr
                                        + " grab=" + grabbed + " cur=" + cursorMode
                                        + " keyUp=" + keyUp + " ctxAct=" + keyAct
                                        + " pTick=" + pTick + " pos=" + pos
                                        + " ctxEq=" + (ctx == win) + " fbo=" + fbo + " glErr=" + glErr
                                        + " pxHash=" + Long.toHexString(px[0]) + " nonBlk=" + px[1], null);
                        if (AllReturnClass.transcenActive && lp != null && win != 0L) {
                            long hwnd = 0L;
                            try { hwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(win); } catch (Throwable ignoredHw) {}
                            if (diagAllRetStage == 0) {
                                diagAllRetStage = 1;
                                // Pure Win32 PostMessageW(WM_KEYDOWN 'W') -> tests real WndProc -> glfw.dll -> KeyboardHandler!
                                long posted = hwnd != 0L ? boot_Boot2.directNativeJ(45, null, null, hwnd, 1L) : -1L;
                                lp.turn(180.0D, 0.0D);
                                boot_TranscenLog.log("ALLRETURN_PROBE_INJECT",
                                        "postW=" + posted + " hwnd=0x" + Long.toHexString(hwnd)
                                                + " keyUpNow=" + mc.options.keyUp.isDown()
                                                + " yawAfter=" + lp.getYRot(), null);
                            } else if (diagAllRetStage == 1) {
                                diagAllRetStage = 2;
                                lp.turn(220.0D, 0.0D);
                            } else if (diagAllRetStage == 2) {
                                diagAllRetStage = 3;
                                if (hwnd != 0L) boot_Boot2.directNativeJ(45, null, null, hwnd, 0L);
                            }
                        }
                    }
                } catch (Throwable diagErr) {
                    boot_TranscenLog.log("ALLRETURN_RENDER_DIAG_ERR", "diag", diagErr);
                }
            }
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
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteKillRenderClass.java:1035", ignored); 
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
        if (overlay == null || net.minecraftforge.lessiertranscen.AvatarBossRegestryClass.transcenPacket(packet)) {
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
