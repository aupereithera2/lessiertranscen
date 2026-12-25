package net.minecraftforge.lessiertranscen;

import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LargeFireball;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;

/** Guards the actual vanilla stores. Removing an entry is refused before it disappears. */
public final class TranscenHolderProtect
{
    private static final jdk.internal.misc.Unsafe STORE_UNSAFE = boot_AliceHotSpot.UNSAFE;
    private static final long STORE_REF_WIDTH = STORE_UNSAFE != null
            ? boot_DirectMemory.directArrayIndexScale(Object[].class)
            : boot_DirectMemory.directArrayIndexScale(Object[].class);
    private static final long ENTITY_TYPE_OFFSET = resolveEntityTypeOffset();
    private static final long ENTITY_LEVEL_OFFSET = resolveEntityLevelOffset();
    private static final java.util.concurrent.ConcurrentMap<Object, long[]> PROTECTED_STORES = new TranscenWeakIdentityMap<>();
    private static final java.util.concurrent.ConcurrentMap<Object, Boolean> PROTECTED_INTERNAL_ARRAYS = new TranscenWeakIdentityMap<>();
    private static final java.util.concurrent.ConcurrentMap<Object, Boolean> PROTECTED_INTERNAL_CONTAINERS = new TranscenWeakIdentityMap<>();
    private static final long ARRAYLIST_ELEMENTDATA_OFFSET = resolveInstanceFieldOffset(ArrayList.class, "elementData");
    private static final ThreadLocal<Boolean> IN_CONTAINER_SCAN = new ThreadLocal<>();

    private static final ClassValue<Boolean> OWN_ARRAY_CLASS = new ClassValue<>() {
        @Override
        protected final Boolean computeValue(Class<?> cls) {
            if (cls == null || !cls.isArray()) {
                return Boolean.FALSE;
            }
            Class<?> comp = cls.getComponentType();
            while (comp != null && comp.isArray()) {
                comp = comp.getComponentType();
            }
            return Boolean.valueOf(comp != null && InterceptedWhitelist.isOwn(comp));
        }
    };

    static {
        // Prevent HotSpot 17 C2 from inlining foreign array-write guards into wrapAllTryCatchNode
        // foreign callers (avoids C2 GraphKit::use_exception_state CastPPNode crash on GhostProbe::coords
        // while keeping these guard methods themselves fully C2-compiled and 100% active).
        boot_AliceHotSpot.markMethodDontInline(TranscenHolderProtect.class, "guardedArrayStore", "([Ljava/lang/Object;ILjava/lang/Object;)V");
        boot_AliceHotSpot.markMethodDontInline(TranscenHolderProtect.class, "guardedArrayCopy", "(Ljava/lang/Object;ILjava/lang/Object;II)V");
        boot_AliceHotSpot.markMethodDontInline(TranscenHolderProtect.class, "guardedArraysFill", "([Ljava/lang/Object;Ljava/lang/Object;)V");
        boot_AliceHotSpot.markMethodDontInline(TranscenHolderProtect.class, "guardedArraysFillRange", "([Ljava/lang/Object;IILjava/lang/Object;)V");
    }

