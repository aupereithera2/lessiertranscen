package net.minecraft.lessiertranscen.client;

import net.minecraft.client.model.ZombieModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Zombie;

public final class ModelEntityAvatarClass extends ZombieModel<Zombie>
{
    public ModelEntityAvatarClass(ModelPart root)
    {
        super(root);
    }

    @Override
    public final void setupAnim(Zombie e, float swing, float amount, float age, float yaw, float pitch)
    {
        super.setupAnim(e, swing, amount, age, yaw, pitch);
        if (e.isNoGravity())
        {
            body.xRot = 0;
            head.xRot = pitch * Mth.DEG_TO_RAD;
            rightArm.xRot = -.12F + Mth.sin(age * .067F) * .07F;
            leftArm.xRot = -.12F - Mth.sin(age * .067F) * .07F;
            rightArm.zRot = .08F + Mth.cos(age * .09F) * .04F;
            leftArm.zRot = -rightArm.zRot;
            rightLeg.xRot = Mth.sin(age * .12F) * .12F;
            leftLeg.xRot = -rightLeg.xRot;
        }
    }

    /** Pure-whitelist animation setup reading zero fields from any vanilla Entity. */
    static final void setupAnimDirect(ModelEntityAvatarClass self, float age, float netHeadYaw, float pitch)
    {
        self.attackTime = 0.0F;
        self.riding = false;
        self.young = false;
        self.crouching = false;

        self.head.setPos(0.0F, 0.0F, 0.0F);
        self.head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        self.head.xRot = pitch * Mth.DEG_TO_RAD;
        self.head.zRot = 0.0F;
        self.hat.copyFrom(self.head);

        self.body.setPos(0.0F, 0.0F, 0.0F);
        self.body.xRot = 0.0F;
        self.body.yRot = 0.0F;
        self.body.zRot = 0.0F;

        self.rightArm.setPos(-5.0F, 2.0F, 0.0F);
        self.leftArm.setPos(5.0F, 2.0F, 0.0F);
        self.rightArm.xRot = -.12F + Mth.sin(age * .067F) * .07F;
        self.leftArm.xRot = -.12F - Mth.sin(age * .067F) * .07F;
        self.rightArm.yRot = -0.1F;
        self.leftArm.yRot = 0.1F;
        self.rightArm.zRot = .08F + Mth.cos(age * .09F) * .04F;
        self.leftArm.zRot = -self.rightArm.zRot;

        self.rightLeg.setPos(-1.9F, 12.0F, 0.0F);
        self.leftLeg.setPos(1.9F, 12.0F, 0.0F);
        self.rightLeg.xRot = Mth.sin(age * .12F) * .12F;
        self.leftLeg.xRot = -self.rightLeg.xRot;
        self.rightLeg.yRot = 0.0F;
        self.leftLeg.yRot = 0.0F;
        self.rightLeg.zRot = 0.0F;
        self.leftLeg.zRot = 0.0F;
    }
}
