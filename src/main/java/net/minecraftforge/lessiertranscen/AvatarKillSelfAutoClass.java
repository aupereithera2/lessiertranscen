package net.minecraftforge.lessiertranscen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
public final class AvatarKillSelfAutoClass
{
    private static boolean transcenHeld;
    private static long transcenLastRequest;
    private static final void transcenRequest()
    {long now=System.nanoTime();if(now-transcenLastRequest<100_000_000L)return;transcenLastRequest=now;NetworkPackets.transcenClearRequest();}
    static final void transcenFrame()
    {
        Minecraft minecraft=Minecraft.getInstance();boolean down=minecraft.level!=null&&minecraft.player!=null&&minecraft.screen==null&&minecraft.options.keyAttack.isDown();
        if(down&&!transcenHeld&&minecraft.player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))transcenRequest();
        transcenHeld=down;
    }
    static final void onJvmtiAttack(net.minecraft.client.player.LocalPlayer player)
    {
        if(player!=null)
        {
            transcenRequest();
            player.swing(InteractionHand.MAIN_HAND);
        }
    }
}
