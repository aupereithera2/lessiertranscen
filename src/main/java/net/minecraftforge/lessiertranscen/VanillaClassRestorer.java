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
    private static final Map<Class<?>, byte[]> PRELOADED_CLEAN_BYTES = new TranscenWeakIdentityMap<Class<?>, byte[]>();
    private static final Set<Class<?>> SEEN_LOADED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> INDEXED_VANILLA_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<String> INDEXED_FOREIGN_NAMES = ConcurrentHashMap.newKeySet();
    private static final Map<String, Boolean> SHARED_FOREIGN_OWNER_CACHE = new ConcurrentHashMap<String, Boolean>();
    private static volatile boolean allReturnRestoreEnabled;
    private static volatile List<String> targetedStripPrefixes;
    private static final Map<Class<?>, byte[]> CAPTURED_STRIPPED_BYTES = new TranscenWeakIdentityMap<Class<?>, byte[]>();
    private static final Map<Class<?>, Set<String>> STRIPPED_CLASS_PREFIXES = new TranscenWeakIdentityMap<Class<?>, Set<String>>();

    static final boolean isTargetedStripActive(Class<?> type) {
        return targetedStripPrefixes != null && type != null && ACTIVE_RESTORE_TARGETS.contains(type);
    }

    static final void captureStrippedOutput(Class<?> type, byte[] finalBytes) {
        if (type != null && finalBytes != null && finalBytes.length >= 16
                && isTargetedStripActive(type) && MERGED_IN_TRANSFORM.contains(type)) {
            CAPTURED_STRIPPED_BYTES.put(type, finalBytes);
        }
    }

    private static final Map<String, Integer> STRIPPED_GLOBAL_PREFIX_COUNTS = new ConcurrentHashMap<String, Integer>();

    private static final boolean isAlreadyStrippedForAll(Class<?> cls, List<String> prefixes) {
        Set<String> done = STRIPPED_CLASS_PREFIXES.get(cls);
        if (done == null || done.isEmpty()) return false;
        for (int i = 0; i < prefixes.size(); i++) {
            String req = prefixes.get(i);
            if (done.contains(req)) continue;
            boolean covered = false;
            for (String d : done) {
                if (req.startsWith(d)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) return false;
        }
        return true;
    }

    private static final boolean isAllGloballyStrippedAtLoadedCount(List<String> prefixes, int loadedCount) {
        if (STRIPPED_GLOBAL_PREFIX_COUNTS.isEmpty()) return false;
        for (int i = 0; i < prefixes.size(); i++) {
            String req = prefixes.get(i);
            boolean covered = false;
            for (Map.Entry<String, Integer> e : STRIPPED_GLOBAL_PREFIX_COUNTS.entrySet()) {
                if (req.startsWith(e.getKey()) && e.getValue().intValue() >= loadedCount) {
                    covered = true;
                    break;
                }
            }
            if (!covered) return false;
        }
        return true;
    }

    private static final void markStrippedForPrefixes(Class<?> cls, List<String> prefixes) {
        Set<String> done = STRIPPED_CLASS_PREFIXES.computeIfAbsent(cls, k -> ConcurrentHashMap.newKeySet());
        done.addAll(prefixes);
    }

    static final class PreparedPrefixStrip {
        final List<String> prefixes;
        final List<String> effectivePrefixes;
        final List<Class<?>> dirty;
        final List<Class<?>> injectedBridges;
        final int loadedCount;

        PreparedPrefixStrip(List<String> prefixes, List<String> effectivePrefixes,
                List<Class<?>> dirty, List<Class<?>> injectedBridges, int loadedCount) {
            this.prefixes = prefixes;
            this.effectivePrefixes = effectivePrefixes;
            this.dirty = dirty;
            this.injectedBridges = injectedBridges;
            this.loadedCount = loadedCount;
        }
    }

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
            if (InterceptedWhitelist.isMinecraft(c) || InterceptedWhitelist.isForge(c)
                    || InterceptedWhitelist.isRestorableLibrary(c)
                    || InterceptedWhitelist.isRestorableJdkClass(c)) {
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
            "net/minecraft/client/particle/ParticleEngine",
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
            "net/minecraft/util/ClassInstanceMultiMap",
            "net/minecraft/util/SortedArraySet",
            "net/minecraft/network/syncher/SynchedEntityData",
            "net/minecraft/server/level/ChunkMap",
            "net/minecraft/server/level/ChunkMap$TrackedEntity",
            "net/minecraft/server/commands/SayCommand",
            "net/minecraft/commands/arguments/selector/EntitySelector",
            "net/minecraft/commands/arguments/MessageArgument",
            "net/minecraft/util/thread/BlockableEventLoop",
            "net/minecraft/client/sounds/SoundEngine",
            "net/minecraft/client/sounds/SoundEngineExecutor",
            "com/mojang/blaze3d/platform/Window",
            "com/mojang/blaze3d/pipeline/RenderTarget",
            "com/mojang/blaze3d/systems/RenderSystem",
            "com/mojang/blaze3d/vertex/BufferBuilder",
            "com/mojang/blaze3d/vertex/VertexConsumer",
            "net/minecraft/world/level/block/state/StateHolder",
            "net/minecraftforge/eventbus/EventBus",
            "net/minecraft/client/gui/screens/Screen",
            "net/minecraft/client/gui/Gui",
            "net/minecraft/client/gui/GuiGraphics",
            "net/minecraft/client/MouseHandler",
            "net/minecraft/client/KeyboardHandler",
            "net/minecraft/client/KeyMapping",
            "com/mojang/blaze3d/platform/InputConstants",
            "net/minecraftforge/client/settings/KeyConflictContext$2",
            "net/minecraftforge/client/ForgeHooksClient",
            "net/minecraftforge/client/gui/overlay/ForgeGui",
            "net/minecraft/client/gui/screens/inventory/CreativeModeInventoryScreen",
            "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen"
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
    private static final java.lang.invoke.MethodHandle CP_GET_UTF8;
    private static final Object CP_TAG_FIELDREF;
    private static final Object CP_TAG_METHODREF;
    private static final Object CP_TAG_INTERFACEMETHODREF;
    private static final Object CP_TAG_UTF8;

    static {
        java.lang.invoke.MethodHandle getCp = null;
        java.lang.invoke.MethodHandle getSize = null;
        java.lang.invoke.MethodHandle getTag = null;
        java.lang.invoke.MethodHandle getMember = null;
        java.lang.invoke.MethodHandle getUtf8 = null;
        Object tagField = null;
        Object tagMethod = null;
        Object tagIface = null;
        Object tagUtf8 = null;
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
            getUtf8 = lk.findVirtual(cpCls, "getUTF8At", java.lang.invoke.MethodType.methodType(String.class, int.class))
                    .asType(java.lang.invoke.MethodType.methodType(String.class, Object.class, int.class));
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
                    } else if ("UTF8".equals(en)) {
                        tagUtf8 = constants[i];
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:213", ignored); 
        }
        CLASS_GET_CP = getCp;
        CP_GET_SIZE = getSize;
        CP_GET_TAG = getTag;
        CP_GET_MEMBER_REF = getMember;
        CP_GET_UTF8 = getUtf8;
        CP_TAG_FIELDREF = tagField;
        CP_TAG_METHODREF = tagMethod;
        CP_TAG_INTERFACEMETHODREF = tagIface;
        CP_TAG_UTF8 = tagUtf8;
    }

    private VanillaClassRestorer()
    {}

    /**
     * Stage 1 (fast pre-gate): restores only the loaded {@link #CORE_VANILLA_CLASSES} in parallel
     * without scanning all JVM classes, so vanilla singletons/render/tick classes stop calling
     * foreign wrapper hooks before {@code AllReturn} opens its gate.
     */
    /**
     * Targeted pre-neuter hook strip for reinforced execution: finds loaded Minecraft/Forge classes
     * whose live constant pool references any of {@code rawPrefixes}, and surgically restores ONLY
     * the individual methods referencing those victim prefixes (leaving every other method and every
     * other mod's Mixin/ASM hooks 100% untouched).
     */
    /**
     * Off-thread read-only pre-scan for reinforced execution: finds loaded Minecraft/Forge classes
     * referencing {@code rawPrefixes} and pre-warms clean bytecode caches with ZERO STW.
     */
    static final PreparedPrefixStrip prepareVanillaReferencingPrefixes(java.util.Collection<String> rawPrefixes) {
        if (rawPrefixes == null || rawPrefixes.isEmpty()
                || CLASS_GET_CP == null || CP_GET_SIZE == null || CP_GET_TAG == null || CP_GET_MEMBER_REF == null) {
            return null;
        }
        List<String> prefixes = new ArrayList<String>(rawPrefixes.size());
        for (String p : rawPrefixes) {
            if (p == null || p.isEmpty()) continue;
            String norm = p.replace('.', '/');
            if (!norm.endsWith("/")) norm = norm + "/";
            if (!prefixes.contains(norm)) prefixes.add(norm);
        }
        if (prefixes.isEmpty()) {
            return null;
        }
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null || loaded.length == 0) {
            return null;
        }
        if (isAllGloballyStrippedAtLoadedCount(prefixes, loaded.length)) {
            return new PreparedPrefixStrip(prefixes, prefixes, Collections.emptyList(), Collections.emptyList(), loaded.length);
        }
        List<String> dotPrefixes = new ArrayList<String>(prefixes.size());
        for (int i = 0; i < prefixes.size(); i++) {
            dotPrefixes.add(prefixes.get(i).replace('/', '.'));
        }
        List<Class<?>> dirty = new ArrayList<Class<?>>();
        List<Class<?>> injectedBridges = new ArrayList<Class<?>>();
        List<String> bridgeInternalNames = new ArrayList<String>();
        Set<Class<?>> dirtySeen = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        for (int i = 0; i < loaded.length; i++) {
            Class<?> cls = loaded[i];
            if (cls == null || cls.isPrimitive() || cls.isArray() || cls.isHidden()
                    || (cls.isInterface() && !hasConcreteInterfaceMethod(cls))
                    || ClassLoader.class.isAssignableFrom(cls)
                    || InterceptedWhitelist.isTransformPipelineClass(cls)) {
                continue;
            }
            String clsName = cls.getName();
            boolean restorable = InterceptedWhitelist.isMinecraft(cls)
                    || InterceptedWhitelist.isForge(cls)
                    || (clsName != null && clsName.startsWith("net.minecraftforge.eventbus."));
            if (!restorable || clsName == null || clsName.contains("$$Lambda") || clsName.contains("$Proxy")) {
                continue;
            }
            String internal = clsName.replace('.', '/');
            if (FORGE_COREMOD_CLASSES.contains(internal)
                    || internal.startsWith("org/spongepowered/")) {
                continue;
            }
            boolean directCpHit = referencesAnyPrefix(cls, prefixes);
            if (directCpHit) {
                byte[] cleanProbe = InterceptedWhitelist.readCleanWhitelistedBytes(cls, internal);
                if (cleanProbe == null || cleanProbe.length < 16) {
                    injectedBridges.add(cls);
                    if (!bridgeInternalNames.contains(internal)) {
                        bridgeInternalNames.add(internal);
                    }
                } else if (!isAlreadyStrippedForAll(cls, prefixes) && dirtySeen.add(cls)) {
                    dirty.add(cls);
                }
            } else if (!InterceptedWhitelist.isOwn(cls)
                    && isVictimInjectedBridgeByStaticsOrUtf8(cls, internal, prefixes, dotPrefixes)) {
                injectedBridges.add(cls);
                if (!bridgeInternalNames.contains(internal)) {
                    bridgeInternalNames.add(internal);
                }
            }
        }
        List<String> effectivePrefixes = new ArrayList<String>(prefixes);
        if (!bridgeInternalNames.isEmpty()) {
            effectivePrefixes.addAll(bridgeInternalNames);
            for (int i = 0; i < loaded.length; i++) {
                Class<?> cls = loaded[i];
                if (cls == null || cls.isPrimitive() || cls.isArray() || cls.isHidden()
                        || (cls.isInterface() && !hasConcreteInterfaceMethod(cls))
                        || ClassLoader.class.isAssignableFrom(cls)
                        || InterceptedWhitelist.isTransformPipelineClass(cls)) {
                    continue;
                }
                String clsName = cls.getName();
                if (!InterceptedWhitelist.isMinecraft(cls)
                        && !InterceptedWhitelist.isForge(cls)
                        && (clsName == null || !clsName.startsWith("net.minecraftforge.eventbus."))) {
                    continue;
                }
                String internal = clsName.replace('.', '/');
                if (FORGE_COREMOD_CLASSES.contains(internal)
                        || internal.startsWith("org/spongepowered/")
                        || bridgeInternalNames.contains(internal)) {
                    continue;
                }
                if (!isAlreadyStrippedForAll(cls, effectivePrefixes)
                        && referencesAnyPrefix(cls, bridgeInternalNames)
                        && dirtySeen.add(cls)) {
                    dirty.add(cls);
                }
            }
        }
        return new PreparedPrefixStrip(prefixes, effectivePrefixes, dirty, injectedBridges, loaded.length);
    }

    static final int restoreVanillaReferencingPrefixes(java.util.Collection<String> rawPrefixes) {
        return commitPreparedPrefixStrip(prepareVanillaReferencingPrefixes(rawPrefixes));
    }

    static final int commitPreparedPrefixStrip(PreparedPrefixStrip prepared) {
        if (prepared == null) {
            return 0;
        }
        synchronized (RESTORE_LOCK) {
            List<String> prefixes = prepared.prefixes;
            List<String> effectivePrefixes = prepared.effectivePrefixes;
            List<Class<?>> dirty = new ArrayList<Class<?>>(prepared.dirty.size());
            for (int i = 0; i < prepared.dirty.size(); i++) {
                Class<?> c = prepared.dirty.get(i);
                if (!isAlreadyStrippedForAll(c, effectivePrefixes)) {
                    dirty.add(c);
                }
            }
            List<Class<?>> injectedBridges = prepared.injectedBridges;
            if (dirty.isEmpty() && injectedBridges.isEmpty()) {
                for (int i = 0; i < prefixes.size(); i++) {
                    STRIPPED_GLOBAL_PREFIX_COUNTS.merge(prefixes.get(i), Integer.valueOf(prepared.loadedCount), Math::max);
                }
                return 0;
            }
            long started = System.nanoTime();
            int[] counters = new int[4];
            List<Class<?>> zeroFallback = new ArrayList<Class<?>>();
            CAPTURED_STRIPPED_BYTES.clear();
            boolean prevEnabled = allReturnRestoreEnabled;
            List<String> prevPrefixes = targetedStripPrefixes;
            targetedStripPrefixes = effectivePrefixes;
            allReturnRestoreEnabled = true;
            int persisted = 0;
            try {
                if (!dirty.isEmpty()) {
                    retransformBinarySplit(dirty, 0, dirty.size(), zeroFallback, counters);
                }
                if (!CAPTURED_STRIPPED_BYTES.isEmpty()) {
                    List<Map.Entry<Class<?>, byte[]>> entries = new ArrayList<Map.Entry<Class<?>, byte[]>>(CAPTURED_STRIPPED_BYTES.entrySet());
                    Class<?>[] types = new Class<?>[entries.size()];
                    byte[][] bytesArr = new byte[entries.size()][];
                    for (int i = 0; i < entries.size(); i++) {
                        types[i] = entries.get(i).getKey();
                        bytesArr[i] = entries.get(i).getValue();
                        PREBUILT_REDEFINE_TARGETS.add(types[i]);
                    }
                    try {
                        persisted = persistStrippedBinarySplit(types, bytesArr, 0, types.length);
                    } finally {
                        for (int i = 0; i < types.length; i++) {
                            PREBUILT_REDEFINE_TARGETS.remove(types[i]);
                            markStrippedForPrefixes(types[i], effectivePrefixes);
                        }
                    }
                }
                for (int i = 0; i < zeroFallback.size(); i++) {
                    markStrippedForPrefixes(zeroFallback.get(i), effectivePrefixes);
                }
            } finally {
                CAPTURED_STRIPPED_BYTES.clear();
                targetedStripPrefixes = prevPrefixes;
                allReturnRestoreEnabled = prevEnabled;
            }
            int neuteredBridges = 0;
            if (!injectedBridges.isEmpty()) {
                Set<Class<?>> bridgeDeopt = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
                List<ConstMethodPatcher.DeferredBytecodeBatch> bridgeDeferred =
                        new ArrayList<ConstMethodPatcher.DeferredBytecodeBatch>();
                for (int i = 0; i < injectedBridges.size(); i++) {
                    Class<?> b = injectedBridges.get(i);
                    try {
                        if (ConstMethodPatcher.neuterEntityClassPermanentDeferred(b, true, bridgeDeopt, bridgeDeferred) > 0) {
                            neuteredBridges++;
                            bridgeDeopt.add(b);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!bridgeDeopt.isEmpty()) {
                    ConstMethodPatcher.flushReinforcedDeoptAndRestamp(bridgeDeopt);
                    ConstMethodPatcher.commitDeferredBytecodes(bridgeDeferred, true);
                }
            }
            for (int i = 0; i < prefixes.size(); i++) {
                STRIPPED_GLOBAL_PREFIX_COUNTS.merge(prefixes.get(i), Integer.valueOf(prepared.loadedCount), Math::max);
            }
            StringBuilder fbNames = new StringBuilder();
            int fbLim = Math.min(zeroFallback.size(), 12);
            for (int i = 0; i < fbLim; i++) {
                if (i > 0) fbNames.append(',');
                fbNames.append(zeroFallback.get(i).getName());
            }
            AvatarDefense1.logToFile("REINFORCED_VANILLA_STRIP",
                    "matched=" + dirty.size()
                            + " bridges=" + injectedBridges.size() + "/" + neuteredBridges
                            + " stripped=" + counters[1]
                            + " persisted=" + persisted
                            + " fallback=" + zeroFallback.size()
                            + (fbLim > 0 ? " fb=[" + fbNames + "]" : "")
                            + " stwOps=" + counters[3]
                            + " totalMs=" + ((System.nanoTime() - started) / 1_000_000L), null);
            return counters[1] + neuteredBridges;
        }
    }

    private static final int persistStrippedBinarySplit(Class<?>[] allTypes, byte[][] allBytes, int lo, int hi) {
        int len = hi - lo;
        if (len <= 0) return 0;
        Class<?>[] types = (lo == 0 && len == allTypes.length) ? allTypes : java.util.Arrays.copyOfRange(allTypes, lo, hi);
        byte[][] bytes = (lo == 0 && len == allBytes.length) ? allBytes : java.util.Arrays.copyOfRange(allBytes, lo, hi);
        if (TranscenNative.redefineBatchSuppressed(types, bytes)) {
            return len;
        }
        if (len == 1) {
            return 0;
        }
        int mid = lo + (len >>> 1);
        return persistStrippedBinarySplit(allTypes, allBytes, lo, mid)
                + persistStrippedBinarySplit(allTypes, allBytes, mid, hi);
    }

    private static final boolean methodReferencesAnyPrefix(MethodNode method, List<String> prefixes) {
        if (method == null || method.instructions == null || prefixes == null || prefixes.isEmpty()) {
            return false;
        }
        if (containsAnyPrefix(method.desc, prefixes)) {
            return true;
        }
        if (method.tryCatchBlocks != null) {
            for (int ti = 0; ti < method.tryCatchBlocks.size(); ti++) {
                org.objectweb.asm.tree.TryCatchBlockNode tcb = method.tryCatchBlocks.get(ti);
                if (tcb != null && startsWithAnyPrefix(tcb.type, prefixes)) {
                    return true;
                }
            }
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode mi = (MethodInsnNode) insn;
                if (startsWithAnyPrefix(mi.owner, prefixes) || containsAnyPrefix(mi.desc, prefixes)) {
                    return true;
                }
            } else if (insn instanceof FieldInsnNode) {
                FieldInsnNode fi = (FieldInsnNode) insn;
                if (startsWithAnyPrefix(fi.owner, prefixes) || containsAnyPrefix(fi.desc, prefixes)) {
                    return true;
                }
            } else if (insn instanceof org.objectweb.asm.tree.TypeInsnNode) {
                String d = ((org.objectweb.asm.tree.TypeInsnNode) insn).desc;
                if (startsWithAnyPrefix(d, prefixes) || containsAnyPrefix(d, prefixes)) {
                    return true;
                }
            } else if (insn instanceof org.objectweb.asm.tree.LdcInsnNode) {
                Object cst = ((org.objectweb.asm.tree.LdcInsnNode) insn).cst;
                if (cst instanceof Type && containsAnyPrefix(((Type) cst).getDescriptor(), prefixes)) {
                    return true;
                }
            } else if (insn instanceof InvokeDynamicInsnNode) {
                InvokeDynamicInsnNode indy = (InvokeDynamicInsnNode) insn;
                if (containsAnyPrefix(indy.desc, prefixes)) {
                    return true;
                }
                if (indy.bsm != null && startsWithAnyPrefix(indy.bsm.getOwner(), prefixes)) {
                    return true;
                }
                if (indy.bsmArgs != null) {
                    for (int a = 0; a < indy.bsmArgs.length; a++) {
                        Object arg = indy.bsmArgs[a];
                        if (arg instanceof Handle && startsWithAnyPrefix(((Handle) arg).getOwner(), prefixes)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static final boolean containsAnyPrefix(String text, List<String> prefixes) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < prefixes.size(); i++) {
            if (text.contains(prefixes.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static final boolean startsWithAnyPrefix(String owner, List<String> prefixes) {
        if (owner == null || owner.isEmpty()) return false;
        for (int i = 0; i < prefixes.size(); i++) {
            if (owner.startsWith(prefixes.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static final boolean isVictimInjectedBridgeByStaticsOrUtf8(
            Class<?> cls, String internal, List<String> internalPrefixes, List<String> dotPrefixes) {
        try {
            // Fast check: real vanilla/Forge classes have clean bytes on disk; injected bridges do not.
            byte[] clean = InterceptedWhitelist.readCleanWhitelistedBytes(cls, internal);
            if (clean != null && clean.length >= 16) {
                return false;
            }
            // Check CP UTF8 entries for any victim package reference (covers MethodHandle/Class.forName/etc.).
            if (CP_GET_UTF8 != null && CP_TAG_UTF8 != null) {
                Object cp = CLASS_GET_CP.invokeExact(cls);
                if (cp != null) {
                    int size = (int) CP_GET_SIZE.invokeExact(cp);
                    for (int idx = 1; idx < size; idx++) {
                        if (CP_GET_TAG.invokeExact(cp, idx) != CP_TAG_UTF8) continue;
                        String s = (String) CP_GET_UTF8.invokeExact(cp, idx);
                        if (s == null || s.length() < 8) continue;
                        for (int p = 0; p < internalPrefixes.size(); p++) {
                            if (s.contains(internalPrefixes.get(p)) || s.contains(dotPrefixes.get(p))) {
                                return true;
                            }
                        }
                    }
                }
            }
            // Check static reference fields (1-2 hops, including MethodHandle/MemberName/bound targets).
            java.lang.reflect.Field[] fields = boot_AliceHotSpot.getDeclaredFieldsBypass(cls);
            if (fields != null) {
                for (int i = 0; i < fields.length; i++) {
                    java.lang.reflect.Field f = fields[i];
                    if (f == null || !java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            || f.getType().isPrimitive()) {
                        continue;
                    }
                    Object base = boot_DirectMemory.directStaticFieldBase(f);
                    long off = boot_DirectMemory.directStaticFieldOffset(f);
                    if (base == null || off < 0L) continue;
                    Object val = boot_DirectMemory.directGetReference(base, off);
                    if (objectPointsToVictimPrefix(val, dotPrefixes, 0)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static final boolean objectPointsToVictimPrefix(Object obj, List<String> dotPrefixes, int depth) {
        if (obj == null || depth > 3) return false;
        if (obj instanceof Class<?>) {
            String cn = ((Class<?>) obj).getName();
            return cn != null && startsWithAnyPrefix(cn, dotPrefixes);
        }
        String cn = obj.getClass().getName();
        if (cn != null && startsWithAnyPrefix(cn, dotPrefixes)) {
            return true;
        }
        if (depth >= 3) return false;
        // Inspect MethodHandle / MemberName / wrapper fields to catch indirect MethodHandle dispatchers.
        if (obj instanceof java.lang.invoke.MethodHandle
                || (cn != null && (cn.startsWith("java.lang.invoke.") || cn.startsWith("net.minecraftforge.eventbus.")))) {
            try {
                for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    java.lang.reflect.Field[] fs = boot_AliceHotSpot.getDeclaredFieldsBypass(c);
                    if (fs == null) continue;
                    for (int i = 0; i < fs.length; i++) {
                        java.lang.reflect.Field f = fs[i];
                        if (f == null || java.lang.reflect.Modifier.isStatic(f.getModifiers())
                                || f.getType().isPrimitive()) {
                            continue;
                        }
                        long off = boot_DirectMemory.directObjectFieldOffset(f);
                        if (off < 12L) continue;
                        Object fv = boot_DirectMemory.directGetReference(obj, off);
                        if (fv != null && fv != obj && objectPointsToVictimPrefix(fv, dotPrefixes, depth + 1)) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static final boolean referencesAnyPrefix(Class<?> cls, List<String> internalPrefixes) {
        try {
            Object cp = CLASS_GET_CP.invokeExact(cls);
            if (cp == null) return false;
            int size = (int) CP_GET_SIZE.invokeExact(cp);
            for (int idx = 1; idx < size; idx++) {
                Object tag = CP_GET_TAG.invokeExact(cp, idx);
                if (tag != CP_TAG_METHODREF && tag != CP_TAG_INTERFACEMETHODREF && tag != CP_TAG_FIELDREF) {
                    continue;
                }
                String[] info = (String[]) CP_GET_MEMBER_REF.invokeExact(cp, idx);
                if (info == null || info.length == 0 || info[0] == null) {
                    continue;
                }
                String owner = info[0];
                for (int p = 0; p < internalPrefixes.size(); p++) {
                    if (owner.startsWith(internalPrefixes.get(p))) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static final void restoreBeforeAllReturn() {
        restoreBeforeAllReturn(null);
    }

    /**
     * Single-pass merged restore (Core + all remaining dirty Minecraft/Forge/Library/JDK classes):
     * runs parallel dirty-scan & clean-byte prep concurrently with {@code preCommitBarrier} (e.g.
     * native DLL unhook), then commits ONE RedefineClasses STW + ONE RetransformClasses STW.
     */
    static final void restoreBeforeAllReturn(Runnable preCommitBarrier) {
        synchronized (RESTORE_LOCK) {
            allReturnRestoreEnabled = true;
            Class<?>[] loaded = TranscenNative.loadedClasses();
            indexLoadedClasses(loaded);
            if (INDEXED_VANILLA_CLASSES.isEmpty()) {
                if (preCommitBarrier != null) {
                    preCommitBarrier.run();
                }
                return;
            }
            restoreSnapshotInternal(INDEXED_VANILLA_CLASSES.toArray(new Class<?>[0]), "VANILLA_RESTORE", false, preCommitBarrier);
        }
    }

    private static final void restoreSnapshotInternal(
            final Class<?>[] snapshot, final String logTag, final boolean assumeDirty, final Runnable preCommitBarrier) {
        long started = System.nanoTime();
        final java.util.concurrent.ConcurrentLinkedQueue<PreparedRedefine> redefineQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<PreparedRedefine>();
        final java.util.concurrent.ConcurrentLinkedQueue<Class<?>> retransformQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<Class<?>>();
        final java.util.concurrent.ConcurrentLinkedQueue<Class<?>> zeroJvmtiQueue =
                new java.util.concurrent.ConcurrentLinkedQueue<Class<?>>();
        final java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger dirtyCount = new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger jdkDirtyCount = new java.util.concurrent.atomic.AtomicInteger(0);

        int cpus = Runtime.getRuntime().availableProcessors();
        int workerCount = Math.max(4, Math.min(24, Math.max(4, cpus)));
        if (snapshot.length < 64) {
            workerCount = Math.min(workerCount, Math.max(1, Math.min(4, (snapshot.length + 7) / 8)));
        }
        final int chunkSize = snapshot.length >= 256 ? 32 : 1;
        Runnable workerTask = new Runnable() {
            @Override
            public final void run() {
                byte[][] cleanOut = new byte[1][];
                while (true) {
                    int base = cursor.getAndAdd(chunkSize);
                    if (base >= snapshot.length) {
                        break;
                    }
                    int end = Math.min(base + chunkSize, snapshot.length);
                    for (int idx = base; idx < end; idx++) {
                        Class<?> cls = snapshot[idx];
                        if (cls == null || RESTORED_CLASSES.contains(cls)) {
                            continue;
                        }
                        cleanOut[0] = null;
                        if (!assumeDirty
                                && !isDirtyVanillaCandidate(cls, INDEXED_FOREIGN_NAMES, SHARED_FOREIGN_OWNER_CACHE, cleanOut)) {
                            continue;
                        }
                        dirtyCount.incrementAndGet();
                        boolean isJdk = InterceptedWhitelist.isRestorableJdkClass(cls);
                        if (isJdk) {
                            jdkDirtyCount.incrementAndGet();
                        }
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
                            byte[] finalBytes;
                            if (isJdk) {
                                finalBytes = cleanBytes;
                            } else {
                                try {
                                    finalBytes = TranscenPatch.transcenPrebuildVanillaBytes(
                                            cls.getClassLoader(), cls, cleanBytes);
                                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:292", ignored);
                                    finalBytes = null;
                                }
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
            }
        };

        final java.util.concurrent.CountDownLatch workersDone = new java.util.concurrent.CountDownLatch(workerCount);
        for (int w = 0; w < workerCount; w++) {
            Runnable wrapped = new Runnable() {
                @Override
                public final void run() {
                    try {
                        workerTask.run();
                    } finally {
                        workersDone.countDown();
                    }
                }
            };
            if (!boot_AliceHotSpot.spawnNativeDaemon("lt-restore-prep-" + w, wrapped, Thread.NORM_PRIORITY + 1)) {
                wrapped.run();
            }
        }
        while (true) {
            try {
                workersDone.await();
                break;
            } catch (InterruptedException interrupted) {
                Thread.interrupted();
            }
        }

        if (preCommitBarrier != null) {
            preCommitBarrier.run();
        }
        long afterPrep = System.nanoTime();
        List<PreparedRedefine> redefineList = new ArrayList<PreparedRedefine>(redefineQueue);
        List<Class<?>> retransformList = new ArrayList<Class<?>>(retransformQueue);
        List<Class<?>> zeroJvmtiList = new ArrayList<Class<?>>(zeroJvmtiQueue);
        // Partition client vertex/buffer pipeline classes so they are committed strictly at a
        // Render-thread frame boundary (never mid-draw while BufferBuilder/BufferSource are active).
        List<PreparedRedefine> renderRedefineList = new ArrayList<PreparedRedefine>();
        List<Class<?>> renderRetransformList = new ArrayList<Class<?>>();
        boolean deferRenderPipeline = net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT
                && !isOnRenderThreadNow();
        if (deferRenderPipeline) {
            List<PreparedRedefine> nonRenderRedef = new ArrayList<PreparedRedefine>(redefineList.size());
            for (int i = 0; i < redefineList.size(); i++) {
                PreparedRedefine pr = redefineList.get(i);
                if (isClientVertexPipelineClass(pr.type)) {
                    renderRedefineList.add(pr);
                } else {
                    nonRenderRedef.add(pr);
                }
            }
            redefineList = nonRenderRedef;
            List<Class<?>> nonRenderRetrans = new ArrayList<Class<?>>(retransformList.size());
            for (int i = 0; i < retransformList.size(); i++) {
                Class<?> c = retransformList.get(i);
                if (isClientVertexPipelineClass(c)) {
                    renderRetransformList.add(c);
                } else {
                    nonRenderRetrans.add(c);
                }
            }
            retransformList = nonRenderRetrans;
        }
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
        if (deferRenderPipeline && (!renderRedefineList.isEmpty() || !renderRetransformList.isEmpty())) {
            commitRenderPipelineAtFrameBoundary(renderRedefineList, renderRetransformList, zeroJvmtiList, counters);
        } else if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT
                && isOnRenderThreadNow()) {
            AvatarAbsoluteKillRenderClass.resetDirtyClientBuffersOnRenderThread();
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
                        + " jdkDirty=" + jdkDirtyCount.get()
                        + " workers=" + workerCount
                        + " redefined=" + counters[0] + " retransformed=" + counters[1]
                        + " zeroJvmtiFallback=" + counters[2] + " stwOps=" + counters[3]
                        + " prepMs=" + prepMs + " redefMs=" + redefMs
                        + " retransMs=" + retransMs + " totalMs=" + totalMs, null);
    }

    private static final boolean isClientVertexPipelineClass(Class<?> cls) {
        if (cls == null) {
            return false;
        }
        String n = cls.getName();
        return n.startsWith("com.mojang.blaze3d.vertex.")
                || n.equals("net.minecraft.client.renderer.MultiBufferSource")
                || n.startsWith("net.minecraft.client.renderer.MultiBufferSource$")
                || n.equals("net.minecraft.client.gui.GuiGraphics");
    }

    private static final boolean isOnRenderThreadNow() {
        try {
            return com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final void commitRenderPipelineAtFrameBoundary(
            final List<PreparedRedefine> renderRedefineList,
            final List<Class<?>> renderRetransformList,
            final List<Class<?>> zeroJvmtiList,
            final int[] counters) {
        final java.util.concurrent.atomic.AtomicBoolean started = new java.util.concurrent.atomic.AtomicBoolean();
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final Runnable task = new Runnable() {
            @Override
            public final void run() {
                if (!started.compareAndSet(false, true)) {
                    return;
                }
                try {
                    if (!renderRedefineList.isEmpty()) {
                        for (int i = 0; i < renderRedefineList.size(); i++) {
                            PREBUILT_REDEFINE_TARGETS.add(renderRedefineList.get(i).type);
                        }
                        try {
                            redefineBinarySplit(renderRedefineList, 0, renderRedefineList.size(), renderRetransformList, counters);
                        } finally {
                            PREBUILT_REDEFINE_TARGETS.clear();
                        }
                    }
                    if (!renderRetransformList.isEmpty()) {
                        retransformBinarySplit(renderRetransformList, 0, renderRetransformList.size(), zeroJvmtiList, counters);
                    }
                    AvatarAbsoluteKillRenderClass.resetDirtyClientBuffersOnRenderThread();
                } catch (Throwable err) {
                    net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:renderCommit", err);
                } finally {
                    done.countDown();
                }
            }
        };
        boolean scheduled = false;
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null) {
                mc.execute(task);
                scheduled = true;
            }
        } catch (Throwable ignored) {
        }
        if (scheduled) {
            try {
                done.await(2500L, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.interrupted();
            }
        }
        if (started.compareAndSet(false, true)) {
            if (!renderRedefineList.isEmpty()) {
                for (int i = 0; i < renderRedefineList.size(); i++) {
                    PREBUILT_REDEFINE_TARGETS.add(renderRedefineList.get(i).type);
                }
                try {
                    redefineBinarySplit(renderRedefineList, 0, renderRedefineList.size(), renderRetransformList, counters);
                } finally {
                    PREBUILT_REDEFINE_TARGETS.clear();
                }
            }
            if (!renderRetransformList.isEmpty()) {
                retransformBinarySplit(renderRetransformList, 0, renderRetransformList.size(), zeroJvmtiList, counters);
            }
            done.countDown();
        }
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
        if (TranscenNative.redefineBatchSuppressed(types, bytesArr)) {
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
            ok = (targetedStripPrefixes != null || allReturnRestoreEnabled)
                    ? TranscenNative.retransformBatch(batch, true)
                    : TranscenFrameRepair.transcenBatchQuiet(batch);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("VanillaClassRestorer.java:422", ignored); 
            ok = false;
        } finally {
            for (int i = 0; i < len; i++) {
                ACTIVE_RESTORE_TARGETS.remove(batch[i]);
            }
        }
        if (ok) {
            boolean targetedMode = targetedStripPrefixes != null;
            for (int i = 0; i < len; i++) {
                Class<?> cls = batch[i];
                if (MERGED_IN_TRANSFORM.remove(cls)) {
                    counters[1]++;
                    if (!targetedMode) {
                        RESTORED_CLASSES.add(cls);
                    }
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
            ClassNode cleanNode = new ClassNode(Opcodes.ASM9);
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
            return (InterceptedWhitelist.isMinecraft(type) || InterceptedWhitelist.isForge(type)
                    || InterceptedWhitelist.isRestorableLibrary(type)
                    || InterceptedWhitelist.isRestorableJdkClass(type))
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

            ClassNode liveNode = new ClassNode(Opcodes.ASM9);
            liveReader.accept(liveNode, 0);
            ClassNode cleanNode = new ClassNode(Opcodes.ASM9);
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
            List<String> stripPrefixes = targetedStripPrefixes;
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
                if (stripPrefixes != null && !methodReferencesAnyPrefix(liveMethod, stripPrefixes))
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
                if (stripPrefixes != null && !methodReferencesAnyPrefix(liveMethod, stripPrefixes))
                {
                    continue;
                }
                if (!cleanMethods.containsKey(liveMethod.name + liveMethod.desc)
                        && !"<init>".equals(liveMethod.name)
                        && (isMixinInjectedMethodName(liveMethod.name) || stripPrefixes != null))
                {
                    neuterMethodNodeBody(liveMethod);
                    modified = true;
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
        if (loadedForeignNames != null && loadedForeignNames.contains(owner)) {
            return true;
        }
        if (owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/") || owner.startsWith("sun/")
                || owner.startsWith("net/minecraft/") || owner.startsWith("com/mojang/")
                || owner.startsWith("net/minecraftforge/lessiertranscen/")
                || owner.startsWith("it/unimi/dsi/fastutil/") || owner.startsWith("com/google/")
                || owner.startsWith("org/lwjgl/") || owner.startsWith("org/apache/")
                || owner.startsWith("org/slf4j/") || owner.startsWith("io/netty/")
                || owner.startsWith("org/joml/") || owner.startsWith("org/objectweb/asm/")
                || owner.startsWith("cpw/mods/")) {
            return false;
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
        boolean isLib = !isMc && !isForge && InterceptedWhitelist.isRestorableLibrary(cls);
        boolean isJdk = !isMc && !isForge && !isLib && InterceptedWhitelist.isRestorableJdkClass(cls);
        if (!isMc && !isForge && !isLib && !isJdk) {
            return false;
        }
        String internal = cls.getName().replace('.', '/');
        if ((isMc || isForge) && CORE_VANILLA_CLASSES.contains(internal)) {
            return true;
        }
        if (!isJdk) {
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
