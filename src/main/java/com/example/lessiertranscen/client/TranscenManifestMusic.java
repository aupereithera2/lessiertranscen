package com.example.lessiertranscen.client;

import com.example.lessiertranscen.TranscenMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** One streaming loop per client, independent of the number of manifestations. */
public final class TranscenManifestMusic {
    private static TranscenLoop transcenLoop;
    private TranscenManifestMusic(){}
    public static void transcenTick(){
        var mc=Minecraft.getInstance();
        if(!TranscenManifestVisual.transcenPresent()){transcenStop();return;}
        mc.getMusicManager().stopPlaying();
        if(transcenLoop==null||transcenLoop.isStopped()){
            transcenLoop=new TranscenLoop();mc.getSoundManager().play(transcenLoop);
        }
    }
    public static void transcenStop(){
        if(transcenLoop!=null){Minecraft.getInstance().getSoundManager().stop(transcenLoop);transcenLoop=null;}
    }
    private static final class TranscenLoop extends AbstractTickableSoundInstance {
        private TranscenLoop(){
            super(TranscenMod.TRANSCEN_MANIFEST_MUSIC.get(),SoundSource.MUSIC,RandomSource.create());
            looping=true;delay=0;volume=1F;pitch=1F;relative=true;attenuation=SoundInstance.Attenuation.NONE;
        }
        public void tick(){if(!TranscenManifestVisual.transcenPresent())stop();}
    }
}
