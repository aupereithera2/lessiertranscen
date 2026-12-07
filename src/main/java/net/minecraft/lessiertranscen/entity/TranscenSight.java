package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.phys.AABB;
import sun.misc.Unsafe;

/**
 * Identity-bound level/storage registry and query projections.
 * Never wraps {@link LevelEntityGetter} in a foreign proxy class: keeps vanilla
 * {@link LevelEntityGetterAdapter} intact while all getter call sites are rewritten
 * directly to {@link TranscenSightCalls}.
 */
public final class TranscenSight {
    private static final Map<Object, Level> TRANSCEN_CONTEXT = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, EntityLookup<?>> TRANSCEN_LOOKUPS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, EntitySectionStorage<?>> TRANSCEN_SECTIONS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Set<Level> TRANSCEN_LEVELS = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    private static final ClassValue<long[]> FOREIGN_CONTEXT_OFFSETS = new ClassValue<>() {
        @Override
        protected final long[] computeValue(Class<?> cls) {
            Unsafe unsafe = AliceHotSpot.unsafe();
            List<Long> offs = new ArrayList<>();
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    Class<?> ft = f.getType();
                    if (Level.class.isAssignableFrom(ft)
                            || LevelEntityGetter.class.isAssignableFrom(ft)
                            || EntityLookup.class.isAssignableFrom(ft)
                            || EntitySectionStorage.class.isAssignableFrom(ft)
                            || PersistentEntitySectionManager.class.isAssignableFrom(ft)
                            || TransientEntitySectionManager.class.isAssignableFrom(ft)
                            || ft == Object.class) {
                        try {
                            offs.add(unsafe.objectFieldOffset(f));
                        } catch (Throwable ignored) {}
                    }
                }
            }
            long[] arr = new long[offs.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = offs.get(i);
            return arr;
        }
    };

    private TranscenSight() {}

    public static final void transcenBind(Level level, LevelEntityGetter<?> getter) {
        if (level == null) {
            return;
        }
        if (!TRANSCEN_CONTEXT.containsKey(level)) {
            net.minecraft.lessiertranscen.boot.TranscenKlassGuard.registerLevel(level);
            TRANSCEN_LEVELS.add(level);
            TRANSCEN_CONTEXT.put(level, level);
            EntityLookup<?> directLookup = transcenDirectLookup(level);
            EntitySectionStorage<?> directSections = transcenDirectSections(level);
            if (directLookup != null) {
                TRANSCEN_CONTEXT.put(directLookup, level);
                TRANSCEN_LOOKUPS.put(level, directLookup);
            }
            if (directSections != null) {
                TRANSCEN_CONTEXT.put(directSections, level);
                TRANSCEN_SECTIONS.put(level, directSections);
            }
            Unsafe unsafe = AliceHotSpot.unsafe();
            for (Class<?> c = level.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                if (!c.getName().startsWith("net.minecraft.")) {
                    continue;
                }
                for (Field field : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())
                            && (PersistentEntitySectionManager.class.isAssignableFrom(field.getType())
                            || TransientEntitySectionManager.class.isAssignableFrom(field.getType()))) {
                        Object manager = unsafe.getObject(level, unsafe.objectFieldOffset(field));
                        if (manager != null) {
                            TRANSCEN_CONTEXT.put(manager, level);
                        }
                    }
                }
            }
        }
        if (getter == null) {
            return;
        }
        if (TRANSCEN_CONTEXT.get(getter) == level && TRANSCEN_LOOKUPS.containsKey(getter)) {
            return;
        }
        TRANSCEN_CONTEXT.put(getter, level);
        EntityLookup<?> lookup = null;
        EntitySectionStorage<?> sections = null;
        if (getter instanceof LevelEntityGetterAdapter<?> adapter) {
            lookup = adapter.visibleEntities;
            sections = adapter.sectionStorage;
        } else {
            Unsafe unsafe = AliceHotSpot.unsafe();
            for (Class<?> c = getter.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                if (!c.getName().startsWith("net.minecraft.")) {
                    continue;
                }
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    if (lookup == null && EntityLookup.class.isAssignableFrom(field.getType())) {
                        Object found = unsafe.getObject(getter, unsafe.objectFieldOffset(field));
                        if (found instanceof EntityLookup<?> foundLookup) {
                            lookup = foundLookup;
                        }
                    } else if (sections == null && EntitySectionStorage.class.isAssignableFrom(field.getType())) {
                        Object found = unsafe.getObject(getter, unsafe.objectFieldOffset(field));
                        if (found instanceof EntitySectionStorage<?> foundSections) {
                            sections = foundSections;
                        }
                    }
                }
            }
        }
        if (lookup == null) {
            lookup = transcenDirectLookup(level);
        }
        if (sections == null) {
            sections = transcenDirectSections(level);
        }
        if (lookup != null) {
            TRANSCEN_CONTEXT.put(lookup, level);
            TRANSCEN_LOOKUPS.put(getter, lookup);
        }
        if (sections != null) {
            TRANSCEN_CONTEXT.put(sections, level);
            TRANSCEN_SECTIONS.put(getter, sections);
        }
    }

    public static final void transcenClear(Level level) {
        TRANSCEN_LEVELS.remove(level);
        synchronized (TRANSCEN_CONTEXT) {
            TRANSCEN_CONTEXT.values().removeIf(v -> v == level);
        }
        synchronized (TRANSCEN_LOOKUPS) {
            TRANSCEN_LOOKUPS.entrySet().removeIf(entry -> entry.getKey() == level || TRANSCEN_CONTEXT.get(entry.getKey()) == null);
        }
        synchronized (TRANSCEN_SECTIONS) {
            TRANSCEN_SECTIONS.entrySet().removeIf(entry -> entry.getKey() == level || TRANSCEN_CONTEXT.get(entry.getKey()) == null);
        }
    }

    public static final Level transcenWorld(Object context) {
        if (context == null) {
            return null;
        }
        if (context instanceof Level level) {
            return level;
        }
        Level direct = TRANSCEN_CONTEXT.get(context);
        if (direct != null) {
            return direct;
        }
        if (context instanceof LevelEntityGetterAdapter<?> adapter) {
            if (adapter.visibleEntities != null) {
                Level fromLookup = TRANSCEN_CONTEXT.get(adapter.visibleEntities);
                if (fromLookup != null) {
                    TRANSCEN_CONTEXT.put(context, fromLookup);
                    return fromLookup;
                }
            }
            if (adapter.sectionStorage != null) {
                Level fromSections = TRANSCEN_CONTEXT.get(adapter.sectionStorage);
                if (fromSections != null) {
                    TRANSCEN_CONTEXT.put(context, fromSections);
                    return fromSections;
                }
            }
        }
        Level fromFields = transcenScanContext(context, 2);
        if (fromFields != null) {
            TRANSCEN_CONTEXT.put(context, fromFields);
            return fromFields;
        }
        if (context instanceof LevelEntityGetter<?> || context instanceof EntityLookup<?> || context instanceof EntitySectionStorage<?>) {
            Level matched = transcenMatchActiveLevel(context);
            if (matched != null) {
                TRANSCEN_CONTEXT.put(context, matched);
                return matched;
            }
        }
        return null;
    }

    private static final Level transcenScanContext(Object obj, int depth) {
        if (obj == null || depth <= 0) return null;
        Unsafe unsafe = AliceHotSpot.unsafe();
        for (long off : FOREIGN_CONTEXT_OFFSETS.get(obj.getClass())) {
            Object val = unsafe.getObject(obj, off);
            if (val == null || val == obj) continue;
            if (val instanceof Level lvl) return lvl;
            Level known = TRANSCEN_CONTEXT.get(val);
            if (known != null) return known;
            if (val instanceof LevelEntityGetterAdapter<?> adapter) {
                if (adapter.visibleEntities != null) {
                    Level k = TRANSCEN_CONTEXT.get(adapter.visibleEntities);
                    if (k != null) return k;
                }
                if (adapter.sectionStorage != null) {
                    Level k = TRANSCEN_CONTEXT.get(adapter.sectionStorage);
                    if (k != null) return k;
                }
            }
            if (depth > 1 && (val instanceof LevelEntityGetter<?> || val instanceof PersistentEntitySectionManager<?> || val instanceof TransientEntitySectionManager<?>)) {
                Level deeper = transcenScanContext(val, depth - 1);
                if (deeper != null) return deeper;
            }
        }
        return null;
    }

    private static final Level transcenMatchActiveLevel(Object context) {
        List<Level> levels;
        synchronized (TRANSCEN_LEVELS) {
            if (TRANSCEN_LEVELS.isEmpty()) return null;
            levels = new ArrayList<>(TRANSCEN_LEVELS);
        }
        for (Level lvl : levels) {
            if (lvl == null) continue;
            if (context == transcenDirectLookup(lvl) || context == transcenDirectSections(lvl)) return lvl;
            try {
                if (lvl.getEntities() == context) return lvl;
            } catch (Throwable ignored) {}
        }
        if (levels.size() == 1) return levels.get(0);
        return null;
    }

    static final EntityLookup<?> transcenDirectLookup(Level level) {
        if (level instanceof ServerLevel server) {
            return server.entityManager == null ? null : server.entityManager.visibleEntityStorage;
        }
        if (level != null && level.isClientSide) {
            return net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenClientLookup(level);
        }
        return null;
    }

    static final EntitySectionStorage<?> transcenDirectSections(Level level) {
        if (level instanceof ServerLevel server) {
            return server.entityManager == null ? null : server.entityManager.sectionStorage;
        }
        if (level != null && level.isClientSide) {
            return net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenClientSections(level);
        }
        return null;
    }

    static final EntityLookup<?> transcenLookup(Object context) {
        if (context == null) {
            return null;
        }
        if (context instanceof EntityLookup<?> lookup) {
            return lookup;
        }
        if (context instanceof LevelEntityGetterAdapter<?> adapter && adapter.visibleEntities != null) {
            return adapter.visibleEntities;
        }
        EntityLookup<?> cached = TRANSCEN_LOOKUPS.get(context);
        if (cached != null) {
            return cached;
        }
        Level level = transcenWorld(context);
        return level == null ? null : transcenDirectLookup(level);
    }

    static final EntitySectionStorage<?> transcenSections(Object context) {
        if (context == null) {
            return null;
        }
        if (context instanceof EntitySectionStorage<?> storage) {
            return storage;
        }
        if (context instanceof LevelEntityGetterAdapter<?> adapter && adapter.sectionStorage != null) {
            return adapter.sectionStorage;
        }
        EntitySectionStorage<?> cached = TRANSCEN_SECTIONS.get(context);
        if (cached != null) {
            return cached;
        }
        Level level = transcenWorld(context);
        return level == null ? null : transcenDirectSections(level);
    }

    static final List<Zombie> transcenAvatars(Object context) {
        return TranscenPresence.transcenAll(transcenWorld(context));
    }

    public static final EntityAccess transcenId(EntityAccess original, Object context, int id) {
        for (var avatar : transcenAvatars(context)) {
            if (TranscenAnchor.transcenKey(avatar) == id) {
                return avatar;
            }
        }
        return original;
    }

    public static final EntityAccess transcenUuid(EntityAccess original, Object context, UUID id) {
        if (id != null) {
            for (var avatar : transcenAvatars(context)) {
                if (id.equals(TranscenAnchor.transcenSign(avatar))) {
                    return avatar;
                }
            }
        }
        return original;
    }

    public static final Iterable<EntityAccess> transcenIterable(Iterable<? extends EntityAccess> original, Object context) {
        var retained = transcenAvatars(context);
        return () -> new Iterator<>() {
            private final Iterator<Zombie> protectedIterator = retained.iterator();
            private final Iterator<? extends EntityAccess> ordinary = original == null ? Collections.emptyIterator() : original.iterator();
            private EntityAccess next;

            @Override
            public final boolean hasNext() {
                if (next != null) {
                    return true;
                }
                if (protectedIterator.hasNext()) {
                    next = protectedIterator.next();
                    return true;
                }
                while (ordinary.hasNext()) {
                    var entity = ordinary.next();
                    if (entity != null && !retained.contains(entity)) {
                        next = entity;
                        return true;
                    }
                }
                return false;
            }

            @Override
            public final EntityAccess next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                var result = next;
                next = null;
                return result;
            }
        };
    }

    /**
     * Records identity association for {@code level <-> getter <-> lookup <-> sections} and returns
     * {@code original} unwrapped so callers and third-party mods see the authentic vanilla adapter.
     */
    public static final LevelEntityGetter<?> transcenView(LevelEntityGetter<?> original, Object context) {
        Level level = transcenWorld(context);
        if (level != null) {
            transcenBind(level, original);
        }
        return original;
    }

    private static final Iterable<? extends EntityAccess> transcenContents(Object context) {
        EntityLookup<?> lookup = transcenLookup(context);
        if (lookup != null) {
            return lookup.byId.values();
        }
        if (context instanceof LevelEntityGetter<?> getter) {
            return getter.getAll();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    public static final void transcenTyped(Object context, EntityTypeTest test, AABB bounds, AbortableIterationConsumer consumer) {
        for (EntityAccess entity : transcenIterable(transcenContents(context), context)) {
            if (bounds != null && !entity.getBoundingBox().intersects(bounds)) {
                continue;
            }
            Object cast = test.tryCast(entity);
            if (cast != null && consumer.accept(cast).shouldAbort()) {
                return;
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static final void transcenBounded(Object context, AABB bounds, Consumer consumer) {
        for (EntityAccess entity : transcenIterable(transcenContents(context), context)) {
            if (entity.getBoundingBox().intersects(bounds)) {
                consumer.accept(entity);
            }
        }
    }

    public static final int transcenCount(Object context) {
        int count = 0;
        for (var ignored : transcenIterable(transcenContents(context), context)) {
            count++;
        }
        return count;
    }
}
