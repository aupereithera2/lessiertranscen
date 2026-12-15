package net.minecraft.lessiertranscen;

import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LargeFireball;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;

/** Guards the actual vanilla stores. Removing an entry is refused before it disappears. */
public final class nativecore_TranscenHolderProtect
{
    private static final jdk.internal.misc.Unsafe STORE_UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final long STORE_REF_WIDTH = STORE_UNSAFE.arrayIndexScale(Object[].class);
    private static final long ENTITY_TYPE_OFFSET = resolveEntityTypeOffset();
    private static final long ENTITY_LEVEL_OFFSET = resolveEntityLevelOffset();
    private static final java.util.concurrent.ConcurrentMap<Object, long[]> PROTECTED_STORES = new com.google.common.collect.MapMaker().weakKeys().makeMap();

    private static final long resolveEntityLevelOffset() {
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Entity.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                String fn = f.getName();
                if ("level".equals(fn) || "f_19853_".equals(fn)) {
                    return STORE_UNSAFE.objectFieldOffset(f);
                }
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:32", ignored); 
        }
        return -1L;
    }

    static final void ensureAvatarLevel(Entity entity, net.minecraft.world.level.Level expectedLevel) {
        if (entity == null || expectedLevel == null || ENTITY_LEVEL_OFFSET < 0L || !TranscenHiddenEntities.isAvatar(entity)) {
            return;
        }
        try {
            if (STORE_UNSAFE.getReferenceVolatile(entity, ENTITY_LEVEL_OFFSET) == null) {
                STORE_UNSAFE.putReferenceVolatile(entity, ENTITY_LEVEL_OFFSET, expectedLevel);
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:45", ignored); 
        }
    }

    public static final void transcenLevel(Entity entity, net.minecraft.world.level.Level value) {
        if (entity == null || ENTITY_LEVEL_OFFSET < 0L) {
            return;
        }
        if (value == null && transcenProtected(entity)) {
            nativecore_AvatarDefense1.transcenAttempt(entity, "field.level.null", null);
            return;
        }
        STORE_UNSAFE.putReference(entity, ENTITY_LEVEL_OFFSET, value);
    }

    public static final void transcenNoPhysics(Entity entity, boolean value) {
        if (entity == null) {
            return;
        }
        if (value && transcenProtected(entity)) {
            nativecore_AvatarDefense1.transcenAttempt(entity, "field.noPhysics", true);
            entity.noPhysics = false;
            return;
        }
        entity.noPhysics = value;
    }

    public static final net.minecraft.network.protocol.Packet<?> filterRemoveEntitiesPacket(net.minecraft.network.protocol.Packet<?> packet) {
        if (!(packet instanceof net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket)) {
            return packet;
        }
        net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket removePkt =
                (net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket) packet;
        IntList ids = removePkt.getEntityIds();
        if (ids == null || ids.isEmpty()) {
            return packet;
        }
        int n = ids.size();
        boolean hasProtected = false;
        for (int i = 0; i < n; i++) {
            if (AvatarRessurectClass.isProtectedEntityId(ids.getInt(i))) {
                hasProtected = true;
                break;
            }
        }
        if (!hasProtected) {
            return packet;
        }
        int[] kept = new int[n];
        int keptCount = 0;
        for (int i = 0; i < n; i++) {
            int id = ids.getInt(i);
            if (AvatarRessurectClass.isProtectedEntityId(id)) {
                AvatarRessurectClass.markClientResyncNeeded(id);
                nativecore_AvatarDefense1.transcenAttempt(packet, "packet.removeEntities", id);
            } else {
                kept[keptCount++] = id;
            }
        }
        if (keptCount == 0) {
            return null;
        }
        if (keptCount != n) {
            kept = Arrays.copyOf(kept, keptCount);
        }
        return new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(kept);
    }

    public static final boolean isTrackedEntityProtected(Object tracked) {
        if (tracked instanceof net.minecraft.server.level.ChunkMap.TrackedEntity) {
            Entity entity = ((net.minecraft.server.level.ChunkMap.TrackedEntity) tracked).entity;
            if (transcenProtected(entity)) {
                AvatarRessurectClass.markClientResyncNeeded(entity.getId());
                nativecore_AvatarDefense1.transcenAttempt(entity, "trackedEntity.broadcastRemoved", entity.getId());
                return true;
            }
        }
        return false;
    }

    private static final Object MIXIN_NULL_SENTINEL = new Object();
    private static final ThreadLocal<ArrayDeque<Object>> MIXIN_CIR_STACK = new ThreadLocal<>();
    private static final ThreadLocal<ArrayDeque<Object>> MIXIN_LIST_STACK = new ThreadLocal<>();

    public static final boolean isProtectedLookupArg(Object arg) {
        if (arg == null) {
            return false;
        }
        if (transcenProtected(arg)) {
            return true;
        }
        if (arg instanceof UUID) {
            return AvatarRessurectClass.transcenKnownUuid((UUID) arg);
        }
        return false;
    }

    public static final boolean isProtectedEntityId(int id) {
        return AvatarRessurectClass.isProtectedEntityId(id);
    }

    public static final boolean hasProtectedAvatarInTickList(Object list) {
        return list instanceof net.minecraft.world.level.entity.EntityTickList
                && AvatarRessurectClass.hasProtectedAvatarInTickList((net.minecraft.world.level.entity.EntityTickList) list);
    }

    private static final Object snapshotProtectedFromIterable(Iterable<?> iterable) {
        if (iterable == null) {
            return MIXIN_NULL_SENTINEL;
        }
        Object single = null;
        ArrayList<Object> multi = null;
        try {
            for (Object item : iterable) {
                if (!transcenProtected(item)) {
                    continue;
                }
                if (single == null) {
                    single = item;
                } else {
                    if (multi == null) {
                        multi = new ArrayList<>(4);
                        multi.add(single);
                    }
                    if (!containsIdentity(multi, item)) {
                        multi.add(item);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:174", ignored); 
        }
        if (multi != null) {
            return multi;
        }
        return single != null ? single : MIXIN_NULL_SENTINEL;
    }

    private static final boolean containsIdentity(Collection<?> col, Object target) {
        for (Object item : col) {
            if (item == target) {
                return true;
            }
        }
        return false;
    }

    private static final boolean iterableContainsIdentity(Iterable<?> iterable, Object target) {
        for (Object item : iterable) {
            if (item == target) {
                return true;
            }
        }
        return false;
    }

    private static final ArrayList<Object> appendHostRequiredAvatars(Object host, Object current, ArrayList<Object> required) {
        if (host instanceof net.minecraft.world.level.entity.EntitySection<?>) {
            net.minecraft.util.ClassInstanceMultiMap<?> st = ((net.minecraft.world.level.entity.EntitySection<?>) host).storage;
            if (st != null && st.allInstances != null) {
                for (Object item : st.allInstances) {
                    if (transcenProtected(item)) {
                        if (required == null) {
                            required = new ArrayList<>(2);
                        }
                        if (!containsIdentity(required, item)) {
                            required.add(item);
                        }
                    }
                }
            }
        } else if (host instanceof net.minecraft.world.level.entity.EntityLookup<?>) {
            net.minecraft.world.level.entity.EntityLookup<?> lookup = (net.minecraft.world.level.entity.EntityLookup<?>) host;
            if (lookup.byId != null) {
                for (Object item : lookup.byId.values()) {
                    if (transcenProtected(item)) {
                        if (required == null) {
                            required = new ArrayList<>(2);
                        }
                        if (!containsIdentity(required, item)) {
                            required.add(item);
                        }
                    }
                }
            }
        } else if (host instanceof net.minecraft.world.level.Level && !(current instanceof List<?>)) {
            for (Zombie avatar : AvatarEntityDefenseClass.transcenAll((net.minecraft.world.level.Level) host)) {
                if (transcenProtected(avatar)) {
                    if (required == null) {
                        required = new ArrayList<>(2);
                    }
                    if (!containsIdentity(required, avatar)) {
                        required.add(avatar);
                    }
                }
            }
        }
        return required;
    }

    public static final boolean enterMixinCirGuard(Object cirObj) {
        Object snap = MIXIN_NULL_SENTINEL;
        if (cirObj instanceof org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?>) {
            Object orig = ((org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?>) cirObj).getReturnValue();
            if (transcenProtected(orig)) {
                return true;
            }
            if (orig instanceof Iterable<?>) {
                snap = snapshotProtectedFromIterable((Iterable<?>) orig);
            }
        }
        ArrayDeque<Object> stack = MIXIN_CIR_STACK.get();
        if (stack == null) {
            stack = new ArrayDeque<>(4);
            MIXIN_CIR_STACK.set(stack);
        }
        stack.push(snap);
        return false;
    }

    @SuppressWarnings("unchecked")
    public static final void exitMixinCirGuard(Object host, Object cirObj) {
        ArrayDeque<Object> stack = MIXIN_CIR_STACK.get();
        Object snap = (stack != null && !stack.isEmpty()) ? stack.pop() : MIXIN_NULL_SENTINEL;
        if (!(cirObj instanceof org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?>)) {
            return;
        }
        org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Object> cir =
                (org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Object>) cirObj;
        Object current = cir.getReturnValue();
        ArrayList<Object> required = null;
        if (snap != MIXIN_NULL_SENTINEL) {
            if (snap instanceof ArrayList<?>) {
                required = (ArrayList<Object>) snap;
            } else {
                required = new ArrayList<>(2);
                required.add(snap);
            }
        }
        if (cir.isCancelled() && (current instanceof java.util.stream.Stream<?> || required == null)) {
            required = appendHostRequiredAvatars(host, current, required);
        }
        if (required == null || required.isEmpty()) {
            return;
        }
        if (current instanceof List<?>) {
            List<Object> list = (List<Object>) current;
            boolean missing = false;
            for (int i = 0; i < required.size(); i++) {
                if (!containsIdentity(list, required.get(i))) {
                    missing = true;
                    break;
                }
            }
            if (!missing) {
                return;
            }
            if (!cir.isCancelled()) {
                try {
                    for (int i = 0; i < required.size(); i++) {
                        Object item = required.get(i);
                        if (!containsIdentity(list, item)) {
                            list.add(item);
                        }
                    }
                    return;
                } catch (UnsupportedOperationException ignored) {
                }
            }
            ArrayList<Object> copy = new ArrayList<>(list.size() + required.size());
            copy.addAll(list);
            for (int i = 0; i < required.size(); i++) {
                Object item = required.get(i);
                if (!containsIdentity(copy, item)) {
                    copy.add(item);
                }
            }
            cir.setReturnValue(copy);
        } else if (current instanceof Iterable<?>) {
            Iterable<?> iter = (Iterable<?>) current;
            boolean missing = false;
            for (int i = 0; i < required.size(); i++) {
                if (!iterableContainsIdentity(iter, required.get(i))) {
                    missing = true;
                    break;
                }
            }
            if (!missing) {
                return;
            }
            ArrayList<Object> copy = new ArrayList<>();
            for (Object item : iter) {
                copy.add(item);
            }
            for (int i = 0; i < required.size(); i++) {
                Object item = required.get(i);
                if (!containsIdentity(copy, item)) {
                    copy.add(item);
                }
            }
            cir.setReturnValue(copy);
        } else if (cir.isCancelled() && current instanceof java.util.stream.Stream<?>) {
            ArrayList<Object> collected = new ArrayList<>();
            try {
                java.util.Iterator<?> it = ((java.util.stream.Stream<?>) current).iterator();
                while (it.hasNext()) {
                    collected.add(it.next());
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:352", ignored); 
            }
            for (int i = 0; i < required.size(); i++) {
                Object item = required.get(i);
                if (!containsIdentity(collected, item)) {
                    collected.add(item);
                }
            }
            cir.setReturnValue(collected.stream());
        }
    }

    public static final void enterMixinListGuard(Object listObj) {
        Object snap = (listObj instanceof Iterable<?>)
                ? snapshotProtectedFromIterable((Iterable<?>) listObj)
                : MIXIN_NULL_SENTINEL;
        ArrayDeque<Object> stack = MIXIN_LIST_STACK.get();
        if (stack == null) {
            stack = new ArrayDeque<>(4);
            MIXIN_LIST_STACK.set(stack);
        }
        stack.push(snap);
    }

    @SuppressWarnings("unchecked")
    public static final void exitMixinListGuard(Object listObj) {
        ArrayDeque<Object> stack = MIXIN_LIST_STACK.get();
        Object snap = (stack != null && !stack.isEmpty()) ? stack.pop() : MIXIN_NULL_SENTINEL;
        if (snap == MIXIN_NULL_SENTINEL || !(listObj instanceof List<?>)) {
            return;
        }
        List<Object> list = (List<Object>) listObj;
        try {
            if (snap instanceof ArrayList<?>) {
                ArrayList<Object> req = (ArrayList<Object>) snap;
                for (int i = 0; i < req.size(); i++) {
                    Object item = req.get(i);
                    if (!containsIdentity(list, item)) {
                        list.add(item);
                    }
                }
            } else if (!containsIdentity(list, snap)) {
                list.add(snap);
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:396", ignored); 
        }
    }

    private static final long resolveEntityTypeOffset() {
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Entity.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                String fn = f.getName();
                if ("type".equals(fn) || "f_19847_".equals(fn)) {
                    return STORE_UNSAFE.objectFieldOffset(f);
                }
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:411", ignored); 
        }
        return -1L;
    }

    static final void ensureAvatarEntityType(Entity entity) {
        if (entity == null || ENTITY_TYPE_OFFSET < 0L || !TranscenHiddenEntities.isAvatar(entity)) {
            return;
        }
        try {
            if (!TranscenMod.AVATAR.isPresent()) {
                return;
            }
            Object expected = TranscenMod.AVATAR.get();
            if (expected != null && STORE_UNSAFE.getReferenceVolatile(entity, ENTITY_TYPE_OFFSET) != expected) {
                STORE_UNSAFE.putReferenceVolatile(entity, ENTITY_TYPE_OFFSET, expected);
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:428", ignored); 
        }
    }

    public static final void guardEntityType(Entity entity, net.minecraft.world.entity.EntityType<?> value) {
        if (entity == null || ENTITY_TYPE_OFFSET < 0L) {
            return;
        }
        if (TranscenHiddenEntities.isAvatar(entity)) {
            try {
                if (TranscenMod.AVATAR.isPresent()) {
                    Object expected = TranscenMod.AVATAR.get();
                    if (expected != null) {
                        if (value != expected) {
                            nativecore_AvatarDefense1.transcenAttempt(entity, "field.type", value);
                        }
                        STORE_UNSAFE.putReferenceVolatile(entity, ENTITY_TYPE_OFFSET, expected);
                        return;
                    }
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:448", ignored); 
            }
        }
        STORE_UNSAFE.putReference(entity, ENTITY_TYPE_OFFSET, value);
    }
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, long[]> PROTECTED_STORE_RANGES = new java.util.concurrent.ConcurrentHashMap<>();

    private static final String[] SERVER_LEVEL_FIELDS = {"entityManager", "f_143244_", "entityTickList", "f_143243_", "navigatingMobs", "f_143246_", "dragonParts", "f_143247_", "chunkSource", "f_8547_", "server", "f_8548_"};
    private static final String[] SERVER_FIELDS = {"levels", "f_129762_", "resources", "f_129740_", "playerList", "f_129763_", "running", "f_129764_", "stopped", "f_129765_", "serverThread", "f_129725_"};
    private static final String[] COMMANDS_FIELDS = {"dispatcher", "f_82090_"};
    private static final String[] PERSISTENT_MANAGER_FIELDS = {"visibleEntityStorage", "f_157494_", "sectionStorage", "f_157495_", "knownUuids", "f_157491_", "callbacks", "f_157492_", "entityGetter", "f_157496_"};
    private static final String[] TRANSIENT_MANAGER_FIELDS = {"entityStorage", "f_157637_", "sectionStorage", "f_157638_", "callbacks", "f_157636_", "entityGetter", "f_157640_"};
    private static final String[] LOOKUP_FIELDS = {"byId", "f_156807_", "byUuid", "f_156808_"};
    private static final String[] SECTION_STORAGE_FIELDS = {"sections", "f_156852_", "sectionIds", "f_156853_"};
    private static final String[] TICK_LIST_FIELDS = {"active", "f_156903_", "passive", "f_156904_", "iterated", "f_156905_"};
    private static final String[] CHUNK_MAP_FIELDS = {"entityMap", "f_140150_", "level", "f_140133_"};
    private static final String[] CLIENT_LEVEL_FIELDS = {"entityStorage", "f_171631_", "tickingEntities", "f_171630_", "partEntities", "chunkSource", "f_104559_"};
    private static final String[] SECTION_FIELDS = {"storage", "f_156827_"};
    private static final String[] MULTIMAP_FIELDS = {"byClass", "f_13527_", "allInstances", "f_13529_"};
    private static final String[] ENTITY_TYPE_FIELDS = {"description", "f_20536_", "descriptionId", "f_20535_", "builtInRegistryHolder", "f_204037_"};

    private nativecore_TranscenHolderProtect()
    {}

    private static final long fieldWidth(Class<?> type) {
        if (type == boolean.class || type == byte.class) {
            return 1L;
        }
        if (type == short.class || type == char.class) {
            return 2L;
        }
        if (type == int.class || type == float.class) {
            return 4L;
        }
        if (type == long.class || type == double.class) {
            return 8L;
        }
        return STORE_REF_WIDTH > 0L ? STORE_REF_WIDTH : 8L;
    }

    private static final boolean matchesFieldName(String name, String[] candidates) {
        for (int i = 0; i < candidates.length; i++) {
            if (candidates[i].equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static final long[] resolveStoreRanges(Class<?> type, String[] fieldNames) {
        long[] cached = PROTECTED_STORE_RANGES.get(type);
        if (cached != null) {
            return cached;
        }
        long[] buf = new long[fieldNames.length * 2];
        int count = 0;
        for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            java.lang.reflect.Field[] fields = boot_AliceHotSpot.getDeclaredFieldsBypass(cur);
            for (int i = 0; i < fields.length; i++) {
                java.lang.reflect.Field field = fields[i];
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (!matchesFieldName(field.getName(), fieldNames)) {
                    continue;
                }
                try {
                    long start = STORE_UNSAFE.objectFieldOffset(field);
                    long end = start + fieldWidth(field.getType());
                    if (count + 2 > buf.length) {
                        buf = Arrays.copyOf(buf, buf.length * 2);
                    }
                    buf[count++] = start;
                    buf[count++] = end;
                } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:522", ignored); 
                }
            }
        }
        long[] ranges = count == buf.length ? buf : Arrays.copyOf(buf, count);
        long[] existing = PROTECTED_STORE_RANGES.putIfAbsent(type, ranges);
        return existing != null ? existing : ranges;
    }

    private static final void registerProtectedStore(Object store, String[] fieldNames) {
        if (store == null || PROTECTED_STORES.containsKey(store)) {
            return;
        }
        long[] ranges = resolveStoreRanges(store.getClass(), fieldNames);
        if (ranges.length > 0) {
            PROTECTED_STORES.put(store, ranges);
        }
    }

    static final void registerLookupStore(Object lookup) {
        registerProtectedStore(lookup, LOOKUP_FIELDS);
    }

    static final void registerSectionStorageStore(Object storage) {
        registerProtectedStore(storage, SECTION_STORAGE_FIELDS);
    }

    static final void registerTickListStore(Object list) {
        registerProtectedStore(list, TICK_LIST_FIELDS);
    }

    static final void registerSectionStore(net.minecraft.world.level.entity.EntitySection<?> section) {
        if (section == null) {
            return;
        }
        registerProtectedStore(section, SECTION_FIELDS);
        registerProtectedStore(section.storage, MULTIMAP_FIELDS);
    }

    static final void registerClientLevelStores(Object world, Object transientManager, Object lookup, Object sectionStorage, Object tickList) {
        registerProtectedStore(world, CLIENT_LEVEL_FIELDS);
        registerProtectedStore(transientManager, TRANSIENT_MANAGER_FIELDS);
        registerLookupStore(lookup);
        registerSectionStorageStore(sectionStorage);
        registerTickListStore(tickList);
    }

    static final void registerWorldStores(net.minecraft.world.level.Level world) {
        if (world == null) {
            return;
        }
        if (world instanceof net.minecraft.server.level.ServerLevel) {
            net.minecraft.server.level.ServerLevel serverWorld = (net.minecraft.server.level.ServerLevel) world;
            registerProtectedStore(serverWorld, SERVER_LEVEL_FIELDS);
            net.minecraft.server.MinecraftServer server = serverWorld.getServer();
            if (server != null) {
                registerProtectedStore(server, SERVER_FIELDS);
                registerProtectedStore(server.getCommands(), COMMANDS_FIELDS);
            }
            net.minecraft.world.level.entity.PersistentEntitySectionManager<?> manager = serverWorld.entityManager;
            if (manager != null) {
                registerProtectedStore(manager, PERSISTENT_MANAGER_FIELDS);
                registerLookupStore(manager.visibleEntityStorage);
                registerSectionStorageStore(manager.sectionStorage);
            }
            registerTickListStore(serverWorld.entityTickList);
            if (serverWorld.getChunkSource() != null) {
                registerProtectedStore(serverWorld.getChunkSource().chunkMap, CHUNK_MAP_FIELDS);
            }
        } else if (world.isClientSide) {
            ClientDefenseAvatar.registerClientStores(world);
        }
    }

    private static volatile Object EXTRA_MAP_0;
    private static volatile Object EXTRA_MAP_1;
    private static volatile Object EXTRA_MAP_2;
    private static volatile Object EXTRA_MAP_3;

    static final void registerInternalMaps(Object m0, Object m1, Object m2, Object m3) {
        EXTRA_MAP_0 = m0;
        EXTRA_MAP_1 = m1;
        EXTRA_MAP_2 = m2;
        EXTRA_MAP_3 = m3;
    }

    static final boolean isProtectedInternalMap(Object target) {
        return target != null && (target == PROTECTED_STORES
                || target == PROTECTED_STORE_RANGES
                || target == TranscenHiddenEntities.IDENTITIES
                || target == boot_KlassptrAvatarClass.CORE_SINGLETONS
                || target == EXTRA_MAP_0
                || target == EXTRA_MAP_1
                || target == EXTRA_MAP_2
                || target == EXTRA_MAP_3);
    }

    private static final long[] resolveActiveStoreRanges(Object target) {
        long[] ranges = PROTECTED_STORES.get(target);
        if (ranges != null) {
            return ranges;
        }
        String[] fields = null;
        if (target instanceof net.minecraft.commands.Commands) {
            fields = COMMANDS_FIELDS;
        } else if (target instanceof net.minecraft.server.MinecraftServer) {
            fields = SERVER_FIELDS;
        } else if (target instanceof net.minecraft.server.level.ServerLevel) {
            fields = SERVER_LEVEL_FIELDS;
        } else if (target instanceof net.minecraft.world.level.entity.PersistentEntitySectionManager) {
            fields = PERSISTENT_MANAGER_FIELDS;
        } else if (target instanceof net.minecraft.world.level.entity.EntityLookup) {
            fields = LOOKUP_FIELDS;
        } else if (target instanceof net.minecraft.world.entity.EntityType) {
            try {
                if (TranscenMod.AVATAR.isPresent() && target == TranscenMod.AVATAR.get()) {
                    fields = ENTITY_TYPE_FIELDS;
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:640", ignored); 
            }
        }
        return fields == null ? null : resolveStoreRanges(target.getClass(), fields);
    }

    static final boolean isProtectedStoreWrite(Object target, long offset, long bytes) {
        if (target == null) {
            return false;
        }
        if (isProtectedInternalMap(target)) {
            return true;
        }
        if (!boot_KlassptrAvatarClass.hasActiveAvatar()) {
            return false;
        }
        long[] ranges = resolveActiveStoreRanges(target);
        if (ranges == null) {
            return false;
        }
        long writeLen = bytes > 0L ? bytes : 1L;
        long writeEnd = offset + writeLen;
        for (int i = 0; i < ranges.length; i += 2) {
            if (offset < ranges[i + 1] && writeEnd > ranges[i]) {
                return true;
            }
        }
        return false;
    }

    static final boolean isProtectedStoreField(Object target, java.lang.reflect.Field field) {
        if (target == null) {
            return false;
        }
        if (isProtectedInternalMap(target)) {
            return true;
        }
        if (field == null || java.lang.reflect.Modifier.isStatic(field.getModifiers()) || !boot_KlassptrAvatarClass.hasActiveAvatar()) {
            return false;
        }
        long[] ranges = resolveActiveStoreRanges(target);
        if (ranges == null) {
            return false;
        }
        try {
            long off = STORE_UNSAFE.objectFieldOffset(field);
            long end = off + fieldWidth(field.getType());
            for (int i = 0; i < ranges.length; i += 2) {
                if (off < ranges[i + 1] && end > ranges[i]) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:692", ignored); 
        }
        return false;
    }
    static final void transcenReleaseCaps(Entity entity)
    {
        if(transcenProtected(entity))return;
        entity.valid=false;
        net.minecraftforge.common.capabilities.CapabilityDispatcher caps=entity.capabilities;
        if(caps!=null)
        {
            for(Runnable listener:new ArrayList<>(caps.listeners))
            {
                listener.run();
            }
        }
    }
    public static final boolean transcenProtected(Object value)
    {
        if (value == null) return false;
        return TranscenHiddenEntities.isAvatar(value) && nativecore_TranscenNative.isProtected(value);
    }
    private static final boolean transcenFireballActive(Object value)
    {
        return TranscenHiddenEntities.isFireball(value) && !TranscenHiddenEntities.transcenSpent((LargeFireball) value);
    }
    public static final void transcenRemoval(Entity entity,Entity.RemovalReason value)
    {if(value!=null)nativecore_AvatarDefense1.transcenAttempt(entity,"field.removalReason",value);if(value==null||(!transcenProtected(entity)&&!transcenFireballActive(entity)))entity.removalReason=value;}
    public static final void transcenCallback(Entity entity,EntityInLevelCallback value)
    {
        if((transcenProtected(entity)||transcenFireballActive(entity))&&value==EntityInLevelCallback.NULL&&entity.levelCallback!=null)
        {nativecore_AvatarDefense1.transcenAttempt(entity,"field.levelCallback.NULL",value);return;}
        entity.levelCallback=TranscenHiddenEntities.isAvatar(entity)&&value!=EntityInLevelCallback.NULL&&!(value instanceof TranscenCallback)?new TranscenCallback(entity,value):value;
    }
    public static final Entity.RemovalReason transcenRemovalCheck(Entity entity)
    {return (transcenProtected(entity)||transcenFireballActive(entity))&&entity.removalReason==null?Entity.RemovalReason.DISCARDED:entity.removalReason;}
    private static final ClassValue<long[]> CALLBACK_SECTION_OFFSETS = new ClassValue<>()
    {
        @Override
        protected final long[] computeValue(Class<?> cls)
        {
            long keyOff = -1L;
            long secOff = -1L;
            for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass())
            {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur))
                {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> ft = f.getType();
                    try
                    {
                        if (keyOff < 0L && ft == long.class)
                        {
                            keyOff = STORE_UNSAFE.objectFieldOffset(f);
                        } else if (secOff < 0L && net.minecraft.world.level.entity.EntitySection.class.isAssignableFrom(ft))
                        {
                            secOff = STORE_UNSAFE.objectFieldOffset(f);
                        }
                    } catch (Throwable ignored)
                    {
                    }
                }
            }
            return new long[]{ keyOff, secOff };
        }
    };

    /** Syncs vanilla EntitySectionManager.Callback's cached currentSectionKey/currentSection after direct section repair. */
    static final void syncEntitySectionCallback(Entity entity, long sectionKey, net.minecraft.world.level.entity.EntitySection<?> section)
    {
        if (entity == null || section == null) return;
        EntityInLevelCallback cb = entity.levelCallback;
        if (cb instanceof TranscenCallback)
        {
            cb = ((TranscenCallback) cb).delegate();
        }
        if (cb == null || cb == EntityInLevelCallback.NULL) return;
        long[] offs = CALLBACK_SECTION_OFFSETS.get(cb.getClass());
        if (offs[0] >= 0L && offs[1] >= 0L)
        {
            Object curSec = STORE_UNSAFE.getReference(cb, offs[1]);
            long curKey = STORE_UNSAFE.getLong(cb, offs[0]);
            if (curSec != section || curKey != sectionKey)
            {
                STORE_UNSAFE.putLong(cb, offs[0], sectionKey);
                STORE_UNSAFE.putReference(cb, offs[1], section);
            }
        }
    }

    private record TranscenCallback(Entity entity,EntityInLevelCallback delegate) implements EntityInLevelCallback
    {
        public final void onMove()
        {delegate.onMove();}
        public final void onRemove(Entity.RemovalReason reason)
        {nativecore_AvatarDefense1.transcenAttempt(entity,"callback.onRemove",reason);if(!transcenProtected(entity))delegate.onRemove(reason);}
    }
    public static final void transcenAdded(Entity entity,boolean value)
    {if(!value)nativecore_AvatarDefense1.transcenAttempt(entity,"field.isAddedToWorld",value);if(value||(!transcenProtected(entity)&&!transcenFireballActive(entity)))entity.isAddedToWorld=value;}
    public static final void transcenCanUpdate(Entity entity,boolean value)
    {if(!value)nativecore_AvatarDefense1.transcenAttempt(entity,"field.canUpdate",value);if(value||!transcenProtected(entity))entity.canUpdate=value;}
    public static final void transcenValid(Entity entity,boolean value)
    {if(!value)nativecore_AvatarDefense1.transcenAttempt(entity,"field.valid",value);if(value)entity.reviveCaps();else if(!transcenProtected(entity))entity.invalidateCaps();}
    public static final void transcenHurtTime(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity)&&!TranscenHiddenEntities.transcenHurtVisualAllowed((Zombie) entity))
        {if(value>0)nativecore_AvatarDefense1.transcenAttempt(entity,"field.hurtTime",value);entity.hurtTime=0;return;}
        entity.hurtTime=value;
    }
    public static final void transcenHurtDuration(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity)&&!TranscenHiddenEntities.transcenHurtVisualAllowed((Zombie) entity))
        {if(value>0)nativecore_AvatarDefense1.transcenAttempt(entity,"field.hurtDuration",value);entity.hurtDuration=0;return;}
        entity.hurtDuration=value;
    }
    public static final void transcenDeathTime(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity))
        {if(value>0)nativecore_AvatarDefense1.transcenAttempt(entity,"field.deathTime",value);entity.deathTime=0;return;}
        entity.deathTime=value;
    }
    public static final void transcenDeadField(net.minecraft.world.entity.LivingEntity entity,boolean value)
    {
        if(transcenProtected(entity))
        {if(value)nativecore_AvatarDefense1.transcenAttempt(entity,"field.dead",true);entity.dead=false;return;}
        entity.dead=value;
    }
    static final boolean transcenSectionRemoveAllowed(net.minecraft.world.level.entity.EntitySectionStorage<?> storage,long key)
    {
        if(storage==null)return true;
        net.minecraft.world.level.entity.EntitySection<?> section=storage.sections.get(key);
        if(section!=null&&section.storage!=null)
        {
            for(Object entry:section.storage.allInstances)
            {
                if(transcenProtected(entry))
                {nativecore_AvatarDefense1.transcenAttempt(entry,"sectionStorage.remove",key);return false;}
            }
        }
        return true;
    }
    private static final boolean transcenPositionBlocked(Entity entity)
    {return (transcenProtected(entity)&&!TranscenHiddenEntities.transcenPositionAllowed((Zombie) entity))||net.minecraft.lessiertranscen.EternalIceBlock.isFrozen(entity);}
    public static final void transcenPosition(Entity entity,net.minecraft.world.phys.Vec3 value)
    {if(transcenProtected(entity)&&(value==null||!Double.isFinite(value.x)||!Double.isFinite(value.y)||!Double.isFinite(value.z)))
    {nativecore_AvatarDefense1.transcenAttempt(entity,"field.position.nonfinite",value);return;}
    if(!transcenPositionBlocked(entity))entity.position=value;else if(transcenProtected(entity)&&!java.util.Objects.equals(entity.position,value))nativecore_AvatarDefense1.transcenAttempt(entity,"field.position",value);}
    public static final void transcenBlockPosition(Entity entity,net.minecraft.core.BlockPos value)
    {if(!transcenPositionBlocked(entity))entity.blockPosition=value;}
    public static final void transcenChunkPosition(Entity entity,net.minecraft.world.level.ChunkPos value)
    {if(!transcenPositionBlocked(entity))entity.chunkPosition=value;}
    public static final void transcenBox(Entity entity,net.minecraft.world.phys.AABB value)
    {if(transcenProtected(entity)&&(value==null||!Double.isFinite(value.minX)||!Double.isFinite(value.minY)||!Double.isFinite(value.minZ)||!Double.isFinite(value.maxX)||!Double.isFinite(value.maxY)||!Double.isFinite(value.maxZ)))
    {nativecore_AvatarDefense1.transcenAttempt(entity,"field.bb.nonfinite",value);return;}
    if(!transcenPositionBlocked(entity))entity.bb=value;else if(transcenProtected(entity)&&!java.util.Objects.equals(entity.bb,value))nativecore_AvatarDefense1.transcenAttempt(entity,"field.bb",value);}
    public static final void transcenUuid(Entity entity,UUID value)
    {
        if(transcenProtected(entity))
        {
            UUID original=AvatarRessurectClass.transcenSign((Zombie)entity);
            if(!original.equals(value))nativecore_AvatarDefense1.transcenAttempt(entity,"field.uuid",value);
            entity.uuid=original;entity.stringUUID=original.toString();return;
        }
        entity.uuid=value;
    }
    public static final void transcenUuidString(Entity entity,String value)
    {
        if(transcenProtected(entity))
        {
            String original=AvatarRessurectClass.transcenSign((Zombie)entity).toString();
            if(!original.equals(value))nativecore_AvatarDefense1.transcenAttempt(entity,"field.stringUUID",value);
            entity.stringUUID=original;return;
        }
        entity.stringUUID=value;
    }
    public static final void transcenDeltaMovement(Entity entity,net.minecraft.world.phys.Vec3 value)
    {if(net.minecraft.lessiertranscen.EternalIceBlock.isFrozen(entity))entity.deltaMovement=net.minecraft.world.phys.Vec3.ZERO;else entity.deltaMovement=value;}
    public static final void transcenXo(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.xo=value;}}
    public static final void transcenYo(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.yo=value;}}
    public static final void transcenZo(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.zo=value;}}
    public static final void transcenXOld(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.xOld=value;}}
    public static final void transcenYOld(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.yOld=value;}}
    public static final void transcenZOld(Object target,double value)
    {if(target instanceof Entity)
    {Entity entity=(Entity)target;if(!transcenPositionBlocked(entity))entity.zOld=value;}}
    private static final boolean transcenRotationBlocked(Entity entity)
    {return transcenProtected(entity)&&!TranscenHiddenEntities.transcenRotationAllowed((Zombie) entity);}
    public static final void transcenYaw(Entity entity,float value)
    {if(!transcenRotationBlocked(entity))entity.yRot=value;}
    public static final void transcenPitch(Entity entity,float value)
    {if(!transcenRotationBlocked(entity))entity.xRot=value;}
    public static final void transcenHead(Entity entity,float value)
    {if(!transcenRotationBlocked(entity))((net.minecraft.world.entity.LivingEntity)entity).yHeadRot=value;}
    public static final void transcenBody(Entity entity,float value)
    {if(!transcenRotationBlocked(entity))((net.minecraft.world.entity.LivingEntity)entity).yBodyRot=value;}
    // LivingEntity normalizes interpolation angles with +/-360 loops. Equivalent-angle writes
    // must complete or the vanilla loop spins forever, even when the entity is idle.
    public static final void transcenOldYaw(Entity entity,float value)
    {if(!transcenRotationBlocked(entity)||value==entity.getYRot()||value==entity.yRotO+360F||value==entity.yRotO-360F)entity.yRotO=value;}
    public static final void transcenOldPitch(Entity entity,float value)
    {if(!transcenRotationBlocked(entity)||value==entity.getXRot()||value==entity.xRotO+360F||value==entity.xRotO-360F)entity.xRotO=value;}
    public static final void transcenOldHead(Entity entity,float value)
    {net.minecraft.world.entity.LivingEntity living=(net.minecraft.world.entity.LivingEntity)entity;if(!transcenRotationBlocked(entity)||value==living.yHeadRot||value==living.yHeadRotO+360F||value==living.yHeadRotO-360F)living.yHeadRotO=value;}
    public static final void transcenOldBody(Entity entity,float value)
    {net.minecraft.world.entity.LivingEntity living=(net.minecraft.world.entity.LivingEntity)entity;if(!transcenRotationBlocked(entity)||value==living.yBodyRot||value==living.yBodyRotO+360F||value==living.yBodyRotO-360F)living.yBodyRotO=value;}
    private static final boolean transcenStored(Object value)
    {
        if(transcenProtected(value)||transcenFireballActive(value))return true;
        if(value instanceof net.minecraft.server.level.ChunkMap.TrackedEntity)
        {
            net.minecraft.server.level.ChunkMap.TrackedEntity tracked=(net.minecraft.server.level.ChunkMap.TrackedEntity)value;
            return transcenProtected(tracked.entity)||transcenFireballActive(tracked.entity);
        }
        return false;
    }
    private static final BiPredicate<Integer,Object> STORED_ID_GUARD=new BiPredicate<Integer,Object>()
    {
        @Override public final boolean test(Integer key,Object value)
        {return transcenStored(value);}
    };
    private static final BiPredicate<Object,Object> PROTECTED_MAP_GUARD=new BiPredicate<Object,Object>()
    {
        @Override public final boolean test(Object key,Object value)
        {return transcenProtected(value);}
    };
    private static final Predicate<Object> PROTECTED_OBJECT_GUARD=new Predicate<Object>()
    {
        @Override public final boolean test(Object value)
        {return transcenProtected(value);}
    };
    private static final Predicate<Object> SECTION_PROTECTED_GUARD=new Predicate<Object>()
    {
        @Override public final boolean test(Object value)
        {return transcenSectionProtected(value);}
    };
    private static final Predicate<UUID> KNOWN_UUID_GUARD=new Predicate<UUID>()
    {
        @Override public final boolean test(UUID uuid)
        {return AvatarRessurectClass.transcenKnownUuid(uuid);}
    };
    @SuppressWarnings("unchecked")
    private static final Int2ObjectMap transcenMergeIds(Int2ObjectMap old,Int2ObjectMap incoming)
    {
        Int2ObjectMap result=incoming;
        if(old!=null)for(Object object:old.int2ObjectEntrySet())
        {
            Int2ObjectMap.Entry entry=(Int2ObjectMap.Entry)object;
            if(transcenStored(entry.getValue())&&result.get(entry.getIntKey())!=entry.getValue())
            {
                nativecore_AvatarDefense1.transcenAttempt(entry.getValue(),"replace.idMap",entry.getIntKey());
                if(result==incoming)result=new Int2ObjectOpenHashMap(incoming);
                result.put(entry.getIntKey(),entry.getValue());
            }
        }
        return transcenIds(result,STORED_ID_GUARD);
    }
    @SuppressWarnings("unchecked")
    private static final List transcenMergeList(List old,List incoming)
    {
        List result=incoming;
        if(old!=null)for(Object value:old)if(transcenSectionProtected(value)&&!result.contains(value))
        {
            if(result==incoming)result=new ArrayList(incoming);result.add(value);
        }
        return transcenList(result,SECTION_PROTECTED_GUARD);
    }
    private static final boolean transcenForeignCollection(Object value)
    {
        return value!=null&&nativecore_InterceptedWhitelist.isForeign(value.getClass());
    }
    /** Field replacement is guarded as well as remove/clear; replacement stores retain protected entries. */
    @SuppressWarnings("unchecked")
    public static final Object transcenStorage(Object owner,Object proposed,String field)
    {
        if(proposed==null)return proposed;
        boolean foreignProposed=transcenForeignCollection(proposed);
        if(owner instanceof net.minecraft.world.level.entity.EntityLookup)
        {
            net.minecraft.world.level.entity.EntityLookup lookup=(net.minecraft.world.level.entity.EntityLookup)owner;
            if(field.equals("byId")||field.equals("f_156807_"))
            {
                if(lookup.byId instanceof TranscenIds&&(foreignProposed||lookup.byId==proposed))return lookup.byId;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                return transcenMergeIds(lookup.byId,(Int2ObjectMap)proposed);
            }
            if(field.equals("byUuid")||field.equals("f_156808_"))
            {
                if(lookup.byUuid instanceof TranscenMap&&(foreignProposed||lookup.byUuid==proposed))return lookup.byUuid;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                Map next=(Map)proposed;if(lookup.byUuid!=null)for(Object object:lookup.byUuid.entrySet())
                {
                    Map.Entry entry=(Map.Entry)object;if(transcenProtected(entry.getValue())&&next.get(entry.getKey())!=entry.getValue())
                    {
                        if(next==proposed)next=new HashMap(next);next.put(entry.getKey(),entry.getValue());
                    }
                }
                return transcenMap(next,PROTECTED_MAP_GUARD);
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntityTickList&&(field.equals("active")||field.equals("f_156903_")))
        {
            net.minecraft.world.level.entity.EntityTickList ticks=(net.minecraft.world.level.entity.EntityTickList)owner;
            if(ticks.active instanceof TranscenIds&&proposed!=ticks.passive&&(foreignProposed||ticks.active==proposed))return ticks.active;
            if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
            return transcenMergeIds(ticks.active,(Int2ObjectMap)proposed);
        }
        if(owner instanceof net.minecraft.server.level.ChunkMap&&(field.equals("entityMap")||field.equals("f_140150_")))
        {
            net.minecraft.server.level.ChunkMap map=(net.minecraft.server.level.ChunkMap)owner;
            if(map.entityMap instanceof TranscenIds&&(foreignProposed||map.entityMap==proposed))return map.entityMap;
            if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
            return transcenMergeIds(map.entityMap,(Int2ObjectMap)proposed);
        }
        if(owner instanceof net.minecraft.server.level.ServerLevel)
        {
            net.minecraft.server.level.ServerLevel world=(net.minecraft.server.level.ServerLevel)owner;
            if((field.equals("entityManager")||field.equals("f_143244_"))&&world.entityManager!=null&&!AvatarEntityDefenseClass.transcenAll(world).isEmpty())return world.entityManager;
            if((field.equals("entityTickList")||field.equals("f_143243_"))&&world.entityTickList!=null&&!AvatarEntityDefenseClass.transcenAll(world).isEmpty())return world.entityTickList;
            if(field.equals("navigatingMobs")||field.equals("f_143246_"))
            {
                if(world.navigatingMobs instanceof TranscenSet&&(foreignProposed||world.navigatingMobs==proposed))return world.navigatingMobs;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                Set next=(Set)proposed;if(world.navigatingMobs!=null)for(Object entity:world.navigatingMobs)if(transcenProtected(entity)&&!next.contains(entity))
                {
                    if(next==proposed)next=new HashSet(next);next.add(entity);
                }
                return transcenSet(next,PROTECTED_OBJECT_GUARD);
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.PersistentEntitySectionManager)
        {
            net.minecraft.world.level.entity.PersistentEntitySectionManager manager=(net.minecraft.world.level.entity.PersistentEntitySectionManager)owner;
            if((field.equals("visibleEntityStorage")||field.equals("f_157494_"))&&manager.visibleEntityStorage!=null)
            {
                for(Object entry:manager.visibleEntityStorage.byId.values())if(transcenProtected(entry))return manager.visibleEntityStorage;
            }
            if((field.equals("sectionStorage")||field.equals("f_157495_"))&&manager.sectionStorage!=null&&manager.visibleEntityStorage!=null)
            {
                for(Object entry:manager.visibleEntityStorage.byId.values())if(transcenProtected(entry))return manager.sectionStorage;
            }
            if(field.equals("knownUuids")||field.equals("f_157491_"))
            {
                if(manager.knownUuids instanceof TranscenSet&&(foreignProposed||manager.knownUuids==proposed))return manager.knownUuids;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                Set<UUID> next=(Set<UUID>)proposed;
                if(manager.knownUuids!=null)for(Object value:manager.knownUuids)if(value instanceof UUID)
                {
                    UUID uuid=(UUID)value;
                    if(AvatarRessurectClass.transcenKnownUuid(uuid)&&!next.contains(uuid))
                    {
                        if(next==proposed)next=new HashSet<>(next);next.add(uuid);
                    }
                }
                return transcenSet(next,KNOWN_UUID_GUARD);
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntitySectionStorage&&(field.equals("sections")||field.equals("f_156852_")))
        {
            net.minecraft.world.level.entity.EntitySectionStorage sections=(net.minecraft.world.level.entity.EntitySectionStorage)owner;
            if(sections.sections!=null)
            {
                for(Object secObj:sections.sections.values())
                {
                    if(secObj instanceof net.minecraft.world.level.entity.EntitySection<?>)
                    {
                        net.minecraft.world.level.entity.EntitySection<?> section=(net.minecraft.world.level.entity.EntitySection<?>)secObj;
                        if(section.storage!=null)
                        {
                            for(Object entry:section.storage.allInstances)if(transcenProtected(entry))return sections.sections;
                        }
                    }
                }
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntitySection&&(field.equals("storage")||field.equals("f_156827_")))
        {
            net.minecraft.world.level.entity.EntitySection section=(net.minecraft.world.level.entity.EntitySection)owner;
            if(section.storage!=null)
            {
                for(Object entry:section.storage.allInstances)if(transcenProtected(entry))return section.storage;
            }
        }
        if(owner instanceof net.minecraft.util.ClassInstanceMultiMap)
        {
            net.minecraft.util.ClassInstanceMultiMap storage=(net.minecraft.util.ClassInstanceMultiMap)owner;
            if(field.equals("allInstances")||field.equals("f_13529_"))
            {
                if(storage.allInstances instanceof TranscenList&&(foreignProposed||storage.allInstances==proposed))return storage.allInstances;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                return transcenMergeList(storage.allInstances,(List)proposed);
            }
            if(field.equals("byClass")||field.equals("f_13527_"))
            {
                if(storage.byClass instanceof TranscenTypes&&(foreignProposed||storage.byClass==proposed))return storage.byClass;
                if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
                Map<Class<?>,List<Object>> next=(Map)proposed;
                if(storage.byClass!=null)for(Object object:storage.byClass.entrySet())
                {
                    Map.Entry<Class<?>,List<Object>> entry=(Map.Entry<Class<?>,List<Object>>)object;
                    boolean hasProtected=false;
                    for(Object item:entry.getValue())
                    {
                        if(transcenSectionProtected(item))
                        {hasProtected=true;break;}
                    }
                    if(hasProtected)
                    {
                        if(next==proposed)next=new HashMap<>(next);
                        next.put(entry.getKey(),transcenMergeList(entry.getValue(),next.getOrDefault(entry.getKey(),List.of())));
                    }
                }
                return transcenTypes(next);
            }
        }
        if(foreignProposed)net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(proposed);
        return proposed;
    }

    static final <K,V> Map<K,V> transcenMap(Map<K,V> source,BiPredicate<K,V> protectedEntry)
    {
        if(source instanceof TranscenMap)return source;
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(source);
        return new TranscenMap<>(source,protectedEntry);
    }
    static final <V> Int2ObjectMap<V> transcenIds(Int2ObjectMap<V> source,BiPredicate<Integer,V> protectedEntry)
    {
        if(source instanceof TranscenIds)return source;
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(source);
        return new TranscenIds<>(source,protectedEntry);
    }
    static final <V> List<V> transcenList(List<V> source,Predicate<V> protectedValue)
    {
        if(source instanceof TranscenList)return source;
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(source);
        return new TranscenList<>(source,protectedValue);
    }
    static final boolean transcenSectionProtected(Object value)
    {return transcenProtected(value)&&!TranscenHiddenEntities.transcenPositionAllowed((Zombie) value);}
    static final <V> Map<Class<?>,List<V>> transcenTypes(Map<Class<?>,List<V>> source)
    {
        if(source instanceof TranscenTypes)return source;
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(source);
        return new TranscenTypes<>(source);
    }
    static final <V> Set<V> transcenSet(Set<V> source,Predicate<V> protectedValue)
    {
        if(source instanceof TranscenSet)return source;
        net.minecraft.lessiertranscen.boot_KlassptrAvatarClass.downgradeForeignCollection(source);
        return new TranscenSet<>(source,protectedValue);
    }
    private static final class TranscenMap<K,V> extends AbstractMap<K,V>
    {
        private final Map<K,V> delegate;
        private final BiPredicate<K,V> guard;
        TranscenMap(Map<K,V> source,BiPredicate<K,V> guard)
        {this.delegate=source;this.guard=guard;}
        public final int size()
        {return delegate.size();}
        public final boolean containsKey(Object key)
        {return delegate.containsKey(key);}
        public final V get(Object key)
        {return delegate.get(key);}
        public final V put(K key,V value)
        {V old=delegate.get(key);if(old!=null&&old!=value&&guard.test(key,old))
        {nativecore_AvatarDefense1.transcenAttempt(old,"map.put",key);return old;}return delegate.put(key,value);}
        @SuppressWarnings("unchecked") public final V remove(Object key)
        {V old=delegate.get(key);if(old!=null&&guard.test((K)key,old))
        {nativecore_AvatarDefense1.transcenAttempt(old,"map.remove",key);return null;}return delegate.remove(key);}
        public final Set<Entry<K,V>> entrySet()
        {return new AbstractSet<>()
        {
            public final int size()
            {return delegate.size();}
            public final Iterator<Entry<K,V>> iterator()
            {final Iterator<Entry<K,V>> iterator=delegate.entrySet().iterator();return new Iterator<>()
            {
                private Entry<K,V> current;
                public final boolean hasNext()
                {return iterator.hasNext();}
                public final Entry<K,V> next()
                {current=iterator.next();final K key=current.getKey();return new SimpleEntry<>(key,current.getValue())
                {
                    public final V setValue(V value)
                    {V old=TranscenMap.this.put(key,value);super.setValue(TranscenMap.this.get(key));return old;}
                };}
                public final void remove()
                {if(current==null)throw new IllegalStateException();if(!guard.test(current.getKey(),current.getValue()))iterator.remove();else nativecore_AvatarDefense1.transcenAttempt(current.getValue(),"map.iterator.remove",current.getKey());current=null;}
            };}
        };}
    }
    static final Object unwrapTranscenIdsSource(Object map) {
        if (map instanceof TranscenIds) {
            return ((TranscenIds<?>) map).source;
        }
        return null;
    }

    private static final class TranscenIds<V> extends AbstractInt2ObjectMap<V>
    {
        private final Int2ObjectMap<V> source;
        private final BiPredicate<Integer,V> guard;
        private final int sourceKlass;
        TranscenIds(Int2ObjectMap<V> source,BiPredicate<Integer,V> guard)
        {
            this.source=source;
            this.guard=guard;
            int nk=0;
            if(source!=null&&boot_KlassptrAvatarClass.COMPRESSED_KLASS)
            {
                Class<?> sc=source.getClass();
                if(!java.lang.reflect.Modifier.isAbstract(sc.getModifiers()))
                {
                    nk=boot_KlassptrAvatarClass.canonicalNarrowKlass(sc);
                }
                if(nk==0)
                {
                    nk=boot_KlassptrAvatarClass.canonicalNarrowKlass(Int2ObjectLinkedOpenHashMap.class);
                }
            }
            this.sourceKlass=nk;
        }
        final void ensureSourceKlass()
        {
            if(source!=null&&sourceKlass!=0&&boot_KlassptrAvatarClass.COMPRESSED_KLASS)
            {
                if(java.lang.reflect.Modifier.isAbstract(source.getClass().getModifiers()))
                {
                    STORE_UNSAFE.putIntVolatile(source,boot_KlassptrAvatarClass.NARROW_KLASS_OFFSET,sourceKlass);
                }
            }
        }
        public final int size()
        {
            ensureSourceKlass();
            try{return source.size();}
            catch(AbstractMethodError e){ net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:1184", e); ensureSourceKlass();return source.size();}
        }
        public final boolean containsKey(int key)
        {
            ensureSourceKlass();
            try{return source.containsKey(key);}
            catch(AbstractMethodError e){ net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:1190", e); ensureSourceKlass();return source.containsKey(key);}
        }
        public final V get(int key)
        {
            ensureSourceKlass();
            try{return source.get(key);}
            catch(AbstractMethodError e){ net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:1196", e); ensureSourceKlass();return source.get(key);}
        }
        public final V put(int key,V value)
        {
            ensureSourceKlass();
            V old;
            try{old=source.get(key);}
            catch(AbstractMethodError e){ net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:1203", e); ensureSourceKlass();old=source.get(key);}
            if(old!=null&&old!=value&&guard.test(key,old))
            {nativecore_AvatarDefense1.transcenAttempt(old,"map.put",key);return old;}
            return source.put(key,value);
        }
        public final V remove(int key)
        {
            ensureSourceKlass();
            V old;
            try{old=source.get(key);}
            catch(AbstractMethodError e){ net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_TranscenHolderProtect.java:1213", e); ensureSourceKlass();old=source.get(key);}
            if(old!=null&&guard.test(key,old))
            {nativecore_AvatarDefense1.transcenAttempt(old,"map.remove",key);return null;}
            return source.remove(key);
        }
        public final void clear()
        {ObjectIterator<Int2ObjectMap.Entry<V>> iterator=int2ObjectEntrySet().iterator();while(iterator.hasNext())
        {Int2ObjectMap.Entry<V> entry=iterator.next();if(!guard.test(entry.getIntKey(),entry.getValue()))iterator.remove();}}
        public final ObjectSet<Int2ObjectMap.Entry<V>> int2ObjectEntrySet()
        {return new AbstractObjectSet<>()
        {
            public final int size()
            {ensureSourceKlass();return source.size();}
            public final ObjectIterator<Int2ObjectMap.Entry<V>> iterator()
            {ensureSourceKlass();final ObjectIterator<Int2ObjectMap.Entry<V>> iterator=source.int2ObjectEntrySet().iterator();return new ObjectIterator<>()
            {
                private Int2ObjectMap.Entry<V> current;
                public final boolean hasNext()
                {return iterator.hasNext();}
                public final Int2ObjectMap.Entry<V> next()
                {current=iterator.next();final int key=current.getIntKey();return new BasicEntry<>(key,current.getValue())
                {
                    public final V setValue(V value)
                    {return TranscenIds.this.put(key,value);}
                };}
                public final void remove()
                {if(current==null)throw new IllegalStateException();if(!guard.test(current.getIntKey(),current.getValue()))iterator.remove();else nativecore_AvatarDefense1.transcenAttempt(current.getValue(),"map.iterator.remove",current.getIntKey());current=null;}
            };}
        };}
    }
    private static final class TranscenList<V> extends AbstractList<V>
    {
        private final List<V> delegate;
        private final Predicate<V> guard;
        TranscenList(List<V> source,Predicate<V> guard)
        {delegate=source;this.guard=guard;}
        public final V get(int index)
        {return delegate.get(index);}
        public final int size()
        {return delegate.size();}
        public final V set(int index,V value)
        {V old=get(index);if(old!=value&&guard.test(old))
        {nativecore_AvatarDefense1.transcenAttempt(old,"list.set",index);return old;}return delegate.set(index,value);}
        public final void add(int index,V value)
        {delegate.add(index,value);}
        public final V remove(int index)
        {V old=get(index);if(guard.test(old))
        {nativecore_AvatarDefense1.transcenAttempt(old,"list.removeIndex",index);return old;}return delegate.remove(index);}
        public final boolean remove(Object value)
        {int index=delegate.indexOf(value);if(index<0)return false;if(guard.test(delegate.get(index)))
        {nativecore_AvatarDefense1.transcenAttempt(value,"list.remove",index);return false;}delegate.remove(index);return true;}
        public final boolean removeIf(final Predicate<? super V> filter)
        {
            return delegate.removeIf(new Predicate<V>()
            {
                @Override
                public final boolean test(V value)
                {
                    if(guard.test(value))
                    {nativecore_AvatarDefense1.transcenAttempt(value,"list.protectedFilterSkip",filter.getClass().getName());return false;}
                    return filter.test(value);
                }
            });
        }
        public final void clear()
        {
            removeIf(new Predicate<V>()
            {
                @Override public final boolean test(V value)
                {return true;}
            });
        }
        public final boolean removeAll(final Collection<?> values)
        {
            return removeIf(new Predicate<V>()
            {
                @Override public final boolean test(V value)
                {return values.contains(value);}
            });
        }
        public final boolean retainAll(final Collection<?> values)
        {
            return removeIf(new Predicate<V>()
            {
                @Override public final boolean test(V value)
                {return !values.contains(value);}
            });
        }
        protected final void removeRange(int from,int to)
        {for(int i=to-1;i>=from;i--)if(!guard.test(delegate.get(i)))delegate.remove(i);}
        public final Iterator<V> iterator()
        {return listIterator(0);}
        public final ListIterator<V> listIterator(int start)
        {
            if(start<0||start>size())throw new IndexOutOfBoundsException(start);
            return new ListIterator<>()
            {
                private int cursor=start,last=-1;
                public final boolean hasNext()
                {return cursor<size();}public final boolean hasPrevious()
                {return cursor>0;}
                public final int nextIndex()
                {return cursor;}public final int previousIndex()
                {return cursor-1;}
                public final V next()
                {if(!hasNext())throw new NoSuchElementException();last=cursor++;return get(last);}
                public final V previous()
                {if(!hasPrevious())throw new NoSuchElementException();last=--cursor;return get(last);}
                public final void remove()
                {if(last<0)throw new IllegalStateException();if(!guard.test(delegate.get(last)))
                {delegate.remove(last);if(last<cursor)cursor--;}else nativecore_AvatarDefense1.transcenAttempt(delegate.get(last),"list.iterator.remove",last);last=-1;}
                public final void set(V value)
                {if(last<0)throw new IllegalStateException();TranscenList.this.set(last,value);}
                public final void add(V value)
                {TranscenList.this.add(cursor++,value);last=-1;}
            };
        }
    }
    private static final class TranscenTypes<V> extends AbstractMap<Class<?>,List<V>>
    {
        private final Map<Class<?>,List<V>> delegate;
        @SuppressWarnings("unchecked")
        TranscenTypes(Map<Class<?>,List<V>> source)
        {
            Predicate<V> sectionGuard=(Predicate<V>)SECTION_PROTECTED_GUARD;
            for(Map.Entry<Class<?>,List<V>> entry:source.entrySet())
            {
                entry.setValue(transcenList(entry.getValue(),sectionGuard));
            }
            delegate=transcenMap(source,new BiPredicate<Class<?>,List<V>>()
            {
                @Override
                public final boolean test(Class<?> type,List<V> list)
                {
                    for(V item:list)
                    {
                        if(transcenSectionProtected(item))return true;
                    }
                    return false;
                }
            });
        }
        public final List<V> get(Object key)
        {return delegate.get(key);}
        public final boolean containsKey(Object key)
        {return delegate.containsKey(key);}
        @SuppressWarnings("unchecked")
        public final List<V> put(Class<?> type,List<V> list)
        {return delegate.put(type,transcenList(list,(Predicate<V>)SECTION_PROTECTED_GUARD));}
        public final Set<Map.Entry<Class<?>,List<V>>> entrySet()
        {return delegate.entrySet();}
    }
    private static final class TranscenSet<V> extends AbstractSet<V>
    {
        private final Set<V> delegate;private final Predicate<V> guard;
        TranscenSet(Set<V> source,Predicate<V> guard)
        {delegate=source;this.guard=guard;}
        public final int size()
        {return delegate.size();}
        public final boolean contains(Object value)
        {return delegate.contains(value);}
        public final boolean add(V value)
        {return delegate.add(value);}
        public final Iterator<V> iterator()
        {final Iterator<V> iterator=delegate.iterator();return new Iterator<>()
        {
            private V current;private boolean ready;
            public final boolean hasNext()
            {return iterator.hasNext();}
            public final V next()
            {ready=true;return current=iterator.next();}
            public final void remove()
            {if(!ready)throw new IllegalStateException();if(!guard.test(current))iterator.remove();else nativecore_AvatarDefense1.transcenAttempt(current,"set.iterator.remove",null);ready=false;}
        };}
    }
}
