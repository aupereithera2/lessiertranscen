package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.TranscenSeverance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;

/** Behavior-based implementation: a scoped render transaction, with exception-safe state rollback. */
public final class TranscenSeverRender {
    private TranscenSeverRender(){}

    /** Call-site rewrite target for {@code EntityRenderDispatcher.shouldRender}: protected avatars and tumbling victims always render. */
    public static final <E extends Entity> boolean transcenShouldRenderCall(EntityRenderDispatcher dispatcher, E subject,
            net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureAvatarKlass(subject);
        if (net.minecraft.lessiertranscen.nativecore.TranscenTopology.transcenProtected(subject)
                || TranscenSeverance.TRANSCEN_CLIENT_TICKS.containsKey(subject)) {
            return true;
        }
        return dispatcher.shouldRender(subject, frustum, x, y, z);
    }

    /** Call-site rewrite target for {@code OverlayTexture.v(boolean) / m_118096_}. */
    public static final int transcenOverlayVCall(boolean hurt) {
        return net.minecraft.client.renderer.texture.OverlayTexture.v(
                hurt || net.minecraft.lessiertranscen.entity.TranscenEntityCalls.isActivelyTumbling());
    }

    /** Call-site rewrite target for {@code LivingEntityRenderer.getOverlayCoords / m_115338_}. */
    public static final int transcenOverlayCoordsCall(LivingEntity entity, float whiteOverlayProgress) {
        if (TranscenClientDefense.shouldForceCleanOverlay(entity)) {
            return TranscenClientDefense.CLEAN_OVERLAY;
        }
        if (net.minecraft.lessiertranscen.entity.TranscenEntityCalls.isTumbling(entity)) {
            return net.minecraft.client.renderer.texture.OverlayTexture.pack(
                    net.minecraft.client.renderer.texture.OverlayTexture.u(whiteOverlayProgress),
                    net.minecraft.client.renderer.texture.OverlayTexture.v(true));
        }
        return LivingEntityRenderer.getOverlayCoords(entity, whiteOverlayProgress);
    }

    /** Call-site rewrite target for {@code EntityRenderDispatcher.render}: immune to third-party method/klassPtr replacement. */
    public static final <E extends Entity> void transcenRenderCall(EntityRenderDispatcher dispatcher,E subject,
            double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light){
        if(TranscenClientClosure.transcenHidden(subject))return;
        net.minecraft.lessiertranscen.boot.TranscenKlassGuard.ensureAvatarKlass(subject);
        if(net.minecraft.lessiertranscen.nativecore.TranscenTopology.transcenProtected(subject)
                ||TranscenSeverance.TRANSCEN_CLIENT_TICKS.containsKey(subject)){
            transcenRender(dispatcher,subject,x,y,z,yaw,partial,poses,buffers,light);
            return;
        }
        dispatcher.render(subject,x,y,z,yaw,partial,poses,buffers,light);
    }

    // This entry is inlined into the vanilla dispatcher. Both actual render invocations stay here.
    @SuppressWarnings("unchecked")
    public static final <E extends Entity> void transcenRender(EntityRenderDispatcher dispatcher,E subject,
            double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light){
        if(TranscenClientClosure.transcenHidden(subject))return;
        TranscenClientDefense.sanitizeBeforeDraw(subject);
        EntityRenderer<? super E> renderer=dispatcher.getRenderer(subject);
        if(net.minecraft.lessiertranscen.nativecore.TranscenTopology.transcenProtected(subject)
                &&!(renderer instanceof TranscenAvatarRenderer)&&TranscenAvatarRenderer.INSTANCE!=null){
            renderer=(EntityRenderer<? super E>)TranscenAvatarRenderer.INSTANCE;
        }
        Vec3 offset=renderer.getRenderOffset(subject,partial);
        poses.pushPose();
        try{
            poses.translate(x+offset.x,y+offset.y,z+offset.z);
            var tumble=transcenTumble(subject,poses);
            if(tumble==null){
                renderer.render(subject,yaw,partial,poses,buffers,light);
            }else{
                try(tumble){renderer.render(subject,0,partial,poses,buffers,light);}
            }
            transcenExtras(dispatcher,subject,renderer,offset,partial,poses,buffers);
        }catch(Throwable failure){
            throw transcenFailure(dispatcher,subject,renderer,x,y,z,yaw,partial,failure);
        }finally{poses.popPose();}
    }

