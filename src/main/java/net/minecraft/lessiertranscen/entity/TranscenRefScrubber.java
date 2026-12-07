package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import it.unimi.dsi.fastutil.ints.AbstractInt2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sun.misc.Unsafe;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zero-lag time-sliced static reference scrubber modeled after 000-meikyo's ClientErasureScrub,
 * enhanced with Class.getDeclaredFields0 bypass (immune to reflectionData poisoning such as antiRefGetMF),
 * nested Map[]/Collection[] array scrubbing, and 1-level wrapper scrubbing (e.g. EntityInstance).
 */
@Mod.EventBusSubscriber(modid = TranscenMod.MODID)
public final class TranscenRefScrubber {
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final int MAX_MAP = 16384;
    private static final long REDISCOVER_MS = 60_000L;
    private static final long SLICE_NANOS = 2_000_000L; // 2ms hard budget per tick
    private static final int SLICE_SLOTS = 1024;

    private static final Set<UUID> TARGET_UUIDS = ConcurrentHashMap.newKeySet();
    private static final Set<Entity> TARGET_ENTITIES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Object> TARGET_OBJECTS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<Class<?>, List<Field>> STATIC_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, List<Slot>> CLASS_STATIC_SLOTS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> WRAPPER_REF_OFFSETS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, long[]> OWN_FOREIGN_REF_OFFSETS = new ConcurrentHashMap<>();
    private static volatile Map<String, List<Slot>> EXACT_PKG_CONTAINER_SLOTS = Map.of();

    private static volatile boolean eventBusOffsetsResolved;
    private static long eventBusListenersOffset = -1L;
    private static long eventBusIdOffset = -1L;

    private static volatile List<Slot> candidates;
    private static volatile long candidatesAt;
    private static volatile long urgentUntil;
    private static volatile boolean pending;
    private static volatile boolean passActive;
    private static volatile int cursor;
    private static volatile long lastPassDoneMs;
    private static final AtomicBoolean SCRUBBING = new AtomicBoolean();
    private static final AtomicBoolean INDEXING = new AtomicBoolean();

    private static volatile boolean arrayListOffsetsResolved;
    private static long arrayListDataOffset = -1L;
    private static long arrayListSizeOffset = -1L;

    private static final java.util.concurrent.LinkedBlockingQueue<Runnable> INDEX_QUEUE = new java.util.concurrent.LinkedBlockingQueue<>();
    private static final AtomicBoolean INDEXER_STARTED = new AtomicBoolean();
    private static final java.util.concurrent.Executor INDEXER = task -> {
        if (task == null) return;
        INDEX_QUEUE.offer(task);
        if (INDEXER_STARTED.compareAndSet(false, true)) {
            AliceHotSpot.spawnNativeDaemon("lt-static-index", () -> {
                while (true) {
                    try {
                        Runnable next = INDEX_QUEUE.take();
                        next.run();
                    } catch (InterruptedException e) {
                        Thread.interrupted();
                    } catch (Throwable ignored) {
                    }
                }
            }, Thread.MIN_PRIORITY);
        }
    };

    private record Slot(Object base, long offset, Class<?> fieldType, String owner, String name) {}

    private TranscenRefScrubber() {}

    public static final void warmupIndex() {
        if (candidates == null) {
            requestIndex();
        }
    }

