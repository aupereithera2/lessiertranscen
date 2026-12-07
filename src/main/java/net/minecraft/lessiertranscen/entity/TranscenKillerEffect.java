package net.minecraft.lessiertranscen.entity;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
public final class TranscenKillerEffect extends MobEffect {
    public TranscenKillerEffect(){super(MobEffectCategory.HARMFUL,0xF82423);}
    public final boolean isInstantenous(){return true;}
    public final void applyInstantenousEffect(Entity direct,Entity owner,LivingEntity target,int amplifier,double proximity){if(!(target instanceof TranscenAvatarContract)&&!TranscenDamage.transcenIgnored(target))TranscenDamage.transcenExecute(target,owner instanceof LivingEntity living?living:null);}
}
