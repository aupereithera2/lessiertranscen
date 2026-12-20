package net.minecraftforge.lessiertranscen;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Restores dirty Minecraft classes back to clean Forge-patched vanilla method bodies before
 * {@code AllReturn} activates, while preserving HotSpot class schema (fields, interfaces,
 * access flags, and Mixin method declarations) and re-applying only our own {@link TranscenPatch}
 * hooks.
 *
 * <p>Primary path uses schema-preserving retransformation via {@link TranscenNative}. If JVMTI
 * retransformation is unavailable or rejected for a class, automatically falls back to pure
 * {@link ConstMethodPatcher} in-place Mixin disarming (zero JVMTI): {@code @Inject} handlers become
 * {@code RETURN}, {@code @WrapWithCondition} returns {@code true}, and {@code @Modify*} hooks
 * pass through the original value unchanged.</p>
 */
public final class VanillaClassRestorer
{
    private static final Object RESTORE_LOCK = new Object();
    private static final Set<Class<?>> RESTORED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> ACTIVE_RESTORE_TARGETS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> MERGED_IN_TRANSFORM = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> PREBUILT_REDEFINE_TARGETS = ConcurrentHashMap.newKeySet();
    private static final Map<Class<?>, byte[]> PRELOADED_CLEAN_BYTES = new ConcurrentHashMap<Class<?>, byte[]>();
    private static final Set<Class<?>> SEEN_LOADED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> INDEXED_VANILLA_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<String> INDEXED_FOREIGN_NAMES = ConcurrentHashMap.newKeySet();
    private static final Map<String, Boolean> SHARED_FOREIGN_OWNER_CACHE = new ConcurrentHashMap<String, Boolean>();
    private static volatile boolean allReturnRestoreEnabled;

    private static final class PreparedRedefine {
        final Class<?> type;
        final byte[] cleanBytes;
        final byte[] finalBytes;
        PreparedRedefine(Class<?> type, byte[] cleanBytes, byte[] finalBytes) {
            this.type = type;
            this.cleanBytes = cleanBytes;
            this.finalBytes = finalBytes;
        }
    }

    static final boolean isPrebuiltRedefine(Class<?> type) {
        return type != null && PREBUILT_REDEFINE_TARGETS.contains(type);
    }

