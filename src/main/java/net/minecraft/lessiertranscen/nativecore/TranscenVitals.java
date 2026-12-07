package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.TranscenAvatarContract;
import net.minecraft.world.entity.LivingEntity;

/** Safe health readout that never invokes foreign getHealth overrides on the avatar. */
public final class TranscenVitals {
    private TranscenVitals() {}

    public static final float transcenRead(Object entity) {
        return entity instanceof TranscenAvatarContract ? TranscenNative.read(entity)
                : entity instanceof LivingEntity living ? living.getHealth() : 0;
    }

    public static final boolean transcenAlive(Object entity) {
        return entity instanceof TranscenAvatarContract && TranscenNative.read(entity) > 0;
    }
}
