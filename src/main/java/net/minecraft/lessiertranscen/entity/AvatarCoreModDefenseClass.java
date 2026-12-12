package net.minecraft.lessiertranscen.entity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
/** Vanilla base-method gates and synchronized-data reads; never targets third-party members. */
public final class AvatarCoreModDefenseClass
{
    private AvatarCoreModDefenseClass()
    {}
    public static final boolean transcenProtected(Object entity)
    {return net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenProtected(entity);}
    public static final boolean transcenHurtBlocked(Object entity)
    {return transcenProtected(entity);}
    public static final float transcenMaximum(Object entity)
    {return 300F;}
    public static final float transcenHealth(Object entity)
    {return net.minecraft.lessiertranscen.nativecore.TranscenHealthProtect.transcenRead(entity);}
    public static final Object transcenData(Object original,SynchedEntityData data,EntityDataAccessor<?> accessor)
    {
        if(TranscenHiddenEntities.isAvatar(data.entity))
        {
            Zombie avatar=(Zombie)data.entity;
            if(accessor==LivingEntity.DATA_HEALTH_ID)return (float)net.minecraft.lessiertranscen.nativecore.TranscenNative.read(avatar);
            if(accessor==LivingEntity.DATA_EFFECT_COLOR_ID&&net.minecraft.lessiertranscen.nativecore.TranscenNative.read(avatar)>0)return 0;
        }
        return original;
    }
}
