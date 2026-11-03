package com.example.lessiertranscen.nativecore;
import com.example.lessiertranscen.entity.TranscenZombieAvatar;
import net.minecraft.world.entity.LivingEntity;
/** Every authoritative read goes directly to JNI; no Java health map or field owns the value. */
public final class TranscenVitals {
    private TranscenVitals(){}
    public static float transcenRead(Object entity){return entity instanceof TranscenZombieAvatar?TranscenNative.read(entity):entity instanceof LivingEntity living?living.getHealth():0;}
    public static boolean transcenAlive(Object entity){return entity instanceof TranscenZombieAvatar&&TranscenNative.read(entity)>0;}
}
