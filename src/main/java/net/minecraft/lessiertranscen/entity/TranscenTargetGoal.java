package net.minecraft.lessiertranscen.entity;

import java.util.EnumSet;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;

/** Proactive nearest-target selection within 512m, excluding avatars and protected player modes. */
public final class TranscenTargetGoal extends Goal {
    private final Zombie transcenAvatar;
    private final TranscenAvatarContract transcenContract;

    public TranscenTargetGoal(Zombie avatar) {
        transcenAvatar = avatar;
        transcenContract = (TranscenAvatarContract) avatar;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    public final boolean canUse() { return true; }
    public final boolean requiresUpdateEveryTick() { return true; }

    public final void tick() {
        if (transcenContract.transcenManifested()) { transcenAvatar.setTarget(null); return; }
        LivingEntity current = transcenAvatar.getTarget();
        if (current != null && TranscenCombat.enemy(current, transcenAvatar) && transcenAvatar.level().getEntity(current.getId()) == current && transcenAvatar.distanceToSqr(current) <= 512D * 512) return;
        LivingEntity candidate = transcenAvatar.getLastHurtByMob();
        if (candidate == null || !TranscenCombat.enemy(candidate, transcenAvatar) || transcenAvatar.distanceToSqr(candidate) > 512D * 512) candidate = null;
        double distance = candidate == null ? Double.MAX_VALUE : transcenAvatar.distanceToSqr(candidate);
        for (LivingEntity mob : transcenAvatar.level().getEntitiesOfClass(LivingEntity.class, transcenAvatar.getBoundingBox().inflate(512), e -> TranscenCombat.enemy(e, transcenAvatar) && transcenAvatar.distanceToSqr(e) <= 512D * 512)) {
            double next = transcenAvatar.distanceToSqr(mob);
            if (next < distance) { candidate = mob; distance = next; }
        }
        transcenAvatar.setTarget(candidate);
    }
}
