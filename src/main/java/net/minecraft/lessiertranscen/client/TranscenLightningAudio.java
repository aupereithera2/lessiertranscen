package net.minecraft.lessiertranscen.client;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.TranscenAudio;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class TranscenLightningAudio {
    @SubscribeEvent(priority=EventPriority.LOW)
    public static final void transcenSound(PlaySoundEvent event){
        if(TranscenAudio.TRANSCEN_LIGHTNING.get()<=0)return;
        var sound=event.getSound();if(sound==null)return;
        if(sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())||sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_IMPACT.getLocation()))event.setSound(new TranscenThunder(sound));
    }
    private record TranscenThunder(SoundInstance original) implements SoundInstance {
        public final ResourceLocation getLocation(){return original.getLocation();}
        public final WeighedSoundEvents resolve(SoundManager manager){return original.resolve(manager);}
        public final Sound getSound(){return original.getSound();}
        public final SoundSource getSource(){return original.getSource();}
        public final boolean isLooping(){return original.isLooping();}
        public final boolean isRelative(){return original.isRelative();}
        public final int getDelay(){return original.getDelay();}
        public final float getVolume(){return original.getVolume()*2F;}
        public final float getPitch(){return original.getPitch()*1.15F;}
        public final double getX(){return original.getX();}
        public final double getY(){return original.getY();}
        public final double getZ(){return original.getZ();}
        public final Attenuation getAttenuation(){return original.getAttenuation();}
        public final boolean canStartSilent(){return original.canStartSilent();}
        public final boolean canPlaySound(){return original.canPlaySound();}
    }
}
