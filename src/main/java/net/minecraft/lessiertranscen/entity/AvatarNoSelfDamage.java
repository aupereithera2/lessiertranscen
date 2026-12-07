package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class AvatarNoSelfDamage
{
    @SubscribeEvent public static final void transcenExplosion(net.minecraftforge.event.level.ExplosionEvent.Detonate event)
    {
        if(event.getExplosion().getDirectSourceEntity() instanceof EntityFireballContractClass)
        {
            for(java.util.Iterator<net.minecraft.world.entity.Entity> iterator=event.getAffectedEntities().iterator();iterator.hasNext();)
            {
                net.minecraft.world.entity.Entity entity=iterator.next();
                if(entity instanceof TranscenAvatarContract||AvatarAbsoluteDamageClass.transcenIgnored(entity))iterator.remove();
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static final void convert(LivingAttackEvent event)
    {
        if(event.getSource().getDirectEntity() instanceof EntityFireballContractClass&&!event.getSource().is(AvatarAbsoluteDamageClass.SUPER_DAMAGE))
        {
            event.setCanceled(true);AvatarAbsoluteDamageClass.apply(event.getEntity(),event.getSource(),event.getAmount());
        }
    }
}
