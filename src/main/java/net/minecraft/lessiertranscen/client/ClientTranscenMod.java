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
public final class ClientTranscenMod
{
    @SubscribeEvent public static final void transcenSetup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event)
    {
        event.enqueueWork(new Runnable()
        {
            @Override
            public final void run()
            {
                HUDSuperVanillaClass.transcenPrepare();
            }
        });
    }
    @SubscribeEvent public static final void registerShaders(net.minecraftforge.client.event.RegisterShadersEvent event)
    {
        EndOfSrpLiteClientClass.registerShaders(event);
    }
    @SubscribeEvent public static final void colors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event)
    {
        event.register(new net.minecraft.client.color.item.ItemColor()
        {
            @Override
            public final int getColor(net.minecraft.world.item.ItemStack stack, int tintIndex)
            {
                return tintIndex == 0 ? net.minecraft.world.item.alchemy.PotionUtils.getColor(net.minecraft.world.item.alchemy.Potions.HEALING) : 0xffffff;
            }
        }, TranscenMod.KILLER_POTION.get());
    }
    @SubscribeEvent public static final void renderers(EntityRenderersEvent.RegisterRenderers event)
    {
        event.registerEntityRenderer(TranscenMod.KILLER_SPLASH.get(), new EntityRendererProvider<net.minecraft.world.entity.projectile.ThrownPotion>()
        {
            @Override
            public final EntityRenderer<net.minecraft.world.entity.projectile.ThrownPotion> create(EntityRendererProvider.Context context)
            {
                return new FullBrightItemRenderer<>(context, 1.0F);
            }
        });
        event.registerEntityRenderer(TranscenMod.TRANSCEN_ARROW.get(), new EntityRendererProvider<net.minecraft.world.entity.projectile.AbstractArrow>()
        {
            @Override
            public final EntityRenderer<net.minecraft.world.entity.projectile.AbstractArrow> create(EntityRendererProvider.Context context)
            {
                return new RendererEntityTranscenArrowClass(context);
            }
        });
        event.registerEntityRenderer(TranscenMod.AVATAR.get(), new EntityRendererProvider<net.minecraft.world.entity.monster.Zombie>()
        {
            @Override
            public final EntityRenderer<net.minecraft.world.entity.monster.Zombie> create(EntityRendererProvider.Context context)
            {
                return new RendererEntityAvatarClass(context);
            }
        });
        event.registerEntityRenderer(TranscenMod.FIREBALL.get(), new EntityRendererProvider<net.minecraft.world.entity.projectile.LargeFireball>()
        {
            @Override
            public final EntityRenderer<net.minecraft.world.entity.projectile.LargeFireball> create(EntityRendererProvider.Context context)
            {
                return new FullBrightItemRenderer<>(context, 3F);
            }
        });
        event.registerEntityRenderer(TranscenMod.LIGHTNING.get(), new EntityRendererProvider<net.minecraft.world.entity.LightningBolt>()
        {
            @Override
            public final EntityRenderer<net.minecraft.world.entity.LightningBolt> create(EntityRendererProvider.Context context)
            {
                return new LighningTranscendenceEffectsClass(context);
            }
        });
    }
    private static final class FullBrightItemRenderer<T extends Entity & ItemSupplier> extends ThrownItemRenderer<T>
    {
        FullBrightItemRenderer(EntityRendererProvider.Context context,float scale)
        {super(context,scale,true);}
        @Override protected final int getBlockLightLevel(T entity,BlockPos pos)
        {return 15;}
        @Override protected final int getSkyLightLevel(T entity,BlockPos pos)
        {return 15;}
    }
}
