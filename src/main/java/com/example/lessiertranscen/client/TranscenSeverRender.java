package com.example.lessiertranscen.client;
import com.example.lessiertranscen.entity.TranscenSeverance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
public final class TranscenSeverRender {
    public static <E extends Entity> void transcenRender(EntityRenderDispatcher zhis, E p_114385_, double p_114386_, double p_114387_, double p_114388_, float p_114389_, float p_114390_, PoseStack p_114391_, MultiBufferSource p_114392_, int p_114393_) {
        EntityRenderer<? super E> entityrenderer = zhis.<E> getRenderer(p_114385_);
        try {
            Vec3 vec3 = entityrenderer.getRenderOffset(p_114385_, p_114390_);
            double d2 = p_114386_ + vec3.x();
            double d3 = p_114387_ + vec3.y();
            double d0 = p_114388_ + vec3.z();
            p_114391_.pushPose();
            p_114391_.translate(d2, d3, d0);
            boolean baseRender = true;
            if (p_114385_ instanceof LivingEntity living) {
                var deathTime = TranscenSeverance.TRANSCEN_CLIENT_TICKS.get(living);
                if (deathTime != null && deathTime > 0) {
                    deathTime = deathTime > 20 ? 20 : deathTime;
                    var y = living.yRot;
                    var y0 = living.yRotO;
                    var hy = living.yHeadRot;
                    var hy0 = living.yHeadRotO;
                    var by = living.yBodyRot;
                    var by0 = living.yBodyRotO;
                    var dt = living.deathTime;
                    var htTime = living.hurtTime;
                    p_114391_.pushPose();
                    p_114391_.mulPose(Axis.YP.rotationDegrees(-living.getViewYRot(1)));
                    living.yRot = 0;
                    living.yRotO = 0;
                    living.yHeadRot = 0;
                    living.yHeadRotO = 0;
                    living.yBodyRot = 0;
                    living.yBodyRotO = 0;
                    living.deathTime = 0;
                    living.hurtTime = 20;
                    float f = ((float) deathTime + (net.minecraft.Util.getMillis()%50L/50F) - 1.0F) / 20.0F * 1.6F;
                    f = Mth.sqrt(f);
                    if (f > 1.0F) {
                        f = 1.0F;
                    }
                    p_114391_.mulPose(Axis.ZN.rotationDegrees(f * 90F));
                    entityrenderer.render(p_114385_, 0, p_114390_, p_114391_, p_114392_, p_114393_);
                    p_114391_.popPose();
                    living.yRot = y;
                    living.yRotO = y0;
                    living.yHeadRot = hy;
                    living.yHeadRotO = hy0;
                    living.yBodyRot = by;
                    living.yBodyRotO = by0;
                    living.deathTime = dt;
                    living.hurtTime = htTime;
                    baseRender = false;
                }
            }
            if (baseRender)
                entityrenderer.render(p_114385_, p_114389_, p_114390_, p_114391_, p_114392_, p_114393_);
            if (p_114385_.displayFireAnimation()) {
                zhis.renderFlame(p_114391_, p_114392_, p_114385_);
            }
            p_114391_.translate(-vec3.x(), -vec3.y(), -vec3.z());
            if ((Boolean) zhis.options.entityShadows().get() && zhis.shouldRenderShadow && entityrenderer.shadowRadius > 0.0F && !p_114385_.isInvisible()) {
                double d1 = zhis.distanceToSqr(p_114385_.getX(), p_114385_.getY(), p_114385_.getZ());
                float f = (float) (((double) 1.0F - d1 / (double) 256.0F) * (double) entityrenderer.shadowStrength);
                if (f > 0.0F) {
                    EntityRenderDispatcher.renderShadow(p_114391_, p_114392_, p_114385_, f, p_114390_, zhis.level, Math.min(entityrenderer.shadowRadius, 32.0F));
                }
            }
            if (zhis.renderHitBoxes && !p_114385_.isInvisible() && !Minecraft.getInstance().showOnlyReducedInfo()) {
                EntityRenderDispatcher.renderHitbox(p_114391_, p_114392_.getBuffer(RenderType.lines()), p_114385_, p_114390_);
            }
            p_114391_.popPose();
        } catch (Throwable throwable) {
            CrashReport crashreport = CrashReport.forThrowable(throwable, "Rendering entity in world");
            CrashReportCategory crashreportcategory = crashreport.addCategory("Entity being rendered");
            p_114385_.fillCrashReportCategory(crashreportcategory);
            CrashReportCategory crashreportcategory1 = crashreport.addCategory("Renderer details");
            crashreportcategory1.setDetail("Assigned renderer", entityrenderer);
            crashreportcategory1.setDetail("Location", CrashReportCategory.formatLocation(zhis.level, p_114386_, p_114387_, p_114388_));
            crashreportcategory1.setDetail("Rotation", p_114389_);
            crashreportcategory1.setDetail("Delta", p_114390_);
            throw new ReportedException(crashreport);
        }
    }

}
