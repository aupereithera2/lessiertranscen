package net.minecraftforge.lessiertranscen;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/**
 * Startup bytecode data-flow scanner for custom health storage and getters (zero method-name heuristics, zero JNI).
 * Anchors from {@code LivingEntity.getHealth/m_21223_}, discovers backing fields/maps/data-accessors + sibling
 * backup maps + delegated/reverse-discovered getters, clamps their call sites, and writes real health directly via Unsafe.
 */
public final class HealthFieldAnalyser
{
    private static final Set<String> WATCHED_FLOAT_GETTERS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WATCHED_DOUBLE_GETTERS = ConcurrentHashMap.newKeySet();
    private static final Set<String> BACKING_FIELDS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WATCHED_PACKAGES = ConcurrentHashMap.newKeySet();
    private static final Map<Class<?>, Slot[]> CLASS_SLOTS = new TranscenWeakIdentityMap<>();
    private static final Slot[] EMPTY_SLOTS = new Slot[0];

    private static final int KIND_INSTANCE_PRIM = 0;
    private static final int KIND_STATIC_MAP = 1;
    private static final int KIND_DATA_ACCESSOR = 2;
    private static final int KIND_HOLDER_PRIM = 3;

    private record Slot(int kind, Object base, long offset, long subOffset, char prim, Class<?> ownerDecl, Class<?> valDecl)
    {}

    private HealthFieldAnalyser()
    {}

