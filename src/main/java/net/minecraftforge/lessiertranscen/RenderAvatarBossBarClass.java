package net.minecraftforge.lessiertranscen;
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
public final class RenderAvatarBossBarClass
{
    private static final ResourceLocation TRANSCEN_TEXTURE=new ResourceLocation("minecraft","textures/gui/bars.png");
    private RenderAvatarBossBarClass()
    {}
    static final int transcenOffset(int original)
    {Minecraft minecraft=Minecraft.getInstance();return minecraft.level==null?original:original+19*(AvatarBossRegestryClass.transcenBars(minecraft.level).size()+AvatarAbsoluteDamageClass.transcenBars(minecraft.level).size());}
    static final void transcenFrame()
    {
        Minecraft transcenMinecraft=Minecraft.getInstance();
        net.minecraftforge.lessiertranscen.EventDivinePossesionLaggingLauncherClass.clientLevelAbsent=transcenMinecraft.level==null;
        net.minecraftforge.lessiertranscen.EventDivinePossesionLaggingLauncherClass.transcenPaused=transcenMinecraft.level==null||transcenMinecraft.isPaused();
        net.minecraft.world.entity.monster.Zombie transcenPrevious=net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.TRANSCEN_CLIENT.get();
        if(transcenPrevious!=null&&transcenPrevious.level()!=transcenMinecraft.level)
        {
            EventDivinePossessionEffectsClass.transcenClear();AvatarBossRegestryClass.transcenClear();AvatarAbsoluteDamageClass.transcenClear();AvatarAbsoluteDamageClass.transcenClearClientSeverance();
            net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.transcenRelease(transcenPrevious);
        }
        if(transcenMinecraft.level==null)EventDivinePossessionEffectsClass.transcenClear();
        if(net.minecraftforge.lessiertranscen.AvatarDefense1.isDebugEnabled()
                && net.minecraftforge.lessiertranscen.AvatarDefense1.transcenDue("client-frame",1_000_000_000L))
        {
            net.minecraft.world.entity.monster.Zombie avatar=net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass.TRANSCEN_CLIENT.get();
            if(avatar!=null)net.minecraftforge.lessiertranscen.AvatarDefense1.transcenObserve(avatar,"CLIENT_FRAME");
        }
        AvatarKillSelfAutoClass.transcenFrame();transcenDraw();EventDivinePossessionEffectsClass.transcenFrame();
    }
    private static final void transcenDraw()
    {
        Minecraft minecraft=Minecraft.getInstance();
        if(minecraft.level==null||minecraft.player==null)
        {AvatarBossRegestryClass.transcenClear();AvatarAbsoluteDamageClass.transcenClear();AvatarAbsoluteDamageClass.transcenClearClientSeverance();return;}
        net.minecraft.client.gui.components.BossHealthOverlay overlay=minecraft.gui.getBossOverlay();
        AvatarAbsoluteDamageClass.transcenAuditOverlay(overlay,overlay.events);
        List<AvatarBossRegestryClass.TranscenBar> bars=AvatarBossRegestryClass.transcenBars(minecraft.level);List<AvatarAbsoluteDamageClass.TranscenEmpty> empty=AvatarAbsoluteDamageClass.transcenBars(minecraft.level);if(bars.isEmpty()&&empty.isEmpty())return;
        Set<UUID> stripIds=new TranscenOwnSet<>();
        for(AvatarBossRegestryClass.TranscenBar bar:bars)stripIds.add(bar.id());
        for(AvatarAbsoluteDamageClass.TranscenEmpty view:empty)stripIds.add(view.bar().id());
        ClientDefenseAvatar.replaceBossOverlayEventsFiltering(overlay,stripIds);
        if(minecraft.options.hideGui)return;
        RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.vertex.PoseStack model=RenderSystem.getModelViewStack();model.pushPose();
        float[] previousColor=RenderSystem.getShaderColor().clone();
        try
        {
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,minecraft.getWindow().getGuiScaledWidth(),minecraft.getWindow().getGuiScaledHeight(),0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);
            model.setIdentity();model.translate(0,0,-11000);RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            GuiGraphics graphics=new GuiGraphics(minecraft,minecraft.renderBuffers().bufferSource());
            int y=12,x=graphics.guiWidth()/2-91;
            for(AvatarBossRegestryClass.TranscenBar bar:bars)
            {
                float progress=net.minecraft.util.Mth.clamp(AvatarBossRegestryClass.transcenHealth(bar)/300F,0,1);
                boolean form=EventDivinePossessionEffectsClass.transcenForm(bar.owner());
                if(form)
                {
                    EventDivinePossessionEffectsClass.transcenBar(graphics,x,y,(int)(182*progress),EventDivinePossessionEffectsClass.transcenColor(bar.owner()));
                }else
                {transcenBlit(TRANSCEN_TEXTURE,x,y,0,20,182,5,256,256);int width=(int)(183*progress);if(width>0)transcenBlit(TRANSCEN_TEXTURE,x,y,0,25,width,5,256,256);}
                Component name=form?TranscenMod.manifestationName():TranscenMod.avatarName();transcenText(minecraft,graphics,name,graphics.guiWidth()/2-transcenTextWidth(minecraft.font,name)/2,y-9);
                y+=19;
            }
            for(AvatarAbsoluteDamageClass.TranscenEmpty view:empty)
            {
                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar bar=view.bar();transcenBlit(TRANSCEN_TEXTURE,x,y,0,bar.color().ordinal()*10,182,5,256,256);
                if(bar.overlay()!=net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS)transcenBlit(TRANSCEN_TEXTURE,x,y,0,80+(bar.overlay().ordinal()-1)*10,182,5,256,256);
                Component name=bar.name();transcenText(minecraft,graphics,name,graphics.guiWidth()/2-transcenTextWidth(minecraft.font,name)/2,y-9);
                y+=19;
            }
            graphics.flush();
            for(AvatarAbsoluteDamageClass.TranscenEmpty view:empty)AvatarAbsoluteDamageClass.transcenDrawn(view.bar().id());
        }finally
        {
            RenderSystem.setShaderColor(previousColor[0],previousColor[1],previousColor[2],previousColor[3]);
            RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();
        }
    }
    private static final int transcenTextWidth(Font font,Component text)
    {
        if(font==null||text==null)return 0;
        try
        {
            net.minecraft.util.FormattedCharSequence seq=text.getVisualOrderText();
            return seq==null?0:font.width(seq);
        }catch(Throwable ignored)
        {
            return 0;
        }
    }
    private static final void transcenText(Minecraft minecraft,GuiGraphics graphics,Component text,int x,int y)
    {
        if(text==null||minecraft==null||minecraft.font==null||graphics==null)return;
        try
        {
            net.minecraft.util.FormattedCharSequence seq=text.getVisualOrderText();
            if(seq==null)return;
            minecraft.font.drawInBatch(seq,(float)x,(float)y,0xFFFFFF,true,graphics.pose().last().pose(),graphics.bufferSource(),Font.DisplayMode.NORMAL,0,0xF000F0);
        }catch(Throwable ignored)
        {}
    }
    static final void transcenBlit(ResourceLocation texture,int x,int y,int u,int v,int width,int height,int texW,int texH)
    {
        RenderSystem.setShader(new java.util.function.Supplier<net.minecraft.client.renderer.ShaderInstance>()
        {
            @Override
            public final net.minecraft.client.renderer.ShaderInstance get()
            {
                return GameRenderer.getPositionTexShader();
            }
        });
        RenderSystem.setShaderTexture(0,texture);
        RenderSystem.setShaderColor(1,1,1,1);
        float texU0=u/(float)texW,texU1=(u+width)/(float)texW,texV0=v/(float)texH,texV1=(v+height)/(float)texH;
        com.mojang.blaze3d.vertex.BufferBuilder buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(x,y+height,0).uv(texU0,texV1).endVertex();
        buffer.vertex(x+width,y+height,0).uv(texU1,texV1).endVertex();
        buffer.vertex(x+width,y,0).uv(texU1,texV0).endVertex();
        buffer.vertex(x,y,0).uv(texU0,texV0).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }
}