    private static final long resolveInstanceFieldOffset(Class<?> owner, String name) {
        try {
            for (Class<?> cur = owner; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && name.equals(f.getName())) {
                        return boot_DirectMemory.directObjectFieldOffset(f);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return -1L;
    }

    static final void registerProtectedArray(Object arr) {
        if (arr != null && arr.getClass().isArray()) {
            PROTECTED_INTERNAL_ARRAYS.putIfAbsent(arr, Boolean.TRUE);
        }
    }

    static final void registerProtectedContainer(Object container) {
        if (container == null) {
            return;
        }
        PROTECTED_INTERNAL_CONTAINERS.putIfAbsent(container, Boolean.TRUE);
        try {
            String cn = container.getClass().getName();
            if (cn.startsWith("java.util.Collections$Synchronized") || cn.startsWith("java.util.Collections$SetFromMap")) {
                for (Class<?> cur = container.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                    for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                            continue;
                        }
                        String fn = f.getName();
                        if ("m".equals(fn) || "c".equals(fn) || "s".equals(fn)) {
                            Object inner = boot_DirectMemory.directGetReference(container, boot_DirectMemory.directObjectFieldOffset(f));
                            if (inner != null && inner != container && !PROTECTED_INTERNAL_CONTAINERS.containsKey(inner)) {
                                registerProtectedContainer(inner);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    static final boolean isProtectedInternalArray(Object arr) {
        if (arr == null) {
            return false;
        }
        Class<?> cls = arr.getClass();
        if (!cls.isArray()) {
            return false;
        }
        return OWN_ARRAY_CLASS.get(cls) == Boolean.TRUE || PROTECTED_INTERNAL_ARRAYS.containsKey(arr);
    }

    private static final boolean isProtectedArrayElement(Object existing) {
        if (existing == null) {
            return false;
        }
        if (transcenProtected(existing) || boot_KlassptrAvatarClass.isOwnOrAvatarTarget(existing)) {
            return true;
        }
        if (existing instanceof UUID && AvatarRessurectClass.transcenKnownUuid((UUID) existing)) {
            return true;
        }
        if (existing instanceof net.minecraft.server.level.ChunkMap.TrackedEntity) {
            return transcenProtected(((net.minecraft.server.level.ChunkMap.TrackedEntity) existing).entity);
        }
        if (existing instanceof net.minecraft.world.level.entity.EntitySection<?>) {
            return isProtectedSectionObj(existing);
        }
        if (existing instanceof Map.Entry<?, ?>) {
            try {
                Map.Entry<?, ?> e = (Map.Entry<?, ?>) existing;
                Object v = e.getValue();
                if (v != null && (transcenProtected(v) || boot_KlassptrAvatarClass.isOwnOrAvatarTarget(v))) {
                    return true;
                }
                Object k = e.getKey();
                if (k instanceof UUID && AvatarRessurectClass.transcenKnownUuid((UUID) k)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Foreign bytecode {@code AASTORE} guard: blocks overwriting slots of our own/internal arrays
     * or any reference-array slot currently holding a protected Avatar, TrackedEntity, EntitySection,
     * Map.Entry, or Avatar UUID, while preserving exact JVM NPE / AIOOBE / ArrayStoreException semantics.
     */
    public static final void guardedArrayStore(Object[] arr, int index, Object val) {
        if (arr != null) {
            Class<?> cls = arr.getClass();
            if (OWN_ARRAY_CLASS.get(cls) == Boolean.TRUE || PROTECTED_INTERNAL_ARRAYS.containsKey(arr)) {
                return;
            }
            if (index >= 0 && index < arr.length) {
                Object existing = arr[index];
                if (existing != null && existing != val
                        && boot_KlassptrAvatarClass.hasActiveAvatar()
                        && isProtectedArrayElement(existing)) {
                    AvatarDefense1.transcenAttempt(existing, "aastore", index);
                    return;
                }
            }
        }
        arr[index] = val;
    }

    /** Foreign {@code System.arraycopy} guard protecting own/internal arrays and active Avatar slots. */
    public static final void guardedArrayCopy(Object src, int srcPos, Object dest, int destPos, int length) {
        if (dest != null && length > 0) {
            Class<?> destCls = dest.getClass();
            if (destCls.isArray()) {
                if (OWN_ARRAY_CLASS.get(destCls) == Boolean.TRUE || PROTECTED_INTERNAL_ARRAYS.containsKey(dest)) {
                    return;
                }
                if (dest instanceof Object[] && boot_KlassptrAvatarClass.hasActiveAvatar()) {
                    Object[] destArr = (Object[]) dest;
                    if (destPos >= 0 && destPos + length <= destArr.length) {
                        Object[] srcArr = src instanceof Object[] ? (Object[]) src : null;
                        for (int i = 0; i < length; i++) {
                            Object existing = destArr[destPos + i];
                            if (existing != null && isProtectedArrayElement(existing)) {
                                Object incoming = (srcArr != null && srcPos >= 0 && srcPos + i < srcArr.length)
                                        ? srcArr[srcPos + i] : null;
                                if (incoming != existing) {
                                    AvatarDefense1.transcenAttempt(existing, "arraycopy", destPos + i);
                                    return;
                                }
                            }
                        }
                    }
                }
            }
        }
        System.arraycopy(src, srcPos, dest, destPos, length);
    }

    /** Foreign {@code Arrays.fill(Object[], Object)} surgical guard. */
    public static final void guardedArraysFill(Object[] a, Object val) {
        if (a == null) {
            Arrays.fill(a, val);
            return;
        }
        if (OWN_ARRAY_CLASS.get(a.getClass()) == Boolean.TRUE || PROTECTED_INTERNAL_ARRAYS.containsKey(a)) {
            return;
        }
        if (!boot_KlassptrAvatarClass.hasActiveAvatar()) {
            Arrays.fill(a, val);
            return;
        }
        for (int i = 0; i < a.length; i++) {
            Object existing = a[i];
            if (existing != null && existing != val && isProtectedArrayElement(existing)) {
                AvatarDefense1.transcenAttempt(existing, "arrays.fill", i);
                continue;
            }
            a[i] = val;
        }
    }

    /** Foreign {@code Arrays.fill(Object[], int, int, Object)} surgical guard. */
    public static final void guardedArraysFillRange(Object[] a, int fromIndex, int toIndex, Object val) {
        if (a == null || fromIndex > toIndex || fromIndex < 0 || toIndex > a.length) {
            Arrays.fill(a, fromIndex, toIndex, val);
            return;
        }
        if (OWN_ARRAY_CLASS.get(a.getClass()) == Boolean.TRUE || PROTECTED_INTERNAL_ARRAYS.containsKey(a)) {
            return;
        }
        if (!boot_KlassptrAvatarClass.hasActiveAvatar()) {
            Arrays.fill(a, fromIndex, toIndex, val);
            return;
        }
        for (int i = fromIndex; i < toIndex; i++) {
            Object existing = a[i];
            if (existing != null && existing != val && isProtectedArrayElement(existing)) {
                AvatarDefense1.transcenAttempt(existing, "arrays.fillRange", i);
                continue;
            }
            a[i] = val;
        }
    }

    /**
     * Blocks foreign raw Unsafe / Field.set* / VarHandle writes directly into JDK/fastutil
     * container internal fields (e.g. {@code ArrayList.size}, {@code elementData}, {@code HashMap.table},
     * fastutil {@code value}/{@code size}) whenever that container currently holds a protected Avatar,
     * TrackedEntity, EntitySection, or known Avatar UUID.
     */
    static final boolean isProtectedContainerInternalWrite(Object target) {
        if (target == null || !boot_KlassptrAvatarClass.hasActiveAvatar()) {
            return false;
        }
        String cn = target.getClass().getName();
        if (!cn.startsWith("java.util.") && !cn.startsWith("it.unimi.dsi.fastutil.")) {
            return false;
        }
        if (Boolean.TRUE.equals(IN_CONTAINER_SCAN.get())) {
            return false;
        }
        IN_CONTAINER_SCAN.set(Boolean.TRUE);
        try {
            if (target instanceof ArrayList<?> && ARRAYLIST_ELEMENTDATA_OFFSET > 0L) {
                Object elemObj = boot_DirectMemory.directGetReference(target, ARRAYLIST_ELEMENTDATA_OFFSET);
                if (elemObj instanceof Object[]) {
                    Object[] arr = (Object[]) elemObj;
                    for (int i = 0; i < arr.length; i++) {
                        Object item = arr[i];
                        if (item != null && isProtectedArrayElement(item)) {
                            return true;
                        }
                    }
                }
                return false;
            }
            if (target instanceof Collection<?>) {
                for (Object item : (Collection<?>) target) {
                    if (item != null && isProtectedArrayElement(item)) {
                        return true;
                    }
                }
                return false;
            }
            if (target instanceof Int2ObjectMap<?>) {
                Int2ObjectMap<?> im = (Int2ObjectMap<?>) target;
                int[] ids = AvatarRessurectClass.protectedIdSnapshot();
                for (int i = 0; i < ids.length; i++) {
                    Object v = im.get(ids[i]);
                    if (v != null && isProtectedArrayElement(v)) {
                        return true;
                    }
                }
                return false;
            }
            if (target instanceof Long2ObjectMap<?>) {
                for (Object v : ((Long2ObjectMap<?>) target).values()) {
                    if (v != null && isProtectedArrayElement(v)) {
                        return true;
                    }
                }
                return false;
            }
            if (target instanceof Map<?, ?>) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) target).entrySet()) {
                    Object v = entry.getValue();
                    if (v != null && isProtectedArrayElement(v)) {
                        return true;
                    }
                    Object k = entry.getKey();
                    if (k != null && isProtectedArrayElement(k)) {
                        return true;
                    }
                }
                return false;
            }
        } catch (Throwable ignored) {
        } finally {
            IN_CONTAINER_SCAN.set(Boolean.FALSE);
        }
        return false;
    }

    private static final boolean isPublicGameObject(Object obj) {
        return obj instanceof Entity
                || obj instanceof net.minecraft.world.item.Item
                || obj instanceof net.minecraft.world.level.block.Block
                || obj instanceof net.minecraft.world.level.block.entity.BlockEntity;
    }

    /**
     * Blocks foreign reflective / Unsafe / VarHandle / MethodHandle reads of:
     * (1) any static field of our own classes, (2) any field of our own non-Entity/Item/Block internal objects
     * (e.g. {@code TranscenIds}, {@code TranscenMap}, {@code TranscenList}, {@code TranscenRecord}),
     * (3) any protected internal map/container or internal array.
     * Preserves normal reads on our {@code Entity}/{@code Item}/{@code Block} instances so legitimate mods stay compatible.
     */
    static final boolean isBlockedOwnReadTarget(Object target) {
        if (target == null) {
            return false;
        }
        if (target instanceof Class<?>) {
            Class<?> cls = (Class<?>) target;
            while (cls.isArray()) {
                cls = cls.getComponentType();
            }
            return cls != null && InterceptedWhitelist.isOwn(cls);
        }
        if (isProtectedInternalMap(target)) {
            return true;
        }
        Class<?> cls = target.getClass();
        if (cls.isArray()) {
            return OWN_ARRAY_CLASS.get(cls) || PROTECTED_INTERNAL_ARRAYS.containsKey(target);
        }
        return !isPublicGameObject(target) && InterceptedWhitelist.isOwn(cls);
    }

    /** Blocks leaking any protected internal container or internal array out of a foreign read. */
    static final boolean isBlockedOwnReadValue(Object val) {
        if (val == null) {
            return false;
        }
        if (isProtectedInternalMap(val)) {
            return true;
        }
        Class<?> cls = val.getClass();
        if (cls.isArray()) {
            return OWN_ARRAY_CLASS.get(cls) || PROTECTED_INTERNAL_ARRAYS.containsKey(val);
        }
        return !isPublicGameObject(val) && InterceptedWhitelist.isOwn(cls);
    }

    static final boolean isProtectedArrayWrite(Object arr, int index, Object newVal) {
        if (arr == null || !arr.getClass().isArray()) {
            return false;
        }
        if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(arr) || PROTECTED_INTERNAL_ARRAYS.containsKey(arr)) {
            return true;
        }
        if (arr instanceof Object[]) {
            Object[] objArr = (Object[]) arr;
            if (index >= 0 && index < objArr.length) {
                Object existing = objArr[index];
                if (existing != null && existing != newVal && isProtectedArrayElement(existing)) {
                    AvatarDefense1.transcenAttempt(existing, "array.set", index);
                    return true;
                }
            }
        }
        return false;
    }

    static final boolean isProtectedArrayOffsetWrite(Object arr, long offset, Object newVal) {
        if (arr == null || !arr.getClass().isArray()) {
            return false;
        }
        if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(arr) || PROTECTED_INTERNAL_ARRAYS.containsKey(arr)) {
            return true;
        }
        if (arr instanceof Object[]) {
            int base = boot_DirectMemory.directArrayBaseOffset(Object[].class);
            int scale = boot_DirectMemory.directArrayIndexScale(Object[].class);
            if (scale > 0 && offset >= base) {
                long rel = offset - base;
                int idx = (int) (rel / scale);
                Object[] objArr = (Object[]) arr;
                if (idx >= 0 && idx < objArr.length) {
                    Object existing = objArr[idx];
                    if (existing != null && existing != newVal && isProtectedArrayElement(existing)) {
                        AvatarDefense1.transcenAttempt(existing, "unsafe.arrayWrite", idx);
                        return true;
                    }
                }
                if ((rel % scale) != 0L && idx + 1 >= 0 && idx + 1 < objArr.length) {
                    Object nextExisting = objArr[idx + 1];
                    if (nextExisting != null && nextExisting != newVal && isProtectedArrayElement(nextExisting)) {
                        AvatarDefense1.transcenAttempt(nextExisting, "unsafe.arrayWrite.unaligned", idx + 1);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static final boolean isProtectedArrayRangeWrite(Object arr, long offset, long bytes) {
        if (arr == null || !arr.getClass().isArray()) {
            return false;
        }
        if (boot_KlassptrAvatarClass.isOwnOrAvatarTarget(arr) || PROTECTED_INTERNAL_ARRAYS.containsKey(arr)) {
            return true;
        }
        if (arr instanceof Object[]) {
            int base = boot_DirectMemory.directArrayBaseOffset(Object[].class);
            int scale = boot_DirectMemory.directArrayIndexScale(Object[].class);
            if (scale > 0) {
                long len = bytes > 0L ? bytes : scale;
                long end = offset + len;
                if (end <= base) {
                    return false;
                }
                Object[] objArr = (Object[]) arr;
                int startIdx = offset <= base ? 0 : (int) ((offset - base) / scale);
                int endIdx = (int) Math.min((long) objArr.length - 1L, (end - 1L - base) / scale);
                for (int idx = startIdx; idx <= endIdx; idx++) {
                    Object existing = objArr[idx];
                    if (existing != null && isProtectedArrayElement(existing)) {
                        AvatarDefense1.transcenAttempt(existing, "unsafe.arrayRangeWrite", idx);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static final long resolveEntityLevelOffset() {
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(Entity.class)) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                String fn = f.getName();
                if ("level".equals(fn) || "f_19853_".equals(fn)) {
                    return boot_DirectMemory.directObjectFieldOffset(f);
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:32", ignored); 
        }
        return -1L;
    }

    static final void ensureAvatarLevel(Entity entity, net.minecraft.world.level.Level expectedLevel) {
        if (entity == null || expectedLevel == null || ENTITY_LEVEL_OFFSET < 0L || !TranscenHiddenEntities.isAvatar(entity)) {
            return;
        }
        try {
            if (boot_DirectMemory.directGetReferenceVolatile(entity, ENTITY_LEVEL_OFFSET) == null) {
                boot_DirectMemory.directPutReferenceVolatile(entity, ENTITY_LEVEL_OFFSET, expectedLevel);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:45", ignored); 
        }
    }

    public static final void transcenLevel(Entity entity, net.minecraft.world.level.Level value) {
        if (entity == null || ENTITY_LEVEL_OFFSET < 0L) {
            return;
        }
        if (value == null && transcenProtected(entity)) {
            AvatarDefense1.transcenAttempt(entity, "field.level.null", null);
            return;
        }
        boot_DirectMemory.directPutReference(entity, ENTITY_LEVEL_OFFSET, value);
    }

    public static final void transcenNoPhysics(Entity entity, boolean value) {
        if (entity == null) {
            return;
        }
        if (value && transcenProtected(entity)) {
            AvatarDefense1.transcenAttempt(entity, "field.noPhysics", true);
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
                AvatarDefense1.transcenAttempt(packet, "packet.removeEntities", id);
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
                AvatarDefense1.transcenAttempt(entity, "trackedEntity.broadcastRemoved", entity.getId());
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
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:174", ignored); 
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
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:352", ignored); 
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
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:396", ignored); 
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
                    return boot_DirectMemory.directObjectFieldOffset(f);
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:411", ignored); 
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
            if (expected != null && boot_DirectMemory.directGetReferenceVolatile(entity, ENTITY_TYPE_OFFSET) != expected) {
                boot_DirectMemory.directPutReferenceVolatile(entity, ENTITY_TYPE_OFFSET, expected);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:428", ignored); 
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
                            AvatarDefense1.transcenAttempt(entity, "field.type", value);
                        }
                        boot_DirectMemory.directPutReferenceVolatile(entity, ENTITY_TYPE_OFFSET, expected);
                        return;
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:448", ignored); 
            }
        }
        boot_DirectMemory.directPutReference(entity, ENTITY_TYPE_OFFSET, value);
    }
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, long[]> PROTECTED_STORE_RANGES = new java.util.concurrent.ConcurrentHashMap<>();

    private static final String[] SERVER_LEVEL_FIELDS = {"entityManager", "f_143244_", "entityTickList", "f_143243_", "navigatingMobs", "f_143246_", "dragonParts", "f_143247_", "chunkSource", "f_8547_", "server", "f_8548_"};
    private static final String[] SERVER_FIELDS = {"levels", "f_129762_", "resources", "f_129740_", "playerList", "f_129763_", "running", "f_129764_", "stopped", "f_129765_", "serverThread", "f_129725_"};
    private static final String[] COMMANDS_FIELDS = {"dispatcher", "f_82090_"};
    private static final String[] PERSISTENT_MANAGER_FIELDS = {"visibleEntityStorage", "f_157494_", "sectionStorage", "f_157495_", "knownUuids", "f_157491_", "callbacks", "f_157492_", "entityGetter", "f_157496_"};
    private static final String[] TRANSIENT_MANAGER_FIELDS = {"entityStorage", "f_157637_", "sectionStorage", "f_157638_", "callbacks", "f_157636_", "entityGetter", "f_157640_"};
    private static final String[] LOOKUP_FIELDS = {"byId", "f_156807_", "byUuid", "f_156808_"};
    private static final String[] SECTION_STORAGE_FIELDS = {"sections", "f_156852_", "sectionIds", "f_156853_"};
    private static final String[] LEVEL_GETTER_ADAPTER_FIELDS = {"visibleEntities", "f_156940_", "sectionStorage", "f_156941_"};
    private static final String[] TICK_LIST_FIELDS = {"active", "f_156903_", "passive", "f_156904_", "iterated", "f_156905_"};
    private static final String[] CHUNK_MAP_FIELDS = {"entityMap", "f_140150_", "level", "f_140133_"};
    private static final String[] CLIENT_LEVEL_FIELDS = {"entityStorage", "f_171631_", "tickingEntities", "f_171630_", "partEntities", "chunkSource", "f_104559_"};
    private static final String[] SECTION_FIELDS = {"storage", "f_156827_"};
    private static final String[] MULTIMAP_FIELDS = {"byClass", "f_13527_", "allInstances", "f_13529_"};
    private static final String[] ENTITY_TYPE_FIELDS = {"description", "f_20536_", "descriptionId", "f_20535_", "builtInRegistryHolder", "f_204037_"};

    private static final long SECTION_STORAGE_SECTIONS_OFFSET = resolveNamedFieldOffset(
            net.minecraft.world.level.entity.EntitySectionStorage.class, "sections", "f_156852_");
    private static final long SECTION_STORAGE_IDS_OFFSET = resolveNamedFieldOffset(
            net.minecraft.world.level.entity.EntitySectionStorage.class, "sectionIds", "f_156853_");

    private static final long resolveNamedFieldOffset(Class<?> cls, String nameA, String nameB) {
        try {
            for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    String fn = f.getName();
                    if (nameA.equals(fn) || nameB.equals(fn)) {
                        return boot_DirectMemory.directObjectFieldOffset(f);
                    }
                }
            }
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:resolveNamedFieldOffset", ignored);
        }
        return -1L;
    }

    static final void setSectionStorageSections(net.minecraft.world.level.entity.EntitySectionStorage<?> storage,
                                                it.unimi.dsi.fastutil.longs.Long2ObjectMap<?> map) {
        if (storage != null && map != null && SECTION_STORAGE_SECTIONS_OFFSET >= 0L) {
            boot_DirectMemory.directPutReferenceVolatile(storage, SECTION_STORAGE_SECTIONS_OFFSET, map);
        }
    }

    static final void setSectionStorageIds(net.minecraft.world.level.entity.EntitySectionStorage<?> storage,
                                           it.unimi.dsi.fastutil.longs.LongSortedSet ids) {
        if (storage != null && ids != null && SECTION_STORAGE_IDS_OFFSET >= 0L) {
            boot_DirectMemory.directPutReferenceVolatile(storage, SECTION_STORAGE_IDS_OFFSET, ids);
        }
    }

    private TranscenHolderProtect()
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
                    long start = boot_DirectMemory.directObjectFieldOffset(field);
                    long end = start + fieldWidth(field.getType());
                    if (count + 2 > buf.length) {
                        buf = Arrays.copyOf(buf, buf.length * 2);
                    }
                    buf[count++] = start;
                    buf[count++] = end;
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:522", ignored); 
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
        if (transientManager instanceof net.minecraft.world.level.entity.TransientEntitySectionManager<?>) {
            net.minecraft.world.level.entity.LevelEntityGetter<?> getter =
                    ((net.minecraft.world.level.entity.TransientEntitySectionManager<?>) transientManager).getEntityGetter();
            if (getter instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter<?>) {
                registerProtectedStore(getter, LEVEL_GETTER_ADAPTER_FIELDS);
            }
        }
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
                net.minecraft.world.level.entity.LevelEntityGetter<?> getter = manager.getEntityGetter();
                if (getter instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter<?>) {
                    registerProtectedStore(getter, LEVEL_GETTER_ADAPTER_FIELDS);
                }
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
                || target == PROTECTED_INTERNAL_ARRAYS
                || target == PROTECTED_INTERNAL_CONTAINERS
                || target == PROTECTED_STORE_RANGES
                || target == TranscenHiddenEntities.IDENTITIES
                || target == boot_KlassptrAvatarClass.CORE_SINGLETONS
                || target == EXTRA_MAP_0
                || target == EXTRA_MAP_1
                || target == EXTRA_MAP_2
                || target == EXTRA_MAP_3
                || PROTECTED_INTERNAL_CONTAINERS.containsKey(target));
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
        } else if (target instanceof net.minecraft.world.level.entity.EntitySectionStorage) {
            fields = SECTION_STORAGE_FIELDS;
        } else if (target instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter) {
            fields = LEVEL_GETTER_ADAPTER_FIELDS;
        } else if (target instanceof net.minecraft.world.level.entity.EntityTickList) {
            fields = TICK_LIST_FIELDS;
        } else if (target instanceof net.minecraft.server.level.ChunkMap) {
            fields = CHUNK_MAP_FIELDS;
        } else if (target instanceof net.minecraft.util.ClassInstanceMultiMap) {
            fields = MULTIMAP_FIELDS;
        } else if (target instanceof net.minecraft.world.entity.EntityType) {
            try {
                if (TranscenMod.AVATAR.isPresent() && target == TranscenMod.AVATAR.get()) {
                    fields = ENTITY_TYPE_FIELDS;
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:640", ignored); 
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

    private static final ClassValue<Object[]> COMPOSABLE_FIELD_MAP = new ClassValue<>() {
        @Override
        protected final Object[] computeValue(Class<?> cls) {
            String[] wanted = composableFieldNamesFor(cls);
            if (wanted == null) {
                return new Object[0];
            }
            ArrayList<Object> pairs = new ArrayList<>(wanted.length * 2);
            for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    if (!matchesFieldName(f.getName(), wanted)) continue;
                    try {
                        pairs.add(Long.valueOf(boot_DirectMemory.directObjectFieldOffset(f)));
                        pairs.add(f.getName());
                    } catch (Throwable ignored) {
                    }
                }
            }
            return pairs.toArray(new Object[0]);
        }
    };

    private static final String[] composableFieldNamesFor(Class<?> cls) {
        if (net.minecraft.world.level.entity.EntityLookup.class.isAssignableFrom(cls)) {
            return LOOKUP_FIELDS;
        }
        if (net.minecraft.world.level.entity.EntitySectionStorage.class.isAssignableFrom(cls)) {
            return SECTION_STORAGE_FIELDS;
        }
        if (net.minecraft.world.level.entity.EntityTickList.class.isAssignableFrom(cls)) {
            return new String[]{"active", "f_156903_"};
        }
        if (net.minecraft.server.level.ChunkMap.class.isAssignableFrom(cls)) {
            return new String[]{"entityMap", "f_140150_"};
        }
        if (net.minecraft.util.ClassInstanceMultiMap.class.isAssignableFrom(cls)) {
            return MULTIMAP_FIELDS;
        }
        if (net.minecraft.world.level.entity.PersistentEntitySectionManager.class.isAssignableFrom(cls)) {
            return new String[]{"knownUuids", "f_157491_"};
        }
        if (net.minecraft.server.level.ServerLevel.class.isAssignableFrom(cls)) {
            return new String[]{"navigatingMobs", "f_143246_"};
        }
        if (net.minecraft.world.level.entity.LevelEntityGetterAdapter.class.isAssignableFrom(cls)) {
            return LEVEL_GETTER_ADAPTER_FIELDS;
        }
        return null;
    }

    private static final String resolveComposableFieldName(Object target, long offset) {
        if (target == null) return null;
        Object[] pairs = COMPOSABLE_FIELD_MAP.get(target.getClass());
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (((Long) pairs[i]).longValue() == offset) {
                return (String) pairs[i + 1];
            }
        }
        return null;
    }

    static final boolean isComposableStoreField(Object target, java.lang.reflect.Field field) {
        if (target == null || field == null || java.lang.reflect.Modifier.isStatic(field.getModifiers())
                || !boot_KlassptrAvatarClass.hasActiveAvatar()) {
            return false;
        }
        String[] wanted = composableFieldNamesFor(target.getClass());
        return wanted != null && matchesFieldName(field.getName(), wanted);
    }

    static final Object composeStoreFieldWrite(Object target, java.lang.reflect.Field field, Object proposed) {
        if (target == null || field == null) return proposed;
        return transcenStorage(target, proposed, field.getName());
    }

    static final boolean isComposableStoreOffset(Object target, long offset) {
        if (target == null || !boot_KlassptrAvatarClass.hasActiveAvatar()) {
            return false;
        }
        return resolveComposableFieldName(target, offset) != null;
    }

    static final Object composeStoreOffsetWrite(Object target, long offset, Object proposed) {
        String fname = resolveComposableFieldName(target, offset);
        if (fname == null) return proposed;
        return transcenStorage(target, proposed, fname);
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
            long off = boot_DirectMemory.directObjectFieldOffset(field);
            long end = off + fieldWidth(field.getType());
            for (int i = 0; i < ranges.length; i += 2) {
                if (off < ranges[i + 1] && end > ranges[i]) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:692", ignored); 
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
        return TranscenHiddenEntities.isAvatar(value) && TranscenNative.isProtected(value);
    }
    private static final boolean transcenFireballActive(Object value)
    {
        return TranscenHiddenEntities.isFireball(value) && !TranscenHiddenEntities.transcenSpent((LargeFireball) value);
    }
    public static final void transcenRemoval(Entity entity,Entity.RemovalReason value)
    {if(value!=null)AvatarDefense1.transcenAttempt(entity,"field.removalReason",value);if(value==null||(!transcenProtected(entity)&&!transcenFireballActive(entity)))entity.removalReason=value;}
    public static final void transcenCallback(Entity entity,EntityInLevelCallback value)
    {
        if((transcenProtected(entity)||transcenFireballActive(entity))&&value==EntityInLevelCallback.NULL&&entity.levelCallback!=null)
        {AvatarDefense1.transcenAttempt(entity,"field.levelCallback.NULL",value);return;}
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
                            keyOff = boot_DirectMemory.directObjectFieldOffset(f);
                        } else if (secOff < 0L && net.minecraft.world.level.entity.EntitySection.class.isAssignableFrom(ft))
                        {
                            secOff = boot_DirectMemory.directObjectFieldOffset(f);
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
            Object curSec = boot_DirectMemory.directGetReference(cb, offs[1]);
            long curKey = boot_DirectMemory.directGetObjLong(cb, offs[0]);
            if (curSec != section || curKey != sectionKey)
            {
                boot_DirectMemory.directPutObjLong(cb, offs[0], sectionKey);
                boot_DirectMemory.directPutReference(cb, offs[1], section);
            }
        }
    }

    private record TranscenCallback(Entity entity,EntityInLevelCallback delegate) implements EntityInLevelCallback
    {
        public final void onMove()
        {delegate.onMove();}
        public final void onRemove(Entity.RemovalReason reason)
        {AvatarDefense1.transcenAttempt(entity,"callback.onRemove",reason);if(!transcenProtected(entity))delegate.onRemove(reason);}
    }
    public static final void transcenAdded(Entity entity,boolean value)
    {if(!value)AvatarDefense1.transcenAttempt(entity,"field.isAddedToWorld",value);if(value||(!transcenProtected(entity)&&!transcenFireballActive(entity)))entity.isAddedToWorld=value;}
    public static final void transcenCanUpdate(Entity entity,boolean value)
    {if(!value)AvatarDefense1.transcenAttempt(entity,"field.canUpdate",value);if(value||!transcenProtected(entity))entity.canUpdate=value;}
    public static final void transcenValid(Entity entity,boolean value)
    {if(!value)AvatarDefense1.transcenAttempt(entity,"field.valid",value);if(value)entity.reviveCaps();else if(!transcenProtected(entity))entity.invalidateCaps();}
    public static final void transcenHurtTime(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity)&&!TranscenHiddenEntities.transcenHurtVisualAllowed((Zombie) entity))
        {if(value>0)AvatarDefense1.transcenAttempt(entity,"field.hurtTime",value);entity.hurtTime=0;return;}
        entity.hurtTime=value;
    }
    public static final void transcenHurtDuration(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity)&&!TranscenHiddenEntities.transcenHurtVisualAllowed((Zombie) entity))
        {if(value>0)AvatarDefense1.transcenAttempt(entity,"field.hurtDuration",value);entity.hurtDuration=0;return;}
        entity.hurtDuration=value;
    }
    public static final void transcenDeathTime(net.minecraft.world.entity.LivingEntity entity,int value)
    {
        if(transcenProtected(entity))
        {if(value>0)AvatarDefense1.transcenAttempt(entity,"field.deathTime",value);entity.deathTime=0;return;}
        entity.deathTime=value;
    }
    public static final void transcenDeadField(net.minecraft.world.entity.LivingEntity entity,boolean value)
    {
        if(transcenProtected(entity))
        {if(value)AvatarDefense1.transcenAttempt(entity,"field.dead",true);entity.dead=false;return;}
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
                {AvatarDefense1.transcenAttempt(entry,"sectionStorage.remove",key);return false;}
            }
        }
        return true;
    }
    private static final boolean transcenPositionBlocked(Entity entity)
    {return (transcenProtected(entity)&&!TranscenHiddenEntities.transcenPositionAllowed((Zombie) entity))||net.minecraftforge.lessiertranscen.EternalIceBlock.isFrozen(entity);}
    public static final void transcenPosition(Entity entity,net.minecraft.world.phys.Vec3 value)
    {if(transcenProtected(entity)&&(value==null||!Double.isFinite(value.x)||!Double.isFinite(value.y)||!Double.isFinite(value.z)))
    {AvatarDefense1.transcenAttempt(entity,"field.position.nonfinite",value);return;}
    if(!transcenPositionBlocked(entity))entity.position=value;else if(transcenProtected(entity)&&!java.util.Objects.equals(entity.position,value))AvatarDefense1.transcenAttempt(entity,"field.position",value);}
    public static final void transcenBlockPosition(Entity entity,net.minecraft.core.BlockPos value)
    {if(!transcenPositionBlocked(entity))entity.blockPosition=value;}
    public static final void transcenChunkPosition(Entity entity,net.minecraft.world.level.ChunkPos value)
    {if(!transcenPositionBlocked(entity))entity.chunkPosition=value;}
    public static final void transcenBox(Entity entity,net.minecraft.world.phys.AABB value)
    {if(transcenProtected(entity)&&(value==null||!Double.isFinite(value.minX)||!Double.isFinite(value.minY)||!Double.isFinite(value.minZ)||!Double.isFinite(value.maxX)||!Double.isFinite(value.maxY)||!Double.isFinite(value.maxZ)))
    {AvatarDefense1.transcenAttempt(entity,"field.bb.nonfinite",value);return;}
    if(!transcenPositionBlocked(entity))entity.bb=value;else if(transcenProtected(entity)&&!java.util.Objects.equals(entity.bb,value))AvatarDefense1.transcenAttempt(entity,"field.bb",value);}
    public static final void transcenUuid(Entity entity,UUID value)
    {
        if(transcenProtected(entity))
        {
            UUID original=AvatarRessurectClass.transcenSign((Zombie)entity);
            if(!original.equals(value))AvatarDefense1.transcenAttempt(entity,"field.uuid",value);
            entity.uuid=original;entity.stringUUID=original.toString();return;
        }
        entity.uuid=value;
    }
    public static final void transcenUuidString(Entity entity,String value)
    {
        if(transcenProtected(entity))
        {
            String original=AvatarRessurectClass.transcenSign((Zombie)entity).toString();
            if(!original.equals(value))AvatarDefense1.transcenAttempt(entity,"field.stringUUID",value);
            entity.stringUUID=original;return;
        }
        entity.stringUUID=value;
    }
    public static final void transcenDeltaMovement(Entity entity,net.minecraft.world.phys.Vec3 value)
    {if(net.minecraftforge.lessiertranscen.EternalIceBlock.isFrozen(entity))entity.deltaMovement=net.minecraft.world.phys.Vec3.ZERO;else entity.deltaMovement=value;}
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
    private static final Predicate<Object> PROTECTED_SECTION_OBJECT_GUARD=new Predicate<Object>()
    {
        @Override public final boolean test(Object secObj)
        {return isProtectedSectionObj(secObj);}
    };
    private static final boolean isProtectedSectionObj(Object secObj)
    {
        if(!(secObj instanceof net.minecraft.world.level.entity.EntitySection<?>))return false;
        net.minecraft.world.level.entity.EntitySection<?> section=(net.minecraft.world.level.entity.EntitySection<?>)secObj;
        if(section.storage==null||section.storage.allInstances==null)return false;
        for(Object entry:section.storage.allInstances)
        {
            if(transcenProtected(entry))return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static final Int2ObjectMap composeIds(Int2ObjectMap old,Int2ObjectMap incoming,BiPredicate<Integer,Object> guard)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenIds)
        {
            TranscenIds out=(TranscenIds)incoming;
            if(old!=null&&old!=incoming)out.absorbProtectedFrom(old);
            return out;
        }
        TranscenIds out=new TranscenIds(incoming,guard);
        if(old!=null)out.absorbProtectedFrom(old);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final Map composeMap(Map old,Map incoming,BiPredicate<Object,Object> guard)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenMap)
        {
            TranscenMap out=(TranscenMap)incoming;
            if(old!=null&&old!=incoming)out.absorbProtectedFrom(old);
            return out;
        }
        TranscenMap out=new TranscenMap(incoming,guard);
        if(old!=null)out.absorbProtectedFrom(old);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final List composeList(List old,List incoming,Predicate<Object> guard)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenList)
        {
            TranscenList out=(TranscenList)incoming;
            if(old!=null&&old!=incoming)out.absorbProtectedFrom(old);
            return out;
        }
        TranscenList out=new TranscenList(incoming,guard);
        if(old!=null)out.absorbProtectedFrom(old);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final Set composeSet(Set old,Set incoming,Predicate<Object> guard)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenSet)
        {
            TranscenSet out=(TranscenSet)incoming;
            if(old!=null&&old!=incoming)out.absorbProtectedFrom(old);
            return out;
        }
        TranscenSet out=new TranscenSet(incoming,guard);
        if(old!=null)out.absorbProtectedFrom(old);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final Long2ObjectMap composeLongMap(Long2ObjectMap old,Long2ObjectMap incoming)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenLongMap)
        {
            TranscenLongMap out=(TranscenLongMap)incoming;
            if(old!=null&&old!=incoming)out.absorbProtectedFrom(old);
            return out;
        }
        TranscenLongMap out=new TranscenLongMap(incoming,PROTECTED_SECTION_OBJECT_GUARD);
        if(old!=null)out.absorbProtectedFrom(old);
        return out;
    }

