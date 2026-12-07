package net.minecraft.lessiertranscen.client;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class TranscenClient {
    @SubscribeEvent public static final void transcenSetup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event){event.enqueueWork(TranscenVanillaHud::transcenPrepare);}
    @SubscribeEvent public static final void colors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event){event.register((stack,index)->index==0?net.minecraft.world.item.alchemy.PotionUtils.getColor(net.minecraft.world.item.alchemy.Potions.HEALING):0xffffff,TranscenMod.KILLER_POTION.get());}
    @SubscribeEvent public static final void renderers(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(TranscenMod.KILLER_SPLASH.get(),context->new FullBrightItemRenderer<>(context,1.0F));
        e.registerEntityRenderer(TranscenMod.TRANSCEN_ARROW.get(),TranscenArrowRenderer::new);
        e.registerEntityRenderer(TranscenMod.AVATAR.get(),TranscenAvatarRenderer::new);
        e.registerEntityRenderer(TranscenMod.FIREBALL.get(),context->new FullBrightItemRenderer<>(context,3F));
        e.registerEntityRenderer(TranscenMod.LIGHTNING.get(),TranscenLightningRenderer::new);
    }
    private static final class FullBrightItemRenderer<T extends Entity & ItemSupplier> extends ThrownItemRenderer<T> {
        FullBrightItemRenderer(EntityRendererProvider.Context context,float scale){super(context,scale,true);}
        @Override protected final int getBlockLightLevel(T entity,BlockPos pos){return 15;}
        @Override protected final int getSkyLightLevel(T entity,BlockPos pos){return 15;}
    }
}
