package com.example.lessiertranscen.client;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.entity.TranscenZombieAvatar;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
public final class TranscenAvatarRenderer extends HumanoidMobRenderer<TranscenZombieAvatar,TranscenAvatarModel> {
    private static final ResourceLocation TEXTURE=new ResourceLocation(TranscenMod.MODID,"textures/entity/transcenzombie_avatar.png");
    public TranscenAvatarRenderer(EntityRendererProvider.Context context){super(context,new TranscenAvatarModel(context.bakeLayer(ModelLayers.ZOMBIE)),.5F);}
    protected boolean isBodyVisible(TranscenZombieAvatar entity){return true;}
    public void render(TranscenZombieAvatar entity,float yaw,float partialTick,com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,int packedLight){super.render(entity,yaw,partialTick,pose,buffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);}
    public ResourceLocation getTextureLocation(TranscenZombieAvatar e){return TEXTURE;}
}