    static final void scanLoaded(Class<?>[] loaded)
    {
        if (loaded == null) return;
        Map<String, List<Class<?>>> byOwnerPrefix = new HashMap<>();
        List<Class<?>> livingClasses = new ArrayList<>();
        for (Class<?> cls : loaded)
        {
            if (cls == null || cls.isInterface() || cls.isArray() || cls.isPrimitive() || cls.isHidden()) continue;
            String name = cls.getName();
            if (isSkipped(cls)) continue;
            int dollar = name.indexOf('$');
            String top = dollar > 0 ? name.substring(0, dollar) : name;
            List<Class<?>> prefixList = byOwnerPrefix.get(top);
            if (prefixList == null)
            {
                prefixList = new ArrayList<>();
                byOwnerPrefix.put(top, prefixList);
            }
            prefixList.add(cls);
            try
            {
                if (LivingEntity.class.isAssignableFrom(cls))
                {
                    livingClasses.add(cls);
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:67", ignored); }
        }
        // Pass 1: Anchor from m_21223_ / getHealth on every foreign LivingEntity subclass
        for (Class<?> cls : livingClasses)
        {
            analyzeEntityClass(cls, byOwnerPrefix);
        }
        if (BACKING_FIELDS.isEmpty() && WATCHED_FLOAT_GETTERS.isEmpty() && WATCHED_DOUBLE_GETTERS.isEmpty()) return;
        // Pass 2: Reverse-discover any method in the same packages reading discovered backing fields / delegates
        for (Class<?> cls : loaded)
        {
            if (cls == null || cls.isInterface() || cls.isArray() || cls.isPrimitive() || cls.isHidden()) continue;
            String name = cls.getName();
            if (isSkipped(cls)) continue;
            String pkg = packageOf(name);
            if (!WATCHED_PACKAGES.contains(pkg)) continue;
            reverseScanGetters(cls);
        }
    }

    static final boolean isWatchedFloatGetter(String owner, String name, String desc)
    {
        if (WATCHED_FLOAT_GETTERS.isEmpty() || owner == null || name == null || desc == null) return false;
        return WATCHED_FLOAT_GETTERS.contains(owner + "#" + name + "#" + desc);
    }

    static final boolean isWatchedDoubleGetter(String owner, String name, String desc)
    {
        if (WATCHED_DOUBLE_GETTERS.isEmpty() || owner == null || name == null || desc == null) return false;
        return WATCHED_DOUBLE_GETTERS.contains(owner + "#" + name + "#" + desc);
    }

    static final boolean isWatchedGetter(String owner, String name, String desc)
    {
        return isWatchedFloatGetter(owner, name, desc) || isWatchedDoubleGetter(owner, name, desc);
    }

    public static final float clampFloat(Object entity, float reported)
    {
        if (!(entity instanceof LivingEntity)) return reported;
        LivingEntity living = (LivingEntity) entity;
        if (TranscenHiddenEntities.isAvatar(living)) return TranscenNative.read(living);
        if (AvatarAbsoluteDamageClass.transcenForcedZero(living)) return 0.0F;
        return EngenderHooks.clampHealth(living, AvatarAbsoluteDamageClass.transcenClampedHealth(living, reported));
    }

    public static final double clampDouble(Object entity, double reported)
    {
        if (!(entity instanceof LivingEntity)) return reported;
        LivingEntity living = (LivingEntity) entity;
        if (TranscenHiddenEntities.isAvatar(living)) return TranscenNative.read(living);
        if (AvatarAbsoluteDamageClass.transcenForcedZero(living)) return 0.0D;
        return EngenderHooks.clampHealth(living, AvatarAbsoluteDamageClass.transcenClampedHealth(living, (float) reported));
    }

    /** Directly writes discovered custom real-health backing storage for {@code victim}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static final void writeHealth(LivingEntity victim, float target)
    {
        if (victim == null || TranscenHiddenEntities.isAvatar(victim)) return;
        Class<?> cls = victim.getClass();
        if (isSkipped(cls)) return;
        Slot[] slots = CLASS_SLOTS.get(cls);
        if (slots == null)
        {
            analyzeEntityClass(cls, null);
            slots = CLASS_SLOTS.getOrDefault(cls, EMPTY_SLOTS);
        }
        if (slots.length == 0) return;
        for (Slot slot : slots)
        {
            try
            {
                switch (slot.kind)
                {
                    case KIND_INSTANCE_PRIM:
                        if (slot.ownerDecl != null && slot.ownerDecl.isInstance(victim) && slot.offset >= 12L)
                        {
                            putPrim(victim, slot.offset, slot.prim, target);
                        }
                        break;
                    case KIND_HOLDER_PRIM: {
                        if (slot.ownerDecl != null && slot.ownerDecl.isInstance(victim)
                                && slot.offset >= 12L && slot.subOffset >= 12L)
                        {
                            Object holder = boot_DirectMemory.directGetReference(victim, slot.offset);
                            if (holder != null && slot.valDecl != null && slot.valDecl.isInstance(holder))
                            {
                                putPrim(holder, slot.subOffset, slot.prim, target);
                            }
                        }
                        break;
                    }
                    case KIND_STATIC_MAP: {
                        Object obj = boot_DirectMemory.directGetReference(slot.base, slot.offset);
                        if (obj instanceof Map)
                        {
                            Map map = (Map) obj;
                            if (!map.isEmpty())
                            {
                                writeMapKey(map, victim, target);
                                writeMapKey(map, victim.getUUID(), target);
                                writeMapKey(map, Integer.valueOf(victim.getId()), target);
                            }
                        }
                        break;
                    }
                    case KIND_DATA_ACCESSOR: {
                        Object obj = boot_DirectMemory.directGetReference(slot.base, slot.offset);
                        if (obj instanceof EntityDataAccessor<?>)
                        {
                            EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) obj;
                            if (accessor != LivingEntity.DATA_HEALTH_ID)
                            {
                                net.minecraft.network.syncher.SynchedEntityData.DataItem<?> item = victim.getEntityData().itemsById.get(accessor.getId());
                                if (item != null)
                                {
                                    Object cur = item.getValue();
                                    if (cur instanceof Float) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Float.valueOf(target));
                                    else if (cur instanceof Double) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Double.valueOf(target));
                                    else if (cur instanceof Integer) ((net.minecraft.network.syncher.SynchedEntityData.DataItem) item).setValue(Integer.valueOf((int) target));
                                }
                            }
                        }
                        break;
                    }
                    default:
                        break;
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:187", ignored); }
        }
    }

    private static volatile boolean mapOffsetsInit;
    private static long weakMapTableOff = -1L;
    private static long weakEntryValOff = -1L;
    private static long weakEntryNextOff = -1L;
    private static long hashMapTableOff = -1L;
    private static long hashNodeKeyOff = -1L;
    private static long hashNodeValOff = -1L;
    private static long hashNodeNextOff = -1L;
    private static long chmTableOff = -1L;
    private static long chmNodeKeyOff = -1L;
    private static long chmNodeValOff = -1L;
    private static long chmNodeNextOff = -1L;
    private static long idMapTableOff = -1L;

    private static final long fieldOff(Class<?> owner, String name)
    {
        Field f = findField(owner, name);
        return f == null || Modifier.isStatic(f.getModifiers()) ? -1L : boot_DirectMemory.directObjectFieldOffset(f);
    }

    private static final void ensureMapOffsets()
    {
        if (mapOffsetsInit) return;
        synchronized (HealthFieldAnalyser.class)
        {
            if (mapOffsetsInit) return;
            try
            {
                weakMapTableOff = fieldOff(WeakHashMap.class, "table");
                Class<?> weakEntry = boot_AliceHotSpot.findLoadedClass(null, "java.util.WeakHashMap$Entry");
                if (weakEntry == null) weakEntry = Class.forName("java.util.WeakHashMap$Entry");
                weakEntryValOff = fieldOff(weakEntry, "value");
                weakEntryNextOff = fieldOff(weakEntry, "next");
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:224", ignored); }
            try
            {
                hashMapTableOff = fieldOff(HashMap.class, "table");
                Class<?> hashNode = boot_AliceHotSpot.findLoadedClass(null, "java.util.HashMap$Node");
                if (hashNode == null) hashNode = Class.forName("java.util.HashMap$Node");
                hashNodeKeyOff = fieldOff(hashNode, "key");
                hashNodeValOff = fieldOff(hashNode, "value");
                hashNodeNextOff = fieldOff(hashNode, "next");
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:233", ignored); }
            try
            {
                chmTableOff = fieldOff(ConcurrentHashMap.class, "table");
                Class<?> chmNode = boot_AliceHotSpot.findLoadedClass(null, "java.util.concurrent.ConcurrentHashMap$Node");
                if (chmNode == null) chmNode = Class.forName("java.util.concurrent.ConcurrentHashMap$Node");
                chmNodeKeyOff = fieldOff(chmNode, "key");
                chmNodeValOff = fieldOff(chmNode, "val");
                chmNodeNextOff = fieldOff(chmNode, "next");
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:242", ignored); }
            try
            {
                idMapTableOff = fieldOff(IdentityHashMap.class, "table");
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:247", ignored); }
            mapOffsetsInit = true;
        }
    }

    /** Direct Unsafe entry-value mutation for Maps that guard put() (e.g. ProtectedWeakHashMap). */
    private static final boolean writeMapEntryUnsafe(Map<?, ?> map, Object key, Object boxed)
    {
        ensureMapOffsets();
        if (map instanceof WeakHashMap && weakMapTableOff >= 0L && weakEntryValOff >= 0L && weakEntryNextOff >= 0L)
        {
            Object tableObj = boot_DirectMemory.directGetReference(map, weakMapTableOff);
            if (tableObj instanceof Object[])
            {
                Object[] table = (Object[]) tableObj;
                for (int i = 0; i < table.length; i++)
                {
                    for (Object entry = table[i]; entry != null; entry = boot_DirectMemory.directGetReference(entry, weakEntryNextOff))
                    {
                        if (entry instanceof java.lang.ref.Reference<?>)
                        {
                            Object k = ((java.lang.ref.Reference<?>) entry).get();
                            if (k == key || (k != null && k.equals(key)))
                            {
                                boot_DirectMemory.directPutReference(entry, weakEntryValOff, boxed);
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }
        if (map instanceof HashMap && hashMapTableOff >= 0L && hashNodeKeyOff >= 0L && hashNodeValOff >= 0L && hashNodeNextOff >= 0L)
        {
            Object tableObj = boot_DirectMemory.directGetReference(map, hashMapTableOff);
            if (tableObj instanceof Object[])
            {
                Object[] table = (Object[]) tableObj;
                for (int i = 0; i < table.length; i++)
                {
                    for (Object node = table[i]; node != null; node = boot_DirectMemory.directGetReference(node, hashNodeNextOff))
                    {
                        Object k = boot_DirectMemory.directGetReference(node, hashNodeKeyOff);
                        if (k == key || (k != null && k.equals(key)))
                        {
                            boot_DirectMemory.directPutReference(node, hashNodeValOff, boxed);
                            return true;
                        }
                    }
                }
            }
            return false;
        }
        if (map instanceof ConcurrentHashMap && chmTableOff >= 0L && chmNodeKeyOff >= 0L && chmNodeValOff >= 0L && chmNodeNextOff >= 0L)
        {
            Object tableObj = boot_DirectMemory.directGetReferenceVolatile(map, chmTableOff);
            if (tableObj instanceof Object[])
            {
                Object[] table = (Object[]) tableObj;
                for (int i = 0; i < table.length; i++)
                {
                    for (Object node = table[i]; node != null; node = boot_DirectMemory.directGetReferenceVolatile(node, chmNodeNextOff))
                    {
                        Object k = boot_DirectMemory.directGetReference(node, chmNodeKeyOff);
                        if (k == key || (k != null && k.equals(key)))
                        {
                            boot_DirectMemory.directPutReferenceVolatile(node, chmNodeValOff, boxed);
                            return true;
                        }
                    }
                }
            }
            return false;
        }
        if (map instanceof IdentityHashMap && idMapTableOff >= 0L)
        {
            Object tableObj = boot_DirectMemory.directGetReference(map, idMapTableOff);
            if (tableObj instanceof Object[])
            {
                Object[] table = (Object[]) tableObj;
                for (int i = 0; i + 1 < table.length; i += 2)
                {
                    if (table[i] == key)
                    {
                        table[i + 1] = boxed;
                        return true;
                    }
                }
            }
            return false;
        }
        return false;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final void writeMapKey(Map map, Object key, float target)
    {
        if (key == null) return;
        Object existing = map.get(key);
        if (existing == null) return;
        Object boxed;
        if (existing instanceof Float) boxed = Float.valueOf(target);
        else if (existing instanceof Double) boxed = Double.valueOf(target);
        else if (existing instanceof Integer) boxed = Integer.valueOf((int) target);
        else if (existing instanceof Long) boxed = Long.valueOf((long) target);
        else return;
        try
        {
            map.put(key, boxed);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:358", ignored); }
        Object after = map.get(key);
        if (!boxed.equals(after))
        {
            writeMapEntryUnsafe(map, key, boxed);
        }
    }

    private static final void putPrim(Object targetObj, long offset, char prim, float value)
    {
        switch (prim)
        {
            case 'F':
                boot_DirectMemory.directPutObjFloat(targetObj, offset, value);
                break;
            case 'D':
                boot_DirectMemory.directPutObjDouble(targetObj, offset, value);
                break;
            case 'I':
                boot_DirectMemory.directPutObjInt(targetObj, offset, (int) value);
                break;
            case 'J':
                boot_DirectMemory.directPutObjLong(targetObj, offset, (long) value);
                break;
            default:
                break;
        }
    }

    private static final void analyzeEntityClass(Class<?> entityCls, Map<String, List<Class<?>>> byOwnerPrefix)
    {
        if (CLASS_SLOTS.containsKey(entityCls)) return;
        List<Slot> slots = new ArrayList<>();
        Set<String> seenSlotKeys = new HashSet<>();
        for (Class<?> cur = entityCls; cur != null && cur != LivingEntity.class && !isSkipped(cur); cur = cur.getSuperclass())
        {
            ClassNode node = readClassNode(cur);
            if (node == null) continue;
            for (MethodNode methodNode : node.methods)
            {
                if ((methodNode.access & Opcodes.ACC_STATIC) == 0 && "()F".equals(methodNode.desc)
                        && ("m_21223_".equals(methodNode.name) || "getHealth".equals(methodNode.name)))
                        {
                    WATCHED_PACKAGES.add(packageOf(cur.getName()));
                    traceHealthMethod(entityCls, cur, cur.getClassLoader(), methodNode, 0, null, slots, seenSlotKeys, byOwnerPrefix);
                }
            }
        }
        CLASS_SLOTS.put(entityCls, slots.isEmpty() ? EMPTY_SLOTS : slots.toArray(new Slot[0]));
    }

    private static final void traceHealthMethod(
            Class<?> entityCls, Class<?> ownerCls, ClassLoader loader, MethodNode method, int depth,
            FieldInsnNode activeHolder, List<Slot> slots, Set<String> seenSlotKeys, Map<String, List<Class<?>>> byOwnerPrefix)
            {
        if (method == null || method.instructions == null || depth > 3) return;
        boolean isStaticMethod = (method.access & Opcodes.ACC_STATIC) != 0;
        FieldInsnNode topHolder = null;
        FieldInsnNode[] localHolders = new FieldInsnNode[32];
        for (AbstractInsnNode insn : method.instructions)
        {
            if (insn instanceof LabelNode || insn instanceof LineNumberNode || insn instanceof FrameNode)
            {
                continue;
            }
            int op = insn.getOpcode();
            if (insn instanceof VarInsnNode)
            {
                int varIdx = ((VarInsnNode) insn).var;
                if (op == Opcodes.ASTORE)
                {
                    if (varIdx >= 0 && varIdx < localHolders.length)
                    {
                        localHolders[varIdx] = topHolder;
                    }
                    topHolder = null;
                } else if (op == Opcodes.ALOAD)
                {
                    if (varIdx == 0 && !isStaticMethod)
                    {
                        topHolder = activeHolder;
                    } else if (varIdx >= 0 && varIdx < localHolders.length)
                    {
                        topHolder = localHolders[varIdx];
                    } else
                    {
                        topHolder = null;
                    }
                } else
                {
                    topHolder = null;
                }
                continue;
            }
            if (insn instanceof TypeInsnNode && op == Opcodes.CHECKCAST)
            {
                continue;
            }
            if (insn instanceof InsnNode && op == Opcodes.DUP)
            {
                continue;
            }
            if (insn instanceof FieldInsnNode)
            {
                FieldInsnNode fieldInsn = (FieldInsnNode) insn;
                if (op == Opcodes.GETFIELD && !isSkippedInternal(loader, fieldInsn.owner))
                {
                    if (isPrimNum(fieldInsn.desc))
                    {
                        FieldInsnNode holderCandidate = topHolder != null ? topHolder : activeHolder;
                        boolean addedHolder = holderCandidate != null
                                && addHolderSlot(entityCls, ownerCls, loader, holderCandidate, fieldInsn, slots, seenSlotKeys);
                        if (!addedHolder)
                        {
                            addInstancePrimSlot(entityCls, ownerCls, loader, fieldInsn, slots, seenSlotKeys);
                        }
                        BACKING_FIELDS.add(fieldInsn.owner + "#" + fieldInsn.name + "#" + fieldInsn.desc);
                        WATCHED_PACKAGES.add(packageOf(fieldInsn.owner.replace('/', '.')));
                        topHolder = null;
                    } else if (fieldInsn.desc.startsWith("L"))
                    {
                        topHolder = activeHolder == null ? fieldInsn : null;
                    } else
                    {
                        topHolder = null;
                    }
                } else if (op == Opcodes.GETSTATIC && !isSkippedInternal(loader, fieldInsn.owner))
                {
                    if (fieldInsn.desc.equals("Lnet/minecraft/network/syncher/EntityDataAccessor;"))
                    {
                        addStaticSlot(loader, fieldInsn, KIND_DATA_ACCESSOR, slots, seenSlotKeys, null);
                        BACKING_FIELDS.add(fieldInsn.owner + "#" + fieldInsn.name + "#" + fieldInsn.desc);
                    } else if (fieldInsn.desc.contains("Map;") || fieldInsn.desc.endsWith("/Map;"))
                    {
                        addStaticSlot(loader, fieldInsn, KIND_STATIC_MAP, slots, seenSlotKeys, byOwnerPrefix);
                        BACKING_FIELDS.add(fieldInsn.owner + "#" + fieldInsn.name + "#" + fieldInsn.desc);
                        WATCHED_PACKAGES.add(packageOf(fieldInsn.owner.replace('/', '.')));
                    }
                    topHolder = null;
                } else
                {
                    topHolder = null;
                }
            } else if (insn instanceof MethodInsnNode && depth < 3)
            {
                MethodInsnNode methodInsn = (MethodInsnNode) insn;
                FieldInsnNode callReceiver = topHolder;
                topHolder = null;
                if (isSkippedInternal(loader, methodInsn.owner)) continue;
                boolean staticOneArg = op == Opcodes.INVOKESTATIC && isSingleEntityArgNumericReturn(methodInsn.desc);
                boolean virtualZeroArg = (op == Opcodes.INVOKEVIRTUAL || op == Opcodes.INVOKESPECIAL)
                        && ("()F".equals(methodInsn.desc) || "()D".equals(methodInsn.desc));
                boolean zeroArgMapGetter = methodInsn.desc.startsWith("()L")
                        && (methodInsn.desc.contains("Map;") || methodInsn.desc.endsWith("/Map;"));
                if (staticOneArg || virtualZeroArg || zeroArgMapGetter)
                {
                    if (staticOneArg || virtualZeroArg)
                    {
                        String key = methodInsn.owner + "#" + methodInsn.name + "#" + methodInsn.desc;
                        if (methodInsn.desc.endsWith(")F")) WATCHED_FLOAT_GETTERS.add(key);
                        else if (methodInsn.desc.endsWith(")D")) WATCHED_DOUBLE_GETTERS.add(key);
                    }
                    WATCHED_PACKAGES.add(packageOf(methodInsn.owner.replace('/', '.')));
                    Class<?> targetCls = loadClassQuiet(methodInsn.owner.replace('/', '.'), loader);
                    if (targetCls != null)
                    {
                        ClassNode targetNode = readClassNode(targetCls);
                        if (targetNode != null)
                        {
                            FieldInsnNode nextHolder = activeHolder;
                            if (staticOneArg)
                            {
                                nextHolder = null;
                            } else if (virtualZeroArg && callReceiver != null && !targetCls.isAssignableFrom(entityCls))
                            {
                                nextHolder = callReceiver;
                            }
                            for (MethodNode targetMethod : targetNode.methods)
                            {
                                if (targetMethod.name.equals(methodInsn.name) && targetMethod.desc.equals(methodInsn.desc))
                                {
                                    traceHealthMethod(entityCls, targetCls, targetCls.getClassLoader(), targetMethod, depth + 1, nextHolder, slots, seenSlotKeys, byOwnerPrefix);
                                    break;
                                }
                            }
                        }
                    }
                }
            } else
            {
                topHolder = null;
            }
        }
    }

    private static final void reverseScanGetters(Class<?> cls)
    {
        ClassNode node = readClassNode(cls);
        if (node == null) return;
        for (MethodNode methodNode : node.methods)
        {
            if ((methodNode.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0 || methodNode.name.startsWith("<")) continue;
            boolean isStatic = (methodNode.access & Opcodes.ACC_STATIC) != 0;
            boolean eligibleFloat = isStatic ? isSingleEntityArgFloat(methodNode.desc) : "()F".equals(methodNode.desc);
            boolean eligibleDouble = isStatic ? isSingleEntityArgDouble(methodNode.desc) : "()D".equals(methodNode.desc);
            if (!eligibleFloat && !eligibleDouble) continue;
            if ("m_21223_".equals(methodNode.name) || "getHealth".equals(methodNode.name)) continue;

            boolean readsBacking = false;
            boolean divides = false;
            for (AbstractInsnNode insn : methodNode.instructions)
            {
                int op = insn.getOpcode();
                if (op == Opcodes.FDIV || op == Opcodes.DDIV)
                {
                    divides = true;
                    break;
                }
                if (insn instanceof FieldInsnNode && (op == Opcodes.GETFIELD || op == Opcodes.GETSTATIC))
                {
                    FieldInsnNode fieldInsn = (FieldInsnNode) insn;
                    if (BACKING_FIELDS.contains(fieldInsn.owner + "#" + fieldInsn.name + "#" + fieldInsn.desc))
                    {
                        readsBacking = true;
                    }
                } else if (insn instanceof MethodInsnNode)
                {
                    MethodInsnNode methodInsn = (MethodInsnNode) insn;
                    if (isWatchedGetter(methodInsn.owner, methodInsn.name, methodInsn.desc))
                    {
                        readsBacking = true;
                    }
                }
            }
            if (readsBacking && !divides)
            {
                String key = node.name + "#" + methodNode.name + "#" + methodNode.desc;
                if (eligibleFloat) WATCHED_FLOAT_GETTERS.add(key);
                else WATCHED_DOUBLE_GETTERS.add(key);
            }
        }
    }

    private static final void addInstancePrimSlot(
            Class<?> entityCls, Class<?> ownerCls, ClassLoader loader, FieldInsnNode fieldInsn, List<Slot> slots, Set<String> seen)
            {
        Class<?> fieldOwner = loadClassQuiet(fieldInsn.owner.replace('/', '.'), loader);
        if (fieldOwner == null) fieldOwner = ownerCls;
        Field field = findField(fieldOwner, fieldInsn.name);
        if (field == null || Modifier.isStatic(field.getModifiers())) return;
        Class<?> ownerDecl = field.getDeclaringClass();
        if (!ownerDecl.isAssignableFrom(entityCls)) return;
        long off = boot_DirectMemory.directObjectFieldOffset(field);
        if (off < 12L) return;
        String key = "I:" + ownerDecl.getName() + "#" + field.getName();
        if (!seen.add(key)) return;
        slots.add(new Slot(KIND_INSTANCE_PRIM, null, off, 0L, fieldInsn.desc.charAt(0), ownerDecl, null));
    }

    private static final boolean addHolderSlot(
            Class<?> entityCls, Class<?> ownerCls, ClassLoader loader,
            FieldInsnNode holderFieldInsn, FieldInsnNode valFieldInsn, List<Slot> slots, Set<String> seen)
            {
        Class<?> holderOwner = loadClassQuiet(holderFieldInsn.owner.replace('/', '.'), loader);
        if (holderOwner == null) holderOwner = ownerCls;
        Field holderField = findField(holderOwner, holderFieldInsn.name);
        Class<?> valOwner = loadClassQuiet(valFieldInsn.owner.replace('/', '.'), loader);
        Field valField = valOwner == null ? null : findField(valOwner, valFieldInsn.name);
        if (holderField == null || valField == null
                || Modifier.isStatic(holderField.getModifiers()) || Modifier.isStatic(valField.getModifiers()))
        {
            return false;
        }
        Class<?> holderOwnerDecl = holderField.getDeclaringClass();
        if (!holderOwnerDecl.isAssignableFrom(entityCls))
        {
            return false;
        }
        Class<?> holderType = holderField.getType();
        Class<?> valDecl = valField.getDeclaringClass();
        if (holderType.isPrimitive() || holderType.isArray())
        {
            return false;
        }
        boolean typeCompatible = valDecl.isAssignableFrom(holderType)
                || holderType.isAssignableFrom(valDecl)
                || (holderType.isInterface() && !Modifier.isFinal(valDecl.getModifiers()));
        if (!typeCompatible)
        {
            return false;
        }
        long holderOff = boot_DirectMemory.directObjectFieldOffset(holderField);
        long valOff = boot_DirectMemory.directObjectFieldOffset(valField);
        if (holderOff < 12L || valOff < 12L)
        {
            return false;
        }
        String key = "H:" + holderOwnerDecl.getName() + "#" + holderField.getName() + ":" + valDecl.getName() + "#" + valField.getName();
        if (seen.add(key))
        {
            slots.add(new Slot(KIND_HOLDER_PRIM, null, holderOff, valOff, valFieldInsn.desc.charAt(0), holderOwnerDecl, valDecl));
        }
        return true;
    }

    private static final void addStaticSlot(
            ClassLoader loader, FieldInsnNode fieldInsn, int kind, List<Slot> slots, Set<String> seen, Map<String, List<Class<?>>> byOwnerPrefix)
            {
        String dotted = fieldInsn.owner.replace('/', '.');
        Class<?> fieldOwner = loadClassQuiet(dotted, loader);
        if (fieldOwner == null) return;
        Field field = findField(fieldOwner, fieldInsn.name);
        if (field != null && Modifier.isStatic(field.getModifiers()))
        {
            String key = "S:" + kind + ":" + dotted + "#" + fieldInsn.name;
            if (seen.add(key))
            {
                slots.add(new Slot(kind, boot_DirectMemory.directStaticFieldBase(field), boot_DirectMemory.directStaticFieldOffset(field), 0L, 'L', null, null));
            }
        }
        // Also discover sibling backup Maps in the same owner or its inner classes (e.g. LastGoodHealth)
        if (kind == KIND_STATIC_MAP)
        {
            int dollar = dotted.indexOf('$');
            String top = dollar > 0 ? dotted.substring(0, dollar) : dotted;
            List<Class<?>> family = byOwnerPrefix != null ? byOwnerPrefix.get(top) : null;
            if (family == null)
            {
                family = new ArrayList<>();
                family.add(fieldOwner);
                try
                {
                    Collections.addAll(family, fieldOwner.getDeclaredClasses());
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:595", ignored); }
            }
            for (Class<?> sibling : family)
            {
                for (Field siblingField : boot_AliceHotSpot.getDeclaredFieldsBypass(sibling))
                {
                    if (!Modifier.isStatic(siblingField.getModifiers()) || !Map.class.isAssignableFrom(siblingField.getType())) continue;
                    String siblingKey = "S:" + kind + ":" + sibling.getName() + "#" + siblingField.getName();
                    if (seen.add(siblingKey))
                    {
                        slots.add(new Slot(KIND_STATIC_MAP, boot_DirectMemory.directStaticFieldBase(siblingField), boot_DirectMemory.directStaticFieldOffset(siblingField), 0L, 'L', null, null));
                    }
                }
            }
        }
    }

    private static final Field findField(Class<?> cls, String name)
    {
        for (Class<?> current = cls; current != null && current != Object.class; current = current.getSuperclass())
        {
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(current))
            {
                if (field.getName().equals(name)) return field;
            }
        }
        return null;
    }

    private static final ClassNode readClassNode(Class<?> cls)
    {
        String slash = cls.getName().replace('.', '/');
        byte[] raw = InterceptedWhitelist.isOwn(cls)
                ? boot_Boot2.readCleanOwnClassBytes(slash)
                : InterceptedWhitelist.readCleanWhitelistedBytes(cls, slash);
        if (raw != null && raw.length >= 16)
        {
            try
            {
                ClassNode node = new ClassNode();
                new ClassReader(raw).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                return node;
            } catch (Throwable ignored)
            {
            }
        }
        String res = "/" + slash + ".class";
        try (InputStream in = cls.getResourceAsStream(res))
        {
            if (in == null) return null;
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:634", ignored); 
            return null;
        }
    }

    private static final Class<?> loadClassQuiet(String dotted, ClassLoader loader)
    {
        try
        {
            return Class.forName(dotted, false, loader);
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthFieldAnalyser.java:645", ignored); 
            return null;
        }
    }

    private static final boolean isPrimNum(String desc)
    {
        return "F".equals(desc) || "D".equals(desc) || "I".equals(desc) || "J".equals(desc);
    }

    private static final boolean isSingleEntityArgFloat(String desc)
    {
        return desc.startsWith("(L") && desc.endsWith(";)F") && desc.indexOf(';') == desc.length() - 3;
    }

    private static final boolean isSingleEntityArgDouble(String desc)
    {
        return desc.startsWith("(L") && desc.endsWith(";)D") && desc.indexOf(';') == desc.length() - 3;
    }

    private static final boolean isSingleEntityArgNumericReturn(String desc)
    {
        return isSingleEntityArgFloat(desc) || isSingleEntityArgDouble(desc);
    }

    private static final String packageOf(String dotted)
    {
        int dot = dotted.lastIndexOf('.');
        return dot > 0 ? dotted.substring(0, dot) : "";
    }

    private static final boolean isSkipped(Class<?> cls)
    {
        return InterceptedWhitelist.isTrustedOrOwn(cls);
    }

    private static final boolean isSkippedInternal(ClassLoader loader, String internal)
    {
        return InterceptedWhitelist.isTrustedResource(loader, internal);
    }
}
