package net.minecraft.lessiertranscen.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.*;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.AudioDongClass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.LightningBolt;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class LighningTranscendenceEffectsClass extends LightningBoltRenderer
{

    // ===== merged from LighningTranscendenceEffectsClass =====
    public LighningTranscendenceEffectsClass(EntityRendererProvider.Context context)
    {super(context);}
    @Override protected final int getBlockLightLevel(LightningBolt bolt,net.minecraft.core.BlockPos pos)
    {return 15;}
    @Override protected final int getSkyLightLevel(LightningBolt bolt,net.minecraft.core.BlockPos pos)
    {return 15;}
    public final void render(LightningBolt bolt,float yaw,float partialTick,PoseStack pose,final MultiBufferSource buffers,int light)
    {
        MultiBufferSource redBuffers=new MultiBufferSource()
        {
            @Override
            public final VertexConsumer getBuffer(net.minecraft.client.renderer.RenderType renderType)
            {
                return new TranscenRed(buffers.getBuffer(renderType));
            }
        };
        super.render(bolt,yaw,partialTick,pose,redBuffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }
    private record TranscenRed(VertexConsumer delegate) implements VertexConsumer
    {
        public final VertexConsumer vertex(double x,double y,double z)
        {delegate.vertex(x,y,z);return this;}
        public final VertexConsumer color(int red,int green,int blue,int alpha)
        {delegate.color(255,0,0,alpha);return this;}
        public final VertexConsumer uv(float u,float v)
        {delegate.uv(u,v);return this;}
        public final VertexConsumer overlayCoords(int u,int v)
        {delegate.overlayCoords(u,v);return this;}
        public final VertexConsumer uv2(int u,int v)
        {delegate.uv2(u,v);return this;}
        public final VertexConsumer normal(float x,float y,float z)
        {delegate.normal(x,y,z);return this;}
        public final void endVertex()
        {delegate.endVertex();}
        public final void defaultColor(int red,int green,int blue,int alpha)
        {delegate.defaultColor(255,0,0,alpha);}
        public final void unsetDefaultColor()
        {delegate.unsetDefaultColor();}
    }

    // ===== merged from LighningTranscendenceEffectsClass =====
    @SubscribeEvent(priority=EventPriority.LOW)
    public static final void transcenSound(PlaySoundEvent event)
    {
        if(AudioDongClass.TRANSCEN_LIGHTNING.get()<=0)return;
        SoundInstance sound=event.getSound();if(sound==null)return;
        if(sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())||sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_IMPACT.getLocation()))event.setSound(new TranscenThunder(sound));
    }
    private record TranscenThunder(SoundInstance original) implements SoundInstance
    {
        public final ResourceLocation getLocation()
        {return original.getLocation();}
        public final WeighedSoundEvents resolve(SoundManager manager)
        {return original.resolve(manager);}
        public final Sound getSound()
        {return original.getSound();}
        public final SoundSource getSource()
        {return original.getSource();}
        public final boolean isLooping()
        {return original.isLooping();}
        public final boolean isRelative()
        {return original.isRelative();}
        public final int getDelay()
        {return original.getDelay();}
        public final float getVolume()
        {return original.getVolume()*2F;}
        public final float getPitch()
        {return original.getPitch()*1.15F;}
        public final double getX()
        {return original.getX();}
        public final double getY()
        {return original.getY();}
        public final double getZ()
        {return original.getZ();}
        public final Attenuation getAttenuation()
        {return original.getAttenuation();}
        public final boolean canStartSilent()
        {return original.canStartSilent();}
        public final boolean canPlaySound()
        {return original.canPlaySound();}
    }
}
