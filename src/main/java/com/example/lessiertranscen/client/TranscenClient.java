package com.example.lessiertranscen.client;
import com.example.lessiertranscen.TranscenMod;
import net.minecraft.client.renderer.entity.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class TranscenClient {
    @SubscribeEvent public static void colors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event){event.register((stack,index)->index==0?net.minecraft.world.item.alchemy.PotionUtils.getColor(net.minecraft.world.item.alchemy.Potions.HEALING):0xffffff,TranscenMod.KILLER_POTION.get());}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(TranscenMod.KILLER_SPLASH.get(),ThrownItemRenderer::new);
        e.registerEntityRenderer(TranscenMod.TRANSCEN_ARROW.get(),TranscenArrowRenderer::new);
        e.registerEntityRenderer(TranscenMod.AVATAR.get(),TranscenAvatarRenderer::new);
        e.registerEntityRenderer(TranscenMod.FIREBALL.get(),context->new ThrownItemRenderer<>(context,3F,true));
        e.registerEntityRenderer(TranscenMod.LIGHTNING.get(),TranscenLightningRenderer::new);
    }
}
