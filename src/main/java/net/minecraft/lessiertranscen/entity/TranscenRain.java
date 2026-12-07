package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class TranscenRain {
    private long transcenNextPotion, transcenNextArrow;
    private int transcenPotionTicks, transcenArrowTicks;
    private Vec3 transcenParallel = Vec3.ZERO;
    private Vec3 transcenPotionCenter = Vec3.ZERO;

    public final void transcenTick(Zombie avatar, LivingEntity target) {
        if (!(avatar.level() instanceof ServerLevel world)) return;
        long now = world.getGameTime();
        if (target != null && TranscenCombat.enemy(target, avatar) && avatar.distanceToSqr(target) <= 512D * 512) {
            if (now >= transcenNextPotion) { transcenPotionTicks = 20; transcenNextPotion = now + 200; transcenPotionCenter = target.position(); }
            if (now >= transcenNextArrow) { transcenArrowTicks = 40; transcenNextArrow = now + 200; transcenParallel = target.getBoundingBox().getCenter().subtract(avatar.getEyePosition()).normalize().scale(10); }
        }
        if (transcenPotionTicks > 0) {
            transcenPotionTicks--;
            for (int i = 0; i < 25; i++) {
                double x = transcenPotionCenter.x + avatar.getRandom().nextDouble() * 64 - 32;
                double z = transcenPotionCenter.z + avatar.getRandom().nextDouble() * 64 - 32;
                double y = Math.max(transcenPotionCenter.y + 20, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 32);
                var potion = TranscenHiddenEntities.newKillerPotion(world);
                potion.setOwner(avatar);
                potion.setItem(TranscenMod.KILLER_POTION.get().getDefaultInstance());
                potion.setPos(x, y, z);
                potion.setDeltaMovement(0, -1, 0);
                TranscenAnchor.transcenAddEntityDirect(world, potion);
            }
        }
        if (transcenArrowTicks > 0) {
            transcenArrowTicks--;
            TranscenAudio.transcenArrowTick(avatar);
            Vec3 forward = transcenParallel.normalize(), right = forward.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < .0001) right = new Vec3(1, 0, 0);
            right = right.normalize();
            Vec3 up = right.cross(forward).normalize();
            for (int i = 0; i < 20; i++) {
                Vec3 origin = avatar.getEyePosition()
                        .subtract(forward.scale(avatar.getRandom().nextDouble() * 10))
                        .add(right.scale(avatar.getRandom().nextDouble() * 10 - 5))
                        .add(up.scale(avatar.getRandom().nextDouble() * 10 - 5));
                var arrow = TranscenHiddenEntities.newArrow(world);
                arrow.setOwner(avatar);
                ((TranscenArrowContract) arrow).transcenLaunch(origin, transcenParallel);
                TranscenAnchor.transcenAddEntityDirect(world, arrow);
            }
        }
    }
}
