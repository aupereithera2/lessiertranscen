package net.minecraft.lessiertranscen.client;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.world.entity.LightningBolt;
/** Reuse vanilla bolt geometry; replace only vertex tint with the original body's pure red. */
public final class TranscenLightningRenderer extends LightningBoltRenderer {
    public TranscenLightningRenderer(EntityRendererProvider.Context context){super(context);}
    @Override protected final int getBlockLightLevel(LightningBolt bolt,net.minecraft.core.BlockPos pos){return 15;}
    @Override protected final int getSkyLightLevel(LightningBolt bolt,net.minecraft.core.BlockPos pos){return 15;}
    public final void render(LightningBolt bolt,float yaw,float partialTick,PoseStack pose,MultiBufferSource buffers,int light){
        super.render(bolt,yaw,partialTick,pose,type->new TranscenRed(buffers.getBuffer(type)),net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }
    private record TranscenRed(VertexConsumer delegate) implements VertexConsumer {
        public final VertexConsumer vertex(double x,double y,double z){delegate.vertex(x,y,z);return this;}
        public final VertexConsumer color(int red,int green,int blue,int alpha){delegate.color(255,0,0,alpha);return this;}
        public final VertexConsumer uv(float u,float v){delegate.uv(u,v);return this;}
        public final VertexConsumer overlayCoords(int u,int v){delegate.overlayCoords(u,v);return this;}
        public final VertexConsumer uv2(int u,int v){delegate.uv2(u,v);return this;}
        public final VertexConsumer normal(float x,float y,float z){delegate.normal(x,y,z);return this;}
        public final void endVertex(){delegate.endVertex();}
        public final void defaultColor(int red,int green,int blue,int alpha){delegate.defaultColor(255,0,0,alpha);}
        public final void unsetDefaultColor(){delegate.unsetDefaultColor();}
    }
}
