package net.minecraft.lessiertranscen.nativecore;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.entity.TranscenAvatarContract;
import net.minecraft.lessiertranscen.entity.TranscenSeverance;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import sun.misc.Unsafe;

/**
 * Startup bytecode data-flow scanner for custom health storage and getters (zero method-name heuristics, zero JNI).
 * Anchors from {@code LivingEntity.getHealth/m_21223_}, discovers backing fields/maps/data-accessors + sibling
 * backup maps + delegated/reverse-discovered getters, clamps their call sites, and writes real health directly via Unsafe.
 */
public final class TranscenCustomHealth {
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();
    private static final Set<String> WATCHED_FLOAT_GETTERS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WATCHED_DOUBLE_GETTERS = ConcurrentHashMap.newKeySet();
    private static final Set<String> BACKING_FIELDS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WATCHED_PACKAGES = ConcurrentHashMap.newKeySet();
    private static final Map<Class<?>, Slot[]> CLASS_SLOTS = new ConcurrentHashMap<>();
    private static final Slot[] EMPTY_SLOTS = new Slot[0];

    private static final int KIND_INSTANCE_PRIM = 0;
    private static final int KIND_STATIC_MAP = 1;
    private static final int KIND_DATA_ACCESSOR = 2;
    private static final int KIND_HOLDER_PRIM = 3;

    private record Slot(int kind, Object base, long offset, long subOffset, char prim) {}

    private TranscenCustomHealth() {}

    static final void scanLoaded(Class<?>[] loaded) {
        if (loaded == null) return;
        Map<String, List<Class<?>>> byOwnerPrefix = new HashMap<>();
        List<Class<?>> livingClasses = new ArrayList<>();
        for (Class<?> cls : loaded) {
            if (cls == null || cls.isInterface() || cls.isArray() || cls.isPrimitive() || cls.isHidden()) continue;
            String name = cls.getName();
            if (isSkipped(name)) continue;
            int dollar = name.indexOf('$');
            String top = dollar > 0 ? name.substring(0, dollar) : name;
            byOwnerPrefix.computeIfAbsent(top, k -> new ArrayList<>()).add(cls);
            try {
                if (LivingEntity.class.isAssignableFrom(cls)) {
                    livingClasses.add(cls);
                }
            } catch (Throwable ignored) {}
        }
        // Pass 1: Anchor from m_21223_ / getHealth on every foreign LivingEntity subclass
        for (Class<?> cls : livingClasses) {
            analyzeEntityClass(cls, byOwnerPrefix);
        }
        if (BACKING_FIELDS.isEmpty() && WATCHED_FLOAT_GETTERS.isEmpty() && WATCHED_DOUBLE_GETTERS.isEmpty()) return;
        // Pass 2: Reverse-discover any method in the same packages reading discovered backing fields / delegates
        for (Class<?> cls : loaded) {
            if (cls == null || cls.isInterface() || cls.isArray() || cls.isPrimitive() || cls.isHidden()) continue;
            String name = cls.getName();
            if (isSkipped(name)) continue;
            String pkg = packageOf(name);
            if (!WATCHED_PACKAGES.contains(pkg)) continue;
            reverseScanGetters(cls);
        }
    }

    public static final boolean isWatchedFloatGetter(String owner, String name, String desc) {
        if (WATCHED_FLOAT_GETTERS.isEmpty() || owner == null || name == null || desc == null) return false;
        return WATCHED_FLOAT_GETTERS.contains(owner + "#" + name + "#" + desc);
    }

    public static final boolean isWatchedDoubleGetter(String owner, String name, String desc) {
        if (WATCHED_DOUBLE_GETTERS.isEmpty() || owner == null || name == null || desc == null) return false;
        return WATCHED_DOUBLE_GETTERS.contains(owner + "#" + name + "#" + desc);
    }

    public static final boolean isWatchedGetter(String owner, String name, String desc) {
        return isWatchedFloatGetter(owner, name, desc) || isWatchedDoubleGetter(owner, name, desc);
    }

