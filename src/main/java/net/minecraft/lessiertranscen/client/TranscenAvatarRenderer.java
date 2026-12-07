package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.TranscenDefense;
import net.minecraft.lessiertranscen.nativecore.TranscenTopology;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Zombie;

public final class TranscenAvatarRenderer extends HumanoidMobRenderer<Zombie, TranscenAvatarModel> {
    public static volatile TranscenAvatarRenderer INSTANCE;
    private static final ResourceLocation TEXTURE = new ResourceLocation(TranscenMod.MODID, "textures/entity/transcenzombie_avatar.png");

    public TranscenAvatarRenderer(EntityRendererProvider.Context context) {
        super(context, new TranscenAvatarModel(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5F);
        INSTANCE = this;
    }

    @Override
    protected final boolean isBodyVisible(Zombie entity) {
        return true;
    }

    @Override
    protected final float getWhiteOverlayProgress(Zombie entity, float partialTick) {
        return TranscenTopology.transcenProtected(entity) ? 0.0F : super.getWhiteOverlayProgress(entity, partialTick);
    }

    @Override
    protected final void setupRotations(Zombie entity, PoseStack pose, float ageInTicks, float bodyYRot, float partialTick) {
        if (TranscenTopology.transcenProtected(entity)) {
            TranscenClientDefense.sanitizeBeforeDraw(entity);
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYRot));
            return;
        }
        super.setupRotations(entity, pose, ageInTicks, bodyYRot, partialTick);
    }

    @Override
    public final void render(Zombie entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        if (TranscenTopology.transcenProtected(entity)) {
            // Pure-whitelist direct draw: never enters LivingEntityRenderer.render or RenderLivingEvent!
            TranscenDirectRenderer.renderViaDispatcher(entity, partialTick, pose, buffers);
            return;
        }
        TranscenClientDefense.sanitizeBeforeDraw(entity);
        TranscenDefense.transcenRendered(entity);
        super.render(entity, yaw, partialTick, pose, buffers, LightTexture.FULL_BRIGHT);
        TranscenClientDefense.sanitizeBeforeDraw(entity);
    }

    @Override
    protected final int getBlockLightLevel(Zombie entity, net.minecraft.core.BlockPos pos) {
        return 15;
    }

    @Override
    protected final int getSkyLightLevel(Zombie entity, net.minecraft.core.BlockPos pos) {
        return 15;
    }

    @Override
    public final ResourceLocation getTextureLocation(Zombie e) {
        return TEXTURE;
    }
}