    /** Pre-indexes Minecraft/Forge and foreign classes during startup so AllReturn skips full JVM scans. */
    private static final boolean hasConcreteInterfaceMethod(Class<?> iface) {
        if (iface == null || !iface.isInterface()) {
            return false;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(iface);
            for (int i = 0; i < methods.length; i++) {
                long mp = methods[i];
                if (mp != 0L && (boot_AliceHotSpot.getMethodAccessFlags(mp) & Opcodes.ACC_ABSTRACT) == 0) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static final void indexLoadedClasses(Class<?>[] loaded) {
        if (loaded == null || loaded.length == 0) {
            return;
        }
        for (int i = 0; i < loaded.length; i++) {
            Class<?> c = loaded[i];
            if (c == null || c.isPrimitive() || c.isArray() || c.isHidden() || !SEEN_LOADED_CLASSES.add(c)) {
                continue;
            }
            if (InterceptedWhitelist.isForeign(c)) {
                INDEXED_FOREIGN_NAMES.add(c.getName().replace('.', '/'));
                continue;
            }
            if ((c.isInterface() && !hasConcreteInterfaceMethod(c)) || ClassLoader.class.isAssignableFrom(c)
                    || InterceptedWhitelist.isTransformPipelineClass(c)) {
                continue;
            }
            if (InterceptedWhitelist.isMinecraft(c) || InterceptedWhitelist.isForge(c)) {
                INDEXED_VANILLA_CLASSES.add(c);
            }
        }
    }

    /** Core gameplay/movement/interaction/sync/command vanilla classes always verified before AllReturn. */
    private static final Set<String> CORE_VANILLA_CLASSES = Set.of(
            "net/minecraft/client/player/LocalPlayer",
            "net/minecraft/client/player/AbstractClientPlayer",
            "net/minecraft/client/player/KeyboardInput",
            "net/minecraft/client/player/Input",
            "net/minecraft/client/Minecraft",
            "net/minecraft/client/multiplayer/MultiPlayerGameMode",
            "net/minecraft/client/multiplayer/ClientPacketListener",
            "net/minecraft/client/multiplayer/ClientLevel",
            "net/minecraft/client/renderer/ItemInHandRenderer",
            "net/minecraft/client/renderer/GameRenderer",
            "net/minecraft/client/renderer/LevelRenderer",
            "net/minecraft/world/entity/Entity",
            "net/minecraft/world/entity/LivingEntity",
            "net/minecraft/world/entity/Mob",
            "net/minecraft/world/entity/player/Player",
            "net/minecraft/server/level/ServerPlayer",
            "net/minecraft/server/level/ServerPlayerGameMode",
            "net/minecraft/server/level/ServerLevel",
            "net/minecraft/server/network/ServerGamePacketListenerImpl",
            "net/minecraft/server/MinecraftServer",
            "net/minecraft/world/level/Level",
            "net/minecraft/world/level/entity/EntityLookup",
            "net/minecraft/world/level/entity/EntitySection",
            "net/minecraft/world/level/entity/EntitySectionStorage",
            "net/minecraft/world/level/entity/EntityTickList",
            "net/minecraft/world/level/entity/PersistentEntitySectionManager",
            "net/minecraft/world/level/entity/TransientEntitySectionManager",
            "net/minecraft/world/level/entity/LevelEntityGetterAdapter",
            "net/minecraft/server/level/ChunkMap",
            "net/minecraft/server/level/ChunkMap$TrackedEntity",
            "net/minecraft/server/commands/SayCommand",
            "net/minecraft/commands/arguments/selector/EntitySelector",
            "net/minecraft/commands/arguments/MessageArgument",
            "net/minecraft/util/thread/BlockableEventLoop",
            "net/minecraft/client/sounds/SoundEngine",
            "net/minecraft/client/sounds/SoundEngineExecutor",
            "com/mojang/blaze3d/platform/Window",
            "com/mojang/blaze3d/systems/RenderSystem",
            "com/mojang/blaze3d/vertex/BufferBuilder",
            "com/mojang/blaze3d/vertex/VertexConsumer"
    );

    /**
     * Vanilla classes rewritten at runtime by Forge's built-in {@code coremods/field_to_method.js}.
     * Replacing their bodies with pre-coremod JAR bytecode would revert {@code getItem()} back to raw
     * {@code GETFIELD ItemStack.f_41589_} (which is null on {@code ItemStack.EMPTY} in Forge), so these
     * classes use zero-JVMTI surgical Mixin disarming instead of full body replacement.
     */
    private static final Set<String> FORGE_COREMOD_CLASSES = Set.of(
            "net/minecraft/world/item/ItemStack",
            "net/minecraft/world/effect/MobEffectInstance",
            "net/minecraft/world/level/biome/Biome",
            "net/minecraft/world/level/levelgen/structure/Structure",
            "net/minecraft/world/level/block/LiquidBlock",
            "net/minecraft/world/item/BucketItem",
            "net/minecraft/world/level/block/StairBlock",
            "net/minecraft/world/level/block/FlowerPotBlock"
    );

    private static final String[] MIXIN_METHOD_PREFIXES = {
            "handler$",
            "redirect$",
            "modifyArg$",
            "modifyArgs$",
            "modifyVariable$",
            "modifyConstant$",
            "modifyReturnValue$",
            "modifyExpressionValue$",
            "wrapOperation$",
            "wrapWithCondition$",
            "localvar$",
            "mixin$",
            "md$",
            "lambda$handler$",
            "lambda$redirect$",
            "lambda$modify",
            "lambda$wrap"
    };

    private static final java.lang.invoke.MethodHandle CLASS_GET_CP;
    private static final java.lang.invoke.MethodHandle CP_GET_SIZE;
    private static final java.lang.invoke.MethodHandle CP_GET_TAG;
    private static final java.lang.invoke.MethodHandle CP_GET_MEMBER_REF;
    private static final Object CP_TAG_FIELDREF;
    private static final Object CP_TAG_METHODREF;
    private static final Object CP_TAG_INTERFACEMETHODREF;

    static {
        java.lang.invoke.MethodHandle getCp = null;
        java.lang.invoke.MethodHandle getSize = null;
        java.lang.invoke.MethodHandle getTag = null;
        java.lang.invoke.MethodHandle getMember = null;
        Object tagField = null;
        Object tagMethod = null;
        Object tagIface = null;
        try {
            java.lang.invoke.MethodHandles.Lookup lk = boot_AliceHotSpot.TRUSTED_LOOKUP;
            Class<?> cpCls = Class.forName("jdk.internal.reflect.ConstantPool");
            Class<?> tagCls = Class.forName("jdk.internal.reflect.ConstantPool$Tag");
            getCp = lk.findVirtual(Class.class, "getConstantPool", java.lang.invoke.MethodType.methodType(cpCls))
                    .asType(java.lang.invoke.MethodType.methodType(Object.class, Class.class));
            getSize = lk.findVirtual(cpCls, "getSize", java.lang.invoke.MethodType.methodType(int.class))
                    .asType(java.lang.invoke.MethodType.methodType(int.class, Object.class));
            getTag = lk.findVirtual(cpCls, "getTagAt", java.lang.invoke.MethodType.methodType(tagCls, int.class))
                    .asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class, int.class));
            getMember = lk.findVirtual(cpCls, "getMemberRefInfoAt", java.lang.invoke.MethodType.methodType(String[].class, int.class))
                    .asType(java.lang.invoke.MethodType.methodType(String[].class, Object.class, int.class));
            Object[] constants = tagCls.getEnumConstants();
            if (constants != null) {
                for (int i = 0; i < constants.length; i++) {
                    String en = ((Enum<?>) constants[i]).name();
                    if ("FIELDREF".equals(en)) {
                        tagField = constants[i];
                    } else if ("METHODREF".equals(en)) {
                        tagMethod = constants[i];
                    } else if ("INTERFACEMETHODREF".equals(en)) {
                        tagIface = constants[i];
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:213", ignored); 
        }
        CLASS_GET_CP = getCp;
        CP_GET_SIZE = getSize;
        CP_GET_TAG = getTag;
        CP_GET_MEMBER_REF = getMember;
        CP_TAG_FIELDREF = tagField;
        CP_TAG_METHODREF = tagMethod;
        CP_TAG_INTERFACEMETHODREF = tagIface;
    }

    private VanillaClassRestorer()
    {}

    /**
     * Stage 1 (fast pre-gate): restores only the loaded {@link #CORE_VANILLA_CLASSES} in parallel
     * without scanning all JVM classes, so vanilla singletons/render/tick classes stop calling
     * foreign wrapper hooks before {@code AllReturn} opens its gate.
     */
    static final void restoreCoreBeforeAllReturn() {
        synchronized (RESTORE_LOCK) {
            allReturnRestoreEnabled = true;
            ClassLoader baseLoader = VanillaClassRestorer.class.getClassLoader();
            List<Class<?>> coreLoaded = new ArrayList<Class<?>>(CORE_VANILLA_CLASSES.size());
            for (String internal : CORE_VANILLA_CLASSES) {
                String dotName = internal.replace('/', '.');
                Class<?> found = null;
                for (ClassLoader cl = baseLoader; cl != null && found == null; cl = cl.getParent()) {
                    found = boot_AliceHotSpot.findLoadedClass(cl, dotName);
                }
                if (found != null && (!found.isInterface() || hasConcreteInterfaceMethod(found))
                        && !found.isPrimitive() && !found.isArray()
                        && !found.isHidden() && !RESTORED_CLASSES.contains(found)) {
                    coreLoaded.add(found);
                }
            }
            if (!coreLoaded.isEmpty()) {
                restoreSnapshotInternal(coreLoaded.toArray(new Class<?>[0]), "VANILLA_RESTORE_CORE", true);
            }
        }
    }

    /**
     * Stage 2 (full sweep): restores all remaining loaded dirty Minecraft and Forge classes in parallel:
     * 1) Delta-updates the startup class index (only inspects newly loaded classes).
     * 2) Worker pool in parallel checks dirty classes, pre-reads clean bytes, validates exact live schema,
     *    and pre-builds final patched bytecode for exact-schema classes.
     * 3) Commits exact-schema classes in ONE single-STW RedefineClasses batch (binary-split on failure),
     *    then Mixin/AT-augmented classes in ONE single-STW RetransformClasses batch (binary-split on failure),
     *    falling back to zero-JVMTI ConstMethodPatcher only for isolated incompatible classes.
     */
    static final void restoreBeforeAllReturn() {
        synchronized (RESTORE_LOCK) {
            allReturnRestoreEnabled = true;
            indexLoadedClasses(TranscenNative.loadedClasses());
            if (INDEXED_VANILLA_CLASSES.isEmpty()) {
                return;
            }
            restoreSnapshotInternal(INDEXED_VANILLA_CLASSES.toArray(new Class<?>[0]), "VANILLA_RESTORE", false);
        }
    }

    private static final void restoreSnapshotInternal(
            final Class<?>[] snapshot, final String logTag, final boolean assumeDirty) {
        long started = System.nanoTime();
        final java.util.concurrent.ConcurrentLinkedQueue<PreparedRedefine> redefineQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<PreparedRedefine>();
        final java.util.concurrent.ConcurrentLinkedQueue<Class<?>> retransformQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<Class<?>>();
        final java.util.concurrent.ConcurrentLinkedQueue<Class<?>> zeroJvmtiQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<Class<?>>();
        final java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger dirtyCount = new java.util.concurrent.atomic.AtomicInteger(0);

        int cpus = Runtime.getRuntime().availableProcessors();
        int workerCount = Math.max(4, Math.min(12, Math.max(1, cpus / 2)));
        if (snapshot.length < 64) {
            workerCount = Math.min(workerCount, Math.max(1, Math.min(4, (snapshot.length + 7) / 8)));
        }
        Runnable workerTask = new Runnable() {
            @Override
            public final void run() {
                while (true) {
                    int idx = cursor.getAndIncrement();
                    if (idx >= snapshot.length) {
                        break;
                    }
                    Class<?> cls = snapshot[idx];
                    if (cls == null || RESTORED_CLASSES.contains(cls)) {
                        continue;
                    }
                    byte[][] cleanOut = new byte[1][];
                    if (!assumeDirty
                            && !isDirtyVanillaCandidate(cls, INDEXED_FOREIGN_NAMES, SHARED_FOREIGN_OWNER_CACHE, cleanOut)) {
                        continue;
                    }
                    dirtyCount.incrementAndGet();
                    String internal = cls.getName().replace('.', '/');
                    if (FORGE_COREMOD_CLASSES.contains(internal)
                            || !TranscenNative.isModifiable(cls)
                            || ConstMethodPatcher.isClassNeutered(cls)) {
                        zeroJvmtiQueue.add(cls);
                        continue;
                    }
                    byte[] cleanBytes = cleanOut[0] != null
                            ? cleanOut[0]
                            : InterceptedWhitelist.readCleanWhitelistedBytes(cls, internal);
                    if (cleanBytes == null || cleanBytes.length < 16) {
                        zeroJvmtiQueue.add(cls);
                        continue;
                    }
                    if (matchesExactLiveSchema(cls, cleanBytes)) {
                        byte[] finalBytes = null;
                        try {
                            finalBytes = TranscenPatch.transcenPrebuildVanillaBytes(
                                    cls.getClassLoader(), cls, cleanBytes);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:292", ignored); 
                            finalBytes = null;
                        }
                        if (finalBytes != null && finalBytes.length >= 16) {
                            redefineQueue.add(new PreparedRedefine(cls, cleanBytes, finalBytes));
                            continue;
                        }
                    }
                    PRELOADED_CLEAN_BYTES.put(cls, cleanBytes);
                    retransformQueue.add(cls);
                }
            }
        };

        Thread[] workers = new Thread[workerCount];
        for (int w = 0; w < workerCount; w++) {
            Thread t = new Thread(workerTask, "lt-restore-prep-" + w);
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY + 1);
            workers[w] = t;
            t.start();
        }
        for (int w = 0; w < workerCount; w++) {
            try {
                workers[w].join();
            } catch (InterruptedException interrupted) {
                Thread.interrupted();
            }
        }

        long afterPrep = System.nanoTime();
        List<PreparedRedefine> redefineList = new ArrayList<PreparedRedefine>(redefineQueue);
        List<Class<?>> retransformList = new ArrayList<Class<?>>(retransformQueue);
        List<Class<?>> zeroJvmtiList = new ArrayList<Class<?>>(zeroJvmtiQueue);
        // counters: [0]=redefined, [1]=retransformed, [2]=fallbackDisarmed, [3]=stwOps
        int[] counters = new int[4];

        if (!redefineList.isEmpty()) {
            for (int i = 0; i < redefineList.size(); i++) {
                PREBUILT_REDEFINE_TARGETS.add(redefineList.get(i).type);
            }
            try {
                redefineBinarySplit(redefineList, 0, redefineList.size(), retransformList, counters);
            } finally {
                PREBUILT_REDEFINE_TARGETS.clear();
            }
        }
        long afterRedef = System.nanoTime();

        if (!retransformList.isEmpty()) {
            retransformBinarySplit(retransformList, 0, retransformList.size(), zeroJvmtiList, counters);
        }
        long afterRetrans = System.nanoTime();

        for (int i = 0; i < zeroJvmtiList.size(); i++) {
            Class<?> cls = zeroJvmtiList.get(i);
            if (RESTORED_CLASSES.contains(cls)) {
                continue;
            }
            if (disarmMixinsZeroJvmti(cls) > 0) {
                counters[2]++;
            }
            RESTORED_CLASSES.add(cls);
        }
        PRELOADED_CLEAN_BYTES.clear();

        long prepMs = (afterPrep - started) / 1_000_000L;
        long redefMs = (afterRedef - afterPrep) / 1_000_000L;
        long retransMs = (afterRetrans - afterRedef) / 1_000_000L;
        long totalMs = (System.nanoTime() - started) / 1_000_000L;
        AvatarDefense1.logToFile(logTag,
                "indexed=" + snapshot.length + " dirty=" + dirtyCount.get()
                        + " workers=" + workerCount
                        + " redefined=" + counters[0] + " retransformed=" + counters[1]
                        + " zeroJvmtiFallback=" + counters[2] + " stwOps=" + counters[3]
                        + " prepMs=" + prepMs + " redefMs=" + redefMs
                        + " retransMs=" + retransMs + " totalMs=" + totalMs, null);
    }

    private static final void redefineBinarySplit(
            List<PreparedRedefine> list, int lo, int hi, List<Class<?>> retransformFallback, int[] counters) {
        int len = hi - lo;
        if (len <= 0) {
            return;
        }
        Class<?>[] types = new Class<?>[len];
        byte[][] bytesArr = new byte[len][];
        for (int i = 0; i < len; i++) {
            PreparedRedefine pr = list.get(lo + i);
            types[i] = pr.type;
            bytesArr[i] = pr.finalBytes;
        }
        counters[3]++;
        if (TranscenNative.redefineBatch(types, bytesArr)) {
            for (int i = 0; i < len; i++) {
                RESTORED_CLASSES.add(types[i]);
            }
            counters[0] += len;
            return;
        }
        if (len == 1) {
            PreparedRedefine failed = list.get(lo);
            PREBUILT_REDEFINE_TARGETS.remove(failed.type);
            PRELOADED_CLEAN_BYTES.put(failed.type, failed.cleanBytes);
            retransformFallback.add(failed.type);
            return;
        }
        int mid = lo + (len >>> 1);
        redefineBinarySplit(list, lo, mid, retransformFallback, counters);
        redefineBinarySplit(list, mid, hi, retransformFallback, counters);
    }

    private static final void retransformBinarySplit(
            List<Class<?>> list, int lo, int hi, List<Class<?>> zeroFallback, int[] counters) {
        int len = hi - lo;
        if (len <= 0) {
            return;
        }
        Class<?>[] batch = new Class<?>[len];
        for (int i = 0; i < len; i++) {
            Class<?> cls = list.get(lo + i);
            batch[i] = cls;
            ACTIVE_RESTORE_TARGETS.add(cls);
            MERGED_IN_TRANSFORM.remove(cls);
        }
        boolean ok = false;
        counters[3]++;
        try {
            ok = TranscenFrameRepair.transcenBatchQuiet(batch);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:422", ignored); 
            ok = false;
        } finally {
            for (int i = 0; i < len; i++) {
                ACTIVE_RESTORE_TARGETS.remove(batch[i]);
            }
        }
        if (ok) {
            for (int i = 0; i < len; i++) {
                Class<?> cls = batch[i];
                if (MERGED_IN_TRANSFORM.remove(cls)) {
                    counters[1]++;
                    RESTORED_CLASSES.add(cls);
                } else {
                    zeroFallback.add(cls);
                }
            }
            return;
        }
        if (len == 1) {
            zeroFallback.add(batch[0]);
            return;
        }
        int mid = lo + (len >>> 1);
        retransformBinarySplit(list, lo, mid, zeroFallback, counters);
        retransformBinarySplit(list, mid, hi, zeroFallback, counters);
    }

    /**
     * Strict pre-check matching HotSpot VM_RedefineClasses::compare_and_normalize_class_versions:
     * returns true only when superclass, interfaces, class modifiers, fields (name/desc/modifiers),
     * and methods (name/desc/modifiers) match identically between live memory and clean bytes.
     */
    private static final boolean matchesExactLiveSchema(Class<?> cls, byte[] cleanBytes) {
        try {
            ClassNode cleanNode = new ClassNode();
            new ClassReader(cleanBytes).accept(cleanNode, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            final int CLASS_MOD_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_INTERFACE
                    | Opcodes.ACC_ABSTRACT | Opcodes.ACC_ANNOTATION | Opcodes.ACC_ENUM;
            if ((cls.getModifiers() & CLASS_MOD_MASK) != (cleanNode.access & CLASS_MOD_MASK)) {
                return false;
            }
            Class<?> sup = cls.getSuperclass();
            String liveSuper = cls.isInterface()
                    ? "java/lang/Object"
                    : (sup == null ? null : sup.getName().replace('.', '/'));
            if (!java.util.Objects.equals(liveSuper, cleanNode.superName)) {
                return false;
            }
            Class<?>[] liveIfaces = cls.getInterfaces();
            List<String> cleanIfaces = cleanNode.interfaces;
            int cleanIfaceCount = cleanIfaces == null ? 0 : cleanIfaces.size();
            if (liveIfaces.length != cleanIfaceCount) {
                return false;
            }
            for (int i = 0; i < liveIfaces.length; i++) {
                if (!liveIfaces[i].getName().replace('.', '/').equals(cleanIfaces.get(i))) {
                    return false;
                }
            }
            java.lang.reflect.Field[] liveFields = boot_AliceHotSpot.getDeclaredFieldsBypass(cls);
            int cleanFieldCount = cleanNode.fields == null ? 0 : cleanNode.fields.size();
            if (liveFields == null || liveFields.length != cleanFieldCount) {
                return false;
            }
            final int FIELD_MOD_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED
                    | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_VOLATILE | Opcodes.ACC_TRANSIENT
                    | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_ENUM;
            Map<String, Integer> cleanFieldMap = new HashMap<String, Integer>(cleanFieldCount * 2 + 1);
            for (int i = 0; i < cleanFieldCount; i++) {
                FieldNode fn = cleanNode.fields.get(i);
                cleanFieldMap.put(fn.name + ":" + fn.desc, Integer.valueOf(fn.access & FIELD_MOD_MASK));
            }
            for (int i = 0; i < liveFields.length; i++) {
                java.lang.reflect.Field lf = liveFields[i];
                Integer exp = cleanFieldMap.get(lf.getName() + ":" + Type.getDescriptor(lf.getType()));
                if (exp == null || exp.intValue() != (lf.getModifiers() & FIELD_MOD_MASK)) {
                    return false;
                }
            }
            long[] liveMethods = boot_AliceHotSpot.listMethods(cls);
            int cleanMethodCount = cleanNode.methods == null ? 0 : cleanNode.methods.size();
            if (liveMethods == null || liveMethods.length != cleanMethodCount) {
                return false;
            }
            final int METHOD_MOD_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED
                    | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNCHRONIZED | Opcodes.ACC_BRIDGE
                    | Opcodes.ACC_VARARGS | Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_STRICT
                    | Opcodes.ACC_SYNTHETIC;
            Map<String, Integer> cleanMethodMap = new HashMap<String, Integer>(cleanMethodCount * 2 + 1);
            for (int i = 0; i < cleanMethodCount; i++) {
                MethodNode mn = cleanNode.methods.get(i);
                cleanMethodMap.put(mn.name + mn.desc, Integer.valueOf(mn.access & METHOD_MOD_MASK));
            }
            for (int i = 0; i < liveMethods.length; i++) {
                long mp = liveMethods[i];
                if (mp == 0L) {
                    return false;
                }
                String mName = boot_AliceHotSpot.getMethodName(mp);
                String mDesc = boot_AliceHotSpot.getMethodDesc(mp);
                if (mName == null || mDesc == null) {
                    return false;
                }
                Integer exp = cleanMethodMap.get(mName + mDesc);
                if (exp == null || exp.intValue() != (boot_AliceHotSpot.getMethodAccessFlags(mp) & METHOD_MOD_MASK)) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:530", ignored); 
            return false;
        }
    }

    /** True when TranscenPatch CFLH should strip foreign Mixin bodies from this Minecraft class. */
    static final boolean shouldMergeDuringTransform(ClassLoader loader, Class<?> type, String internalName)
    {
        if (internalName == null || FORGE_COREMOD_CLASSES.contains(internalName))
        {
            return false;
        }
        if (type != null && ACTIVE_RESTORE_TARGETS.contains(type))
        {
            return true;
        }
        if (!allReturnRestoreEnabled)
        {
            return false;
        }
        if (type != null) {
            return (InterceptedWhitelist.isMinecraft(type) || InterceptedWhitelist.isForge(type))
                    && (!type.isInterface() || hasConcreteInterfaceMethod(type)) && !type.isHidden()
                    && !ClassLoader.class.isAssignableFrom(type)
                    && !InterceptedWhitelist.isTransformPipelineClass(type);
        }
        return !InterceptedWhitelist.isForeignResource(loader, internalName)
                && !InterceptedWhitelist.isOwnResource(loader, internalName)
                && CORE_VANILLA_CLASSES.contains(internalName);
    }

    /**
     * Merges clean Forge-patched vanilla method bodies into {@code liveBytes} while preserving the
     * live class schema (fields, interfaces, modifiers, and extra Mixin method shells).
     * Foreign Mixin-injected methods are emptied so no foreign code survives inside the class.
     */
    static final byte[] mergeCleanVanillaBodies(ClassLoader loader, Class<?> type, byte[] liveBytes)
    {
        if (liveBytes == null || liveBytes.length < 16)
        {
            return null;
        }
        try
        {
            ClassReader liveReader = new ClassReader(liveBytes);
            String internalName = liveReader.getClassName();
            if (FORGE_COREMOD_CLASSES.contains(internalName))
            {
                return null;
            }
            byte[] cleanBytes = type != null ? PRELOADED_CLEAN_BYTES.get(type) : null;
            if (cleanBytes == null)
            {
                cleanBytes = InterceptedWhitelist.readCleanWhitelistedBytes(type, internalName);
            }
            if (cleanBytes == null || cleanBytes.length < 16)
            {
                return null;
            }

            ClassNode liveNode = new ClassNode();
            liveReader.accept(liveNode, 0);
            ClassNode cleanNode = new ClassNode();
            new ClassReader(cleanBytes).accept(cleanNode, 0);
            // HotSpot JVMTI ClassFileReconstituter omits SourceFile when can_get_source_file_name is unset;
            // restore it so Minecraft's CrashReportCategory.validateStackTrace never NPEs on getFileName().
            if (liveNode.sourceFile == null || liveNode.sourceFile.isEmpty())
            {
                if (cleanNode.sourceFile != null && !cleanNode.sourceFile.isEmpty())
                {
                    liveNode.sourceFile = cleanNode.sourceFile;
                } else
                {
                    int slash = internalName.lastIndexOf('/');
                    String simple = slash >= 0 ? internalName.substring(slash + 1) : internalName;
                    int dollar = simple.indexOf('$');
                    if (dollar > 0)
                    {
                        simple = simple.substring(0, dollar);
                    }
                    liveNode.sourceFile = simple + ".java";
                }
            }

            Map<String, MethodNode> cleanMethods = new HashMap<String, MethodNode>(cleanNode.methods.size() * 2);
            for (MethodNode cm : cleanNode.methods)
            {
                if ((cm.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
                {
                    continue;
                }
                if ("<clinit>".equals(cm.name))
                {
                    continue;
                }
                cleanMethods.put(cm.name + cm.desc, cm);
            }

            Set<String> cleanFieldKeys = new HashSet<String>(cleanNode.fields.size() * 2);
            for (FieldNode cf : cleanNode.fields)
            {
                cleanFieldKeys.add(cf.name + ":" + cf.desc);
            }
            Set<String> cleanDeclaredMethodKeys = new HashSet<String>(cleanNode.methods.size() * 2);
            for (MethodNode cm : cleanNode.methods)
            {
                cleanDeclaredMethodKeys.add(cm.name + cm.desc);
            }
            Set<String> liveFieldKeys = new HashSet<String>(liveNode.fields.size() * 2);
            for (FieldNode lf : liveNode.fields)
            {
                liveFieldKeys.add(lf.name + ":" + lf.desc);
            }
            Set<String> liveMethodKeys = new HashSet<String>(liveNode.methods.size() * 2);
            for (MethodNode lm : liveNode.methods)
            {
                liveMethodKeys.add(lm.name + lm.desc);
            }

            boolean modified = false;
            int skippedVanilla = 0;
            for (MethodNode liveMethod : liveNode.methods)
            {
                if ((liveMethod.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
                {
                    continue;
                }
                if ("<clinit>".equals(liveMethod.name))
                {
                    continue;
                }
                String key = liveMethod.name + liveMethod.desc;
                MethodNode cleanMethod = cleanMethods.get(key);
                if (cleanMethod != null)
                {
                    if (allSelfMembersPresent(cleanMethod, liveNode.name, cleanFieldKeys, cleanDeclaredMethodKeys, liveFieldKeys, liveMethodKeys))
                    {
                        copyMethodBody(cleanMethod, liveMethod);
                        modified = true;
                    } else
                    {
                        skippedVanilla++;
                    }
                }
            }
            if (skippedVanilla == 0)
            {
                for (MethodNode liveMethod : liveNode.methods)
                {
                    if ((liveMethod.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
                    {
                        continue;
                    }
                    if ("<clinit>".equals(liveMethod.name))
                    {
                        continue;
                    }
                    if (!cleanMethods.containsKey(liveMethod.name + liveMethod.desc)
                            && isMixinInjectedMethodName(liveMethod.name))
                    {
                        neuterMethodNodeBody(liveMethod);
                        modified = true;
                    }
                }
            }
            if (!modified)
            {
                return null;
            }
            // Clean vanilla methods and untouched live methods already carry exact javac/HotSpot StackMapTable
            // frames, and neutered Mixin stubs have zero branches/frames. Using COMPUTE_MAXS avoids
            // getCommonSuperClass lookups on foreign @Unique Mixin types that caused merge failures!
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            liveNode.accept(writer);
            byte[] merged = writer.toByteArray();
            if (type != null)
            {
                MERGED_IN_TRANSFORM.add(type);
            }
            return merged;
        } catch (Throwable failure)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:710", failure); 
            AvatarDefense1.transcenDetail("VANILLA_RESTORE_MERGE_SKIP",
                    "type=" + (type != null ? type.getName() : "null") + " err=" + failure);
            return null;
        }
    }

    /**
     * Zero-JVMTI fallback: disarms Mixin-injected methods directly in Metaspace {@code ConstMethod}
     * in one batch without holding raw {@code Method*} pointers across any class retransformation.
     */
    private static final int disarmMixinsZeroJvmti(Class<?> cls) {
        if (cls == null || !ConstMethodPatcher.SUPPORTED) {
            return 0;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            List<String> names = new ArrayList<String>();
            List<String> descs = new ArrayList<String>();
            List<byte[]> stubs = new ArrayList<byte[]>();
            for (int i = 0; i < methods.length; i++) {
                long methodPtr = methods[i];
                if (methodPtr == 0L) {
                    continue;
                }
                String name = boot_AliceHotSpot.getMethodName(methodPtr);
                if (!isMixinInjectedMethodName(name)) {
                    continue;
                }
                String desc = boot_AliceHotSpot.getMethodDesc(methodPtr);
                if (desc == null || desc.isEmpty()) {
                    continue;
                }
                int access = boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
                if ((access & (Modifier.ABSTRACT | Modifier.NATIVE)) != 0) {
                    continue;
                }
                byte[] stub = buildZeroJvmtiDisarmStub(name, desc, (access & Modifier.STATIC) != 0);
                if (stub != null) {
                    names.add(name);
                    descs.add(desc);
                    stubs.add(stub);
                }
            }
            if (names.isEmpty()) {
                return 0;
            }
            return ConstMethodPatcher.neuterSpecificMethodsBatch(cls, names, descs, stubs);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:759", ignored); 
            return 0;
        }
    }

    /**
     * Builds a 1-to-3 byte constant-pool-free stub for a Mixin method:
     * <ul>
     *   <li>{@code handler$*} ({@code void}) -&gt; {@code RETURN}</li>
     *   <li>{@code wrapWithCondition$*} ({@code boolean}) -&gt; {@code ICONST_1; IRETURN}</li>
     *   <li>{@code modify* / localvar$*} -&gt; pass-through of first value argument unchanged</li>
     * </ul>
     */
    private static final byte[] buildZeroJvmtiDisarmStub(String name, String desc, boolean isStatic)
    {
        if (name == null || desc == null)
        {
            return null;
        }
        Type ret = Type.getReturnType(desc);
        int sort = ret.getSort();
        if (name.startsWith("handler$") || name.startsWith("lambda$handler$"))
        {
            return sort == Type.VOID ? new byte[]{(byte) Opcodes.RETURN} : null;
        }
        if (name.startsWith("wrapWithCondition$"))
        {
            return sort == Type.BOOLEAN ? new byte[]{(byte) Opcodes.ICONST_1, (byte) Opcodes.IRETURN} : null;
        }
        if (name.startsWith("modifyArg$") || name.startsWith("modifyVariable$")
                || name.startsWith("modifyConstant$") || name.startsWith("modifyReturnValue$")
                || name.startsWith("modifyExpressionValue$") || name.startsWith("localvar$"))
        {
            if (sort == Type.VOID)
            {
                return new byte[]{(byte) Opcodes.RETURN};
            }
            Type[] args = Type.getArgumentTypes(desc);
            if (args.length >= 1 && sameJvmStackCategory(args[0].getSort(), sort))
            {
                int slot = isStatic ? 0 : 1;
                return emitLoadAndReturn(sort, slot);
            }
            return null;
        }
        if (sort == Type.VOID && (name.startsWith("mixin$") || name.startsWith("md$")))
        {
            return new byte[]{(byte) Opcodes.RETURN};
        }
        return null;
    }

    private static final boolean sameJvmStackCategory(int argSort, int retSort)
    {
        if (argSort == retSort)
        {
            return true;
        }
        boolean argInt = argSort == Type.BOOLEAN || argSort == Type.BYTE || argSort == Type.CHAR
                || argSort == Type.SHORT || argSort == Type.INT;
        boolean retInt = retSort == Type.BOOLEAN || retSort == Type.BYTE || retSort == Type.CHAR
                || retSort == Type.SHORT || retSort == Type.INT;
        return argInt && retInt;
    }

    private static final byte[] emitLoadAndReturn(int sort, int slot)
    {
        if (slot < 0 || slot > 255)
        {
            return null;
        }
        int compactBase;
        int wideLoad;
        int retOp;
        switch (sort)
        {
            case Type.BOOLEAN:
            case Type.BYTE:
            case Type.CHAR:
            case Type.SHORT:
            case Type.INT:
                compactBase = 0x1A; // ILOAD_0
                wideLoad = Opcodes.ILOAD;
                retOp = Opcodes.IRETURN;
                break;
            case Type.LONG:
                compactBase = 0x1E; // LLOAD_0
                wideLoad = Opcodes.LLOAD;
                retOp = Opcodes.LRETURN;
                break;
            case Type.FLOAT:
                compactBase = 0x22; // FLOAD_0
                wideLoad = Opcodes.FLOAD;
                retOp = Opcodes.FRETURN;
                break;
            case Type.DOUBLE:
                compactBase = 0x26; // DLOAD_0
                wideLoad = Opcodes.DLOAD;
                retOp = Opcodes.DRETURN;
                break;
            case Type.OBJECT:
            case Type.ARRAY:
                compactBase = 0x2A; // ALOAD_0
                wideLoad = Opcodes.ALOAD;
                retOp = Opcodes.ARETURN;
                break;
            default:
                return null;
        }
        if (slot <= 3)
        {
            return new byte[]{(byte) (compactBase + slot), (byte) retOp};
        }
        return new byte[]{(byte) wideLoad, (byte) slot, (byte) retOp};
    }

    private static final boolean isForeignRefOwner(
            ClassLoader loader,
            String owner,
            Set<String> loadedForeignNames,
            Map<String, Boolean> foreignOwnerCache) {
        if (owner == null || owner.isEmpty() || owner.charAt(0) == '[') {
            return false;
        }
        if (owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/") || owner.startsWith("sun/")) {
            return false;
        }
        if (loadedForeignNames != null && loadedForeignNames.contains(owner)) {
            return true;
        }
        if (foreignOwnerCache != null) {
            Boolean cached = foreignOwnerCache.get(owner);
            if (cached != null) {
                return cached.booleanValue();
            }
        }
        boolean foreign = InterceptedWhitelist.isExistingForeignResource(loader, owner);
        if (foreignOwnerCache != null) {
            foreignOwnerCache.put(owner, Boolean.valueOf(foreign));
        }
        return foreign;
    }

    private static final Set<String> collectCleanClassOwners(byte[] cleanBytes) {
        if (cleanBytes == null || cleanBytes.length < 16) {
            return null;
        }
        try {
            ClassReader cr = new ClassReader(cleanBytes);
            int itemCount = cr.getItemCount();
            char[] charBuf = new char[Math.max(128, cr.getMaxStringLength())];
            Set<String> owners = new HashSet<String>(Math.min(itemCount, 128));
            for (int i = 1; i < itemCount; i++) {
                int off = cr.getItem(i);
                if (off <= 0 || off >= cleanBytes.length) {
                    continue;
                }
                if ((cleanBytes[off - 1] & 0xFF) == 7) { // CONSTANT_Class
                    String name = cr.readUTF8(off, charBuf);
                    if (name != null && !name.isEmpty()) {
                        owners.add(name);
                    }
                }
            }
            return owners;
        } catch (Throwable ignored) {
            net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:cleanOwners", ignored);
            return null;
        }
    }

    private static final boolean hasForeignConstantPoolRef(
            Class<?> cls,
            String internal,
            Set<String> loadedForeignNames,
            Map<String, Boolean> foreignOwnerCache,
            byte[][] cleanOut) {
        if (CLASS_GET_CP == null || CP_GET_SIZE == null || CP_GET_TAG == null || CP_GET_MEMBER_REF == null) {
            return false;
        }
        try {
            Object cp = CLASS_GET_CP.invokeExact(cls);
            if (cp == null) {
                return false;
            }
            int size = (int) CP_GET_SIZE.invokeExact(cp);
            ClassLoader loader = cls.getClassLoader();
            List<String> suspectOwners = null;
            for (int idx = 1; idx < size; idx++) {
                Object tag = CP_GET_TAG.invokeExact(cp, idx);
                if (tag == CP_TAG_METHODREF || tag == CP_TAG_INTERFACEMETHODREF || tag == CP_TAG_FIELDREF) {
                    String[] info = (String[]) CP_GET_MEMBER_REF.invokeExact(cp, idx);
                    if (info != null && info.length > 0
                            && isForeignRefOwner(loader, info[0], loadedForeignNames, foreignOwnerCache)) {
                        if (suspectOwners == null) {
                            suspectOwners = new ArrayList<String>(4);
                        }
                        suspectOwners.add(info[0]);
                    }
                }
            }
            if (suspectOwners == null) {
                return false;
            }
            // Cross-check against the clean on-disk classfile constant pool so legitimate compile-time
            // vanilla/Forge/library dependencies never trigger false-positive redefinitions.
            byte[] cleanBytes = InterceptedWhitelist.readCleanWhitelistedBytes(cls, internal);
            if (cleanOut != null && cleanOut.length > 0) {
                cleanOut[0] = cleanBytes;
            }
            Set<String> cleanOwners = collectCleanClassOwners(cleanBytes);
            if (cleanOwners == null) {
                return true;
            }
            for (int i = 0; i < suspectOwners.size(); i++) {
                if (!cleanOwners.contains(suspectOwners.get(i))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:926", ignored); 
        }
        return false;
    }

    private static final boolean isDirtyVanillaCandidate(
            Class<?> cls,
            Set<String> loadedForeignNames,
            Map<String, Boolean> foreignOwnerCache,
            byte[][] cleanOut) {
        if (cls == null || (cls.isInterface() && !hasConcreteInterfaceMethod(cls))
                || cls.isArray() || cls.isPrimitive() || cls.isHidden()) {
            return false;
        }
        if (RESTORED_CLASSES.contains(cls) || ClassLoader.class.isAssignableFrom(cls)
                || InterceptedWhitelist.isTransformPipelineClass(cls)) {
            return false;
        }
        boolean isMc = InterceptedWhitelist.isMinecraft(cls);
        boolean isForge = !isMc && InterceptedWhitelist.isForge(cls);
        if (!isMc && !isForge) {
            return false;
        }
        String internal = cls.getName().replace('.', '/');
        if (isMc && CORE_VANILLA_CLASSES.contains(internal)) {
            return true;
        }
        try {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (int i = 0; i < methods.length; i++) {
                long methodPtr = methods[i];
                if (methodPtr != 0L && isMixinInjectedMethodName(boot_AliceHotSpot.getMethodName(methodPtr))) {
                    return true;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:959", ignored); 
        }
        return hasForeignConstantPoolRef(cls, internal, loadedForeignNames, foreignOwnerCache, cleanOut);
    }

    private static final boolean isMixinInjectedMethodName(String name)
    {
        if (name == null || name.isEmpty())
        {
            return false;
        }
        for (int i = 0; i < MIXIN_METHOD_PREFIXES.length; i++)
        {
            if (name.startsWith(MIXIN_METHOD_PREFIXES[i]))
            {
                return true;
            }
        }
        return false;
    }

    private static final boolean allSelfMembersPresent(
            MethodNode cleanMethod,
            String ownerName,
            Set<String> cleanFieldKeys,
            Set<String> cleanDeclaredMethodKeys,
            Set<String> liveFieldKeys,
            Set<String> liveMethodKeys)
    {
        if (cleanMethod.instructions == null)
        {
            return false;
        }
        for (AbstractInsnNode insn = cleanMethod.instructions.getFirst(); insn != null; insn = insn.getNext())
        {
            if (insn instanceof FieldInsnNode)
            {
                FieldInsnNode f = (FieldInsnNode) insn;
                String key = f.name + ":" + f.desc;
                if (ownerName.equals(f.owner) && cleanFieldKeys.contains(key) && !liveFieldKeys.contains(key))
                {
                    return false;
                }
            } else if (insn instanceof MethodInsnNode)
            {
                MethodInsnNode m = (MethodInsnNode) insn;
                String key = m.name + m.desc;
                if (ownerName.equals(m.owner) && cleanDeclaredMethodKeys.contains(key) && !liveMethodKeys.contains(key))
                {
                    return false;
                }
            } else if (insn instanceof InvokeDynamicInsnNode)
            {
                InvokeDynamicInsnNode indy = (InvokeDynamicInsnNode) insn;
                if (indy.bsmArgs != null)
                {
                    for (Object arg : indy.bsmArgs)
                    {
                        if (arg instanceof Handle)
                        {
                            Handle h = (Handle) arg;
                            String key = h.getName() + h.getDesc();
                            if (ownerName.equals(h.getOwner()) && cleanDeclaredMethodKeys.contains(key) && !liveMethodKeys.contains(key))
                            {
                                return false;
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    private static final void copyMethodBody(MethodNode source, MethodNode target)
    {
        Map<LabelNode, LabelNode> labelMap = new IdentityHashMap<LabelNode, LabelNode>();
        for (AbstractInsnNode insn = source.instructions.getFirst(); insn != null; insn = insn.getNext())
        {
            if (insn instanceof LabelNode)
            {
                labelMap.put((LabelNode) insn, new LabelNode());
            } else if (insn instanceof FrameNode)
            {
                FrameNode fn = (FrameNode) insn;
                registerFrameLabels(fn.local, labelMap);
                registerFrameLabels(fn.stack, labelMap);
            }
        }
        InsnList cloned = new InsnList();
        for (AbstractInsnNode insn = source.instructions.getFirst(); insn != null; insn = insn.getNext())
        {
            cloned.add(insn.clone(labelMap));
        }
        target.instructions = cloned;

        List<TryCatchBlockNode> clonedCatches = new ArrayList<TryCatchBlockNode>();
        if (source.tryCatchBlocks != null)
        {
            for (TryCatchBlockNode tcb : source.tryCatchBlocks)
            {
                LabelNode s = mapLabel(tcb.start, labelMap);
                LabelNode e = mapLabel(tcb.end, labelMap);
                LabelNode h = mapLabel(tcb.handler, labelMap);
                clonedCatches.add(new TryCatchBlockNode(s, e, h, tcb.type));
            }
        }
        target.tryCatchBlocks = clonedCatches;

        List<LocalVariableNode> clonedLocals = new ArrayList<LocalVariableNode>();
        if (source.localVariables != null)
        {
            for (LocalVariableNode lv : source.localVariables)
            {
                LabelNode s = labelMap.get(lv.start);
                LabelNode e = labelMap.get(lv.end);
                if (s != null && e != null)
                {
                    clonedLocals.add(new LocalVariableNode(lv.name, lv.desc, lv.signature, s, e, lv.index));
                }
            }
        }
        target.localVariables = clonedLocals;
        target.visibleLocalVariableAnnotations = null;
        target.invisibleLocalVariableAnnotations = null;
        target.maxStack = source.maxStack;
        target.maxLocals = source.maxLocals;
    }

    private static final void registerFrameLabels(List<Object> items, Map<LabelNode, LabelNode> labelMap)
    {
        if (items == null)
        {
            return;
        }
        for (Object item : items)
        {
            if (item instanceof LabelNode && !labelMap.containsKey(item))
            {
                labelMap.put((LabelNode) item, new LabelNode());
            }
        }
    }

    private static final LabelNode mapLabel(LabelNode orig, Map<LabelNode, LabelNode> labelMap)
    {
        if (orig == null)
        {
            return null;
        }
        LabelNode mapped = labelMap.get(orig);
        if (mapped == null)
        {
            mapped = new LabelNode();
            labelMap.put(orig, mapped);
        }
        return mapped;
    }

    private static final void neuterMethodNodeBody(MethodNode method)
    {
        InsnList empty = new InsnList();
        int sort = Type.getReturnType(method.desc).getSort();
        switch (sort)
        {
            case Type.VOID:
                empty.add(new InsnNode(Opcodes.RETURN));
                break;
            case Type.LONG:
                empty.add(new InsnNode(Opcodes.LCONST_0));
                empty.add(new InsnNode(Opcodes.LRETURN));
                break;
            case Type.FLOAT:
                empty.add(new InsnNode(Opcodes.FCONST_0));
                empty.add(new InsnNode(Opcodes.FRETURN));
                break;
            case Type.DOUBLE:
                empty.add(new InsnNode(Opcodes.DCONST_0));
                empty.add(new InsnNode(Opcodes.DRETURN));
                break;
            case Type.OBJECT:
            case Type.ARRAY:
                empty.add(new InsnNode(Opcodes.ACONST_NULL));
                empty.add(new InsnNode(Opcodes.ARETURN));
                break;
            default:
                empty.add(new InsnNode(Opcodes.ICONST_0));
                empty.add(new InsnNode(Opcodes.IRETURN));
                break;
        }
        method.instructions = empty;
        method.tryCatchBlocks = Collections.emptyList();
        method.localVariables = null;
        method.visibleLocalVariableAnnotations = null;
        method.invisibleLocalVariableAnnotations = null;
    }
}
