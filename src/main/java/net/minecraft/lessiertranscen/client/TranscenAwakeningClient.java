package net.minecraft.lessiertranscen.client;

import java.util.*;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import net.minecraft.lessiertranscen.nativecore.TranscenAllReturn;
import net.minecraft.client.Minecraft;

/** Every activation must finish the local one-second signal and dialogue before its acknowledgement. */
public final class TranscenAwakeningClient {
    private static final Map<UUID,TranscenScene> TRANSCEN_SCENES=new HashMap<>();
    private static long transcenEpoch=-1;
    private static final class TranscenScene{
        final UUID owner;final net.minecraft.resources.ResourceLocation world;final long token,epoch;long until;
        int phase;boolean ready,modern,announced;
        TranscenScene(UUID owner,net.minecraft.resources.ResourceLocation world,long token,long epoch,boolean modern){this.owner=owner;this.world=world;this.token=token;this.epoch=epoch;this.modern=modern;}
    }
    private TranscenAwakeningClient(){}
    public static final void transcenAccept(TranscenPackets.TranscenAwakening packet){
        if(packet.epoch()<transcenEpoch)return;
        if(packet.epoch()>transcenEpoch){TRANSCEN_SCENES.clear();transcenEpoch=packet.epoch();}
        if(packet.phase()==0){if(packet.owner().equals(new UUID(0,0)))transcenClear();else{var scene=TRANSCEN_SCENES.get(packet.owner());if(scene!=null)scene.phase=-1;TranscenManifestVisual.transcenApply(new TranscenPackets.TranscenForm(packet.owner(),packet.world(),0,0));}transcenSwitch();return;}
        var scene=TRANSCEN_SCENES.get(packet.owner());
        if(scene==null||scene.token!=packet.token()){scene=new TranscenScene(packet.owner(),packet.world(),packet.token(),packet.epoch(),true);TRANSCEN_SCENES.put(packet.owner(),scene);}
        if(scene.phase<0)return;scene.phase=Math.max(scene.phase,packet.phase());
        if(scene.phase<3||scene.ready)TranscenManifestVisual.transcenApply(new TranscenPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
    }
    public static final void transcenLegacy(TranscenPackets.TranscenForm packet){
        if(packet.phase()==-1){if(transcenEpoch>=0)return;if(packet.since()==0){transcenClear();return;}packet=new TranscenPackets.TranscenForm(new UUID(0,0),packet.world(),3,packet.since());}
        if(packet.phase()==0){if(transcenEpoch>=0&&TRANSCEN_SCENES.containsKey(packet.owner()))return;TRANSCEN_SCENES.remove(packet.owner());TranscenManifestVisual.transcenApply(packet);transcenSwitch();return;}
        if(transcenEpoch>=0)return;
        var scene=TRANSCEN_SCENES.get(packet.owner());if(scene==null){scene=new TranscenScene(packet.owner(),packet.world(),packet.since(),-1,false);TRANSCEN_SCENES.put(packet.owner(),scene);}
        scene.phase=Math.max(scene.phase,packet.phase());if(scene.phase<3||scene.ready)TranscenManifestVisual.transcenApply(new TranscenPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
    }
    public static final void transcenFrame(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;long now=System.nanoTime();
        for(var scene:TRANSCEN_SCENES.values())if(scene.phase>0&&!scene.ready){
            if(scene.until==0){scene.until=now+1_000_000_000L;TranscenManifestVisual.transcenSignal();continue;}
            if(now<scene.until)continue;
            if(!scene.announced){TranscenManifestVisual.transcenSpeak();scene.announced=true;continue;}
            // The preceding GUI frame has now had a chance to draw the newly inserted chat line.
            scene.ready=true;if(scene.modern)TranscenPackets.transcenAwakeningAck(scene.owner,scene.token,scene.epoch);
            TranscenManifestVisual.transcenApply(new TranscenPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
        }
        transcenSwitch();
    }
    private static final void transcenSwitch(){TranscenAllReturn.transcenSet(true,TRANSCEN_SCENES.values().stream().anyMatch(scene->scene.phase==3&&scene.ready));}
    public static final void transcenClear(){TRANSCEN_SCENES.clear();if(Minecraft.getInstance().getConnection()==null)transcenEpoch=-1;TranscenAllReturn.transcenSet(true,false);}
}