    public static final float clampFloat(Object entity, float reported) {
        if (!(entity instanceof LivingEntity living)) return reported;
        if (living instanceof TranscenAvatarContract) return TranscenNative.read(living);
        if (TranscenSeverance.transcenForcedZero(living)) return 0.0F;
        return EngenderHooks.clampHealth(living, TranscenSeverance.transcenClampedHealth(living, reported));
    }

    public static final double clampDouble(Object entity, double reported) {
        if (!(entity instanceof LivingEntity living)) return reported;
        if (living instanceof TranscenAvatarContract) return TranscenNative.read(living);
        if (TranscenSeverance.transcenForcedZero(living)) return 0.0D;
        return EngenderHooks.clampHealth(living, TranscenSeverance.transcenClampedHealth(living, (float) reported));
    }

    /** Directly writes discovered custom real-health backing storage for {@code victim}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final void writeHealth(LivingEntity victim, float target) {
        if (victim == null || victim instanceof TranscenAvatarContract) return;
        Class<?> cls = victim.getClass();
        if (isSkipped(cls.getName())) return;
        Slot[] slots = CLASS_SLOTS.get(cls);
        if (slots == null) {
            analyzeEntityClass(cls, null);
            slots = CLASS_SLOTS.getOrDefault(cls, EMPTY_SLOTS);
        }
        if (slots.length == 0) return;
        for (Slot slot : slots) {
            try {
                switch (slot.kind) {
                    case KIND_INSTANCE_PRIM -> putPrim(victim, slot.offset, slot.prim, target);
                    case KIND_HOLDER_PRIM -> {
                        Object holder = UNSAFE.getObject(victim, slot.offset);
                        if (holder != null) putPrim(holder, slot.subOffset, slot.prim, target);
                    }
                    case KIND_STATIC_MAP -> {
                        Object obj = UNSAFE.getObject(slot.base, slot.offset);
                        if (obj instanceof Map map && !map.isEmpty()) {
                            writeMapKey(map, victim, target);
                            writeMapKey(map, victim.getUUID(), target);
                            writeMapKey(map, Integer.valueOf(victim.getId()), target);
                        }
                    }
                    case KIND_DATA_ACCESSOR -> {
                        Object obj = UNSAFE.getObject(slot.base, slot.offset);
                        if (obj instanceof EntityDataAccessor<?> accessor && accessor != LivingEntity.DATA_HEALTH_ID) {
                            var item = victim.getEntityData().itemsById.get(accessor.getId());
                            if (item != null) {
                                Object cur = item.getValue();
                                if (cur instanceof Float) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Float.valueOf(target));
                                else if (cur instanceof Double) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Double.valueOf(target));
                                else if (cur instanceof Integer) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Integer.valueOf((int) target));
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final void writeMapKey(Map map, Object key, float target) {
        if (key == null) return;
        Object existing = map.get(key);
        if (existing == null) return;
        if (existing instanceof Float) map.put(key, Float.valueOf(target));
        else if (existing instanceof Double) map.put(key, Double.valueOf(target));
        else if (existing instanceof Integer) map.put(key, Integer.valueOf((int) target));
        else if (existing instanceof Long) map.put(key, Long.valueOf((long) target));
    }

    private static final void putPrim(Object targetObj, long offset, char prim, float value) {
        switch (prim) {
            case 'F' -> UNSAFE.putFloat(targetObj, offset, value);
            case 'D' -> UNSAFE.putDouble(targetObj, offset, value);
            case 'I' -> UNSAFE.putInt(targetObj, offset, (int) value);
            case 'J' -> UNSAFE.putLong(targetObj, offset, (long) value);
        }
    }

    private static final void analyzeEntityClass(Class<?> entityCls, Map<String, List<Class<?>>> byOwnerPrefix) {
        if (CLASS_SLOTS.containsKey(entityCls)) return;
        List<Slot> slots = new ArrayList<>();
        Set<String> seenSlotKeys = new HashSet<>();
        for (Class<?> cur = entityCls; cur != null && cur != LivingEntity.class && !isSkipped(cur.getName()); cur = cur.getSuperclass()) {
            ClassNode node = readClassNode(cur);
            if (node == null) continue;
            for (MethodNode m : node.methods) {
                if ((m.access & Opcodes.ACC_STATIC) == 0 && "()F".equals(m.desc)
                        && ("m_21223_".equals(m.name) || "getHealth".equals(m.name))) {
                    WATCHED_PACKAGES.add(packageOf(cur.getName()));
                    traceHealthMethod(cur, cur.getClassLoader(), m, 0, slots, seenSlotKeys, byOwnerPrefix);
                }
            }
        }
        CLASS_SLOTS.put(entityCls, slots.isEmpty() ? EMPTY_SLOTS : slots.toArray(Slot[]::new));
    }

    private static final void traceHealthMethod(
            Class<?> ownerCls, ClassLoader loader, MethodNode method, int depth,
            List<Slot> slots, Set<String> seenSlotKeys, Map<String, List<Class<?>>> byOwnerPrefix) {
        if (method == null || method.instructions == null || depth > 2) return;
        FieldInsnNode prevGetField = null;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode fi) {
                if (fi.getOpcode() == Opcodes.GETFIELD && !isSkippedInternal(fi.owner)) {
                    if (isPrimNum(fi.desc)) {
                        if (prevGetField != null && prevGetField.getOpcode() == Opcodes.GETFIELD
                                && prevGetField.desc.startsWith("L") && !isSkippedInternal(prevGetField.owner)) {
                            addHolderSlot(ownerCls, loader, prevGetField, fi, slots, seenSlotKeys);
                        } else {
                            addInstancePrimSlot(ownerCls, loader, fi, slots, seenSlotKeys);
                        }
                        BACKING_FIELDS.add(fi.owner + "#" + fi.name + "#" + fi.desc);
                        WATCHED_PACKAGES.add(packageOf(fi.owner.replace('/', '.')));
                    }
                    prevGetField = fi;
                } else if (fi.getOpcode() == Opcodes.GETSTATIC && !isSkippedInternal(fi.owner)) {
                    if (fi.desc.equals("Lnet/minecraft/network/syncher/EntityDataAccessor;")) {
                        addStaticSlot(loader, fi, KIND_DATA_ACCESSOR, slots, seenSlotKeys, null);
                        BACKING_FIELDS.add(fi.owner + "#" + fi.name + "#" + fi.desc);
                    } else if (fi.desc.contains("Map;") || fi.desc.endsWith("/Map;")) {
                        addStaticSlot(loader, fi, KIND_STATIC_MAP, slots, seenSlotKeys, byOwnerPrefix);
                        BACKING_FIELDS.add(fi.owner + "#" + fi.name + "#" + fi.desc);
                        WATCHED_PACKAGES.add(packageOf(fi.owner.replace('/', '.')));
                    }
                }
            } else if (insn instanceof MethodInsnNode mi && depth < 2 && !isSkippedInternal(mi.owner)) {
                boolean staticOneArg = mi.getOpcode() == Opcodes.INVOKESTATIC && isSingleEntityArgNumericReturn(mi.desc);
                boolean virtualZeroArg = (mi.getOpcode() == Opcodes.INVOKEVIRTUAL || mi.getOpcode() == Opcodes.INVOKESPECIAL)
                        && ("()F".equals(mi.desc) || "()D".equals(mi.desc));
                if (staticOneArg || virtualZeroArg) {
                    String key = mi.owner + "#" + mi.name + "#" + mi.desc;
                    if (mi.desc.endsWith(")F")) WATCHED_FLOAT_GETTERS.add(key);
                    else if (mi.desc.endsWith(")D")) WATCHED_DOUBLE_GETTERS.add(key);
                    WATCHED_PACKAGES.add(packageOf(mi.owner.replace('/', '.')));
                    Class<?> targetCls = loadClassQuiet(mi.owner.replace('/', '.'), loader);
                    if (targetCls != null) {
                        ClassNode targetNode = readClassNode(targetCls);
                        if (targetNode != null) {
                            for (MethodNode tm : targetNode.methods) {
                                if (tm.name.equals(mi.name) && tm.desc.equals(mi.desc)) {
                                    traceHealthMethod(targetCls, targetCls.getClassLoader(), tm, depth + 1, slots, seenSlotKeys, byOwnerPrefix);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static final void reverseScanGetters(Class<?> cls) {
        ClassNode node = readClassNode(cls);
        if (node == null) return;
        for (MethodNode m : node.methods) {
            if ((m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0 || m.name.startsWith("<")) continue;
            boolean isStatic = (m.access & Opcodes.ACC_STATIC) != 0;
            boolean eligibleFloat = isStatic ? isSingleEntityArgFloat(m.desc) : "()F".equals(m.desc);
            boolean eligibleDouble = isStatic ? isSingleEntityArgDouble(m.desc) : "()D".equals(m.desc);
            if (!eligibleFloat && !eligibleDouble) continue;
            if ("m_21223_".equals(m.name) || "getHealth".equals(m.name)) continue;

            boolean readsBacking = false;
            boolean divides = false;
            for (AbstractInsnNode insn : m.instructions) {
                int op = insn.getOpcode();
                if (op == Opcodes.FDIV || op == Opcodes.DDIV) {
                    divides = true;
                    break;
                }
                if (insn instanceof FieldInsnNode fi && (op == Opcodes.GETFIELD || op == Opcodes.GETSTATIC)) {
                    if (BACKING_FIELDS.contains(fi.owner + "#" + fi.name + "#" + fi.desc)) {
                        readsBacking = true;
                    }
                } else if (insn instanceof MethodInsnNode mi) {
                    if (isWatchedGetter(mi.owner, mi.name, mi.desc)) {
                        readsBacking = true;
                    }
                }
            }
            if (readsBacking && !divides) {
                String key = node.name + "#" + m.name + "#" + m.desc;
                if (eligibleFloat) WATCHED_FLOAT_GETTERS.add(key);
                else WATCHED_DOUBLE_GETTERS.add(key);
            }
        }
    }

    private static final void addInstancePrimSlot(
            Class<?> ownerCls, ClassLoader loader, FieldInsnNode fi, List<Slot> slots, Set<String> seen) {
        String key = "I:" + fi.owner + "#" + fi.name;
        if (!seen.add(key)) return;
        Class<?> fOwner = loadClassQuiet(fi.owner.replace('/', '.'), loader);
        if (fOwner == null) fOwner = ownerCls;
        Field f = findField(fOwner, fi.name);
        if (f != null && !Modifier.isStatic(f.getModifiers())) {
            slots.add(new Slot(KIND_INSTANCE_PRIM, null, UNSAFE.objectFieldOffset(f), 0L, fi.desc.charAt(0)));
        }
    }

    private static final void addHolderSlot(
            Class<?> ownerCls, ClassLoader loader, FieldInsnNode holderFi, FieldInsnNode valFi, List<Slot> slots, Set<String> seen) {
        String key = "H:" + holderFi.owner + "#" + holderFi.name + "->" + valFi.name;
        if (!seen.add(key)) return;
        Class<?> hOwner = loadClassQuiet(holderFi.owner.replace('/', '.'), loader);
        if (hOwner == null) hOwner = ownerCls;
        Field hf = findField(hOwner, holderFi.name);
        Class<?> vOwner = loadClassQuiet(valFi.owner.replace('/', '.'), loader);
        Field vf = vOwner == null ? null : findField(vOwner, valFi.name);
        if (hf != null && vf != null && !Modifier.isStatic(hf.getModifiers()) && !Modifier.isStatic(vf.getModifiers())) {
            slots.add(new Slot(KIND_HOLDER_PRIM, null, UNSAFE.objectFieldOffset(hf), UNSAFE.objectFieldOffset(vf), valFi.desc.charAt(0)));
        }
    }

    private static final void addStaticSlot(
            ClassLoader loader, FieldInsnNode fi, int kind, List<Slot> slots, Set<String> seen, Map<String, List<Class<?>>> byOwnerPrefix) {
        String dotted = fi.owner.replace('/', '.');
        Class<?> fOwner = loadClassQuiet(dotted, loader);
        if (fOwner == null) return;
        Field f = findField(fOwner, fi.name);
        if (f != null && Modifier.isStatic(f.getModifiers())) {
            String key = "S:" + kind + ":" + dotted + "#" + fi.name;
            if (seen.add(key)) {
                slots.add(new Slot(kind, UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f), 0L, 'L'));
            }
        }
        // Also discover sibling backup Maps in the same owner or its inner classes (e.g. LastGoodHealth)
        if (kind == KIND_STATIC_MAP) {
            int dollar = dotted.indexOf('$');
            String top = dollar > 0 ? dotted.substring(0, dollar) : dotted;
            List<Class<?>> family = byOwnerPrefix != null ? byOwnerPrefix.get(top) : null;
            if (family == null) {
                family = new ArrayList<>();
                family.add(fOwner);
                try {
                    Collections.addAll(family, fOwner.getDeclaredClasses());
                } catch (Throwable ignored) {}
            }
            for (Class<?> sibling : family) {
                for (Field sf : AliceHotSpot.getDeclaredFieldsBypass(sibling)) {
                    if (!Modifier.isStatic(sf.getModifiers()) || !Map.class.isAssignableFrom(sf.getType())) continue;
                    String skey = "S:" + kind + ":" + sibling.getName() + "#" + sf.getName();
                    if (seen.add(skey)) {
                        slots.add(new Slot(KIND_STATIC_MAP, UNSAFE.staticFieldBase(sf), UNSAFE.staticFieldOffset(sf), 0L, 'L'));
                    }
                }
            }
        }
    }

    private static final Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(c)) {
                if (f.getName().equals(name)) return f;
            }
        }
        return null;
    }

    private static final ClassNode readClassNode(Class<?> cls) {
        String res = "/" + cls.getName().replace('.', '/') + ".class";
        try (InputStream in = cls.getResourceAsStream(res)) {
            if (in == null) return null;
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final Class<?> loadClassQuiet(String dotted, ClassLoader loader) {
        try {
            return Class.forName(dotted, false, loader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final boolean isPrimNum(String desc) {
        return "F".equals(desc) || "D".equals(desc) || "I".equals(desc) || "J".equals(desc);
    }

    private static final boolean isSingleEntityArgFloat(String desc) {
        return desc.startsWith("(L") && desc.endsWith(";)F") && desc.indexOf(';') == desc.length() - 3;
    }

    private static final boolean isSingleEntityArgDouble(String desc) {
        return desc.startsWith("(L") && desc.endsWith(";)D") && desc.indexOf(';') == desc.length() - 3;
    }

    private static final boolean isSingleEntityArgNumericReturn(String desc) {
        return isSingleEntityArgFloat(desc) || isSingleEntityArgDouble(desc);
    }

    private static final String packageOf(String dotted) {
        int dot = dotted.lastIndexOf('.');
        return dot > 0 ? dotted.substring(0, dot) : "";
    }

    private static final boolean isSkipped(String dotted) {
        return dotted.startsWith("net.minecraft.") || dotted.startsWith("net.minecraftforge.")
                || dotted.startsWith("java.") || dotted.startsWith("javax.") || dotted.startsWith("jdk.")
                || dotted.startsWith("sun.") || dotted.startsWith("com.sun.") || dotted.startsWith("org.spongepowered.")
                || dotted.startsWith("org.objectweb.") || dotted.startsWith("cpw.") || dotted.startsWith("io.netty.")
                || dotted.startsWith("com.mojang.") || dotted.startsWith("it.unimi.");
    }

    private static final boolean isSkippedInternal(String internal) {
        return internal.startsWith("net/minecraft/") || internal.startsWith("net/minecraftforge/")
                || internal.startsWith("java/") || internal.startsWith("javax/") || internal.startsWith("jdk/")
                || internal.startsWith("sun/") || internal.startsWith("com/sun/") || internal.startsWith("com/mojang/");
    }
}
