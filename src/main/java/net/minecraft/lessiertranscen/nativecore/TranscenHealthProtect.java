package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.TranscenAvatarContract;
import net.minecraft.world.entity.LivingEntity;

/** Safe health readout that never invokes foreign getHealth overrides on the avatar. */
public final class TranscenHealthProtect
{
    private TranscenHealthProtect()
    {}

    public static final float transcenRead(Object entity)
    {
        if (entity instanceof TranscenAvatarContract)
        {
            return TranscenNative.read(entity);
        }
        if (entity instanceof LivingEntity)
        {
            return ((LivingEntity) entity).getHealth();
        }
        return 0;
    }

    public static final boolean transcenAlive(Object entity)
    {
        return entity instanceof TranscenAvatarContract && TranscenNative.read(entity) > 0;
    }
}
