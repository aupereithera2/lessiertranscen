package net.minecraft.lessiertranscen.client;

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
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.TranscenAuthority;
import net.minecraft.lessiertranscen.nativecore.TranscenDefense;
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
public final class TranscenDirectRenderer {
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
    private static volatile TranscenAvatarModel directModel;
    private static volatile int currentFrameId;

    private TranscenDirectRenderer() {}

    public static final void beginFrame() {
        currentFrameId++;
    }

    private static final TranscenAvatarModel acquireModel() {
        TranscenAvatarModel m = directModel;
        if (m != null) return m;
        if (TranscenAvatarRenderer.INSTANCE != null) {
            m = TranscenAvatarRenderer.INSTANCE.getModel();
            if (m != null) {
                directModel = m;
                return m;
            }
        }
        try {
            var mc = Minecraft.getInstance();
            if (mc != null && mc.getEntityModels() != null) {
                m = new TranscenAvatarModel(mc.getEntityModels().bakeLayer(ModelLayers.ZOMBIE));
                directModel = m;
                return m;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Called by {@link TranscenAvatarRenderer#render} in place of {@code super.render(...)}. */
    public static final void renderViaDispatcher(
            Zombie entity, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (entity == null || pose == null || buffers == null) return;
        TranscenClientDefense.sanitizeBeforeDraw(entity);
        TranscenDefense.transcenRendered(entity);
        TranscenAuthority.AvatarState st = TranscenAuthority.getClientState(entity.getUUID());
        if (st != null && st.health > 0) {
            if (currentFrameId != 0) {
                // Defer to renderAllMissing at the end of LevelRenderer's entity pass so we ALWAYS
                // draw from a clean root PoseStack + authoritative 20Hz interpolated coordinates,
                // immune to any foreign Mixin on EntityRenderDispatcher or ClientLevel.
                return;
            }
            long stepNs = st.lastStepNanos;
            float alpha = stepNs > 0L ? Mth.clamp((float) ((System.nanoTime() - stepNs) / 50_000_000.0D), 0.0F, 1.0F) : partialTick;
            drawAuthoritative(st, alpha, pose, buffers);
            return;
        }
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float age = entity.tickCount + partialTick;
        boolean manifested = TranscenManifestVisual.transcenForm(entity.getUUID());
        drawRaw(bodyYaw, headYaw, pitch, age, manifested, pose, buffers);
    }

    /**
     * Hooked directly inside {@code LevelRenderer.renderLevel} right after entity rendering completes.
     * Draws every live authoritative Avatar in the current dimension that was not already drawn
     * through the vanilla entity loop (e.g. if removed from ClientLevel or skipped by a hostile mod).
     */
    public static final void renderAllMissing(PoseStack levelPose, float partialTick, Camera camera) {
        if (levelPose == null || camera == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;
        ResourceLocation curDim = mc.level.dimension().location();
        Vec3 cam = camera.getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int frame = currentFrameId;
        boolean drewAny = false;

        for (TranscenAuthority.AvatarState st : TranscenAuthority.allClientStates()) {
            if (st == null || st.health <= 0) continue;
            if (st.dimension != null && !curDim.equals(st.dimension)) continue;
            if (st.renderedFrameId == frame) continue;
            if (st.shell != null) {
                TranscenDefense.transcenRendered(st.shell);
            }

            long stepNs = st.lastStepNanos;
            float alpha = stepNs > 0L ? Mth.clamp((float) ((System.nanoTime() - stepNs) / 50_000_000.0D), 0.0F, 1.0F) : partialTick;
            double dx = Mth.lerp(alpha, st.prevX, st.x) - cam.x;
            double dy = Mth.lerp(alpha, st.prevY, st.y) - cam.y;
            double dz = Mth.lerp(alpha, st.prevZ, st.z) - cam.z;

            levelPose.pushPose();
            try {
                levelPose.translate(dx, dy, dz);
                drawAuthoritative(st, alpha, levelPose, buffers);
                drewAny = true;
            } finally {
                levelPose.popPose();
            }
        }
        if (drewAny) {
            buffers.endBatch(RenderType.entityCutoutNoCull(TEXTURE));
            buffers.endBatch(EYE_RENDER_TYPE);
        }
    }

    private static final void drawAuthoritative(
            TranscenAuthority.AvatarState st, float alpha, PoseStack pose, MultiBufferSource buffers) {
        st.renderedFrameId = currentFrameId;
        float bodyYaw = Mth.rotLerp(alpha, st.prevBodyYaw, st.bodyYaw);
        float headYaw = Mth.rotLerp(alpha, st.prevHeadYaw, st.headYaw);
        float pitch = Mth.lerp(alpha, st.prevPitch, st.pitch);
        float age = st.ageTicks + alpha;
        boolean manifested = st.phase > 0 || TranscenManifestVisual.transcenForm(st.uuid);
        drawRaw(bodyYaw, headYaw, pitch, age, manifested, pose, buffers);
    }

    private static final void drawRaw(
            float bodyYaw, float headYaw, float pitch, float age, boolean manifested, PoseStack pose, MultiBufferSource buffers) {
        TranscenAvatarModel model = acquireModel();
        if (model == null) return;

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -1.501F, 0.0F);

            float netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
            model.setupAnimDirect(age, netHeadYaw, pitch);

            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            model.renderToBuffer(
                    pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);

            float er, eg, eb;
            if (manifested) {
                int idx = (int) Math.floorMod(System.currentTimeMillis() / 1000L, MANIFEST_EYE_COLORS.length);
                er = MANIFEST_EYE_COLORS[idx][0];
                eg = MANIFEST_EYE_COLORS[idx][1];
                eb = MANIFEST_EYE_COLORS[idx][2];
            } else {
                er = 1.0F;
                eg = 1.0F;
                eb = 1.0F;
            }
            VertexConsumer eyeVc = buffers.getBuffer(EYE_RENDER_TYPE);
            model.renderToBuffer(
                    pose, eyeVc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    er, eg, eb, 1.0F);
            // Second additive bloom pass for intense eye glow
            pose.pushPose();
            pose.scale(1.012F, 1.012F, 1.012F);
            model.renderToBuffer(
                    pose, eyeVc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    er, eg, eb, 0.85F);
            pose.popPose();
        } finally {
            pose.popPose();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}
