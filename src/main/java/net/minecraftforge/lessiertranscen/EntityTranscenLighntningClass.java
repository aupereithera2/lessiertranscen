package net.minecraftforge.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Pure JVM hidden lightning entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class EntityTranscenLighntningClass extends LightningBolt
{
    @SuppressWarnings("unused")
    private static int __guard;

    static
    {
        rawLiveSlot();
    }

    private static final Object rawLiveSlot()
    {
        return "__LT_LIVE_OBJ_SLOT__";
    }

    private static final void verifyLiveSlot()
    {
        Object[] live = (Object[]) rawLiveSlot();
        if (live == null || live.length == 0 || !(live[0] instanceof Class))
        {
            throw new ClassCastException();
        }
    }

    { TranscenHiddenEntities.register(this, TranscenHiddenEntities.Kind.LIGHTNING); }

    private static final MethodHandle SUPER_SET_REMOVED = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setRemoved", "m_142467_", net.minecraft.world.entity.Entity.RemovalReason.class);

    private final Set<UUID> struck = new HashSet<>();
    private LivingEntity attacker;
    private boolean transcenSpent;

    private EntityTranscenLighntningClass(EntityType<? extends LightningBolt> type, Level level)
    {
        super(type, level);
        verifyLiveSlot();
        setVisualOnly(true);
    }

    private static final void setAttacker(LightningBolt base, LivingEntity value)
    {
        EntityTranscenLighntningClass self = (EntityTranscenLighntningClass) base;
        self.attacker = value;
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        if (transcenSpent || level().isClientSide)
        {
            super.setRemoved(reason);
        }
    }

    private static final void transcenDiscard(LightningBolt base) throws Throwable
    {
        EntityTranscenLighntningClass self = (EntityTranscenLighntningClass) base;
        self.transcenSpent = true;
        SUPER_SET_REMOVED.invokeExact(base, RemovalReason.DISCARDED);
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
