package net.minecraft.lessiertranscen.entity;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.lessiertranscen.boot.KlassptrAvatarClass;
import net.minecraft.lessiertranscen.nativecore.AllReturnClass;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AvatarLevelDefenseClass
{
    private AvatarLevelDefenseClass()
    {}

    // ===== merged from AvatarLevelDefenseClass =====
// -------------------------------------------------------------------------
    // Level / ClientLevel / ServerLevel high-level query call sites
    // -------------------------------------------------------------------------

    /** Rewrites {@code Level.getEntities() / m_142646_()}. */
    public static final LevelEntityGetter levelGetEntityGetter(Object receiver)
    {
        KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            LevelEntityGetter<?> getter = server.entityManager != null ? server.entityManager.getEntityGetter() : server.getEntities();
            AvatarEntityGetterClass.transcenBind(server, getter);
            return getter;
        }
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                LevelEntityGetter<?> getter = net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenClientEntityGetter(level);
                if (getter == null) getter = level.getEntities();
                AvatarEntityGetterClass.transcenBind(level, getter);
                return getter;
            }
            return level.getEntities();
        }
        return null;
    }

    /** Rewrites {@code ServerLevel.tick(BooleanSupplier) / m_8793_()}. */
    public static final void serverLevelTick(Object receiver, BooleanSupplier hasTimeLeft)
    {
        KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            KlassptrAvatarClass.registerLevel(server);
            try
            {
                server.tick(hasTimeLeft);
            } finally
            {
                KlassptrAvatarClass.ensureLevelKlass(server);
                AvatarRessurectClass.transcenEnsureTicked(server);
            }
        }
    }

    /** Rewrites {@code ClientLevel.tickEntities() / m_104804_()}. */
    public static final void clientLevelTickEntities(Object receiver)
    {
        KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                KlassptrAvatarClass.registerLevel(level);
                try
                {
                    net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenClientTickEntities(level);
                } finally
                {
                    KlassptrAvatarClass.ensureLevelKlass(level);
                    AvatarRessurectClass.transcenEnsureTicked(level);
                }
            }
        }
    }

    /** Rewrites {@code ClientLevel.entitiesForRendering() / m_104735_()}. */
    public static final Iterable entitiesForRendering(Object receiver)
    {
        KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            if (level.isClientSide)
            {
                AvatarEntityGetterClass.transcenBind(level, null);
                Iterable<Entity> base = null;
                try
                {
                    base = net.minecraft.lessiertranscen.client.ClientDefenseAvatar.transcenClientEntitiesForRendering(level);
                } catch (Throwable ignored)
                {
                }
                EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(level);
                if (isMissingDirect(base, direct))
                {
                    base = (Iterable) direct.byId.values();
                }
                return AvatarEntityGetterClass.transcenIterable(base, level);
            }
        }
        return List.of();
    }

    /** Rewrites {@code ServerLevel.getAllEntities() / m_8583_()}. */
    public static final Iterable getAllEntities(Object receiver)
    {
        KlassptrAvatarClass.ensureLevelKlass(receiver);
        if (receiver instanceof ServerLevel)
        {
            ServerLevel server = (ServerLevel) receiver;
            AvatarEntityGetterClass.transcenBind(server, null);
            Iterable<Entity> base = null;
            try
            {
                base = server.getAllEntities();
            } catch (Throwable ignored)
            {
            }
            EntityLookup<?> direct = AvatarEntityGetterClass.transcenDirectLookup(server);
            if (isMissingDirect(base, direct))
            {
                base = (Iterable) direct.byId.values();
            }
            return AvatarEntityGetterClass.transcenIterable(base, server);
        }
        return List.of();
    }

    /** Rewrites {@code Level/ServerLevel/ClientLevel.getEntity(int) / m_6815_(int)}. */
    public static final Entity levelGetEntityById(Object receiver, int id)
    {
        if (!(receiver instanceof Level))
        {
            return null;
        }
        Level level = (Level) receiver;
        for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(level))
        {
            if (AvatarRessurectClass.transcenKey(avatar) == id)
            {
                return avatar;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(level);
        if (lookup != null)
        {
            EntityAccess found = lookup.byId.get(id);
            if (found instanceof Entity)
            {
                return (Entity) found;
            }
        }
        try
        {
            return level.getEntity(id);
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    /** Rewrites {@code ServerLevel.getEntity(UUID) / m_8791_(UUID)}. */
    public static final Entity serverGetEntityByUuid(Object receiver, UUID uuid)
    {
        if (!(receiver instanceof ServerLevel))
        {
            return null;
        }
        ServerLevel server = (ServerLevel) receiver;
        if (uuid != null)
        {
            for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(server))
            {
                if (uuid.equals(AvatarRessurectClass.transcenSign(avatar)))
                {
                    return avatar;
                }
            }
            EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(server);
            if (lookup != null)
            {
                EntityAccess found = lookup.byUuid.get(uuid);
                if (found instanceof Entity)
                {
                    return (Entity) found;
                }
            }
        }
        try
        {
            return server.getEntity(uuid);
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List, int) / m_260826_}. */
    public static final void levelGetEntitiesLimit(Object receiver, EntityTypeTest test, AABB bounds,
                                             Predicate pred, List out, int limit)
                                             {
        if (!(receiver instanceof Level) || out == null || limit <= 0)
        {
            return;
        }
        Level level = (Level) receiver;
        boolean succeeded = false;
        if (!AllReturnClass.transcenActive)
        {
            try
            {
                level.getEntities(test, bounds, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored)
            {
            }
        }
        if (!succeeded)
        {
            directQueryInto(level, test, bounds, pred, out, limit);
        }
        appendMissingProtected(level, test, bounds, pred, out, limit);
    }

    /** Rewrites {@code Level.getEntities(EntityTypeTest, AABB, Predicate, List) / m_261153_}. */
    public static final void levelGetEntitiesInto(Object receiver, EntityTypeTest test, AABB bounds,
                                            Predicate pred, List out)
                                            {
        levelGetEntitiesLimit(receiver, test, bounds, pred, out, Integer.MAX_VALUE);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate, List, int) / m_261178_}. */
    public static final void serverGetEntitiesLimit(Object receiver, EntityTypeTest test,
                                              Predicate pred, List out, int limit)
                                              {
        if (!(receiver instanceof ServerLevel) || out == null || limit <= 0)
        {
            return;
        }
        ServerLevel server = (ServerLevel) receiver;
        boolean succeeded = false;
        if (!AllReturnClass.transcenActive)
        {
            try
            {
                server.getEntities(test, pred, out, limit);
                succeeded = true;
            } catch (Throwable ignored)
            {
            }
        }
        if (!succeeded)
        {
            directQueryInto(server, test, null, pred, out, limit);
        }
        appendMissingProtected(server, test, null, pred, out, limit);
    }

    /** Rewrites {@code ServerLevel.getEntities(EntityTypeTest, Predicate) / m_143280_}. */
    public static final List serverGetEntitiesList(Object receiver, EntityTypeTest test, Predicate pred)
    {
        List out = new ArrayList<>();
        serverGetEntitiesLimit(receiver, test, pred, out, Integer.MAX_VALUE);
        return out;
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB, Predicate) / m_6249_}. */
    @SuppressWarnings("unchecked")
    public static final List getEntitiesByEntityPred(Object receiver, final Entity except, AABB bounds, final Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        List result = null;
        if (!(receiver instanceof Level) || !AllReturnClass.transcenActive)
        {
            try
            {
                result = getter.getEntities(except, bounds, pred);
            } catch (Throwable ignored)
            {
            }
        }
        if (!(receiver instanceof Level))
        {
            return result == null ? List.of() : result;
        }
        Level level = (Level) receiver;
        Predicate filter = new Predicate()
        {
            @Override
            public final boolean test(Object entity)
            {
                return entity != except && (pred == null || pred.test(entity));
            }
        };
        if (result == null)
        {
            result = new ArrayList<>();
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, result, Integer.MAX_VALUE);
        } else if (AllReturnClass.transcenActive && result.isEmpty())
        {
            List mutable = new ArrayList<>(result);
            directQueryInto(level, EntityTypeTest.forClass(Entity.class), bounds, filter, mutable, Integer.MAX_VALUE);
            result = mutable;
        }
        return ensureProtectedInList(level, result, EntityTypeTest.forClass(Entity.class), bounds, filter);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(EntityTypeTest, AABB, Predicate) / m_142425_}. */
    public static final List getEntitiesByTestPred(Object receiver, EntityTypeTest test, AABB bounds, Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, test, bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntities(test, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB, Predicate) / m_6443_}. */
    public static final List getEntitiesOfClassPred(Object receiver, Class type, AABB bounds, Predicate pred)
    {
        if (!(receiver instanceof EntityGetter))
        {
            return List.of();
        }
        EntityGetter getter = (EntityGetter) receiver;
        if (receiver instanceof Level)
        {
            Level level = (Level) receiver;
            List out = new ArrayList<>();
            levelGetEntitiesLimit(level, EntityTypeTest.forClass(type), bounds, pred, out, Integer.MAX_VALUE);
            return out;
        }
        return getter.getEntitiesOfClass(type, bounds, pred);
    }

    /** Rewrites {@code EntityGetter/Level.getEntities(Entity, AABB) / m_45933_}. */
    public static final List getEntitiesByEntity(Object receiver, Entity except, AABB bounds)
    {
        return getEntitiesByEntityPred(receiver, except, bounds, EntitySelector.NO_SPECTATORS);
    }

    /** Rewrites {@code EntityGetter/Level.getEntitiesOfClass(Class, AABB) / m_45976_}. */
    public static final List getEntitiesOfClass(Object receiver, Class type, AABB bounds)
    {
        return getEntitiesOfClassPred(receiver, type, bounds, EntitySelector.NO_SPECTATORS);
    }

    // -------------------------------------------------------------------------
    // LevelEntityGetter call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code LevelEntityGetter.getAll() / m_142273_()}. */
    public static final Iterable getterGetAll(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return AvatarEntityGetterClass.transcenIterable(lookup.byId.values(), receiver);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            LevelEntityGetter<?> getter = (LevelEntityGetter<?>) receiver;
            return AvatarEntityGetterClass.transcenIterable(getter.getAll(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code LevelEntityGetter.get(int) / m_142597_(int)}. */
    public static final EntityAccess getterGetById(Object receiver, int id)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenId(null, receiver, id);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return lookup.byId.get(id);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            return ((LevelEntityGetter<?>) receiver).get(id);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(UUID) / m_142694_(UUID)}. */
    public static final EntityAccess getterGetByUuid(Object receiver, UUID uuid)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenUuid(null, receiver, uuid);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return uuid == null ? null : lookup.byUuid.get(uuid);
        }
        if (receiver instanceof LevelEntityGetter<?>)
        {
            return ((LevelEntityGetter<?>) receiver).get(uuid);
        }
        return null;
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AbortableIterationConsumer) / m_142690_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetTyped(Object receiver, EntityTypeTest test, final AbortableIterationConsumer consumer)
    {
        if (test == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            Object cast = test.tryCast(avatar);
            if (cast != null && consumer.accept(cast).shouldAbort())
            {
                return;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null || protectedEntities.contains(entity))
                {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(test, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    return protectedEntities.contains(entity)
                            ? AbortableIterationConsumer.Continuation.CONTINUE
                            : consumer.accept(entity);
                }
            });
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(AABB, Consumer) / m_142232_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetBounded(Object receiver, AABB bounds, final Consumer consumer)
    {
        if (bounds == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            if (avatar.getBoundingBox().intersects(bounds))
            {
                consumer.accept(avatar);
            }
        }
        EntitySectionStorage sections = AvatarEntityGetterClass.transcenSections(receiver);
        if (sections != null)
        {
            sections.getEntities(bounds, AbortableIterationConsumer.forConsumer(new Consumer()
            {
                @Override
                public final void accept(Object entity)
                {
                    if (entity != null && !protectedEntities.contains(entity))
                    {
                        consumer.accept(entity);
                    }
                }
            }));
            return;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity != null && !protectedEntities.contains(entity) && entity.getBoundingBox().intersects(bounds))
                {
                    consumer.accept(entity);
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(bounds, new Consumer()
            {
                @Override
                public final void accept(Object entity)
                {
                    if (entity != null && !protectedEntities.contains(entity))
                    {
                        consumer.accept(entity);
                    }
                }
            });
        }
    }

    /** Rewrites {@code LevelEntityGetter.get(EntityTypeTest, AABB, AbortableIterationConsumer) / m_142137_}. */
    @SuppressWarnings("unchecked")
    public static final void getterGetTypedBounded(Object receiver, EntityTypeTest test, AABB bounds,
                                             final AbortableIterationConsumer consumer)
                                             {
        if (test == null || bounds == null || consumer == null)
        {
            return;
        }
        final List<Zombie> protectedEntities = AvatarEntityGetterClass.transcenAvatars(receiver);
        for (Zombie avatar : protectedEntities)
        {
            if (avatar.getBoundingBox().intersects(bounds))
            {
                Object cast = test.tryCast(avatar);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
        }
        EntitySectionStorage sections = AvatarEntityGetterClass.transcenSections(receiver);
        if (sections != null)
        {
            sections.getEntities(test, bounds, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    if (entity == null || protectedEntities.contains(entity))
                    {
                        return AbortableIterationConsumer.Continuation.CONTINUE;
                    }
                    return consumer.accept(entity);
                }
            });
            return;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null || protectedEntities.contains(entity) || !entity.getBoundingBox().intersects(bounds))
                {
                    continue;
                }
                Object cast = test.tryCast(entity);
                if (cast != null && consumer.accept(cast).shouldAbort())
                {
                    return;
                }
            }
            return;
        }
        if (receiver instanceof LevelEntityGetter)
        {
            LevelEntityGetter getter = (LevelEntityGetter) receiver;
            getter.get(test, bounds, new AbortableIterationConsumer()
            {
                @Override
                public final AbortableIterationConsumer.Continuation accept(Object entity)
                {
                    return protectedEntities.contains(entity)
                            ? AbortableIterationConsumer.Continuation.CONTINUE
                            : consumer.accept(entity);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // EntityLookup call sites (bypass virtual dispatch / klassPtr swaps)
    // -------------------------------------------------------------------------

    /** Rewrites {@code EntityLookup.getAllEntities() / m_156811_()}. */
    public static final Iterable lookupGetAll(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup != null)
        {
            return AvatarEntityGetterClass.transcenIterable(lookup.byId.values(), receiver);
        }
        return List.of();
    }

    /** Rewrites {@code EntityLookup.getEntity(int) / m_156812_(int)}. */
    public static final EntityAccess lookupGetById(Object receiver, int id)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenId(null, receiver, id);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        return lookup == null ? null : lookup.byId.get(id);
    }

    /** Rewrites {@code EntityLookup.getEntity(UUID) / m_156819_(UUID)}. */
    public static final EntityAccess lookupGetByUuid(Object receiver, UUID uuid)
    {
        EntityAccess retained = AvatarEntityGetterClass.transcenUuid(null, receiver, uuid);
        if (retained != null)
        {
            return retained;
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        return lookup == null || uuid == null ? null : lookup.byUuid.get(uuid);
    }

    /** Rewrites {@code EntityLookup.getEntities(EntityTypeTest, AbortableIterationConsumer) / m_260822_}. */
    public static final void lookupGetTyped(Object receiver, EntityTypeTest test, AbortableIterationConsumer consumer)
    {
        getterGetTyped(receiver, test, consumer);
    }

    /** Rewrites {@code EntityLookup.count() / m_156821_()}. */
    public static final int lookupCount(Object receiver)
    {
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenLookup(receiver);
        if (lookup == null)
        {
            return 0;
        }
        int count = lookup.byId.size();
        for (Zombie avatar : AvatarEntityGetterClass.transcenAvatars(receiver))
        {
            if (lookup.byId.get(AvatarRessurectClass.transcenKey(avatar)) != avatar)
            {
                count++;
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private static final boolean isMissingDirect(Iterable<?> base, EntityLookup<?> direct)
    {
        if (direct == null || direct.byId.isEmpty())
        {
            return base == null;
        }
        if (base == null)
        {
            return true;
        }
        if (base instanceof Collection<?>)
        {
            return ((Collection<?>) base).isEmpty();
        }
        return !base.iterator().hasNext();
    }

    @SuppressWarnings("unchecked")
    private static final void directQueryInto(Level level, EntityTypeTest test, AABB bounds,
                                        final Predicate pred, final List out, final int limit)
                                        {
        if (out.size() >= limit)
        {
            return;
        }
        EntityTypeTest effectiveTest = test != null ? test : EntityTypeTest.forClass(Entity.class);
        if (bounds != null)
        {
            EntitySectionStorage sections = AvatarEntityGetterClass.transcenDirectSections(level);
            if (sections != null)
            {
                sections.getEntities(effectiveTest, bounds, new AbortableIterationConsumer()
                {
                    @Override
                    public final AbortableIterationConsumer.Continuation accept(Object entity)
                    {
                        if (pred == null || pred.test(entity))
                        {
                            if (!out.contains(entity))
                            {
                                out.add(entity);
                            }
                            if (out.size() >= limit)
                            {
                                return AbortableIterationConsumer.Continuation.ABORT;
                            }
                        }
                        return AbortableIterationConsumer.Continuation.CONTINUE;
                    }
                });
                return;
            }
        }
        EntityLookup<?> lookup = AvatarEntityGetterClass.transcenDirectLookup(level);
        if (lookup != null)
        {
            for (EntityAccess entity : lookup.byId.values())
            {
                if (entity == null)
                {
                    continue;
                }
                if (bounds != null && !entity.getBoundingBox().intersects(bounds))
                {
                    continue;
                }
                Object cast = test == null ? entity : test.tryCast(entity);
                if (cast != null && (pred == null || pred.test(cast)))
                {
                    if (!out.contains(cast))
                    {
                        out.add(cast);
                    }
                    if (out.size() >= limit)
                    {
                        return;
                    }
                }
            }
        }
    }

    private static final void appendMissingProtected(Level level, EntityTypeTest test, AABB bounds,
                                               Predicate pred, List out, int limit)
                                               {
        if (out.size() >= limit)
        {
            return;
        }
        for (Zombie avatar : AvatarEntityDefenseClass.transcenAll(level))
        {
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds))
            {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && (pred == null || pred.test(cast)) && !out.contains(cast))
            {
                out.add(cast);
                if (out.size() >= limit)
                {
                    return;
                }
            }
        }
    }

    private static final List ensureProtectedInList(Level level, List result, EntityTypeTest test,
                                              AABB bounds, Predicate pred)
                                              {
        List<Zombie> avatars = AvatarEntityDefenseClass.transcenAll(level);
        if (avatars.isEmpty())
        {
            return result;
        }
        List mutable = null;
        for (Zombie avatar : avatars)
        {
            if (bounds != null && !avatar.getBoundingBox().intersects(bounds))
            {
                continue;
            }
            Object cast = test == null ? avatar : test.tryCast(avatar);
            if (cast != null && (pred == null || pred.test(cast)) && !result.contains(cast))
            {
                if (mutable == null)
                {
                    mutable = new ArrayList<>(result);
                }
                mutable.add(cast);
            }
        }
        return mutable != null ? mutable : result;
    }

    // ===== merged from AvatarLevelDefenseClass =====
    private static final class WeakKey
    {
        final int hash;
        final WeakReference<LivingEntity> ref;

        WeakKey(LivingEntity entity)
        {
            this.hash = System.identityHashCode(entity);
            this.ref = new WeakReference<>(entity);
        }

        @Override
        public final int hashCode()
        {
            return hash;
        }

        @Override
        public final boolean equals(Object obj)
        {
            if (this == obj) return true;
            if (!(obj instanceof WeakKey)) return false;
            WeakKey other = (WeakKey) obj;
            LivingEntity first = this.ref.get();
            LivingEntity second = other.ref.get();
            return first != null && first == second;
        }
    }

    private static final class EntityWeakKey
    {
        final int hash;
        final WeakReference<Entity> ref;

        EntityWeakKey(Entity entity)
        {
            this.hash = System.identityHashCode(entity);
            this.ref = new WeakReference<Entity>(entity);
        }

        @Override
        public final int hashCode()
        {
            return hash;
        }

        @Override
        public final boolean equals(Object obj)
        {
            if (this == obj) return true;
            if (!(obj instanceof EntityWeakKey)) return false;
            EntityWeakKey other = (EntityWeakKey) obj;
            Entity first = this.ref.get();
            Entity second = other.ref.get();
            return first != null && first == second;
        }
    }

    private static final ConcurrentHashMap<WeakKey, Boolean> SERVER_LIVING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<WeakKey, Boolean> CLIENT_LIVING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<EntityWeakKey, Boolean> SERVER_ENTITIES = new ConcurrentHashMap<>();
    private static final long ENTITY_LEVEL_OFFSET = resolveEntityLevelOffset();
    private static volatile long lastPruneMs;

    private static final long resolveEntityLevelOffset()
    {
        try
        {
            sun.misc.Unsafe u = net.minecraft.lessiertranscen.boot.AliceHotSpot.unsafe();
            for (java.lang.reflect.Field f : Entity.class.getDeclaredFields())
            {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == Level.class)
                {
                    return u.objectFieldOffset(f);
                }
            }
        } catch (Throwable ignored)
        {
        }
        return -1L;
    }

    private static final Level readRawEntityLevel(Entity entity)
    {
        if (entity == null) return null;
        if (ENTITY_LEVEL_OFFSET >= 0L)
        {
            try
            {
                Object raw = net.minecraft.lessiertranscen.boot.AliceHotSpot.unsafe().getObject(entity, ENTITY_LEVEL_OFFSET);
                if (raw instanceof Level) return (Level) raw;
            } catch (Throwable ignored)
            {
            }
        }
        try
        {
            return entity.level();
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    /** Hooked at exit of {@code Entity.<init>} so foreign-container entities cannot hide from global scans. */
    public static final void registerEntity(Entity entity)
    {
        if (entity == null) return;
        Level lvl = readRawEntityLevel(entity);
        if (lvl == null || !lvl.isClientSide)
        {
            SERVER_ENTITIES.put(new EntityWeakKey(entity), Boolean.TRUE);
        }
    }

/** Hooked at exit of {@code LivingEntity.<init>}. */
    public static final void register(LivingEntity entity)
    {
        if (entity == null) return;
        Level lvl = readRawEntityLevel(entity);
        boolean client = lvl != null && lvl.isClientSide;
        (client ? CLIENT_LIVING : SERVER_LIVING).put(new WeakKey(entity), Boolean.TRUE);
        if (!client)
        {
            SERVER_ENTITIES.put(new EntityWeakKey(entity), Boolean.TRUE);
        }
        maybePrune();
    }

    /** Returns every non-stopped server Entity associated with {@code level}, penetrating all custom containers. */
    static final List<Entity> queryAllEntities(Level level)
    {
        if (level == null || level.isClientSide) return List.of();
        List<Entity> out = new ArrayList<Entity>();
        for (EntityWeakKey key : SERVER_ENTITIES.keySet())
        {
            Entity entity = key.ref.get();
            if (entity == null)
            {
                SERVER_ENTITIES.remove(key);
                continue;
            }
            if (readRawEntityLevel(entity) != level) continue;
            if (AvatarAbsoluteKillClass.transcenStopped(entity)) continue;
            out.add(entity);
        }
        return out;
    }

    /** Returns every non-stopped LivingEntity associated with {@code level}, penetrating all custom containers. */
    static final List<LivingEntity> queryAllLiving(Level level)
    {
        if (level == null) return List.of();
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        List<LivingEntity> out = new ArrayList<LivingEntity>();
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (readRawEntityLevel(livingEntity) != level) continue;
            if (AvatarAbsoluteKillClass.transcenStopped(livingEntity)) continue;
            out.add(livingEntity);
        }
        return out;
    }

    /** Whitelist equivalent of checking {@code level.getEntity(entity.getId()) == entity}. */
    static final boolean isPresentInWorld(LivingEntity entity, Level level)
    {
        if (entity == null || level == null) return false;
        if (entity.level() != level) return false;
        if (entity.isRemoved()) return false;
        if (AvatarAbsoluteKillClass.transcenStopped(entity) || AvatarAbsoluteDamageClass.transcenPending(entity)) return false;
        return true;
    }

    /** Queries live entities directly from our independent JVM weak-reference index (zero ServerLevel traversal). */
    public static final List<LivingEntity> queryLiving(
            Level level, double x, double y, double z, double maxDistSq, Predicate<LivingEntity> filter)
            {
        if (level == null) return List.of();
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        List<LivingEntity> out = new ArrayList<>();
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (!isPresentInWorld(livingEntity, level)) continue;
            Vec3 pos = livingEntity.position();
            if (pos == null) continue;
            double deltaX = pos.x - x;
            double deltaY = pos.y - y;
            double deltaZ = pos.z - z;
            double distSq = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
            if (distSq > maxDistSq) continue;
            if (filter != null && !filter.test(livingEntity)) continue;
            out.add(livingEntity);
        }
        return out;
    }

    /**
     * Whitelist swept-box living-entity intersection check matching {@code AvatarAIClass.FlightGoal.clear}
     * and {@code AvatarAIClass.FlightGoal.transcenIdleClear} with zero {@code ServerLevel} dependency.
     */
    static final boolean hasIntersectingLiving(
            Level level, AABB sweep, LivingEntity self, AABB excludeAlreadyIntersecting)
            {
        if (level == null || sweep == null) return false;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
                continue;
            }
            if (livingEntity == self || !isPresentInWorld(livingEntity, level) || !livingEntity.isAlive()) continue;
            AABB box = livingEntity.getBoundingBox();
            if (box == null) continue;
            if (excludeAlreadyIntersecting != null && box.intersects(excludeAlreadyIntersecting)) continue;
            if (box.intersects(sweep))
            {
                return true;
            }
        }
        return false;
    }

    /** Whitelist check whether any non-removed server entity carries {@code uuid}. */
    static final boolean containsServerUuid(UUID uuid)
    {
        if (uuid == null) return false;
        for (WeakKey key : SERVER_LIVING.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (livingEntity.isRemoved() || AvatarAbsoluteKillClass.transcenStopped(livingEntity) || AvatarAbsoluteDamageClass.transcenPending(livingEntity)) continue;
            if (uuid.equals(livingEntity.getUUID())) return true;
        }
        return false;
    }

    /** Whitelist check whether any non-removed server living entity exceeds {@code threshold} health/maxHealth. */
    static final boolean hasServerOverflowHealth(float threshold)
    {
        for (WeakKey key : SERVER_LIVING.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                SERVER_LIVING.remove(key);
                continue;
            }
            if (livingEntity.isRemoved() || AvatarAbsoluteKillClass.transcenStopped(livingEntity) || AvatarAbsoluteDamageClass.transcenPending(livingEntity)) continue;
            try
            {
                if (livingEntity.getHealth() > threshold || livingEntity.getMaxHealth() > threshold) return true;
            } catch (Throwable ignored)
            {
            }
        }
        return false;
    }

    /** Drops references belonging to an unloaded world. */
    static final void purgeWorld(Level level)
    {
        if (level == null) return;
        ConcurrentHashMap<WeakKey, Boolean> map = level.isClientSide ? CLIENT_LIVING : SERVER_LIVING;
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null || livingEntity.level() == level)
            {
                map.remove(key);
            }
        }
        if (!level.isClientSide)
        {
            for (EntityWeakKey key : SERVER_ENTITIES.keySet())
            {
                Entity entity = key.ref.get();
                if (entity == null || readRawEntityLevel(entity) == level)
                {
                    SERVER_ENTITIES.remove(key);
                }
            }
        }
    }

    private static final void maybePrune()
    {
        long now = System.currentTimeMillis();
        if (now - lastPruneMs < 5_000L) return;
        lastPruneMs = now;
        pruneMap(SERVER_LIVING);
        pruneMap(CLIENT_LIVING);
        for (EntityWeakKey key : SERVER_ENTITIES.keySet())
        {
            if (key.ref.get() == null)
            {
                SERVER_ENTITIES.remove(key);
            }
        }
    }

    private static final void pruneMap(ConcurrentHashMap<WeakKey, Boolean> map)
    {
        for (WeakKey key : map.keySet())
        {
            LivingEntity livingEntity = key.ref.get();
            if (livingEntity == null)
            {
                map.remove(key);
            }
        }
    }

    private static volatile boolean pesmHandlesResolved;
    private static volatile java.lang.invoke.MethodHandle mhPesmAddEntity;
    private static volatile java.lang.invoke.MethodHandle mhPesmAddEntityWithoutEvent;

    private static final void ensurePesmHandles() {
        if (pesmHandlesResolved) {
            return;
        }
        synchronized (AvatarLevelDefenseClass.class) {
            if (pesmHandlesResolved) {
                return;
            }
            try {
                java.lang.invoke.MethodHandles.Lookup lookup = net.minecraft.lessiertranscen.boot.AliceHotSpot.trustedLookup();
                java.lang.invoke.MethodType mt = java.lang.invoke.MethodType.methodType(boolean.class, EntityAccess.class, boolean.class);
                try {
                    mhPesmAddEntity = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "m_157538_", mt);
                } catch (Throwable ignored) {
                    try {
                        mhPesmAddEntity = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "addEntity", mt);
                    } catch (Throwable ignored2) {
                    }
                }
                try {
                    mhPesmAddEntityWithoutEvent = lookup.findVirtual(net.minecraft.world.level.entity.PersistentEntitySectionManager.class, "addEntityWithoutEvent", mt);
                } catch (Throwable ignored) {
                }
            } catch (Throwable ignored) {
            }
            pesmHandlesResolved = true;
        }
    }

    private static final boolean isEntityRefused(Object value) {
        return AvatarAbsoluteKillClass.transcenClosureGate(value) || TranscenAnnihilation.transcenRefuse(value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean pesmAddNewEntity(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        return mgr.addNewEntity(entity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean pesmAddNewEntityWithoutEvent(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        return mgr.addNewEntityWithoutEvent(entity);
    }

    @SuppressWarnings("rawtypes")
    public static final boolean pesmAddEntity(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity, boolean loadedFromDisk) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        ensurePesmHandles();
        java.lang.invoke.MethodHandle mh = mhPesmAddEntity;
        if (mh == null) {
            return false;
        }
        try {
            return (boolean) mh.invoke(mgr, entity, loadedFromDisk);
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings("rawtypes")
    public static final boolean pesmAddEntityWithoutEvent(net.minecraft.world.level.entity.PersistentEntitySectionManager mgr, EntityAccess entity, boolean loadedFromDisk) {
        if (mgr == null || !EventDivinePossessionProcessClass.transcenAllowAdd(entity)) {
            return false;
        }
        ensurePesmHandles();
        java.lang.invoke.MethodHandle mh = mhPesmAddEntityWithoutEvent;
        if (mh == null) {
            return false;
        }
        try {
            return (boolean) mh.invoke(mgr, entity, loadedFromDisk);
        } catch (RuntimeException err) {
            throw err;
        } catch (Error err) {
            throw err;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void entityLookupAdd(EntityLookup lookup, EntityAccess entity) {
        if (lookup == null || isEntityRefused(entity)) {
            return;
        }
        lookup.add(entity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void entitySectionAdd(net.minecraft.world.level.entity.EntitySection section, EntityAccess entity) {
        if (section == null || isEntityRefused(entity)) {
            return;
        }
        section.add(entity);
    }

    public static final void entityTickListAdd(net.minecraft.world.level.entity.EntityTickList list, Entity entity) {
        if (list == null || isEntityRefused(entity)) {
            return;
        }
        list.add(entity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final boolean multiMapAdd(net.minecraft.util.ClassInstanceMultiMap map, Object value) {
        if (map == null || isEntityRefused(value)) {
            return false;
        }
        return map.add(value);
    }

    @SuppressWarnings("rawtypes")
    public static final void sectionStorageRemove(EntitySectionStorage storage, long sectionKey) {
        if (storage == null) {
            return;
        }
        if (!net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenSectionRemoveAllowed(storage, sectionKey)) {
            return;
        }
        storage.remove(sectionKey);
    }

    public static final void serverTickServer(net.minecraft.server.MinecraftServer server, BooleanSupplier hasTimeLeft) {
        if (server == null) {
            return;
        }
        net.minecraft.lessiertranscen.nativecore.EventDivinePossesionLaggingLauncherClass.enterServerTick(server);
        try {
            server.tickServer(hasTimeLeft);
        } finally {
            net.minecraft.lessiertranscen.nativecore.EventDivinePossesionLaggingLauncherClass.exitServerTick();
            EventDivinePossessionProcessClass.transcenServer(server);
        }
    }

    public static final void serverStopServer(net.minecraft.server.MinecraftServer server) {
        EventDivinePossessionProcessClass.transcenEnd();
        if (server != null) {
            server.stopServer();
        }
    }

    public static final boolean levelSetBlock(Level level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, int flags, int recursionLeft) {
        if (level == null) {
            return false;
        }
        if (net.minecraft.lessiertranscen.block.EternalIceBlock.blockLevelSet(level, pos, state)) {
            return false;
        }
        return level.setBlock(pos, state, flags, recursionLeft);
    }

    public static final net.minecraft.world.level.block.state.BlockState chunkSetBlockState(net.minecraft.world.level.chunk.LevelChunk chunk, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, boolean isMoving) {
        if (chunk == null) {
            return null;
        }
        if (net.minecraft.lessiertranscen.block.EternalIceBlock.blockChunkSet(chunk, pos, state)) {
            return null;
        }
        return chunk.setBlockState(pos, state, isMoving);
    }

    public static final net.minecraft.world.level.block.state.BlockState sectionSetBlockState4(net.minecraft.world.level.chunk.LevelChunkSection section, int x, int y, int z, net.minecraft.world.level.block.state.BlockState state) {
        if (section == null) {
            return null;
        }
        if (net.minecraft.lessiertranscen.block.EternalIceBlock.blockSectionSet(section, x, y, z, state)) {
            return null;
        }
        return section.setBlockState(x, y, z, state);
    }

    public static final net.minecraft.world.level.block.state.BlockState sectionSetBlockState(net.minecraft.world.level.chunk.LevelChunkSection section, int x, int y, int z, net.minecraft.world.level.block.state.BlockState state, boolean useLocks) {
        if (section == null) {
            return null;
        }
        if (net.minecraft.lessiertranscen.block.EternalIceBlock.blockSectionSet(section, x, y, z, state)) {
            return null;
        }
        return section.setBlockState(x, y, z, state, useLocks);
    }

    public static final void bossSetProgress(net.minecraft.world.BossEvent event, float progress) {
        if (event == null) {
            return;
        }
        event.setProgress(AvatarAbsoluteKillClass.clampProgress(event, progress));
    }
}
