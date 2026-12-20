package net.minecraftforge.lessiertranscen;

import net.minecraft.world.entity.monster.Zombie;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class EventDivinePossessionProcessClass
{
    private final Map<UUID,Long> transcenLocks=new LinkedHashMap<>();
    private static final Map<UUID, Long> LAST_PLAYER_EXEC_NS = new java.util.concurrent.ConcurrentHashMap<UUID, Long>();
    private static net.minecraft.server.MinecraftServer transcenServerOwner;
    private static int transcenServerTick=Integer.MIN_VALUE;
    private static boolean transcenSweeping;
    public volatile int transcenPhase;
    private volatile long transcenSince;
    private long transcenFirstCombat=-1,transcenNextOverflow=-1;
    private long transcenRestoredCombat=-1,transcenRestoredOverflow=-1;
    private final Map<UUID,Long> transcenRestoredLocks=new HashMap<>();
    static final long transcenCombatAge(EventDivinePossessionProcessClass self, long worldTime)
    {return self.transcenRestoredCombat>=0?self.transcenRestoredCombat:self.transcenFirstCombat<0?-1:Math.max(0,worldTime-self.transcenFirstCombat)*50_000_000L;}
    static final long transcenOverflowWait(EventDivinePossessionProcessClass self, long worldTime)
    {return self.transcenRestoredOverflow>=0?self.transcenRestoredOverflow:self.transcenNextOverflow>=0?Math.max(0,self.transcenNextOverflow-worldTime)*50_000_000L:Math.max(0,30_000_000_000L-Math.max(0,transcenCombatAge(self, worldTime)));}
    static final Map<UUID,Long> transcenLockAges(EventDivinePossessionProcessClass self, long worldTime)
    {
        java.util.Objects.requireNonNull(self);
        Map<UUID,Long> result=new HashMap<UUID,Long>();
        for(Map.Entry<UUID,Long> entry:self.transcenLocks.entrySet())result.put(entry.getKey(),self.transcenRestoredLocks.getOrDefault(entry.getKey(),Math.max(0,worldTime-entry.getValue())*50_000_000L));
        return result;
    }
    private static final float TRANSCEN_OVERFLOW_HEALTH=2_100_000_000F;
    static final void transcenTick(EventDivinePossessionProcessClass self, net.minecraft.world.entity.monster.Zombie avatar)
    {
        java.util.Objects.requireNonNull(self);
        ServerLevel world=(ServerLevel)avatar.level();long now=world.getGameTime();LivingEntity target=avatar.getTarget();
        if(target!=null&&!AvatarAbsoluteDamageClass.transcenIgnored(target))
        {self.transcenLocks.putIfAbsent(target.getUUID(),now);if(self.transcenFirstCombat<0)self.transcenFirstCombat=now;}
        net.minecraft.server.players.PlayerList playerList=world.getServer().getPlayerList();
        for(Iterator<UUID> iterator=self.transcenLocks.keySet().iterator();iterator.hasNext();)
        {ServerPlayer player=playerList.getPlayer(iterator.next());if(player!=null&&AvatarAbsoluteDamageClass.transcenIgnored(player))iterator.remove();}
        Set<UUID> existing=new HashSet<UUID>();
        for(UUID id:self.transcenLocks.keySet())
        {if(AvatarLevelDefenseClass.containsServerUuid(id))
        {existing.add(id);continue;}for(ServerLevel dimension:world.getServer().getAllLevels())if(dimension.entityManager.visibleEntityStorage.byUuid.containsKey(id))
        {existing.add(id);break;}}
        EventDivinePossesionLauncherClass.transcenPublish(avatar,self,existing,null);
        if(self.transcenPhase==0&&avatar.tickCount%20==0)checkDiamondSwordAndTrigger(self,avatar);
        int pulses=EventDivinePossesionLauncherClass.transcenBolts(avatar.getUUID());
        for(int pulse=0;pulse<pulses;pulse++)for(int index=0;index<20;index++)
        {LightningBolt lightning=TranscenHiddenEntities.newLightning(world);TranscenHiddenEntities.setAttacker((LightningBolt) lightning, avatar);lightning.moveTo(avatar.position());AvatarRessurectClass.transcenAddEntityDirect(world,lightning);}
        if(self.transcenPhase>=1)
        {avatar.setDeltaMovement(Vec3.ZERO);avatar.getNavigation().stop();}
        if(self.transcenPhase>0&&avatar.tickCount%20==0)transcenSend(self, avatar);
    }
    static final void transcenPublish(EventDivinePossessionProcessClass self, net.minecraft.world.entity.monster.Zombie avatar)
    {
        java.util.Objects.requireNonNull(self);
        if(avatar.level().isClientSide)return;LivingEntity target=avatar.getTarget();if(target!=null&&AvatarAbsoluteDamageClass.transcenIgnored(target))target=null;
        LivingEntity finalTarget=target;Set<UUID> tracked=EventDivinePossesionLauncherClass.transcenLocks(avatar.getUUID());
        if(tracked!=null)
        {for(Iterator<UUID> iterator=self.transcenLocks.keySet().iterator();iterator.hasNext();)
        {UUID id=iterator.next();if(!tracked.contains(id)&&(finalTarget==null||!finalTarget.getUUID().equals(id)))iterator.remove();}}
        net.minecraft.server.MinecraftServer server = avatar.getServer();
        if (server == null) {
            return;
        }
        net.minecraft.server.players.PlayerList playerList = server.getPlayerList();
        if (playerList != null) {
            for(Iterator<UUID> iterator=self.transcenLocks.keySet().iterator();iterator.hasNext();) {
                ServerPlayer player=playerList.getPlayer(iterator.next());
                if(player!=null&&AvatarAbsoluteDamageClass.transcenIgnored(player)) {
                    iterator.remove();
                }
            }
        }
        Set<UUID> existing=new HashSet<UUID>();
        if(target!=null)
        {self.transcenLocks.putIfAbsent(target.getUUID(),avatar.level().getGameTime());if(self.transcenFirstCombat<0)self.transcenFirstCombat=avatar.level().getGameTime();existing.add(target.getUUID());}
        for(UUID id:self.transcenLocks.keySet())
        {if(AvatarLevelDefenseClass.containsServerUuid(id))
        {existing.add(id);continue;}for(ServerLevel world:avatar.getServer().getAllLevels())if(world.entityManager.visibleEntityStorage.byUuid.containsKey(id))
        {existing.add(id);break;}}
        EventDivinePossesionLauncherClass.transcenPublish(avatar,self,existing,null);
    }
    static final void transcenClockPhase(EventDivinePossessionProcessClass self, int phase,long token)
    {self.transcenPhase=phase;self.transcenSince=token;}
    static final void transcenImmediate(EventDivinePossessionProcessClass self, net.minecraft.world.entity.monster.Zombie avatar,String reason)
    {transcenPublish(self, avatar);EventDivinePossesionLauncherClass.transcenRequest(avatar.getUUID(),reason);}
    static final boolean serverHasPlayersWithoutDiamondSword(net.minecraft.server.MinecraftServer server)
    {
        if(server==null||server.getPlayerList()==null)return false;
        try
        {
            List<ServerPlayer> players=List.copyOf(server.getPlayerList().getPlayers());
            if(players.isEmpty())return false;
            for(int i=0,n=players.size();i<n;i++)
            {
                if(AllReturnClass.hasDiamondSwordInInventory(players.get(i)))return false;
            }
            return true;
        }catch(Throwable ignored)
        {return false;}
    }
    static final void checkDiamondSwordAndTrigger(EventDivinePossessionProcessClass self, net.minecraft.world.entity.monster.Zombie avatar)
    {
        if(self==null||avatar==null||avatar.level().isClientSide||self.transcenPhase>0)return;
        if(serverHasPlayersWithoutDiamondSword(avatar.getServer()))
        {transcenImmediate(self, avatar, "no_diamond_sword");}
    }
    private static final boolean transcenOverflow(ServerLevel world)
    {
        if(AvatarLevelDefenseClass.hasServerOverflowHealth(TRANSCEN_OVERFLOW_HEALTH))return true;
        net.minecraft.server.MinecraftServer server=world.getServer();if(server==null)return false;
        for(ServerLevel level:server.getAllLevels())for(Entity entity:level.getAllEntities())
            if(entity instanceof LivingEntity)
            {LivingEntity living=(LivingEntity)entity;if(living.getHealth()>TRANSCEN_OVERFLOW_HEALTH||living.getMaxHealth()>TRANSCEN_OVERFLOW_HEALTH)return true;}
        return false;
    }
    static final void transcenSend(EventDivinePossessionProcessClass self, net.minecraft.world.entity.monster.Zombie avatar)
    {NetworkPackets.transcenForm(avatar,self.transcenPhase,self.transcenSince);}
    static final void transcenSave(EventDivinePossessionProcessClass self, CompoundTag tag)
    {
        java.util.Objects.requireNonNull(self);
        EventDivinePossesionLauncherClass.transcenSave(self,tag);
        tag.putInt("TranscenManifestPhase",self.transcenPhase);tag.putLong("TranscenManifestSince",self.transcenSince);
        tag.putLong("TranscenFirstCombat",self.transcenFirstCombat);tag.putLong("TranscenNextOverflow",self.transcenNextOverflow);
        ListTag locks=new ListTag();
        for(Map.Entry<UUID,Long> lockEntry:self.transcenLocks.entrySet())
        {CompoundTag entry=new CompoundTag();entry.putUUID("Owner",lockEntry.getKey());entry.putLong("Since",lockEntry.getValue());locks.add(entry);}
        tag.put("TranscenManifestLocks",locks);
    }
    static final void transcenLoad(EventDivinePossessionProcessClass self, CompoundTag tag)
    {
        java.util.Objects.requireNonNull(self);
        self.transcenRestoredCombat=tag.contains("TranscenClockCombat")?tag.getLong("TranscenClockCombat"):-1;self.transcenRestoredOverflow=tag.contains("TranscenClockOverflow")?tag.getLong("TranscenClockOverflow"):-1;
        self.transcenRestoredLocks.clear();for(Tag value:tag.getList("TranscenClockLocks",10))
        {CompoundTag entry=(CompoundTag)value;self.transcenRestoredLocks.put(entry.getUUID("Owner"),entry.getLong("Age"));}
        self.transcenPhase=Math.max(0,Math.min(3,tag.getInt("TranscenManifestPhase")));self.transcenSince=tag.getLong("TranscenManifestSince");self.transcenLocks.clear();
        self.transcenFirstCombat=tag.contains("TranscenFirstCombat")?tag.getLong("TranscenFirstCombat"):-1;
        self.transcenNextOverflow=tag.contains("TranscenNextOverflow")?tag.getLong("TranscenNextOverflow"):-1;
        for(Tag entry:tag.getList("TranscenManifestLocks",Tag.TAG_COMPOUND))if(entry instanceof CompoundTag)
        {CompoundTag lock=(CompoundTag)entry;if(lock.hasUUID("Owner"))self.transcenLocks.put(lock.getUUID("Owner"),lock.getLong("Since"));}
    }
    @SubscribeEvent public static final void transcenSweep(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        transcenServer(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
    }
    /** Vanilla-server tail fallback: independent of a replaced/cancelled Forge event bus. */
    static final void transcenServer(net.minecraft.server.MinecraftServer server)
    {
        if(server==null||transcenSweeping||transcenServerOwner==server&&transcenServerTick==server.getTickCount())return;
        transcenServerOwner=server;transcenServerTick=server.getTickCount();transcenSweeping=true;
        try
        {AvatarAbsoluteKillClass.transcenTick(server);AvatarAbsoluteKillClass.tickScrub();transcenCore(server);}finally
        {transcenSweeping=false;}
    }
    private static final void transcenCore(net.minecraft.server.MinecraftServer server)
    {
        boolean eligible=false;
        for(ServerLevel world:server.getAllLevels())
        {
            AvatarAbsoluteDamageClass.transcenLevelTick(world);
            AvatarRessurectClass.transcenMaintain(world);
            for(net.minecraft.world.entity.monster.Zombie avatar:AvatarEntityDefenseClass.transcenAll(world))
            {
                if(TranscenHiddenEntities.isAvatar(avatar)&&!TranscenHiddenEntities.transcenManifested((Zombie) avatar)&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)
                {eligible=true;break;}
            }
        }
        EventDivinePossesionLaggingLauncherClass.transcenObserve(server,eligible);
        if(EventDivinePossesionLaggingLauncherClass.transcenSevere(server))for(ServerLevel world:server.getAllLevels())for(net.minecraft.world.entity.monster.Zombie avatar:AvatarEntityDefenseClass.transcenAll(world))
            if(TranscenHiddenEntities.isAvatar(avatar))
            {Zombie contract=(Zombie)avatar;if(!TranscenHiddenEntities.transcenManifested(contract)&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)TranscenHiddenEntities.transcenLagManifest(contract);}
        boolean active=false;
        for(ServerLevel world:server.getAllLevels())
        {
            for(net.minecraft.world.entity.monster.Zombie avatar:AvatarEntityDefenseClass.transcenAll(world))
            {
                if(TranscenHiddenEntities.isAvatar(avatar)&&TranscenHiddenEntities.transcenManifested((Zombie) avatar)&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)
                {active=true;break;}
            }
            if(active)break;
        }
        if(server.getTickCount()%20==0)NetworkPackets.transcenAllState(AllReturnClass.transcenServer);if(!active)
        {TranscenAnnihilation.transcenAdvance(server);return;}
        // One global pass per server tick, regardless of how many manifestations exist.
        for (ServerLevel world : server.getAllLevels()) {
            List<Entity> targets = AvatarAbsoluteKillClass.transcenEntities(world);
            for (Entity entity : targets) {
                if (TranscenHiddenEntities.isAnyOwnEntity(entity)
                        || AvatarAbsoluteDamageClass.transcenIgnored(entity)
                        || TranscenAnnihilation.transcenDoomed(entity)) {
                    continue;
                }
                if (entity instanceof LivingEntity) {
                    LivingEntity living = (LivingEntity) entity;
                    if (living instanceof ServerPlayer) {
                        ServerPlayer player = (ServerPlayer) living;
                        ServerPlayer canonical = server.getPlayerList() != null
                                ? server.getPlayerList().getPlayer(player.getUUID()) : player;
                        if (canonical != null && canonical != player) {
                            continue;
                        }
                        AvatarAbsoluteDamageClass.TRANSCEN_SERVER_HEALTH.put(player, 0F);
                        AvatarAbsoluteDamageClass.TRANSCEN_SERVER_TICKS.remove(player);
                        AvatarAbsoluteDamageClass.set(player, 0);
                        if ((player.dead || player.isDeadOrDying()) && player.getHealth() <= 0.0F) {
                            continue;
                        }
                        long nowNs = System.nanoTime();
                        Long lastExecNs = LAST_PLAYER_EXEC_NS.get(player.getUUID());
                        if (lastExecNs != null && nowNs - lastExecNs.longValue() < 500_000_000L) {
                            continue;
                        }
                        LAST_PLAYER_EXEC_NS.put(player.getUUID(), Long.valueOf(nowNs));
                        AvatarAbsoluteKillClass.transcenZero(player);
                        if (player.connection != null) {
                            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHealthPacket(
                                    0.0F, player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel()));
                            List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> dirty = player.getEntityData().packDirty();
                            if (dirty != null && !dirty.isEmpty()) {
                                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(player.getId(), dirty));
                            }
                        }
                        player.dead = false;
                        player.die(world.damageSources().genericKill());
                        continue;
                    }
                    TranscenPatch.transcenEnsure(living.getClass());
                    AvatarAbsoluteKillClass.transcenBossRemember(living);
                    living.setSilent(true);
                    float health;
                    try {
                        health = Math.max(0, AvatarAbsoluteDamageClass.currentHealth(living));
                    } catch (RuntimeException failure) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EventDivinePossessionProcessClass.java:221", failure); 
                        health = Math.max(0, AvatarAbsoluteDamageClass.get(living));
                        AvatarAbsoluteKillClass.transcenFailure("manifestation health getter", failure);
                    }
                    UUID root = AvatarAbsoluteKillClass.transcenMark(living);
                    AvatarAbsoluteDamageClass.transcenAccept(living, 0);
                    try (AvatarAbsoluteKillClass.TranscenScope scope = AvatarAbsoluteKillClass.transcenEnter(root)) {
                        if (health > 0) {
                            EngenderHooks.applyKarmaHit(living, health);
                        }
                    } catch (RuntimeException failure) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EventDivinePossessionProcessClass.java:231", failure); 
                        AvatarAbsoluteKillClass.transcenFailure("manifestation karma callback", failure);
                    }
                    AvatarAbsoluteDamageClass.TRANSCEN_SERVER_HEALTH.put(living, 0F);
                    AvatarAbsoluteDamageClass.TRANSCEN_SERVER_TICKS.remove(living);
                    AvatarAbsoluteDamageClass.set(living, 0);
                    living.dead = true;
                    AvatarAbsoluteKillClass.update(living);
                }
                TranscenAnnihilation.transcenBegin(entity);
            }
        }
        TranscenAnnihilation.transcenAdvance(server);
    }
    static final boolean transcenAllowAdd(net.minecraft.world.level.entity.EntityAccess value)
    {
        if(net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(value))
        {
            if(value instanceof Entity)
            {
                Entity banned=(Entity)value;
                if(!AvatarAbsoluteDamageClass.transcenPending(banned)&&!TranscenAnnihilation.transcenDoomed(banned))
                {
                    banned.removalReason=Entity.RemovalReason.DISCARDED;
                    banned.canUpdate=false;
                    return false;
                }
            }
        }
        if(AvatarAbsoluteKillClass.transcenRefuse(value))return false;
        if(TranscenAnnihilation.transcenRefuse(value))return false;
        if(!AllReturnClass.transcenActive&&value instanceof Entity)
        {
            Entity entity=(Entity)value;
            if(!AvatarAbsoluteDamageClass.transcenPending(entity)&&!TranscenAnnihilation.transcenDoomed(entity)
                    &&net.minecraftforge.lessiertranscen.ConstMethodPatcher.isClassNeutered(entity.getClass()))
                    {
                net.minecraftforge.lessiertranscen.ConstMethodPatcher.restoreClass(entity.getClass());
            }
        }
        if(!AllReturnClass.transcenServer||!(value instanceof Entity))return true;
        Entity entity=(Entity)value;
        return entity.level().isClientSide || TranscenHiddenEntities.isAnyOwnEntity(entity) || AvatarAbsoluteDamageClass.transcenIgnored(entity);
    }
    static final void transcenEnd() {
        EventDivinePossesionLauncherClass.transcenReset();
        AvatarAbsoluteKillClass.transcenStop();
        EventDivinePossesionLaggingLauncherClass.transcenStop();
        TranscenAnnihilation.transcenClear(false);
        net.minecraftforge.lessiertranscen.ConstMethodPatcher.restoreAll();
        LAST_PLAYER_EXEC_NS.clear();
        transcenServerOwner = null;
        transcenServerTick = Integer.MIN_VALUE;
    }
    @SubscribeEvent public static final void transcenStopped(ServerStoppedEvent event)
    {transcenEnd();}
}
