package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.projectile.ThrownPotion;

/** Public contract implemented by the JVM-hidden Killer Potion entity class. */
public interface TranscenKillerPotionContract {
    default ThrownPotion transcenAsPotion() {
        return (ThrownPotion) this;
    }
}
