package com.example.lessiertranscen.client;

import com.example.lessiertranscen.TranscenMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** One streaming loop per client, independent of the number of manifestations. */
public final class TranscenManifestMusic {
    private static TranscenLoop transcenLoop;
    private static long transcenNextCheck,transcenStarted;
    private TranscenManifestMusic(){}
    public static void transcenTick(){
        var mc=Minecraft.getInstance();long now=System.nanoTime();if(now<transcenNextCheck)return;transcenNextCheck=now+50_000_000L;
        if(!TranscenManifestVisual.transcenPresent()){transcenStop();return;}
        if(mc.options.getSoundSourceVolume(SoundSource.MASTER)<=0||mc.options.getSoundSourceVolume(SoundSource.HOSTILE)<=0){transcenStop();return;}
        if(transcenLoop!=null&&!mc.getSoundManager().isActive(transcenLoop)&&now-transcenStarted>2_000_000_000L)transcenStop();
        if(transcenLoop==null||transcenLoop.isStopped()){
            mc.getMusicManager().stopPlaying();transcenLoop=new TranscenLoop();transcenStarted=now;mc.getSoundManager().play(transcenLoop);
        }
    }
    public static void transcenStop(){
        transcenNextCheck=0;
        if(transcenLoop!=null){Minecraft.getInstance().getSoundManager().stop(transcenLoop);transcenLoop=null;}
    }
    private static final class TranscenLoop extends AbstractTickableSoundInstance {
        private TranscenLoop(){
            super(TranscenMod.TRANSCEN_MANIFEST_MUSIC.get(),SoundSource.HOSTILE,RandomSource.create());
            looping=true;delay=0;volume=1F;pitch=1F;relative=true;attenuation=SoundInstance.Attenuation.NONE;
        }
        public void tick(){if(!TranscenManifestVisual.transcenPresent())stop();}
    }
}
