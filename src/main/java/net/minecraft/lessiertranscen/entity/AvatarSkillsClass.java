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

    public final void transcenTick(Zombie avatar, LivingEntity target)
    {
        if (!(avatar.level() instanceof ServerLevel)) return;
        ServerLevel world = (ServerLevel) avatar.level();
        long now = world.getGameTime();
        if (target != null && AvatarAIClass.enemy(target, avatar) && avatar.distanceToSqr(target) <= 512D * 512)
        {
            if (now >= transcenNextPotion)
            { transcenPotionTicks = 20; transcenNextPotion = now + 200; transcenPotionCenter = target.position(); }
            if (now >= transcenNextArrow)
            { transcenArrowTicks = 40; transcenNextArrow = now + 200; transcenParallel = target.getBoundingBox().getCenter().subtract(avatar.getEyePosition()).normalize().scale(10); }
        }
        if (transcenPotionTicks > 0)
        {
            transcenPotionTicks--;
            for (int index = 0; index < 25; index++)
            {
                double posX = transcenPotionCenter.x + avatar.getRandom().nextDouble() * 64 - 32;
                double posZ = transcenPotionCenter.z + avatar.getRandom().nextDouble() * 64 - 32;
                double posY = Math.max(transcenPotionCenter.y + 20, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(posX), (int) Math.floor(posZ)) + 32);
                ThrownPotion potion = TranscenHiddenEntities.newKillerPotion(world);
                potion.setOwner(avatar);
                potion.setItem(TranscenMod.KILLER_POTION.get().getDefaultInstance());
                potion.setPos(posX, posY, posZ);
                potion.setDeltaMovement(0, -1, 0);
                AvatarRessurectClass.transcenAddEntityDirect(world, potion);
            }
        }
        if (transcenArrowTicks > 0)
        {
            transcenArrowTicks--;
            AudioDongClass.transcenArrowTick(avatar);
            Vec3 forward = transcenParallel.normalize(), right = forward.cross(new Vec3(0, 1, 0));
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
                ((EntityTranscenArrowContractClass) arrow).transcenLaunch(origin, transcenParallel);
                AvatarRessurectClass.transcenAddEntityDirect(world, arrow);
            }
        }
    }
}
