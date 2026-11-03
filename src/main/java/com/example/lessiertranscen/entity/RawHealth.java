package com.example.lessiertranscen.entity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;

/**
 * Lowest-level health access: reads and writes {@code SynchedEntityData$DataItem.value} directly,
 * below {@code Entity#setHealth} and below {@code SynchedEntityData#set}.
 *
 * <p>1.12.2's coremod did the same thing - its raw-health helper opened
 * {@code EntityDataManager.entries} and the {@code DataEntry.value} field, precisely so that the
 * getHealth clamp could not feed back into a write.
 *
 * <p>The field and method names are looked up by shape, not by name, because production jars rename
 * every vanilla member to SRG names. {@code DataItem.value} is the only non-final {@code Object}
 * field in {@code DataItem}, and {@code SynchedEntityData.itemsById} is the only
 * {@code Int2ObjectMap}.
 */
public final class RawHealth {
   private RawHealth() {
   }

   private static final Field ITEMS;
   private static final Field VALUE;
   private static final Method SET_DIRTY;

   static {
      try {
         Field items = null;
         for (Field f : SynchedEntityData.class.getDeclaredFields()) {
            if (it.unimi.dsi.fastutil.ints.Int2ObjectMap.class.isAssignableFrom(f.getType())) {
               items = f;
               break;
            }
         }
         if (items == null) {
            throw new IllegalStateException("SynchedEntityData has no Int2ObjectMap field");
         }
         items.setAccessible(true);
         ITEMS = items;

         Field value = null;
         for (Field f : SynchedEntityData.DataItem.class.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isFinal(f.getModifiers()) && f.getType() == Object.class) {
               value = f;
               break;
            }
         }
         if (value == null) {
            throw new IllegalStateException("DataItem has no non-final Object field");
         }
         value.setAccessible(true);
         VALUE = value;

         Method dirty = null;
         for (Method m : SynchedEntityData.DataItem.class.getDeclaredMethods()) {
            if (m.getReturnType() == void.class && m.getParameterCount() == 1
                  && m.getParameterTypes()[0] == boolean.class) {
               dirty = m;
               break;
            }
         }
         if (dirty == null) {
            throw new IllegalStateException("DataItem has no setDirty(boolean)");
         }
         dirty.setAccessible(true);
         SET_DIRTY = dirty;
      } catch (Exception e) {
         throw new ExceptionInInitializerError(e);
      }
   }

   @SuppressWarnings("unchecked")
   private static Object item(LivingEntity entity) {
      try {
         Object items = ITEMS.get(entity.getEntityData());
         return ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<Object>)items)
               .get(LivingEntity.DATA_HEALTH_ID.getId());
      } catch (IllegalAccessException e) {
         throw new IllegalStateException("raw health slot lookup failed", e);
      }
   }

   /** The raw value in the health slot, ignoring the {@code getHealth()} clamp. */
   public static float get(LivingEntity entity) {
      try {
         Object item = item(entity);
         return item == null ? 0.0F : ((Float)VALUE.get(item));
      } catch (IllegalAccessException e) {
         throw new IllegalStateException("raw health read failed", e);
      }
   }

   /** Writes the raw value into the health slot; marks the item dirty so the vanilla sync still runs. */
   public static void set(LivingEntity entity, float health) {
      try {
         Object item = item(entity);
         if (item == null) {
            return;
         }
         VALUE.set(item, health);
         SET_DIRTY.invoke(item, true);
      } catch (IllegalAccessException | java.lang.reflect.InvocationTargetException e) {
         throw new IllegalStateException("raw health write failed", e);
      }
   }
}
