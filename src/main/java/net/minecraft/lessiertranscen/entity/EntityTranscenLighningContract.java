package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;

/** Public contract implemented by the JVM-hidden Lightning entity class. */
public interface EntityTranscenLighningContract
{
    static LightningBolt transcenAsLightning(EntityTranscenLighningContract self)
    {
        return (LightningBolt) java.util.Objects.requireNonNull(self);
    }

    void setAttacker(LivingEntity value);
    void transcenDiscard();
}