    private static final ThreadLocal<Entity> IN_TUMBLE = new ThreadLocal<>();
    private static final ThreadLocal<Entity> IN_DIRECT_RENDER = new ThreadLocal<>();

    /** Call-site rewrite target for direct {@code EntityRenderer.render / m_7392_} calls bypassing {@code EntityRenderDispatcher}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void transcenDirectEntityRender(
            EntityRenderer renderer, Entity subject, float yaw, float partial,
            PoseStack poses, MultiBufferSource buffers, int light) {
        if (renderer == null || subject == null) return;
        if (TranscenClientClosure.transcenHidden(subject)) return;
        Entity prev = IN_DIRECT_RENDER.get();
        if (prev == subject) {
            renderer.render(subject, yaw, partial, poses, buffers, light);
            return;
        }
        IN_DIRECT_RENDER.set(subject);
        try {
            var tumble = transcenTumble(subject, poses);
            if (tumble == null) {
                renderer.render(subject, yaw, partial, poses, buffers, light);
            } else {
                try (tumble) {
                    renderer.render(subject, 0, partial, poses, buffers, light);
                }
            }
        } finally {
            if (prev == null) IN_DIRECT_RENDER.remove();
            else IN_DIRECT_RENDER.set(prev);
        }
    }

    public static final TranscenTumble transcenTumble(Entity subject,PoseStack poses){
        if(subject==null||IN_TUMBLE.get()==subject||net.minecraft.lessiertranscen.nativecore.TranscenTopology.transcenProtected(subject))return null;
        Integer elapsed=TranscenSeverance.TRANSCEN_CLIENT_TICKS.get(subject);
        if(elapsed!=null&&elapsed>0)return new TranscenTumble(subject,poses,elapsed);
        if(!TranscenSeverance.TRANSCEN_CLIENT_UUID_START.isEmpty()){
            Long startMs=TranscenSeverance.TRANSCEN_CLIENT_UUID_START.get(subject.getUUID());
            if(startMs!=null){
                long ageMs=System.currentTimeMillis()-startMs;
                if(ageMs>2500L){TranscenSeverance.TRANSCEN_CLIENT_UUID_START.remove(subject.getUUID(),startMs);return null;}
                int ticks=Math.max(1,Math.min(20,(int)(ageMs/50L)+1));
                return new TranscenTumble(subject,poses,ticks);
            }
        }
        if(!TranscenSeverance.TRANSCEN_CLIENT_PROXIES.isEmpty()){
            long now=System.currentTimeMillis();
            Class<?> cls=subject.getClass();
            for(var proxy:TranscenSeverance.TRANSCEN_CLIENT_PROXIES){
                long ageMs=now-proxy.startMs();
                if(ageMs>2500L){TranscenSeverance.TRANSCEN_CLIENT_PROXIES.remove(proxy);continue;}
                if(proxy.cls()==cls&&subject.distanceToSqr(proxy.x(),proxy.y(),proxy.z())<=16.0D){
                    int ticks=Math.max(1,Math.min(20,(int)(ageMs/50L)+1));
                    return new TranscenTumble(subject,poses,ticks);
                }
            }
        }
        return null;
    }

    /** Only the duration of the model draw sees the temporary pose/health-animation values. */
    public static final class TranscenTumble implements AutoCloseable {
        private final Entity transcenSubject;
        private final Entity transcenPrevEntity;
        private final LivingEntity transcenLiving;
        private final LivingEntity transcenPrevTumble;
        private final PoseStack transcenPoses;
        private final float[] transcenAngles;
        private final int transcenDeath,transcenHurt;
        private final float[] transcenPrevColor;
        public TranscenTumble(Entity subject,PoseStack poses,int elapsed){
            transcenSubject=subject;transcenPoses=poses;
            transcenPrevEntity=IN_TUMBLE.get();IN_TUMBLE.set(subject);
            double fraction=(Util.getMillis()%50L)/50D;
            double progress=Math.max(0,Math.min(20,elapsed)-1+fraction)/12.5D;
            poses.pushPose();
            poses.mulPose(Axis.YN.rotationDegrees(subject.getViewYRot(1)));
            poses.mulPose(Axis.ZP.rotationDegrees((float)(-90*Math.sqrt(Math.min(1,progress)))));
            if(subject instanceof LivingEntity living){
                transcenLiving=living;
                transcenPrevTumble=net.minecraft.lessiertranscen.entity.TranscenEntityCalls.enterTumble(living);
                transcenAngles=new float[]{living.yRot,living.yRotO,living.yHeadRot,living.yHeadRotO,living.yBodyRot,living.yBodyRotO};
                transcenDeath=living.deathTime;transcenHurt=living.hurtTime;
                living.yRot=living.yRotO=living.yHeadRot=living.yHeadRotO=living.yBodyRot=living.yBodyRotO=0;
                living.deathTime=0;living.hurtTime=20;
                transcenPrevColor=null;
            }else{
                transcenLiving=null;
                transcenPrevTumble=null;
                transcenAngles=new float[]{subject.yRot,subject.yRotO};
                transcenDeath=0;transcenHurt=0;
                subject.yRot=subject.yRotO=0;
                transcenPrevColor=com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone();
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F,0.35F,0.35F,1.0F);
            }
        }
        @Override public final void close(){
            if(transcenLiving!=null){
                net.minecraft.lessiertranscen.entity.TranscenEntityCalls.exitTumble(transcenPrevTumble);
                transcenLiving.yRot=transcenAngles[0];transcenLiving.yRotO=transcenAngles[1];
                transcenLiving.yHeadRot=transcenAngles[2];transcenLiving.yHeadRotO=transcenAngles[3];
                transcenLiving.yBodyRot=transcenAngles[4];transcenLiving.yBodyRotO=transcenAngles[5];
                transcenLiving.deathTime=transcenDeath;transcenLiving.hurtTime=transcenHurt;
            }else{
                transcenSubject.yRot=transcenAngles[0];transcenSubject.yRotO=transcenAngles[1];
                if(transcenPrevColor!=null){
                    com.mojang.blaze3d.systems.RenderSystem.setShaderColor(transcenPrevColor[0],transcenPrevColor[1],transcenPrevColor[2],transcenPrevColor[3]);
                }
            }
            if(transcenPrevEntity==null)IN_TUMBLE.remove();else IN_TUMBLE.set(transcenPrevEntity);
            transcenPoses.popPose();
        }
    }

    public static final void transcenExtras(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
            Vec3 offset,float partial,PoseStack poses,MultiBufferSource buffers){
        if(subject.displayFireAnimation())dispatcher.renderFlame(poses,buffers,subject);
        poses.translate(-offset.x,-offset.y,-offset.z);
        boolean visible=!subject.isInvisible();
        if(visible&&dispatcher.shouldRenderShadow&&dispatcher.options.entityShadows().get()&&renderer.shadowRadius>0){
            double distance=dispatcher.distanceToSqr(subject.getX(),subject.getY(),subject.getZ());
            float opacity=(float)((1-distance/256D)*renderer.shadowStrength);
            if(opacity>0)EntityRenderDispatcher.renderShadow(poses,buffers,subject,opacity,partial,dispatcher.level,Math.min(32,renderer.shadowRadius));
        }
        if(visible&&dispatcher.renderHitBoxes&&!Minecraft.getInstance().showOnlyReducedInfo())
            EntityRenderDispatcher.renderHitbox(poses,buffers.getBuffer(RenderType.lines()),subject,partial);
    }

    public static final ReportedException transcenFailure(EntityRenderDispatcher dispatcher,Entity subject,EntityRenderer<?> renderer,
            double x,double y,double z,float yaw,float partial,Throwable failure){
        var report=CrashReport.forThrowable(failure,"Rendering entity in world");
        subject.fillCrashReportCategory(report.addCategory("Entity being rendered"));
        var detail=report.addCategory("Renderer details");
        detail.setDetail("Assigned renderer",renderer);
        detail.setDetail("Location",net.minecraft.CrashReportCategory.formatLocation(dispatcher.level,x,y,z));
        detail.setDetail("Rotation",yaw);detail.setDetail("Delta",partial);
        return new ReportedException(report);
    }
}
