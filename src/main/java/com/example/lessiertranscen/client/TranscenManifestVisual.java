package com.example.lessiertranscen.client;

import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.TranscenAllReturn;
import com.example.lessiertranscen.network.TranscenPackets;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class TranscenManifestVisual {
    private record TranscenView(ResourceLocation world,int phase,long since){}
    private static final Map<UUID,TranscenView> TRANSCEN_FORMS=new HashMap<>();
    private static final ResourceLocation TRANSCEN_SIGNAL=new ResourceLocation(TranscenMod.MODID,"textures/gui/signal_loss.png");
    public static final ResourceLocation TRANSCEN_BARS=new ResourceLocation(TranscenMod.MODID,"textures/gui/manifestation_bars.png");
    private static final int[] TRANSCEN_COLORS={0xFF0000,0xFFFF00,0x00FF00,0x0000FF,0x800080};
    private static final int[] TRANSCEN_SKY={0xFF0000,0xFFFF00,0x800080,0x00FF00,0x00FFFF};
    private static long transcenSignalUntil;
    private static int transcenDialogue;
    private static final Set<UUID> TRANSCEN_SPOKEN=new HashSet<>();
    public static void transcenAccept(TranscenPackets.TranscenForm packet){
        if(packet.phase()==-1){TranscenAllReturn.transcenSet(true,packet.since()!=0);if(packet.since()==0)TRANSCEN_FORMS.values().removeIf(form->form.phase()==3);return;}
        var old=TRANSCEN_FORMS.get(packet.owner());
        if(packet.phase()==0){TRANSCEN_FORMS.remove(packet.owner());TRANSCEN_SPOKEN.remove(packet.owner());TranscenAllReturn.transcenSet(true,TRANSCEN_FORMS.values().stream().anyMatch(form->form.phase()==3));return;}
        TRANSCEN_FORMS.put(packet.owner(),new TranscenView(packet.world(),packet.phase(),packet.since()));
        if(packet.phase()==3)TranscenAllReturn.transcenSet(true,true);
        var mc=Minecraft.getInstance();if(mc.level==null||!mc.level.dimension().location().equals(packet.world()))return;
        if(packet.phase()==1&&(old==null||old.phase()!=1)){transcenSignalUntil=Math.max(transcenSignalUntil,System.nanoTime()+1_000_000_000L);}
        if(packet.phase()==2&&old!=null&&old.phase()==1&&TRANSCEN_SPOKEN.add(packet.owner()))transcenDialogue++;
    }
    public static boolean transcenPresent(){var mc=Minecraft.getInstance();return mc.level!=null&&mc.player!=null&&TRANSCEN_FORMS.values().stream().anyMatch(form->form.phase()==3&&form.world().equals(mc.level.dimension().location()));}
    public static boolean transcenForm(UUID owner){var state=TRANSCEN_FORMS.get(owner);return state!=null&&state.phase()==3;}
    private static long transcenAge(UUID owner){var state=TRANSCEN_FORMS.get(owner);var world=Minecraft.getInstance().level;return state==null||world==null?0:Math.max(0,world.getGameTime()-state.since());}
    public static int transcenColor(UUID owner){return TRANSCEN_COLORS[(int)(transcenAge(owner)/8%5)];}
    public static void transcenClear(){TranscenManifestMusic.transcenStop();TRANSCEN_FORMS.clear();TRANSCEN_SPOKEN.clear();transcenSignalUntil=0;transcenDialogue=0;TranscenAllReturn.transcenSet(true,false);}
    @SubscribeEvent public static void transcenWorldUnload(net.minecraftforge.event.level.LevelEvent.Unload event){
        if(event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel world){TRANSCEN_FORMS.values().removeIf(form->form.world().equals(world.dimension().location()));transcenSignalUntil=0;transcenDialogue=0;TranscenManifestMusic.transcenStop();}
    }
    @SubscribeEvent public static void transcenLogout(ClientPlayerNetworkEvent.LoggingOut event){transcenClear();}
    @SubscribeEvent public static void transcenTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null){transcenClear();return;}
        TranscenManifestMusic.transcenTick();
        if(System.nanoTime()>=transcenSignalUntil&&transcenDialogue>0){
            while(transcenDialogue-->0)mc.gui.getChat().addMessage(Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD).append(Component.literal(": You are interesting.").withStyle(style->style.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false))));
            transcenDialogue=0;
        }
    }
    @SubscribeEvent public static void transcenSky(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        var state=TRANSCEN_FORMS.values().stream().filter(form->form.phase()==3&&form.world().equals(mc.level.dimension().location())).findFirst().orElse(null);if(state==null)return;
        int color=TRANSCEN_SKY[(int)(Math.max(0,mc.level.getGameTime()-state.since())/40%5)];
        RenderSystem.clearColor((color>>16&255)/255F,(color>>8&255)/255F,(color&255)/255F,1);
        RenderSystem.clear(16384,Minecraft.ON_OSX);
    }
    /** Called at the protected final GUI tail, including when GUI is hidden. */
    public static void transcenFrame(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||System.nanoTime()>=transcenSignalUntil)return;
        RenderSystem.backupProjectionMatrix();var model=RenderSystem.getModelViewStack();model.pushPose();var color=RenderSystem.getShaderColor().clone();
        try{
            int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,w,h,0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);model.setIdentity();model.translate(0,0,-11000);RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            var graphics=new GuiGraphics(mc,mc.renderBuffers().bufferSource());int frame=(int)(System.nanoTime()/60_000_000L%5);
            graphics.blit(TRANSCEN_SIGNAL,0,0,w,h,0,frame*361,640,361,640,1805);graphics.flush();
        }finally{RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();}
    }
}
