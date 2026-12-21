package net.minecraftforge.lessiertranscen;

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

/**
 * Identity-bound level/storage registry and query projections.
 * Never wraps {@link LevelEntityGetter} in a foreign proxy class: keeps vanilla
 * {@link LevelEntityGetterAdapter} intact while all getter call sites are rewritten
 * directly to {@link AvatarLevelDefenseClass}.
 */
public final class AvatarEntityGetterClass
{
    private static final Map<Object, Level> TRANSCEN_CONTEXT = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, EntityLookup<?>> TRANSCEN_LOOKUPS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, EntitySectionStorage<?>> TRANSCEN_SECTIONS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Object LEVELS_LOCK = new Object();
    static volatile int LEVEL_ARRAY_REV = 2;
    private static volatile Level[] LEVEL_ARRAY = new Level[0];

    static
    {
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_CONTEXT);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_LOOKUPS);
        TranscenHolderProtect.registerProtectedContainer(TRANSCEN_SECTIONS);
    }

    private static final ClassValue<long[]> FOREIGN_CONTEXT_OFFSETS = new ClassValue<>()
    {
        @Override
        protected final long[] computeValue(Class<?> cls)
        {
            List<Long> offsets = new ArrayList<Long>();
            for (Class<?> current = cls; current != null && current != Object.class; current = current.getSuperclass())
            {
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(current))
                {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> fieldType = field.getType();
                    if (Level.class.isAssignableFrom(fieldType)
                            || LevelEntityGetter.class.isAssignableFrom(fieldType)
                            || EntityLookup.class.isAssignableFrom(fieldType)
                            || EntitySectionStorage.class.isAssignableFrom(fieldType)
                            || PersistentEntitySectionManager.class.isAssignableFrom(fieldType)
                            || TransientEntitySectionManager.class.isAssignableFrom(fieldType)
                            || fieldType == Object.class)
                            {
                        try
                        {
                            offsets.add(boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                        } catch (Throwable ignored)
                        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityGetterClass.java:51", ignored); }
                    }
                }
            }
            long[] result = new long[offsets.size()];
            for (int index = 0; index < result.length; index++) result[index] = offsets.get(index);
            return result;
        }
    };

    private AvatarEntityGetterClass()
    {}

    static final void transcenBind(Level level, LevelEntityGetter<?> getter)
    {
        if (level == null)
        {
            return;
        }
        if (!TRANSCEN_CONTEXT.containsKey(level))
        {
            net.minecraftforge.lessiertranscen.boot_KlassptrAvatarClass.registerLevel(level);
            synchronized (LEVELS_LOCK)
            {
                Level[] cur = LEVEL_ARRAY;
                boolean found = false;
                for (int i = 0; i < cur.length; i++)
                {
                    if (cur[i] == level) { found = true; break; }
                }
                if (!found)
                {
                    int seq = LEVEL_ARRAY_REV;
                    LEVEL_ARRAY_REV = seq + 1;
                    Level[] next = Arrays.copyOf(cur, cur.length + 1);
                    next[cur.length] = level;
                    TranscenHolderProtect.registerProtectedArray(next);
                    LEVEL_ARRAY = next;
                    LEVEL_ARRAY_REV = seq + 2;
                }
            }
            TRANSCEN_CONTEXT.put(level, level);
            EntityLookup<?> directLookup = transcenDirectLookup(level);
            EntitySectionStorage<?> directSections = transcenDirectSections(level);
            if (directLookup != null)
            {
                TRANSCEN_CONTEXT.put(directLookup, level);
                TRANSCEN_LOOKUPS.put(level, directLookup);
            }
            if (directSections != null)
            {
                TRANSCEN_CONTEXT.put(directSections, level);
                TRANSCEN_SECTIONS.put(level, directSections);
            }
            for (Class<?> current = level.getClass(); current != null && current != Object.class; current = current.getSuperclass())
            {
                if (!InterceptedWhitelist.isMinecraft(current))
                {
                    continue;
                }
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(current))
                {
                    if (!Modifier.isStatic(field.getModifiers())
                            && (PersistentEntitySectionManager.class.isAssignableFrom(field.getType())
                            || TransientEntitySectionManager.class.isAssignableFrom(field.getType())))
                            {
                        Object manager = boot_AliceHotSpot.UNSAFE.getReference(level, boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                        if (manager != null)
                        {
                            TRANSCEN_CONTEXT.put(manager, level);
                        }
                    }
                }
            }
        }
        if (getter == null)
        {
            return;
        }
        if (TRANSCEN_CONTEXT.get(getter) == level && TRANSCEN_LOOKUPS.containsKey(getter))
        {
            return;
        }
        TRANSCEN_CONTEXT.put(getter, level);
        EntityLookup<?> lookup = null;
        EntitySectionStorage<?> sections = null;
        if (getter instanceof LevelEntityGetterAdapter<?>)
        {
            LevelEntityGetterAdapter<?> adapter = (LevelEntityGetterAdapter<?>) getter;
            lookup = adapter.visibleEntities;
            sections = adapter.sectionStorage;
        } else
        {
            for (Class<?> current = getter.getClass(); current != null && current != Object.class; current = current.getSuperclass())
            {
                if (!InterceptedWhitelist.isMinecraft(current))
                {
                    continue;
                }
                for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(current))
                {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    if (lookup == null && EntityLookup.class.isAssignableFrom(field.getType()))
                    {
                        Object found = boot_AliceHotSpot.UNSAFE.getReference(getter, boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                        if (found instanceof EntityLookup<?>)
                        {
                            lookup = (EntityLookup<?>) found;
                        }
                    } else if (sections == null && EntitySectionStorage.class.isAssignableFrom(field.getType()))
                    {
                        Object found = boot_AliceHotSpot.UNSAFE.getReference(getter, boot_AliceHotSpot.UNSAFE.objectFieldOffset(field));
                        if (found instanceof EntitySectionStorage<?>)
                        {
                            sections = (EntitySectionStorage<?>) found;
                        }
                    }
                }
            }
        }
        if (lookup == null)
        {
            lookup = transcenDirectLookup(level);
        }
        if (sections == null)
        {
            sections = transcenDirectSections(level);
        }
        if (lookup != null)
        {
            TRANSCEN_CONTEXT.put(lookup, level);
            TRANSCEN_LOOKUPS.put(getter, lookup);
        }
        if (sections != null)
        {
            TRANSCEN_CONTEXT.put(sections, level);
            TRANSCEN_SECTIONS.put(getter, sections);
        }
    }

    static final void transcenClear(Level level)
    {
        synchronized (LEVELS_LOCK)
        {
            Level[] cur = LEVEL_ARRAY;
            int kept = 0;
            for (int i = 0; i < cur.length; i++)
            {
                if (cur[i] != null && cur[i] != level) kept++;
            }
            if (kept != cur.length)
            {
                int seq = LEVEL_ARRAY_REV;
                LEVEL_ARRAY_REV = seq + 1;
                if (kept == 0)
                {
                    LEVEL_ARRAY = new Level[0];
                } else
                {
                    Level[] next = new Level[kept];
                    int p = 0;
                    for (int i = 0; i < cur.length; i++)
                    {
                        if (cur[i] != null && cur[i] != level) next[p++] = cur[i];
                    }
                    TranscenHolderProtect.registerProtectedArray(next);
                    LEVEL_ARRAY = next;
                }
                LEVEL_ARRAY_REV = seq + 2;
            }
        }
        synchronized (TRANSCEN_CONTEXT)
        {
            for (Iterator<Level> iterator = TRANSCEN_CONTEXT.values().iterator(); iterator.hasNext(); )
            {
                if (iterator.next() == level)
                {
                    iterator.remove();
                }
            }
        }
        synchronized (TRANSCEN_LOOKUPS)
        {
            for (Iterator<Map.Entry<Object, EntityLookup<?>>> iterator = TRANSCEN_LOOKUPS.entrySet().iterator(); iterator.hasNext(); )
            {
                Map.Entry<Object, EntityLookup<?>> entry = iterator.next();
                if (entry.getKey() == level || TRANSCEN_CONTEXT.get(entry.getKey()) == null)
                {
                    iterator.remove();
                }
            }
        }
        synchronized (TRANSCEN_SECTIONS)
        {
            for (Iterator<Map.Entry<Object, EntitySectionStorage<?>>> iterator = TRANSCEN_SECTIONS.entrySet().iterator(); iterator.hasNext(); )
            {
                Map.Entry<Object, EntitySectionStorage<?>> entry = iterator.next();
                if (entry.getKey() == level || TRANSCEN_CONTEXT.get(entry.getKey()) == null)
                {
                    iterator.remove();
                }
            }
        }
    }

    private static final Level transcenWorld(Object context)
    {
        if (context == null)
        {
            return null;
        }
        if (context instanceof Level)
        {
            return (Level) context;
        }
        Level fromThreadLocal = AvatarLevelDefenseClass.resolveThreadLocalLevel(context);
        if (fromThreadLocal != null) {
            return fromThreadLocal;
        }
        Level direct = TRANSCEN_CONTEXT.get(context);
        if (direct != null)
        {
            return direct;
        }
        if (context instanceof LevelEntityGetterAdapter<?>)
        {
            LevelEntityGetterAdapter<?> adapter = (LevelEntityGetterAdapter<?>) context;
            if (adapter.visibleEntities != null)
            {
                Level fromLookup = TRANSCEN_CONTEXT.get(adapter.visibleEntities);
                if (fromLookup != null)
                {
                    TRANSCEN_CONTEXT.put(context, fromLookup);
                    return fromLookup;
                }
            }
            if (adapter.sectionStorage != null)
            {
                Level fromSections = TRANSCEN_CONTEXT.get(adapter.sectionStorage);
                if (fromSections != null)
                {
                    TRANSCEN_CONTEXT.put(context, fromSections);
                    return fromSections;
                }
            }
        }
        Level fromFields = transcenScanContext(context, 2);
        if (fromFields != null)
        {
            TRANSCEN_CONTEXT.put(context, fromFields);
            return fromFields;
        }
        if (context instanceof LevelEntityGetter<?> || context instanceof EntityLookup<?> || context instanceof EntitySectionStorage<?>)
        {
            Level matched = transcenMatchActiveLevel(context);
            if (matched != null)
            {
                TRANSCEN_CONTEXT.put(context, matched);
                return matched;
            }
        }
        return null;
    }

    private static final Level transcenScanContext(Object obj, int depth)
    {
        if (obj == null || depth <= 0) return null;
        for (long off : FOREIGN_CONTEXT_OFFSETS.get(obj.getClass()))
        {
            Object val = boot_AliceHotSpot.UNSAFE.getReference(obj, off);
            if (val == null || val == obj) continue;
            if (val instanceof Level) return (Level) val;
            Level known = TRANSCEN_CONTEXT.get(val);
            if (known != null) return known;
            if (val instanceof LevelEntityGetterAdapter<?>)
            {
                LevelEntityGetterAdapter<?> adapter = (LevelEntityGetterAdapter<?>) val;
                if (adapter.visibleEntities != null)
                {
                    Level resolved = TRANSCEN_CONTEXT.get(adapter.visibleEntities);
                    if (resolved != null) return resolved;
                }
                if (adapter.sectionStorage != null)
                {
                    Level resolved = TRANSCEN_CONTEXT.get(adapter.sectionStorage);
                    if (resolved != null) return resolved;
                }
            }
            if (depth > 1 && (val instanceof LevelEntityGetter<?> || val instanceof PersistentEntitySectionManager<?> || val instanceof TransientEntitySectionManager<?>))
            {
                Level deeper = transcenScanContext(val, depth - 1);
                if (deeper != null) return deeper;
            }
        }
        return null;
    }

    private static final Level transcenMatchActiveLevel(Object context) {
        Level[] snap = LEVEL_ARRAY;
        List<Level> levels = new ArrayList<Level>(snap.length);
        for (int i = 0; i < snap.length; i++) {
            if (snap[i] != null) {
                levels.add(snap[i]);
            }
        }
        if (levels.isEmpty()) {
            try {
                net.minecraft.server.MinecraftServer srv = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                if (srv != null) {
                    for (ServerLevel sl : srv.getAllLevels()) {
                        if (sl != null) {
                            levels.add(sl);
                        }
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityGetterClass.java:318", ignored); 
            }
        }
        if (levels.isEmpty()) {
            return null;
        }
        for (int i = 0; i < levels.size(); i++) {
            Level lvl = levels.get(i);
            if (lvl == null) {
                continue;
            }
            if (context == transcenDirectLookup(lvl) || context == transcenDirectSections(lvl)) {
                return lvl;
            }
            try {
                if (lvl.getEntities() == context) {
                    return lvl;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AvatarEntityGetterClass.java:336", ignored); 
            }
        }
        if (levels.size() == 1) {
            return levels.get(0);
        }
        return null;
    }

    static final EntityLookup<?> transcenDirectLookup(Level level)
    {
        if (level instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) level;
            return server.entityManager == null ? null : server.entityManager.visibleEntityStorage;
        }
        if (level != null && level.isClientSide)
        {
            return net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenClientLookup(level);
        }
        return null;
    }

    static final EntitySectionStorage<?> transcenDirectSections(Level level)
    {
        if (level instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) level;
            return server.entityManager == null ? null : server.entityManager.sectionStorage;
        }
        if (level != null && level.isClientSide)
        {
            return net.minecraftforge.lessiertranscen.ClientDefenseAvatar.transcenClientSections(level);
        }
        return null;
    }

    static final EntityLookup<?> transcenLookup(Object context)
    {
        if (context == null)
        {
            return null;
        }
        if (context instanceof EntityLookup<?>)
        {
            return (EntityLookup<?>) context;
        }
        if (context instanceof LevelEntityGetterAdapter<?>)
        {
            LevelEntityGetterAdapter<?> adapter = (LevelEntityGetterAdapter<?>) context;
            if (adapter.visibleEntities != null)
            {
                return adapter.visibleEntities;
            }
        }
        EntityLookup<?> cached = TRANSCEN_LOOKUPS.get(context);
        if (cached != null)
        {
            return cached;
        }
        Level level = transcenWorld(context);
        return level == null ? null : transcenDirectLookup(level);
    }

    static final EntitySectionStorage<?> transcenSections(Object context)
    {
        if (context == null)
        {
            return null;
        }
        if (context instanceof EntitySectionStorage<?>)
        {
            return (EntitySectionStorage<?>) context;
        }
        if (context instanceof LevelEntityGetterAdapter<?>)
        {
            LevelEntityGetterAdapter<?> adapter = (LevelEntityGetterAdapter<?>) context;
            if (adapter.sectionStorage != null)
            {
                return adapter.sectionStorage;
            }
        }
        EntitySectionStorage<?> cached = TRANSCEN_SECTIONS.get(context);
        if (cached != null)
        {
            return cached;
        }
        Level level = transcenWorld(context);
        return level == null ? null : transcenDirectSections(level);
    }

    static final List<Zombie> transcenAvatars(Object context)
    {
        return AvatarEntityDefenseClass.transcenAll(transcenWorld(context));
    }

    public static final EntityAccess transcenId(EntityAccess original, Object context, int id)
    {
        if (!AvatarRessurectClass.isProtectedEntityId(id))
        {
            return original;
        }
        for (Zombie avatar : transcenAvatars(context))
        {
            if (AvatarRessurectClass.transcenKey(avatar) == id)
            {
                return avatar;
            }
        }
        return original;
    }

    public static final EntityAccess transcenUuid(EntityAccess original, Object context, UUID id)
    {
        if (id != null && AvatarRessurectClass.transcenKnownUuid(id))
        {
            for (Zombie avatar : transcenAvatars(context))
            {
                if (id.equals(AvatarRessurectClass.transcenSign(avatar)))
                {
                    return avatar;
                }
            }
        }
        return original;
    }

    public static final Iterable<EntityAccess> transcenIterable(final Iterable<? extends EntityAccess> original, Object context)
    {
        final List<Zombie> retained = transcenAvatars(context);
        return new Iterable<EntityAccess>()
        {
            @Override
            public final Iterator<EntityAccess> iterator()
            {
                return new Iterator<EntityAccess>()
                {
                    private final Iterator<Zombie> protectedIterator = retained.iterator();
                    private final Iterator<? extends EntityAccess> ordinary = original == null ? Collections.<EntityAccess>emptyIterator() : original.iterator();
                    private EntityAccess next;

                    @Override
                    public final boolean hasNext()
                    {
                        if (next != null)
                        {
                            return true;
                        }
                        if (protectedIterator.hasNext())
                        {
                            next = protectedIterator.next();
                            return true;
                        }
                        while (ordinary.hasNext())
                        {
                            EntityAccess entity = ordinary.next();
                            if (entity != null
                                    && !retained.contains(entity)
                                    && !AvatarAbsoluteKillClass.isErasedEntity(entity))
                            {
                                next = entity;
                                return true;
                            }
                        }
                        return false;
                    }

                    @Override
                    public final EntityAccess next()
                    {
                        if (!hasNext())
                        {
                            throw new NoSuchElementException();
                        }
                        EntityAccess result = next;
                        next = null;
                        return result;
                    }
                };
            }
        };
    }

    /**
     * Records identity association for {@code level, getter, lookup, and sections} and returns
     * {@code original} unwrapped so callers and third-party mods see the authentic vanilla adapter.
     */
    public static final LevelEntityGetter<?> transcenView(LevelEntityGetter<?> original, Object context)
    {
        Level level = transcenWorld(context);
        if (level != null)
        {
            transcenBind(level, original);
        }
        return original;
    }

    private static final Iterable<? extends EntityAccess> transcenContents(Object context)
    {
        EntityLookup<?> lookup = transcenLookup(context);
        if (lookup != null)
        {
            return lookup.byId.values();
        }
        if (context instanceof LevelEntityGetter<?>)
        {
            return ((LevelEntityGetter<?>) context).getAll();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static final void transcenTyped(Object context, EntityTypeTest test, AABB bounds, AbortableIterationConsumer consumer)
    {
        for (EntityAccess entity : transcenIterable(transcenContents(context), context))
        {
            if (bounds != null && !entity.getBoundingBox().intersects(bounds))
            {
                continue;
            }
            Object cast = test.tryCast(entity);
            if (cast != null && consumer.accept(cast).shouldAbort())
            {
                return;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static final void transcenBounded(Object context, AABB bounds, Consumer consumer)
    {
        for (EntityAccess entity : transcenIterable(transcenContents(context), context))
        {
            if (entity.getBoundingBox().intersects(bounds))
            {
                consumer.accept(entity);
            }
        }
    }

    private static final int transcenCount(Object context)
    {
        int count = 0;
        for (EntityAccess ignored : transcenIterable(transcenContents(context), context))
        {
            count++;
        }
        return count;
    }
}