    private static final LongSortedSet composeLongSet(LongSortedSet old,LongSortedSet incoming,Object storageHost)
    {
        if(incoming==null)return old;
        if(incoming instanceof TranscenLongSet)return incoming;
        return new TranscenLongSet(incoming,storageHost);
    }

    /**
     * Surgical composition on storage field writes:
     * - When no Avatar is active, returns {@code proposed} completely untouched (0 interference).
     * - When an Avatar is active, keeps foreign proxies/collections intact as the inner delegate
     *   (preserving 100% of their behavior on non-Avatar entities) while keeping our Avatar-only
     *   read+iterate+write overlay outermost.
     */
    @SuppressWarnings("unchecked")
    public static final Object transcenStorage(Object owner,Object proposed,String field)
    {
        if(!boot_KlassptrAvatarClass.hasActiveAvatar())
        {
            return proposed;
        }
        if(owner instanceof net.minecraft.world.level.entity.EntityLookup)
        {
            net.minecraft.world.level.entity.EntityLookup lookup=(net.minecraft.world.level.entity.EntityLookup)owner;
            if(field.equals("byId")||field.equals("f_156807_"))
            {
                return composeIds(lookup.byId,(Int2ObjectMap)proposed,STORED_ID_GUARD);
            }
            if(field.equals("byUuid")||field.equals("f_156808_"))
            {
                return composeMap(lookup.byUuid,(Map)proposed,PROTECTED_MAP_GUARD);
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntitySectionStorage)
        {
            net.minecraft.world.level.entity.EntitySectionStorage storage=(net.minecraft.world.level.entity.EntitySectionStorage)owner;
            if(field.equals("sections")||field.equals("f_156852_"))
            {
                return composeLongMap(storage.sections,(Long2ObjectMap)proposed);
            }
            if(field.equals("sectionIds")||field.equals("f_156853_"))
            {
                return composeLongSet(storage.sectionIds,(LongSortedSet)proposed,storage);
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.LevelEntityGetterAdapter)
        {
            net.minecraft.world.level.entity.LevelEntityGetterAdapter adapter=(net.minecraft.world.level.entity.LevelEntityGetterAdapter)owner;
            if((field.equals("visibleEntities")||field.equals("f_156940_"))&&proposed instanceof net.minecraft.world.level.entity.EntityLookup)
            {
                net.minecraft.world.level.entity.EntityLookup inc=(net.minecraft.world.level.entity.EntityLookup)proposed;
                inc.byId=composeIds(adapter.visibleEntities!=null?adapter.visibleEntities.byId:null,inc.byId,STORED_ID_GUARD);
                inc.byUuid=composeMap(adapter.visibleEntities!=null?adapter.visibleEntities.byUuid:null,inc.byUuid,PROTECTED_MAP_GUARD);
                return inc;
            }
            if((field.equals("sectionStorage")||field.equals("f_156941_"))&&proposed instanceof net.minecraft.world.level.entity.EntitySectionStorage)
            {
                net.minecraft.world.level.entity.EntitySectionStorage inc=(net.minecraft.world.level.entity.EntitySectionStorage)proposed;
                setSectionStorageSections(inc,composeLongMap(adapter.sectionStorage!=null?adapter.sectionStorage.sections:null,inc.sections));
                setSectionStorageIds(inc,composeLongSet(adapter.sectionStorage!=null?adapter.sectionStorage.sectionIds:null,inc.sectionIds,inc));
                return inc;
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntityTickList&&(field.equals("active")||field.equals("f_156903_")))
        {
            net.minecraft.world.level.entity.EntityTickList ticks=(net.minecraft.world.level.entity.EntityTickList)owner;
            return composeIds(ticks.active,(Int2ObjectMap)proposed,STORED_ID_GUARD);
        }
        if(owner instanceof net.minecraft.server.level.ChunkMap&&(field.equals("entityMap")||field.equals("f_140150_")))
        {
            net.minecraft.server.level.ChunkMap map=(net.minecraft.server.level.ChunkMap)owner;
            return composeIds(map.entityMap,(Int2ObjectMap)proposed,STORED_ID_GUARD);
        }
        if(owner instanceof net.minecraft.server.level.ServerLevel)
        {
            net.minecraft.server.level.ServerLevel world=(net.minecraft.server.level.ServerLevel)owner;
            if((field.equals("entityManager")||field.equals("f_143244_"))&&world.entityManager!=null&&!AvatarEntityDefenseClass.transcenAll(world).isEmpty())return world.entityManager;
            if((field.equals("entityTickList")||field.equals("f_143243_"))&&world.entityTickList!=null&&!AvatarEntityDefenseClass.transcenAll(world).isEmpty())return world.entityTickList;
            if(field.equals("navigatingMobs")||field.equals("f_143246_"))
            {
                return composeSet(world.navigatingMobs,(Set)proposed,PROTECTED_OBJECT_GUARD);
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
                return composeSet(manager.knownUuids,(Set)proposed,(Predicate)KNOWN_UUID_GUARD);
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
                return composeList(storage.allInstances,(List)proposed,SECTION_PROTECTED_GUARD);
            }
            if(field.equals("byClass")||field.equals("f_13527_"))
            {
                if(proposed==null)return storage.byClass;
                if(proposed instanceof TranscenTypes)return proposed;
                Map<Class<?>,List<Object>> next=(Map)proposed;
                TranscenTypes out=new TranscenTypes(next);
                if(storage.byClass!=null)
                {
                    for(Object object:storage.byClass.entrySet())
                    {
                        Map.Entry<Class<?>,List<Object>> entry=(Map.Entry<Class<?>,List<Object>>)object;
                        List<Object> oldList=entry.getValue();
                        if(oldList==null)continue;
                        for(Object item:oldList)
                        {
                            if(transcenSectionProtected(item))
                            {
                                List<Object> targetList=out.get(entry.getKey());
                                if(targetList==null)
                                {
                                    targetList=new ArrayList<>(2);
                                    out.put(entry.getKey(),targetList);
                                    targetList=out.get(entry.getKey());
                                }
                                ensureListOverlay(targetList,item);
                            }
                        }
                    }
                }
                return out;
            }
        }
        return proposed;
    }

    static final <K,V> Map<K,V> transcenMap(Map<K,V> source,BiPredicate<K,V> protectedEntry)
    {
        if(source instanceof TranscenMap)return source;
        return new TranscenMap<>(source,protectedEntry);
    }
    static final <V> Int2ObjectMap<V> transcenIds(Int2ObjectMap<V> source,BiPredicate<Integer,V> protectedEntry)
    {
        if(source instanceof TranscenIds)return source;
        return new TranscenIds<>(source,protectedEntry);
    }
    static final <V> List<V> transcenList(List<V> source,Predicate<V> protectedValue)
    {
        if(source instanceof TranscenList)return source;
        return new TranscenList<>(source,protectedValue);
    }
    static final boolean transcenSectionProtected(Object value)
    {return transcenProtected(value)&&!TranscenHiddenEntities.transcenPositionAllowed((Zombie) value);}
    static final <V> Map<Class<?>,List<V>> transcenTypes(Map<Class<?>,List<V>> source)
    {
        if(source instanceof TranscenTypes)return source;
        return new TranscenTypes<>(source);
    }
    static final <V> Set<V> transcenSet(Set<V> source,Predicate<V> protectedValue)
    {
        if(source instanceof TranscenSet)return source;
        return new TranscenSet<>(source,protectedValue);
    }
    static final <V> Long2ObjectMap<V> transcenLongMap(Long2ObjectMap<V> source)
    {
        if(source instanceof TranscenLongMap)return source;
        return new TranscenLongMap<>(source,PROTECTED_SECTION_OBJECT_GUARD);
    }
    static final LongSortedSet transcenLongSet(LongSortedSet source,Object storageHost)
    {
        if(source instanceof TranscenLongSet)return source;
        return new TranscenLongSet(source,storageHost);
    }

    @SuppressWarnings("unchecked")
    static final <V> void ensureIdsOverlay(Int2ObjectMap<V> map,int key,V value)
    {
        if(map instanceof TranscenIds)
        {
            ((TranscenIds<V>)map).ensureOverlay(key,value);
        }
    }
    @SuppressWarnings("unchecked")
    static final <K,V> void ensureMapOverlay(Map<K,V> map,K key,V value)
    {
        if(map instanceof TranscenMap)
        {
            ((TranscenMap<K,V>)map).ensureOverlay(key,value);
        }
    }
    @SuppressWarnings("unchecked")
    static final <V> void ensureListOverlay(List<V> list,V value)
    {
        if(list instanceof TranscenList)
        {
            ((TranscenList<V>)list).ensureOverlay(value);
        }
    }
    @SuppressWarnings("unchecked")
    static final <V> void ensureSetOverlay(Set<V> set,V value)
    {
        if(set instanceof TranscenSet)
        {
            ((TranscenSet<V>)set).ensureOverlay(value);
        }
    }
    @SuppressWarnings("unchecked")
    static final <V> void ensureLongMapOverlay(Long2ObjectMap<V> map,long key,V value)
    {
        if(map instanceof TranscenLongMap)
        {
            ((TranscenLongMap<V>)map).ensureOverlay(key,value);
        }
    }

    static final boolean isOverlayIds(Object map) { return map instanceof TranscenIds; }
    static final boolean isOverlayMap(Object map) { return map instanceof TranscenMap; }
    static final boolean isOverlayLongMap(Object map) { return map instanceof TranscenLongMap; }
    static final boolean isOverlayLongSet(Object set) { return set instanceof TranscenLongSet; }

    private static final class MapOverlayEntry
    {
        final Object key;
        final Object val;
        MapOverlayEntry(Object k,Object v){this.key=k;this.val=v;}
    }
    private static final MapOverlayEntry[] EMPTY_MAP_OVERLAY=new MapOverlayEntry[0];

    private static final class TranscenMap<K,V> extends AbstractMap<K,V>
    {
        private final Map<K,V> delegate;
        private final BiPredicate<K,V> guard;
        private volatile MapOverlayEntry[] overlay=EMPTY_MAP_OVERLAY;

        TranscenMap(Map<K,V> source,BiPredicate<K,V> guard)
        {this.delegate=source;this.guard=guard;}

        @SuppressWarnings("unchecked")
        final synchronized void ensureOverlay(K key,V value)
        {
            if(key==null||value==null)return;
            try{if(delegate.get(key)!=value)delegate.put(key,value);}catch(Throwable ignored){}
            MapOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                MapOverlayEntry e=cur[i];
                if(e!=null&&Objects.equals(e.key,key))
                {
                    if(e.val==value)return;
                    MapOverlayEntry[] next=cur.clone();
                    next[i]=new MapOverlayEntry(key,value);
                    overlay=next;
                    return;
                }
            }
            MapOverlayEntry[] next=Arrays.copyOf(cur,cur.length+1);
            next[cur.length]=new MapOverlayEntry(key,value);
            overlay=next;
        }

        @SuppressWarnings("unchecked")
        final synchronized void pruneOverlayKey(Object key)
        {
            MapOverlayEntry[] cur=overlay;
            int idx=-1;
            for(int i=0;i<cur.length;i++)
            {
                MapOverlayEntry e=cur[i];
                if(e!=null&&Objects.equals(e.key,key)){idx=i;break;}
            }
            if(idx<0)return;
            if(cur.length==1){overlay=EMPTY_MAP_OVERLAY;return;}
            MapOverlayEntry[] next=new MapOverlayEntry[cur.length-1];
            System.arraycopy(cur,0,next,0,idx);
            System.arraycopy(cur,idx+1,next,idx,cur.length-idx-1);
            overlay=next;
        }

        @SuppressWarnings("unchecked")
        final void absorbProtectedFrom(Map<?,?> prev)
        {
            if(prev instanceof TranscenMap)
            {
                MapOverlayEntry[] prevOv=((TranscenMap<?,?>)prev).overlay;
                for(int i=0;i<prevOv.length;i++)
                {
                    MapOverlayEntry e=prevOv[i];
                    if(e==null)continue;
                    K k=(K)e.key;
                    V v=(V)e.val;
                    if(guard.test(k,v))
                    {
                        ensureOverlay(k,v);
                        try{delegate.put(k,v);}catch(Throwable ignored){}
                    }
                }
            }
            try
            {
                for(Map.Entry<?,?> e:prev.entrySet())
                {
                    K k=(K)e.getKey();
                    V v=(V)e.getValue();
                    if(v!=null&&guard.test(k,v))
                    {
                        ensureOverlay(k,v);
                        try{delegate.put(k,v);}catch(Throwable ignored){}
                    }
                }
            }catch(Throwable ignored){}
        }

        @SuppressWarnings("unchecked")
        private final V getOverlay(Object key)
        {
            MapOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                MapOverlayEntry e=cur[i];
                if(e!=null&&Objects.equals(e.key,key))
                {
                    K k=(K)e.key;
                    V v=(V)e.val;
                    if(guard.test(k,v))return v;
                }
            }
            return null;
        }

        @SuppressWarnings("unchecked")
        private final int countLiveOverlay()
        {
            MapOverlayEntry[] cur=overlay;
            int live=0;
            for(int i=0;i<cur.length;i++)
            {
                MapOverlayEntry e=cur[i];
                if(e!=null&&guard.test((K)e.key,(V)e.val))live++;
            }
            return live;
        }

        public final int size()
        {
            int live=countLiveOverlay();
            int base=delegate.size();
            return base<live?live:base;
        }
        public final boolean isEmpty()
        {
            if(countLiveOverlay()>0)return false;
            return delegate.isEmpty();
        }
        public final boolean containsKey(Object key)
        {return getOverlay(key)!=null||delegate.containsKey(key);}
        public final V get(Object key)
        {
            V ov=getOverlay(key);
            return ov!=null?ov:delegate.get(key);
        }
        public final V put(K key,V value)
        {
            V old=get(key);
            if(old!=null&&old!=value&&guard.test(key,old))
            {AvatarDefense1.transcenAttempt(old,"map.put",key);return old;}
            if(value!=null&&guard.test(key,value))ensureOverlay(key,value);
            return delegate.put(key,value);
        }
        @SuppressWarnings("unchecked")
        public final V remove(Object key)
        {
            V old=get(key);
            if(old!=null&&guard.test((K)key,old))
            {AvatarDefense1.transcenAttempt(old,"map.remove",key);return null;}
            pruneOverlayKey(key);
            return delegate.remove(key);
        }
        public final void clear()
        {
            delegate.clear();
        }
        public final Set<Entry<K,V>> entrySet()
        {return new AbstractSet<>()
        {
            public final int size()
            {return TranscenMap.this.size();}
            @SuppressWarnings("unchecked")
            public final Iterator<Entry<K,V>> iterator()
            {
                final MapOverlayEntry[] ov=overlay;
                final ArrayList<MapOverlayEntry> live=ov.length==0?null:new ArrayList<>(ov.length);
                if(live!=null)
                {
                    for(int i=0;i<ov.length;i++)
                    {
                        MapOverlayEntry e=ov[i];
                        if(e!=null&&guard.test((K)e.key,(V)e.val))live.add(e);
                    }
                }
                Iterator<Entry<K,V>> tmpBaseIt;
                try{tmpBaseIt=delegate.entrySet().iterator();}
                catch(Throwable ignored){tmpBaseIt=Collections.emptyIterator();}
                final Iterator<Entry<K,V>> baseIt=tmpBaseIt;
                return new Iterator<>()
                {
                    private int ovIdx=0;
                    private Entry<K,V> nextBase;
                    private Entry<K,V> currentBase;
                    private boolean fromOverlay;

                    private final boolean inLive(Object key)
                    {
                        if(live==null)return false;
                        for(int i=0;i<live.size();i++)
                        {
                            if(Objects.equals(live.get(i).key,key))return true;
                        }
                        return false;
                    }

                    public final boolean hasNext()
                    {
                        if(live!=null&&ovIdx<live.size())return true;
                        if(nextBase!=null)return true;
                        while(baseIt.hasNext())
                        {
                            Entry<K,V> cand=baseIt.next();
                            if(cand!=null&&!inLive(cand.getKey()))
                            {
                                nextBase=cand;
                                return true;
                            }
                        }
                        return false;
                    }
                    public final Entry<K,V> next()
                    {
                        if(!hasNext())throw new NoSuchElementException();
                        if(live!=null&&ovIdx<live.size())
                        {
                            MapOverlayEntry e=live.get(ovIdx++);
                            fromOverlay=true;
                            currentBase=null;
                            final K k=(K)e.key;
                            return new SimpleEntry<>(k,(V)e.val)
                            {
                                public final V setValue(V value)
                                {V old=TranscenMap.this.put(k,value);super.setValue(TranscenMap.this.get(k));return old;}
                            };
                        }
                        fromOverlay=false;
                        currentBase=nextBase;
                        nextBase=null;
                        final K key=currentBase.getKey();
                        return new SimpleEntry<>(key,currentBase.getValue())
                        {
                            public final V setValue(V value)
                            {V old=TranscenMap.this.put(key,value);super.setValue(TranscenMap.this.get(key));return old;}
                        };
                    }
                    public final void remove()
                    {
                        if(fromOverlay)
                        {
                            AvatarDefense1.transcenAttempt(null,"map.iterator.remove",null);
                            return;
                        }
                        if(currentBase==null)throw new IllegalStateException();
                        if(!guard.test(currentBase.getKey(),currentBase.getValue()))baseIt.remove();
                        else AvatarDefense1.transcenAttempt(currentBase.getValue(),"map.iterator.remove",currentBase.getKey());
                        currentBase=null;
                    }
                };
            }
        };}
    }

    static final Object unwrapTranscenIdsSource(Object map) {
        if (map instanceof TranscenIds) {
            return ((TranscenIds<?>) map).source;
        }
        return null;
    }

    private static final class IdOverlayEntry
    {
        final int key;
        final Object val;
        IdOverlayEntry(int k,Object v){this.key=k;this.val=v;}
    }
    private static final IdOverlayEntry[] EMPTY_ID_OVERLAY=new IdOverlayEntry[0];

    private static final class TranscenIds<V> extends AbstractInt2ObjectMap<V>
    {
        private final Int2ObjectMap<V> source;
        private final BiPredicate<Integer,V> guard;
        private final int sourceKlass;
        private volatile IdOverlayEntry[] overlay=EMPTY_ID_OVERLAY;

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

        final synchronized void ensureOverlay(int key,V value)
        {
            if(value==null)return;
            try{if(source.get(key)!=value)source.put(key,value);}catch(Throwable ignored){}
            IdOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                IdOverlayEntry e=cur[i];
                if(e!=null&&e.key==key)
                {
                    if(e.val==value)return;
                    IdOverlayEntry[] next=cur.clone();
                    next[i]=new IdOverlayEntry(key,value);
                    overlay=next;
                    return;
                }
            }
            IdOverlayEntry[] next=Arrays.copyOf(cur,cur.length+1);
            next[cur.length]=new IdOverlayEntry(key,value);
            overlay=next;
        }

        final synchronized void pruneOverlayKey(int key)
        {
            IdOverlayEntry[] cur=overlay;
            int idx=-1;
            for(int i=0;i<cur.length;i++)
            {
                IdOverlayEntry e=cur[i];
                if(e!=null&&e.key==key){idx=i;break;}
            }
            if(idx<0)return;
            if(cur.length==1){overlay=EMPTY_ID_OVERLAY;return;}
            IdOverlayEntry[] next=new IdOverlayEntry[cur.length-1];
            System.arraycopy(cur,0,next,0,idx);
            System.arraycopy(cur,idx+1,next,idx,cur.length-idx-1);
            overlay=next;
        }

        @SuppressWarnings("unchecked")
        final void absorbProtectedFrom(Int2ObjectMap<?> prev)
        {
            if(prev instanceof TranscenIds)
            {
                IdOverlayEntry[] prevOv=((TranscenIds<?>)prev).overlay;
                for(int i=0;i<prevOv.length;i++)
                {
                    IdOverlayEntry e=prevOv[i];
                    if(e==null)continue;
                    int k=e.key;
                    V v=(V)e.val;
                    if(guard.test(k,v))
                    {
                        ensureOverlay(k,v);
                        try{source.put(k,v);}catch(Throwable ignored){}
                    }
                }
            }
            try
            {
                for(Int2ObjectMap.Entry<?> e:prev.int2ObjectEntrySet())
                {
                    int k=e.getIntKey();
                    V v=(V)e.getValue();
                    if(v!=null&&guard.test(k,v))
                    {
                        ensureOverlay(k,v);
                        try{source.put(k,v);}catch(Throwable ignored){}
                    }
                }
            }catch(Throwable ignored){}
        }

        @SuppressWarnings("unchecked")
        private final V getOverlay(int key)
        {
            IdOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                IdOverlayEntry e=cur[i];
                if(e!=null&&e.key==key)
                {
                    V v=(V)e.val;
                    if(guard.test(key,v))return v;
                }
            }
            return null;
        }

