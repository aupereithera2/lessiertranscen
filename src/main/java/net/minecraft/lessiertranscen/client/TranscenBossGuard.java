package net.minecraft.lessiertranscen.client;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.TranscenBossRegistry;
import net.minecraft.lessiertranscen.entity.TranscenZeroBars;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
/** Vanilla bar texture/layout, drawn after the GUI without a cancellable Forge overlay event. */
public final class TranscenBossGuard {
    private static final ResourceLocation TRANSCEN_TEXTURE=new ResourceLocation("minecraft","textures/gui/bars.png");
    private TranscenBossGuard(){}
    public static final int transcenOffset(int original){var mc=Minecraft.getInstance();return mc.level==null?original:original+19*(TranscenBossRegistry.transcenBars(mc.level).size()+TranscenZeroBars.transcenBars(mc.level).size());}
    public static final void transcenFrame(){
        var transcenMinecraft=Minecraft.getInstance();
        net.minecraft.lessiertranscen.nativecore.TranscenLagWatch.transcenPaused=transcenMinecraft.level==null||transcenMinecraft.isPaused();
        var transcenPrevious=net.minecraft.lessiertranscen.entity.TranscenPresence.TRANSCEN_CLIENT.get();
        if(transcenPrevious!=null&&transcenPrevious.level()!=transcenMinecraft.level){
            TranscenManifestVisual.transcenClear();TranscenBossRegistry.transcenClear();TranscenZeroBars.transcenClear();
            net.minecraft.lessiertranscen.entity.TranscenPresence.transcenRelease(transcenPrevious);
        }
        if(transcenMinecraft.level==null)TranscenManifestVisual.transcenClear();
        if(net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDue("client-frame",1_000_000_000L)){
            var avatar=net.minecraft.lessiertranscen.entity.TranscenPresence.TRANSCEN_CLIENT.get();
            if(avatar!=null)net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenObserve(avatar,"CLIENT_FRAME");
        }
        TranscenEggInput.transcenFrame();transcenDraw();TranscenManifestVisual.transcenFrame();
    }
    private static final void transcenDraw(){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null){TranscenBossRegistry.transcenClear();TranscenZeroBars.transcenClear();return;}
        var overlay=mc.gui.getBossOverlay();
        TranscenZeroBars.transcenAuditOverlay(overlay.events);
        var bars=TranscenBossRegistry.transcenBars(mc.level);var empty=TranscenZeroBars.transcenBars(mc.level);if(bars.isEmpty()&&empty.isEmpty())return;
        for(var bar:bars)try{overlay.events.remove(bar.id());}catch(UnsupportedOperationException ignored){}
        for(var view:empty)try{overlay.events.remove(view.bar().id());}catch(UnsupportedOperationException ignored){}
        if(mc.options.hideGui)return;
        RenderSystem.backupProjectionMatrix();
        var model=RenderSystem.getModelViewStack();model.pushPose();
        var previousColor=RenderSystem.getShaderColor().clone();
        try{
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight(),0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);
            model.setIdentity();model.translate(0,0,-11000);RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            var graphics=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
            int y=12,x=graphics.guiWidth()/2-91;
            for(var bar:bars){
                float progress=net.minecraft.util.Mth.clamp(TranscenBossRegistry.transcenHealth(bar)/300F,0,1);
                boolean form=TranscenManifestVisual.transcenForm(bar.owner());
                if(form){
                    TranscenManifestVisual.transcenBar(graphics,x,y,(int)(182*progress),TranscenManifestVisual.transcenColor(bar.owner()));
                }else{transcenBlit(TRANSCEN_TEXTURE,x,y,0,20,182,5,256,256);int width=(int)(183*progress);if(width>0)transcenBlit(TRANSCEN_TEXTURE,x,y,0,25,width,5,256,256);}
                var name=form?TranscenMod.manifestationName():TranscenMod.avatarName();transcenText(mc,graphics,name,graphics.guiWidth()/2-mc.font.width(name)/2,y-9);
                y+=19;
            }
            for(var view:empty){
                var bar=view.bar();transcenBlit(TRANSCEN_TEXTURE,x,y,0,bar.color().ordinal()*10,182,5,256,256);
                if(bar.overlay()!=net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS)transcenBlit(TRANSCEN_TEXTURE,x,y,0,80+(bar.overlay().ordinal()-1)*10,182,5,256,256);
                var name=bar.name();transcenText(mc,graphics,name,graphics.guiWidth()/2-mc.font.width(name)/2,y-9);
                y+=19;
            }
            graphics.flush();
            for(var view:empty)TranscenZeroBars.transcenDrawn(view.bar().id());
        }finally{
            RenderSystem.setShaderColor(previousColor[0],previousColor[1],previousColor[2],previousColor[3]);
            RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();
        }
    }
    private static final void transcenText(Minecraft mc,GuiGraphics graphics,Component text,int x,int y){
        if(text==null)return;
        mc.font.drawInBatch(text,(float)x,(float)y,0xFFFFFF,true,graphics.pose().last().pose(),graphics.bufferSource(),Font.DisplayMode.NORMAL,0,0xF000F0);
    }
    static final void transcenBlit(ResourceLocation texture,int x,int y,int u,int v,int width,int height,int texW,int texH){
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0,texture);
        RenderSystem.setShaderColor(1,1,1,1);
        float u0=u/(float)texW,u1=(u+width)/(float)texW,v0=v/(float)texH,v1=(v+height)/(float)texH;
        var buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(x,y+height,0).uv(u0,v1).endVertex();
        buffer.vertex(x+width,y+height,0).uv(u1,v1).endVertex();
        buffer.vertex(x+width,y,0).uv(u1,v0).endVertex();
        buffer.vertex(x,y,0).uv(u0,v0).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }
}
