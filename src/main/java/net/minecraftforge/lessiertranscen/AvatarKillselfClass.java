package net.minecraftforge.lessiertranscen;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=net.minecraftforge.lessiertranscen.TranscenMod.MODID)
public final class AvatarKillselfClass extends SavedData
{

    // ===== merged from AvatarKillselfClass =====
    private long transcenEpoch;
    private static final AvatarKillselfClass transcenData(ServerLevel level)
    {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new java.util.function.Function<CompoundTag,AvatarKillselfClass>()
        {
            @Override public final AvatarKillselfClass apply(CompoundTag tag)
            {AvatarKillselfClass data=new AvatarKillselfClass();data.transcenEpoch=tag.getLong("Epoch");return data;}
        },new java.util.function.Supplier<AvatarKillselfClass>()
        {
            @Override public final AvatarKillselfClass get()
            {return new AvatarKillselfClass();}
        },"lessiertranscen_clear");
    }
    static final long transcenCurrent(ServerLevel level)
    {return transcenData(level).transcenEpoch;}
    static final void transcenAdvance(ServerLevel level)
    {AvatarKillselfClass data=transcenData(level);data.transcenEpoch++;data.setDirty();}
    public final CompoundTag save(CompoundTag tag)
    {tag.putLong("Epoch",transcenEpoch);return tag;}

    // ===== merged from AvatarKillselfClass =====
    private static final ThreadLocal<Set<Entity>> TRANSCEN_ALLOWED=new ThreadLocal<Set<Entity>>()
    {
        @Override protected final Set<Entity> initialValue()
        {return Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());}
    };
static final boolean transcenAllowed(Entity entity)
{return TRANSCEN_ALLOWED.get().contains(entity);}
    static final void transcenClear(ServerLevel world,Collection<Entity> loaded,Player holder)
    {
        Set<Entity> previous=TRANSCEN_ALLOWED.get();Set<Entity> targets=Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());
        for(Entity entity:loaded)if(entity!=holder&&!(TranscenHiddenEntities.isAvatar(entity))&&entity.level()==world)targets.add(entity);
        TRANSCEN_ALLOWED.set(targets);
        try
        {
            AvatarAbsoluteKillClass.transcenPurgeBatch(world,targets);
            for(Entity entity:targets)if(entity instanceof ServerPlayer)((ServerPlayer)entity).connection.disconnect(net.minecraft.network.chat.Component.literal("Entity cleared."));
        }finally
        {TRANSCEN_ALLOWED.set(previous);}
    }

    // ===== merged from AvatarKillselfClass =====
    private static final String TRANSCEN_EPOCH="TranscenSkillClearEpoch";
    private static final Map<Entity,Level> TRANSCEN_SKILLS=Collections.synchronizedMap(new IdentityHashMap<Entity,Level>());
