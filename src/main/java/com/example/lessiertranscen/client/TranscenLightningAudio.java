package com.example.lessiertranscen.client;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.entity.TranscenAudio;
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
    public static void transcenSound(PlaySoundEvent event){
        if(!TranscenAudio.transcenLightningActive())return;
        var sound=event.getSound();if(sound==null)return;
        if(sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())||sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_IMPACT.getLocation()))event.setSound(new TranscenThunder(sound));
    }
    private record TranscenThunder(SoundInstance original) implements SoundInstance {
        public ResourceLocation getLocation(){return original.getLocation();}
        public WeighedSoundEvents resolve(SoundManager manager){return original.resolve(manager);}
        public Sound getSound(){return original.getSound();}
        public SoundSource getSource(){return original.getSource();}
        public boolean isLooping(){return original.isLooping();}
        public boolean isRelative(){return original.isRelative();}
        public int getDelay(){return original.getDelay();}
        public float getVolume(){return original.getVolume()*2F;}
        public float getPitch(){return original.getPitch()*1.15F;}
        public double getX(){return original.getX();}
        public double getY(){return original.getY();}
        public double getZ(){return original.getZ();}
        public Attenuation getAttenuation(){return original.getAttenuation();}
        public boolean canStartSilent(){return original.canStartSilent();}
        public boolean canPlaySound(){return original.canPlaySound();}
    }
}
