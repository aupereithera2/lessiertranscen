package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.network.TranscenPackets;
import com.example.lessiertranscen.nativecore.EngenderHooks;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
/** Straight swept trajectory independent of vanilla drag, shields, block clipping and motion setters. */
public final class TranscenArrow extends AbstractArrow implements IEntityAdditionalSpawnData {
    private Vec3 transcenOrigin=Vec3.ZERO;
    private Vec3 transcenVelocity=Vec3.ZERO;
    private int transcenAge;
    private boolean transcenLocked,transcenPositioning,transcenGone;
    private final Set<UUID> transcenHits=new HashSet<>();
    public TranscenArrow(EntityType<? extends AbstractArrow> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);pickup=Pickup.DISALLOWED;}
    public void transcenLaunch(Vec3 position,Vec3 velocity){transcenOrigin=position;transcenVelocity=velocity;transcenLocked=true;transcenPositioning=true;try{super.setPos(position);}finally{transcenPositioning=false;}super.setDeltaMovement(velocity);}
    public float getYRot(){return transcenLocked?(float)Math.toDegrees(Math.atan2(transcenVelocity.x,transcenVelocity.z)):super.getYRot();}
    public float getXRot(){return transcenLocked?(float)Math.toDegrees(Math.atan2(transcenVelocity.y,transcenVelocity.horizontalDistance())):super.getXRot();}
    public Vec3 transcenDirection(){return transcenVelocity;}
    public int transcenLifetime(){return transcenAge;}
    public void setPos(double x,double y,double z){if(!transcenLocked||transcenPositioning)super.setPos(x,y,z);}
    public void setDeltaMovement(Vec3 velocity){if(!transcenLocked)super.setDeltaMovement(velocity);}
    public void setDeltaMovement(double x,double y,double z){if(!transcenLocked)super.setDeltaMovement(x,y,z);}
    public Vec3 getDeltaMovement(){return transcenLocked?transcenVelocity:super.getDeltaMovement();}
    public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){if(!transcenLocked)super.lerpTo(x,y,z,yaw,pitch,steps,teleport);}
    public boolean hurt(DamageSource source,float amount){return false;}
    public boolean isPushable(){return false;}
    public boolean isPickable(){return false;}
    public boolean canBeCollidedWith(){return false;}
    public boolean isNoGravity(){return true;}
    protected ItemStack getPickupItem(){return new ItemStack(Items.ARROW);}
    public void remove(RemovalReason reason){}
    public void setRemoved(RemovalReason reason){if(transcenGone)super.setRemoved(reason);}
    public void onAddedToWorld(){super.onAddedToWorld();TranscenArrowLifetime.transcenTrack(this);}
    public void transcenVanish(boolean network){if(transcenGone)return;transcenGone=true;TranscenArrowLifetime.transcenForget(this);if(network&&!level().isClientSide)TranscenPackets.transcenRemove(this,true);super.setRemoved(RemovalReason.DISCARDED);}
    public void tick(){
        if(transcenGone)return;
        baseTick();noPhysics=true;setNoGravity(true);
        Vec3 start=transcenOrigin.add(transcenVelocity.scale(transcenAge));
        Vec3 end=transcenOrigin.add(transcenVelocity.scale(++transcenAge));
        if(!level().isClientSide){
            AABB sweep=new AABB(start,end).inflate(1);
            for(var target:level().getEntitiesOfClass(LivingEntity.class,sweep,entity->!(entity instanceof Zombie)&&!TranscenDamage.transcenIgnored(entity)&&EngenderHooks.custom_isAliveOf(entity))){
                AABB box=target.getBoundingBox().inflate(.3);
                if((box.contains(start)||box.clip(start,end).isPresent())&&transcenHits.add(target.getUUID()))TranscenDamage.apply(target,TranscenDamage.source(level(),this,getOwner()),100);
            }
        }
        transcenPositioning=true;try{super.setPos(end.x,end.y,end.z);}finally{transcenPositioning=false;}
        if(transcenAge>=20)transcenVanish(true);
    }
    public void writeSpawnData(FriendlyByteBuf data){data.writeDouble(transcenOrigin.x);data.writeDouble(transcenOrigin.y);data.writeDouble(transcenOrigin.z);data.writeDouble(transcenVelocity.x);data.writeDouble(transcenVelocity.y);data.writeDouble(transcenVelocity.z);data.writeVarInt(transcenAge);}
    public void readSpawnData(FriendlyByteBuf data){Vec3 origin=new Vec3(data.readDouble(),data.readDouble(),data.readDouble());Vec3 velocity=new Vec3(data.readDouble(),data.readDouble(),data.readDouble());transcenAge=data.readVarInt();transcenLaunch(origin,velocity);}
    public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}
