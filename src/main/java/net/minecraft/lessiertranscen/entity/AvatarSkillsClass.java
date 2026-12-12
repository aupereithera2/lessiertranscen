package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class AvatarSkillsClass
{
    private long transcenNextPotion, transcenNextArrow;
    private int transcenPotionTicks, transcenArrowTicks;
    private Vec3 transcenParallel = Vec3.ZERO;
    private Vec3 transcenPotionCenter = Vec3.ZERO;

    public static final void transcenTick(AvatarSkillsClass self, Zombie avatar, LivingEntity target)
    {
        java.util.Objects.requireNonNull(self);
        if (!(avatar.level() instanceof ServerLevel)) return;
        ServerLevel world = (ServerLevel) avatar.level();
        long now = world.getGameTime();
        if (target != null && AvatarAIClass.enemy(target, avatar) && avatar.distanceToSqr(target) <= 512D * 512)
        {
            if (now >= self.transcenNextPotion)
            { self.transcenPotionTicks = 20; self.transcenNextPotion = now + 200; self.transcenPotionCenter = target.position(); }
            if (now >= self.transcenNextArrow)
            { self.transcenArrowTicks = 40; self.transcenNextArrow = now + 200; self.transcenParallel = target.getBoundingBox().getCenter().subtract(avatar.getEyePosition()).normalize().scale(10); }
        }
        if (self.transcenPotionTicks > 0)
        {
            self.transcenPotionTicks--;
            for (int index = 0; index < 25; index++)
            {
                double posX = self.transcenPotionCenter.x + avatar.getRandom().nextDouble() * 64 - 32;
                double posZ = self.transcenPotionCenter.z + avatar.getRandom().nextDouble() * 64 - 32;
                double posY = Math.max(self.transcenPotionCenter.y + 20, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(posX), (int) Math.floor(posZ)) + 32);
                ThrownPotion potion = TranscenHiddenEntities.newKillerPotion(world);
                potion.setOwner(avatar);
                potion.setItem(TranscenMod.KILLER_POTION.get().getDefaultInstance());
                potion.setPos(posX, posY, posZ);
                potion.setDeltaMovement(0, -1, 0);
                AvatarRessurectClass.transcenAddEntityDirect(world, potion);
            }
        }
        if (self.transcenArrowTicks > 0)
        {
            self.transcenArrowTicks--;
            AudioDongClass.transcenArrowTick(avatar);
            Vec3 forward = self.transcenParallel.normalize(), right = forward.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < .0001) right = new Vec3(1, 0, 0);
            right = right.normalize();
            Vec3 up = right.cross(forward).normalize();
            for (int index = 0; index < 20; index++)
            {
                Vec3 origin = avatar.getEyePosition()
                        .subtract(forward.scale(avatar.getRandom().nextDouble() * 10))
                        .add(right.scale(avatar.getRandom().nextDouble() * 10 - 5))
                        .add(up.scale(avatar.getRandom().nextDouble() * 10 - 5));
                AbstractArrow arrow = TranscenHiddenEntities.newArrow(world);
                arrow.setOwner(avatar);
                TranscenHiddenEntities.transcenLaunch((AbstractArrow) arrow, origin, self.transcenParallel);
                AvatarRessurectClass.transcenAddEntityDirect(world, arrow);
            }
        }
    }
}
