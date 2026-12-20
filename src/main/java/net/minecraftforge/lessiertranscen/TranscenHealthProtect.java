package net.minecraftforge.lessiertranscen;

import net.minecraft.world.entity.LivingEntity;

/** Safe health readout that never invokes foreign getHealth overrides on the avatar. */
public final class TranscenHealthProtect
{
    private TranscenHealthProtect()
    {}

    static final float transcenRead(Object entity)
    {
        if (TranscenHiddenEntities.isAvatar(entity))
        {
            return TranscenNative.read(entity);
        }
        if (entity instanceof LivingEntity)
        {
            return ((LivingEntity) entity).getHealth();
        }
        return 0;
    }

    private static final boolean transcenAlive(Object entity)
    {
        return TranscenHiddenEntities.isAvatar(entity) && TranscenNative.read(entity) > 0;
    }
}
