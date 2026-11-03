package com.example.lessiertranscen.client;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.entity.TranscenBossRegistry;
import com.example.lessiertranscen.entity.TranscenZeroBars;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
/** Vanilla bar texture/layout, drawn after the GUI without a cancellable Forge overlay event. */
public final class TranscenBossGuard {
    private static final ResourceLocation TRANSCEN_TEXTURE=new ResourceLocation("minecraft","textures/gui/bars.png");
    private TranscenBossGuard(){}
    public static int transcenOffset(int original){var mc=Minecraft.getInstance();return mc.level==null?original:original+19*(TranscenBossRegistry.transcenBars(mc.level).size()+TranscenZeroBars.transcenBars(mc.level).size());}
    public static void transcenFrame(){transcenDraw();TranscenManifestVisual.transcenFrame();}
    private static void transcenDraw(){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null){TranscenBossRegistry.transcenClear();TranscenZeroBars.transcenClear();return;}
        var bars=TranscenBossRegistry.transcenBars(mc.level);var empty=TranscenZeroBars.transcenBars(mc.level);if(bars.isEmpty()&&empty.isEmpty())return;
        var overlay=mc.gui.getBossOverlay();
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
                    graphics.blit(TranscenManifestVisual.TRANSCEN_BARS,x,y,0,0,182,5);graphics.flush();
                    int color=TranscenManifestVisual.transcenColor(bar.owner());RenderSystem.setShaderColor((color>>16&255)/255F,(color>>8&255)/255F,(color&255)/255F,1);
                    int width=(int)(182*progress);if(width>0)graphics.blit(TranscenManifestVisual.TRANSCEN_BARS,x,y,0,5,width,5);graphics.flush();RenderSystem.setShaderColor(1,1,1,1);
                }else{graphics.blit(TRANSCEN_TEXTURE,x,y,0,20,182,5);int width=(int)(183*progress);if(width>0)graphics.blit(TRANSCEN_TEXTURE,x,y,0,25,width,5);}
                var name=form?TranscenMod.manifestationName():TranscenMod.avatarName();graphics.drawString(mc.font,name,graphics.guiWidth()/2-mc.font.width(name)/2,y-9,0xFFFFFF);
                y+=19;
            }
            for(var view:empty){
                var bar=view.bar();graphics.blit(TRANSCEN_TEXTURE,x,y,0,bar.color().ordinal()*10,182,5);
                if(bar.overlay()!=net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS)graphics.blit(TRANSCEN_TEXTURE,x,y,0,80+(bar.overlay().ordinal()-1)*10,182,5);
                var name=bar.name();graphics.drawString(mc.font,name,graphics.guiWidth()/2-mc.font.width(name)/2,y-9,0xFFFFFF);
                y+=19;
            }
            graphics.flush();
            for(var view:empty)TranscenZeroBars.transcenDrawn(view.bar().id());
        }finally{
            RenderSystem.setShaderColor(previousColor[0],previousColor[1],previousColor[2],previousColor[3]);
            RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();
        }
    }
}
