package com.example.lessiertranscen.entity;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
/** Vanilla base-method gates and synchronized-data reads; never targets third-party members. */
public final class TranscenWard {
    private TranscenWard(){}
    public static boolean transcenProtected(Object entity){return com.example.lessiertranscen.nativecore.TranscenTopology.transcenProtected(entity);}
    public static boolean transcenHurtBlocked(Object entity){return transcenProtected(entity)&&!((TranscenZombieAvatar)entity).transcenOpenDamage();}
    public static float transcenMaximum(Object entity){return 300F;}
    public static float transcenHealth(Object entity){return com.example.lessiertranscen.nativecore.TranscenVitals.transcenRead(entity);}
    public static Object transcenData(Object original,SynchedEntityData data,EntityDataAccessor<?> accessor){
        if(data.entity instanceof TranscenZombieAvatar avatar){
            if(accessor==LivingEntity.DATA_HEALTH_ID&&!avatar.transcenOpenDamage())return com.example.lessiertranscen.nativecore.TranscenVitals.transcenRead(avatar);
            if(accessor==LivingEntity.DATA_EFFECT_COLOR_ID&&avatar.getHealth()>0)return 0;
        }
        return original;
    }
}
