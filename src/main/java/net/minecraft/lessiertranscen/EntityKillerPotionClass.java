package net.minecraft.lessiertranscen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Pure JVM hidden killer potion entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class EntityKillerPotionClass extends ThrownPotion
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

    { TranscenHiddenEntities.register(this, TranscenHiddenEntities.Kind.KILLER_POTION); }

    private static final MethodHandle SUPER_SET_REMOVED = TranscenHiddenEntities.parentMethod(MethodHandles.lookup(), "setRemoved", "m_142467_", net.minecraft.world.entity.Entity.RemovalReason.class);

    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_IMPACTS = new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_CANDIDATES = new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_EXECUTIONS = new java.util.concurrent.atomic.LongAdder();
    private boolean transcenSpent;

    private EntityKillerPotionClass(EntityType<? extends ThrownPotion> type, Level level)
    {
        super(type, level);
        verifyLiveSlot();
    }

    @Override
    protected final Item getDefaultItem()
    {
        return TranscenMod.KILLER_POTION.get();
    }

    @Override
    public final void tick()
    {
        super.tick();
        if (!level().isClientSide && tickCount > 400)
        {
            transcenSpent = true;
            super.setRemoved(RemovalReason.DISCARDED);
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason)
    {
        if (transcenSpent || level().isClientSide)
        {
            super.setRemoved(reason);
        }
    }

    private static final void transcenDiscard(ThrownPotion base) throws Throwable
    {
        EntityKillerPotionClass self = (EntityKillerPotionClass) base;
        self.transcenSpent = true;
        SUPER_SET_REMOVED.invokeExact(base, RemovalReason.DISCARDED);
    }

    @Override
    protected final void onHit(HitResult hit)
    {
        if (level().isClientSide)
        {
            return;
        }
        Vec3 center = hit.getLocation();
        java.util.Set<Entity> victims = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Entity, Boolean>());
        if (hit instanceof EntityHitResult)
        {
            EntityHitResult direct = (EntityHitResult) hit;
            Entity entity = direct.getEntity();
            if (entity instanceof net.minecraftforge.entity.PartEntity<?>)
            {
                entity = ((net.minecraftforge.entity.PartEntity<?>) entity).getParent();
            }
            if (entity != null && entity != this && !TranscenHiddenEntities.isAnyOwnEntity(entity))
            {
                victims.add(entity);
            }
        }
        for (Entity target : level().getEntitiesOfClass(Entity.class, new AABB(center, center).inflate(4)))
        {
            if (target == this || TranscenHiddenEntities.isAnyOwnEntity(target))
            {
                continue;
            }
            if (target.getBoundingBox().distanceToSqr(center) <= 16)
            {
                victims.add(target);
            }
        }
        // Pure-whitelist lookup via JVM-level AvatarLevelDefenseClass (catches entities hidden from ServerLevel!)
        for (LivingEntity target : AvatarLevelDefenseClass.queryLiving(level(), center.x, center.y, center.z, 256.0D * 256.0D, null))
        {
            if (target.getBoundingBox().distanceToSqr(center) <= 16)
            {
                victims.add(target);
            }
        }
        int applied = 0;
        LivingEntity owner = getOwner() instanceof LivingEntity ? (LivingEntity) getOwner() : null;
        for (Entity target : victims)
        {
            if (TranscenHiddenEntities.isAvatar(target) || TranscenHiddenEntities.isAnyOwnEntity(target)
                    || AvatarAbsoluteDamageClass.transcenIgnored(target))
                    {
                continue;
            }
            if (target instanceof LivingEntity)
            {
                AvatarAbsoluteDamageClass.transcenExecute((LivingEntity) target, owner);
            } else
            {
                AvatarAbsoluteDamageClass.transcenExecuteEntity(target, owner);
            }
            applied++;
        }
        TRANSCEN_IMPACTS.increment();
        TRANSCEN_CANDIDATES.add(victims.size());
        TRANSCEN_EXECUTIONS.add(applied);
        if (net.minecraft.lessiertranscen.nativecore_AvatarDefense1.transcenDue("potion-impact-summary", 1_000_000_000L))
        {
            net.minecraft.lessiertranscen.nativecore_AvatarDefense1.transcenEvent("KILLER_SPLASH",
                    "impacts=" + TRANSCEN_IMPACTS.sumThenReset()
                            + " candidates=" + TRANSCEN_CANDIDATES.sumThenReset()
                            + " executionRequests=" + TRANSCEN_EXECUTIONS.sumThenReset()
                            + " lastPosition=" + center);
        }
        level().levelEvent(2002, blockPosition(),
                net.minecraft.world.item.alchemy.PotionUtils.getColor(net.minecraft.world.item.alchemy.Potions.HEALING));
        transcenSpent = true;
        super.setRemoved(RemovalReason.DISCARDED);
    }
}
