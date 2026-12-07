package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.ThrownPotion;

/** Public contract implemented by the JVM-hidden Killer Potion entity class. */
public interface EntityKillerPotionContract
{
    default ThrownPotion transcenAsPotion()
    {
        return (ThrownPotion) this;
    }

    void transcenDiscard();
}
