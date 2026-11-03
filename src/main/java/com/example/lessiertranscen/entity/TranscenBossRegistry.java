package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.nativecore.TranscenNative;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.Level;
/** Independent client ownership, separate from the vanilla packet-controlled boss-event map. */
public final class TranscenBossRegistry {
    public record TranscenBar(Level world,UUID owner,UUID id,int health){}
    private static final Map<UUID,TranscenBar> TRANSCEN_BARS=new LinkedHashMap<>();
    private TranscenBossRegistry(){}
    public static synchronized void transcenBind(Level world,UUID owner,UUID id,int health,boolean active){
        if(!active||health<=0){TRANSCEN_BARS.remove(id);return;}
        if(world!=null)TRANSCEN_BARS.put(id,new TranscenBar(world,owner,id,health));
    }
    public static int transcenHealth(TranscenBar bar){
        for(var avatar:TranscenPresence.transcenAll(bar.world))if(avatar.getUUID().equals(bar.owner))return avatar.transcenDismissed()?0:TranscenNative.read(avatar);
        return bar.health;
    }
    public static synchronized List<TranscenBar> transcenBars(Level world){
        TRANSCEN_BARS.values().removeIf(bar->bar.world!=world||transcenHealth(bar)<=0);
        return List.copyOf(TRANSCEN_BARS.values());
    }
    public static synchronized boolean transcenProtect(UUID id){var bar=TRANSCEN_BARS.get(id);return bar!=null&&transcenHealth(bar)>0;}
    public static synchronized void transcenForget(UUID owner){TRANSCEN_BARS.values().removeIf(bar->bar.owner.equals(owner));}
    public static synchronized void transcenClear(){TRANSCEN_BARS.clear();}
    public static boolean transcenPacket(ClientboundBossEventPacket packet){
        var blocked=new boolean[1];
        packet.dispatch(new ClientboundBossEventPacket.Handler(){
            private void check(UUID id){TranscenZeroBars.transcenSeen(id);blocked[0]=transcenProtect(id)||TranscenZeroBars.transcenProtect(id);}
            public void add(UUID id,Component name,float progress,BossEvent.BossBarColor color,BossEvent.BossBarOverlay overlay,boolean dark,boolean music,boolean fog){check(id);}
            public void remove(UUID id){check(id);}
            public void updateProgress(UUID id,float progress){check(id);}
            public void updateName(UUID id,Component name){check(id);}
            public void updateStyle(UUID id,BossEvent.BossBarColor color,BossEvent.BossBarOverlay overlay){check(id);}
            public void updateProperties(UUID id,boolean dark,boolean music,boolean fog){check(id);}
        });
        return blocked[0];
    }
}
