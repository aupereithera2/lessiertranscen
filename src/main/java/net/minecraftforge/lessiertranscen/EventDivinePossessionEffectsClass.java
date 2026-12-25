package net.minecraftforge.lessiertranscen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID,value=Dist.CLIENT)
public final class EventDivinePossessionEffectsClass
{
    private EventDivinePossessionEffectsClass()
    {}

    // ===== merged from EventDivinePossessionEffectsClass =====
    private static TranscenLoop transcenLoop;
    private static long transcenNextCheck,transcenStarted;
    private static final void transcenTick()
    {
        Minecraft minecraft=Minecraft.getInstance();long now=System.nanoTime();if(now<transcenNextCheck)return;transcenNextCheck=now+50_000_000L;
        if(!EventDivinePossessionEffectsClass.transcenPresent())
        {transcenStop();return;}
        if(minecraft.options.getSoundSourceVolume(SoundSource.MASTER)<=0||minecraft.options.getSoundSourceVolume(SoundSource.HOSTILE)<=0)
        {transcenStop();return;}
        if(transcenLoop!=null&&!minecraft.getSoundManager().isActive(transcenLoop)&&now-transcenStarted>2_000_000_000L)transcenStop();
        if(transcenLoop==null||transcenLoop.isStopped())
        {
            minecraft.getMusicManager().stopPlaying();transcenLoop=new TranscenLoop();transcenStarted=now;minecraft.getSoundManager().play(transcenLoop);
        }
    }
    private static final void transcenStop()
    {
        transcenNextCheck=0;
        if(transcenLoop!=null)
        {Minecraft.getInstance().getSoundManager().stop(transcenLoop);transcenLoop=null;}
    }
    private static final class TranscenLoop extends AbstractTickableSoundInstance
    {
        private TranscenLoop()
        {
            super(TranscenMod.TRANSCEN_MANIFEST_MUSIC.get(),SoundSource.HOSTILE,RandomSource.create());
            looping=true;delay=0;volume=1F;pitch=1F;relative=true;attenuation=SoundInstance.Attenuation.NONE;
        }
        public final void tick()
        {if(!EventDivinePossessionEffectsClass.transcenPresent())stop();}
    }

