package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;

/** Standalone LookControl helper so the hidden Avatar class needs zero anonymous inner classes. */
public final class EntityAvatarClassDealingHiddenthingClass extends LookControl
{
    private final Zombie contract;

    public EntityAvatarClassDealingHiddenthingClass(Mob mob, Zombie contract)
    {
        super(mob);
        this.contract = contract;
    }

    @Override
    public final void setLookAt(double x, double y, double z, float yaw, float pitch)
    {
        if (TranscenHiddenEntities.transcenRotationAllowed(contract))
        {
            super.setLookAt(x, y, z, yaw, pitch);
        }
    }

    @Override
    public final void tick()
    {
        TranscenHiddenEntities.transcenSetRotationWindow(contract, true);
        try
        {
            super.tick();
        } finally
        {
            TranscenHiddenEntities.transcenSetRotationWindow(contract, false);
        }
    }
}
