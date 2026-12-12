package net.minecraft.lessiertranscen.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;

/** Public contract implemented by the JVM-hidden Avatar entity class. */
public interface TranscenAvatarContract
{
    static Zombie transcenAsZombie(TranscenAvatarContract self)
    {
        return (Zombie) java.util.Objects.requireNonNull(self);
    }

    static boolean transcenDismissed(TranscenAvatarContract self)
    {
        return net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(java.util.Objects.requireNonNull(self));
    }

    void transcenLagManifest();
    boolean transcenManifested();
    boolean transcenRotationAllowed();
    void transcenSetRotationWindow(boolean open);
    boolean transcenHurtVisualAllowed();
    void transcenOrientation(float yaw, float pitch, float head, float body);
    void transcenFace(Vec3 movement);
    void transcenLook(LivingEntity target);
    void transcenLook(Vec3 point);
    boolean transcenPositionAllowed();
    void transcenDismiss();
    void transcenRefresh();
    void transcenSanitizeClient();
    void transcenDriveTick();
    void transcenIndependentWorldTick(net.minecraft.server.level.ServerLevel world, LivingEntity target, int ageTicks);
    void transcenRelocate(double x, double y, double z);
    void transcenAdvance(Vec3 movement);
}
