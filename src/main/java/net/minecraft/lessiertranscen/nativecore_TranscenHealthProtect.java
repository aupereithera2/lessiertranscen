package net.minecraft.lessiertranscen;

import net.minecraft.world.entity.LivingEntity;

/** Safe health readout that never invokes foreign getHealth overrides on the avatar. */
public final class nativecore_TranscenHealthProtect
{
    private nativecore_TranscenHealthProtect()
    {}

    public static final float transcenRead(Object entity)
    {
        if (TranscenHiddenEntities.isAvatar(entity))
        {
            return nativecore_TranscenNative.read(entity);
        }
        if (entity instanceof LivingEntity)
        {
            return ((LivingEntity) entity).getHealth();
        }
        return 0;
    }

    private static final boolean transcenAlive(Object entity)
    {
        return TranscenHiddenEntities.isAvatar(entity) && nativecore_TranscenNative.read(entity) > 0;
    }
}
