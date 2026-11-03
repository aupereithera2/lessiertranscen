package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
public final class TranscenKillerPotion extends ThrownPotion {
    public TranscenKillerPotion(EntityType<? extends ThrownPotion> type,Level level){super(type,level);}
    protected Item getDefaultItem(){return TranscenMod.KILLER_POTION.get();}
    protected void onHit(HitResult hit){
        if(level().isClientSide)return;
        var center=hit.getLocation();
        for(var target:level().getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(4),entity->!(entity instanceof Zombie)&&!entity.isSpectator())){
            if(target.position().distanceToSqr(center)<=16)TranscenDamage.transcenExecute(target,getOwner() instanceof LivingEntity living?living:null);
        }
        level().levelEvent(2002,blockPosition(),net.minecraft.world.item.alchemy.PotionUtils.getColor(net.minecraft.world.item.alchemy.Potions.HEALING));discard();
    }
}
