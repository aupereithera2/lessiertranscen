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
    public final void setupAnimDirect(float age, float netHeadYaw, float pitch)
    {
        this.attackTime = 0.0F;
        this.riding = false;
        this.young = false;
        this.crouching = false;

        head.setPos(0.0F, 0.0F, 0.0F);
        head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        head.xRot = pitch * Mth.DEG_TO_RAD;
        head.zRot = 0.0F;
        hat.copyFrom(head);

        body.setPos(0.0F, 0.0F, 0.0F);
        body.xRot = 0.0F;
        body.yRot = 0.0F;
        body.zRot = 0.0F;

        rightArm.setPos(-5.0F, 2.0F, 0.0F);
        leftArm.setPos(5.0F, 2.0F, 0.0F);
        rightArm.xRot = -.12F + Mth.sin(age * .067F) * .07F;
        leftArm.xRot = -.12F - Mth.sin(age * .067F) * .07F;
        rightArm.yRot = -0.1F;
        leftArm.yRot = 0.1F;
        rightArm.zRot = .08F + Mth.cos(age * .09F) * .04F;
        leftArm.zRot = -rightArm.zRot;

        rightLeg.setPos(-1.9F, 12.0F, 0.0F);
        leftLeg.setPos(1.9F, 12.0F, 0.0F);
        rightLeg.xRot = Mth.sin(age * .12F) * .12F;
        leftLeg.xRot = -rightLeg.xRot;
        rightLeg.yRot = 0.0F;
        leftLeg.yRot = 0.0F;
        rightLeg.zRot = 0.0F;
        leftLeg.zRot = 0.0F;
    }
}
