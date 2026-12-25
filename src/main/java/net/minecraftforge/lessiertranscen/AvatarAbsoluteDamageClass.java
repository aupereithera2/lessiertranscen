package net.minecraftforge.lessiertranscen;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.*;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import jdk.internal.misc.Unsafe;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class AvatarAbsoluteDamageClass
{
    private AvatarAbsoluteDamageClass()
    {}

    // ===== merged from AvatarAbsoluteDamageClass =====
    public static final ResourceKey<DamageType> SUPER_DAMAGE=ResourceKey.create(Registries.DAMAGE_TYPE,new ResourceLocation(TranscenMod.MODID,"super_damage"));
static final float currentHealth(LivingEntity victim)
{return TranscenHiddenEntities.isAvatar(victim)?TranscenNative.read(victim):EngenderHooks.custom_getHealthOf(victim);}
    static final DamageSource source(net.minecraft.world.level.Level level,Entity direct,Entity owner)
    {return new SansDamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SUPER_DAMAGE),direct,owner);}
    static final boolean transcenOwnImpact(LivingEntity victim,DamageSource source)
    {return TranscenHiddenEntities.isAvatar(victim)&&(source.is(SUPER_DAMAGE)||TranscenHiddenEntities.isAvatar(source.getEntity())||TranscenHiddenEntities.isFireball(source.getDirectEntity())||TranscenHiddenEntities.isLightning(source.getDirectEntity())||TranscenHiddenEntities.isArrow(source.getDirectEntity()));}
    private static final boolean isTranscenImmunityStack(ItemStack stack, Item egg, Item eosl)
    {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return (egg != null && item == egg) || (eosl != null && item == eosl);
    }

    static final boolean transcenIgnored(Entity entity)
    {
        if(!(entity instanceof net.minecraft.world.entity.player.Player))return false;
        Player player=(Player)entity;
        Inventory inventory=player.getInventory();
        if(inventory==null)return false;
        Item egg=(TranscenMod.SPAWN_EGG!=null&&TranscenMod.SPAWN_EGG.isPresent())?TranscenMod.SPAWN_EGG.get():null;
        Item eosl=(TranscenMod.END_OF_SRP_LITE!=null&&TranscenMod.END_OF_SRP_LITE.isPresent())?TranscenMod.END_OF_SRP_LITE.get():null;
        if(egg==null&&eosl==null)return false;
        for(int index=0,size=inventory.items.size();index<size;index++)
        {if(isTranscenImmunityStack(inventory.items.get(index),egg,eosl))return true;}
        for(int index=0,size=inventory.offhand.size();index<size;index++)
        {if(isTranscenImmunityStack(inventory.offhand.get(index),egg,eosl))return true;}
        for(int index=0,size=inventory.armor.size();index<size;index++)
        {if(isTranscenImmunityStack(inventory.armor.get(index),egg,eosl))return true;}
        AbstractContainerMenu menu=player.containerMenu;
        if(menu!=null&&isTranscenImmunityStack(menu.getCarried(),egg,eosl))return true;
        return false;
    }
    static final boolean apply(LivingEntity victim,DamageSource source,float amount)
    {
        if(TranscenHiddenEntities.isAvatar(victim)||transcenIgnored(victim)||victim.level().isClientSide||!(amount>0)||AvatarAbsoluteDamageClass.transcenPending(victim))return false;
        TranscenPatch.transcenEnsure(victim.getClass());
        AvatarAbsoluteKillClass.transcenBossRemember(victim);
        EngenderHooks.applyKarmaHit(victim,amount);
        float afterHp=Math.max(0F,currentHealth(victim));
        HealthFieldAnalyser.writeHealth(victim,afterHp);
        victim.invulnerableTime=0;victim.hurtDuration=10;victim.hurtTime=10;
        if(source.getEntity() instanceof LivingEntity)
        {LivingEntity owner=(LivingEntity)source.getEntity();victim.setLastHurtByMob(owner);}
        victim.getCombatTracker().recordDamage(source,amount);
        if(victim.level() instanceof ServerLevel)
        {
            ServerLevel server=(ServerLevel)victim.level();
            ClientboundSetEntityDataPacket packet=new ClientboundSetEntityDataPacket(victim.getId(),java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,AvatarAbsoluteDamageClass.get(victim))));
            server.getChunkSource().broadcastAndSend(victim,packet);server.getChunkSource().broadcastAndSend(victim,new ClientboundHurtAnimationPacket(victim.getId(),victim.getYRot()));
            if(victim instanceof ServerPlayer)
            {ServerPlayer player=(ServerPlayer)victim;player.connection.send(new ClientboundSetHealthPacket(afterHp,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));}
            NetworkPackets.transcenKarma(victim,EngenderHooks.referenceValue(victim));
        }
        AvatarAbsoluteKillClass.update(victim);
        if(afterHp<=0||currentHealth(victim)<=0||victim.getHealth()<=0)
        {
            LivingEntity attacker=source.getEntity() instanceof LivingEntity?(LivingEntity)source.getEntity():null;
            transcenExecute(victim,attacker);
        }
        return true;
    }
    static final void transcenExecute(LivingEntity victim,LivingEntity owner)
    {
        if(TranscenHiddenEntities.isAvatar(victim)||transcenIgnored(victim)||victim.level().isClientSide)return;
        if(AvatarAbsoluteKillClass.transcenStopped(victim))
        {AvatarAbsoluteKillClass.transcenErase(victim);return;}
        if(AvatarAbsoluteDamageClass.transcenPending(victim))
        {AvatarAbsoluteDamageClass.set(victim,0);AvatarAbsoluteKillClass.transcenZero(victim);return;}
        TranscenPatch.transcenEnsure(victim.getClass());
        float health;
        try
        {health=Math.max(0,currentHealth(victim));}
        catch(RuntimeException failure)
        {health=Math.max(0,AvatarAbsoluteDamageClass.get(victim));net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("EXEC_HEALTH_GETTER","uuid="+victim.getUUID(),failure);}
        // The lethal constraint is authoritative even if a modded damage/loot callback fails later.
        UUID root=AvatarAbsoluteKillClass.transcenMark(victim);
        AvatarAbsoluteKillClass.freezeLinkedControllersForTumble(victim,root);
        AvatarAbsoluteDamageClass.transcenAccept(victim,0);
        try
        {if(health>0)EngenderHooks.applyKarmaHit(victim,health);}
        catch(RuntimeException failure)
        {net.minecraftforge.lessiertranscen.AvatarDefense1.logToFile("EXEC_KARMA","uuid="+victim.getUUID(),failure);}
        AvatarAbsoluteDamageClass.set(victim,0);HealthFieldAnalyser.writeHealth(victim,0F);EngenderHooks.forceDeath(victim);
        AvatarAbsoluteDamageClass.transcenCutHealth(owner,victim,0);
        if(victim.level() instanceof ServerLevel)
        {
            ServerLevel server=(ServerLevel)victim.level();
            server.getChunkSource().broadcastAndSend(victim,new ClientboundSetEntityDataPacket(victim.getId(),java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,0F))));
            if(victim instanceof ServerPlayer)
            {ServerPlayer player=(ServerPlayer)victim;player.connection.send(new ClientboundSetHealthPacket(0,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));}
        }
        victim.invulnerableTime=0;victim.hurtDuration=10;victim.hurtTime=10;
        AvatarAbsoluteKillClass.freezeVictimAtTickZero(victim);
        if(victim instanceof ServerPlayer)
        {ServerPlayer player=(ServerPlayer)victim;player.die(source(victim.level(),owner,owner));}
        net.minecraftforge.lessiertranscen.AvatarDefense1.transcenDetail("EXECUTION_CONSTRAINED","uuid="+victim.getUUID()+" previousHealth="+health);
    }
    private static final Set<ServerPlayer> KILLED_FORCED_PLAYERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<ServerPlayer, Boolean>()));

    /**
     * Forced transcen execution for AllReturn annihilate-all mode (no diamond sword in player inventory):
     * runs the exact transcen execution health/death pipeline on every player without {@code transcenIgnored} exemption,
     * and installs the inverted Avatar-style permanent death lock on that {@link ServerPlayer}.
     */
    static final void transcenExecuteForcePlayer(ServerPlayer victim)
    {
        if (victim == null || TranscenHiddenEntities.isAvatar(victim) || victim.level().isClientSide) return;
        TranscenPatch.transcenEnsure(victim.getClass());
        float health;
        try {
            health = Math.max(0.0F, currentHealth(victim));
        } catch (RuntimeException failure) {
            health = Math.max(0.0F, AvatarAbsoluteDamageClass.get(victim));
        }
        TRANSCEN_SERVER_HEALTH.put(victim, 0.0F);
        try {
            if (health > 0.0F) EngenderHooks.applyKarmaHit(victim, health);
        } catch (Throwable ignored) {
        }
        AvatarAbsoluteDamageClass.set(victim, 0.0F);
        HealthFieldAnalyser.writeHealth(victim, 0.0F);
        EngenderHooks.forceDeath(victim);
        boolean firstKill = KILLED_FORCED_PLAYERS.add(victim);
        if (firstKill) {
            try {
                victim.die(source(victim.level(), null, null));
            } catch (Throwable ignored) {
            }
        }
        AvatarAbsoluteDamageClass.set(victim, 0.0F);
        HealthFieldAnalyser.writeHealth(victim, 0.0F);
        victim.invulnerableTime = 0;
        victim.hurtDuration = 0;
        victim.hurtTime = 0;
        victim.dead = true;
        if (victim.deathTime < 20) {
            victim.deathTime = 20;
        }
        if (victim.level() instanceof ServerLevel) {
            ServerLevel server = (ServerLevel) victim.level();
            try {
                server.getChunkSource().broadcastAndSend(victim,
                        new ClientboundSetEntityDataPacket(victim.getId(),
                                java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID, 0.0F))));
            } catch (Throwable ignored) {
            }
            try {
                victim.connection.send(new ClientboundSetHealthPacket(0.0F,
                        victim.getFoodData().getFoodLevel(),
                        victim.getFoodData().getSaturationLevel()));
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Inverted Avatar defense installed onto all non-Avatar players every server tick while
     * {@link AllReturnClass#transcenAnnihilateAllMode} is active: continuously pins health to 0,
     * locks {@code dead = true} / {@code deathTime >= 20}, and re-executes any respawned or
     * foreign-replaced {@link ServerPlayer} instance immediately.
     */
    static final void enforceInvertedPlayersServer(net.minecraft.server.MinecraftServer server)
    {
        if (server == null || !AllReturnClass.transcenAnnihilateAllMode || server.getPlayerList() == null)
        {
            return;
        }
        try
        {
            for (ServerPlayer sp : List.copyOf(server.getPlayerList().getPlayers()))
            {
                if (sp == null || TranscenHiddenEntities.isAvatar(sp))
                {
                    continue;
                }
                if (!KILLED_FORCED_PLAYERS.contains(sp))
                {
                    transcenExecuteForcePlayer(sp);
                    try
                    {
                        NetworkPackets.transcenForceDeathScreen();
                    } catch (Throwable ignored)
                    {
                    }
                    continue;
                }
                TRANSCEN_SERVER_HEALTH.put(sp, 0.0F);
                AvatarAbsoluteDamageClass.set(sp, 0.0F);
                HealthFieldAnalyser.writeHealth(sp, 0.0F);
                sp.dead = true;
                sp.hurtTime = 0;
                sp.hurtDuration = 0;
                sp.invulnerableTime = 0;
                if (sp.deathTime < 20)
                {
                    sp.deathTime = 20;
                }
            }
        } catch (Throwable ignored)
        {
        }
    }
    /** Non-LivingEntity execution: skips health modification, enters 21-tick death animation, then deep-erases + scrubs refs. */
    static final void transcenExecuteEntity(Entity victim,LivingEntity owner)
    {
        if(victim==null||TranscenHiddenEntities.isAvatar(victim)||TranscenHiddenEntities.isAnyOwnEntity(victim)||transcenIgnored(victim)||victim.level().isClientSide)return;
        if(victim instanceof LivingEntity)
        {transcenExecute((LivingEntity)victim,owner);return;}
        if(AvatarAbsoluteKillClass.transcenStopped(victim))
        {AvatarAbsoluteKillClass.transcenErase(victim);return;}
        if(AvatarAbsoluteDamageClass.transcenPending(victim))return;
        UUID root = AvatarAbsoluteKillClass.transcenMark(victim);
        AvatarAbsoluteKillClass.freezeLinkedControllersForTumble(victim, root);
        AvatarAbsoluteDamageClass.transcenCutEntity(victim);
        AvatarAbsoluteKillClass.freezeVictimAtTickZero(victim);
        net.minecraftforge.lessiertranscen.AvatarDefense1.transcenDetail("EXECUTION_ENTITY_CONSTRAINED","uuid="+victim.getUUID()+" type="+victim.getClass().getName());
    }
    static final float direct(float health)
    {return 128+health*.5F;}
    static final float splash(double distance,float health)
    {double base=Math.max(0,100-6*distance);return (float)(base+base/500D*health);}
    static final float lightning(float health)
    {return 49+health*.21F;}
    static final long iceCount(double volume)
    {return (long)Math.ceil(volume)*2;}

    // ===== merged from AvatarAbsoluteDamageClass =====
    private static final Unsafe UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final long ITEMS_OFFSET;
    private static final long VALUE_OFFSET;
    private static final long DIRTY_OFFSET;

    static
    {
        Field itemsField = null;
        Field valueField = null;
        Field dirtyField = null;
        for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(SynchedEntityData.class))
        {
            if (!Modifier.isStatic(field.getModifiers()) && Int2ObjectMap.class.isAssignableFrom(field.getType()))
            {
                itemsField = field;
                break;
            }
        }
        for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(SynchedEntityData.DataItem.class))
        {
            if (Modifier.isStatic(field.getModifiers())) continue;
            if (!Modifier.isFinal(field.getModifiers()) && field.getType() == Object.class && valueField == null)
            {
                valueField = field;
            } else if (field.getType() == boolean.class && dirtyField == null)
            {
                dirtyField = field;
            }
        }
        if (itemsField == null || valueField == null || dirtyField == null)
        {
            throw new ExceptionInInitializerError("AvatarAbsoluteDamageClass offsets unresolved");
        }
        ITEMS_OFFSET = boot_DirectMemory.directObjectFieldOffset(itemsField);
        VALUE_OFFSET = boot_DirectMemory.directObjectFieldOffset(valueField);
        DIRTY_OFFSET = boot_DirectMemory.directObjectFieldOffset(dirtyField);
        if (ITEMS_OFFSET < 0L || VALUE_OFFSET < 0L || DIRTY_OFFSET < 0L)
        {
            throw new ExceptionInInitializerError("AvatarAbsoluteDamageClass offsets unresolved");
        }
    }
