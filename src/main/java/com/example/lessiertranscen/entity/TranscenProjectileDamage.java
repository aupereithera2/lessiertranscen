package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenProjectileDamage {
    @SubscribeEvent public static void transcenExplosion(net.minecraftforge.event.level.ExplosionEvent.Detonate event){
        if(event.getExplosion().getDirectSourceEntity() instanceof TranscenFireball)event.getAffectedEntities().removeIf(entity->entity instanceof TranscenZombieAvatar);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void convert(LivingAttackEvent event){
        if(event.getSource().getDirectEntity() instanceof TranscenFireball&&!event.getSource().is(TranscenDamage.SUPER_DAMAGE)){
            event.setCanceled(true);TranscenDamage.apply(event.getEntity(),event.getSource(),event.getAmount());
        }
    }
}
