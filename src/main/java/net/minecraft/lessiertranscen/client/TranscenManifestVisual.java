package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.TranscenAllReturn;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class TranscenManifestVisual {
    private record TranscenView(ResourceLocation world,int phase,long since,long clock){}
    private static final Map<UUID,TranscenView> TRANSCEN_FORMS=new HashMap<>();
    private static final ResourceLocation TRANSCEN_SIGNAL=new ResourceLocation(TranscenMod.MODID,"textures/gui/signal_loss.png");
    public static final ResourceLocation TRANSCEN_BARS=new ResourceLocation(TranscenMod.MODID,"textures/gui/manifestation_bars.png");
    private static final int[] TRANSCEN_COLORS={0xFF0000,0xFFFF00,0x00FF00,0x0000FF,0x800080};
    private static final int[] TRANSCEN_SKY={0xFF0000,0xFFFF00,0x800080,0x00FF00,0x00FFFF};
    private static long transcenSignalUntil;
    private static int transcenDialogue;
    private static final Set<UUID> TRANSCEN_SPOKEN=new HashSet<>();
    public static final void transcenAccept(TranscenPackets.TranscenForm packet){TranscenAwakeningClient.transcenLegacy(packet);}
    static final void transcenSignal(){transcenSignalUntil=Math.max(transcenSignalUntil,System.nanoTime()+1_000_000_000L);}
    static final void transcenSpeak(){Minecraft.getInstance().gui.getChat().addMessage(Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD).append(Component.literal(": You are interesting.").withStyle(style->style.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false))));}
    public static final void transcenApply(TranscenPackets.TranscenForm packet){
        if(packet.phase()==-1){TranscenAwakeningClient.transcenLegacy(packet);return;}
        var old=TRANSCEN_FORMS.get(packet.owner());
        if(packet.phase()==0){TRANSCEN_FORMS.remove(packet.owner());TRANSCEN_SPOKEN.remove(packet.owner());return;}
        long clock=old!=null&&old.phase()==packet.phase()&&old.since()==packet.since()?old.clock():System.nanoTime();
        TRANSCEN_FORMS.put(packet.owner(),new TranscenView(packet.world(),packet.phase(),packet.since(),clock));

        var mc=Minecraft.getInstance();if(mc.level==null||!mc.level.dimension().location().equals(packet.world()))return;


    }
    public static final boolean transcenPresent(){var mc=Minecraft.getInstance();return mc.level!=null&&mc.player!=null&&TRANSCEN_FORMS.values().stream().anyMatch(form->form.phase()==3&&form.world().equals(mc.level.dimension().location()));}
    public static final boolean transcenForm(UUID owner){var state=TRANSCEN_FORMS.get(owner);return state!=null&&state.phase()==3;}
    private static final long transcenAge(UUID owner){var state=TRANSCEN_FORMS.get(owner);return state==null?0:Math.max(0,System.nanoTime()-state.clock());}
    static final int transcenColor(UUID owner){return TRANSCEN_COLORS[(int)(transcenAge(owner)/400_000_000L%5)];}
    public static final void transcenClear(){TranscenAllReturn.transcenManual(true,false);TranscenAwakeningClient.transcenClear();TranscenManifestMusic.transcenStop();TRANSCEN_FORMS.clear();TRANSCEN_SPOKEN.clear();transcenSignalUntil=0;transcenDialogue=0;TranscenAllReturn.transcenSet(true,false);}
    @SubscribeEvent public static final void transcenWorldUnload(net.minecraftforge.event.level.LevelEvent.Unload event){
        if(event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel world){TRANSCEN_FORMS.values().removeIf(form->form.world().equals(world.dimension().location()));transcenSignalUntil=0;transcenDialogue=0;TranscenManifestMusic.transcenStop();}
    }
    @SubscribeEvent public static final void transcenLogout(ClientPlayerNetworkEvent.LoggingOut event){transcenClear();TranscenClientClosure.transcenClear();}
    @SubscribeEvent public static final void transcenTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        transcenTickDirect();
    }
    public static final void transcenTickDirect(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null){transcenClear();return;}
        TranscenManifestMusic.transcenTick();
        if(System.nanoTime()>=transcenSignalUntil&&transcenDialogue>0){
            while(transcenDialogue-->0)mc.gui.getChat().addMessage(Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD).append(Component.literal(": You are interesting.").withStyle(style->style.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false))));
            transcenDialogue=0;
        }
    }
    @SubscribeEvent public static final void transcenSky(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY)return;transcenSkyDirect();
    }
    public static final void transcenSkyDirect(){
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        var state=TRANSCEN_FORMS.values().stream().filter(form->form.phase()==3&&form.world().equals(mc.level.dimension().location())).findFirst().orElse(null);if(state==null)return;
        int color=TRANSCEN_SKY[(int)(Math.max(0,System.nanoTime()-state.clock())/2_000_000_000L%5)];
        // A far-plane background draw never clears the framebuffer or alters world lighting.
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);int depthFunction=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        var previousColor=RenderSystem.getShaderColor().clone();var previousShader=RenderSystem.getShader();
        RenderSystem.backupProjectionMatrix();var model=RenderSystem.getModelViewStack();model.pushPose();
        try{
            RenderSystem.setProjectionMatrix(new Matrix4f(),VertexSorting.ORTHOGRAPHIC_Z);model.setIdentity();RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(false);RenderSystem.disableBlend();RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.setShaderColor(1,1,1,1);
            var buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            int r=color>>16&255,g=color>>8&255,b=color&255;
            buffer.vertex(-1,-1,1).color(r,g,b,255).endVertex();buffer.vertex(1,-1,1).color(r,g,b,255).endVertex();
            buffer.vertex(1,1,1).color(r,g,b,255).endVertex();buffer.vertex(-1,1,1).color(r,g,b,255).endVertex();
            BufferUploader.drawWithShader(buffer.end());
        }finally{
            RenderSystem.setShaderColor(previousColor[0],previousColor[1],previousColor[2],previousColor[3]);RenderSystem.setShader(()->previousShader);
            RenderSystem.depthMask(depthWrite);RenderSystem.depthFunc(depthFunction);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();
        }
    }
    static final void transcenBar(GuiGraphics graphics,int x,int y,int width,int color){
        graphics.flush();RenderSystem.disableDepthTest();TranscenBossGuard.transcenBlit(TRANSCEN_BARS,x,y,0,0,182,5,256,256);if(width<=0)return;
        width=Math.min(182,width);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.setShaderTexture(0,TRANSCEN_BARS);RenderSystem.setShaderColor(1,1,1,1);
        var buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        int r=color>>16&255,g=color>>8&255,b=color&255;float u=width/256F,v0=5/256F,v1=10/256F;
        buffer.vertex(x,y+5,0).uv(0,v1).color(r,g,b,255).endVertex();buffer.vertex(x+width,y+5,0).uv(u,v1).color(r,g,b,255).endVertex();
        buffer.vertex(x+width,y,0).uv(u,v0).color(r,g,b,255).endVertex();buffer.vertex(x,y,0).uv(0,v0).color(r,g,b,255).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }
    /** Called at the protected final GUI tail, including when GUI is hidden. */
    public static final void transcenFrame(){
        TranscenAwakeningClient.transcenFrame();
        TranscenManifestMusic.transcenTick();
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||System.nanoTime()>=transcenSignalUntil)return;
        RenderSystem.backupProjectionMatrix();var model=RenderSystem.getModelViewStack();model.pushPose();var color=RenderSystem.getShaderColor().clone();
        try{
            int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,w,h,0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);model.setIdentity();model.translate(0,0,-11000);RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            int frame=(int)(System.nanoTime()/60_000_000L%5);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);RenderSystem.setShaderTexture(0,TRANSCEN_SIGNAL);RenderSystem.setShaderColor(1,1,1,1);
            float v0=(frame*361)/1805F,v1=((frame+1)*361)/1805F;
            var buf=Tesselator.getInstance().getBuilder();buf.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            buf.vertex(0,h,0).uv(0,v1).endVertex();buf.vertex(w,h,0).uv(1,v1).endVertex();buf.vertex(w,0,0).uv(1,v0).endVertex();buf.vertex(0,0,0).uv(0,v0).endVertex();
            BufferUploader.drawWithShader(buf.end());
        }finally{RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();}
    }
}
