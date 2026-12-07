package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Pure JVM hidden killer potion entity defined via JNA {@code JVM_LookupDefineClass}. */
public final class TranscenKillerPotionHidden extends ThrownPotion implements TranscenKillerPotionContract {
    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_IMPACTS = new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_CANDIDATES = new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder TRANSCEN_EXECUTIONS = new java.util.concurrent.atomic.LongAdder();
    private boolean transcenSpent;

    public TranscenKillerPotionHidden(EntityType<? extends ThrownPotion> type, Level level) {
        super(type, level);
    }

    @Override
    protected final Item getDefaultItem() {
        return TranscenMod.KILLER_POTION.get();
    }

    @Override
    public final void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > 400) {
            transcenSpent = true;
            super.setRemoved(RemovalReason.DISCARDED);
        }
    }

    @Override
    public final void setRemoved(RemovalReason reason) {
        if (transcenSpent || level().isClientSide) {
            super.setRemoved(reason);
        }
    }

    @Override
    protected final void onHit(HitResult hit) {
        if (level().isClientSide) {
            return;
        }
        var center = hit.getLocation();
        java.util.Set<Entity> victims = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        if (hit instanceof EntityHitResult direct) {
            Entity entity = direct.getEntity();
            if (entity instanceof net.minecraftforge.entity.PartEntity<?> part) {
                entity = part.getParent();
            }
            if (entity != null && entity != this && !TranscenHiddenEntities.isAnyOwnEntity(entity)) {
                victims.add(entity);
            }
        }
        for (var target : level().getEntitiesOfClass(Entity.class, new AABB(center, center).inflate(4))) {
            if (target == this || TranscenHiddenEntities.isAnyOwnEntity(target)) {
                continue;
            }
            if (target.getBoundingBox().distanceToSqr(center) <= 16) {
                victims.add(target);
            }
        }
        // Pure-whitelist lookup via JVM-level TranscenLivingIndex (catches entities hidden from ServerLevel!)
        for (var target : TranscenLivingIndex.queryLiving(level(), center.x, center.y, center.z, 256.0D * 256.0D, null)) {
            if (target.getBoundingBox().distanceToSqr(center) <= 16) {
                victims.add(target);
            }
        }
        int applied = 0;
        LivingEntity owner = getOwner() instanceof LivingEntity living ? living : null;
        for (var target : victims) {
            if (target instanceof TranscenAvatarContract || TranscenHiddenEntities.isAnyOwnEntity(target)
                    || TranscenDamage.transcenIgnored(target)) {
                continue;
            }
            if (target instanceof LivingEntity livingTarget) {
                TranscenDamage.transcenExecute(livingTarget, owner);
            } else {
                TranscenDamage.transcenExecuteEntity(target, owner);
            }
            applied++;
        }
        TRANSCEN_IMPACTS.increment();
        TRANSCEN_CANDIDATES.add(victims.size());
        TRANSCEN_EXECUTIONS.add(applied);
        if (net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenDue("potion-impact-summary", 1_000_000_000L)) {
            net.minecraft.lessiertranscen.nativecore.TranscenDefense.transcenEvent("KILLER_SPLASH",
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
