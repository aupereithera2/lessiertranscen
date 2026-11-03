package com.example.lessiertranscen.client;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.world.entity.LightningBolt;
/** Reuse vanilla bolt geometry; replace only vertex tint with the original body's pure red. */
public final class TranscenLightningRenderer extends LightningBoltRenderer {
    public TranscenLightningRenderer(EntityRendererProvider.Context context){super(context);}
    public void render(LightningBolt bolt,float yaw,float partialTick,PoseStack pose,MultiBufferSource buffers,int light){
        super.render(bolt,yaw,partialTick,pose,type->new TranscenRed(buffers.getBuffer(type)),light);
    }
    private record TranscenRed(VertexConsumer delegate) implements VertexConsumer {
        public VertexConsumer vertex(double x,double y,double z){delegate.vertex(x,y,z);return this;}
        public VertexConsumer color(int red,int green,int blue,int alpha){delegate.color(255,0,0,alpha);return this;}
        public VertexConsumer uv(float u,float v){delegate.uv(u,v);return this;}
        public VertexConsumer overlayCoords(int u,int v){delegate.overlayCoords(u,v);return this;}
        public VertexConsumer uv2(int u,int v){delegate.uv2(u,v);return this;}
        public VertexConsumer normal(float x,float y,float z){delegate.normal(x,y,z);return this;}
        public void endVertex(){delegate.endVertex();}
        public void defaultColor(int red,int green,int blue,int alpha){delegate.defaultColor(255,0,0,alpha);}
        public void unsetDefaultColor(){delegate.unsetDefaultColor();}
    }
}
