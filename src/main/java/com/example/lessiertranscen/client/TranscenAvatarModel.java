package com.example.lessiertranscen.client;
import com.example.lessiertranscen.entity.TranscenZombieAvatar;
import net.minecraft.client.model.ZombieModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
public final class TranscenAvatarModel extends ZombieModel<TranscenZombieAvatar> {
    public TranscenAvatarModel(ModelPart root){super(root);}
    public void setupAnim(TranscenZombieAvatar e,float swing,float amount,float age,float yaw,float pitch){
        super.setupAnim(e,swing,amount,age,yaw,pitch);
        // Upright creative-flight stance: relaxed arms and subtle, asynchronous leg motion.
        if(e.isNoGravity()){
            body.xRot=0;head.xRot=pitch*Mth.DEG_TO_RAD;
            rightArm.xRot=-.12F+Mth.sin(age*.067F)*.07F;
            leftArm.xRot=-.12F-Mth.sin(age*.067F)*.07F;
            rightArm.zRot=.08F+Mth.cos(age*.09F)*.04F;leftArm.zRot=-rightArm.zRot;
            rightLeg.xRot=Mth.sin(age*.12F)*.12F;leftLeg.xRot=-rightLeg.xRot;
        }
    }
}