@SuppressWarnings("unchecked")
    private static final Object item(LivingEntity entity)
    {
        Int2ObjectMap<Object> items = (Int2ObjectMap<Object>) boot_DirectMemory.directGetReference(entity.getEntityData(), ITEMS_OFFSET);
        return items == null ? null : items.get(LivingEntity.DATA_HEALTH_ID.getId());
    }

    static final float get(LivingEntity entity)
    {
        Object slot = item(entity);
        if (slot == null) return 0.0F;
        Object value = boot_DirectMemory.directGetReference(slot, VALUE_OFFSET);
        return value instanceof Float ? ((Float) value).floatValue() : 0.0F;
    }

    static final void set(LivingEntity entity, float health)
    {
        Object slot = item(entity);
        if (slot == null) return;
        boot_DirectMemory.directPutReference(slot, VALUE_OFFSET, Float.valueOf(health));
        boot_DirectMemory.directPutObjBoolean(slot, DIRTY_OFFSET, true);
    }

    // ===== merged from AvatarAbsoluteDamageClass =====
    public static final Map<Entity,Float> TRANSCEN_SERVER_HEALTH=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Integer> TRANSCEN_SERVER_TICKS=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Float> TRANSCEN_CLIENT_HEALTH=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<Entity,Integer> TRANSCEN_CLIENT_TICKS=Collections.synchronizedMap(new WeakHashMap<>());
    public static final Map<UUID,Long> TRANSCEN_CLIENT_UUID_START=new java.util.concurrent.ConcurrentHashMap<>();
    public static final Set<UUID> TRANSCEN_CLIENT_SCRUB_ALLOW=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public record TranscenProxy(UUID uuid,Class<?> cls,double x,double y,double z,long startMs)
    {}
    public static final java.util.concurrent.CopyOnWriteArrayList<TranscenProxy> TRANSCEN_CLIENT_PROXIES=new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<Entity,Long> TRANSCEN_DEAD_SINCE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<net.minecraft.world.level.Level,Long> TRANSCEN_LAST_TICK_STEP=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<net.minecraft.world.level.Level,Long> TRANSCEN_LAST_TICK_WALL=Collections.synchronizedMap(new WeakHashMap<>());
