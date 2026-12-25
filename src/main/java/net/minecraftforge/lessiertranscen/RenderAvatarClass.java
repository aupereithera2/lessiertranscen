package net.minecraftforge.lessiertranscen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;

/**
 * Pure-whitelist direct renderer for protected Avatars.
 *
 * <p>Never invokes {@code LivingEntityRenderer.render}, never posts {@code RenderLivingEvent.Pre/Post},
 * never trusts vanilla {@code hurtTime}/{@code deathTime}/{@code Pose}/{@code invisible} fields,
 * and directly draws any live authoritative Avatar from {@link TranscenAuthority} even if
 * {@code ClientLevel} entity storage or {@code EntityRenderDispatcher} was stripped or hijacked.</p>
 */
public final class RenderAvatarClass
{
    private static final ResourceLocation TEXTURE = new ResourceLocation(
            TranscenMod.MODID, "textures/entity/transcenzombie_avatar.png");
    private static final ResourceLocation EYE_TEXTURE = new ResourceLocation(
            TranscenMod.MODID, "textures/entity/transcenzombie_eyes.png");
    private static final RenderType EYE_RENDER_TYPE = RenderType.eyes(EYE_TEXTURE);
    private static final float[][] MANIFEST_EYE_COLORS = {
            {1.0F, 0.0F, 0.0F},
            {1.0F, 1.0F, 0.0F},
            {0.5F, 0.0F, 0.5F},
            {0.0F, 1.0F, 0.0F},
            {0.0F, 1.0F, 1.0F}
    };
    private static volatile ModelEntityAvatarClass directModel;
    private static volatile int currentFrameId;

    private RenderAvatarClass()
    {}

    static final void beginFrame()
    {
        currentFrameId++;
    }

    private static final ModelEntityAvatarClass acquireModel()
    {
        ModelEntityAvatarClass model = directModel;
        if (model != null) return model;
        if (RendererEntityAvatarClass.INSTANCE != null)
        {
            model = RendererEntityAvatarClass.INSTANCE.getModel();
            if (model != null)
            {
                directModel = model;
                return model;
            }
        }
        try
        {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.getEntityModels() != null)
            {
                model = new ModelEntityAvatarClass(minecraft.getEntityModels().bakeLayer(ModelLayers.ZOMBIE));
                directModel = model;
                return model;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("RenderAvatarClass.java:74", ignored); 
        }
        return null;
    }

    /** Called by {@link RendererEntityAvatarClass#render} in place of {@code super.render(...)}. */
    static final void renderViaDispatcher(
            Zombie entity, float partialTick, PoseStack pose, MultiBufferSource buffers)
            {
        if (entity == null || pose == null || buffers == null) return;
        if (TranscenNative.isDismissed(entity)) return;
        ClientDefenseAvatar.sanitizeBeforeDraw(entity);
        AvatarDefense1.transcenRendered(entity);
        TranscenAuthority.AvatarState avatarState = TranscenAuthority.getClientState(entity.getUUID());
        if (avatarState != null && avatarState.health > 0)
        {
            if (currentFrameId != 0)
            {
                // Defer to renderAllMissing at the end of LevelRenderer's entity pass so we ALWAYS
                // draw from a clean root PoseStack + authoritative 20Hz interpolated coordinates,
                // immune to any foreign Mixin on EntityRenderDispatcher or ClientLevel.
                return;
            }
            long stepNs = avatarState.lastStepNanos;
            float alpha = stepNs > 0L ? Mth.clamp((float) ((System.nanoTime() - stepNs) / 50_000_000.0D), 0.0F, 1.0F) : partialTick;
            drawAuthoritative(avatarState, alpha, pose, buffers);
            return;
        }
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float age = entity.tickCount + partialTick;
        boolean manifested = EventDivinePossessionEffectsClass.transcenForm(entity.getUUID());
        drawDirect(bodyYaw, headYaw, pitch, age, manifested, pose, buffers);
    }

