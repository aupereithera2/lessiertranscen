package net.minecraft.lessiertranscen;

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
 * access flags, and Mixin method declarations) and re-applying only our own {@link nativecore_TranscenPatch}
 * hooks.
 *
 * <p>Primary path uses schema-preserving retransformation via {@link nativecore_TranscenNative}. If JVMTI
 * retransformation is unavailable or rejected for a class, automatically falls back to pure
 * {@link nativecore_ConstMethodPatcher} in-place Mixin disarming (zero JVMTI): {@code @Inject} handlers become
 * {@code RETURN}, {@code @WrapWithCondition} returns {@code true}, and {@code @Modify*} hooks
 * pass through the original value unchanged.</p>
 */
public final class nativecore_VanillaClassRestorer
{
    private static final Set<Class<?>> RESTORED_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> ACTIVE_RESTORE_TARGETS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> MERGED_IN_TRANSFORM = ConcurrentHashMap.newKeySet();
    private static volatile boolean allReturnRestoreEnabled;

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
            "net/minecraft/server/commands/SayCommand",
            "net/minecraft/commands/arguments/selector/EntitySelector",
            "net/minecraft/commands/arguments/MessageArgument"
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

    private nativecore_VanillaClassRestorer()
    {}

    /**
     * Restores all loaded dirty Minecraft classes (schema-preserving primary path, zero-JVMTI
     * surgical Mixin disarming fallback) right before {@code AllReturn} activates.
     */
    static final void restoreBeforeAllReturn()
    {
        allReturnRestoreEnabled = true;
        Class<?>[] loaded = nativecore_TranscenNative.loadedClasses();
        if (loaded == null || loaded.length == 0)
        {
            return;
        }
        List<Class<?>> candidates = new ArrayList<Class<?>>(128);
        for (Class<?> cls : loaded)
        {
            if (isDirtyVanillaCandidate(cls))
            {
                candidates.add(cls);
            }
        }
        if (candidates.isEmpty())
        {
            return;
        }
        long started = System.nanoTime();
        int retransformed = 0;
        int fallbackDisarmed = 0;
        final int chunkSize = 24;
        for (int i = 0; i < candidates.size(); i += chunkSize)
        {
            int end = Math.min(i + chunkSize, candidates.size());
            List<Class<?>> chunk = candidates.subList(i, end);
            List<Class<?>> modifiable = new ArrayList<Class<?>>(chunk.size());
            for (Class<?> cls : chunk)
            {
                String internal = cls.getName().replace('.', '/');
                if (!FORGE_COREMOD_CLASSES.contains(internal) && nativecore_TranscenNative.isModifiable(cls))
                {
                    modifiable.add(cls);
                } else
                {
                    if (disarmMixinsZeroJvmti(cls) > 0)
                    {
                        fallbackDisarmed++;
                    }
                    RESTORED_CLASSES.add(cls);
                }
            }
            if (modifiable.isEmpty())
            {
                continue;
            }
            ACTIVE_RESTORE_TARGETS.addAll(modifiable);
            MERGED_IN_TRANSFORM.removeAll(modifiable);
            boolean batchOk = false;
            try
            {
                batchOk = nativecore_TranscenFrameRepair.transcenBatch(modifiable.toArray(new Class<?>[0]));
            } catch (Throwable ignored)
            {
                batchOk = false;
            } finally
            {
                ACTIVE_RESTORE_TARGETS.removeAll(modifiable);
            }
            if (batchOk)
            {
                for (Class<?> cls : modifiable)
                {
                    if (MERGED_IN_TRANSFORM.remove(cls))
                    {
                        retransformed++;
                    } else if (disarmMixinsZeroJvmti(cls) > 0)
                    {
                        fallbackDisarmed++;
                    }
                    RESTORED_CLASSES.add(cls);
                }
                continue;
            }
            // Batch failed (e.g., one class had an incompatible CoreMod shape): retry individually, then zero-JVMTI fallback.
            for (Class<?> cls : modifiable)
            {
                ACTIVE_RESTORE_TARGETS.add(cls);
                MERGED_IN_TRANSFORM.remove(cls);
                boolean singleOk = false;
                try
                {
                    singleOk = nativecore_TranscenFrameRepair.transcenSingle(cls);
                } catch (Throwable ignored)
                {
                    singleOk = false;
                } finally
                {
                    ACTIVE_RESTORE_TARGETS.remove(cls);
                }
                if (singleOk && MERGED_IN_TRANSFORM.remove(cls))
                {
                    retransformed++;
                } else if (disarmMixinsZeroJvmti(cls) > 0)
                {
                    fallbackDisarmed++;
                }
                RESTORED_CLASSES.add(cls);
            }
        }
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        nativecore_AvatarDefense1.logToFile("VANILLA_RESTORE",
                "candidates=" + candidates.size() + " retransformed=" + retransformed
                        + " zeroJvmtiFallback=" + fallbackDisarmed + " elapsedMs=" + elapsedMs, null);
    }

