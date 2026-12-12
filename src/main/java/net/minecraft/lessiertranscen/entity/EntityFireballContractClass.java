package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.phys.Vec3;

/** Public contract implemented by the JVM-hidden Fireball entity class. */
public interface EntityFireballContractClass
{
    static LargeFireball transcenAsFireball(EntityFireballContractClass self)
    {
        return (LargeFireball) java.util.Objects.requireNonNull(self);
    }

    void transcenLaunch(Vec3 origin, Vec3 direction);
    boolean transcenSpent();
    void transcenDiscard();
}
