package com.example.lessiertranscen.entity;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
public final class TranscenKillerEffect extends MobEffect {
    public TranscenKillerEffect(){super(MobEffectCategory.HARMFUL,0xF82423);}
    public boolean isInstantenous(){return true;}
    public void applyInstantenousEffect(Entity direct,Entity owner,LivingEntity target,int amplifier,double proximity){if(!(target instanceof Zombie))TranscenDamage.transcenExecute(target,owner instanceof LivingEntity living?living:null);}
}
