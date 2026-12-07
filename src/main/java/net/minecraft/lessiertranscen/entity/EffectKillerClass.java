package net.minecraft.lessiertranscen.entity;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
public final class EffectKillerClass extends MobEffect
{
    public EffectKillerClass()
    {super(MobEffectCategory.HARMFUL,0xF82423);}
    public final boolean isInstantenous()
    {return true;}
    public final void applyInstantenousEffect(Entity direct,Entity owner,LivingEntity target,int amplifier,double proximity)
    {if(!(target instanceof TranscenAvatarContract)&&!AvatarAbsoluteDamageClass.transcenIgnored(target))AvatarAbsoluteDamageClass.transcenExecute(target,owner instanceof LivingEntity?(LivingEntity)owner:null);}
}