static final boolean transcenForcedZero(Object value)
{
        if(!(value instanceof LivingEntity)||TranscenHiddenEntities.isAvatar(value))return false;
        if(AllReturnClass.transcenAnnihilateAllMode)return true;
        LivingEntity entity=(LivingEntity)value;
        Float cap=TRANSCEN_SERVER_HEALTH.get(entity);if(cap==null)cap=TRANSCEN_CLIENT_HEALTH.get(entity);
        if(!(cap!=null&&cap<=0)&&!AvatarAbsoluteKillClass.transcenStopped(entity)
                &&!(entity.level()!=null&&entity.level().isClientSide&&net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenHidden(entity)))return false;
        return !AvatarAbsoluteDamageClass.transcenIgnored(entity);
    }
    static final float transcenClampedHealth(LivingEntity entity,float original)
    {if(AllReturnClass.transcenAnnihilateAllMode&&entity!=null&&!TranscenHiddenEntities.isAvatar(entity))return 0F;float cap=TRANSCEN_SERVER_HEALTH.getOrDefault(entity,TRANSCEN_CLIENT_HEALTH.getOrDefault(entity,original));return cap<=0?0:Math.min(original,cap);}
    static final boolean transcenMarked(LivingEntity entity)
    {return TRANSCEN_SERVER_TICKS.getOrDefault(entity,TRANSCEN_CLIENT_TICKS.getOrDefault(entity,0))>0;}
    static final boolean transcenMarkedEntity(Entity entity)
    {return TRANSCEN_SERVER_TICKS.getOrDefault(entity,TRANSCEN_CLIENT_TICKS.getOrDefault(entity,0))>0;}
    static final boolean transcenPending(Entity entity)
    {return TRANSCEN_SERVER_TICKS.containsKey(entity)||TRANSCEN_CLIENT_TICKS.containsKey(entity);}
    static final boolean hasPendingServerOfClass(Class<?> cls)
    {
        if(cls==null)return false;
        synchronized(TRANSCEN_SERVER_TICKS)
        {for(Entity entity:TRANSCEN_SERVER_TICKS.keySet())if(cls.isInstance(entity))return true;}
        return false;
    }
    static final boolean hasPendingOfClass(Class<?> cls)
    {
        if(cls==null)return false;
        synchronized(TRANSCEN_SERVER_TICKS)
        {for(Entity entity:TRANSCEN_SERVER_TICKS.keySet())if(cls.isInstance(entity))return true;}
        synchronized(TRANSCEN_CLIENT_TICKS)
        {for(Entity entity:TRANSCEN_CLIENT_TICKS.keySet())if(cls.isInstance(entity))return true;}
        return false;
    }
    private static final void transcenCutHealth(LivingEntity attacker,LivingEntity entity,float health)
    {
        if(TranscenHiddenEntities.isAvatar(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity)||attacker!=null&&attacker.getId()==entity.getId())return;
        TranscenPatch.transcenEnsure(entity.getClass());
        transcenAccept(entity,Math.max(0,health));
        if(!entity.level().isClientSide)
        {if(health<=0)AvatarAbsoluteKillClass.transcenZero(entity);NetworkPackets.transcenCut(entity,health);}
        if(attacker!=null)
        {entity.setLastHurtByMob(attacker);entity.invulnerableTime=0;entity.hurtDuration=10;entity.hurtTime=10;entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
    }
    static final void transcenAccept(LivingEntity entity, float health) {
        if (TranscenHiddenEntities.isAvatar(entity) || AvatarAbsoluteDamageClass.transcenIgnored(entity)) {
            return;
        }
        (entity.level().isClientSide ? TRANSCEN_CLIENT_HEALTH : TRANSCEN_SERVER_HEALTH).put(entity, health);
        if (health <= 0) {
            if (!AvatarAbsoluteDamageClass.transcenIgnored(entity)) {
                (entity.level().isClientSide ? TRANSCEN_CLIENT_TICKS : TRANSCEN_SERVER_TICKS).putIfAbsent(entity, 0);
                TRANSCEN_DEAD_SINCE.putIfAbsent(entity, System.nanoTime());
            }
            AvatarAbsoluteDamageClass.set(entity, 0);
            HealthFieldAnalyser.writeHealth(entity, 0F);
        }
    }
    private static final void transcenCutEntity(Entity entity)
    {
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||TranscenHiddenEntities.isAnyOwnEntity(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        transcenAcceptEntity(entity);
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        if(!entity.level().isClientSide)NetworkPackets.transcenCut(entity,0);
    }
    static final void transcenAcceptEntity(Entity entity) {
        if (entity == null
                || TranscenHiddenEntities.isAvatar(entity)
                || TranscenHiddenEntities.isAnyOwnEntity(entity)
                || AvatarAbsoluteDamageClass.transcenIgnored(entity)) {
            return;
        }
        (entity.level().isClientSide ? TRANSCEN_CLIENT_TICKS : TRANSCEN_SERVER_TICKS).putIfAbsent(entity, 0);
        TRANSCEN_DEAD_SINCE.putIfAbsent(entity, System.nanoTime());
    }
    private static final void transcenPoof(ServerLevel level,Entity entity)
    {
        double baseX=entity.getX();
        double baseY=entity.getY();
        double baseZ=entity.getZ();
        if(!Double.isFinite(baseX)||!Double.isFinite(baseY)||!Double.isFinite(baseZ))
        {
            net.minecraft.world.phys.Vec3 pos=entity.position();
            if(pos!=null){baseX=pos.x;baseY=pos.y;baseZ=pos.z;}
        }
        if(!Double.isFinite(baseX)||!Double.isFinite(baseY)||!Double.isFinite(baseZ))return;
        double width=0.6D;
        double height=1.8D;
        try
        {
            net.minecraft.world.phys.AABB box=entity.getBoundingBox();
            if(box!=null)
            {
                double bw=Math.max(box.getXsize(),box.getZsize());
                double bh=box.getYsize();
                if(Double.isFinite(bw)&&bw>0.05D&&bw<16.0D)width=bw;
                if(Double.isFinite(bh)&&bh>0.05D&&bh<16.0D)height=bh;
            }
        }
        catch(Throwable ignored)
        {
        }
        for(int index=0;index<20;index++)
        {
            ThreadLocalRandom random=ThreadLocalRandom.current();
            double px=baseX+(random.nextDouble()*2.0D-1.0D)*width;
            double py=baseY+random.nextDouble()*height;
            double pz=baseZ+(random.nextDouble()*2.0D-1.0D)*width;
            level.sendParticles(ParticleTypes.POOF,px,py,pz,1,random.nextGaussian()*.02,random.nextGaussian()*.02,random.nextGaussian()*.02,.01);
        }
    }
    @SubscribeEvent public static final void transcenCycle(TickEvent.LevelTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        transcenLevelTick(event.level);
    }
    /** Vanilla-level tick driver: completely independent of MinecraftForge.EVENT_BUS replacement/swallowing. */
    static final void transcenLevelTick(net.minecraft.world.level.Level world)
    {
        if(world==null)return;
        long step=world.getGameTime();
        long now=System.nanoTime();
        Long lastStep=TRANSCEN_LAST_TICK_STEP.get(world);
        Long lastWall=TRANSCEN_LAST_TICK_WALL.get(world);
        if(lastStep!=null&&lastStep.longValue()==step&&(lastWall==null||now-lastWall.longValue()<40_000_000L))return;
        TRANSCEN_LAST_TICK_STEP.put(world,step);
        TRANSCEN_LAST_TICK_WALL.put(world,now);
        Map<Entity,Integer> ticks=world.isClientSide?TRANSCEN_CLIENT_TICKS:TRANSCEN_SERVER_TICKS;
        Map<Entity,Float> caps=world.isClientSide?TRANSCEN_CLIENT_HEALTH:TRANSCEN_SERVER_HEALTH;
        List<Entity> due=new ArrayList<Entity>();int limit=world.isClientSide?30:21;
        synchronized(ticks)
        {
            for(Entity entity:new ArrayList<Entity>(ticks.keySet()))
            {
                if(entity.level()!=world)continue;
                Integer prevBoxed=ticks.get(entity);
                int prev=prevBoxed==null?0:prevBoxed.intValue();
                Long startedBoxed=TRANSCEN_DEAD_SINCE.get(entity);
                if(startedBoxed==null)
                {
                    startedBoxed=Long.valueOf(now-Math.max(0,prev)*50_000_000L);
                    Long existingStarted=TRANSCEN_DEAD_SINCE.putIfAbsent(entity,startedBoxed);
                    if(existingStarted!=null)startedBoxed=existingStarted;
                }
                long started=startedBoxed.longValue();
                // If a one-time stall at t=0 (e.g. first-kill classload/scrub) ate >300ms before the
                // first tick ran, rebase started once so the victim still plays its full ~1s tumble.
                if(prev==0&&(now-started)>300_000_000L)
                {
                    started=now-50_000_000L;
                    TRANSCEN_DEAD_SINCE.put(entity,Long.valueOf(started));
                }
                int next=(int)Math.min(Integer.MAX_VALUE,Math.max(0,(now-started)/50_000_000L));
                ticks.put(entity,next);
                if(next>=limit)due.add(entity);
            }
        }
        try {
            if (world instanceof ServerLevel) {
                ServerLevel level = (ServerLevel) world;
                for (Entity entity : due) {
                    transcenPoof(level, entity);
                }
                AvatarAbsoluteKillClass.transcenKillBatch(level, due);
            } else if (world.isClientSide && !due.isEmpty()) {
                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenEraseDueLevel(world, due);
            }
        } finally {
            for (Entity entity : due) {
                ticks.remove(entity);
                TRANSCEN_DEAD_SINCE.remove(entity);
                if (!(entity instanceof ServerPlayer)) {
                    caps.remove(entity);
                }
            }
        }
        if(world instanceof ServerLevel)
        {
            ServerLevel srvLevel = (ServerLevel) world;
            EngenderHooks.tickForcedDeaths(srvLevel);
            ItemEndOfSrpLiteClass.tickPendingReinforcedNeuters(now);
            if (net.minecraftforge.lessiertranscen.ConstMethodPatcher.hasPermanentBans()
                    && srvLevel.entityManager != null
                    && srvLevel.entityManager.visibleEntityStorage != null
                    && srvLevel.entityManager.visibleEntityStorage.byId != null)
            {
                List<Entity> rogueBanned = null;
                for (Entity e : srvLevel.entityManager.visibleEntityStorage.byId.values())
                {
                    if (e != null
                            && net.minecraftforge.lessiertranscen.ConstMethodPatcher.isEntityPermanentlyBanned(e)
                            && !transcenPending(e)
                            && !TranscenAnnihilation.transcenDoomed(e))
                    {
                        if (rogueBanned == null) rogueBanned = new ArrayList<Entity>(4);
                        rogueBanned.add(e);
                    }
                }
                if (rogueBanned != null)
                {
                    AvatarAbsoluteKillClass.transcenKillBatch(srvLevel, rogueBanned);
                }
            }
        }
        ConstMethodPatcher.tickAutoRestore();
    }

    // ===== merged from AvatarAbsoluteDamageClass =====

    private static final long BAR_LINGER_MS = 1000L;
    private static final long SUPPRESS_MS = 5000L;

    public record TranscenEmpty(Level world, AvatarAbsoluteKillClass.TranscenBar bar, long until)
    {}
    private static final Map<UUID, TranscenEmpty> TRANSCEN_EMPTY = new TranscenOwnMap<>();
    private static final Map<UUID, TranscenEmpty> TRANSCEN_PENDING_ZERO = new TranscenOwnMap<>();
    private static final Set<UUID> TRANSCEN_ZERO_APPLIED = new TranscenOwnSet<>();
    private record TranscenNotice(int id, long until)
    {}
    private static final Map<UUID, TranscenNotice> TRANSCEN_ENTITIES = new TranscenOwnMap<>();
    private static final Set<UUID> TRANSCEN_SEEN = new TranscenOwnSet<>(), TRANSCEN_DRAWN = new TranscenOwnSet<>();
    private static final Map<UUID, Long> TRANSCEN_TIMED_CLEAR = new TranscenOwnMap<>();
    private static final Map<UUID, Long> TRANSCEN_ZERO_TIMERS = new TranscenOwnMap<>();
    private static final Map<UUID, Long> TRANSCEN_SUPPRESSED = new TranscenOwnMap<>();
    private static final Set<UUID> TRANSCEN_HAD_HEALTH = new TranscenOwnSet<>();
    private static final Set<LivingEntity> TRANSCEN_DEAD = Collections.newSetFromMap(new WeakHashMap<>());

    private static final ClassValue<long[]> TRANSCEN_OFFSETS = new ClassValue<>()
    {
        @Override
        protected final long[] computeValue(Class<?> type)
        {
            List<Long> offsets = new ArrayList<>();
            for (Class<?> clazz = type; clazz != null && clazz != Object.class; clazz = clazz.getSuperclass())
            {
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(clazz))
                {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> fieldType = field.getType();
                    if (Entity.class.isAssignableFrom(fieldType) || java.lang.ref.Reference.class.isAssignableFrom(fieldType) || Optional.class.isAssignableFrom(fieldType))
                    {
                        try
                        {
                            offsets.add(boot_DirectMemory.directObjectFieldOffset(field));
                        } catch (Throwable ignored)
                        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteDamageClass.java:416", ignored); }
                    }
                }
            }
            long[] array = new long[offsets.size()];
            for (int index = 0; index < array.length; index++) array[index] = offsets.get(index);
            return array;
        }
    };
static final synchronized void transcenSeen(UUID id)
{
        TRANSCEN_SEEN.add(id);
        if (TRANSCEN_SEEN.size() > 1024)
        {
            Iterator<UUID> iterator = TRANSCEN_SEEN.iterator();
            iterator.next();
            iterator.remove();
        }
    }

    static final synchronized void transcenAccept(Level world, int id, UUID entity, LivingEntity present, List<AvatarAbsoluteKillClass.TranscenBar> bars)
    {
        long now = net.minecraft.Util.getMillis();
        for (Iterator<Map.Entry<UUID, TranscenNotice>> iterator = TRANSCEN_ENTITIES.entrySet().iterator(); iterator.hasNext(); )
        {
            if (iterator.next().getValue().until < now)
            {
                iterator.remove();
            }
        }
        TRANSCEN_ENTITIES.put(entity, new TranscenNotice(id, now + 3000));
        if (present != null) TRANSCEN_DEAD.add(present);
        TRANSCEN_TIMED_CLEAR.putIfAbsent(entity, now + BAR_LINGER_MS);
        boolean forceVanilla = net.minecraftforge.lessiertranscen.AllReturnClass.transcenActive;
        for (AvatarAbsoluteKillClass.TranscenBar bar : bars)
        {
            TRANSCEN_TIMED_CLEAR.putIfAbsent(bar.id(), now + BAR_LINGER_MS);
            if (present != null || TRANSCEN_SEEN.contains(bar.id()))
            {
                if (forceVanilla)
                {
                    if (!TRANSCEN_EMPTY.containsKey(bar.id()))
                    {
                        TRANSCEN_EMPTY.put(bar.id(), new TranscenEmpty(world, bar, now + BAR_LINGER_MS));
                        TRANSCEN_DRAWN.remove(bar.id());
                    }
                } else if (!TRANSCEN_EMPTY.containsKey(bar.id()) && !TRANSCEN_PENDING_ZERO.containsKey(bar.id()))
                {
                    TRANSCEN_PENDING_ZERO.put(bar.id(), new TranscenEmpty(world, bar, now + BAR_LINGER_MS));
                    TRANSCEN_ZERO_APPLIED.remove(bar.id());
                }
            }
        }
    }

    static final synchronized void transcenScheduleRemove(UUID id)
    {
        if (id == null || AvatarBossRegestryClass.transcenProtect(id) || TRANSCEN_SUPPRESSED.containsKey(id)) return;
        long now = net.minecraft.Util.getMillis();
        TRANSCEN_TIMED_CLEAR.putIfAbsent(id, now + BAR_LINGER_MS);
    }

    static final synchronized boolean transcenSuppressed(UUID id)
    {
        Long until = TRANSCEN_SUPPRESSED.get(id);
        if (until == null) return false;
        if (net.minecraft.Util.getMillis() >= until)
        {
            TRANSCEN_SUPPRESSED.remove(id);
            return false;
        }
        return true;
    }

    static final synchronized void transcenAuditOverlay(
            net.minecraft.client.gui.components.BossHealthOverlay overlay,
            Map<UUID, ? extends net.minecraft.world.BossEvent> events)
    {
        if (events == null) return;
        if (events.isEmpty()
                && TRANSCEN_SUPPRESSED.isEmpty()
                && TRANSCEN_TIMED_CLEAR.isEmpty()
                && TRANSCEN_PENDING_ZERO.isEmpty())
        {
            return;
        }
        long now = net.minecraft.Util.getMillis();
        Set<UUID> overlayRemove = null;
        for (Iterator<Map.Entry<UUID, Long>> iterator = TRANSCEN_SUPPRESSED.entrySet().iterator(); iterator.hasNext(); )
        {
            if (now >= iterator.next().getValue())
            {
                iterator.remove();
            }
        }
        for (Iterator<Map.Entry<UUID, Long>> iterator = TRANSCEN_TIMED_CLEAR.entrySet().iterator(); iterator.hasNext(); )
        {
            Map.Entry<UUID, Long> entry = iterator.next();
            if (now >= entry.getValue())
            {
                UUID id = entry.getKey();
                iterator.remove();
                TRANSCEN_ZERO_TIMERS.remove(id);
                TRANSCEN_HAD_HEALTH.remove(id);
                TRANSCEN_PENDING_ZERO.remove(id);
                TRANSCEN_ZERO_APPLIED.remove(id);
                TRANSCEN_SUPPRESSED.put(id, now + SUPPRESS_MS);
                if (overlayRemove == null) overlayRemove = new TranscenOwnSet<>();
                overlayRemove.add(id);
            }
        }
        if (!TRANSCEN_PENDING_ZERO.isEmpty())
        {
            for (Iterator<Map.Entry<UUID, TranscenEmpty>> iterator = TRANSCEN_PENDING_ZERO.entrySet().iterator(); iterator.hasNext(); )
            {
                Map.Entry<UUID, TranscenEmpty> entry = iterator.next();
                UUID id = entry.getKey();
                TranscenEmpty pending = entry.getValue();
                if (now >= pending.until)
                {
                    iterator.remove();
                    TRANSCEN_ZERO_APPLIED.remove(id);
                    continue;
                }
                net.minecraft.world.BossEvent live = events.get(id);
                if (live == null) continue;
                if (TRANSCEN_ZERO_APPLIED.add(id))
                {
                    // First frame: keep native/custom skin, just force progress to 0.
                    try
                    { live.setProgress(0.0F); } catch (Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarAbsoluteDamageClass.java:538", ignored); }
                } else if (live.getProgress() > 0.001F || net.minecraftforge.lessiertranscen.AllReturnClass.transcenActive)
                {
                    // Stubborn/locked bar refused to stay at 0: suppress it and fall back to vanilla empty bar.
                    iterator.remove();
                    TRANSCEN_ZERO_APPLIED.remove(id);
                    TRANSCEN_EMPTY.put(id, pending);
                    TRANSCEN_DRAWN.remove(id);
                    if (overlayRemove == null) overlayRemove = new TranscenOwnSet<>();
                    overlayRemove.add(id);
                }
            }
        }
        if (!events.isEmpty())
        {
            for (Map.Entry<UUID, ? extends net.minecraft.world.BossEvent> entry : events.entrySet())
            {
                UUID id = entry.getKey();
                net.minecraft.world.BossEvent bar = entry.getValue();
                if (id == null || AvatarBossRegestryClass.transcenProtect(id)) continue;
                if (TRANSCEN_SUPPRESSED.containsKey(id))
                {
                    if (overlayRemove == null) overlayRemove = new TranscenOwnSet<>();
                    overlayRemove.add(id);
                    continue;
                }
                if (bar == null) continue;
                float progress = bar.getProgress();
                if (progress > 0.0001F)
                {
                    TRANSCEN_HAD_HEALTH.add(id);
                    if (TRANSCEN_HAD_HEALTH.size() > 1024)
                    {
                        Iterator<UUID> iterator = TRANSCEN_HAD_HEALTH.iterator();
                        iterator.next();
                        iterator.remove();
                    }
                    TRANSCEN_ZERO_TIMERS.remove(id);
                } else if (TRANSCEN_HAD_HEALTH.contains(id))
                {
                    Long clearAtBoxed = TRANSCEN_ZERO_TIMERS.get(id);
                    if (clearAtBoxed == null)
                    {
                        clearAtBoxed = Long.valueOf(now + BAR_LINGER_MS);
                        TRANSCEN_ZERO_TIMERS.put(id, clearAtBoxed);
                    }
                    long clearAt = clearAtBoxed.longValue();
                    if (now >= clearAt)
                    {
                        TRANSCEN_ZERO_TIMERS.remove(id);
                        TRANSCEN_HAD_HEALTH.remove(id);
                        TRANSCEN_SUPPRESSED.put(id, now + SUPPRESS_MS);
                        if (overlayRemove == null) overlayRemove = new TranscenOwnSet<>();
                        overlayRemove.add(id);
                    }
                }
            }
        }
        if (overlayRemove != null && !overlayRemove.isEmpty())
        {
            ClientDefenseAvatar.replaceBossOverlayEventsFiltering(overlay, overlayRemove);
        }
    }

    static final synchronized boolean transcenProtect(UUID id)
    {
        TranscenEmpty view = TRANSCEN_EMPTY.get(id);
        return view != null && (!TRANSCEN_DRAWN.contains(id) || net.minecraft.Util.getMillis() < view.until);
    }

    static final synchronized List<TranscenEmpty> transcenBars(Level world)
    {
        if (TRANSCEN_EMPTY.isEmpty())
        {
            if (!TRANSCEN_DRAWN.isEmpty()) TRANSCEN_DRAWN.clear();
            return List.of();
        }
        long now = net.minecraft.Util.getMillis();
        for (Iterator<Map.Entry<UUID, TranscenEmpty>> iterator = TRANSCEN_EMPTY.entrySet().iterator(); iterator.hasNext(); )
        {
            Map.Entry<UUID, TranscenEmpty> entry = iterator.next();
            if (entry.getValue().world != world || (now >= entry.getValue().until && TRANSCEN_DRAWN.contains(entry.getKey())))
            {
                iterator.remove();
            }
        }
        TRANSCEN_DRAWN.retainAll(TRANSCEN_EMPTY.keySet());
        return TRANSCEN_EMPTY.isEmpty() ? List.of() : List.copyOf(TRANSCEN_EMPTY.values());
    }

    static final synchronized void transcenDrawn(UUID id)
    {
        TRANSCEN_DRAWN.add(id);
    }

    private static final synchronized boolean transcenDead(LivingEntity entity)
    {
        if (TranscenHiddenEntities.isAvatar(entity) || AvatarAbsoluteDamageClass.transcenIgnored(entity)) return false;
        if (TRANSCEN_DEAD.contains(entity)) return true;
        TranscenNotice notice = TRANSCEN_ENTITIES.get(entity.getUUID());
        if (notice != null && notice.id == entity.getId() && notice.until >= net.minecraft.Util.getMillis())
        {
            TRANSCEN_DEAD.add(entity);
            return true;
        }
        return false;
    }

    static final float transcenHud(Object state, float reported)
    {
        if (state instanceof LivingEntity) return transcenDead((LivingEntity) state) ? 0 : reported;
        if (state == null) return reported;
        synchronized (AvatarAbsoluteDamageClass.class)
        {
            if (TRANSCEN_ENTITIES.isEmpty() && TRANSCEN_DEAD.isEmpty()) return reported;
        }
        for (long offset : TRANSCEN_OFFSETS.get(state.getClass()))
        {
            Object value = boot_DirectMemory.directGetReference(state, offset);
            if (value instanceof java.lang.ref.Reference<?>) value = ((java.lang.ref.Reference<?>) value).get();
            if (value instanceof Optional<?>) value = ((Optional<?>) value).orElse(null);
            if (value instanceof LivingEntity && transcenDead((LivingEntity) value)) return 0;
        }
        return reported;
    }

    static final synchronized void transcenClear()
    {
        TRANSCEN_EMPTY.clear();
        TRANSCEN_PENDING_ZERO.clear();
        TRANSCEN_ZERO_APPLIED.clear();
        TRANSCEN_ENTITIES.clear();
        TRANSCEN_SEEN.clear();
        TRANSCEN_DRAWN.clear();
        TRANSCEN_TIMED_CLEAR.clear();
        TRANSCEN_ZERO_TIMERS.clear();
        TRANSCEN_SUPPRESSED.clear();
        TRANSCEN_HAD_HEALTH.clear();
        TRANSCEN_DEAD.clear();
    }

    static final void transcenClearClientSeverance()
    {
        TRANSCEN_CLIENT_TICKS.clear();
        TRANSCEN_CLIENT_HEALTH.clear();
        TRANSCEN_CLIENT_UUID_START.clear();
        TRANSCEN_CLIENT_SCRUB_ALLOW.clear();
        TRANSCEN_CLIENT_PROXIES.clear();
    }
}
