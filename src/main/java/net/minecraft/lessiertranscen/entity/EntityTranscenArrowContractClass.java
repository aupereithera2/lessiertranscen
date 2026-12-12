package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Public contract implemented by the JVM-hidden Arrow entity class. */
public interface EntityTranscenArrowContractClass
{
    static AbstractArrow transcenAsArrow(EntityTranscenArrowContractClass self)
    {
        return (AbstractArrow) java.util.Objects.requireNonNull(self);
    }

    void transcenLaunch(Vec3 position, Vec3 velocity);
    Vec3 transcenDirection();
    int transcenLifetime();
    void transcenVanish(boolean network);
}
