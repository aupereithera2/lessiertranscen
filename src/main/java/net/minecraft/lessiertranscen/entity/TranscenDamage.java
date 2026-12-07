package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.server.level.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.*;
public final class TranscenDamage {
    public static final ResourceKey<DamageType> SUPER_DAMAGE=ResourceKey.create(Registries.DAMAGE_TYPE,new ResourceLocation(TranscenMod.MODID,"super_damage"));
    private TranscenDamage(){}
    public static final float currentHealth(LivingEntity victim){return victim instanceof TranscenAvatarContract?TranscenNative.read(victim):EngenderHooks.custom_getHealthOf(victim);}
    public static final DamageSource source(net.minecraft.world.level.Level level,Entity direct,Entity owner){return new SansDamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SUPER_DAMAGE),direct,owner);}
    static final boolean transcenOwnImpact(LivingEntity victim,DamageSource source){return victim instanceof TranscenAvatarContract&&(source.is(SUPER_DAMAGE)||source.getEntity() instanceof TranscenAvatarContract||source.getDirectEntity() instanceof TranscenFireballContract||source.getDirectEntity() instanceof TranscenLightningContract||source.getDirectEntity() instanceof TranscenArrowContract);}
    public static final boolean transcenIgnored(Entity entity){
        if(!(entity instanceof net.minecraft.world.entity.player.Player player))return false;
        var inv=player.getInventory();
        if(inv==null)return false;
        var egg=TranscenMod.SPAWN_EGG.get();
        for(int i=0,n=inv.items.size();i<n;i++){var s=inv.items.get(i);if(!s.isEmpty()&&s.getItem()==egg)return true;}
        for(int i=0,n=inv.offhand.size();i<n;i++){var s=inv.offhand.get(i);if(!s.isEmpty()&&s.getItem()==egg)return true;}
        for(int i=0,n=inv.armor.size();i<n;i++){var s=inv.armor.get(i);if(!s.isEmpty()&&s.getItem()==egg)return true;}
        var menu=player.containerMenu;
        if(menu!=null){var c=menu.getCarried();if(!c.isEmpty()&&c.getItem()==egg)return true;}
        return false;
    }
    public static final boolean apply(LivingEntity victim,DamageSource source,float amount){
        if(victim instanceof TranscenAvatarContract||transcenIgnored(victim)||victim.level().isClientSide||!(amount>0)||TranscenSeverance.transcenPending(victim))return false;
        TranscenPatch.transcenEnsure(victim.getClass());
        TranscenBossSync.transcenRemember(victim);
        EngenderHooks.applyKarmaHit(victim,amount);
        TranscenCustomHealth.writeHealth(victim,Math.max(0F,currentHealth(victim)));
        victim.invulnerableTime=0;victim.hurtDuration=10;victim.hurtTime=10;
        if(source.getEntity() instanceof LivingEntity owner)victim.setLastHurtByMob(owner);
        victim.getCombatTracker().recordDamage(source,amount);
        if(victim.level() instanceof ServerLevel server){
            var packet=new ClientboundSetEntityDataPacket(victim.getId(),java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,TrueHealth.get(victim))));
            server.getChunkSource().broadcastAndSend(victim,packet);server.getChunkSource().broadcastAndSend(victim,new ClientboundHurtAnimationPacket(victim.getId(),victim.getYRot()));
            if(victim instanceof ServerPlayer player)player.connection.send(new ClientboundSetHealthPacket(Math.max(0,currentHealth(victim)),player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));
            TranscenPackets.transcenKarma(victim,EngenderHooks.referenceValue(victim));
        }
        TranscenBossSync.update(victim);
        if(currentHealth(victim)<=0||victim.getHealth()<=0){transcenExecute(victim,source.getEntity() instanceof LivingEntity living?living:null);try(var scope=TranscenTrace.transcenEnter(TranscenClosure.transcenMark(victim))){victim.die(source);}}
        return true;
    }
    public static final void transcenExecute(LivingEntity victim,LivingEntity owner){
        if(victim instanceof TranscenAvatarContract||transcenIgnored(victim)||victim.level().isClientSide)return;
        if(TranscenClosure.transcenStopped(victim)){TranscenExecution.transcenErase(victim);return;}
        if(TranscenSeverance.transcenPending(victim)){TrueHealth.set(victim,0);TranscenBossSync.transcenZero(victim);return;}
        TranscenPatch.transcenEnsure(victim.getClass());
        float health;
        try{health=Math.max(0,currentHealth(victim));}
        catch(RuntimeException failure){health=Math.max(0,TrueHealth.get(victim));com.mojang.logging.LogUtils.getLogger().warn("Execution health getter failed; using true health for karma, zero-health constraint still applies: "+victim.getUUID(),failure);}
        // The lethal constraint is authoritative even if a modded damage/loot callback fails later.
        var root=TranscenClosure.transcenMark(victim);
        TranscenRefScrubber.freezeLinkedControllersForTumble(victim,root);
        TranscenSeverance.transcenAccept(victim,0);
        try{if(health>0)EngenderHooks.applyKarmaHit(victim,health);}
        catch(RuntimeException failure){com.mojang.logging.LogUtils.getLogger().warn("Execution karma callback failed; preserving lethal constraint: "+victim.getUUID(),failure);}
        TrueHealth.set(victim,0);TranscenCustomHealth.writeHealth(victim,0F);EngenderHooks.forceDeath(victim);
        TranscenSeverance.transcenCutHealth(owner,victim,0);
        if(victim.level() instanceof ServerLevel server){
            server.getChunkSource().broadcastAndSend(victim,new ClientboundSetEntityDataPacket(victim.getId(),java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,0F))));
            if(victim instanceof ServerPlayer player)player.connection.send(new ClientboundSetHealthPacket(0,player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));
        }
        victim.invulnerableTime=0;victim.hurtDuration=10;victim.hurtTime=10;
        if(victim instanceof ServerPlayer player)player.die(source(victim.level(),owner,owner));
        net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDetail("EXECUTION_CONSTRAINED","uuid="+victim.getUUID()+" previousHealth="+health);
    }
    /** Non-LivingEntity execution: skips health modification, enters 21-tick death animation, then deep-erases + scrubs refs. */
    public static final void transcenExecuteEntity(Entity victim,LivingEntity owner){
        if(victim==null||victim instanceof TranscenAvatarContract||TranscenHiddenEntities.isAnyOwnEntity(victim)||transcenIgnored(victim)||victim.level().isClientSide)return;
        if(victim instanceof LivingEntity living){transcenExecute(living,owner);return;}
        if(TranscenClosure.transcenStopped(victim)){TranscenExecution.transcenErase(victim);return;}
        if(TranscenSeverance.transcenPending(victim))return;
        TranscenClosure.transcenMark(victim);
        TranscenSeverance.transcenCutEntity(victim);
        net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDetail("EXECUTION_ENTITY_CONSTRAINED","uuid="+victim.getUUID()+" type="+victim.getClass().getName());
    }
    public static final float direct(float health){return 128+health*.5F;}
    public static final float splash(double distance,float health){double base=Math.max(0,100-6*distance);return (float)(base+base/500D*health);}
    public static final float lightning(float health){return 49+health*.21F;}
    static final long iceCount(double volume){return (long)Math.ceil(volume)*2;}
}
