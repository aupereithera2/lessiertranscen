package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.*;
import com.example.lessiertranscen.network.TranscenPackets;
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
    public static float currentHealth(LivingEntity victim){return victim instanceof TranscenZombieAvatar?TranscenNative.read(victim):EngenderHooks.custom_getHealthOf(victim);}
    public static DamageSource source(net.minecraft.world.level.Level level,Entity direct,Entity owner){return new SansDamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SUPER_DAMAGE),direct,owner);}
    public static boolean transcenOwnImpact(LivingEntity victim,DamageSource source){return victim instanceof TranscenZombieAvatar&&(source.is(SUPER_DAMAGE)||source.getEntity() instanceof TranscenZombieAvatar||source.getDirectEntity() instanceof TranscenFireball||source.getDirectEntity() instanceof LessierTranscenLightning||source.getDirectEntity() instanceof TranscenArrow);}
    public static boolean transcenIgnored(Entity entity){return entity!=null&&(entity.isSpectator()||entity instanceof net.minecraft.world.entity.player.Player player&&player.getAbilities().instabuild);}
    public static boolean apply(LivingEntity victim,DamageSource source,float amount){
        if(victim instanceof TranscenZombieAvatar||transcenIgnored(victim)||victim.level().isClientSide||!(amount>0)||TranscenSeverance.transcenPending(victim))return false;
        TranscenWeave.transcenEnsure(victim.getClass());
        TranscenBossSync.transcenRemember(victim);
        EngenderHooks.applyKarmaHit(victim,amount);
        victim.invulnerableTime=0;victim.hurtDuration=10;victim.hurtTime=10;
        if(source.getEntity() instanceof LivingEntity owner)victim.setLastHurtByMob(owner);
        victim.getCombatTracker().recordDamage(source,amount);
        if(victim.level() instanceof ServerLevel server){
            var packet=new ClientboundSetEntityDataPacket(victim.getId(),java.util.List.of(SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,RawHealth.get(victim))));
            server.getChunkSource().broadcastAndSend(victim,packet);server.getChunkSource().broadcastAndSend(victim,new ClientboundHurtAnimationPacket(victim.getId(),victim.getYRot()));
            if(victim instanceof ServerPlayer player)player.connection.send(new ClientboundSetHealthPacket(Math.max(0,currentHealth(victim)),player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));
            TranscenPackets.transcenKarma(victim,EngenderHooks.referenceValue(victim));
        }
        TranscenBossSync.update(victim);
        if(currentHealth(victim)<=0||victim.getHealth()<=0){TranscenSeverance.transcenCutHealth(source.getEntity() instanceof LivingEntity living?living:null,victim,0);EngenderHooks.forceDeath(victim);victim.die(source);}
        return true;
    }
    public static void transcenExecute(LivingEntity victim,LivingEntity owner){
        if(victim instanceof TranscenZombieAvatar||transcenIgnored(victim)||victim.level().isClientSide||TranscenSeverance.transcenPending(victim))return;
        TranscenBossSync.transcenRemember(victim);
        float health=Math.max(0,currentHealth(victim));if(health>0)apply(victim,source(victim.level(),owner,owner),health);
        if(!TranscenSeverance.transcenPending(victim))TranscenSeverance.transcenCutHealth(owner,victim,0);TranscenBossSync.update(victim);
    }
    public static float direct(float health){return 128+health*.5F;}
    public static float splash(double distance,float health){double base=Math.max(0,100-6*distance);return (float)(base+base/500D*health);}
    public static float lightning(float health){return 49+health*.21F;}
    public static long iceCount(double volume){return (long)Math.ceil(volume)*2;}
}
