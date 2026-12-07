package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.EntityTranscenArrowContractClass;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Vanilla-scale arrow geometry with a red head and purple shaft; no raster recoloring is required. */
public final class RendererEntityTranscenArrowClass extends EntityRenderer<AbstractArrow>
{
    private static final ResourceLocation TRANSCEN_WHITE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    public RendererEntityTranscenArrowClass(EntityRendererProvider.Context context)
    {
        super(context);
    }

    @Override
    protected final int getBlockLightLevel(AbstractArrow entity, net.minecraft.core.BlockPos pos)
    {
        return 15;
    }

    @Override
    protected final int getSkyLightLevel(AbstractArrow entity, net.minecraft.core.BlockPos pos)
    {
        return 15;
    }

    @Override
    public final ResourceLocation getTextureLocation(AbstractArrow entity)
    {
        return TRANSCEN_WHITE;
    }

    @Override
    public final void render(AbstractArrow entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light)
    {
        light = LightTexture.FULL_BRIGHT;
        Vec3 velocity = entity instanceof EntityTranscenArrowContractClass ? ((EntityTranscenArrowContractClass) entity).transcenDirection() : entity.getDeltaMovement();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) -Math.toDegrees(Math.atan2(velocity.z, velocity.x))));
        pose.mulPose(Axis.ZP.rotationDegrees((float) Math.toDegrees(Math.atan2(velocity.y, velocity.horizontalDistance()))));
        pose.scale(.05625F, .05625F, .05625F);
        VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(TRANSCEN_WHITE));
        int purple = 0x8b2462, red = 0xe22b7a;
        float[][] shaft = {{-8, -.4F, -.4F}, {4, -.4F, -.4F}, {4, .4F, -.4F}, {-8, .4F, -.4F}, {-8, -.4F, .4F}, {4, -.4F, .4F}, {4, .4F, .4F}, {-8, .4F, .4F}};
        int[][] faces = {{0, 1, 2, 3}, {4, 7, 6, 5}, {0, 4, 5, 1}, {3, 2, 6, 7}, {0, 3, 7, 4}, {1, 5, 6, 2}};
        for (int[] face : faces) for (int i : face) transcenVertex(out, pose, shaft[i], purple, light);
        float[][] ring = {{4, -1.8F, -1.8F}, {4, 1.8F, -1.8F}, {4, 1.8F, 1.8F}, {4, -1.8F, 1.8F}};
        float[] tip = {9, 0, 0};
        for (int i = 0; i < 4; i++)
        {
            transcenVertex(out, pose, ring[i], red, light);
            transcenVertex(out, pose, ring[(i + 1) % 4], red, light);
            transcenVertex(out, pose, tip, red, light);
            transcenVertex(out, pose, tip, red, light);
        }
        for (int axis = 0; axis < 2; axis++)
        {
            float[][] fin = axis == 0
                    ? new float[][]{{-8, -2, 0}, {-4, -1, 0}, {-4, 1, 0}, {-8, 2, 0}}
                    : new float[][]{{-8, 0, -2}, {-4, 0, -1}, {-4, 0, 1}, {-8, 0, 2}};
            for (float[] point : fin) transcenVertex(out, pose, point, purple, light);
            for (int i = 3; i >= 0; i--) transcenVertex(out, pose, fin[i], purple, light);
        }
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    private static final void transcenVertex(VertexConsumer out, PoseStack pose, float[] point, int rgb, int light)
    {
        out.vertex(pose.last().pose(), point[0], point[1], point[2])
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255)
                .uv(.5F, .5F)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(pose.last().normal(), 0, 1, 0)
                .endVertex();
    }
}
