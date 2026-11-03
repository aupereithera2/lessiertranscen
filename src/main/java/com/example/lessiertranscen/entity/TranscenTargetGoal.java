package com.example.lessiertranscen.entity;
import java.util.EnumSet;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.Goal;
/** Proactive nearest-target selection within 256m, excluding avatars and protected player modes. */
public final class TranscenTargetGoal extends Goal {
    private final TranscenZombieAvatar transcenAvatar;
    public TranscenTargetGoal(TranscenZombieAvatar avatar){transcenAvatar=avatar;setFlags(EnumSet.of(Flag.TARGET));}
    public boolean canUse(){return true;}
    public boolean requiresUpdateEveryTick(){return true;}
    public void tick(){
        if(transcenAvatar.transcenManifested()){transcenAvatar.setTarget(null);return;}
        LivingEntity current=transcenAvatar.getTarget();
        if(current!=null&&TranscenCombat.enemy(current,transcenAvatar)&&transcenAvatar.level().getEntity(current.getId())==current&&transcenAvatar.distanceToSqr(current)<=256D*256)return;
        LivingEntity candidate=transcenAvatar.getLastHurtByMob();
        if(candidate==null||!TranscenCombat.enemy(candidate,transcenAvatar)||transcenAvatar.distanceToSqr(candidate)>256D*256)candidate=null;
        double distance=candidate==null?Double.MAX_VALUE:transcenAvatar.distanceToSqr(candidate);
        for(LivingEntity mob:transcenAvatar.level().getEntitiesOfClass(LivingEntity.class,transcenAvatar.getBoundingBox().inflate(256),e->TranscenCombat.enemy(e,transcenAvatar)&&transcenAvatar.distanceToSqr(e)<=256D*256)){
            double next=transcenAvatar.distanceToSqr(mob);if(next<distance){candidate=mob;distance=next;}
        }
        transcenAvatar.setTarget(candidate);
    }
}
