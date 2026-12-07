package net.minecraft.lessiertranscen.client;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.network.NetworkPackets;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class AvatarKillSelfAutoClass
{
    private static boolean transcenHeld;
    private static long transcenLastRequest;
    private static final void transcenRequest()
    {long now=System.nanoTime();if(now-transcenLastRequest<100_000_000L)return;transcenLastRequest=now;NetworkPackets.transcenClearRequest();}
    public static final void transcenFrame()
    {
        Minecraft minecraft=Minecraft.getInstance();boolean down=minecraft.level!=null&&minecraft.player!=null&&minecraft.screen==null&&minecraft.options.keyAttack.isDown();
        if(down&&!transcenHeld&&minecraft.player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))transcenRequest();
        transcenHeld=down;
    }
    @SubscribeEvent public static final void transcenAttack(InputEvent.InteractionKeyMappingTriggered event)
    {
        net.minecraft.client.player.LocalPlayer player=Minecraft.getInstance().player;
        if(event.isAttack()&&player!=null&&player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))
        {
            transcenRequest();event.setCanceled(true);event.setSwingHand(true);
        }
    }
}
