package com.example.lessiertranscen.client;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.network.TranscenPackets;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class TranscenEggInput {
    private static boolean transcenHeld;
    private static long transcenLastRequest;
    private static void transcenRequest(){long now=System.nanoTime();if(now-transcenLastRequest<100_000_000L)return;transcenLastRequest=now;TranscenPackets.transcenClearRequest();}
    public static void transcenFrame(){
        var mc=Minecraft.getInstance();boolean down=mc.level!=null&&mc.player!=null&&mc.screen==null&&mc.options.keyAttack.isDown();
        if(down&&!transcenHeld&&mc.player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))transcenRequest();
        transcenHeld=down;
    }
    @SubscribeEvent public static void transcenAttack(InputEvent.InteractionKeyMappingTriggered event){
        var player=Minecraft.getInstance().player;
        if(event.isAttack()&&player!=null&&player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get())){
            transcenRequest();event.setCanceled(true);event.setSwingHand(true);
        }
    }
}
