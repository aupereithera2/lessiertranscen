package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.TranscenHiddenEntities;
import net.minecraft.world.entity.LivingEntity;

/** Safe health readout that never invokes foreign getHealth overrides on the avatar. */
public final class TranscenHealthProtect
{
    private TranscenHealthProtect()
    {}

    public static final float transcenRead(Object entity)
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
