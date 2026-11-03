package com.example.lessiertranscen.entity;

import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class TranscenZombieAvatar extends Zombie {
    private static final EntityDataAccessor<Integer> TRANSCEN_SNAPSHOT=SynchedEntityData.defineId(TranscenZombieAvatar.class,EntityDataSerializers.INT);
    private final ServerBossEvent transcenBoss = new ServerBossEvent(TranscenMod.avatarName(),BossEvent.BossBarColor.RED,BossEvent.BossBarOverlay.PROGRESS);
    private final TranscenRain transcenRain=new TranscenRain();
    private final TranscenManifestation transcenManifestation=new TranscenManifestation();
    private static final EntityDataAccessor<Integer> TRANSCEN_FORM=SynchedEntityData.defineId(TranscenZombieAvatar.class,EntityDataSerializers.INT);
    public boolean transcenManifested(){return entityData.get(TRANSCEN_FORM)==3;}
    private boolean transcenDamageWindow;
    private boolean transcenAnchored;
    private boolean transcenMovement;
    private boolean transcenDismissed;
    private long transcenEpoch;
    private boolean transcenRotation;
    private float transcenSentYaw=Float.NaN,transcenSentPitch,transcenSentHead,transcenSentBody;
    public boolean transcenRotationAllowed(){return !transcenAnchored||transcenRotation||transcenDismissed;}
    public void transcenOrientation(float yaw,float pitch,float head,float body){
        transcenRotation=true;try{super.setYRot(yaw);super.setXRot(pitch);super.setYHeadRot(head);super.setYBodyRot(body);}finally{transcenRotation=false;}
    }
    void transcenFace(Vec3 movement){
        if(movement.horizontalDistanceSqr()<=.001)return;
        transcenRotation=true;try{super.setYRot((float)(net.minecraft.util.Mth.atan2(-movement.x,movement.z)*net.minecraft.util.Mth.RAD_TO_DEG));super.setYBodyRot(getYRot());}finally{transcenRotation=false;}
    }
    void transcenLook(LivingEntity target){transcenRotation=true;try{lookControl.setLookAt(target,35,35);}finally{transcenRotation=false;}}
    void transcenLook(Vec3 point){transcenRotation=true;try{lookControl.setLookAt(point.x,point.y,point.z);}finally{transcenRotation=false;}}
    public boolean transcenDismissed(){return transcenDismissed;}
    public boolean transcenRegistered(){return transcenAnchored;}
    public boolean transcenPositionAllowed(){return !transcenAnchored||transcenMovement||transcenDismissed;}
    public void transcenDismiss(){
        if(!level().isClientSide)com.example.lessiertranscen.network.TranscenPackets.transcenForm(this,0,0);
        transcenDismissed=true;TranscenPresence.transcenRelease(this);TranscenBossRegistry.transcenForget(getUUID());
        if(!level().isClientSide)for(var player:java.util.List.copyOf(transcenBoss.getPlayers()))com.example.lessiertranscen.network.TranscenPackets.transcenBoss(this,transcenBoss,player,false);
        transcenBoss.removeAllPlayers();
        if(!level().isClientSide)com.example.lessiertranscen.network.TranscenPackets.transcenDismiss(this);
        super.remove(RemovalReason.DISCARDED);
    }
    public TranscenZombieAvatar(EntityType<? extends Zombie> type,Level level){
        super(type,level);setPersistenceRequired();setNoGravity(true);noPhysics=true;
        TranscenNative.create(this,level.isClientSide);
        lookControl=new net.minecraft.world.entity.ai.control.LookControl(this){
            public void setLookAt(double x,double y,double z,float yaw,float pitch){if(transcenRotationAllowed())super.setLookAt(x,y,z,yaw,pitch);}
            public void tick(){transcenRotation=true;try{super.tick();}finally{transcenRotation=false;}}
        };
        if(level instanceof ServerLevel server)transcenEpoch=TranscenClearData.transcenCurrent(server);
        super.setHealth(300);setBaby(false);getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        TranscenPresence.transcenEnroll(this);
    }
    public static AttributeSupplier.Builder transcenAttributes(){
        return Zombie.createAttributes().add(Attributes.MAX_HEALTH,300).add(Attributes.ARMOR,32767)
            .add(Attributes.ARMOR_TOUGHNESS,32767).add(Attributes.KNOCKBACK_RESISTANCE,32767)
            .add(Attributes.ATTACK_DAMAGE,0).add(Attributes.FOLLOW_RANGE,256).add(Attributes.MOVEMENT_SPEED,.3);
    }
    protected void defineSynchedData(){super.defineSynchedData();entityData.define(TRANSCEN_SNAPSHOT,300);entityData.define(TRANSCEN_FORM,0);}
    protected void registerGoals(){
        goalSelector.addGoal(1,new TranscenFlightGoal(this));
        targetSelector.addGoal(1,new TranscenTargetGoal(this));
    }
    protected boolean isSunSensitive(){return false;}
    protected boolean convertsInWater(){return false;}
    public void setBaby(boolean value){super.setBaby(false);}
    public boolean killedEntity(ServerLevel world,LivingEntity target){return false;}
    public net.minecraft.sounds.SoundEvent getAmbientSound(){return TranscenMod.TRANSCEN_DANG.get();}
    public net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source){return TranscenMod.TRANSCEN_DANG.get();}
    public net.minecraft.sounds.SoundEvent getDeathSound(){return TranscenMod.TRANSCEN_DANG.get();}
    public float getVoicePitch(){return 1F;}
    protected void playStepSound(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state){}
    public boolean fireImmune(){return true;}
    public boolean isOnFire(){return false;}
    public void setSecondsOnFire(int seconds){super.clearFire();}
    protected boolean supportsBreakDoorGoal(){return false;}
    public void setCanBreakDoors(boolean value){super.setCanBreakDoors(false);}
    public void setCanPickUpLoot(boolean value){super.setCanPickUpLoot(false);}
    protected void randomizeReinforcementsChance(){getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);}
    public boolean canAttackType(EntityType<?> type){return type!=TranscenMod.AVATAR.get();}
    public boolean doHurtTarget(Entity target){return false;}
    public boolean transcenOpenDamage(){return transcenDamageWindow;}
    public void transcenRefresh(){
        if(transcenDismissed||getHealth()<=0)return;
        revive();removalReason=null;isAddedToWorld=true;
        super.setHealth(getHealth());
        getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE).setBaseValue(0);
        deathTime=0;dead=false;invulnerableTime=20;hurtTime=0;hurtDuration=0;fallDistance=0;
        setInvulnerable(true);setInvisible(false);removeAllEffects();super.clearFire();
        entityData.set(LivingEntity.DATA_EFFECT_COLOR_ID,0);
    }
    public void die(DamageSource source){if(getHealth()<=0)super.die(source);}
    public boolean isNoAi(){return false;}
    public boolean isNoGravity(){return true;}
    public boolean isInvisible(){return false;}
    public float getXRot(){return super.getXRot();}
    public float getYRot(){return super.getYRot();}
    public float getYHeadRot(){return super.getYHeadRot();}
    public float getViewXRot(float partialTick){return super.getViewXRot(partialTick);}
    public float getViewYRot(float partialTick){return super.getViewYRot(partialTick);}
    public void setXRot(float value){if(transcenRotationAllowed())super.setXRot(value);}
    public void setYRot(float value){if(transcenRotationAllowed())super.setYRot(value);}
    public void setYHeadRot(float value){if(transcenRotationAllowed())super.setYHeadRot(value);}
    public void setYBodyRot(float value){if(transcenRotationAllowed())super.setYBodyRot(value);}
    public boolean shouldRender(double x,double y,double z){return true;}
    public boolean shouldRenderAtSqrDistance(double distance){return true;}
    public boolean broadcastToPlayer(ServerPlayer player){return true;}
    public EntityType<?> getType(){return TranscenMod.AVATAR.get();}
    public float getStandingEyeHeight(Pose pose,EntityDimensions dimensions){return 1.62F;}
    public double getX(){return super.getX();}
    public double getY(){return super.getY();}
    public double getZ(){return super.getZ();}
    public Vec3 position(){return super.position();}
    public net.minecraft.world.phys.AABB getBoundingBox(){return super.getBoundingBox();}
    public net.minecraft.world.phys.AABB makeBoundingBox(){return super.makeBoundingBox();}
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling(){return getBoundingBox();}
    public void setPos(double x,double y,double z){if(!transcenAnchored||transcenMovement)super.setPos(x,y,z);}
    public void setPosRaw(double x,double y,double z){if(transcenPositionAllowed())super.setPosRaw(x,y,z);}
    void transcenRelocate(double x,double y,double z){transcenMovement=true;try{super.setPos(x,y,z);}finally{transcenMovement=false;}}
    void transcenAdvance(Vec3 movement){
        transcenMovement=true;
        try{super.move(MoverType.SELF,movement);}finally{transcenMovement=false;}
    }
    public void onAddedToWorld(){
        if(transcenDismissed){super.remove(RemovalReason.DISCARDED);return;}
        TranscenWeave.transcenAwait();
        super.onAddedToWorld();
        TranscenPresence.transcenEnroll(this);
        var transcenPlayer=level().getNearestPlayer(this,-1D);
        if(!transcenManifested()&&transcenPlayer!=null)transcenRelocate(transcenPlayer.getX(),transcenPlayer.getY(),transcenPlayer.getZ());
        if(!transcenManifested()&&!level().isClientSide&&getTarget()==null){double floor=level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,getBlockX(),getBlockZ())+10D;if(getY()<floor)transcenRelocate(getX(),floor,getZ());}
        transcenAnchored=true;
        TranscenSight.transcenBind(level(),level().getEntities());
        TranscenAnchor.transcenCapture(this);TranscenNative.activate(this);
    }
    public void onRemovedFromWorld(){if(!com.example.lessiertranscen.nativecore.TranscenTopology.transcenProtected(this))super.onRemovedFromWorld();}
    public void invalidateCaps(){if(!com.example.lessiertranscen.nativecore.TranscenTopology.transcenProtected(this))super.invalidateCaps();}
    public boolean removeWhenFarAway(double distance){return false;}
    public boolean canChangeDimensions(){return false;}
    public Component getName(){return transcenManifested()?TranscenMod.manifestationName():TranscenMod.avatarName();}
    public Component getDisplayName(){return getName();}
    public float getHealth(){lastDamageSource=null;return TranscenNative.read(this);}
    public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(key==TRANSCEN_SNAPSHOT&&level().isClientSide)TranscenNative.mirror(this,entityData.get(TRANSCEN_SNAPSHOT));}
    public float getMaxHealth(){return 300;}
    public boolean isPushable(){return false;}
    public boolean canBeCollidedWith(){return false;}
    public boolean hurt(DamageSource source,float amount){
        if(level().isClientSide||source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)||TranscenDamage.transcenOwnImpact(this,source)||TranscenNative.read(this)<=0||!(amount>0))return false;
        float settled=net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(amount,getArmorValue(),(float)getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        if(!(settled>=1)||!TranscenNative.consume(this,settled))return false;
        float health=TranscenNative.read(this);RawHealth.set(this,health);entityData.set(TRANSCEN_SNAPSHOT,(int)health);
        if(source.getEntity() instanceof LivingEntity attacker)setLastHurtByMob(attacker);
        level().broadcastEntityEvent(this,(byte)2);playSound(getHurtSound(source),getSoundVolume(),1F);
        TranscenBossSync.send(transcenBoss,health/300F);
        if(health<=0){TranscenBossRegistry.transcenForget(getUUID());for(var player:java.util.List.copyOf(transcenBoss.getPlayers()))com.example.lessiertranscen.network.TranscenPackets.transcenBoss(this,transcenBoss,player,false);die(source);}return true;
    }
    public boolean isInvulnerableTo(DamageSource source){return true;}
    public void actuallyHurt(DamageSource source,float amount){}
    public boolean isAlive(){return !transcenDismissed&&getHealth()>0;}
    public boolean isDeadOrDying(){return transcenDismissed||getHealth()<=0;}
    public void kill(){if(getHealth()<=0)super.kill();}
    public void remove(RemovalReason reason){if(transcenDismissed||getHealth()<=0)super.remove(reason);}
    public void setRemoved(RemovalReason reason){if(transcenDismissed||getHealth()<=0)super.setRemoved(reason);}
    public boolean isRemoved(){return (transcenDismissed||getHealth()<=0) && super.isRemoved();}
    public RemovalReason getRemovalReason(){return !transcenDismissed&&getHealth()>0?null:super.getRemovalReason();}
    protected void tickDeath(){if(getHealth()<=0)super.tickDeath();}
    public void travel(Vec3 input){
        if(com.example.lessiertranscen.block.EternalIceBlock.isFrozen(this)){setDeltaMovement(Vec3.ZERO);return;}
        if(transcenManifested()){setDeltaMovement(Vec3.ZERO);}
        else if(isEffectiveAi()){transcenAdvance(getDeltaMovement());}
        else super.travel(input);
        calculateEntityAnimation(false);
    }
    public void tick(){
        noPhysics=true;setNoGravity(true);
        transcenRefresh();
        if(getHealth()<=0)TranscenPresence.transcenRelease(this);
        if(level().isClientSide){transcenMovement=true;try{super.tick();}finally{transcenMovement=false;}}
        else super.tick();
        if(!level().isClientSide){
            if(getHealth()>0){transcenManifestation.transcenTick(this);entityData.set(TRANSCEN_FORM,transcenManifestation.transcenPhase());}
            transcenBoss.setProgress(getHealth()/300F);
            if(getHealth()>0&&tickCount%20==0){
                transcenBoss.setVisible(true);transcenBoss.setName(getName());transcenBoss.setColor(BossEvent.BossBarColor.RED);transcenBoss.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
                for(var player:java.util.List.copyOf(transcenBoss.getPlayers()))com.example.lessiertranscen.network.TranscenPackets.transcenBoss(this,transcenBoss,player,true);
            }
            if(getHealth()<=0){com.example.lessiertranscen.network.TranscenPackets.transcenForm(this,0,0);transcenBoss.removeAllPlayers();TranscenPresence.transcenRelease(this);}
            if(getHealth()>0&&transcenManifestation.transcenPhase()<2){TranscenCombat.tick(this);transcenRain.transcenTick(this,getTarget());}
            if(transcenSentYaw!=getYRot()||transcenSentPitch!=getXRot()||transcenSentHead!=getYHeadRot()||transcenSentBody!=yBodyRot){
                transcenSentYaw=getYRot();transcenSentPitch=getXRot();transcenSentHead=getYHeadRot();transcenSentBody=yBodyRot;
                com.example.lessiertranscen.network.TranscenPackets.transcenOrientation(this);
            }
        }
    }
    public void startSeenByPlayer(ServerPlayer player){super.startSeenByPlayer(player);com.example.lessiertranscen.network.TranscenPackets.transcenBoss(this,transcenBoss,player,getHealth()>0&&!transcenDismissed);com.example.lessiertranscen.network.TranscenPackets.transcenOrientation(this,player);transcenBoss.addPlayer(player);transcenManifestation.transcenSend(this);}
    public void stopSeenByPlayer(ServerPlayer player){
        if(!transcenDismissed&&getHealth()>0&&player.level()==level()&&distanceToSqr(player)<=2048D*2048)return;
        com.example.lessiertranscen.network.TranscenPackets.transcenBoss(this,transcenBoss,player,false);super.stopSeenByPlayer(player);transcenBoss.removePlayer(player);
    }
    public void addAdditionalSaveData(CompoundTag tag){
        super.addAdditionalSaveData(tag);transcenManifestation.transcenSave(tag);var uuid=getUUID();tag.putByteArray("TranscenNativeHealth",TranscenNative.save(this,uuid.getMostSignificantBits(),uuid.getLeastSignificantBits()));
        tag.remove("TranscenTrueHealth");
        tag.putLong("TranscenClearEpoch",transcenEpoch);
    }
    public void readAdditionalSaveData(CompoundTag tag){
        super.readAdditionalSaveData(tag);transcenManifestation.transcenLoad(tag);entityData.set(TRANSCEN_FORM,transcenManifestation.transcenPhase());
        if(tag.contains("TranscenNativeHealth")){var uuid=getUUID();TranscenNative.restore(this,tag.getByteArray("TranscenNativeHealth"),uuid.getMostSignificantBits(),uuid.getLeastSignificantBits());}
        RawHealth.set(this,TranscenNative.read(this));entityData.set(TRANSCEN_SNAPSHOT,TranscenNative.read(this));setNoGravity(true);noPhysics=true;setBaby(false);
        if(level() instanceof ServerLevel server&&tag.getLong("TranscenClearEpoch")<TranscenClearData.transcenCurrent(server))transcenDismiss();
    }
}
