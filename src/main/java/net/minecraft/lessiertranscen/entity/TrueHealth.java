package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import sun.misc.Unsafe;

/**
 * Pure-Unsafe true health slot access: reads and writes {@code SynchedEntityData$DataItem.value}
 * and {@code dirty} directly via cached field offsets with zero runtime reflection.
 */
public final class TrueHealth {
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final long ITEMS_OFFSET;
    private static final long VALUE_OFFSET;
    private static final long DIRTY_OFFSET;

    static {
        long itemsOff = -1L;
        long valueOff = -1L;
        long dirtyOff = -1L;
        for (Field f : SynchedEntityData.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && Int2ObjectMap.class.isAssignableFrom(f.getType())) {
                itemsOff = UNSAFE.objectFieldOffset(f);
                break;
            }
        }
        for (Field f : SynchedEntityData.DataItem.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (!Modifier.isFinal(f.getModifiers()) && f.getType() == Object.class && valueOff < 0L) {
                valueOff = UNSAFE.objectFieldOffset(f);
            } else if (f.getType() == boolean.class && dirtyOff < 0L) {
                dirtyOff = UNSAFE.objectFieldOffset(f);
            }
        }
        if (itemsOff < 0L || valueOff < 0L || dirtyOff < 0L) {
            throw new ExceptionInInitializerError("TrueHealth offsets unresolved");
        }
        ITEMS_OFFSET = itemsOff;
        VALUE_OFFSET = valueOff;
        DIRTY_OFFSET = dirtyOff;
    }

    private TrueHealth() {}

    @SuppressWarnings("unchecked")
    private static final Object item(LivingEntity entity) {
        Int2ObjectMap<Object> items = (Int2ObjectMap<Object>) UNSAFE.getObject(entity.getEntityData(), ITEMS_OFFSET);
        return items == null ? null : items.get(LivingEntity.DATA_HEALTH_ID.getId());
    }

    public static final float get(LivingEntity entity) {
        Object slot = item(entity);
        if (slot == null) return 0.0F;
        Object v = UNSAFE.getObject(slot, VALUE_OFFSET);
        return v instanceof Float f ? f : 0.0F;
    }

    public static final void set(LivingEntity entity, float health) {
        Object slot = item(entity);
        if (slot == null) return;
        UNSAFE.putObject(slot, VALUE_OFFSET, Float.valueOf(health));
        UNSAFE.putBoolean(slot, DIRTY_OFFSET, true);
    }
}