    /**
     * Freezes 1-to-1 bidirectional foreign controller POJOs (e.g. non-Entity controller <-> proxy Entity)
     * immediately when the proxy enters its 21-tick forced death tumble so the controller neither moves away
     * nor spawns replacement proxies before final erasure.
     */
    public static final void freezeLinkedControllersForTumble(Entity victim, UUID root) {
        if (victim == null || root == null || victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        for (Object owner : extractOwnForeignOwners(victim)) {
            for (long off : wrapperRefOffsets(owner.getClass())) {
                if (UNSAFE.getObject(owner, off) == victim) {
                    TranscenTrace.transcenFreezeController(owner, root);
                    break;
                }
            }
        }
    }

    /**
     * Marks a killed/erased entity, removes it in O(1) from Forge's EventBus,
     * and directly scrubs the static fields declared on the victim's own foreign class hierarchy
     * (sub-microsecond fast path), then schedules the background time-sliced sweep.
     */
    public static final void scrubImmediateForVictim(Entity victim) {
        if (victim == null || victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        UUID id = safeUuid(victim);
        if (id != null) {
            TARGET_UUIDS.add(id);
        }
        TARGET_ENTITIES.add(victim);

        // O(1) direct removal from MinecraftForge.EVENT_BUS (bypasses unregister hooks).
        scrubEventBusDirect(victim);

        // O(1) 1-hop linked-owner extraction: captures proxy->owner POJOs (e.g. proxy Entity -> non-Entity controller)
        // declared on the victim's own foreign class hierarchy without scanning any other classes.
        List<Object> linkedOwners = extractOwnForeignOwners(victim);
        List<Entity> linkedProxies = null;
        for (Object owner : linkedOwners) {
            TARGET_OBJECTS.add(owner);
            scrubEventBusDirect(owner);
            retireOwnerBossEvents(owner);
            linkedProxies = collectOwnerEntities(owner, victim, linkedProxies);
        }

        // O(1) pre-indexed exact-package container scrub (<1us): hits static Collection/Map/array registries
        // in the exact package of the victim and its 1-hop linked owner(s) with zero class scanning.
        Map<String, List<Slot>> byPkg = EXACT_PKG_CONTAINER_SLOTS;
        String victimPkg = exactPackageOf(victim.getClass().getName());
        boolean scrubbedPkg = scrubExactPackageSlots(byPkg, victimPkg);
        for (Object owner : linkedOwners) {
            String ownerPkg = exactPackageOf(owner.getClass().getName());
            if (ownerPkg != null && !ownerPkg.equals(victimPkg)) {
                scrubExactPackageSlots(byPkg, ownerPkg);
            }
        }

        // Direct fallback if startup index has not finished populating yet: inspect victim's own static fields.
        if (!scrubbedPkg) {
            for (Class<?> c = victim.getClass(); c != null && c != Object.class && !skipClass(c.getName()); c = c.getSuperclass()) {
                for (Slot slot : directStaticSlotsOf(c)) {
                    try {
                        scrubSlot(slot);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        if (linkedProxies != null) {
            for (Entity proxy : linkedProxies) {
                if (proxy.level() instanceof net.minecraft.server.level.ServerLevel) {
                    TranscenExecution.transcenErase(proxy);
                }
            }
        }

        long now = System.currentTimeMillis();
        pending = true;
        urgentUntil = Math.max(urgentUntil, now + 15_000L);
        if (candidates == null || now - candidatesAt > REDISCOVER_MS) {
            requestIndex();
        }
    }

    private static final boolean ensureEventBusOffsets() {
        if (!eventBusOffsetsResolved) {
            try {
                long listenersOff = -1L;
                long busIdOff = -1L;
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(EventBus.class)) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    String name = f.getName();
                    if ("listeners".equals(name)) {
                        listenersOff = UNSAFE.objectFieldOffset(f);
                    } else if ("busID".equals(name)) {
                        busIdOff = UNSAFE.objectFieldOffset(f);
                    }
                }
                eventBusListenersOffset = listenersOff;
                eventBusIdOffset = busIdOff;
            } catch (Throwable ignored) {
                eventBusListenersOffset = -1L;
                eventBusIdOffset = -1L;
            }
            eventBusOffsetsResolved = true;
        }
        return eventBusListenersOffset >= 0L && eventBusIdOffset >= 0L;
    }

    private static final void scrubEventBusDirect(Object victim) {
        if (victim == null) return;
        try {
            Object bus = MinecraftForge.EVENT_BUS;
            if (bus instanceof EventBus && ensureEventBusOffsets()) {
                Object raw = UNSAFE.getObject(bus, eventBusListenersOffset);
                if (raw instanceof ConcurrentHashMap<?, ?> listenersMap) {
                    int busId = UNSAFE.getInt(bus, eventBusIdOffset);
                    Object removed = listenersMap.remove(victim);
                    if (removed instanceof List<?> list) {
                        for (Object item : list) {
                            if (item instanceof IEventListener listener) {
                                ListenerList.unregisterAll(busId, listener);
                            }
                        }
                    }
                    return;
                }
            }
            MinecraftForge.EVENT_BUS.unregister(victim);
        } catch (Throwable ignored) {
        }
    }

    private static final List<Slot> directStaticSlotsOf(Class<?> type) {
        return CLASS_STATIC_SLOTS.computeIfAbsent(type, key -> {
            List<Field> fields = staticFieldsOf(key);
            if (fields.isEmpty()) return List.of();
            List<Slot> out = new ArrayList<>(fields.size());
            for (Field field : fields) {
                try {
                    Object base = UNSAFE.staticFieldBase(field);
                    long off = UNSAFE.staticFieldOffset(field);
                    out.add(new Slot(base, off, field.getType(), key.getName(), field.getName()));
                } catch (Throwable ignored) {
                }
            }
            return out.isEmpty() ? List.of() : out;
        });
    }

    private static final void enqueue(UUID id, Entity victim) {
        if (victim instanceof Player || victim instanceof TranscenAvatarContract) return;
        if (id != null) TARGET_UUIDS.add(id);
        if (victim != null) TARGET_ENTITIES.add(victim);
        long now = System.currentTimeMillis();
        pending = true;
        urgentUntil = Math.max(urgentUntil, now + 15_000L);
        if (candidates == null || now - candidatesAt > REDISCOVER_MS) {
            requestIndex();
        }
    }

    static final void clearTargets() {
        TARGET_UUIDS.clear();
        TARGET_ENTITIES.clear();
        TARGET_OBJECTS.clear();
        pending = false;
        passActive = false;
        cursor = 0;
    }

    @SubscribeEvent
    public static final void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickScrub();
    }

    @SubscribeEvent
    public static final void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickScrub();
    }

    public static final void tickScrub() {
        if (TARGET_UUIDS.isEmpty() && TARGET_ENTITIES.isEmpty() && TARGET_OBJECTS.isEmpty()) return;
        long now = System.currentTimeMillis();
        long interval = (pending || now < urgentUntil) ? 500L : 5000L;
        if (!passActive && now - lastPassDoneMs < interval) {
            return;
        }
        int removed = scrubSlice();
        if (removed == 0 && pending && now > urgentUntil) {
            pending = false;
        }
    }

    private static final void requestIndex() {
        if (!INDEXING.compareAndSet(false, true)) return;
        INDEXER.execute(() -> {
            try {
                buildIndex();
            } catch (Throwable ignored) {
            } finally {
                INDEXING.set(false);
            }
        });
    }

    private static final void buildIndex() {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return;
        List<Slot> out = new ArrayList<>(512);
        Map<String, List<Slot>> byPkg = new HashMap<>(256);
        for (Class<?> type : classes) {
            if (type == null || type.isArray() || type.isPrimitive() || skipClass(type.getName())) continue;
            int before = out.size();
            appendStaticSlots(type, out);
            if (out.size() > before) {
                String pkg = exactPackageOf(type.getName());
                if (pkg != null) {
                    for (int i = before; i < out.size(); i++) {
                        Slot s = out.get(i);
                        if (isContainerOrForeignSlot(s.fieldType)) {
                            byPkg.computeIfAbsent(pkg, k -> new ArrayList<>(4)).add(s);
                        }
                    }
                }
            }
        }
        candidates = out;
        EXACT_PKG_CONTAINER_SLOTS = byPkg;
        candidatesAt = System.currentTimeMillis();
    }

    private static final boolean isContainerOrForeignSlot(Class<?> ft) {
        if (ft == null || ft.isPrimitive()) return false;
        if (Collection.class.isAssignableFrom(ft) || Map.class.isAssignableFrom(ft)) return true;
        if (ft.isArray() && !ft.getComponentType().isPrimitive()) return true;
        return !skipClass(ft.getName());
    }

    private static final String exactPackageOf(String className) {
        if (className == null) return null;
        int slash = className.indexOf('/');
        if (slash > 0) className = className.substring(0, slash);
        int dot = className.lastIndexOf('.');
        return dot > 0 ? className.substring(0, dot + 1) : null;
    }

    private static final boolean scrubExactPackageSlots(Map<String, List<Slot>> byPkg, String pkg) {
        if (pkg == null) return false;
        List<Slot> slots = byPkg.get(pkg);
        if (slots == null) {
            slots = indexSingleExactPackage(pkg);
        }
        if (slots == null || slots.isEmpty()) return false;
        for (Slot slot : slots) {
            try {
                scrubSlot(slot);
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    private static final List<Slot> indexSingleExactPackage(String pkg) {
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return List.of();
        List<Slot> found = new ArrayList<>(4);
        for (Class<?> type : classes) {
            if (type == null || type.isArray() || type.isPrimitive()) continue;
            String name = type.getName();
            if (!name.startsWith(pkg) || name.indexOf('.', pkg.length()) >= 0 || skipClass(name)) continue;
            for (Field field : staticFieldsOf(type)) {
                if (!isContainerOrForeignSlot(field.getType())) continue;
                try {
                    found.add(new Slot(UNSAFE.staticFieldBase(field), UNSAFE.staticFieldOffset(field),
                            field.getType(), name, field.getName()));
                } catch (Throwable ignored) {
                }
            }
        }
        Map<String, List<Slot>> next = new HashMap<>(EXACT_PKG_CONTAINER_SLOTS);
        next.put(pkg, found);
        EXACT_PKG_CONTAINER_SLOTS = next;
        return found;
    }

    private static final List<Object> extractOwnForeignOwners(Entity victim) {
        Class<?> cls = victim.getClass();
        String victimPrefix = foreignPackagePrefix(cls);
        if (victimPrefix == null) return List.of();
        long[] offs = OWN_FOREIGN_REF_OFFSETS.computeIfAbsent(cls, key -> {
            List<Long> list = new ArrayList<>(4);
            for (Class<?> c = key; c != null && c != Object.class && !skipClass(c.getName()); c = c.getSuperclass()) {
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    Class<?> ft = f.getType();
                    if (ft.isArray() || skipClass(ft.getName())
                            || Map.class.isAssignableFrom(ft) || Collection.class.isAssignableFrom(ft)
                            || Entity.class.isAssignableFrom(ft)) {
                        continue;
                    }
                    try {
                        list.add(UNSAFE.objectFieldOffset(f));
                    } catch (Throwable ignored) {
                    }
                }
            }
            long[] arr = new long[list.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = list.get(i);
            return arr;
        });
        if (offs.length == 0) return List.of();
        List<Object> out = new ArrayList<>(offs.length);
        for (long off : offs) {
            Object val = UNSAFE.getObject(victim, off);
            if (val == null || val == victim || val instanceof Entity || val instanceof Map<?, ?> || val instanceof Collection<?>) {
                continue;
            }
            String valName = val.getClass().getName();
            if (!skipClass(valName) && valName.startsWith(victimPrefix)) {
                out.add(val);
            }
        }
        return out;
    }

    private static final void retireOwnerBossEvents(Object owner) {
        if (owner == null) return;
        for (long off : wrapperRefOffsets(owner.getClass())) {
            Object val = UNSAFE.getObject(owner, off);
            if (val instanceof net.minecraft.server.level.ServerBossEvent bar) {
                try {
                    bar.setVisible(false);
                    bar.removeAllPlayers();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static final List<Entity> collectOwnerEntities(Object owner, Entity victim, List<Entity> acc) {
        if (owner == null) return acc;
        String prefix = foreignPackagePrefix(victim.getClass());
        if (prefix == null) return acc;
        for (long off : wrapperRefOffsets(owner.getClass())) {
            Object val = UNSAFE.getObject(owner, off);
            if (val instanceof Entity e && e != victim && !(e instanceof Player) && !(e instanceof TranscenAvatarContract)
                    && e.getClass().getName().startsWith(prefix)) {
                UNSAFE.putObject(owner, off, null);
                UUID eid = safeUuid(e);
                if (eid != null) TARGET_UUIDS.add(eid);
                TARGET_ENTITIES.add(e);
                if (acc == null) acc = new ArrayList<>(2);
                acc.add(e);
            }
        }
        return acc;
    }

    private static final List<Slot> collectSlotsForPrefix(String pkgPrefix) {
        List<Slot> cached = candidates;
        if (cached != null) {
            List<Slot> matched = new ArrayList<>(64);
            for (Slot s : cached) {
                if (s.owner.startsWith(pkgPrefix)) {
                    matched.add(s);
                }
            }
            if (!matched.isEmpty()) return matched;
        }
        Class<?>[] classes = TranscenNative.loadedClasses();
        if (classes == null) return List.of();
        List<Slot> out = new ArrayList<>(64);
        for (Class<?> type : classes) {
            if (type == null || type.isArray() || type.isPrimitive()) continue;
            String name = type.getName();
            if (!name.startsWith(pkgPrefix) || skipClass(name)) continue;
            appendStaticSlots(type, out);
        }
        return out;
    }

    private static final void appendStaticSlots(Class<?> type, List<Slot> out) {
        try {
            for (Field field : staticFieldsOf(type)) {
                try {
                    Object base = UNSAFE.staticFieldBase(field);
                    long off = UNSAFE.staticFieldOffset(field);
                    out.add(new Slot(base, off, field.getType(), type.getName(), field.getName()));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final List<Field> staticFieldsOf(Class<?> type) {
        return STATIC_FIELDS.computeIfAbsent(type, key -> {
            Field[] declared = AliceHotSpot.getDeclaredFieldsBypass(key);
            if (declared.length == 0) return List.of();
            List<Field> out = new ArrayList<>();
            for (Field f : declared) {
                if (!Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                out.add(f);
            }
            return out.isEmpty() ? List.of() : out;
        });
    }

    private static final int scrubSlice() {
        if (!SCRUBBING.compareAndSet(false, true)) return 0;
        int changed = 0;
        try {
            List<Slot> slots = candidates;
            if (slots == null) {
                requestIndex();
                return 0;
            }
            long now = System.currentTimeMillis();
            if (now - candidatesAt > REDISCOVER_MS) {
                requestIndex();
            }
            if (slots.isEmpty()) {
                passActive = false;
                cursor = 0;
                lastPassDoneMs = now;
                return 0;
            }
            int i = cursor;
            if (i <= 0) {
                passActive = true;
            }
            int limit = Math.min(slots.size(), i + SLICE_SLOTS);
            long deadline = System.nanoTime() + SLICE_NANOS;
            for (; i < limit; i++) {
                try {
                    changed += scrubSlot(slots.get(i));
                } catch (Throwable ignored) {
                }
                if ((i & 0x3F) == 63 && System.nanoTime() > deadline) {
                    i++;
                    break;
                }
            }
            if (i >= slots.size()) {
                cursor = 0;
                passActive = false;
                lastPassDoneMs = System.currentTimeMillis();
            } else {
                cursor = i;
            }
        } finally {
            SCRUBBING.set(false);
        }
        return changed;
    }

    private static final int scrubSlot(Slot slot) {
        Object value = UNSAFE.getObject(slot.base, slot.offset);
        if (value == null) return 0;
        if (value instanceof Map<?, ?> map) {
            return scrubMap(slot, null, -1, map);
        }
        if (value instanceof Collection<?> col) {
            return scrubCollection(slot, null, -1, col);
        }
        if (value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive()) {
            return scrubArray(value);
        }
        if (matches(value)) {
            UNSAFE.putObject(slot.base, slot.offset, null);
            return 1;
        }
        return 0;
    }

    private static final int scrubArray(Object array) {
        int removed = 0;
        int length = Array.getLength(array);
        int cap = Math.min(length, MAX_MAP);
        for (int i = 0; i < cap; i++) {
            Object elem = Array.get(array, i);
            if (elem == null) continue;
            if (elem instanceof Map<?, ?> map) {
                removed += scrubMap(null, array, i, map);
            } else if (elem instanceof Collection<?> col) {
                removed += scrubCollection(null, array, i, col);
            } else if (matches(elem)) {
                try {
                    Array.set(array, i, null);
                    removed++;
                } catch (Throwable ignored) {
                }
            }
        }
        return removed;
    }

    @SuppressWarnings("unchecked")
    private static final int scrubMap(Slot slot, Object parentArray, int arrayIdx, Map<?, ?> map) {
        int initialSize;
        try {
            initialSize = map.size();
        } catch (Throwable t) {
            return 0;
        }
        if (initialSize <= 0 || initialSize > MAX_MAP) return 0;

        int maxSteps = Math.max(16, initialSize * 2 + 8);
        int steps = 0;
        int removed = 0;
        boolean needsReplace = false;
        try {
            Iterator<? extends Map.Entry<?, ?>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                if (++steps > maxSteps) {
                    needsReplace = true;
                    break;
                }
                Map.Entry<?, ?> entry = it.next();
                Object k = entry.getKey();
                Object v = entry.getValue();
                if (!matches(k) && !matches(v)) continue;
                scrubWrapperInPlace(v);
                int before = map.size();
                it.remove();
                if (map.size() >= before) {
                    needsReplace = true;
                    break;
                }
                removed++;
            }
            if (!needsReplace) {
                for (Map.Entry<?, ?> entry : snapshotEntries(map)) {
                    if (matches(entry.getKey()) || matches(entry.getValue())) {
                        needsReplace = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            needsReplace = true;
        }

        if (needsReplace) {
            if (map instanceof Int2ObjectMap<?> intMap) {
                List<Int2ObjectMap.Entry<?>> entries = snapshotIntEntries(intMap);
                int matchedCount = 0;
                for (Int2ObjectMap.Entry<?> e : entries) {
                    if (matches(e.getValue())) {
                        scrubWrapperInPlace(e.getValue());
                        matchedCount++;
                    }
                }
                if (matchedCount > 0) {
                    Int2ObjectMap<Object> clean = intMap instanceof Int2ObjectLinkedOpenHashMap<?>
                            ? new Int2ObjectLinkedOpenHashMap<>(Math.max(16, entries.size()))
                            : new Int2ObjectOpenHashMap<>(Math.max(16, entries.size()));
                    for (Int2ObjectMap.Entry<?> e : entries) {
                        if (!matches(e.getValue())) clean.put(e.getIntKey(), e.getValue());
                    }
                    if (writeBack(slot, parentArray, arrayIdx, clean)) {
                        removed = Math.max(removed, matchedCount);
                    }
                }
            } else {
                List<Map.Entry<?, ?>> entries = snapshotEntries(map);
                int matchedCount = 0;
                for (Map.Entry<?, ?> e : entries) {
                    if (matches(e.getKey()) || matches(e.getValue())) {
                        scrubWrapperInPlace(e.getValue());
                        matchedCount++;
                    }
                }
                if (matchedCount > 0) {
                    Map<Object, Object> clean = newCanonicalMap(map, entries);
                    for (Map.Entry<?, ?> e : entries) {
                        Object k = e.getKey();
                        Object v = e.getValue();
                        if (matches(k) || matches(v)) continue;
                        if (clean instanceof ConcurrentMap && (k == null || v == null)) continue;
                        clean.put(k, v);
                    }
                    if (writeBack(slot, parentArray, arrayIdx, clean)) {
                        removed = Math.max(removed, matchedCount);
                    }
                }
            }
        }
        return removed;
    }

    @SuppressWarnings("unchecked")
    private static final int scrubCollection(Slot slot, Object parentArray, int arrayIdx, Collection<?> collection) {
        int initialSize;
        try {
            initialSize = collection.size();
        } catch (Throwable t) {
            return 0;
        }
        if (initialSize <= 0 || initialSize > MAX_MAP) return 0;

        int maxSteps = Math.max(16, initialSize * 2 + 8);
        int steps = 0;
        int removed = 0;
        boolean needsReplace = false;
        try {
            Iterator<?> it = collection.iterator();
            while (it.hasNext()) {
                if (++steps > maxSteps) {
                    needsReplace = true;
                    break;
                }
                Object elem = it.next();
                if (!matches(elem)) continue;
                scrubWrapperInPlace(elem);
                int before = collection.size();
                it.remove();
                if (collection.size() >= before) {
                    needsReplace = true;
                    break;
                }
                removed++;
            }
            if (!needsReplace) {
                for (Object elem : snapshotCollection(collection)) {
                    if (matches(elem)) {
                        needsReplace = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            needsReplace = true;
        }

        if (needsReplace) {
            if (collection instanceof ArrayList<?> list) {
                int compacted = compactArrayListInPlace(list);
                if (compacted > 0) {
                    removed = Math.max(removed, compacted);
                    boolean still = false;
                    for (Object elem : snapshotCollection(collection)) {
                        if (matches(elem)) {
                            still = true;
                            break;
                        }
                    }
                    if (!still) return removed;
                }
            }
            List<Object> elems = snapshotCollection(collection);
            int matchedCount = 0;
            for (Object elem : elems) {
                if (matches(elem)) {
                    scrubWrapperInPlace(elem);
                    matchedCount++;
                }
            }
            if (matchedCount > 0) {
                Collection<Object> clean = newCanonicalCollection(collection, elems.size());
                for (Object elem : elems) {
                    if (matches(elem) || (clean instanceof ConcurrentLinkedQueue && elem == null)) continue;
                    clean.add(elem);
                }
                if (writeBack(slot, parentArray, arrayIdx, clean)) {
                    removed = Math.max(removed, matchedCount);
                }
            }
        }
        return removed;
    }

    private static final boolean writeBack(Slot slot, Object parentArray, int arrayIdx, Object replacement) {
        if (slot != null) {
            if (slot.fieldType.isAssignableFrom(replacement.getClass())) {
                UNSAFE.putObject(slot.base, slot.offset, replacement);
                return true;
            }
            return false;
        }
        if (parentArray != null && arrayIdx >= 0) {
            try {
                Array.set(parentArray, arrayIdx, replacement);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static final boolean matches(Object candidate) {
        if (candidate == null) return false;
        if (TARGET_OBJECTS.contains(candidate)) return true;
        if (candidate instanceof UUID uuid) {
            return TARGET_UUIDS.contains(uuid);
        }
        if (candidate instanceof Entity entity) {
            if (TARGET_ENTITIES.contains(entity)) return true;
            UUID id = safeUuid(entity);
            return id != null && TARGET_UUIDS.contains(id);
        }
        // 1-level wrapper check (e.g. EntityInstance holding serverInstance / clientInstance / uuid)
        Class<?> cls = candidate.getClass();
        String name = cls.getName();
        if (cls.isArray() || cls.isPrimitive() || skipClass(name)
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>
                || candidate instanceof String || candidate instanceof Number || candidate instanceof Boolean) {
            return false;
        }
        long[] offsets = wrapperRefOffsets(cls);
        for (long off : offsets) {
            Object fieldVal = UNSAFE.getObject(candidate, off);
            if (fieldVal == null) continue;
            if (fieldVal instanceof UUID u && TARGET_UUIDS.contains(u)) return true;
            if (fieldVal instanceof Entity e) {
                if (TARGET_ENTITIES.contains(e)) return true;
                UUID eid = safeUuid(e);
                if (eid != null && TARGET_UUIDS.contains(eid)) return true;
            }
        }
        return false;
    }

    private static final void scrubWrapperInPlace(Object candidate) {
        if (candidate == null || candidate instanceof UUID || candidate instanceof Entity
                || candidate instanceof Map<?, ?> || candidate instanceof Collection<?>) return;
        Class<?> cls = candidate.getClass();
        if (cls.isArray() || cls.isPrimitive() || skipClass(cls.getName())) return;
        long[] offsets = wrapperRefOffsets(cls);
        for (long off : offsets) {
            Object fieldVal = UNSAFE.getObject(candidate, off);
            if (fieldVal instanceof Entity e) {
                UUID eid = safeUuid(e);
                if (TARGET_ENTITIES.contains(e) || (eid != null && TARGET_UUIDS.contains(eid))) {
                    UNSAFE.putObject(candidate, off, null);
                }
            }
        }
    }

    private static final long[] wrapperRefOffsets(Class<?> cls) {
        return WRAPPER_REF_OFFSETS.computeIfAbsent(cls, key -> {
            List<Long> offs = new ArrayList<>(8);
            for (Class<?> c = key; c != null && c != Object.class && !skipClass(c.getName()); c = c.getSuperclass()) {
                for (Field f : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try {
                        offs.add(UNSAFE.objectFieldOffset(f));
                    } catch (Throwable ignored) {
                    }
                    if (offs.size() >= 32) break;
                }
                if (offs.size() >= 32) break;
            }
            long[] arr = new long[offs.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = offs.get(i);
            return arr;
        });
    }

    private static final boolean ensureArrayListOffsets() {
        if (!arrayListOffsetsResolved) {
            try {
                Field dataField = ArrayList.class.getDeclaredField("elementData");
                Field sizeField = ArrayList.class.getDeclaredField("size");
                arrayListDataOffset = UNSAFE.objectFieldOffset(dataField);
                arrayListSizeOffset = UNSAFE.objectFieldOffset(sizeField);
            } catch (Throwable ignored) {
                arrayListDataOffset = -1L;
                arrayListSizeOffset = -1L;
            }
            arrayListOffsetsResolved = true;
        }
        return arrayListDataOffset >= 0L && arrayListSizeOffset >= 0L;
    }

    private static final int compactArrayListInPlace(ArrayList<?> list) {
        if (!ensureArrayListOffsets()) return 0;
        Object backing = UNSAFE.getObject(list, arrayListDataOffset);
        if (!(backing instanceof Object[] data)) return 0;
        int size = UNSAFE.getInt(list, arrayListSizeOffset);
        if (size <= 0) return 0;
        int limit = Math.min(size, data.length);
        int write = 0;
        int removed = 0;
        for (int read = 0; read < limit; read++) {
            Object elem = data[read];
            if (matches(elem)) {
                scrubWrapperInPlace(elem);
                removed++;
                continue;
            }
            if (write != read) data[write] = elem;
            write++;
        }
        if (removed > 0) {
            for (int i = write; i < limit; i++) data[i] = null;
            UNSAFE.putInt(list, arrayListSizeOffset, write);
        }
        return removed;
    }

    private static final Map<Object, Object> newCanonicalMap(Map<?, ?> original, List<Map.Entry<?, ?>> entries) {
        int cap = Math.max(16, entries.size());
        if (original instanceof ConcurrentMap<?, ?>) {
            boolean hasNull = false;
            for (Map.Entry<?, ?> e : entries) {
                if (matches(e.getKey()) || matches(e.getValue())) continue;
                if (e.getKey() == null || e.getValue() == null) {
                    hasNull = true;
                    break;
                }
            }
            return hasNull ? new HashMap<>(cap) : new ConcurrentHashMap<>(cap);
        }
        if (original instanceof IdentityHashMap<?, ?>) return new IdentityHashMap<>(cap);
        if (original instanceof LinkedHashMap<?, ?>) return new LinkedHashMap<>(cap);
        return new HashMap<>(cap);
    }

    private static final Collection<Object> newCanonicalCollection(Collection<?> original, int cap) {
        int size = Math.max(16, cap);
        if (original instanceof Set<?>) {
            return original instanceof LinkedHashSet<?> ? new LinkedHashSet<>(size) : new HashSet<>(size);
        }
        if (original instanceof Queue<?>) {
            return original instanceof ConcurrentLinkedQueue<?> ? new ConcurrentLinkedQueue<>() : new ArrayDeque<>(size);
        }
        return original instanceof CopyOnWriteArrayList<?> ? new CopyOnWriteArrayList<>() : new ArrayList<>(size);
    }

    @SuppressWarnings("unchecked")
    private static final List<Int2ObjectMap.Entry<?>> snapshotIntEntries(Int2ObjectMap<?> map) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return new ArrayList<>((Collection) map.int2ObjectEntrySet());
            } catch (ConcurrentModificationException ignored) {
            }
        }
        List<Int2ObjectMap.Entry<?>> out = new ArrayList<>();
        try {
            for (Object entry : map.entrySet().toArray()) {
                if (entry instanceof Int2ObjectMap.Entry<?> ie) {
                    out.add(ie);
                } else if (entry instanceof Map.Entry<?, ?> me && me.getKey() instanceof Integer k) {
                    out.add(new AbstractInt2ObjectMap.BasicEntry<>(k, me.getValue()));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static final List<Map.Entry<?, ?>> snapshotEntries(Map<?, ?> map) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return new ArrayList<>((Collection) map.entrySet());
            } catch (ConcurrentModificationException ignored) {
            }
        }
        List<Map.Entry<?, ?>> out = new ArrayList<>();
        try {
            for (Object entry : map.entrySet().toArray()) {
                if (entry instanceof Map.Entry<?, ?> me) out.add(me);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static final List<Object> snapshotCollection(Collection<?> collection) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return new ArrayList<>(collection);
            } catch (ConcurrentModificationException ignored) {
            }
        }
        try {
            return Arrays.asList(collection.toArray());
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private static final UUID safeUuid(Entity entity) {
        try {
            UUID u = entity.getUUID();
            if (u != null) return u;
        } catch (Throwable ignored) {
        }
        try {
            return TranscenClosure.transcenIdentity(entity);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final String foreignPackagePrefix(Class<?> cls) {
        if (cls == null) return null;
        String name = cls.getName();
        int slash = name.indexOf('/');
        if (slash > 0) name = name.substring(0, slash);
        if (skipClass(name)) return null;
        int d1 = name.indexOf('.');
        if (d1 <= 0) return null;
        int d2 = name.indexOf('.', d1 + 1);
        if (d2 <= 0) return name.substring(0, d1 + 1);
        int d3 = name.indexOf('.', d2 + 1);
        return d3 > 0 ? name.substring(0, d3 + 1) : name.substring(0, d2 + 1);
    }

    private static final boolean skipClass(String name) {
        if (name == null) return true;
        return name.contains("$$Lambda")
                || name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.")
                || name.startsWith("net.minecraft.")
                || name.startsWith("net.minecraftforge.")
                || name.startsWith("cpw.mods.")
                || name.startsWith("com.mojang.")
                || name.startsWith("org.objectweb.")
                || name.startsWith("org.lwjgl.")
                || name.startsWith("org.apache.")
                || name.startsWith("org.slf4j.")
                || name.startsWith("io.netty.")
                || name.startsWith("it.unimi.dsi.")
                || name.startsWith("com.google.")
                || name.startsWith("net.minecraft.lessiertranscen.");
    }
}
