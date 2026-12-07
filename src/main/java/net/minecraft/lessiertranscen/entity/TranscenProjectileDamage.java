package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenProjectileDamage {
    @SubscribeEvent public static final void transcenExplosion(net.minecraftforge.event.level.ExplosionEvent.Detonate event){
        if(event.getExplosion().getDirectSourceEntity() instanceof TranscenFireballContract)event.getAffectedEntities().removeIf(entity->entity instanceof TranscenAvatarContract||TranscenDamage.transcenIgnored(entity));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static final void convert(LivingAttackEvent event){
        if(event.getSource().getDirectEntity() instanceof TranscenFireballContract&&!event.getSource().is(TranscenDamage.SUPER_DAMAGE)){
            event.setCanceled(true);TranscenDamage.apply(event.getEntity(),event.getSource(),event.getAmount());
        }
    }
}
