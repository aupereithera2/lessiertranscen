package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Public contract implemented by the JVM-hidden Arrow entity class. */
public interface EntityTranscenArrowContractClass
{
    default AbstractArrow transcenAsArrow()
    {
        return (AbstractArrow) this;
    }

    void transcenLaunch(Vec3 position, Vec3 velocity);
    Vec3 transcenDirection();
    int transcenLifetime();
    void transcenVanish(boolean network);
}
