package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.ThrownPotion;

/** Public contract implemented by the JVM-hidden Killer Potion entity class. */
public interface EntityKillerPotionContract
{
    static ThrownPotion transcenAsPotion(EntityKillerPotionContract self)
    {
        return (ThrownPotion) java.util.Objects.requireNonNull(self);
    }

    void transcenDiscard();
}