    /**
     * Hooked directly inside {@code LevelRenderer.renderLevel} right after entity rendering completes.
     * Draws every live authoritative Avatar in the current dimension that was not already drawn
     * through the vanilla entity loop (e.g. if removed from ClientLevel or skipped by a hostile mod).
     */
    static final void renderAllMissing(PoseStack levelPose, float partialTick, Camera camera)
    {
        if (levelPose == null || camera == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) return;
        ResourceLocation curDim = minecraft.level.dimension().location();
        Vec3 cam = camera.getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        int frame = currentFrameId;
        boolean drewAny = false;

        for (TranscenAuthority.AvatarState avatarState : TranscenAuthority.allClientStates())
        {
            if (avatarState == null || avatarState.health <= 0) continue;
            if (avatarState.shell != null && TranscenNative.isDismissed(avatarState.shell)) continue;
            if (avatarState.dimension != null && !curDim.equals(avatarState.dimension)) continue;
            if (avatarState.renderedFrameId == frame) continue;
            if (avatarState.shell != null)
            {
                AvatarDefense1.transcenRendered(avatarState.shell);
            }

            long stepNs = avatarState.lastStepNanos;
            float alpha = stepNs > 0L ? Mth.clamp((float) ((System.nanoTime() - stepNs) / 50_000_000.0D), 0.0F, 1.0F) : partialTick;
            double offsetX = Mth.lerp(alpha, avatarState.prevX, avatarState.x) - cam.x;
            double offsetY = Mth.lerp(alpha, avatarState.prevY, avatarState.y) - cam.y;
            double offsetZ = Mth.lerp(alpha, avatarState.prevZ, avatarState.z) - cam.z;

            levelPose.pushPose();
            try
            {
                levelPose.translate(offsetX, offsetY, offsetZ);
                drawAuthoritative(avatarState, alpha, levelPose, buffers);
                drewAny = true;
            } finally
            {
                levelPose.popPose();
            }
        }
        if (drewAny)
        {
            buffers.endBatch(RenderType.entityCutoutNoCull(TEXTURE));
            buffers.endBatch(EYE_RENDER_TYPE);
        }
    }

    private static final void drawAuthoritative(
            TranscenAuthority.AvatarState avatarState, float alpha, PoseStack pose, MultiBufferSource buffers)
            {
        avatarState.renderedFrameId = currentFrameId;
        float bodyYaw = Mth.rotLerp(alpha, avatarState.prevBodyYaw, avatarState.bodyYaw);
        float headYaw = Mth.rotLerp(alpha, avatarState.prevHeadYaw, avatarState.headYaw);
        float pitch = Mth.lerp(alpha, avatarState.prevPitch, avatarState.pitch);
        float age = avatarState.ageTicks + alpha;
        boolean manifested = avatarState.phase > 0 || EventDivinePossessionEffectsClass.transcenForm(avatarState.uuid);
        drawDirect(bodyYaw, headYaw, pitch, age, manifested, pose, buffers);
    }

    private static final void drawDirect(
            float bodyYaw, float headYaw, float pitch, float age, boolean manifested, PoseStack pose, MultiBufferSource buffers)
            {
        ModelEntityAvatarClass model = acquireModel();
        if (model == null) return;

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        pose.pushPose();
        try
        {
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -1.501F, 0.0F);

            float netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
            ModelEntityAvatarClass.setupAnimDirect(model, age, netHeadYaw, pitch);

            VertexConsumer vertexConsumer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            model.renderToBuffer(
                    pose, vertexConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);

            float eyeRed, eyeGreen, eyeBlue;
            if (manifested)
            {
                int idx = (int) Math.floorMod(System.currentTimeMillis() / 1000L, MANIFEST_EYE_COLORS.length);
                eyeRed = MANIFEST_EYE_COLORS[idx][0];
                eyeGreen = MANIFEST_EYE_COLORS[idx][1];
                eyeBlue = MANIFEST_EYE_COLORS[idx][2];
            } else
            {
                eyeRed = 1.0F;
                eyeGreen = 1.0F;
                eyeBlue = 1.0F;
            }
            VertexConsumer eyeVertexConsumer = buffers.getBuffer(EYE_RENDER_TYPE);
            model.renderToBuffer(
                    pose, eyeVertexConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    eyeRed, eyeGreen, eyeBlue, 1.0F);
            // Second additive bloom pass for intense eye glow
            pose.pushPose();
            pose.scale(1.012F, 1.012F, 1.012F);
            model.renderToBuffer(
                    pose, eyeVertexConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    eyeRed, eyeGreen, eyeBlue, 0.85F);
            pose.popPose();
        } finally
        {
            pose.popPose();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}