    /** True when nativecore_TranscenPatch CFLH should strip foreign Mixin bodies from this Minecraft class. */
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
        if (type != null)
        {
            return nativecore_InterceptedWhitelist.isMinecraft(type) && !type.isInterface() && !type.isHidden();
        }
        return !nativecore_InterceptedWhitelist.isForeignResource(loader, internalName)
                && !nativecore_InterceptedWhitelist.isOwnResource(loader, internalName)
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
            if ((liveReader.getAccess() & Opcodes.ACC_INTERFACE) != 0 || FORGE_COREMOD_CLASSES.contains(internalName))
            {
                return null;
            }
            byte[] cleanBytes = nativecore_InterceptedWhitelist.readCleanMinecraftBytes(internalName);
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
        {
            nativecore_AvatarDefense1.transcenDetail("VANILLA_RESTORE_MERGE_SKIP",
                    "type=" + (type != null ? type.getName() : "null") + " err=" + failure);
            return null;
        }
    }

    /**
     * Zero-JVMTI fallback: disarms Mixin-injected methods directly in Metaspace {@code ConstMethod}
     * without requiring {@code RedefineClasses} / {@code RetransformClasses}.
     */
    private static final int disarmMixinsZeroJvmti(Class<?> cls)
    {
        if (cls == null || !nativecore_ConstMethodPatcher.SUPPORTED)
        {
            return 0;
        }
        int patched = 0;
        try
        {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (long methodPtr : methods)
            {
                if (methodPtr == 0L)
                {
                    continue;
                }
                String name = boot_AliceHotSpot.getMethodName(methodPtr);
                if (!isMixinInjectedMethodName(name))
                {
                    continue;
                }
                String desc = boot_AliceHotSpot.getMethodDesc(methodPtr);
                if (desc == null)
                {
                    continue;
                }
                int access = boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
                if ((access & (Modifier.ABSTRACT | Modifier.NATIVE)) != 0)
                {
                    continue;
                }
                byte[] stub = buildZeroJvmtiDisarmStub(name, desc, (access & Modifier.STATIC) != 0);
                if (stub != null && nativecore_ConstMethodPatcher.neuterSpecificMethod(cls, name, desc, stub))
                {
                    patched++;
                }
            }
        } catch (Throwable ignored)
        {
        }
        return patched;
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

    private static final boolean isDirtyVanillaCandidate(Class<?> cls)
    {
        if (cls == null || cls.isInterface() || cls.isArray() || cls.isPrimitive() || cls.isHidden())
        {
            return false;
        }
        if (RESTORED_CLASSES.contains(cls) || !nativecore_InterceptedWhitelist.isMinecraft(cls))
        {
            return false;
        }
        String internal = cls.getName().replace('.', '/');
        if (CORE_VANILLA_CLASSES.contains(internal))
        {
            return true;
        }
        try
        {
            long[] methods = boot_AliceHotSpot.listMethods(cls);
            for (long methodPtr : methods)
            {
                if (methodPtr != 0L && isMixinInjectedMethodName(boot_AliceHotSpot.getMethodName(methodPtr)))
                {
                    return true;
                }
            }
        } catch (Throwable ignored)
        {
        }
        return false;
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
