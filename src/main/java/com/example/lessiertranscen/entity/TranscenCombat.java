package com.example.lessiertranscen.entity;

import com.example.lessiertranscen.TranscenMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import java.util.*;

public final class TranscenCombat {
    private TranscenCombat(){}
    public static boolean enemy(LivingEntity e,TranscenZombieAvatar self){
        return e!=self && !(e instanceof TranscenZombieAvatar) && !TranscenDamage.transcenIgnored(e);
    }
    public static void tick(TranscenZombieAvatar self){
        if(!(self.level() instanceof ServerLevel world))return;
        for(LivingEntity victim:world.getEntitiesOfClass(LivingEntity.class,self.getBoundingBox().inflate(256),e->enemy(e,self)&&self.distanceToSqr(e)<=256D*256)) {
            if(victim.getHealth()<=0||TranscenDamage.currentHealth(victim)<=0){
                if(!TranscenSeverance.transcenPending(victim))TranscenDamage.transcenExecute(victim,self);
                else if(self.tickCount%5==0)TranscenBossSync.transcenZero(victim);
            }else if(victim.getBoundingBox().distanceToSqr(self.position())<=4){victim.invulnerableTime=0;TranscenDamage.transcenExecute(victim,self);}
        }
        LivingEntity target=self.getTarget();if(target==null || !enemy(target,self)||self.distanceToSqr(target)>256D*256)return;
        if(self.tickCount%7==0){
            Vec3 origin=self.getEyePosition().add(self.getLookAngle().scale(1.5));
            Vec3 aim=target.getBoundingBox().getCenter().add(target.getDeltaMovement().scale(4)).subtract(origin);
            TranscenFireball ball=new TranscenFireball(TranscenMod.FIREBALL.get(),world);
            ball.setOwner(self);ball.setPos(origin);Vec3 direction=aim.normalize();
            ball.xPower=direction.x*.2;ball.yPower=direction.y*.2;ball.zPower=direction.z*.2;
            world.addFreshEntity(ball);
        }
        if(self.tickCount%60==0){
            world.getEntitiesOfClass(Mob.class,self.getBoundingBox().inflate(128),e->enemy(e,self)&&(e.getTarget()==self||e.getTarget()==target))
                .stream().sorted(Comparator.comparingDouble(self::distanceToSqr)).limit(2).forEach(e->{
                    LessierTranscenLightning bolt=new LessierTranscenLightning(TranscenMod.LIGHTNING.get(),world);
                    bolt.setPos(e.position());bolt.setAttacker(self);world.addFreshEntity(bolt);
                });
        }
        if(self.tickCount%80==0)freeze(world,target);
    }
    private static void freeze(ServerLevel world,LivingEntity target){
        AABB box=target.getBoundingBox();
        long count=TranscenDamage.iceCount(box.getXsize()*box.getYsize()*box.getZsize());
        BlockPos center=BlockPos.containing(box.getCenter());long placed=0;
        // Expand shells until the requested number of new blocks is placed; avoid block entities and bedrock.
        for(int radius=0;placed<count && radius<64;radius++)for(BlockPos p:BlockPos.betweenClosed(center.offset(-radius,-radius,-radius),center.offset(radius,radius,radius))){
            if(radius>0 && Math.max(Math.max(Math.abs(p.getX()-center.getX()),Math.abs(p.getY()-center.getY())),Math.abs(p.getZ()-center.getZ()))!=radius)continue;
            if(!world.isInWorldBounds(p)||!world.hasChunkAt(p))continue;
            var state=world.getBlockState(p);
            if(state.getBlock()==TranscenMod.ETERNAL_ICE.get() || state.hasBlockEntity() || state.getDestroySpeed(world,p)<0)continue;
            if(world.setBlock(p,TranscenMod.ETERNAL_ICE.get().defaultBlockState(),3))placed++;
            if(placed>=count)break;
        }
    }
}