private static final boolean transcenSkill(Entity entity)
{return TranscenHiddenEntities.isArrow(entity)||TranscenHiddenEntities.isFireball(entity)||TranscenHiddenEntities.isKillerPotion(entity)||TranscenHiddenEntities.isLightning(entity);}
    @SubscribeEvent public static final void transcenJoin(EntityJoinLevelEvent event)
    {
        Entity entity=event.getEntity();if(!transcenSkill(entity))return;
        if(event.getLevel() instanceof ServerLevel)
        {ServerLevel world=(ServerLevel)event.getLevel();CompoundTag data=entity.getPersistentData();long epoch=AvatarKillselfClass.transcenCurrent(world);
            if(data.contains(TRANSCEN_EPOCH)&&data.getLong(TRANSCEN_EPOCH)<epoch)
            {event.setCanceled(true);transcenRetireSkill(entity);return;}
            data.putLong(TRANSCEN_EPOCH,epoch);
        }
        TRANSCEN_SKILLS.put(entity,event.getLevel());
    }
    @SubscribeEvent public static final void transcenLeave(EntityLeaveLevelEvent event)
    {TRANSCEN_SKILLS.remove(event.getEntity());}
    @SubscribeEvent public static final void transcenUnload(LevelEvent.Unload event)
    {
        synchronized(TRANSCEN_SKILLS)
        {
            for(Iterator<Level> iterator=TRANSCEN_SKILLS.values().iterator();iterator.hasNext();)
            {
                if(iterator.next()==event.getLevel())iterator.remove();
            }
        }
    }
    private static final void transcenRetireSkill(Entity entity)
    {
        if(TranscenHiddenEntities.isArrow(entity))TranscenHiddenEntities.transcenVanish((AbstractArrow) entity, !entity.level().isClientSide);
        else if(TranscenHiddenEntities.isFireball(entity))TranscenHiddenEntities.transcenDiscard((LargeFireball) entity);
        else if(TranscenHiddenEntities.isKillerPotion(entity))TranscenHiddenEntities.transcenDiscard((ThrownPotion) entity);
        else if(TranscenHiddenEntities.isLightning(entity))TranscenHiddenEntities.transcenDiscard((LightningBolt) entity);
        transcenHardDetachOwn(entity);
        TRANSCEN_SKILLS.remove(entity);
    }

    /** Hardcoded direct container detachment for our own Avatar/skill self-clear (never loosens AvatarEntityDefenseClass). */
    static final void transcenHardDetachOwn(Entity entity)
    {
        if(entity==null||!net.minecraftforge.lessiertranscen.TranscenNative.isOwnCaller(AvatarKillselfClass.class))return;
        Level level=entity.level();
        if(level instanceof ServerLevel)
        {
            ServerLevel world=(ServerLevel)level;
            int id=entity.getId();
            UUID uuid=entity.getUUID();
            try
            {
                net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket pkt=new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(id);
                for(ServerPlayer viewer:world.players())
                {
                    if(viewer!=null&&viewer.connection!=null)viewer.connection.send(pkt);
                }
            }catch(Throwable ignored){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarKillselfClass.java:126", ignored); }
            try
            {
                Int2ObjectMap<net.minecraft.server.level.ChunkMap.TrackedEntity> tracking=AvatarAbsoluteKillClass.transcenCopyInts(world.getChunkSource().chunkMap.entityMap);
                tracking.remove(id);
                world.getChunkSource().chunkMap.entityMap=tracking;
            }catch(Throwable ignored){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarKillselfClass.java:132", ignored); }
            try
            {
                Int2ObjectMap<Entity> byId=AvatarAbsoluteKillClass.transcenCopyInts(world.entityManager.visibleEntityStorage.byId);
                byId.remove(id);
                world.entityManager.visibleEntityStorage.byId=byId;
                Map<UUID,Entity> byUuid=AvatarAbsoluteKillClass.transcenCopyMap(world.entityManager.visibleEntityStorage.byUuid);
                byUuid.remove(uuid);
                world.entityManager.visibleEntityStorage.byUuid=byUuid;
                Set<UUID> known=new HashSet<UUID>(world.entityManager.knownUuids);
                known.remove(uuid);
                world.entityManager.knownUuids=known;
            }catch(Throwable ignored){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarKillselfClass.java:144", ignored); }
            try
            {
                Int2ObjectMap<Entity> active=AvatarAbsoluteKillClass.transcenCopyInts(world.entityTickList.active);
                active.remove(id);
                world.entityTickList.active=active;
                Int2ObjectMap<Entity> passive=AvatarAbsoluteKillClass.transcenCopyInts(world.entityTickList.passive);
                passive.remove(id);
                world.entityTickList.passive=passive;
                if(world.entityTickList.iterated!=null)
                {
                    Int2ObjectMap<Entity> iterated=AvatarAbsoluteKillClass.transcenCopyInts(world.entityTickList.iterated);
                    iterated.remove(id);
                    world.entityTickList.iterated=iterated;
                }
            }catch(Throwable ignored){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarKillselfClass.java:159", ignored); }
            try
            {
                if(entity instanceof Mob)
                {
                    Set<Mob> nav=new HashSet<Mob>(world.navigatingMobs);
                    nav.remove(entity);
                    world.navigatingMobs=nav;
                }
                for(net.minecraft.world.level.entity.EntitySection<Entity> section:new ArrayList<net.minecraft.world.level.entity.EntitySection<Entity>>(world.entityManager.sectionStorage.sections.values()))
                {
                    if(section!=null&&section.storage!=null&&section.storage.allInstances.contains(entity))
                    {
                        List<Entity> remaining=AvatarAbsoluteKillClass.transcenCopyList(section.storage.allInstances);
                        remaining.remove(entity);
                        HashMap<Class<?>,List<Entity>> byClass=new HashMap<Class<?>,List<Entity>>();
                        byClass.put(section.storage.baseClass,remaining);
                        section.storage.allInstances=remaining;
                        section.storage.byClass=byClass;
                    }
                }
            }catch(Throwable ignored){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarKillselfClass.java:180", ignored); }
        }else if(level!=null&&level.isClientSide)
        {
            net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenHardDetachOwnClient(entity);
        }
        entity.removalReason=Entity.RemovalReason.DISCARDED;
        entity.isAddedToWorld=false;
        entity.canUpdate=false;
        entity.levelCallback=EntityInLevelCallback.NULL;
    }
    static final void transcenClear(Level world)
    {
        Set<Entity> entities=Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());
        synchronized(TRANSCEN_SKILLS)
        {
            for(Map.Entry<Entity,Level> entry:TRANSCEN_SKILLS.entrySet())if(entry.getValue()==world)entities.add(entry.getKey());
        }
        if(world instanceof ServerLevel)
        {ServerLevel server=(ServerLevel)world;for(Entity entity:AvatarAbsoluteKillClass.transcenEntities(server))
        {if(transcenSkill(entity))entities.add(entity);}}
        else for(Entity entity:world.getEntities().getAll())
        {if(transcenSkill(entity))entities.add(entity);}
        for(Entity entity:entities)transcenRetireSkill(entity);
        TranscenArrowLifetime.transcenClear(world);
    }
    static final void transcenClearClient()
    {
        Set<Level> worlds=Collections.newSetFromMap(new IdentityHashMap<Level,Boolean>());
        synchronized(TRANSCEN_SKILLS)
        {for(Level world:TRANSCEN_SKILLS.values())if(world.isClientSide)worlds.add(world);}
        for(Level world:worlds)transcenClear(world);
    }

    // ===== merged from AvatarKillselfClass =====
    private static final Map<SynchedEntityData,Int2ObjectMap<SynchedEntityData.DataItem<?>>> TRANSCEN_ARCHIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Entity> TRANSCEN_STARTED=Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
public static final SynchedEntityData.DataItem<?> transcenItem(Object data,EntityDataAccessor<?> accessor)
{
        Int2ObjectMap<SynchedEntityData.DataItem<?>> archive=TRANSCEN_ARCHIVE.get(data);return archive==null?null:archive.get(accessor.getId());
    }
    static final void transcenRetire(final Entity entity)
    {
        if(AvatarAbsoluteKillClass.transcenExempt(entity)||!TRANSCEN_STARTED.add(entity))return;
        UUID root=AvatarAbsoluteKillClass.transcenMark(entity);
        try(AvatarAbsoluteKillClass.TranscenScope scope=AvatarAbsoluteKillClass.transcenEnter(root))
        {
            final EntityInLevelCallback callback=entity.levelCallback;
            if(callback!=null&&callback!=EntityInLevelCallback.NULL)for(final Entity.RemovalReason reason:Entity.RemovalReason.values())transcenAttempt(entity,"callback."+reason,new Runnable()
            {@Override public final void run()
            {callback.onRemove(reason);}});
            for(final Entity.RemovalReason reason:Entity.RemovalReason.values())
            {
                transcenAttempt(entity,"setRemoved."+reason,new Runnable()
                {@Override public final void run()
                {entity.setRemoved(reason);}});
                transcenAttempt(entity,"remove."+reason,new Runnable()
                {@Override public final void run()
                {entity.remove(reason);}});
            }
            transcenAttempt(entity,"discard",new Runnable()
            {@Override public final void run()
            {entity.discard();}});
            transcenAttempt(entity,"forge.remove",new Runnable()
            {@Override public final void run()
            {entity.onRemovedFromWorld();}});
            transcenAttempt(entity,"forge.listeners",new Runnable()
            {@Override public final void run()
            {MinecraftForge.EVENT_BUS.unregister(entity);}});
            transcenAttempt(entity,"persistentData",new Runnable()
            {@Override public final void run()
            {CompoundTag tag=entity.getPersistentData();for(String key:new ArrayList<String>(tag.getAllKeys()))tag.remove(key);}});
            transcenAttempt(entity,"synchedData",new Runnable()
            {@Override public final void run()
            {
                SynchedEntityData data=entity.getEntityData();Int2ObjectOpenHashMap<SynchedEntityData.DataItem<?>> erased=new Int2ObjectOpenHashMap<SynchedEntityData.DataItem<?>>(data.itemsById);
                for(SynchedEntityData.DataItem<?> item:erased.values())transcenEraseItem(item);
                TRANSCEN_ARCHIVE.put(data,erased);data.itemsById=new Int2ObjectOpenHashMap<>();
            }});
        }
    }
    private static final void transcenAttempt(Entity entity,String stage,Runnable action)
    {
        try
        {action.run();}catch(RuntimeException|LinkageError failure)
        {net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("RETIRE_FAIL","stage="+stage+" uuid="+entity.getUUID(),failure);}
    }
    @SuppressWarnings("unchecked") private static final void transcenEraseItem(SynchedEntityData.DataItem item)
    {
        Object value=item.getValue(),erased=value;
        if(value instanceof Byte)erased=(byte)0;else if(value instanceof Short)erased=(short)0;
        else if(value instanceof Integer)erased=0;else if(value instanceof Long)erased=0L;
        else if(value instanceof Float)erased=0F;else if(value instanceof Double)erased=0D;
        else if(value instanceof Boolean)erased=false;else if(value instanceof String)erased="";
        else if(value instanceof Optional<?>)erased=Optional.empty();
        else if(value instanceof net.minecraft.nbt.CompoundTag)erased=new net.minecraft.nbt.CompoundTag();
        else if(value instanceof net.minecraft.nbt.ListTag)erased=new net.minecraft.nbt.ListTag();
        else if(value instanceof net.minecraft.world.item.ItemStack)erased=net.minecraft.world.item.ItemStack.EMPTY;
        else if(value instanceof net.minecraft.network.chat.Component)erased=net.minecraft.network.chat.Component.empty();
        else if(value instanceof net.minecraft.core.BlockPos)erased=net.minecraft.core.BlockPos.ZERO;
        else if(value instanceof net.minecraft.world.phys.Vec3)erased=net.minecraft.world.phys.Vec3.ZERO;
        else if(value instanceof UUID)erased=new UUID(0,0);else if(value instanceof Pose)erased=Pose.STANDING;
        item.setValue(erased);item.setDirty(true);
    }
}
