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
    @SubscribeEvent public static void transcenAttack(InputEvent.InteractionKeyMappingTriggered event){
        var player=Minecraft.getInstance().player;
        if(event.isAttack()&&player!=null&&player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get())){
            TranscenPackets.transcenClearRequest();event.setCanceled(true);event.setSwingHand(true);
        }
    }
}
