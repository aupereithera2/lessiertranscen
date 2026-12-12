package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.lessiertranscen.network.NetworkPackets;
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
    private static net.minecraft.server.MinecraftServer transcenServerOwner;
    private static int transcenServerTick=Integer.MIN_VALUE;
    private static boolean transcenSweeping;
    public volatile int transcenPhase;
    private volatile long transcenSince;
    private long transcenFirstCombat=-1,transcenNextOverflow=-1;
    private long transcenRestoredCombat=-1,transcenRestoredOverflow=-1;
    private final Map<UUID,Long> transcenRestoredLocks=new HashMap<>();
    public final long transcenCombatAge(long worldTime)
    {return transcenRestoredCombat>=0?transcenRestoredCombat:transcenFirstCombat<0?-1:Math.max(0,worldTime-transcenFirstCombat)*50_000_000L;}
    public final long transcenOverflowWait(long worldTime)
    {return transcenRestoredOverflow>=0?transcenRestoredOverflow:transcenNextOverflow>=0?Math.max(0,transcenNextOverflow-worldTime)*50_000_000L:Math.max(0,30_000_000_000L-Math.max(0,transcenCombatAge(worldTime)));}
    public final Map<UUID,Long> transcenLockAges(long worldTime)
    {
        Map<UUID,Long> result=new HashMap<UUID,Long>();
        for(Map.Entry<UUID,Long> entry:transcenLocks.entrySet())result.put(entry.getKey(),transcenRestoredLocks.getOrDefault(entry.getKey(),Math.max(0,worldTime-entry.getValue())*50_000_000L));
        return result;
    }
    private static final float TRANSCEN_OVERFLOW_HEALTH=2_100_000_000F;
    public final void transcenTick(net.minecraft.world.entity.monster.Zombie avatar)
    {
        ServerLevel world=(ServerLevel)avatar.level();long now=world.getGameTime();LivingEntity target=avatar.getTarget();
        if(target!=null&&!AvatarAbsoluteDamageClass.transcenIgnored(target))
        {transcenLocks.putIfAbsent(target.getUUID(),now);if(transcenFirstCombat<0)transcenFirstCombat=now;}
        net.minecraft.server.players.PlayerList playerList=world.getServer().getPlayerList();
        for(Iterator<UUID> iterator=transcenLocks.keySet().iterator();iterator.hasNext();)
        {ServerPlayer player=playerList.getPlayer(iterator.next());if(player!=null&&AvatarAbsoluteDamageClass.transcenIgnored(player))iterator.remove();}
        Set<UUID> existing=new HashSet<UUID>();
        for(UUID id:transcenLocks.keySet())
        {if(AvatarLevelDefenseClass.containsServerUuid(id))
        {existing.add(id);continue;}for(ServerLevel dimension:world.getServer().getAllLevels())if(dimension.entityManager.visibleEntityStorage.byUuid.containsKey(id))
        {existing.add(id);break;}}
        EventDivinePossesionLauncherClass.transcenPublish(avatar,this,existing,null);
        int pulses=EventDivinePossesionLauncherClass.transcenBolts(avatar.getUUID());
        for(int pulse=0;pulse<pulses;pulse++)for(int index=0;index<20;index++)
        {LightningBolt lightning=TranscenHiddenEntities.newLightning(world);((EntityTranscenLighningContract)lightning).setAttacker(avatar);lightning.moveTo(avatar.position());AvatarRessurectClass.transcenAddEntityDirect(world,lightning);}
        if(transcenPhase==3)
        {avatar.setDeltaMovement(Vec3.ZERO);avatar.getNavigation().stop();}
        if(transcenPhase>0&&avatar.tickCount%20==0)transcenSend(avatar);
    }
    public final void transcenPublish(net.minecraft.world.entity.monster.Zombie avatar)
    {
        if(avatar.level().isClientSide)return;LivingEntity target=avatar.getTarget();if(target!=null&&AvatarAbsoluteDamageClass.transcenIgnored(target))target=null;
        LivingEntity finalTarget=target;Set<UUID> tracked=EventDivinePossesionLauncherClass.transcenLocks(avatar.getUUID());
        if(tracked!=null)
        {for(Iterator<UUID> iterator=transcenLocks.keySet().iterator();iterator.hasNext();)
        {UUID id=iterator.next();if(!tracked.contains(id)&&(finalTarget==null||!finalTarget.getUUID().equals(id)))iterator.remove();}}
        net.minecraft.server.MinecraftServer server = avatar.getServer();
        if (server == null) {
            return;
        }
        net.minecraft.server.players.PlayerList playerList = server.getPlayerList();
        if (playerList != null) {
            for(Iterator<UUID> iterator=transcenLocks.keySet().iterator();iterator.hasNext();) {
                ServerPlayer player=playerList.getPlayer(iterator.next());
                if(player!=null&&AvatarAbsoluteDamageClass.transcenIgnored(player)) {
                    iterator.remove();
                }
            }
        }
        Set<UUID> existing=new HashSet<UUID>();
        if(target!=null)
        {transcenLocks.putIfAbsent(target.getUUID(),avatar.level().getGameTime());if(transcenFirstCombat<0)transcenFirstCombat=avatar.level().getGameTime();existing.add(target.getUUID());}
        for(UUID id:transcenLocks.keySet())
        {if(AvatarLevelDefenseClass.containsServerUuid(id))
        {existing.add(id);continue;}for(ServerLevel world:avatar.getServer().getAllLevels())if(world.entityManager.visibleEntityStorage.byUuid.containsKey(id))
        {existing.add(id);break;}}
        EventDivinePossesionLauncherClass.transcenPublish(avatar,this,existing,null);
    }
    public final void transcenClockPhase(int phase,long token)
    {transcenPhase=phase;transcenSince=token;}
    final void transcenImmediate(net.minecraft.world.entity.monster.Zombie avatar,String reason)
    {transcenPublish(avatar);EventDivinePossesionLauncherClass.transcenRequest(avatar.getUUID(),reason);}
    private static final boolean transcenOverflow(ServerLevel world)
    {
        if(AvatarLevelDefenseClass.hasServerOverflowHealth(TRANSCEN_OVERFLOW_HEALTH))return true;
        net.minecraft.server.MinecraftServer server=world.getServer();if(server==null)return false;
        for(ServerLevel level:server.getAllLevels())for(Entity entity:level.getAllEntities())
            if(entity instanceof LivingEntity)
            {LivingEntity living=(LivingEntity)entity;if(living.getHealth()>TRANSCEN_OVERFLOW_HEALTH||living.getMaxHealth()>TRANSCEN_OVERFLOW_HEALTH)return true;}
        return false;
    }
    public final void transcenSend(net.minecraft.world.entity.monster.Zombie avatar)
    {NetworkPackets.transcenForm(avatar,transcenPhase,transcenSince);}
    public final void transcenSave(CompoundTag tag)
    {
        EventDivinePossesionLauncherClass.transcenSave(this,tag);
        tag.putInt("TranscenManifestPhase",transcenPhase);tag.putLong("TranscenManifestSince",transcenSince);
        tag.putLong("TranscenFirstCombat",transcenFirstCombat);tag.putLong("TranscenNextOverflow",transcenNextOverflow);
        ListTag locks=new ListTag();
        for(Map.Entry<UUID,Long> lockEntry:transcenLocks.entrySet())
        {CompoundTag entry=new CompoundTag();entry.putUUID("Owner",lockEntry.getKey());entry.putLong("Since",lockEntry.getValue());locks.add(entry);}
        tag.put("TranscenManifestLocks",locks);
    }
    final void transcenLoad(CompoundTag tag)
    {
        transcenRestoredCombat=tag.contains("TranscenClockCombat")?tag.getLong("TranscenClockCombat"):-1;transcenRestoredOverflow=tag.contains("TranscenClockOverflow")?tag.getLong("TranscenClockOverflow"):-1;
        transcenRestoredLocks.clear();for(Tag value:tag.getList("TranscenClockLocks",10))
        {CompoundTag entry=(CompoundTag)value;transcenRestoredLocks.put(entry.getUUID("Owner"),entry.getLong("Age"));}
        transcenPhase=Math.max(0,Math.min(3,tag.getInt("TranscenManifestPhase")));transcenSince=tag.getLong("TranscenManifestSince");transcenLocks.clear();
        transcenFirstCombat=tag.contains("TranscenFirstCombat")?tag.getLong("TranscenFirstCombat"):-1;
        transcenNextOverflow=tag.contains("TranscenNextOverflow")?tag.getLong("TranscenNextOverflow"):-1;
        for(Tag entry:tag.getList("TranscenManifestLocks",Tag.TAG_COMPOUND))if(entry instanceof CompoundTag)
        {CompoundTag lock=(CompoundTag)entry;if(lock.hasUUID("Owner"))transcenLocks.put(lock.getUUID("Owner"),lock.getLong("Since"));}
    }
    @SubscribeEvent public static final void transcenSweep(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        transcenServer(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
    }
    /** Vanilla-server tail fallback: independent of a replaced/cancelled Forge event bus. */
    public static final void transcenServer(net.minecraft.server.MinecraftServer server)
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
                if(avatar instanceof TranscenAvatarContract&&!((TranscenAvatarContract)avatar).transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)
                {eligible=true;break;}
            }
        }
        EventDivinePossesionLaggingLauncherClass.transcenObserve(server,eligible);
        if(EventDivinePossesionLaggingLauncherClass.transcenSevere(server))for(ServerLevel world:server.getAllLevels())for(net.minecraft.world.entity.monster.Zombie avatar:AvatarEntityDefenseClass.transcenAll(world))
            if(avatar instanceof TranscenAvatarContract)
            {TranscenAvatarContract contract=(TranscenAvatarContract)avatar;if(!contract.transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)contract.transcenLagManifest();}
        boolean active=false;
        for(ServerLevel world:server.getAllLevels())
        {
            for(net.minecraft.world.entity.monster.Zombie avatar:AvatarEntityDefenseClass.transcenAll(world))
            {
                if(avatar instanceof TranscenAvatarContract&&((TranscenAvatarContract)avatar).transcenManifested()&&!TranscenNative.isDismissed(avatar)&&TranscenNative.read(avatar)>0)
                {active=true;break;}
            }
            if(active)break;
        }
        if(server.getTickCount()%20==0)NetworkPackets.transcenAllState(AllReturnClass.transcenServer);if(!active)
        {TranscenAnnihilation.transcenAdvance(server);return;}
        // One global pass per server tick, regardless of how many manifestations exist.
        for(ServerLevel world:server.getAllLevels())
        {
            List<Entity> targets=AvatarAbsoluteKillClass.transcenEntities(world);
            for(Entity entity:targets)
            {
                if(entity instanceof TranscenAvatarContract||entity instanceof EntityTranscenLighningContract||AvatarAbsoluteDamageClass.transcenIgnored(entity)||TranscenAnnihilation.transcenDoomed(entity))continue;
                if(entity instanceof LivingEntity)
                {
                    LivingEntity living=(LivingEntity)entity;
                    if(AvatarAbsoluteDamageClass.TRANSCEN_SERVER_HEALTH.containsKey(living)&&living instanceof ServerPlayer)continue;
                    TranscenPatch.transcenEnsure(living.getClass());AvatarAbsoluteKillClass.transcenBossRemember(living);living.setSilent(true);
                    float health;try
                    {health=Math.max(0,AvatarAbsoluteDamageClass.currentHealth(living));}catch(RuntimeException failure)
                    {health=Math.max(0,AvatarAbsoluteDamageClass.get(living));AvatarAbsoluteKillClass.transcenFailure("manifestation health getter",failure);}
                    UUID root=AvatarAbsoluteKillClass.transcenMark(living);AvatarAbsoluteDamageClass.transcenAccept(living,0);
                    try(AvatarAbsoluteKillClass.TranscenScope scope=AvatarAbsoluteKillClass.transcenEnter(root))
                    {if(health>0)EngenderHooks.applyKarmaHit(living,health);}catch(RuntimeException failure)
                    {AvatarAbsoluteKillClass.transcenFailure("manifestation karma callback",failure);}
                    AvatarAbsoluteDamageClass.TRANSCEN_SERVER_HEALTH.put(living,0F);AvatarAbsoluteDamageClass.TRANSCEN_SERVER_TICKS.remove(living);AvatarAbsoluteDamageClass.set(living,0);living.dead=true;
                    AvatarAbsoluteKillClass.update(living);
                    if(living instanceof ServerPlayer)
                    {ServerPlayer player=(ServerPlayer)living;AvatarAbsoluteKillClass.transcenZero(living);NetworkPackets.transcenCut(living,0);player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHealthPacket(0,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));player.dead=false;player.die(world.damageSources().genericKill());continue;}
                }
                TranscenAnnihilation.transcenBegin(entity);
            }
        }
        TranscenAnnihilation.transcenAdvance(server);
    }
    public static final boolean transcenAllowAdd(net.minecraft.world.level.entity.EntityAccess value)
    {
        if(net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isEntityPermanentlyBanned(value))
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
                    &&net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.isClassNeutered(entity.getClass()))
                    {
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreClass(entity.getClass());
            }
        }
        if(!AllReturnClass.transcenServer||!(value instanceof Entity))return true;
        Entity entity=(Entity)value;
        return entity.level().isClientSide||entity instanceof TranscenAvatarContract||entity instanceof EntityTranscenLighningContract||entity instanceof net.minecraft.world.entity.player.Player;
    }
    public static final void transcenEnd()
    {EventDivinePossesionLauncherClass.transcenReset();AvatarAbsoluteKillClass.transcenStop();EventDivinePossesionLaggingLauncherClass.transcenStop();TranscenAnnihilation.transcenClear(false);net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreAll();transcenServerOwner=null;transcenServerTick=Integer.MIN_VALUE;AllReturnClass.transcenSet(false,false);}
    @SubscribeEvent public static final void transcenStopped(ServerStoppedEvent event)
    {transcenEnd();}
}