    // ===== merged from EventDivinePossessionEffectsClass =====
    private record TranscenView(ResourceLocation world,int phase,long since,long clock)
    {}
    private static final Map<UUID,TranscenView> TRANSCEN_FORMS=new TranscenOwnMap<>();
    private static final ResourceLocation TRANSCEN_SIGNAL=new ResourceLocation(TranscenMod.MODID,"textures/gui/signal_loss.png");
    public static final ResourceLocation TRANSCEN_BARS=new ResourceLocation(TranscenMod.MODID,"textures/gui/manifestation_bars.png");
    private static final int[] TRANSCEN_COLORS={0xFF0000,0xFFFF00,0x00FF00,0x0000FF,0x800080};
    private static final int[] TRANSCEN_SKY={0xFF0000,0xFFFF00,0x800080,0x00FF00,0x00FFFF};
    private static long transcenSignalUntil;
    private static int transcenDialogue;
    private static final Set<UUID> TRANSCEN_SPOKEN=new TranscenOwnSet<>();
    static final void transcenAccept(NetworkPackets.TranscenForm packet)
    {EventDivinePossessionEffectsClass.transcenLegacy(packet);}
    private static final void transcenSignal()
    {transcenSignalUntil=Math.max(transcenSignalUntil,System.nanoTime()+4_000_000_000L);}
    private static final void transcenSpeak()
    {Minecraft.getInstance().gui.getChat().addMessage(Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD).append(Component.literal(": You are interesting.").setStyle(net.minecraft.network.chat.Style.EMPTY.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false))));}
    private static final void transcenApply(NetworkPackets.TranscenForm packet)
    {
        if(packet.phase()==-1)
        {EventDivinePossessionEffectsClass.transcenLegacy(packet);return;}
        TranscenView old=TRANSCEN_FORMS.get(packet.owner());
        if(packet.phase()==0)
        {TRANSCEN_FORMS.remove(packet.owner());TRANSCEN_SPOKEN.remove(packet.owner());return;}
        long clock=old!=null&&old.phase()==packet.phase()&&old.since()==packet.since()?old.clock():System.nanoTime();
        TRANSCEN_FORMS.put(packet.owner(),new TranscenView(packet.world(),packet.phase(),packet.since(),clock));

        Minecraft minecraft=Minecraft.getInstance();if(minecraft.level==null||!minecraft.level.dimension().location().equals(packet.world()))return;


    }
    static final boolean transcenPresent()
    {
        Minecraft minecraft=Minecraft.getInstance();
        if(minecraft.level==null||minecraft.player==null)return false;
        ResourceLocation dimension=minecraft.level.dimension().location();
        for(TranscenView form:TRANSCEN_FORMS.values())
        {
            if(form.phase()==3&&form.world().equals(dimension))return true;
        }
        return false;
    }
    static final boolean transcenForm(UUID owner)
    {TranscenView state=TRANSCEN_FORMS.get(owner);return state!=null&&state.phase()==3;}
    static final boolean transcenFormActive(UUID owner)
    {
        TranscenView state=TRANSCEN_FORMS.get(owner);
        if(state!=null&&state.phase()>=1)return true;
        TranscenScene scene=TRANSCEN_SCENES.get(owner);
        return scene!=null&&scene.phase>=1;
    }
    static final boolean transcenHideClouds()
    {
        Minecraft minecraft=Minecraft.getInstance();
        if(minecraft.level==null)return false;
        ResourceLocation dimension=minecraft.level.dimension().location();
        for(TranscenView form:TRANSCEN_FORMS.values())
        {
            if(form.phase()>=1&&form.world().equals(dimension))return true;
        }
        for(TranscenScene scene:TRANSCEN_SCENES.values())
        {
            if(scene.phase>=1&&scene.world.equals(dimension))return true;
        }
        return false;
    }
    private static final long transcenAge(UUID owner)
    {TranscenView state=TRANSCEN_FORMS.get(owner);return state==null?0:Math.max(0,System.nanoTime()-state.clock());}
    static final int transcenColor(UUID owner)
    {return TRANSCEN_COLORS[(int)(transcenAge(owner)/400_000_000L%5)];}
    static final void transcenClear() {
        EventDivinePossessionEffectsClass.transcenAwakeningClear();
        EventDivinePossessionEffectsClass.transcenStop();
        TRANSCEN_FORMS.clear();
        TRANSCEN_SPOKEN.clear();
        transcenSignalUntil = 0;
        transcenDialogue = 0;
    }
    @SubscribeEvent public static final void transcenWorldUnload(net.minecraftforge.event.level.LevelEvent.Unload event)
    {
        if(event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel)
        {
            net.minecraft.client.multiplayer.ClientLevel world=(net.minecraft.client.multiplayer.ClientLevel)event.getLevel();
            ResourceLocation dimension=world.dimension().location();
            Iterator<TranscenView> iterator=TRANSCEN_FORMS.values().iterator();
            while(iterator.hasNext())
            {
                if(iterator.next().world().equals(dimension))iterator.remove();
            }
            transcenSignalUntil=0;transcenDialogue=0;EventDivinePossessionEffectsClass.transcenStop();
        }
    }
    @SubscribeEvent public static final void transcenLogout(ClientPlayerNetworkEvent.LoggingOut event)
    {transcenClear();AvatarAbsoluteKillRenderClass.transcenClear();}
    @SubscribeEvent public static final void transcenTick(TickEvent.ClientTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        transcenTickDirect();
    }
    static final void transcenTickDirect()
    {
        Minecraft minecraft=Minecraft.getInstance();if(minecraft.level==null||minecraft.player==null)
        {transcenClear();return;}
        EventDivinePossessionEffectsClass.transcenTick();
        if(System.nanoTime()>=transcenSignalUntil&&transcenDialogue>0)
        {
            while(transcenDialogue-- > 0)minecraft.gui.getChat().addMessage(Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD).append(Component.literal(": You are interesting.").setStyle(net.minecraft.network.chat.Style.EMPTY.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false))));
            transcenDialogue=0;
        }
    }
    @SubscribeEvent public static final void transcenSky(RenderLevelStageEvent event)
    {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY)return;transcenSkyDirect();
    }
    static final void transcenSkyDirect()
    {
        Minecraft minecraft=Minecraft.getInstance();if(minecraft.level==null)return;
        ResourceLocation dimension=minecraft.level.dimension().location();
        TranscenView state=null;
        for(TranscenView form:TRANSCEN_FORMS.values())
        {
            if(form.phase()==3&&form.world().equals(dimension))
            {state=form;break;}
        }
        if(state==null)return;
        int color=TRANSCEN_SKY[(int)(Math.max(0,System.nanoTime()-state.clock())/2_000_000_000L%5)];
        // A far-plane background draw never clears the framebuffer or alters world lighting.
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);int depthFunction=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        float[] previousColor=RenderSystem.getShaderColor().clone();final net.minecraft.client.renderer.ShaderInstance previousShader=RenderSystem.getShader();
        RenderSystem.backupProjectionMatrix();com.mojang.blaze3d.vertex.PoseStack model=RenderSystem.getModelViewStack();model.pushPose();
        try
        {
            RenderSystem.setProjectionMatrix(new Matrix4f(),VertexSorting.ORTHOGRAPHIC_Z);model.setIdentity();RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(false);RenderSystem.disableBlend();RenderSystem.disableCull();
            RenderSystem.setShader(new java.util.function.Supplier<net.minecraft.client.renderer.ShaderInstance>()
            {
                @Override
                public final net.minecraft.client.renderer.ShaderInstance get()
                {
                    return GameRenderer.getPositionColorShader();
                }
            });
            RenderSystem.setShaderColor(1,1,1,1);
            com.mojang.blaze3d.vertex.BufferBuilder buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            int red=color>>16&255,green=color>>8&255,blue=color&255;
            buffer.vertex(-1,-1,1).color(red,green,blue,255).endVertex();buffer.vertex(1,-1,1).color(red,green,blue,255).endVertex();
            buffer.vertex(1,1,1).color(red,green,blue,255).endVertex();buffer.vertex(-1,1,1).color(red,green,blue,255).endVertex();
            BufferUploader.drawWithShader(buffer.end());
        }finally
        {
            RenderSystem.setShaderColor(previousColor[0],previousColor[1],previousColor[2],previousColor[3]);
            RenderSystem.setShader(new java.util.function.Supplier<net.minecraft.client.renderer.ShaderInstance>()
            {
                @Override
                public final net.minecraft.client.renderer.ShaderInstance get()
                {
                    return previousShader;
                }
            });
            RenderSystem.depthMask(depthWrite);RenderSystem.depthFunc(depthFunction);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();
        }
    }
    static final void transcenBar(GuiGraphics graphics,int x,int y,int width,int color)
    {
        graphics.flush();RenderSystem.disableDepthTest();RenderAvatarBossBarClass.transcenBlit(TRANSCEN_BARS,x,y,0,0,182,5,256,256);if(width<=0)return;
        width=Math.min(182,width);
        RenderSystem.setShader(new java.util.function.Supplier<net.minecraft.client.renderer.ShaderInstance>()
        {
            @Override
            public final net.minecraft.client.renderer.ShaderInstance get()
            {
                return GameRenderer.getPositionTexColorShader();
            }
        });
        RenderSystem.setShaderTexture(0,TRANSCEN_BARS);RenderSystem.setShaderColor(1,1,1,1);
        com.mojang.blaze3d.vertex.BufferBuilder buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        int red=color>>16&255,green=color>>8&255,blue=color&255;float texU=width/256F,texV0=5/256F,texV1=10/256F;
        buffer.vertex(x,y+5,0).uv(0,texV1).color(red,green,blue,255).endVertex();buffer.vertex(x+width,y+5,0).uv(texU,texV1).color(red,green,blue,255).endVertex();
        buffer.vertex(x+width,y,0).uv(texU,texV0).color(red,green,blue,255).endVertex();buffer.vertex(x,y,0).uv(0,texV0).color(red,green,blue,255).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }
    /** Called at the protected final GUI tail, including when GUI is hidden. */
    static final void transcenFrame()
    {
        EventDivinePossessionEffectsClass.transcenAwakeningFrame();
        EventDivinePossessionEffectsClass.transcenTick();
        Minecraft minecraft=Minecraft.getInstance();if(minecraft.level==null||minecraft.player==null||System.nanoTime()>=transcenSignalUntil)return;
        RenderSystem.backupProjectionMatrix();com.mojang.blaze3d.vertex.PoseStack model=RenderSystem.getModelViewStack();model.pushPose();float[] color=RenderSystem.getShaderColor().clone();
        try
        {
            int screenWidth=minecraft.getWindow().getGuiScaledWidth(),screenHeight=minecraft.getWindow().getGuiScaledHeight();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,screenWidth,screenHeight,0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);model.setIdentity();model.translate(0,0,-11000);RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            int frame=(int)(System.nanoTime()/60_000_000L%5);
            RenderSystem.setShader(new java.util.function.Supplier<net.minecraft.client.renderer.ShaderInstance>()
            {
                @Override
                public final net.minecraft.client.renderer.ShaderInstance get()
                {
                    return GameRenderer.getPositionTexShader();
                }
            });
            RenderSystem.setShaderTexture(0,TRANSCEN_SIGNAL);RenderSystem.setShaderColor(1,1,1,1);
            float texV0=(frame*361)/1805F,texV1=((frame+1)*361)/1805F;
            com.mojang.blaze3d.vertex.BufferBuilder buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            buffer.vertex(0,screenHeight,0).uv(0,texV1).endVertex();buffer.vertex(screenWidth,screenHeight,0).uv(1,texV1).endVertex();buffer.vertex(screenWidth,0,0).uv(1,texV0).endVertex();buffer.vertex(0,0,0).uv(0,texV0).endVertex();
            BufferUploader.drawWithShader(buffer.end());
        }finally
        {RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);RenderSystem.disableBlend();RenderSystem.enableDepthTest();model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();}
    }

    // ===== merged from EventDivinePossessionEffectsClass =====
    private static final Map<UUID,TranscenScene> TRANSCEN_SCENES=new TranscenOwnMap<>();
    private static long transcenEpoch=-1;
    private static final class TranscenScene
    {
        final UUID owner;final net.minecraft.resources.ResourceLocation world;final long token,epoch;long until;
        int phase;boolean ready;final boolean modern;boolean announced;
        TranscenScene(UUID owner,net.minecraft.resources.ResourceLocation world,long token,long epoch,boolean modern)
        {this.owner=owner;this.world=world;this.token=token;this.epoch=epoch;this.modern=modern;}
    }
    static final void transcenAccept(NetworkPackets.TranscenAwakening packet)
    {
        if(packet.epoch()<transcenEpoch)return;
        if(packet.epoch()>transcenEpoch)
        {TRANSCEN_SCENES.clear();transcenEpoch=packet.epoch();}
        if(packet.phase()==0)
        {if(packet.owner().equals(new UUID(0,0)))transcenAwakeningClear();else
        {TranscenScene scene=TRANSCEN_SCENES.get(packet.owner());if(scene!=null)scene.phase=-1;EventDivinePossessionEffectsClass.transcenApply(new NetworkPackets.TranscenForm(packet.owner(),packet.world(),0,0));}transcenSwitch();return;}
        TranscenScene scene=TRANSCEN_SCENES.get(packet.owner());
        if(scene==null||scene.token!=packet.token())
        {scene=new TranscenScene(packet.owner(),packet.world(),packet.token(),packet.epoch(),true);TRANSCEN_SCENES.put(packet.owner(),scene);}
        if(scene.phase<0)return;scene.phase=Math.max(scene.phase,packet.phase());
        if(scene.phase<3||scene.ready)EventDivinePossessionEffectsClass.transcenApply(new NetworkPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
    }
    private static final void transcenLegacy(NetworkPackets.TranscenForm packet)
    {
        if(packet.phase()==-1)
        {if(transcenEpoch>=0)return;if(packet.since()==0)
        {transcenAwakeningClear();return;}packet=new NetworkPackets.TranscenForm(new UUID(0,0),packet.world(),3,packet.since());}
        if(packet.phase()==0)
        {if(transcenEpoch>=0&&TRANSCEN_SCENES.containsKey(packet.owner()))return;TRANSCEN_SCENES.remove(packet.owner());EventDivinePossessionEffectsClass.transcenApply(packet);transcenSwitch();return;}
        if(transcenEpoch>=0)return;
        TranscenScene scene=TRANSCEN_SCENES.get(packet.owner());if(scene==null)
        {scene=new TranscenScene(packet.owner(),packet.world(),packet.since(),-1,false);TRANSCEN_SCENES.put(packet.owner(),scene);}
        scene.phase=Math.max(scene.phase,packet.phase());if(scene.phase<3||scene.ready)EventDivinePossessionEffectsClass.transcenApply(new NetworkPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
    }
    private static final void transcenAwakeningFrame()
    {
        Minecraft minecraft=Minecraft.getInstance();if(minecraft.level==null||minecraft.player==null)return;long now=System.nanoTime();
        for(TranscenScene scene:TRANSCEN_SCENES.values())if(scene.phase>0&&!scene.ready)
        {
            if(scene.until==0)
            {AllReturnClass.transcenSet(true, true);scene.until=now+4_000_000_000L;EventDivinePossessionEffectsClass.transcenSignal();continue;}
            if(now<scene.until)continue;
            if(!scene.announced)
            {EventDivinePossessionEffectsClass.transcenSpeak();scene.announced=true;continue;}
            // The preceding GUI frame has now had a chance to draw the newly inserted chat line.
            scene.ready=true;if(scene.modern)NetworkPackets.transcenAwakeningAck(scene.owner,scene.token,scene.epoch);
            EventDivinePossessionEffectsClass.transcenApply(new NetworkPackets.TranscenForm(scene.owner,scene.world,scene.phase,scene.token));
        }
        transcenSwitch();
    }
    private static final void transcenSwitch()
    {
        boolean active=false;
        for(TranscenScene scene:TRANSCEN_SCENES.values())
        {
            if(scene.phase>=1)
            {active=true;break;}
        }
        if (active) {
            AllReturnClass.transcenSet(true, true);
        }
    }
    private static final void transcenAwakeningClear() {
        TRANSCEN_SCENES.clear();
        if (Minecraft.getInstance().getConnection() == null) {
            transcenEpoch = -1;
        }
    }
}
