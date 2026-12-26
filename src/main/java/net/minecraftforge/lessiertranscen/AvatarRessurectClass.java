package net.minecraftforge.lessiertranscen;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.*;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Captured identities plus separate repair steps for indexes, sections, ticking and tracking. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class AvatarRessurectClass
{
    private static final Object RECORDS_LOCK=new Object();
    static volatile int RECORDS_REV=2;
    private static volatile TranscenRecord[] RECORDS=new TranscenRecord[0];
    private static final long[] EMPTY_LONGS=new long[0];
    private static volatile int[] PROTECTED_ID_SNAPSHOT=new int[0];
    private static volatile UUID[] PROTECTED_UUID_SNAPSHOT=new UUID[0];
    private static volatile long lastSingletonSweepNanos;
    static final int[] protectedIdSnapshot()
    {return PROTECTED_ID_SNAPSHOT;}
    private static final void rebuildProtectedSnapshots()
    {
        TranscenRecord[] snap=RECORDS;
        int size=snap.length;
        if(size==0)
        {
            PROTECTED_ID_SNAPSHOT=new int[0];
            PROTECTED_UUID_SNAPSHOT=new UUID[0];
            return;
        }
        int[] ids=new int[size];
        UUID[] uuids=new UUID[size];
        int p=0;
        for(int i=0;i<size;i++)
        {
            TranscenRecord r=snap[i];
            if(r==null)continue;
            ids[p]=r.transcenId;
            uuids[p]=r.transcenUuid;
            p++;
        }
        if(p<size)
        {
            ids=Arrays.copyOf(ids,p);
            uuids=Arrays.copyOf(uuids,p);
        }
        TranscenHolderProtect.registerProtectedArray(ids);
        TranscenHolderProtect.registerProtectedArray(uuids);
        PROTECTED_ID_SNAPSHOT=ids;
        PROTECTED_UUID_SNAPSHOT=uuids;
    }
    private static final TranscenRecord findRecord(Zombie avatar)
    {
        if(avatar==null)return null;
        TranscenRecord[] snap=RECORDS;
        for(int i=0;i<snap.length;i++)
        {
            TranscenRecord r=snap[i];
            if(r!=null&&r.transcenEntity==avatar)return r;
        }
        return null;
    }
    private static final Map<EntityTickList,Level> TRANSCEN_TICK_WORLDS=new TranscenWeakIdentityMap<>();
    private static final Set<Integer> CLIENT_RESYNC_IDS=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Map<Zombie,Long> TRANSCEN_TICKED_STEP=new TranscenWeakIdentityMap<>();
    private static final Map<Zombie,Long> TRANSCEN_TICKED_WALL=new TranscenWeakIdentityMap<>();
    static
    {
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_TICK_WORLDS);
        TranscenHolderProtect.registerProtectedContainer(CLIENT_RESYNC_IDS);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_TICKED_STEP);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_TICKED_WALL);
    }
    private static final ThreadLocal<Boolean> TRANSCEN_REPAIR=new ThreadLocal<Boolean>()
    {
        @Override protected final Boolean initialValue()
        {return Boolean.FALSE;}
    };
    private static final ThreadLocal<Boolean> TRANSCEN_FORCE_TICK=new ThreadLocal<Boolean>()
    {
        @Override protected final Boolean initialValue()
        {return Boolean.FALSE;}
    };
    private static final BiPredicate<Integer,Entity> PROTECTED_ID_ENTITY=new BiPredicate<Integer,Entity>()
    {
        @Override public final boolean test(Integer key,Entity value)
        {return TranscenHolderProtect.transcenProtected(value);}
    };
    private static final BiPredicate<UUID,Entity> PROTECTED_UUID_ENTITY=new BiPredicate<UUID,Entity>()
    {
        @Override public final boolean test(UUID key,Entity value)
        {return TranscenHolderProtect.transcenProtected(value);}
    };
    private static final BiPredicate<Integer,ChunkMap.TrackedEntity> PROTECTED_TRACKED_ENTITY=new BiPredicate<Integer,ChunkMap.TrackedEntity>()
    {
        @Override public final boolean test(Integer key,ChunkMap.TrackedEntity value)
        {return TranscenHolderProtect.transcenProtected(value.entity);}
    };
    private static final Predicate<Mob> PROTECTED_NAVIGATING_MOB=new Predicate<Mob>()
    {
        @Override public final boolean test(Mob mob)
        {return TranscenHolderProtect.transcenProtected(mob);}
    };
    private static final Predicate<Entity> PROTECTED_SECTION_ENTITY=new Predicate<Entity>()
    {
        @Override public final boolean test(Entity entity)
        {return TranscenHolderProtect.transcenSectionProtected(entity);}
    };
    private static final Function<Zombie,TranscenRecord> CREATE_RECORD=new Function<Zombie,TranscenRecord>()
    {
        @Override public final TranscenRecord apply(Zombie avatar)
        {return new TranscenRecord(avatar);}
    };
    private AvatarRessurectClass()
    {}
    static final void transcenMarkTicked(Zombie avatar)
    {if(avatar!=null&&avatar.level()!=null)
    {TRANSCEN_TICKED_STEP.put(avatar,avatar.level().getGameTime());TRANSCEN_TICKED_WALL.put(avatar,System.nanoTime());}}
    public static final void transcenEnsureTicked(Level world)
    {
        if(world==null)return;
        AvatarAbsoluteDamageClass.transcenLevelTick(world);
        TranscenArrowLifetime.transcenLevelTick(world);
        net.minecraftforge.lessiertranscen.EternalIceBlock.transcenLevelTick(world);
        if(TRANSCEN_FORCE_TICK.get())return;
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureLevelKlass(world);
        Collection<Zombie> avatars=AvatarEntityDefenseClass.transcenAll(world);
        if(avatars.isEmpty())return;
        TRANSCEN_FORCE_TICK.set(true);
        try
        {
            long step=world.getGameTime();
            long nowNs=System.nanoTime();
            for(Zombie avatar:avatars)
            {
                net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(avatar);
                if(!TranscenHolderProtect.transcenProtected(avatar)||avatar.level()!=world)continue;
                avatar.canUpdate=true;
                Long last=TRANSCEN_TICKED_STEP.get(avatar);
                Long lastWall=TRANSCEN_TICKED_WALL.get(avatar);
                // Normal tick: skip if already ticked at this gameTime; under time-stop (frozen gameTime), still drive at ~20 TPS.
                if(last!=null&&last.longValue()==step&&(lastWall==null||nowNs-lastWall.longValue()<40_000_000L))continue;
                avatar.setOldPosAndRot();
                if(TranscenHiddenEntities.isAvatar(avatar))
                {TranscenHiddenEntities.transcenDriveTick((Zombie) avatar);}
                else avatar.tick();
            }
        }finally
        {TRANSCEN_FORCE_TICK.set(false);}
    }
    /** Low-level direct ServerLevel insertion bypassing ServerLevel.addEntity / EntityJoinLevelEvent Mixins. */
    static final boolean transcenAddEntityDirect(ServerLevel world,Entity entity)
    {
        if(world==null||entity==null)return false;
        PersistentEntitySectionManager<Entity> manager=world.entityManager;
        EntityLookup<Entity> lookup=manager.visibleEntityStorage;
        int id=entity.getId();
        UUID uuid=entity.getUUID();
        entity.removalReason=null;
        entity.isAddedToWorld=true;
        entity.canUpdate=true;
        lookup.byId.put(id,entity);
        lookup.byUuid.put(uuid,entity);
        manager.knownUuids.add(uuid);
        long initSec=SectionPos.asLong(entity.blockPosition());
        EntitySection<Entity> initSection=manager.sectionStorage.getOrCreateSection(initSec);
        initSection.add(entity);
        if (TranscenHiddenEntities.isAvatar(entity)) {
            sectionAddDirect(initSection, entity);
        }
        ChunkMap map=world.getChunkSource().chunkMap;
        EntityType<?> type=entity.getType();
        ChunkMap.TrackedEntity tracked=map.new TrackedEntity(entity,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        map.entityMap.put(id,tracked);
        tracked.updatePlayers(world.players());
        if(world.entityTickList.passive==world.entityTickList.active)
        {
            world.entityTickList.passive=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        }
        world.entityTickList.add(entity);
        entity.levelCallback=new EntityInLevelCallback()
        {
            private long currentKey=initSec;
            private EntitySection<Entity> currentSection=initSection;
            @Override public final void onMove()
            {
                long nextKey=SectionPos.asLong(entity.blockPosition());
                if(nextKey!=currentKey)
                {
                    currentSection.remove(entity);
                    currentKey=nextKey;
                    currentSection=manager.sectionStorage.getOrCreateSection(nextKey);
                    currentSection.add(entity);
                }
            }
            @Override public final void onRemove(Entity.RemovalReason reason)
            {
                AvatarDefense1.transcenAttempt(entity, "directCallback.onRemove", reason);
                if (TranscenHolderProtect.transcenProtected(entity)) {
                    markClientResyncNeeded(id);
                    return;
                }
                currentSection.remove(entity);
                world.entityTickList.remove(entity);
                lookup.byId.remove(id);
                lookup.byUuid.remove(uuid);
                manager.knownUuids.remove(uuid);
                ChunkMap.TrackedEntity removedTracked=map.entityMap.remove(id);
                if(removedTracked!=null)removedTracked.broadcastRemoved();
                entity.isAddedToWorld=false;
            }
        };
        return true;
    }
    static final int transcenKey(Zombie avatar)
    {TranscenRecord record=findRecord(avatar);return record==null?avatar.getId():record.transcenId;}
    static final UUID transcenSign(Zombie avatar)
    {TranscenRecord record=findRecord(avatar);return record==null?avatar.getUUID():record.transcenUuid;}
    static final void transcenEnsureCaptured(Zombie avatar)
    {
        if(avatar==null||avatar.level()==null)return;
        Level world=avatar.level();
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.registerAvatar(avatar);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.registerLevel(world);
        if(findRecord(avatar)==null)
        {
            List<Zombie> superseded=null;
            synchronized(RECORDS_LOCK)
            {
                if(findRecord(avatar)==null)
                {
                    int seq=RECORDS_REV;
                    RECORDS_REV=seq+1;
                    TranscenRecord[] cur=RECORDS;
                    UUID newUuid=avatar.getUUID();
                    int newId=avatar.getId();
                    if(world.isClientSide)
                    {
                        List<TranscenRecord> kept=new ArrayList<>(cur.length+1);
                        for(int i=0;i<cur.length;i++)
                        {
                            TranscenRecord r=cur[i];
                            if(r==null||r.transcenEntity==null)continue;
                            if(r.world()==world&&r.transcenEntity!=avatar
                                    &&(r.transcenId==newId||(newUuid!=null&&newUuid.equals(r.transcenUuid))))
                            {
                                if(superseded==null)superseded=new ArrayList<>(2);
                                superseded.add(r.transcenEntity);
                                continue;
                            }
                            kept.add(r);
                        }
                        kept.add(new TranscenRecord(avatar));
                        RECORDS=kept.toArray(new TranscenRecord[0]);
                    }else
                    {
                        TranscenRecord[] next=Arrays.copyOf(cur,cur.length+1);
                        next[cur.length]=new TranscenRecord(avatar);
                        RECORDS=next;
                    }
                    rebuildProtectedSnapshots();
                    RECORDS_REV=seq+2;
                }
            }
            if(superseded!=null)
            {
                for(int i=0;i<superseded.size();i++)
                {
                    Zombie old=superseded.get(i);
                    TRANSCEN_TICKED_STEP.remove(old);
                    TRANSCEN_TICKED_WALL.remove(old);
                    net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.unregisterAvatar(old);
                    net.minecraftforge.lessiertranscen.TranscenNative.purgeEntity(old);
                }
            }
        }
    }
    static final void transcenCapture(Zombie avatar)
    {
        transcenEnsureCaptured(avatar);transcenMaintain(avatar.level());
    }
    static final int totalTrackedCount()
    {
        TranscenRecord[] snap=RECORDS;
        int count=0;
        for(int i=0;i<snap.length;i++)
        {
            if(snap[i]!=null&&snap[i].transcenEntity!=null)count++;
        }
        return count;
    }
    static final List<Zombie> transcenRetained(Level world)
    {
        TranscenRecord[] snap=RECORDS;
        if(snap.length==0)return List.of();
        List<Zombie> retained=null;
        for(int i=0;i<snap.length;i++)
        {
            TranscenRecord record=snap[i];
            if(record!=null&&record.transcenEntity!=null&&record.world()==world&&TranscenHolderProtect.transcenProtected(record.transcenEntity))
            {
                if(retained==null)retained=new ArrayList<Zombie>(2);
                retained.add(record.transcenEntity);
            }
        }
        return retained==null?List.of():List.copyOf(retained);
    }
    static final long[] protectedSectionKeysForStorage(Object storageHost)
    {
        List<Zombie> avatars=AvatarEntityGetterClass.transcenAvatars(storageHost);
        if(avatars.isEmpty())return EMPTY_LONGS;
        int n=avatars.size();
        if(n==1)
        {
            Zombie a=avatars.get(0);
            return a==null?EMPTY_LONGS:new long[]{SectionPos.asLong(a.blockPosition())};
        }
        long[] keys=new long[n];
        int count=0;
        for(int i=0;i<n;i++)
        {
            Zombie a=avatars.get(i);
            if(a!=null)keys[count++]=SectionPos.asLong(a.blockPosition());
        }
        if(count==0)return EMPTY_LONGS;
        if(count<keys.length)keys=Arrays.copyOf(keys,count);
        Arrays.sort(keys);
        int uniq=1;
        for(int i=1;i<keys.length;i++)
        {
            if(keys[i]!=keys[uniq-1])keys[uniq++]=keys[i];
        }
        return uniq==keys.length?keys:Arrays.copyOf(keys,uniq);
    }
    @SuppressWarnings("unchecked")
    static final EntitySection<Entity> liveAvatarSection(EntitySectionStorage<?> storage,long secKey,Zombie avatar)
    {
        if(storage==null||avatar==null)return null;
        EntitySection<Entity> sec=(EntitySection<Entity>)storage.sections.get(secKey);
        if(sec==null)
        {
            sec=(EntitySection<Entity>)storage.getOrCreateSection(secKey);
        }
        if(sec!=null)
        {
            transcenSection(sec);
            if(!sectionContainsDirect(sec,avatar))
            {
                sectionAddDirect(sec,avatar);
            }
            TranscenHolderProtect.ensureLongMapOverlay((it.unimi.dsi.fastutil.longs.Long2ObjectMap)storage.sections,secKey,sec);
        }
        return sec;
    }
    static final void transcenForget(Zombie avatar)
    {
        AvatarDefense1.transcenReleased(avatar,"FORGET");
        synchronized(RECORDS_LOCK)
        {
            TranscenRecord[] cur=RECORDS;
            int idx=-1;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]!=null&&cur[i].transcenEntity==avatar){idx=i;break;}
            }
            if(idx>=0)
            {
                int seq=RECORDS_REV;
                RECORDS_REV=seq+1;
                if(cur.length==1)
                {
                    RECORDS=new TranscenRecord[0];
                }else
                {
                    TranscenRecord[] next=new TranscenRecord[cur.length-1];
                    System.arraycopy(cur,0,next,0,idx);
                    System.arraycopy(cur,idx+1,next,idx,cur.length-idx-1);
                    RECORDS=next;
                }
                rebuildProtectedSnapshots();
                RECORDS_REV=seq+2;
            }
        }
        TRANSCEN_TICKED_STEP.remove(avatar);TRANSCEN_TICKED_WALL.remove(avatar);net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.unregisterAvatar(avatar);
    }
    static final String transcenDescribe(Zombie avatar)
    {
        TranscenRecord record=findRecord(avatar);if(record==null)return "anchor=false";
        Level w=record.world();
        if(avatar.level()!=w)return "anchor=true,worldChanged=true";
        if(w instanceof ServerLevel)
        {
            ServerLevel world=(ServerLevel)w;
            PersistentEntitySectionManager<Entity> manager=world.entityManager;
            long secKey=SectionPos.asLong(avatar.blockPosition());
            EntitySection<Entity> section=manager.sectionStorage.sections.get(secKey);
            ChunkMap.TrackedEntity tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return "anchor=true,id="+(manager.visibleEntityStorage.byId.get(record.transcenId)==avatar)+",idOv="+TranscenHolderProtect.isOverlayIds(manager.visibleEntityStorage.byId)+",uuid="+(manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar)+",known="+manager.knownUuids.contains(record.transcenUuid)+",tick="+(world.entityTickList.active.get(record.transcenId)==avatar)+",section="+sectionContainsDirect(section,avatar)+",secIds="+manager.sectionStorage.sectionIds.contains(secKey)+",secOv="+TranscenHolderProtect.isOverlayLongSet(manager.sectionStorage.sectionIds)+",tracking="+(tracked!=null&&tracked.entity==avatar)+",viewers="+(tracked==null?-1:tracked.seenBy.size());
        }
        return net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenDescribe(w,record);
    }
    private static final boolean transcenComplete(Zombie avatar)
    {
        TranscenRecord record=findRecord(avatar);if(record==null||record.world()!=avatar.level())return false;
        Level w=record.world();
        if(w instanceof ServerLevel)
        {
            ServerLevel world=(ServerLevel)w;
            PersistentEntitySectionManager<Entity> manager=world.entityManager;
            long secKey=SectionPos.asLong(avatar.blockPosition());
            EntitySection<Entity> section=manager.sectionStorage.sections.get(secKey);
            ChunkMap.TrackedEntity tracked=world.getChunkSource().chunkMap.entityMap.get(record.transcenId);
            return TranscenHolderProtect.isOverlayIds(manager.visibleEntityStorage.byId)
                    && TranscenHolderProtect.isOverlayMap(manager.visibleEntityStorage.byUuid)
                    && TranscenHolderProtect.isOverlayLongMap(manager.sectionStorage.sections)
                    && TranscenHolderProtect.isOverlayLongSet(manager.sectionStorage.sectionIds)
                    && manager.visibleEntityStorage.byId.get(record.transcenId)==avatar
                    && manager.visibleEntityStorage.byUuid.get(record.transcenUuid)==avatar
                    && manager.knownUuids.contains(record.transcenUuid)
                    && world.entityTickList.active.get(record.transcenId)==avatar
                    && sectionContainsDirect(section,avatar)
                    && manager.sectionStorage.sectionIds.contains(secKey)
                    && tracked!=null&&tracked.entity==avatar;
        }
        return net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenComplete(w,record);
    }
    static final boolean transcenKnownUuid(UUID uuid)
    {
        if (uuid == null) return false;
        UUID[] snap = PROTECTED_UUID_SNAPSHOT;
        if (snap.length == 0) return false;
        for (int i = 0; i < snap.length; i++)
        {
            if (uuid.equals(snap[i])) return true;
        }
        return false;
    }
    static final boolean isProtectedEntityId(int id)
    {
        int[] snap = PROTECTED_ID_SNAPSHOT;
        if (snap.length == 0) return false;
        for (int i = 0; i < snap.length; i++)
        {
            if (snap[i] == id) return true;
        }
        return false;
    }
    static final boolean hasProtectedAvatarInTickList(EntityTickList list)
    {
        if (list == null) return false;
        Level world = TRANSCEN_TICK_WORLDS.get(list);
        if (world != null && !transcenRetained(world).isEmpty()) return true;
        if (list.active != null)
        {
            for (Entity e : list.active.values())
            {
                if (TranscenHolderProtect.transcenProtected(e)) return true;
            }
        }
        return false;
    }
    static final void markClientResyncNeeded(int id)
    {
        CLIENT_RESYNC_IDS.add(id);
    }
    static final void transcenClear(Level world)
    {
        synchronized(RECORDS_LOCK)
        {
            TranscenRecord[] cur=RECORDS;
            int kept=0;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]!=null&&cur[i].world()!=world)kept++;
            }
            if(kept!=cur.length)
            {
                int seq=RECORDS_REV;
                RECORDS_REV=seq+1;
                if(kept==0)
                {
                    RECORDS=new TranscenRecord[0];
                }else
                {
                    TranscenRecord[] next=new TranscenRecord[kept];
                    int p=0;
                    for(int i=0;i<cur.length;i++)
                    {
                        if(cur[i]!=null&&cur[i].world()!=world)next[p++]=cur[i];
                    }
                    RECORDS=next;
                }
                rebuildProtectedSnapshots();
                RECORDS_REV=seq+2;
            }
        }
        for(Map.Entry<EntityTickList,Level> entry:TRANSCEN_TICK_WORLDS.entrySet())
        {
            if(entry.getValue()==world)TRANSCEN_TICK_WORLDS.remove(entry.getKey(),entry.getValue());
        }
        for(Zombie z:TRANSCEN_TICKED_STEP.keySet())
        {
            if(z.level()==world)TRANSCEN_TICKED_STEP.remove(z);
        }
        for(Zombie z:TRANSCEN_TICKED_WALL.keySet())
        {
            if(z.level()==world)TRANSCEN_TICKED_WALL.remove(z);
        }
    }
    @SubscribeEvent public static final void transcenCycle(TickEvent.LevelTickEvent event)
    {
        if(event.phase==TickEvent.Phase.END&&event.level instanceof ServerLevel)boot_TranscenLog.heartbeatServer();
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.registerLevel(event.level);
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureLevelKlass(event.level);
        transcenMaintain(event.level);
        if(event.phase==TickEvent.Phase.END)transcenEnsureTicked(event.level);
    }
    static final List<Zombie> transcenMaintain(Level world)
    {
        if(TRANSCEN_REPAIR.get())return null;
        TRANSCEN_REPAIR.set(true);
        try
        {
        long nowNs=System.nanoTime();
        if(nowNs-lastSingletonSweepNanos>=1_000_000_000L)
        {
            lastSingletonSweepNanos=nowNs;
            TranscenHolderProtect.registerWorldStores(world);
            if(world instanceof ServerLevel){
                net.minecraft.server.MinecraftServer srv=((ServerLevel)world).getServer();
                boot_KlassptrAvatarClass.captureServerSnapshots(srv);
                boot_KlassptrAvatarClass.restoreServerSingletons(srv);
            }
        }
        net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureLevelKlass(world);
        TranscenRecord[] snap=RECORDS;
        if(snap.length==0&&TranscenNative.activeAnchoredCount()==0)
        {
            return List.of();
        }
        // Trigger native strong-ref recovery if Java static maps were scrubbed.
        List<Zombie> activeAvatars=AvatarEntityDefenseClass.transcenAll(world);
        snap=RECORDS;
        for(int ri=0;ri<snap.length;ri++)
        {
            TranscenRecord record=snap[ri];
            if(record==null||record.transcenEntity==null||record.world()!=world)continue;
            Zombie avatar=record.transcenEntity;
            net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.ensureAvatarKlass(avatar);
            Zombie contract=(Zombie)avatar;
            AvatarDefense1.transcenObserve(avatar,"BEFORE_REPAIR");
            if(!TranscenHolderProtect.transcenProtected(avatar))
            {
                if(!net.minecraftforge.lessiertranscen.TranscenNative.isDismissed(avatar)&&net.minecraftforge.lessiertranscen.TranscenNative.read(avatar)>0)
                {
                    boot_TranscenLog.swallowed("AvatarRessurectClass.eligibility", new IllegalStateException("Captured live avatar lost defense eligibility: "+AvatarDefense1.transcenState(avatar)));
                }
                continue;
            }
            avatar.setId(record.transcenId);avatar.setUUID(record.transcenUuid);TranscenHiddenEntities.transcenRefresh(contract);
            if(world instanceof ServerLevel)transcenServer((ServerLevel)world,record);
            else if(world.isClientSide)net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenRepair(world,record);
            AvatarDefense1.transcenObserve(avatar,"AFTER_REPAIR");
            if(!transcenComplete(avatar))
            {
                if(world instanceof ServerLevel)transcenServer((ServerLevel)world,record);
                else if(world.isClientSide)net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenRepair(world,record);
                if(!transcenComplete(avatar))
                {
                    boot_TranscenLog.swallowed("AvatarRessurectClass.incomplete", new IllegalStateException("Avatar defense stores remain incomplete after retry: "+AvatarDefense1.transcenState(avatar)));
                }
            }
        }
        return activeAvatars;
        }catch(Throwable failure)
        {
            boot_TranscenLog.swallowed("AvatarRessurectClass.transcenMaintain", failure);
            AvatarDefense1.logToFile("MAINTAIN_RECOVERED", "world="+(world!=null?world.dimension().location():"null")+" client="+(world!=null&&world.isClientSide), failure);
            return List.of();
        }finally
        {TRANSCEN_REPAIR.set(false);}
    }
    static final void transcenIndexes(EntityLookup<Entity> lookup,TranscenRecord record)
    {
        if(lookup==null)return;
        TranscenHolderProtect.registerLookupStore(lookup);
        if(lookup.byId==null)lookup.byId=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        if(lookup.byUuid==null)lookup.byUuid=new java.util.HashMap<>();
        lookup.byId=TranscenHolderProtect.transcenIds(lookup.byId,PROTECTED_ID_ENTITY);
        lookup.byUuid=TranscenHolderProtect.transcenMap(lookup.byUuid,PROTECTED_UUID_ENTITY);
        Zombie avatar=record.transcenEntity;
        TranscenHolderProtect.ensureIdsOverlay(lookup.byId,record.transcenId,avatar);
        TranscenHolderProtect.ensureMapOverlay(lookup.byUuid,record.transcenUuid,avatar);
        if(lookup.byId.get(record.transcenId)!=avatar)
        {
            AvatarDefense1.transcenAttempt(avatar,"REPAIR_ID_INDEX",lookup.byId.get(record.transcenId));
            lookup.byId.put(record.transcenId,avatar);
        }
        if(lookup.byUuid.get(record.transcenUuid)!=avatar)
        {
            AvatarDefense1.transcenAttempt(avatar,"REPAIR_UUID_INDEX",lookup.byUuid.get(record.transcenUuid));
            lookup.byUuid.put(record.transcenUuid,avatar);
        }
    }
    static final void transcenSectionStorage(EntitySectionStorage<Entity> sectionStorage,Level world,TranscenRecord record)
    {
        if(sectionStorage==null)return;
        TranscenHolderProtect.registerSectionStorageStore(sectionStorage);
        if(!TranscenHolderProtect.isOverlayLongMap(sectionStorage.sections))
        {
            TranscenHolderProtect.setSectionStorageSections(sectionStorage,TranscenHolderProtect.transcenLongMap(sectionStorage.sections));
        }
        if(!TranscenHolderProtect.isOverlayLongSet(sectionStorage.sectionIds))
        {
            TranscenHolderProtect.setSectionStorageIds(sectionStorage,TranscenHolderProtect.transcenLongSet(sectionStorage.sectionIds,sectionStorage));
        }
        Zombie avatar=record.transcenEntity;
        long sectionKey=SectionPos.asLong(avatar.blockPosition());
        EntitySection<Entity> section=sectionStorage.getOrCreateSection(sectionKey);
        transcenSection(section);
        if(!sectionContainsDirect(section,avatar))
        {
            AvatarDefense1.transcenAttempt(avatar,world.isClientSide?"REPAIR_CLIENT_SECTION":"REPAIR_SERVER_SECTION",avatar.blockPosition());
            sectionAddDirect(section,avatar);
        }
        TranscenHolderProtect.ensureLongMapOverlay(sectionStorage.sections,sectionKey,section);
        if(!sectionStorage.sectionIds.contains(sectionKey))
        {
            sectionStorage.sectionIds.add(sectionKey);
        }
        TranscenHolderProtect.syncEntitySectionCallback(avatar,sectionKey,section);
    }
    @SuppressWarnings("unchecked")
    static final void transcenGetterAdapter(LevelEntityGetter<?> getter,EntityLookup<Entity> primaryLookup,EntitySectionStorage<Entity> primarySections,Level world,TranscenRecord record)
    {
        if(!(getter instanceof LevelEntityGetterAdapter<?>))return;
        LevelEntityGetterAdapter<Entity> adapter=(LevelEntityGetterAdapter<Entity>)getter;
        if(adapter.visibleEntities!=null&&adapter.visibleEntities!=primaryLookup)
        {
            transcenIndexes(adapter.visibleEntities,record);
        }
        if(adapter.sectionStorage!=null&&adapter.sectionStorage!=primarySections)
        {
            transcenSectionStorage(adapter.sectionStorage,world,record);
        }
    }
    static final void sanitizeTickListNulls(EntityTickList list)
    {
        if(list==null||list.iterated!=null)return;
        it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> active=list.active;
        if(active==null||active.isEmpty())return;
        boolean hasNull=false;
        try
        {
            for(Entity e:active.values())
            {
                if(e==null)
                {
                    hasNull=true;
                    break;
                }
            }
        }catch(Throwable ignored)
        {
            hasNull=true;
        }
        if(!hasNull)return;
        it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<Entity> clean=
                new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
        try
        {
            for(it.unimi.dsi.fastutil.ints.Int2ObjectMap.Entry<Entity> entry:active.int2ObjectEntrySet())
            {
                if(entry==null)continue;
                Entity val=entry.getValue();
                if(val!=null)
                {
                    clean.put(entry.getIntKey(),val);
                }
            }
        }catch(Throwable ignored)
        {
            try
            {
                for(Entity val:active.values())
                {
                    if(val!=null)
                    {
                        clean.put(val.getId(),val);
                    }
                }
            }catch(Throwable ignored2)
            {
            }
        }
        list.active=TranscenHolderProtect.transcenIds(clean,PROTECTED_ID_ENTITY);
    }
    static final void transcenTickStorage(EntityTickList list,Level world,TranscenRecord record)
    {
        TRANSCEN_TICK_WORLDS.put(list,world);
        sanitizeTickListNulls(list);
        list.active=TranscenHolderProtect.transcenIds(list.active,PROTECTED_ID_ENTITY);
        TranscenHolderProtect.ensureIdsOverlay(list.active,record.transcenId,record.transcenEntity);
        if(list.active.get(record.transcenId)!=record.transcenEntity)
        {
            AvatarDefense1.transcenAttempt(record.transcenEntity,"REPAIR_TICK_LIST",list.active.get(record.transcenId));
            list.active.put(record.transcenId,record.transcenEntity);
        }
    }
    public static final void transcenTickAll(EntityTickList list,Consumer<Entity> consumer)
    {
        if(list==null||consumer==null)return;
        if(list.iterated!=null)throw new UnsupportedOperationException("Only one concurrent entity iteration supported");
        list.iterated=list.active;
        boolean sawNull=false;
        try
        {
            Set<Entity> visited=Collections.newSetFromMap(new IdentityHashMap<>());
            Level world=TRANSCEN_TICK_WORLDS.get(list);
            if(world!=null)for(Zombie avatar:transcenRetained(world))if(avatar!=null&&visited.add(avatar))consumer.accept(avatar);
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<Entity> active=list.iterated;
            if(active!=null)
            {
                List<Entity> snapshot=new ArrayList<>(active.size());
                for(Entity entity:active.values())
                {
                    if(entity==null)
                    {
                        sawNull=true;
                    }else
                    {
                        snapshot.add(entity);
                    }
                }
                for(int i=0,n=snapshot.size();i<n;i++)
                {
                    Entity entity=snapshot.get(i);
                    if(entity!=null&&visited.add(entity))consumer.accept(entity);
                }
            }
        }finally
        {
            list.iterated=null;
            if(sawNull)
            {
                sanitizeTickListNulls(list);
            }
        }
    }
    private static final void transcenServer(final ServerLevel world,TranscenRecord record)
    {
        Zombie avatar=record.transcenEntity;
        PersistentEntitySectionManager<Entity> manager=world.entityManager;
        TranscenHolderProtect.registerWorldStores(world);
        world.navigatingMobs=TranscenHolderProtect.transcenSet(world.navigatingMobs,PROTECTED_NAVIGATING_MOB);
        manager.knownUuids=TranscenHolderProtect.transcenSet(manager.knownUuids,new Predicate<UUID>()
        {
            @Override public final boolean test(UUID id)
            {
                for(Zombie retainedAvatar:transcenRetained(world))
                {
                    if(transcenSign(retainedAvatar).equals(id))return true;
                }
                return false;
            }
        });
        transcenIndexes(manager.visibleEntityStorage,record);
        TranscenHolderProtect.ensureSetOverlay(manager.knownUuids,record.transcenUuid);
        if(!manager.knownUuids.contains(record.transcenUuid))
        {manager.knownUuids.add(record.transcenUuid);}
        transcenTickStorage(world.entityTickList,world,record);
        transcenSectionStorage(manager.sectionStorage,world,record);
        transcenGetterAdapter(manager.getEntityGetter(),manager.visibleEntityStorage,manager.sectionStorage,world,record);
        for(Map.Entry<PartEntity<?>,Integer> part:record.transcenParts.entrySet())if(world.dragonParts.get(part.getValue())!=part.getKey())
        {
            Int2ObjectOpenHashMap<PartEntity<?>> copy=new Int2ObjectOpenHashMap<PartEntity<?>>(world.dragonParts);copy.put(part.getValue(),part.getKey());world.dragonParts=copy;
        }
        ChunkMap map=world.getChunkSource().chunkMap;
        map.entityMap=TranscenHolderProtect.transcenIds(map.entityMap,PROTECTED_TRACKED_ENTITY);
        ChunkMap.TrackedEntity current=map.entityMap.get(record.transcenId);
        if(current!=null&&current.entity==avatar)
        {
            record.transcenTracking=current;
            TranscenHolderProtect.ensureIdsOverlay(map.entityMap,record.transcenId,current);
            if(CLIENT_RESYNC_IDS.remove(record.transcenId))
            {
                for(ServerPlayer sp:world.players())
                {
                    if(sp!=null)
                    {
                        current.seenBy.remove(sp.connection);
                        current.updatePlayer(sp);
                    }
                }
            }
            else if(current.seenBy.size()<world.players().size())
            {
                current.updatePlayers(world.players());
            }
            return;
        }
        AvatarDefense1.transcenAttempt(avatar,"REPAIR_TRACKING",current==null?null:current.entity);
        if(record.transcenTracking==null)
        {
            EntityType<?> type=avatar.getType();
            record.transcenTracking=map.new TrackedEntity(avatar,type.clientTrackingRange()*16,type.updateInterval(),type.trackDeltas());
        }
        TranscenHolderProtect.ensureIdsOverlay(map.entityMap,record.transcenId,record.transcenTracking);
        map.entityMap.put(record.transcenId,record.transcenTracking);
        record.transcenTracking.updatePlayers(world.players());
    }
    static final void transcenSection(EntitySection<Entity> section)
    {
        TranscenHolderProtect.registerSectionStore(section);
        ClassInstanceMultiMap<Entity> storage=section.storage;
        storage.allInstances=TranscenHolderProtect.transcenList(storage.allInstances,PROTECTED_SECTION_ENTITY);
        storage.byClass=TranscenHolderProtect.transcenTypes(storage.byClass);
    }
    static final boolean sectionContainsDirect(EntitySection<Entity> section, Entity entity) {
        return section != null && section.storage != null && section.storage.allInstances != null
                && section.storage.allInstances.contains(entity);
    }
    static final void sectionAddDirect(EntitySection<Entity> section, Entity entity) {
        if (section == null || section.storage == null || entity == null) {
            return;
        }
        ClassInstanceMultiMap<Entity> storage = section.storage;
        if (storage.allInstances != null) {
            if (TranscenHolderProtect.transcenProtected(entity)) {
                TranscenHolderProtect.ensureListOverlay(storage.allInstances, entity);
            }
            if (!storage.allInstances.contains(entity)) {
                storage.allInstances.add(entity);
            }
        }
        if (storage.byClass != null) {
            for (Map.Entry<Class<?>, List<Entity>> entry : storage.byClass.entrySet()) {
                Class<?> key = entry.getKey();
                List<Entity> bucket = entry.getValue();
                if (key != null && bucket != null && key.isInstance(entity)) {
                    if (TranscenHolderProtect.transcenProtected(entity)) {
                        TranscenHolderProtect.ensureListOverlay(bucket, entity);
                    }
                    if (!bucket.contains(entity)) {
                        bucket.add(entity);
                    }
                }
            }
        }
    }
    public static final class TranscenRecord
    {
        public final Zombie transcenEntity;
        private final Object worldHolder;
        public final int transcenId;
        public final UUID transcenUuid;
        public final Map<PartEntity<?>,Integer> transcenParts;
        private ChunkMap.TrackedEntity transcenTracking;
        private TranscenRecord(Zombie avatar)
        {
            transcenEntity=avatar;worldHolder=avatar.level();transcenId=avatar.getId();transcenUuid=avatar.getUUID();
            Map<PartEntity<?>,Integer> parts=new IdentityHashMap<PartEntity<?>,Integer>();if(avatar.isMultipartEntity())for(PartEntity<?> part:avatar.getParts())parts.put(part,part.getId());
            transcenParts=Collections.unmodifiableMap(parts);
        }
        final Level world()
        {
            Object w=worldHolder;
            return w instanceof Level?(Level)w:transcenEntity.level();
        }
    }
}
