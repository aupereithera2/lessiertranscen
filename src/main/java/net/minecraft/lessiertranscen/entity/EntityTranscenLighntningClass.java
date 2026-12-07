package net.minecraft.lessiertranscen.entity;

import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Pure JVM hidden lightning entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class EntityTranscenLighntningClass extends LightningBolt implements EntityTranscenLighningContract
{
    private final Set<UUID> struck = new HashSet<>();
    private LivingEntity attacker;
    private boolean transcenSpent;

    public EntityTranscenLighntningClass(EntityType<? extends LightningBolt> type, Level level)
    {
        super(type, level);
        setVisualOnly(true);
    }

    @Override
    public final void setAttacker(LivingEntity value)
    {
        attacker = value;
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        if (transcenSpent || level().isClientSide)
        {
            super.setRemoved(reason);
        }
    }

    @Override
    public final void transcenDiscard()
    {
        transcenSpent = true;
        super.setRemoved(RemovalReason.DISCARDED);
    }

    @Override
    public final void tick()
    {
        if (level().isClientSide)
        {
            AudioDongClass.transcenLightningEnter();
            try
            {
                super.tick();
            } finally
            {
                AudioDongClass.transcenLightningExit();
            }
        } else
        {
            super.tick();
        }
        if (!level().isClientSide && tickCount <= 3)
        {
            for (LivingEntity victim : level().getEntitiesOfClass(
                    LivingEntity.class,
                    new AABB(getX() - 3, getY() - 3, getZ() - 3, getX() + 3, getY() + 6, getZ() + 3)))
                    {
                if (victim == attacker || !struck.add(victim.getUUID()))
                {
                    continue;
                }
                victim.invulnerableTime = 0;
                AvatarAbsoluteDamageClass.apply(
                        victim,
                        AvatarAbsoluteDamageClass.source(level(), this, attacker),
                        AvatarAbsoluteDamageClass.lightning(AvatarAbsoluteDamageClass.currentHealth(victim)));
            }
        }
        if (!level().isClientSide && (life < 0 || tickCount > 20))
        {
            transcenSpent = true;
            super.setRemoved(RemovalReason.DISCARDED);
        }
    }
}
