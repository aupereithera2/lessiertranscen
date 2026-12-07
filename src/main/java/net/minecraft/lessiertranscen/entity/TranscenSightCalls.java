package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.TranscenKlassGuard;
import net.minecraft.lessiertranscen.nativecore.TranscenAllReturn;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;

/**
 * Call-site rewriting ("改调用") target for all entity getter invocations across the JVM.
 *
 * <p>Every {@code INVOKEVIRTUAL}/{@code INVOKEINTERFACE} call site targeting {@link LevelEntityGetter},
 * {@link EntityLookup}, {@link EntityGetter}, {@link Level}, {@link ServerLevel}, or {@code ClientLevel}
 * entity-query methods is rewritten to invoke these static hooks directly. This unconditionally
 * bypasses hijacked virtual dispatches (such as Unsafe {@code klassPtr} swaps or foreign method-body
 * replacements) while keeping vanilla {@code LevelEntityGetterAdapter} unwrapped for full
 * interoperability with other mods.</p>
 */
@SuppressWarnings("unchecked")
public final class TranscenSightCalls {
    private TranscenSightCalls() {}

    // -------------------------------------------------------------------------
    // Level / ClientLevel / ServerLevel high-level query call sites
    // -------------------------------------------------------------------------

    /** Rewrites {@code Level.getEntities() / m_142646_()}. */
    public static final LevelEntityGetter levelGetEntityGetter(Object receiver) {
        TranscenKlassGuard.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel server) {
            LevelEntityGetter<?> getter = server.entityManager != null ? server.entityManager.getEntityGetter() : server.getEntities();
            TranscenSight.transcenBind(server, getter);
            return getter;
        }
        if (receiver instanceof Level level && level.isClientSide) {
            LevelEntityGetter<?> getter = net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenClientEntityGetter(level);
            if (getter == null) getter = level.getEntities();
            TranscenSight.transcenBind(level, getter);
            return getter;
        }
        return receiver instanceof Level level ? level.getEntities() : null;
    }

    /** Rewrites {@code ServerLevel.tick(BooleanSupplier) / m_8793_()}. */
    public static final void serverLevelTick(Object receiver, BooleanSupplier hasTimeLeft) {
        TranscenKlassGuard.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel server) {
            TranscenKlassGuard.registerLevel(server);
            try {
                server.tick(hasTimeLeft);
            } finally {
                TranscenKlassGuard.ensureLevelKlass(server);
                TranscenAnchor.transcenEnsureTicked(server);
            }
        }
    }

    /** Rewrites {@code ClientLevel.tickEntities() / m_104804_()}. */
    public static final void clientLevelTickEntities(Object receiver) {
        TranscenKlassGuard.ensureLevelKlass(receiver);
        if (receiver instanceof Level level && level.isClientSide) {
            TranscenKlassGuard.registerLevel(level);
            try {
                net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenClientTickEntities(level);
            } finally {
                TranscenKlassGuard.ensureLevelKlass(level);
                TranscenAnchor.transcenEnsureTicked(level);
            }
        }
    }

    /** Rewrites {@code ClientLevel.entitiesForRendering() / m_104735_()}. */
    public static final Iterable entitiesForRendering(Object receiver) {
        TranscenKlassGuard.ensureLevelKlass(receiver);
        if (receiver instanceof Level level && level.isClientSide) {
            TranscenSight.transcenBind(level, null);
            Iterable<Entity> base = null;
            try {
                base = net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenClientEntitiesForRendering(level);
            } catch (Throwable ignored) {
            }
            EntityLookup<?> direct = TranscenSight.transcenDirectLookup(level);
            if (isMissingDirect(base, direct)) {
                base = (Iterable) direct.byId.values();
            }
            return TranscenSight.transcenIterable(base, level);
        }
        return List.of();
    }

    /** Rewrites {@code ServerLevel.getAllEntities() / m_8583_()}. */
    public static final Iterable getAllEntities(Object receiver) {
        TranscenKlassGuard.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel server) {
            TranscenSight.transcenBind(server, null);
            Iterable<Entity> base = null;
            try {
                base = server.getAllEntities();
            } catch (Throwable ignored) {
            }
            EntityLookup<?> direct = TranscenSight.transcenDirectLookup(server);
            if (isMissingDirect(base, direct)) {
                base = (Iterable) direct.byId.values();
            }
            return TranscenSight.transcenIterable(base, server);
        }
        return List.of();
    }

    /** Rewrites {@code Level/ServerLevel/ClientLevel.getEntity(int) / m_6815_(int)}. */
    public static final Entity levelGetEntityById(Object receiver, int id) {
        if (!(receiver instanceof Level level)) {
            return null;
        }
        for (Zombie avatar : TranscenPresence.transcenAll(level)) {
            if (TranscenAnchor.transcenKey(avatar) == id) {
                return avatar;
            }
        }
        EntityLookup<?> lookup = TranscenSight.transcenDirectLookup(level);
        if (lookup != null) {
            EntityAccess found = lookup.byId.get(id);
            if (found instanceof Entity entity) {
                return entity;
            }
        }
        try {
            return level.getEntity(id);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Rewrites {@code ServerLevel.getEntity(UUID) / m_8791_(UUID)}. */
    public static final Entity serverGetEntityByUuid(Object receiver, UUID uuid) {
        if (!(receiver instanceof ServerLevel server)) {
            return null;
        }
        if (uuid != null) {
            for (Zombie avatar : TranscenPresence.transcenAll(server)) {
                if (uuid.equals(TranscenAnchor.transcenSign(avatar))) {
                    return avatar;
                }
            }
            EntityLookup<?> lookup = TranscenSight.transcenDirectLookup(server);
            if (lookup != null) {
                EntityAccess found = lookup.byUuid.get(uuid);
                if (found instanceof Entity entity) {
                    return entity;
                }
            }
        }
        try {
            return server.getEntity(uuid);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List, int) / m_260826_}. */
    public static final void levelGetEntitiesLimit(Object receiver, EntityTypeTest test, AABB bounds,
                                             Predicate pred, List out, int limit) {
        if (!(receiver instanceof Level level) || out == null || limit <= 0) {
            return;
        }
        boolean succeeded = false;
        if (!TranscenAllReturn.transcenActive) {
            try {
                level.getEntities(test, bounds, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored) {
            }
        }
        if (!succeeded) {
            directQueryInto(level, test, bounds, pred, out, limit);
        }
        appendMissingProtected(level, test, bounds, pred, out, limit);
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List) / m_261153_}. */
    public static final void levelGetEntitiesInto(Object receiver, EntityTypeTest test, AABB bounds,
                                            Predicate pred, List out) {
        levelGetEntitiesLimit(receiver, test, bounds, pred, out, Integer.MAX_VALUE);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate, List, int) / m_261178_}. */
    public static final void serverGetEntitiesLimit(Object receiver, EntityTypeTest test,
                                              Predicate pred, List out, int limit) {
        if (!(receiver instanceof ServerLevel server) || out == null || limit <= 0) {
            return;
        }
        boolean succeeded = false;
        if (!TranscenAllReturn.transcenActive) {
            try {
                server.getEntities(test, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored) {
            }
        }
        if (!succeeded) {
            directQueryInto(server, test, null, pred, out, limit);
        }
        appendMissingProtected(server, test, null, pred, out, limit);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate) / m_143280_}. */
    public static final List serverGetEntitiesList(Object receiver, EntityTypeTest test, Predicate pred) {
        List out = new ArrayList<>();
        serverGetEntitiesLimit(receiver, test, pred, out, Integer.MAX_VALUE);
        return out;
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB, Predicate) / m_6249_}. */
    public static final List getEntitiesByEntityPred(Object receiver, Entity except, AABB bounds, Predicate pred) {
        if (!(receiver instanceof EntityGetter getter)) {
            return List.of();
        }
        List result = null;
        if (!(receiver instanceof Level) || !TranscenAllReturn.transcenActive) {
            try {
                result = getter.getEntities(except, bounds, pred);
            } catch (Throwable ignored) {
            }
        }
        if (!(receiver instanceof Level level)) {
            return result == null ? List.of() : result;
        }
        Predicate filter = entity -> entity != except && (pred == null || pred.test(entity));
        if (result == null) {
            result = new ArrayList<>();
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, result, Integer.MAX_VALUE);
        } else if (TranscenAllReturn.transcenActive && result.isEmpty()) {
            List mutable = new ArrayList<>(result);
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, mutable, Integer.MAX_VALUE);
            result = mutable;
        }
        return ensureProtectedInList(level, result, EntityTypeTest.forClass(Entity.class), bounds, filter);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(EntityTypeTest, AABB, Predicate) / m_142425_}. */
    public static final List getEntitiesByTestPred(Object receiver, EntityTypeTest test, AABB bounds, Predicate pred) {
        if (!(receiver instanceof EntityGetter getter)) {
            return List.of();
        }
        if (receiver instanceof Level level) {
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, test, bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntities(test, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB, Predicate) / m_6443_}. */
    public static final List getEntitiesOfClassPred(Object receiver, Class type, AABB bounds, Predicate pred) {
        if (!(receiver instanceof EntityGetter getter)) {
            return List.of();
        }
        if (receiver instanceof Level level) {
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, EntityTypeTest.forClass(type), bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntitiesOfClass(type, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB) / m_45933_}. */
    public static final List getEntitiesByEntity(Object receiver, Entity except, AABB bounds) {
        return getEntitiesByEntityPred(receiver, except, bounds, EntitySelector.NO_SPECTATORS);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB) / m_45976_}. */
    public static final List getEntitiesOfClass(Object receiver, Class type, AABB bounds) {
        return getEntitiesOfClassPred(receiver, type, bounds, EntitySelector.NO_SPECTATORS);
    }

    // -------------------------------------------------------------------------
    // LevelEntityGetter call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code LevelEntityGetter.getAll() / m_142273_()}. */
    public static final Iterable getterGetAll(Object receiver) {
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            return TranscenSight.transcenIterable(lookup.byId.values(), receiver);
        }
        if (receiver instanceof LevelEntityGetter<?> getter) {
            return TranscenSight.transcenIterable(getter.getAll(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code LevelEntityGetter.get(int) / m_142597_(int)}. */
    public static final EntityAccess getterGetById(Object receiver, int id) {
        EntityAccess retained = TranscenSight.transcenId(null, receiver, id);
        if (retained != null) {
            return retained;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            return lookup.byId.get(id);
        }
        if (receiver instanceof LevelEntityGetter<?> getter) {
            return getter.get(id);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(UUID) / m_142694_(UUID)}. */
    public static final EntityAccess getterGetByUuid(Object receiver, UUID uuid) {
        EntityAccess retained = TranscenSight.transcenUuid(null, receiver, uuid);
        if (retained != null) {
            return retained;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            return uuid == null ? null : lookup.byUuid.get(uuid);
        }
        if (receiver instanceof LevelEntityGetter<?> getter) {
            return getter.get(uuid);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AbortableIterationConsumer) / m_142690_}. */
    public static final void getterGetTyped(Object receiver, EntityTypeTest test, AbortableIterationConsumer consumer) {
        if (test == null || consumer == null) {
            return;
        }
        List<Zombie> protectedEntities = TranscenSight.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities) {
            Object cast = test.tryCast(avatar);
            if (cast != null && consumer.accept(cast).shouldAbort()) {
                return;
            }
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            for (EntityAccess entity : lookup.byId.values()) {
                if (entity == null || protectedEntities.contains(entity)) {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort()) {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter getter) {
            getter.get(test, entity -> protectedEntities.contains(entity)
                    ? AbortableIterationConsumer.Continuation.CONTINUE
                    : consumer.accept(entity));
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(AABB, Consumer) / m_142232_}. */
    public static final void getterGetBounded(Object receiver, AABB bounds, Consumer consumer) {
        if (bounds == null || consumer == null) {
            return;
        }
        List<Zombie> protectedEntities = TranscenSight.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities) {
            if (avatar.getBoundingBox().intersects(bounds)) {
                consumer.accept(avatar);
            }
        }
        EntitySectionStorage sections = TranscenSight.transcenSections(receiver);
        if (sections != null) {
            sections.getEntities(bounds, AbortableIterationConsumer.forConsumer(entity -> {
                if (entity != null && !protectedEntities.contains(entity)) {
                    consumer.accept(entity);
                }
            }));
            return;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            for (EntityAccess entity : lookup.byId.values()) {
                if (entity != null && !protectedEntities.contains(entity) && entity.getBoundingBox().intersects(bounds)) {
                    consumer.accept(entity);
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter getter) {
            getter.get(bounds, entity -> {
                if (entity != null && !protectedEntities.contains(entity)) {
                    consumer.accept(entity);
                }
            });
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AABB, AbortableIterationConsumer) / m_142137_}. */
    public static final void getterGetTypedBounded(Object receiver, EntityTypeTest test, AABB bounds,
                                             AbortableIterationConsumer consumer) {
        if (test == null || bounds == null || consumer == null) {
            return;
        }
        List<Zombie> protectedEntities = TranscenSight.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities) {
            if (avatar.getBoundingBox().intersects(bounds)) {
                Object cast = test.tryCast(avatar);
                if (cast != null && consumer.accept(cast).shouldAbort()) {
                    return;
                }
            }
        }
        EntitySectionStorage sections = TranscenSight.transcenSections(receiver);
        if (sections != null) {
            sections.getEntities(test, bounds, entity -> {
                if (entity == null || protectedEntities.contains(entity)) {
                    return AbortableIterationConsumer.Continuation.CONTINUE;
                }
                return consumer.accept(entity);
            });
            return;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            for (EntityAccess entity : lookup.byId.values()) {
                if (entity == null || protectedEntities.contains(entity) || !entity.getBoundingBox().intersects(bounds)) {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort()) {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter getter) {
            getter.get(test, bounds, entity -> protectedEntities.contains(entity)
                    ? AbortableIterationConsumer.Continuation.CONTINUE
                    : consumer.accept(entity));
        }
    }

    // -------------------------------------------------------------------------
    // EntityLookup call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code EntityLookup.getAllEntities() / m_156811_()}. */
    public static final Iterable lookupGetAll(Object receiver) {
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup != null) {
            return TranscenSight.transcenIterable(lookup.byId.values(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code EntityLookup.getEntity(int) / m_156812_(int)}. */
    public static final EntityAccess lookupGetById(Object receiver, int id) {
        EntityAccess retained = TranscenSight.transcenId(null, receiver, id);
        if (retained != null) {
            return retained;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        return lookup == null ? null : lookup.byId.get(id);
    }

    /** Rewrites {@code EntityLookup.getEntity(UUID) / m_156819_(UUID)}. */
    public static final EntityAccess lookupGetByUuid(Object receiver, UUID uuid) {
        EntityAccess retained = TranscenSight.transcenUuid(null, receiver, uuid);
        if (retained != null) {
            return retained;
        }
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        return lookup == null || uuid == null ? null : lookup.byUuid.get(uuid);
    }

    /** Rewrites {@code EntityLookup.getEntities(EntityTypeTest, AbortableIterationConsumer) / m_260822_}. */
    public static final void lookupGetTyped(Object receiver, EntityTypeTest test, AbortableIterationConsumer consumer) {
        getterGetTyped(receiver, test, consumer);
    }

    /** Rewrites {@code EntityLookup.count() / m_156821_()}. */
    public static final int lookupCount(Object receiver) {
        EntityLookup<?> lookup = TranscenSight.transcenLookup(receiver);
        if (lookup == null) {
            return 0;
        }
        int count = lookup.byId.size();
        for (Zombie avatar : TranscenSight.transcenAvatars(receiver)) {
            if (lookup.byId.get(TranscenAnchor.transcenKey(avatar)) != avatar) {
                count++;
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private static final boolean isMissingDirect(Iterable<?> base, EntityLookup<?> direct) {
        if (direct == null || direct.byId.isEmpty()) {
            return base == null;
        }
        if (base == null) {
            return true;
        }
        if (base instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        return !base.iterator().hasNext();
    }

    private static final void directQueryInto(Level level, EntityTypeTest test, AABB bounds,
                                        Predicate pred, List out, int limit) {
        if (out.size() >= limit) {
            return;
        }
        EntityTypeTest effectiveTest = test != null ? test : EntityTypeTest.forClass(Entity.class);
        if (bounds != null) {
            EntitySectionStorage sections = TranscenSight.transcenDirectSections(level);
            if (sections != null) {
                sections.getEntities(effectiveTest, bounds, entity -> {
                    if (pred == null || pred.test(entity)) {
                        if (!out.contains(entity)) {
                            out.add(entity);
                        }
                        if (out.size() >= limit) {
                            return AbortableIterationConsumer.Continuation.ABORT;
                        }
                    }
                    return AbortableIterationConsumer.Continuation.CONTINUE;
                });
                return;
            }
        }
        EntityLookup<?> lookup = TranscenSight.transcenDirectLookup(level);
        if (lookup != null) {
            for (EntityAccess entity : lookup.byId.values()) {
                if (entity == null) {
                    continue;
                }
                if (bounds != null && !entity.getBoundingBox().intersects(bounds)) {
                    continue;
                }
                Object cast = test == null ? entity : test.tryCast(entity);
                if (cast != null && (pred == null || pred.test(cast))) {
                    if (!out.contains(cast)) {
                        out.add(cast);
                    }
                    if (out.size() >= limit) {
                        return;
                    }
                }
            }
        }
    }

    private static final void appendMissingProtected(Level level, EntityTypeTest test, AABB bounds,
                                               Predicate pred, List out, int limit) {
        if (out.size() >= limit) {
            return;
        }
        for (Zombie avatar : TranscenPresence.transcenAll(level)) {
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds)) {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && (pred == null || pred.test(cast)) && !out.contains(cast)) {
                out.add(cast);
                if (out.size() >= limit) {
                    return;
                }
            }
        }
    }

    private static final List ensureProtectedInList(Level level, List result, EntityTypeTest test,
                                              AABB bounds, Predicate pred) {
        List<Zombie> avatars = TranscenPresence.transcenAll(level);
        if (avatars.isEmpty()) {
            return result;
        }
        List mutable = null;
        for (Zombie avatar : avatars) {
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds)) {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && (pred == null || pred.test(cast)) && !result.contains(cast)) {
                if (mutable == null) {
                    mutable = new ArrayList<>(result);
                }
                mutable.add(cast);
            }
        }
        return mutable != null ? mutable : result;
    }
}