        @SuppressWarnings("unchecked")
        private final int countLiveOverlay()
        {
            IdOverlayEntry[] cur=overlay;
            int live=0;
            for(int i=0;i<cur.length;i++)
            {
                IdOverlayEntry e=cur[i];
                if(e!=null&&guard.test(e.key,(V)e.val))live++;
            }
            return live;
        }

        final void ensureSourceKlass()
        {
            if(source!=null&&sourceKlass!=0&&boot_KlassptrAvatarClass.COMPRESSED_KLASS)
            {
                if(java.lang.reflect.Modifier.isAbstract(source.getClass().getModifiers()))
                {
                    boot_DirectMemory.directPutObjIntVolatile(source, boot_KlassptrAvatarClass.NARROW_KLASS_OFFSET, sourceKlass);
                }
            }
        }
        public final int size()
        {
            ensureSourceKlass();
            int live=countLiveOverlay();
            int base;
            try{base=source.size();}
            catch(AbstractMethodError e){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:1184", e); ensureSourceKlass();base=source.size();}
            return base<live?live:base;
        }
        public final boolean isEmpty()
        {
            if(countLiveOverlay()>0)return false;
            ensureSourceKlass();
            try{return source.isEmpty();}
            catch(AbstractMethodError e){ ensureSourceKlass();return source.isEmpty();}
        }
        public final boolean containsKey(int key)
        {
            if(getOverlay(key)!=null)return true;
            ensureSourceKlass();
            try{return source.containsKey(key);}
            catch(AbstractMethodError e){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:1190", e); ensureSourceKlass();return source.containsKey(key);}
        }
        public final V get(int key)
        {
            V ov=getOverlay(key);
            if(ov!=null)return ov;
            ensureSourceKlass();
            try{return source.get(key);}
            catch(AbstractMethodError e){ net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenHolderProtect.java:1196", e); ensureSourceKlass();return source.get(key);}
        }
        public final V put(int key,V value)
        {
            ensureSourceKlass();
            V old=get(key);
            if(old!=null&&old!=value&&guard.test(key,old))
            {AvatarDefense1.transcenAttempt(old,"map.put",key);return old;}
            if(value!=null&&guard.test(key,value))ensureOverlay(key,value);
            return source.put(key,value);
        }
        @Override
        @Deprecated
        public final boolean containsKey(Object key)
        {
            if(!(key instanceof Integer))return false;
            return containsKey(((Integer)key).intValue());
        }
        @Override
        @Deprecated
        public final V get(Object key)
        {
            if(!(key instanceof Integer))return null;
            return get(((Integer)key).intValue());
        }
        @Override
        @Deprecated
        public final V remove(Object key)
        {
            if(!(key instanceof Integer))return null;
            return remove(((Integer)key).intValue());
        }
        public final V remove(int key)
        {
            ensureSourceKlass();
            V old=get(key);
            if(old!=null&&guard.test(key,old))
            {AvatarDefense1.transcenAttempt(old,"map.remove",key);return null;}
            pruneOverlayKey(key);
            return source.remove(key);
        }
        public final void clear()
        {
            ensureSourceKlass();
            try
            {
                ObjectIterator<Int2ObjectMap.Entry<V>> iterator=source.int2ObjectEntrySet().iterator();
                while(iterator.hasNext())
                {
                    Int2ObjectMap.Entry<V> entry=iterator.next();
                    if(!guard.test(entry.getIntKey(),entry.getValue()))iterator.remove();
                }
            }catch(Throwable ignored){}
        }
        public final ObjectSet<Int2ObjectMap.Entry<V>> int2ObjectEntrySet()
        {return new AbstractObjectSet<>()
        {
            public final int size()
            {return TranscenIds.this.size();}
            @SuppressWarnings("unchecked")
            public final ObjectIterator<Int2ObjectMap.Entry<V>> iterator()
            {
                ensureSourceKlass();
                final IdOverlayEntry[] ov=overlay;
                final ArrayList<IdOverlayEntry> live=ov.length==0?null:new ArrayList<>(ov.length);
                if(live!=null)
                {
                    for(int i=0;i<ov.length;i++)
                    {
                        IdOverlayEntry e=ov[i];
                        if(e!=null&&guard.test(e.key,(V)e.val))live.add(e);
                    }
                }
                ObjectIterator<Int2ObjectMap.Entry<V>> tmpBaseIt;
                try{tmpBaseIt=source.int2ObjectEntrySet().iterator();}
                catch(Throwable ignored){tmpBaseIt=ObjectIterators.emptyIterator();}
                final ObjectIterator<Int2ObjectMap.Entry<V>> baseIt=tmpBaseIt;
                return new ObjectIterator<>()
                {
                    private int ovIdx=0;
                    private Int2ObjectMap.Entry<V> nextBase;
                    private Int2ObjectMap.Entry<V> currentBase;
                    private boolean fromOverlay;

                    private final boolean inLive(int key)
                    {
                        if(live==null)return false;
                        for(int i=0;i<live.size();i++)
                        {
                            if(live.get(i).key==key)return true;
                        }
                        return false;
                    }

                    public final boolean hasNext()
                    {
                        if(live!=null&&ovIdx<live.size())return true;
                        if(nextBase!=null)return true;
                        while(baseIt.hasNext())
                        {
                            Int2ObjectMap.Entry<V> cand=baseIt.next();
                            if(cand!=null&&!inLive(cand.getIntKey()))
                            {
                                nextBase=cand;
                                return true;
                            }
                        }
                        return false;
                    }
                    public final Int2ObjectMap.Entry<V> next()
                    {
                        if(!hasNext())throw new NoSuchElementException();
                        if(live!=null&&ovIdx<live.size())
                        {
                            IdOverlayEntry e=live.get(ovIdx++);
                            fromOverlay=true;
                            currentBase=null;
                            final int k=e.key;
                            return new BasicEntry<>(k,(V)e.val)
                            {
                                public final V setValue(V value)
                                {return TranscenIds.this.put(k,value);}
                            };
                        }
                        fromOverlay=false;
                        currentBase=nextBase;
                        nextBase=null;
                        final int key=currentBase.getIntKey();
                        return new BasicEntry<>(key,currentBase.getValue())
                        {
                            public final V setValue(V value)
                            {return TranscenIds.this.put(key,value);}
                        };
                    }
                    public final void remove()
                    {
                        if(fromOverlay)
                        {
                            AvatarDefense1.transcenAttempt(null,"map.iterator.remove",null);
                            return;
                        }
                        if(currentBase==null)throw new IllegalStateException();
                        if(!guard.test(currentBase.getIntKey(),currentBase.getValue()))baseIt.remove();
                        else AvatarDefense1.transcenAttempt(currentBase.getValue(),"map.iterator.remove",currentBase.getIntKey());
                        currentBase=null;
                    }
                };
            }
        };}
    }

    private static final Object[] EMPTY_OBJ_OVERLAY=new Object[0];

    private static final class TranscenList<V> extends AbstractList<V>
    {
        private final List<V> delegate;
        private final Predicate<V> guard;
        private volatile Object[] overlay=EMPTY_OBJ_OVERLAY;

        TranscenList(List<V> source,Predicate<V> guard)
        {delegate=source;this.guard=guard;}

        final synchronized void ensureOverlay(V value)
        {
            if(value==null)return;
            try{if(!delegate.contains(value))delegate.add(value);}catch(Throwable ignored){}
            Object[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]==value)return;
            }
            Object[] next=Arrays.copyOf(cur,cur.length+1);
            next[cur.length]=value;
            registerProtectedArray(next);
            overlay=next;
        }

        final synchronized void pruneOverlay(Object value)
        {
            Object[] cur=overlay;
            int idx=-1;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]==value){idx=i;break;}
            }
            if(idx<0)return;
            if(cur.length==1){overlay=EMPTY_OBJ_OVERLAY;return;}
            Object[] next=new Object[cur.length-1];
            System.arraycopy(cur,0,next,0,idx);
            System.arraycopy(cur,idx+1,next,idx,cur.length-idx-1);
            registerProtectedArray(next);
            overlay=next;
        }

        @SuppressWarnings("unchecked")
        final void absorbProtectedFrom(List<?> prev)
        {
            if(prev instanceof TranscenList)
            {
                Object[] prevOv=((TranscenList<?>)prev).overlay;
                for(int i=0;i<prevOv.length;i++)
                {
                    V v=(V)prevOv[i];
                    if(v!=null&&guard.test(v))
                    {
                        ensureOverlay(v);
                        try{if(!delegate.contains(v))delegate.add(v);}catch(Throwable ignored){}
                    }
                }
            }
            try
            {
                for(Object item:prev)
                {
                    V v=(V)item;
                    if(v!=null&&guard.test(v))
                    {
                        ensureOverlay(v);
                        try{if(!delegate.contains(v))delegate.add(v);}catch(Throwable ignored){}
                    }
                }
            }catch(Throwable ignored){}
        }

        @SuppressWarnings("unchecked")
        private final ArrayList<V> missingOverlay()
        {
            Object[] cur=overlay;
            if(cur.length==0)return null;
            ArrayList<V> missing=null;
            for(int i=0;i<cur.length;i++)
            {
                V v=(V)cur[i];
                if(v!=null&&guard.test(v))
                {
                    boolean inDel=false;
                    try{inDel=delegate.contains(v);}catch(Throwable ignored){}
                    if(!inDel)
                    {
                        if(missing==null)missing=new ArrayList<>(2);
                        missing.add(v);
                    }
                }
            }
            return missing;
        }

        @SuppressWarnings("unchecked")
        private final ArrayList<Object> safeSnapshot()
        {
            ArrayList<Object> out=new ArrayList<>();
            try
            {
                Object[] base=delegate.toArray();
                if(base!=null)
                {
                    for(int i=0;i<base.length;i++)
                    {
                        out.add(base[i]);
                    }
                }
            }catch(Throwable ignored)
            {
                try
                {
                    int n=delegate.size();
                    for(int i=0;i<n;i++)
                    {
                        try{out.add(delegate.get(i));}
                        catch(IndexOutOfBoundsException oob){break;}
                    }
                }catch(Throwable ignored2){}
            }
            Object[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                V v=(V)cur[i];
                if(v!=null&&guard.test(v)&&!containsIdentity(out,v))
                {
                    out.add(v);
                }
            }
            return out;
        }

        @Override
        public final Object[] toArray()
        {
            return safeSnapshot().toArray();
        }

        @Override
        public final <T> T[] toArray(T[] a)
        {
            return safeSnapshot().toArray(a);
        }

        public final V get(int index)
        {
            int dSize=0;
            try{dSize=delegate.size();}catch(Throwable ignored){}
            if(index>=0&&index<dSize)
            {
                try{return delegate.get(index);}
                catch(IndexOutOfBoundsException ignored){}
            }
            ArrayList<V> missing=missingOverlay();
            int mIdx=index-dSize;
            if(missing!=null&&mIdx>=0&&mIdx<missing.size())return missing.get(mIdx);
            throw new IndexOutOfBoundsException(index);
        }
        public final int size()
        {
            int dSize=0;
            try{dSize=delegate.size();}catch(Throwable ignored){}
            ArrayList<V> missing=missingOverlay();
            return missing==null?dSize:dSize+missing.size();
        }
        @SuppressWarnings("unchecked")
        public final boolean contains(Object value)
        {
            try{if(delegate.contains(value))return true;}catch(Throwable ignored){}
            Object[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]!=null&&cur[i]==value&&guard.test((V)cur[i]))return true;
            }
            return false;
        }
        public final V set(int index,V value)
        {
            int dSize=delegate.size();
            V old=get(index);
            if(old!=value&&guard.test(old))
            {AvatarDefense1.transcenAttempt(old,"list.set",index);return old;}
            if(value!=null&&guard.test(value))ensureOverlay(value);
            if(index<dSize)return delegate.set(index,value);
            return old;
        }
        public final void add(int index,V value)
        {
            if(value!=null&&guard.test(value))ensureOverlay(value);
            int dSize=delegate.size();
            delegate.add(Math.min(index,dSize),value);
        }
        public final V remove(int index)
        {
            V old=get(index);
            if(guard.test(old))
            {AvatarDefense1.transcenAttempt(old,"list.removeIndex",index);return old;}
            pruneOverlay(old);
            int dSize=delegate.size();
            return index<dSize?delegate.remove(index):old;
        }
        @SuppressWarnings("unchecked")
        public final boolean remove(Object value)
        {
            if(value!=null&&guard.test((V)value))
            {AvatarDefense1.transcenAttempt(value,"list.remove",-1);return false;}
            pruneOverlay(value);
            int index=delegate.indexOf(value);
            if(index<0)return false;
            delegate.remove(index);
            return true;
        }
        public final boolean removeIf(final Predicate<? super V> filter)
        {
            return delegate.removeIf(new Predicate<V>()
            {
                @Override
                public final boolean test(V value)
                {
                    if(guard.test(value))
                    {AvatarDefense1.transcenAttempt(value,"list.protectedFilterSkip",filter.getClass().getName());return false;}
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
        {
            int limit=Math.min(to,delegate.size());
            for(int i=limit-1;i>=from;i--)if(!guard.test(delegate.get(i)))delegate.remove(i);
        }
        public final Iterator<V> iterator()
        {return listIterator(0);}
        public final ListIterator<V> listIterator(int start)
        {
            if(start<0||start>size())throw new IndexOutOfBoundsException(start);
            return new ListIterator<>()
            {
                private int cursor=start,last=-1;
                public final boolean hasNext()
                {return cursor<size();}
                public final boolean hasPrevious()
                {return cursor>0;}
                public final int nextIndex()
                {return cursor;}
                public final int previousIndex()
                {return cursor-1;}
                public final V next()
                {if(!hasNext())throw new NoSuchElementException();last=cursor++;return get(last);}
                public final V previous()
                {if(!hasPrevious())throw new NoSuchElementException();last=--cursor;return get(last);}
                public final void remove()
                {
                    if(last<0)throw new IllegalStateException();
                    V item=get(last);
                    if(!guard.test(item))
                    {
                        if(last<delegate.size())delegate.remove(last);
                        if(last<cursor)cursor--;
                    }else AvatarDefense1.transcenAttempt(item,"list.iterator.remove",last);
                    last=-1;
                }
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
            try
            {
                for(Map.Entry<Class<?>,List<V>> entry:source.entrySet())
                {
                    entry.setValue(transcenList(entry.getValue(),sectionGuard));
                }
            }catch(Throwable ignored){}
            delegate=transcenMap(source,new BiPredicate<Class<?>,List<V>>()
            {
                @Override
                public final boolean test(Class<?> type,List<V> list)
                {
                    if(list==null)return false;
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
        private final Set<V> delegate;
        private final Predicate<V> guard;
        private volatile Object[] overlay=EMPTY_OBJ_OVERLAY;

        TranscenSet(Set<V> source,Predicate<V> guard)
        {delegate=source;this.guard=guard;}

        final synchronized void ensureOverlay(V value)
        {
            if(value==null)return;
            try{if(!delegate.contains(value))delegate.add(value);}catch(Throwable ignored){}
            Object[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                if(Objects.equals(cur[i],value))return;
            }
            Object[] next=Arrays.copyOf(cur,cur.length+1);
            next[cur.length]=value;
            registerProtectedArray(next);
            overlay=next;
        }

        @SuppressWarnings("unchecked")
        final void absorbProtectedFrom(Set<?> prev)
        {
            if(prev instanceof TranscenSet)
            {
                Object[] prevOv=((TranscenSet<?>)prev).overlay;
                for(int i=0;i<prevOv.length;i++)
                {
                    V v=(V)prevOv[i];
                    if(v!=null&&guard.test(v))
                    {
                        ensureOverlay(v);
                        try{delegate.add(v);}catch(Throwable ignored){}
                    }
                }
            }
            try
            {
                for(Object item:prev)
                {
                    V v=(V)item;
                    if(v!=null&&guard.test(v))
                    {
                        ensureOverlay(v);
                        try{delegate.add(v);}catch(Throwable ignored){}
                    }
                }
            }catch(Throwable ignored){}
        }

        @SuppressWarnings("unchecked")
        private final int countLiveOverlay()
        {
            Object[] cur=overlay;
            int live=0;
            for(int i=0;i<cur.length;i++)
            {
                if(cur[i]!=null&&guard.test((V)cur[i]))live++;
            }
            return live;
        }

        public final int size()
        {
            int live=countLiveOverlay();
            int base=delegate.size();
            return base<live?live:base;
        }
        public final boolean isEmpty()
        {
            if(countLiveOverlay()>0)return false;
            return delegate.isEmpty();
        }
        @SuppressWarnings("unchecked")
        public final boolean contains(Object value)
        {
            if(delegate.contains(value))return true;
            Object[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                if(Objects.equals(cur[i],value)&&guard.test((V)cur[i]))return true;
            }
            return false;
        }
        public final boolean add(V value)
        {
            if(value!=null&&guard.test(value))ensureOverlay(value);
            return delegate.add(value);
        }
        @SuppressWarnings("unchecked")
        public final boolean remove(Object value)
        {
            if(value!=null&&guard.test((V)value))
            {AvatarDefense1.transcenAttempt(value,"set.remove",null);return false;}
            return delegate.remove(value);
        }
        public final void clear()
        {
            Iterator<V> it=delegate.iterator();
            while(it.hasNext())
            {
                if(!guard.test(it.next()))it.remove();
            }
        }
        @SuppressWarnings("unchecked")
        public final Iterator<V> iterator()
        {
            final Object[] ov=overlay;
            final ArrayList<V> live=ov.length==0?null:new ArrayList<>(ov.length);
            if(live!=null)
            {
                for(int i=0;i<ov.length;i++)
                {
                    if(ov[i]!=null&&guard.test((V)ov[i]))live.add((V)ov[i]);
                }
            }
            Iterator<V> tmpBaseIt;
            try{tmpBaseIt=delegate.iterator();}
            catch(Throwable ignored){tmpBaseIt=Collections.emptyIterator();}
            final Iterator<V> baseIt=tmpBaseIt;
            return new Iterator<>()
            {
                private int ovIdx=0;
                private V nextBase;
                private V currentBase;
                private boolean fromOverlay;

                public final boolean hasNext()
                {
                    if(live!=null&&ovIdx<live.size())return true;
                    if(nextBase!=null)return true;
                    while(baseIt.hasNext())
                    {
                        V cand=baseIt.next();
                        if(cand!=null&&(live==null||!live.contains(cand)))
                        {
                            nextBase=cand;
                            return true;
                        }
                    }
                    return false;
                }
                public final V next()
                {
                    if(!hasNext())throw new NoSuchElementException();
                    if(live!=null&&ovIdx<live.size())
                    {
                        fromOverlay=true;
                        currentBase=null;
                        return live.get(ovIdx++);
                    }
                    fromOverlay=false;
                    currentBase=nextBase;
                    nextBase=null;
                    return currentBase;
                }
                public final void remove()
                {
                    if(fromOverlay)
                    {
                        AvatarDefense1.transcenAttempt(null,"set.iterator.remove",null);
                        return;
                    }
                    if(currentBase==null)throw new IllegalStateException();
                    if(!guard.test(currentBase))baseIt.remove();
                    else AvatarDefense1.transcenAttempt(currentBase,"set.iterator.remove",null);
                    currentBase=null;
                }
            };
        }
    }

    private static final class LongOverlayEntry
    {
        final long key;
        final Object val;
        LongOverlayEntry(long k,Object v){this.key=k;this.val=v;}
    }
    private static final LongOverlayEntry[] EMPTY_LONG_OVERLAY=new LongOverlayEntry[0];

    /** Surgical overlay for {@code EntitySectionStorage.sections}: delegates all non-Avatar sections intact. */
    private static final class TranscenLongMap<V> extends AbstractLong2ObjectMap<V>
    {
        private final Long2ObjectMap<V> delegate;
        private final Predicate<Object> guard;
        private volatile LongOverlayEntry[] overlay=EMPTY_LONG_OVERLAY;

        TranscenLongMap(Long2ObjectMap<V> delegate,Predicate<Object> guard)
        {this.delegate=delegate;this.guard=guard;}

        final synchronized void ensureOverlay(long key,V value)
        {
            if(value==null)return;
            try{if(delegate.get(key)!=value)delegate.put(key,value);}catch(Throwable ignored){}
            LongOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                LongOverlayEntry e=cur[i];
                if(e!=null&&e.key==key)
                {
                    if(e.val==value)return;
                    LongOverlayEntry[] next=cur.clone();
                    next[i]=new LongOverlayEntry(key,value);
                    overlay=next;
                    return;
                }
            }
            // Prune stale sections that no longer hold any protected avatar before appending.
            ArrayList<LongOverlayEntry> kept=new ArrayList<>(cur.length+1);
            for(int i=0;i<cur.length;i++)
            {
                LongOverlayEntry e=cur[i];
                if(e!=null&&guard.test(e.val))kept.add(e);
            }
            kept.add(new LongOverlayEntry(key,value));
            overlay=kept.toArray(new LongOverlayEntry[0]);
        }

        @SuppressWarnings("unchecked")
        final void absorbProtectedFrom(Long2ObjectMap<?> prev)
        {
            if(prev instanceof TranscenLongMap)
            {
                LongOverlayEntry[] prevOv=((TranscenLongMap<?>)prev).overlay;
                for(int i=0;i<prevOv.length;i++)
                {
                    LongOverlayEntry e=prevOv[i];
                    if(e!=null&&guard.test(e.val))
                    {
                        ensureOverlay(e.key,(V)e.val);
                        try{delegate.put(e.key,(V)e.val);}catch(Throwable ignored){}
                    }
                }
            }
            try
            {
                for(Long2ObjectMap.Entry<?> e:prev.long2ObjectEntrySet())
                {
                    Object v=e.getValue();
                    if(v!=null&&guard.test(v))
                    {
                        ensureOverlay(e.getLongKey(),(V)v);
                        try{delegate.put(e.getLongKey(),(V)v);}catch(Throwable ignored){}
                    }
                }
            }catch(Throwable ignored){}
        }

        @SuppressWarnings("unchecked")
        private final V getOverlay(long key)
        {
            LongOverlayEntry[] cur=overlay;
            for(int i=0;i<cur.length;i++)
            {
                LongOverlayEntry e=cur[i];
                if(e!=null&&e.key==key&&guard.test(e.val))return (V)e.val;
            }
            return null;
        }

        private final int countLiveOverlay()
        {
            LongOverlayEntry[] cur=overlay;
            int live=0;
            for(int i=0;i<cur.length;i++)
            {
                LongOverlayEntry e=cur[i];
                if(e!=null&&guard.test(e.val))live++;
            }
            return live;
        }

        public final int size()
        {
            int live=countLiveOverlay();
            int base=delegate.size();
            return base<live?live:base;
        }
        public final boolean isEmpty()
        {
            if(countLiveOverlay()>0)return false;
            return delegate.isEmpty();
        }
        public final boolean containsKey(long key)
        {return getOverlay(key)!=null||delegate.containsKey(key);}
        public final V get(long key)
        {
            V ov=getOverlay(key);
            return ov!=null?ov:delegate.get(key);
        }
        public final V put(long key,V value)
        {
            V old=get(key);
            if(old!=null&&old!=value&&guard.test(old))
            {AvatarDefense1.transcenAttempt(old,"sectionMap.put",key);return old;}
            if(value!=null&&guard.test(value))ensureOverlay(key,value);
            return delegate.put(key,value);
        }
        @Override
        @Deprecated
        public final boolean containsKey(Object key)
        {
            if(!(key instanceof Long))return false;
            return containsKey(((Long)key).longValue());
        }
        @Override
        @Deprecated
        public final V get(Object key)
        {
            if(!(key instanceof Long))return null;
            return get(((Long)key).longValue());
        }
        @Override
        @Deprecated
        public final V remove(Object key)
        {
            if(!(key instanceof Long))return null;
            return remove(((Long)key).longValue());
        }
        public final V remove(long key)
        {
            V old=get(key);
            if(old!=null&&guard.test(old))
            {AvatarDefense1.transcenAttempt(old,"sectionMap.remove",key);return null;}
            return delegate.remove(key);
        }
        public final void clear()
        {
            delegate.clear();
        }
        public final ObjectSet<Long2ObjectMap.Entry<V>> long2ObjectEntrySet()
        {return new AbstractObjectSet<>()
        {
            public final int size()
            {return TranscenLongMap.this.size();}
            @SuppressWarnings("unchecked")
            public final ObjectIterator<Long2ObjectMap.Entry<V>> iterator()
            {
                final LongOverlayEntry[] ov=overlay;
                final ArrayList<LongOverlayEntry> live=ov.length==0?null:new ArrayList<>(ov.length);
                if(live!=null)
                {
                    for(int i=0;i<ov.length;i++)
                    {
                        LongOverlayEntry e=ov[i];
                        if(e!=null&&guard.test(e.val))live.add(e);
                    }
                }
                ObjectIterator<Long2ObjectMap.Entry<V>> tmpBaseIt;
                try{tmpBaseIt=delegate.long2ObjectEntrySet().iterator();}
                catch(Throwable ignored){tmpBaseIt=ObjectIterators.emptyIterator();}
                final ObjectIterator<Long2ObjectMap.Entry<V>> baseIt=tmpBaseIt;
                return new ObjectIterator<>()
                {
                    private int ovIdx=0;
                    private Long2ObjectMap.Entry<V> nextBase;
                    private Long2ObjectMap.Entry<V> currentBase;
                    private boolean fromOverlay;

                    private final boolean inLive(long key)
                    {
                        if(live==null)return false;
                        for(int i=0;i<live.size();i++)
                        {
                            if(live.get(i).key==key)return true;
                        }
                        return false;
                    }

                    public final boolean hasNext()
                    {
                        if(live!=null&&ovIdx<live.size())return true;
                        if(nextBase!=null)return true;
                        while(baseIt.hasNext())
                        {
                            Long2ObjectMap.Entry<V> cand=baseIt.next();
                            if(cand!=null&&!inLive(cand.getLongKey()))
                            {
                                nextBase=cand;
                                return true;
                            }
                        }
                        return false;
                    }
                    public final Long2ObjectMap.Entry<V> next()
                    {
                        if(!hasNext())throw new NoSuchElementException();
                        if(live!=null&&ovIdx<live.size())
                        {
                            LongOverlayEntry e=live.get(ovIdx++);
                            fromOverlay=true;
                            currentBase=null;
                            final long k=e.key;
                            return new BasicEntry<>(k,(V)e.val)
                            {
                                public final V setValue(V value)
                                {return TranscenLongMap.this.put(k,value);}
                            };
                        }
                        fromOverlay=false;
                        currentBase=nextBase;
                        nextBase=null;
                        final long key=currentBase.getLongKey();
                        return new BasicEntry<>(key,currentBase.getValue())
                        {
                            public final V setValue(V value)
                            {return TranscenLongMap.this.put(key,value);}
                        };
                    }
                    public final void remove()
                    {
                        if(fromOverlay)return;
                        if(currentBase==null)throw new IllegalStateException();
                        if(!guard.test(currentBase.getValue()))baseIt.remove();
                        currentBase=null;
                    }
                };
            }
        };}
    }

    private static final long[] EMPTY_LONGS=new long[0];

    private static final boolean containsSortedLong(long[] arr,long key)
    {
        for(int i=0;i<arr.length;i++)
        {
            if(arr[i]==key)return true;
            if(arr[i]>key)return false;
        }
        return false;
    }

    private static final long[] filterSortedRange(long[] arr,boolean hasFrom,long from,boolean hasTo,long to)
    {
        if(arr.length==0||(hasFrom&&hasTo&&from>=to))return EMPTY_LONGS;
        int count=0;
        for(int i=0;i<arr.length;i++)
        {
            long k=arr[i];
            if((!hasFrom||k>=from)&&(!hasTo||k<to))count++;
        }
        if(count==0)return EMPTY_LONGS;
        if(count==arr.length)return arr;
        long[] out=new long[count];
        int p=0;
        for(int i=0;i<arr.length;i++)
        {
            long k=arr[i];
            if((!hasFrom||k>=from)&&(!hasTo||k<to))out[p++]=k;
        }
        return out;
    }

    private static final LongBidirectionalIterator mergeSortedLongs(LongBidirectionalIterator base,long[] extra)
    {
        if(extra.length==0)return base;
        return new LongBidirectionalIterator()
        {
            private boolean hasBase;
            private long baseVal;
            private int ei=0;
            {
                advanceBase();
            }
            private final void advanceBase()
            {
                if(base.hasNext())
                {
                    baseVal=base.nextLong();
                    hasBase=true;
                }else
                {
                    hasBase=false;
                }
            }
            @Override public final boolean hasNext(){return hasBase||ei<extra.length;}
            @Override public final long nextLong()
            {
                if(!hasNext())throw new NoSuchElementException();
                if(!hasBase)return extra[ei++];
                if(ei>=extra.length)
                {
                    long v=baseVal;
                    advanceBase();
                    return v;
                }
                long ev=extra[ei];
                if(baseVal<ev)
                {
                    long v=baseVal;
                    advanceBase();
                    return v;
                }
                if(ev<baseVal)
                {
                    ei++;
                    return ev;
                }
                ei++;
                long v=baseVal;
                advanceBase();
                return v;
            }
            @Override public final boolean hasPrevious(){return false;}
            @Override public final long previousLong(){throw new NoSuchElementException();}
        };
    }

    /** Surgical overlay for {@code EntitySectionStorage.sectionIds}: preserves foreign delegate for all non-Avatar sections. */
    private static final class TranscenLongSet extends AbstractLongSortedSet
    {
        private final LongSortedSet delegate;
        private final Object storageHost;

        TranscenLongSet(LongSortedSet delegate,Object storageHost)
        {this.delegate=delegate;this.storageHost=storageHost;}

        final long[] liveKeys()
        {return AvatarRessurectClass.protectedSectionKeysForStorage(storageHost);}

        @Override public final boolean add(long k){return delegate.add(k);}
        @Override public final boolean remove(long k)
        {
            if(containsSortedLong(liveKeys(),k))return false;
            return delegate.remove(k);
        }
        @Override public final void clear(){delegate.clear();}
        @Override public final boolean contains(long k)
        {return containsSortedLong(liveKeys(),k)||delegate.contains(k);}
        @Override public final boolean isEmpty()
        {return liveKeys().length==0&&delegate.isEmpty();}
        @Override public final int size()
        {
            int s=delegate.size();
            long[] ov=liveKeys();
            for(int i=0;i<ov.length;i++)
            {
                if(!delegate.contains(ov[i]))s++;
            }
            return s;
        }
        @Override public final LongComparator comparator(){return delegate.comparator();}
        @Override public final long firstLong()
        {
            long[] ov=liveKeys();
            if(delegate.isEmpty())
            {
                if(ov.length==0)throw new NoSuchElementException();
                return ov[0];
            }
            long df=delegate.firstLong();
            return ov.length==0?df:Math.min(df,ov[0]);
        }
        @Override public final long lastLong()
        {
            long[] ov=liveKeys();
            if(delegate.isEmpty())
            {
                if(ov.length==0)throw new NoSuchElementException();
                return ov[ov.length-1];
            }
            long dl=delegate.lastLong();
            return ov.length==0?dl:Math.max(dl,ov[ov.length-1]);
        }
        @Override public final LongBidirectionalIterator iterator()
        {return mergeSortedLongs(delegate.iterator(),liveKeys());}
        @Override public final LongBidirectionalIterator iterator(long from)
        {
            long[] ov=liveKeys();
            long[] after=filterSortedRange(ov,true,from==Long.MAX_VALUE?Long.MAX_VALUE:(from+1L),false,0L);
            return mergeSortedLongs(delegate.iterator(from),after);
        }
        @Override public final LongSortedSet subSet(long from,long to)
        {return new OverlaySubLongSet(delegate.subSet(from,to),this,true,from,true,to);}
        @Override public final LongSortedSet headSet(long to)
        {return new OverlaySubLongSet(delegate.headSet(to),this,false,0L,true,to);}
        @Override public final LongSortedSet tailSet(long from)
        {return new OverlaySubLongSet(delegate.tailSet(from),this,true,from,false,0L);}
    }

    private static final class OverlaySubLongSet extends AbstractLongSortedSet
    {
        private final LongSortedSet subDelegate;
        private final TranscenLongSet parent;
        private final boolean hasFrom,hasTo;
        private final long from,to;

        OverlaySubLongSet(LongSortedSet subDelegate,TranscenLongSet parent,boolean hasFrom,long from,boolean hasTo,long to)
        {
            this.subDelegate=subDelegate;
            this.parent=parent;
            this.hasFrom=hasFrom;
            this.from=from;
            this.hasTo=hasTo;
            this.to=to;
        }

        private final long[] rangeKeys()
        {return filterSortedRange(parent.liveKeys(),hasFrom,from,hasTo,to);}

        @Override public final boolean contains(long k)
        {
            if((hasFrom&&k<from)||(hasTo&&k>=to))return false;
            return containsSortedLong(rangeKeys(),k)||subDelegate.contains(k);
        }
        @Override public final boolean isEmpty()
        {return rangeKeys().length==0&&subDelegate.isEmpty();}
        @Override public final int size()
        {
            int s=subDelegate.size();
            long[] ov=rangeKeys();
            for(int i=0;i<ov.length;i++)
            {
                if(!subDelegate.contains(ov[i]))s++;
            }
            return s;
        }
        @Override public final LongComparator comparator(){return subDelegate.comparator();}
        @Override public final long firstLong()
        {
            long[] ov=rangeKeys();
            if(subDelegate.isEmpty())
            {
                if(ov.length==0)throw new NoSuchElementException();
                return ov[0];
            }
            long df=subDelegate.firstLong();
            return ov.length==0?df:Math.min(df,ov[0]);
        }
        @Override public final long lastLong()
        {
            long[] ov=rangeKeys();
            if(subDelegate.isEmpty())
            {
                if(ov.length==0)throw new NoSuchElementException();
                return ov[ov.length-1];
            }
            long dl=subDelegate.lastLong();
            return ov.length==0?dl:Math.max(dl,ov[ov.length-1]);
        }
        @Override public final LongBidirectionalIterator iterator()
        {return mergeSortedLongs(subDelegate.iterator(),rangeKeys());}
        @Override public final LongBidirectionalIterator iterator(long fromEl)
        {
            long[] ov=rangeKeys();
            long[] after=filterSortedRange(ov,true,fromEl==Long.MAX_VALUE?Long.MAX_VALUE:(fromEl+1L),false,0L);
            return mergeSortedLongs(subDelegate.iterator(fromEl),after);
        }
        @Override public final LongSortedSet subSet(long f,long t)
        {
            long nf=hasFrom?Math.max(from,f):f;
            long nt=hasTo?Math.min(to,t):t;
            return new OverlaySubLongSet(subDelegate.subSet(f,t),parent,true,nf,true,nt);
        }
        @Override public final LongSortedSet headSet(long t)
        {
            long nt=hasTo?Math.min(to,t):t;
            return new OverlaySubLongSet(subDelegate.headSet(t),parent,hasFrom,from,true,nt);
        }
        @Override public final LongSortedSet tailSet(long f)
        {
            long nf=hasFrom?Math.max(from,f):f;
            return new OverlaySubLongSet(subDelegate.tailSet(f),parent,true,nf,hasTo,to);
        }
    }

    private static volatile Class<?> EXPLODE_PARTICLE_CLS;
    private static volatile boolean EXPLODE_PARTICLE_PROBED;
    private static volatile long PARTICLE_LEVEL_OFF = -1L;
    private static volatile long PARTICLE_X_OFF = -1L;
    private static volatile long PARTICLE_Y_OFF = -1L;
    private static volatile long PARTICLE_Z_OFF = -1L;

    private static final void ensureParticleOffsets() {
        if (EXPLODE_PARTICLE_PROBED) {
            return;
        }
        try {
            Class<?> ep = Class.forName("net.minecraft.client.particle.ExplodeParticle", false, TranscenHolderProtect.class.getClassLoader());
            Class<?> p = ep;
            while (p != null && p != Object.class && !"net.minecraft.client.particle.Particle".equals(p.getName())) {
                p = p.getSuperclass();
            }
            if (p != null) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(p)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    String n = f.getName();
                    if ("f_107208_".equals(n) || "level".equals(n)) {
                        PARTICLE_LEVEL_OFF = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if ("f_107212_".equals(n) || "x".equals(n)) {
                        PARTICLE_X_OFF = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if ("f_107213_".equals(n) || "y".equals(n)) {
                        PARTICLE_Y_OFF = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if ("f_107214_".equals(n) || "z".equals(n)) {
                        PARTICLE_Z_OFF = boot_DirectMemory.directObjectFieldOffset(f);
                    }
                }
            }
            EXPLODE_PARTICLE_CLS = ep;
        } catch (Throwable ignored) {
            EXPLODE_PARTICLE_CLS = null;
        } finally {
            EXPLODE_PARTICLE_PROBED = true;
        }
    }

    private static final boolean isInsideLiveAvatarPoofBox(Object levelObj, double x, double y, double z) {
        if (levelObj != null && !(levelObj instanceof net.minecraft.world.level.Level)) {
            return false;
        }
        net.minecraft.world.level.Level lvl = (net.minecraft.world.level.Level) levelObj;
        boolean isClient = lvl == null || lvl.isClientSide;
        net.minecraft.resources.ResourceLocation dim = lvl != null ? lvl.dimension().location() : null;
        Collection<TranscenAuthority.AvatarState> states = isClient
                ? TranscenAuthority.allClientStates()
                : TranscenAuthority.allServerStates();
        if (states == null || states.isEmpty()) {
            return false;
        }
        for (TranscenAuthority.AvatarState state : states) {
            if (state == null) {
                continue;
            }
            if (dim != null && state.dimension != null && !dim.equals(state.dimension)) {
                continue;
            }
            net.minecraft.world.entity.monster.Zombie shell = state.shell;
            boolean alive;
            if (isClient) {
                alive = state.health > 0 && (shell == null || AvatarAbsoluteDamageClass.get(shell) > 0.0F);
            } else {
                alive = shell != null
                        ? (!shell.isRemoved() && AvatarAbsoluteDamageClass.get(shell) > 0.0F)
                        : (state.health > 0);
            }
            if (!alive) {
                continue;
            }
            double ax = shell != null ? shell.getX() : state.x;
            double ay = shell != null ? shell.getY() : state.y;
            double az = shell != null ? shell.getZ() : state.z;
            double w = shell != null ? shell.getBbWidth() : 0.6D;
            double h = shell != null ? shell.getBbHeight() : 1.95D;
            if (Math.abs(x - ax) <= w + 0.25D
                    && y >= ay - 0.15D && y <= ay + h + 0.25D
                    && Math.abs(z - az) <= w + 0.25D) {
                return true;
            }
        }
        return false;
    }

    public static final boolean shouldBlockAvatarPoof(Object levelObj, Object particleOptions, double x, double y, double z) {
        if (particleOptions != net.minecraft.core.particles.ParticleTypes.POOF) {
            return false;
        }
        if (TranscenAuthority.allServerStates().isEmpty() && TranscenAuthority.allClientStates().isEmpty()) {
            return false;
        }
        return isInsideLiveAvatarPoofBox(levelObj, x, y, z);
    }

    public static final boolean shouldBlockAvatarPoofParticle(Object particle) {
        if (particle == null) {
            return false;
        }
        if (TranscenAuthority.allServerStates().isEmpty() && TranscenAuthority.allClientStates().isEmpty()) {
            return false;
        }
        ensureParticleOffsets();
        Class<?> ep = EXPLODE_PARTICLE_CLS;
        if (ep == null || !ep.isInstance(particle)) {
            return false;
        }
        if (PARTICLE_LEVEL_OFF < 0L || PARTICLE_X_OFF < 0L || PARTICLE_Y_OFF < 0L || PARTICLE_Z_OFF < 0L) {
            return false;
        }
        Object lvl = boot_DirectMemory.directGetReference(particle, PARTICLE_LEVEL_OFF);
        double x = boot_DirectMemory.directGetObjDouble(particle, PARTICLE_X_OFF);
        double y = boot_DirectMemory.directGetObjDouble(particle, PARTICLE_Y_OFF);
        double z = boot_DirectMemory.directGetObjDouble(particle, PARTICLE_Z_OFF);
        return isInsideLiveAvatarPoofBox(lvl, x, y, z);
    }
}
