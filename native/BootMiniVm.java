import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicInterpreter;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.Frame;

/**
 * Per-build randomized Stack+Locals Mini-VM compiler and interpreter emitter.
 * Translates eligible Java methods into an encrypted custom ISA stream with interleaved
 * isomorphic semantic decoy routines and unified MethodHandle external dispatch so zero
 * plaintext JDK APIs, types, or Java control flow remain visible in the boot classes.
 */
final class BootMiniVm {
    // Logical opcodes (permuted into randomized physical opcodes 0..OP_COUNT-1 per class!)
    static final int OP_CONST_I     = 0;  // imm32
    static final int OP_CONST_L     = 1;  // immLo, immHi
    static final int OP_CONST_NULL  = 2;
    static final int OP_CONST_STR   = 3;  // strIdx
    static final int OP_CONST_CLS   = 4;  // strIdx
    static final int OP_LOAD        = 5;  // slot
    static final int OP_STORE       = 6;  // slot
    static final int OP_POP         = 7;
    static final int OP_DUP         = 8;
    static final int OP_DUP_X1      = 9;
    static final int OP_DUP_X2      = 10;
    static final int OP_DUP2_CAT1   = 11;
    static final int OP_SWAP        = 12;
    static final int OP_ALU_I       = 13; // subOp: 0=ADD..11=NEG
    static final int OP_ALU_L       = 14; // subOp: 0=ADD..12=LCMP
    static final int OP_CONV        = 15; // subOp: 0=I2L,1=L2I,2=I2B,3=I2C,4=I2S
    static final int OP_IINC        = 16; // slot, delta
    static final int OP_ARR_NEW     = 17; // kind (0=B,1=I,2=J,3=C,4=Z,5=S,6=REF), if 6 -> strIdx
    static final int OP_ARR_LEN     = 18;
    static final int OP_ARR_GET     = 19;
    static final int OP_ARR_SET     = 20;
    static final int OP_JMP         = 21; // targetPc
    static final int OP_BRANCH      = 22; // cond(0..15), targetPc
    static final int OP_TYPE_OP     = 23; // sub(0=INSTANCEOF,1=CHECKCAST), strIdx
    static final int OP_CALL        = 24; // callId
    static final int OP_THROW       = 25;
    static final int OP_RET         = 26;
    static final int OP_RET_VOID    = 27;
    static final int OP_OPAQUE_TRAP = 28; // fakeTargetPc, salt (never taken at runtime, 100% live in VM CFG)
    static final int OP_COUNT       = 29;

    // Call kinds for OP_CALL
    static final int CALL_STATIC    = 0;
    static final int CALL_VIRTUAL   = 1;
    static final int CALL_INTERFACE = 2;
    static final int CALL_SPECIAL   = 3;
    static final int CALL_NEW       = 4;
    static final int CALL_GETSTATIC = 5;
    static final int CALL_PUTSTATIC = 6;
    static final int CALL_GETFIELD  = 7;
    static final int CALL_PUTFIELD  = 8;
    static final int CALL_LOOKUP    = 9;  // MethodHandles.lookup()
    static final int CALL_FORNAME1  = 10; // Class.forName(String)

    interface StringVault {
        String owner();
        String freshName();
        Random rng();
        int[] ringVals();
        int[] sboxVals();
        String ringField();
        String sboxField();
        /** Allocates an encrypted string slot in the class's unified compact string table and returns its index. */
        int addEncryptedTableString(String plain);
        /** Emits bytecode that pushes decrypted string for table index on stack (consumes int index on stack -> String). */
        void emitDecryptTableStringCall(InsnList il);
        /** Emits an obfuscated int constant using CFF_RING MBA. */
        void emitObfInt(InsnList il, int target);
        void pushRawInt(InsnList il, int v);
    }

    static final class CallEntry {
        final int id;
        final int kind;
        final int ownerStrId;
        final int nameStrId;
        final int descStrId;
        final int argCount;     // total values popped from VM stack (including receiver for virtual/field/put)
        final boolean hasReturn;

        CallEntry(int id, int kind, int ownerStrId, int nameStrId, int descStrId, int argCount, boolean hasReturn) {
            this.id = id;
            this.kind = kind;
            this.ownerStrId = ownerStrId;
            this.nameStrId = nameStrId;
            this.descStrId = descStrId;
            this.argCount = argCount;
            this.hasReturn = hasReturn;
        }
    }

    static final class VmContext {
        final StringVault vault;
        final int[] opMap = new int[OP_COUNT]; // logical -> randomized physical opcode
        final int vmStreamSeed;
        final int vmStreamMul;

        final String vmCodeField;
        final String vmExField;
        final String vmCallMetaField;
        final String vmMhCacheField;
        final String vmExecMethod;
        final String vmResolveMhMethod;
        final String vmCoerceArgMethod;
        final String vmNormRetMethod;
        final String vmInitMethod;

        final List<Integer> rawCode = new ArrayList<>();      // plaintext words (encrypted when emitting init)
        final List<Integer> rawExTable = new ArrayList<>();   // 4 ints per entry: startPc, endPc, handlerPc, exClassStrId (or -1)
        final List<CallEntry> calls = new ArrayList<>();
        final Map<String, Integer> callDedupe = new HashMap<>();

        int virtualizedMethods;
        int realVmInsns;
        int decoyVmInsns;
        int vmCallTargets;

        VmContext(StringVault vault) {
            this.vault = vault;
            Random rng = vault.rng();
            Integer[] perm = new Integer[OP_COUNT];
            for (int i = 0; i < OP_COUNT; i++) perm[i] = Integer.valueOf(i);
            Collections.shuffle(Arrays.asList(perm), rng);
            for (int i = 0; i < OP_COUNT; i++) opMap[i] = perm[i].intValue();

            this.vmStreamSeed = rng.nextInt();
            this.vmStreamMul = rng.nextInt() | 1;

            this.vmCodeField = vault.freshName();
            this.vmExField = vault.freshName();
            this.vmCallMetaField = vault.freshName();
            this.vmMhCacheField = vault.freshName();
            this.vmExecMethod = vault.freshName();
            this.vmResolveMhMethod = vault.freshName();
            this.vmCoerceArgMethod = vault.freshName();
            this.vmNormRetMethod = vault.freshName();
            this.vmInitMethod = vault.freshName();
        }

        int wordKey(int pc) {
            int[] ring = vault.ringVals();
            int[] sbox = vault.sboxVals();
            int k = (pc * vmStreamMul) ^ vmStreamSeed ^ ring[pc & 127];
            int sb = sbox[k & 255];
            return k ^ (sb << 11) ^ (ring[(pc + sb) & 127] * 0x45D9F3B);
        }

        int registerCall(int kind, String ownerInternal, String name, String desc, int argCount, boolean hasReturn) {
            String key = kind + "|" + ownerInternal + "|" + name + "|" + desc + "|" + argCount + "|" + hasReturn;
            Integer existing = callDedupe.get(key);
            if (existing != null) return existing.intValue();
            int id = calls.size();
            int oId = vault.addEncryptedTableString(ownerInternal.replace('/', '.'));
            int nId = vault.addEncryptedTableString(name);
            int dId = vault.addEncryptedTableString(desc);
            calls.add(new CallEntry(id, kind, oId, nId, dId, argCount, hasReturn));
            callDedupe.put(key, Integer.valueOf(id));
            vmCallTargets++;
            return id;
        }
    }

    /**
     * Checks if mn is cleanly translatable into our Mini-VM and compiles it if so.
     * Replaces mn's instructions with a tiny stub forwarding into vmExec(...).
     */
    static boolean tryVirtualizeMethod(VmContext vm, ClassNode cn, MethodNode mn) {
        if ((mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_SYNCHRONIZED)) != 0) return false;
        if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) return false;
        if (mn.instructions == null || mn.instructions.size() < 6) return false;

        // Strip FrameNodes before analysis
        for (AbstractInsnNode p = mn.instructions.getFirst(); p != null; ) {
            AbstractInsnNode next = p.getNext();
            if (p instanceof FrameNode) mn.instructions.remove(p);
            p = next;
        }

        AbstractInsnNode[] insns = mn.instructions.toArray();
        int n = insns.length;

        // Analyze frames so we know exact stack depths (for NEW+DUP matching & cat-2 DUP2/POP2)
        Frame<BasicValue>[] frames;
        try {
            frames = new Analyzer<>(new BasicInterpreter()).analyze(cn.name, mn);
        } catch (Throwable t) {
            return false;
        }
        if (frames == null || frames.length != n) return false;

        // Pre-validate every instruction & match every NEW+DUP with its INVOKESPECIAL <init>
        Map<Integer, Integer> newToInit = new HashMap<>();
        Set<Integer> skipIndices = new HashSet<>();
        Map<Integer, String> initNewOwner = new HashMap<>();

        for (int i = 0; i < n; i++) {
            AbstractInsnNode in = insns[i];
            int op = in.getOpcode();
            if (op < 0) continue;
            if (frames[i] == null) return false; // unreachable dead code in original method

            if (op == Opcodes.MONITORENTER || op == Opcodes.MONITOREXIT
                    || op == Opcodes.JSR || op == Opcodes.RET
                    || op == Opcodes.MULTIANEWARRAY
                    || op == Opcodes.INVOKEDYNAMIC
                    || in instanceof TableSwitchInsnNode
                    || in instanceof LookupSwitchInsnNode) {
                return false;
            }
            // Skip float/double arithmetic (none used in our boot classes)
            if ((op >= Opcodes.FCONST_0 && op <= Opcodes.DCONST_1)
                    || op == Opcodes.FLOAD || op == Opcodes.DLOAD
                    || op == Opcodes.FSTORE || op == Opcodes.DSTORE
                    || op == Opcodes.FALOAD || op == Opcodes.DALOAD
                    || op == Opcodes.FASTORE || op == Opcodes.DASTORE
                    || op == Opcodes.FADD || op == Opcodes.DADD
                    || op == Opcodes.FSUB || op == Opcodes.DSUB
                    || op == Opcodes.FMUL || op == Opcodes.DMUL
                    || op == Opcodes.FDIV || op == Opcodes.DDIV
                    || op == Opcodes.FREM || op == Opcodes.DREM
                    || op == Opcodes.FNEG || op == Opcodes.DNEG
                    || (op >= Opcodes.I2F && op <= Opcodes.D2L)
                    || (op >= Opcodes.FCMPL && op <= Opcodes.DCMPG)
                    || op == Opcodes.FRETURN || op == Opcodes.DRETURN) {
                return false;
            }
            if (in instanceof LdcInsnNode) {
                Object c = ((LdcInsnNode) in).cst;
                if (!(c instanceof Integer || c instanceof Long || c instanceof String || c instanceof Type)) {
                    return false;
                }
            }
            if (in instanceof MethodInsnNode && ((MethodInsnNode) in).owner.startsWith("[")) {
                return false;
            }
            if (op == Opcodes.NEW) {
                // Must be followed by DUP (ignoring labels/line numbers)
                int dupIdx = -1;
                for (int k = i + 1; k < n; k++) {
                    if (insns[k].getOpcode() >= 0) {
                        if (insns[k].getOpcode() == Opcodes.DUP) dupIdx = k;
                        break;
                    }
                }
                if (dupIdx < 0) return false;
                String newType = ((TypeInsnNode) in).desc;
                int baseDepth = frames[i].getStackSize();
                // Find matching INVOKESPECIAL <init> consuming the duplicated uninit at baseDepth+1
                int matchedInit = -1;
                for (int k = dupIdx + 1; k < n; k++) {
                    if (insns[k] instanceof MethodInsnNode && insns[k].getOpcode() == Opcodes.INVOKESPECIAL) {
                        MethodInsnNode mi = (MethodInsnNode) insns[k];
                        if ("<init>".equals(mi.name) && newType.equals(mi.owner)) {
                            int argCount = Type.getArgumentTypes(mi.desc).length;
                            if (frames[k] != null && frames[k].getStackSize() == baseDepth + 2 + argCount) {
                                matchedInit = k;
                                break;
                            }
                        }
                    }
                }
                if (matchedInit < 0) return false;
                newToInit.put(Integer.valueOf(i), Integer.valueOf(matchedInit));
                skipIndices.add(Integer.valueOf(i));
                skipIndices.add(Integer.valueOf(dupIdx));
                initNewOwner.put(Integer.valueOf(matchedInit), newType);
            }
            if (op == Opcodes.INVOKESPECIAL && in instanceof MethodInsnNode) {
                MethodInsnNode mi = (MethodInsnNode) in;
                if ("<init>".equals(mi.name) && !initNewOwner.containsKey(Integer.valueOf(i))) {
                    return false; // unmatched constructor call
                }
            }
        }

        // Check return & arg types are supported (no float/double)
        Type retType = Type.getReturnType(mn.desc);
        if (retType.getSort() == Type.FLOAT || retType.getSort() == Type.DOUBLE) return false;
        Type[] argTypes = Type.getArgumentTypes(mn.desc);
        for (Type at : argTypes) {
            if (at.getSort() == Type.FLOAT || at.getSort() == Type.DOUBLE) return false;
        }

        // Emit one isomorphic decoy VM routine before this real method so decoy & real code interleave inside vmCode[]!
        int decoyEntryPc = emitIsomorphicDecoyRoutine(vm);

        // Compile JVM instructions -> VM words
        int entryPc = vm.rawCode.size();
        Map<LabelNode, Integer> labelToPc = new IdentityHashMap<>();
        List<int[]> pendingJumpPatches = new ArrayList<>(); // [wordIdx, labelId]
        List<LabelNode> patchLabels = new ArrayList<>();
        int insnCounter = 0;

        for (int i = 0; i < n; i++) {
            AbstractInsnNode in = insns[i];
            if (in instanceof LabelNode) {
                labelToPc.put((LabelNode) in, Integer.valueOf(vm.rawCode.size()));
                continue;
            }
            if (skipIndices.contains(Integer.valueOf(i))) continue;
            int op = in.getOpcode();
            if (op < 0) continue;

            // Occasionally inject a never-taken data-coupled OP_OPAQUE_TRAP into the decoy routine
            if (insnCounter > 0 && (insnCounter % 9 == 0) && frames[i].getStackSize() == 0) {
                vm.rawCode.add(Integer.valueOf(vm.opMap[OP_OPAQUE_TRAP]));
                vm.rawCode.add(Integer.valueOf(decoyEntryPc));
                vm.rawCode.add(Integer.valueOf(vm.vault.rng().nextInt()));
            }
            insnCounter++;

            switch (op) {
                case Opcodes.NOP:
                    break;
                case Opcodes.ACONST_NULL:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_NULL]));
                    break;
                case Opcodes.ICONST_M1: case Opcodes.ICONST_0: case Opcodes.ICONST_1:
                case Opcodes.ICONST_2: case Opcodes.ICONST_3: case Opcodes.ICONST_4: case Opcodes.ICONST_5:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I]));
                    vm.rawCode.add(Integer.valueOf(op - Opcodes.ICONST_0));
                    break;
                case Opcodes.LCONST_0:
                case Opcodes.LCONST_1: {
                    long lv = (op == Opcodes.LCONST_0) ? 0L : 1L;
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_L]));
                    vm.rawCode.add(Integer.valueOf((int) lv));
                    vm.rawCode.add(Integer.valueOf((int) (lv >>> 32)));
                    break;
                }
                case Opcodes.BIPUSH:
                case Opcodes.SIPUSH:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I]));
                    vm.rawCode.add(Integer.valueOf(((IntInsnNode) in).operand));
                    break;
                case Opcodes.LDC: {
                    Object cst = ((LdcInsnNode) in).cst;
                    if (cst instanceof Integer) {
                        vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I]));
                        vm.rawCode.add((Integer) cst);
                    } else if (cst instanceof Long) {
                        long lv = ((Long) cst).longValue();
                        vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_L]));
                        vm.rawCode.add(Integer.valueOf((int) lv));
                        vm.rawCode.add(Integer.valueOf((int) (lv >>> 32)));
                    } else if (cst instanceof String) {
                        int sId = vm.vault.addEncryptedTableString((String) cst);
                        vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_STR]));
                        vm.rawCode.add(Integer.valueOf(sId));
                    } else if (cst instanceof Type) {
                        Type tp = (Type) cst;
                        String cname = tp.getSort() == Type.ARRAY ? tp.getDescriptor().replace('/', '.') : tp.getClassName();
                        int sId = vm.vault.addEncryptedTableString(cname);
                        vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_CLS]));
                        vm.rawCode.add(Integer.valueOf(sId));
                    } else {
                        return false;
                    }
                    break;
                }
                case Opcodes.ILOAD:
                case Opcodes.LLOAD:
                case Opcodes.ALOAD:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD]));
                    vm.rawCode.add(Integer.valueOf(((VarInsnNode) in).var));
                    break;
                case Opcodes.ISTORE:
                case Opcodes.LSTORE:
                case Opcodes.ASTORE:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_STORE]));
                    vm.rawCode.add(Integer.valueOf(((VarInsnNode) in).var));
                    break;
                case Opcodes.POP:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_POP]));
                    break;
                case Opcodes.POP2: {
                    Frame<BasicValue> fr = frames[i];
                    BasicValue top = fr.getStack(fr.getStackSize() - 1);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_POP]));
                    if (top.getSize() == 1) {
                        vm.rawCode.add(Integer.valueOf(vm.opMap[OP_POP]));
                    }
                    break;
                }
                case Opcodes.DUP:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_DUP]));
                    break;
                case Opcodes.DUP_X1:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_DUP_X1]));
                    break;
                case Opcodes.DUP_X2: {
                    Frame<BasicValue> fr = frames[i];
                    BasicValue v2 = fr.getStack(fr.getStackSize() - 2);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[v2.getSize() == 2 ? OP_DUP_X1 : OP_DUP_X2]));
                    break;
                }
                case Opcodes.DUP2: {
                    Frame<BasicValue> fr = frames[i];
                    BasicValue top = fr.getStack(fr.getStackSize() - 1);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[top.getSize() == 2 ? OP_DUP : OP_DUP2_CAT1]));
                    break;
                }
                case Opcodes.SWAP:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_SWAP]));
                    break;
                case Opcodes.IADD: emitSubOp(vm, OP_ALU_I, 0); break;
                case Opcodes.ISUB: emitSubOp(vm, OP_ALU_I, 1); break;
                case Opcodes.IMUL: emitSubOp(vm, OP_ALU_I, 2); break;
                case Opcodes.IDIV: emitSubOp(vm, OP_ALU_I, 3); break;
                case Opcodes.IREM: emitSubOp(vm, OP_ALU_I, 4); break;
                case Opcodes.IAND: emitSubOp(vm, OP_ALU_I, 5); break;
                case Opcodes.IOR:  emitSubOp(vm, OP_ALU_I, 6); break;
                case Opcodes.IXOR: emitSubOp(vm, OP_ALU_I, 7); break;
                case Opcodes.ISHL: emitSubOp(vm, OP_ALU_I, 8); break;
                case Opcodes.ISHR: emitSubOp(vm, OP_ALU_I, 9); break;
                case Opcodes.IUSHR: emitSubOp(vm, OP_ALU_I, 10); break;
                case Opcodes.INEG: emitSubOp(vm, OP_ALU_I, 11); break;

                case Opcodes.LADD: emitSubOp(vm, OP_ALU_L, 0); break;
                case Opcodes.LSUB: emitSubOp(vm, OP_ALU_L, 1); break;
                case Opcodes.LMUL: emitSubOp(vm, OP_ALU_L, 2); break;
                case Opcodes.LDIV: emitSubOp(vm, OP_ALU_L, 3); break;
                case Opcodes.LREM: emitSubOp(vm, OP_ALU_L, 4); break;
                case Opcodes.LAND: emitSubOp(vm, OP_ALU_L, 5); break;
                case Opcodes.LOR:  emitSubOp(vm, OP_ALU_L, 6); break;
                case Opcodes.LXOR: emitSubOp(vm, OP_ALU_L, 7); break;
                case Opcodes.LSHL: emitSubOp(vm, OP_ALU_L, 8); break;
                case Opcodes.LSHR: emitSubOp(vm, OP_ALU_L, 9); break;
                case Opcodes.LUSHR: emitSubOp(vm, OP_ALU_L, 10); break;
                case Opcodes.LNEG: emitSubOp(vm, OP_ALU_L, 11); break;
                case Opcodes.LCMP: emitSubOp(vm, OP_ALU_L, 12); break;

                case Opcodes.I2L: emitSubOp(vm, OP_CONV, 0); break;
                case Opcodes.L2I: emitSubOp(vm, OP_CONV, 1); break;
                case Opcodes.I2B: emitSubOp(vm, OP_CONV, 2); break;
                case Opcodes.I2C: emitSubOp(vm, OP_CONV, 3); break;
                case Opcodes.I2S: emitSubOp(vm, OP_CONV, 4); break;

                case Opcodes.IINC: {
                    IincInsnNode ii = (IincInsnNode) in;
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_IINC]));
                    vm.rawCode.add(Integer.valueOf(ii.var));
                    vm.rawCode.add(Integer.valueOf(ii.incr));
                    break;
                }
                case Opcodes.NEWARRAY: {
                    int t = ((IntInsnNode) in).operand;
                    int kind;
                    if (t == Opcodes.T_BYTE) kind = 0;
                    else if (t == Opcodes.T_INT) kind = 1;
                    else if (t == Opcodes.T_LONG) kind = 2;
                    else if (t == Opcodes.T_CHAR) kind = 3;
                    else if (t == Opcodes.T_BOOLEAN) kind = 4;
                    else if (t == Opcodes.T_SHORT) kind = 5;
                    else return false;
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_NEW]));
                    vm.rawCode.add(Integer.valueOf(kind));
                    break;
                }
                case Opcodes.ANEWARRAY: {
                    String desc = ((TypeInsnNode) in).desc;
                    String cname = desc.startsWith("[") ? desc.replace('/', '.') : desc.replace('/', '.');
                    int sId = vm.vault.addEncryptedTableString(cname);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_NEW]));
                    vm.rawCode.add(Integer.valueOf(6));
                    vm.rawCode.add(Integer.valueOf(sId));
                    break;
                }
                case Opcodes.ARRAYLENGTH:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_LEN]));
                    break;
                case Opcodes.BALOAD: case Opcodes.CALOAD: case Opcodes.SALOAD:
                case Opcodes.IALOAD: case Opcodes.LALOAD: case Opcodes.AALOAD:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_GET]));
                    break;
                case Opcodes.BASTORE: case Opcodes.CASTORE: case Opcodes.SASTORE:
                case Opcodes.IASTORE: case Opcodes.LASTORE: case Opcodes.AASTORE:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_SET]));
                    break;
                case Opcodes.GOTO: {
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_JMP]));
                    int patchPos = vm.rawCode.size();
                    vm.rawCode.add(Integer.valueOf(0));
                    pendingJumpPatches.add(new int[] { patchPos, patchLabels.size() });
                    patchLabels.add(((JumpInsnNode) in).label);
                    break;
                }
                case Opcodes.IFEQ: case Opcodes.IFNE: case Opcodes.IFLT:
                case Opcodes.IFGE: case Opcodes.IFGT: case Opcodes.IFLE:
                case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE: case Opcodes.IF_ICMPLT:
                case Opcodes.IF_ICMPGE: case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
                case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
                case Opcodes.IFNULL: case Opcodes.IFNONNULL: {
                    int cond = branchOpcodeToCond(op);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_BRANCH]));
                    vm.rawCode.add(Integer.valueOf(cond));
                    int patchPos = vm.rawCode.size();
                    vm.rawCode.add(Integer.valueOf(0));
                    pendingJumpPatches.add(new int[] { patchPos, patchLabels.size() });
                    patchLabels.add(((JumpInsnNode) in).label);
                    break;
                }
                case Opcodes.INSTANCEOF:
                case Opcodes.CHECKCAST: {
                    String desc = ((TypeInsnNode) in).desc;
                    String cname = desc.replace('/', '.');
                    int sId = vm.vault.addEncryptedTableString(cname);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_TYPE_OP]));
                    vm.rawCode.add(Integer.valueOf(op == Opcodes.INSTANCEOF ? 0 : 1));
                    vm.rawCode.add(Integer.valueOf(sId));
                    break;
                }
                case Opcodes.INVOKESTATIC:
                case Opcodes.INVOKEVIRTUAL:
                case Opcodes.INVOKEINTERFACE:
                case Opcodes.INVOKESPECIAL: {
                    MethodInsnNode mi = (MethodInsnNode) in;
                    int argc = Type.getArgumentTypes(mi.desc).length;
                    boolean hasRet = Type.getReturnType(mi.desc).getSort() != Type.VOID;
                    int callKind;
                    if (op == Opcodes.INVOKESTATIC) {
                        if ("java/lang/invoke/MethodHandles".equals(mi.owner) && "lookup".equals(mi.name) && "()Ljava/lang/invoke/MethodHandles$Lookup;".equals(mi.desc)) {
                            callKind = CALL_LOOKUP;
                        } else if ("java/lang/Class".equals(mi.owner) && "forName".equals(mi.name) && "(Ljava/lang/String;)Ljava/lang/Class;".equals(mi.desc)) {
                            callKind = CALL_FORNAME1;
                        } else {
                            callKind = CALL_STATIC;
                        }
                    } else if (op == Opcodes.INVOKESPECIAL && "<init>".equals(mi.name)) {
                        callKind = CALL_NEW;
                        hasRet = true;
                    } else if (op == Opcodes.INVOKEINTERFACE) {
                        callKind = CALL_INTERFACE;
                        argc += 1;
                    } else if (op == Opcodes.INVOKESPECIAL) {
                        callKind = CALL_SPECIAL;
                        argc += 1;
                    } else {
                        callKind = CALL_VIRTUAL;
                        argc += 1;
                    }
                    int callId = vm.registerCall(callKind, mi.owner, mi.name, mi.desc, argc, hasRet);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL]));
                    vm.rawCode.add(Integer.valueOf(callId));
                    break;
                }
                case Opcodes.GETSTATIC:
                case Opcodes.PUTSTATIC:
                case Opcodes.GETFIELD:
                case Opcodes.PUTFIELD: {
                    FieldInsnNode fi = (FieldInsnNode) in;
                    int callKind;
                    int argc;
                    boolean hasRet;
                    if (op == Opcodes.GETSTATIC) { callKind = CALL_GETSTATIC; argc = 0; hasRet = true; }
                    else if (op == Opcodes.PUTSTATIC) { callKind = CALL_PUTSTATIC; argc = 1; hasRet = false; }
                    else if (op == Opcodes.GETFIELD) { callKind = CALL_GETFIELD; argc = 1; hasRet = true; }
                    else { callKind = CALL_PUTFIELD; argc = 2; hasRet = false; }
                    int callId = vm.registerCall(callKind, fi.owner, fi.name, fi.desc, argc, hasRet);
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL]));
                    vm.rawCode.add(Integer.valueOf(callId));
                    break;
                }
                case Opcodes.ATHROW:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_THROW]));
                    break;
                case Opcodes.IRETURN:
                case Opcodes.LRETURN:
                case Opcodes.ARETURN:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_RET]));
                    break;
                case Opcodes.RETURN:
                    vm.rawCode.add(Integer.valueOf(vm.opMap[OP_RET_VOID]));
                    break;
                default:
                    return false;
            }
        }

        // Patch jump targets
        for (int[] patch : pendingJumpPatches) {
            LabelNode lbl = patchLabels.get(patch[1]);
            Integer tPc = labelToPc.get(lbl);
            if (tPc == null) return false;
            vm.rawCode.set(patch[0], tPc);
        }

        // Build VM exception table for this method
        int exOff = vm.rawExTable.size();
        int exCnt = 0;
        if (mn.tryCatchBlocks != null) {
            for (TryCatchBlockNode tcb : mn.tryCatchBlocks) {
                Integer sPc = labelToPc.get(tcb.start);
                Integer ePc = labelToPc.get(tcb.end);
                Integer hPc = labelToPc.get(tcb.handler);
                if (sPc == null || ePc == null || hPc == null) return false;
                int exClsId = (tcb.type == null) ? -1 : vm.vault.addEncryptedTableString(tcb.type.replace('/', '.'));
                vm.rawExTable.add(sPc);
                vm.rawExTable.add(ePc);
                vm.rawExTable.add(hPc);
                vm.rawExTable.add(Integer.valueOf(exClsId));
                exCnt++;
            }
        }

        // Rewrite mn into a compact stub invoking vmExec(entryPc, maxLocals, maxStack, exOff, exCnt, initLocals)
        int maxLoc = Math.max(mn.maxLocals, 4);
        int maxStk = Math.max(mn.maxStack + 4, 16);
        boolean isStatic = (mn.access & Opcodes.ACC_STATIC) != 0;

        InsnList stub = new InsnList();
        vm.vault.emitObfInt(stub, maxLoc);
        stub.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Object"));
        int arrSlot = 0;
        if (!isStatic) arrSlot = 1;
        for (Type at : argTypes) arrSlot += at.getSize();
        stub.add(new VarInsnNode(Opcodes.ASTORE, arrSlot));

        int slot = 0;
        if (!isStatic) {
            stub.add(new VarInsnNode(Opcodes.ALOAD, arrSlot));
            vm.vault.pushRawInt(stub, 0);
            stub.add(new VarInsnNode(Opcodes.ALOAD, 0));
            stub.add(new InsnNode(Opcodes.AASTORE));
            slot = 1;
        }
        for (Type at : argTypes) {
            stub.add(new VarInsnNode(Opcodes.ALOAD, arrSlot));
            vm.vault.pushRawInt(stub, slot);
            int sort = at.getSort();
            if (sort == Type.BOOLEAN || sort == Type.BYTE || sort == Type.CHAR || sort == Type.SHORT || sort == Type.INT) {
                stub.add(new VarInsnNode(Opcodes.ILOAD, slot));
                stub.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
            } else if (sort == Type.LONG) {
                stub.add(new VarInsnNode(Opcodes.LLOAD, slot));
                stub.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false));
            } else {
                stub.add(new VarInsnNode(Opcodes.ALOAD, slot));
            }
            stub.add(new InsnNode(Opcodes.AASTORE));
            slot += at.getSize();
        }

        vm.vault.emitObfInt(stub, entryPc);
        vm.vault.emitObfInt(stub, maxStk);
        vm.vault.emitObfInt(stub, exOff);
        vm.vault.emitObfInt(stub, exCnt);
        stub.add(new VarInsnNode(Opcodes.ALOAD, arrSlot));
        stub.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                cn.name,
                vm.vmExecMethod,
                "(IIII[Ljava/lang/Object;)Ljava/lang/Object;",
                false));

        int rSort = retType.getSort();
        if (rSort == Type.VOID) {
            stub.add(new InsnNode(Opcodes.POP));
            stub.add(new InsnNode(Opcodes.RETURN));
        } else if (rSort == Type.BOOLEAN) {
            stub.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
            stub.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
            stub.add(new InsnNode(Opcodes.IRETURN));
        } else if (rSort == Type.BYTE || rSort == Type.CHAR || rSort == Type.SHORT || rSort == Type.INT) {
            stub.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
            stub.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
            stub.add(new InsnNode(Opcodes.IRETURN));
        } else if (rSort == Type.LONG) {
            stub.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Long"));
            stub.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Long", "longValue", "()J", false));
            stub.add(new InsnNode(Opcodes.LRETURN));
        } else {
            if (!"java/lang/Object".equals(retType.getInternalName())) {
                stub.add(new TypeInsnNode(Opcodes.CHECKCAST, retType.getInternalName()));
            }
            stub.add(new InsnNode(Opcodes.ARETURN));
        }

        mn.instructions.clear();
        mn.instructions.add(stub);
        mn.tryCatchBlocks = new ArrayList<>();
        mn.maxLocals = arrSlot + 2;
        mn.maxStack = 10;

        vm.virtualizedMethods++;
        vm.realVmInsns += insnCounter;
        return true;
    }

    /**
     * Emits an isomorphic semantic decoy VM routine inside vmCode[] that uses REAL OP_CALL
     * entries (CRC32, ByteBuffer, System.nanoTime, Arrays.copyOf, Mac, etc.) and mutates
     * locals[] just like real routines — never executed at runtime, 100% indistinguishable statically.
     */
    private static int emitIsomorphicDecoyRoutine(VmContext vm) {
        int entry = vm.rawCode.size();
        Random rng = vm.vault.rng();
        int style = rng.nextInt(3);

        if (style == 0) {
            // Looks like CRC32 + ByteBuffer checksum / container probe
            int cNewCrc = vm.registerCall(CALL_NEW, "java/util/zip/CRC32", "<init>", "()V", 0, true);
            int cUpd = vm.registerCall(CALL_VIRTUAL, "java/util/zip/CRC32", "update", "([B)V", 2, false);
            int cVal = vm.registerCall(CALL_VIRTUAL, "java/util/zip/CRC32", "getValue", "()J", 1, true);
            int cAlloc = vm.registerCall(CALL_STATIC, "java/nio/ByteBuffer", "allocate", "(I)Ljava/nio/ByteBuffer;", 1, true);
            int cPutL = vm.registerCall(CALL_VIRTUAL, "java/nio/ByteBuffer", "putLong", "(J)Ljava/nio/ByteBuffer;", 2, true);
            int cArr = vm.registerCall(CALL_VIRTUAL, "java/nio/ByteBuffer", "array", "()[B", 1, true);

            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cNewCrc));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_STORE])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(16));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_NEW])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_STORE])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cUpd));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(8));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cAlloc));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cVal));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cPutL));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cArr));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_RET]));
            vm.decoyVmInsns += 15;
        } else if (style == 1) {
            // Looks like HMAC / crypto key derivation decoy
            int cMac = vm.registerCall(CALL_STATIC, "javax/crypto/Mac", "getInstance", "(Ljava/lang/String;)Ljavax/crypto/Mac;", 1, true);
            int cSpec = vm.registerCall(CALL_NEW, "javax/crypto/spec/SecretKeySpec", "<init>", "([BLjava/lang/String;)V", 2, true);
            int cInit = vm.registerCall(CALL_VIRTUAL, "javax/crypto/Mac", "init", "(Ljava/security/Key;)V", 2, false);
            int cFin = vm.registerCall(CALL_VIRTUAL, "javax/crypto/Mac", "doFinal", "([B)[B", 2, true);
            int sAlg = vm.vault.addEncryptedTableString("HmacSHA256");

            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_STR])); vm.rawCode.add(Integer.valueOf(sAlg));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cMac));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_STORE])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(32));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_NEW])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_STORE])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_STR])); vm.rawCode.add(Integer.valueOf(sAlg));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cSpec));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cInit));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_LOAD])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cFin));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_RET]));
            vm.decoyVmInsns += 15;
        } else {
            // Looks like Inflater + System.nanoTime + Arrays.copyOf decoy
            int cNano = vm.registerCall(CALL_STATIC, "java/lang/System", "nanoTime", "()J", 0, true);
            int cInf = vm.registerCall(CALL_NEW, "java/util/zip/Inflater", "<init>", "(Z)V", 1, true);
            int cEnd = vm.registerCall(CALL_VIRTUAL, "java/util/zip/Inflater", "end", "()V", 1, false);
            int cCopy = vm.registerCall(CALL_STATIC, "java/util/Arrays", "copyOf", "([BI)[B", 2, true);

            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cNano));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_POP]));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(1));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cInf));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_DUP]));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cEnd));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_POP]));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(24));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_ARR_NEW])); vm.rawCode.add(Integer.valueOf(0));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CONST_I])); vm.rawCode.add(Integer.valueOf(16));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_CALL])); vm.rawCode.add(Integer.valueOf(cCopy));
            vm.rawCode.add(Integer.valueOf(vm.opMap[OP_RET]));
            vm.decoyVmInsns += 12;
        }
        return entry;
    }

    private static void emitSubOp(VmContext vm, int op, int sub) {
        vm.rawCode.add(Integer.valueOf(vm.opMap[op]));
        vm.rawCode.add(Integer.valueOf(sub));
    }

    private static int branchOpcodeToCond(int op) {
        switch (op) {
            case Opcodes.IFEQ: return 0;
            case Opcodes.IFNE: return 1;
            case Opcodes.IFLT: return 2;
            case Opcodes.IFGE: return 3;
            case Opcodes.IFGT: return 4;
            case Opcodes.IFLE: return 5;
            case Opcodes.IF_ICMPEQ: return 6;
            case Opcodes.IF_ICMPNE: return 7;
            case Opcodes.IF_ICMPLT: return 8;
            case Opcodes.IF_ICMPGE: return 9;
            case Opcodes.IF_ICMPGT: return 10;
            case Opcodes.IF_ICMPLE: return 11;
            case Opcodes.IF_ACMPEQ: return 12;
            case Opcodes.IF_ACMPNE: return 13;
            case Opcodes.IFNULL: return 14;
            case Opcodes.IFNONNULL: return 15;
            default: throw new IllegalStateException("Unexpected branch opcode: " + op);
        }
    }

    /**
     * Emits the compact VM fields, encrypted data initializer, MethodHandle resolver,
     * primitive coercers, and the main randomized-ISA VM interpreter into cn.
     */
    static List<MethodNode> emitVmRuntime(VmContext vm, ClassNode cn) {
        List<MethodNode> added = new ArrayList<>();
        cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE, vm.vmCodeField, "[I", null, null));
        cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE, vm.vmExField, "[I", null, null));
        cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE, vm.vmCallMetaField, "[I", null, null));
        cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE, vm.vmMhCacheField, "[Ljava/lang/invoke/MethodHandle;", null, null));

        added.addAll(buildVmInitMethods(vm));
        added.add(buildCoerceArgMethod(vm));
        added.add(buildNormRetMethod(vm));
        added.add(buildResolveMhMethod(vm));
        added.add(buildVmExecMethod(vm));
        return added;
    }

    private static List<MethodNode> buildVmInitMethods(VmContext vm) {
        List<MethodNode> out = new ArrayList<>();
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, vm.vmInitMethod, "()V", null, null);
        InsnList il = mn.instructions;
        String owner = vm.vault.owner();
        int[] ring = vm.vault.ringVals();

        // 1. Chunked encrypted vmCode[] initializer (never approaches 64KB method limit)
        int codeLen = vm.rawCode.size();
        vm.vault.pushRawInt(il, codeLen);
        il.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_INT));
        il.add(new VarInsnNode(Opcodes.ASTORE, 0));
        final int CHUNK = 900;
        for (int start = 0; start < codeLen; start += CHUNK) {
            int end = Math.min(codeLen, start + CHUNK);
            String cname = vm.vault.freshName();
            MethodNode cm = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, cname, "([I)V", null, null);
            InsnList cil = cm.instructions;
            for (int i = start; i < end; i++) {
                int enc = vm.rawCode.get(i).intValue() ^ vm.wordKey(i);
                cil.add(new VarInsnNode(Opcodes.ALOAD, 0));
                vm.vault.pushRawInt(cil, i);
                vm.vault.pushRawInt(cil, enc);
                cil.add(new InsnNode(Opcodes.IASTORE));
            }
            cil.add(new InsnNode(Opcodes.RETURN));
            cm.maxLocals = 1;
            cm.maxStack = 4;
            out.add(cm);

            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, cname, "([I)V", false));
        }
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.PUTSTATIC, owner, vm.vmCodeField, "[I"));

        // 2. Pack vmExTable[] (XOR-encrypted with ring[])
        int exLen = vm.rawExTable.size();
        vm.vault.pushRawInt(il, exLen);
        il.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_INT));
        for (int i = 0; i < exLen; i++) {
            int enc = vm.rawExTable.get(i).intValue() ^ ring[i & 127];
            il.add(new InsnNode(Opcodes.DUP));
            vm.vault.pushRawInt(il, i);
            vm.vault.pushRawInt(il, enc);
            il.add(new InsnNode(Opcodes.IASTORE));
        }
        il.add(new FieldInsnNode(Opcodes.PUTSTATIC, owner, vm.vmExField, "[I"));

        // 3. Pack vmCallMeta[] (6 ints per call)
        int metaLen = vm.calls.size() * 6;
        vm.vault.pushRawInt(il, metaLen);
        il.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_INT));
        for (int i = 0; i < vm.calls.size(); i++) {
            CallEntry c = vm.calls.get(i);
            int[] row = { c.kind, c.ownerStrId, c.nameStrId, c.descStrId, c.argCount, c.hasReturn ? 1 : 0 };
            for (int k = 0; k < 6; k++) {
                int idx = i * 6 + k;
                int enc = row[k] ^ ring[(idx + 17) & 127];
                il.add(new InsnNode(Opcodes.DUP));
                vm.vault.pushRawInt(il, idx);
                vm.vault.pushRawInt(il, enc);
                il.add(new InsnNode(Opcodes.IASTORE));
            }
        }
        il.add(new FieldInsnNode(Opcodes.PUTSTATIC, owner, vm.vmCallMetaField, "[I"));

        // 4. Allocate MethodHandle[] cache
        vm.vault.pushRawInt(il, vm.calls.size());
        il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/invoke/MethodHandle"));
        il.add(new FieldInsnNode(Opcodes.PUTSTATIC, owner, vm.vmMhCacheField, "[Ljava/lang/invoke/MethodHandle;"));

        il.add(new InsnNode(Opcodes.RETURN));
        mn.maxLocals = 1;
        mn.maxStack = 6;
        out.add(mn);
        return out;
    }

    /** Coerces boxed VM Integer into boolean/byte/char/short when target Class requires it. */
    private static MethodNode buildCoerceArgMethod(VmContext vm) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, vm.vmCoerceArgMethod,
                "(Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;", null, null);
        InsnList il = mn.instructions;
        LabelNode lNotInt = new LabelNode();
        LabelNode lNotBool = new LabelNode();
        LabelNode lNotByte = new LabelNode();
        LabelNode lNotChar = new LabelNode();
        LabelNode lNotShort = new LabelNode();

        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Integer"));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lNotInt));

        // boolean.class
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Boolean", "TYPE", "Ljava/lang/Class;"));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPNE, lNotBool));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
        LabelNode lFalse = new LabelNode();
        il.add(new JumpInsnNode(Opcodes.IFEQ, lFalse));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Boolean", "TRUE", "Ljava/lang/Boolean;"));
        il.add(new InsnNode(Opcodes.ARETURN));
        il.add(lFalse);
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Boolean", "FALSE", "Ljava/lang/Boolean;"));
        il.add(new InsnNode(Opcodes.ARETURN));

        // byte.class
        il.add(lNotBool);
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Byte", "TYPE", "Ljava/lang/Class;"));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPNE, lNotByte));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "byteValue", "()B", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Byte", "valueOf", "(B)Ljava/lang/Byte;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        // char.class
        il.add(lNotByte);
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Character", "TYPE", "Ljava/lang/Class;"));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPNE, lNotChar));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
        il.add(new InsnNode(Opcodes.I2C));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Character", "valueOf", "(C)Ljava/lang/Character;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        // short.class
        il.add(lNotChar);
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Short", "TYPE", "Ljava/lang/Class;"));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPNE, lNotShort));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "shortValue", "()S", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Short", "valueOf", "(S)Ljava/lang/Short;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lNotShort);
        il.add(lNotInt);
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new InsnNode(Opcodes.ARETURN));
        mn.maxLocals = 2;
        mn.maxStack = 4;
        return mn;
    }

    /** Normalizes Boolean/Byte/Character/Short results into VM Integer. */
    private static MethodNode buildNormRetMethod(VmContext vm) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, vm.vmNormRetMethod,
                "(Ljava/lang/Object;)Ljava/lang/Object;", null, null);
        InsnList il = mn.instructions;
        LabelNode lNotBool = new LabelNode();
        LabelNode lNotByte = new LabelNode();
        LabelNode lNotChar = new LabelNode();
        LabelNode lNotShort = new LabelNode();

        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Boolean"));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lNotBool));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Boolean"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lNotBool);
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Byte"));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lNotByte));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Byte"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Byte", "intValue", "()I", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lNotByte);
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Character"));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lNotChar));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Character"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Character", "charValue", "()C", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lNotChar);
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Short"));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lNotShort));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Short"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Short", "intValue", "()I", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lNotShort);
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new InsnNode(Opcodes.ARETURN));
        mn.maxLocals = 1;
        mn.maxStack = 3;
        return mn;
    }

    /**
     * Resolves and caches a MethodHandle for callId from encrypted vmCallMeta[] using MethodHandles.lookup().
     * Signature: (I)Ljava/lang/invoke/MethodHandle;
     */
    private static MethodNode buildResolveMhMethod(VmContext vm) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, vm.vmResolveMhMethod,
                "(I)Ljava/lang/invoke/MethodHandle;", null, new String[] { "java/lang/Throwable" });
        InsnList il = mn.instructions;
        String owner = vm.vault.owner();
        // Params: 0=callId
        // Locals: 1=cache, 2=mh, 3=meta, 4=ring, 5=base, 6=kind, 7=ownerStr, 8=nameStr, 9=descStr, 10=cl, 11=lk, 12=ownerCls, 13=mt

        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vmMhCacheField, "[Ljava/lang/invoke/MethodHandle;"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 1));
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        il.add(new InsnNode(Opcodes.AALOAD));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        LabelNode lMiss = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ALOAD, 2));
        il.add(new JumpInsnNode(Opcodes.IFNULL, lMiss));
        il.add(new VarInsnNode(Opcodes.ALOAD, 2));
        il.add(new InsnNode(Opcodes.ARETURN));

        il.add(lMiss);
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vmCallMetaField, "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 3));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vault.ringField(), "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 4));
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        vm.vault.pushRawInt(il, 6);
        il.add(new InsnNode(Opcodes.IMUL));
        il.add(new VarInsnNode(Opcodes.ISTORE, 5));

        // kind = meta[base] ^ ring[(base + 17) & 127]
        emitReadMeta(il, 3, 4, 5, 0);
        il.add(new VarInsnNode(Opcodes.ISTORE, 6));

        // ownerStr, nameStr, descStr
        emitReadMeta(il, 3, 4, 5, 1);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new VarInsnNode(Opcodes.ASTORE, 7));

        emitReadMeta(il, 3, 4, 5, 2);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new VarInsnNode(Opcodes.ASTORE, 8));

        emitReadMeta(il, 3, 4, 5, 3);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new VarInsnNode(Opcodes.ASTORE, 9));

        // cl = ThisClass.class.getClassLoader(); lk = MethodHandles.lookup();
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 10));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "lookup", "()Ljava/lang/invoke/MethodHandles$Lookup;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 11));

        LabelNode lStoreAndRet = new LabelNode();
        LabelNode lNotLookup = new LabelNode();
        LabelNode lNotForName = new LabelNode();

        // CALL_LOOKUP (9): return MethodHandles.constant(Lookup.class, lk)
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        vm.vault.pushRawInt(il, CALL_LOOKUP);
        il.add(new JumpInsnNode(Opcodes.IF_ICMPNE, lNotLookup));
        il.add(new LdcInsnNode(Type.getType("Ljava/lang/invoke/MethodHandles$Lookup;")));
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "constant",
                "(Ljava/lang/Class;Ljava/lang/Object;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        // CALL_FORNAME1 (10): insertArguments(Class.forName(String, boolean, ClassLoader), 1, Boolean.TRUE, cl)
        il.add(lNotLookup);
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        vm.vault.pushRawInt(il, CALL_FORNAME1);
        il.add(new JumpInsnNode(Opcodes.IF_ICMPNE, lNotForName));
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new LdcInsnNode(Type.getType("Ljava/lang/Class;")));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new LdcInsnNode(Type.getType("Ljava/lang/Class;")));
        il.add(new InsnNode(Opcodes.ICONST_3));
        il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Class"));
        il.add(new InsnNode(Opcodes.DUP)); il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new LdcInsnNode(Type.getType("Ljava/lang/String;"))); il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new InsnNode(Opcodes.DUP)); il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Boolean", "TYPE", "Ljava/lang/Class;")); il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new InsnNode(Opcodes.DUP)); il.add(new InsnNode(Opcodes.ICONST_2));
        il.add(new LdcInsnNode(Type.getType("Ljava/lang/ClassLoader;"))); il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodType", "methodType",
                "(Ljava/lang/Class;[Ljava/lang/Class;)Ljava/lang/invoke/MethodType;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findStatic",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new InsnNode(Opcodes.ICONST_2));
        il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Object"));
        il.add(new InsnNode(Opcodes.DUP)); il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Boolean", "TRUE", "Ljava/lang/Boolean;")); il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new InsnNode(Opcodes.DUP)); il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new VarInsnNode(Opcodes.ALOAD, 10)); il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "insertArguments",
                "(Ljava/lang/invoke/MethodHandle;I[Ljava/lang/Object;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        // General resolution: ownerCls = Class.forName(ownerStr, false, cl)
        il.add(lNotForName);
        il.add(new VarInsnNode(Opcodes.ALOAD, 7));
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ALOAD, 10));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 12));

        LabelNode lField = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        vm.vault.pushRawInt(il, CALL_GETSTATIC);
        il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, lField));

        // Method / constructor: mt = MethodType.fromMethodDescriptorString(descStr, cl)
        il.add(new VarInsnNode(Opcodes.ALOAD, 9));
        il.add(new VarInsnNode(Opcodes.ALOAD, 10));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodType", "fromMethodDescriptorString",
                "(Ljava/lang/String;Ljava/lang/ClassLoader;)Ljava/lang/invoke/MethodType;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13));

        LabelNode lStatic = new LabelNode();
        LabelNode lVirt = new LabelNode();
        LabelNode lSpec = new LabelNode();
        LabelNode lNew = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        il.add(new TableSwitchInsnNode(0, 4, lVirt, lStatic, lVirt, lVirt, lSpec, lNew));

        il.add(lStatic);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findStatic",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lVirt);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findVirtual",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lSpec);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findSpecial",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lNew);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findConstructor",
                "(Ljava/lang/Class;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        // Field getter/setter: fieldType = MethodType.fromMethodDescriptorString("()" + descStr, cl).returnType()
        il.add(lField);
        il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/StringBuilder"));
        il.add(new InsnNode(Opcodes.DUP));
        il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false));
        il.add(new IntInsnNode(Opcodes.BIPUSH, '('));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(C)Ljava/lang/StringBuilder;", false));
        il.add(new IntInsnNode(Opcodes.BIPUSH, ')'));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(C)Ljava/lang/StringBuilder;", false));
        il.add(new VarInsnNode(Opcodes.ALOAD, 9));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false));
        il.add(new VarInsnNode(Opcodes.ALOAD, 10));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodType", "fromMethodDescriptorString",
                "(Ljava/lang/String;Ljava/lang/ClassLoader;)Ljava/lang/invoke/MethodType;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodType", "returnType", "()Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // reuse slot 13 for Class<?> fieldType

        LabelNode lGetS = new LabelNode();
        LabelNode lPutS = new LabelNode();
        LabelNode lGetF = new LabelNode();
        LabelNode lPutF = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        il.add(new TableSwitchInsnNode(CALL_GETSTATIC, CALL_PUTFIELD, lGetS, lGetS, lPutS, lGetF, lPutF));

        il.add(lGetS);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findStaticGetter",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lPutS);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findStaticSetter",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lGetF);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findGetter",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lStoreAndRet));

        il.add(lPutF);
        il.add(new VarInsnNode(Opcodes.ALOAD, 11));
        il.add(new VarInsnNode(Opcodes.ALOAD, 12));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findSetter",
                "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));

        il.add(lStoreAndRet);
        // CRITICAL: force fixed arity so varargs methods (Method.invoke, Class.getDeclaredMethod,
        // Path.of, Files.isRegularFile) take exact descriptor args via invokeWithArguments!
        il.add(new VarInsnNode(Opcodes.ALOAD, 2));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandle", "asFixedArity",
                "()Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 2));
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        il.add(new VarInsnNode(Opcodes.ALOAD, 2));
        il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new VarInsnNode(Opcodes.ALOAD, 2));
        il.add(new InsnNode(Opcodes.ARETURN));
        mn.maxLocals = 14;
        mn.maxStack = 10;
        return mn;
    }

    private static void emitReadMeta(InsnList il, int metaSlot, int ringSlot, int baseSlot, int off) {
        il.add(new VarInsnNode(Opcodes.ALOAD, metaSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, baseSlot));
        if (off > 0) {
            il.add(new IntInsnNode(Opcodes.BIPUSH, off));
            il.add(new InsnNode(Opcodes.IADD));
        }
        il.add(new InsnNode(Opcodes.IALOAD));
        il.add(new VarInsnNode(Opcodes.ALOAD, ringSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, baseSlot));
        il.add(new IntInsnNode(Opcodes.BIPUSH, 17 + off));
        il.add(new InsnNode(Opcodes.IADD));
        il.add(new IntInsnNode(Opcodes.BIPUSH, 127));
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new InsnNode(Opcodes.IALOAD));
        il.add(new InsnNode(Opcodes.IXOR));
    }

    /** Emits code that decrypts code[pc++] -> pushes decrypted int onto stack. */
    private static void emitFetchWord(VmContext vm, InsnList il, int codeSlot, int ringSlot, int sboxSlot, int pcSlot, int tmpSlot) {
        // p = pc; pc = p + 1;
        // k = (p * mul) ^ seed ^ ring[p & 127];
        // sb = sbox[k & 255];
        // return code[p] ^ k ^ (sb << 11) ^ (ring[(p + sb) & 127] * 0x45D9F3B);
        il.add(new VarInsnNode(Opcodes.ILOAD, pcSlot));
        il.add(new IincInsnNode(pcSlot, 1));
        il.add(new VarInsnNode(Opcodes.ISTORE, tmpSlot)); // tmpSlot = p

        il.add(new VarInsnNode(Opcodes.ALOAD, codeSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, tmpSlot));
        il.add(new InsnNode(Opcodes.IALOAD));

        // compute k
        il.add(new VarInsnNode(Opcodes.ILOAD, tmpSlot));
        vm.vault.pushRawInt(il, vm.vmStreamMul);
        il.add(new InsnNode(Opcodes.IMUL));
        vm.vault.pushRawInt(il, vm.vmStreamSeed);
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new VarInsnNode(Opcodes.ALOAD, ringSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, tmpSlot));
        vm.vault.pushRawInt(il, 127);
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new InsnNode(Opcodes.IALOAD));
        il.add(new InsnNode(Opcodes.IXOR));
        // stack: [rawWord, k]
        il.add(new InsnNode(Opcodes.DUP));
        // compute sb = sbox[k & 255]
        il.add(new VarInsnNode(Opcodes.ALOAD, sboxSlot));
        il.add(new InsnNode(Opcodes.SWAP));
        vm.vault.pushRawInt(il, 255);
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new InsnNode(Opcodes.IALOAD));
        // stack: [rawWord, k, sb]
        il.add(new InsnNode(Opcodes.DUP));
        vm.vault.pushRawInt(il, 11);
        il.add(new InsnNode(Opcodes.ISHL));
        // stack: [rawWord, k, sb, sb<<11]
        il.add(new InsnNode(Opcodes.SWAP));
        // stack: [rawWord, k, sb<<11, sb]
        il.add(new VarInsnNode(Opcodes.ILOAD, tmpSlot));
        il.add(new InsnNode(Opcodes.IADD));
        vm.vault.pushRawInt(il, 127);
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new VarInsnNode(Opcodes.ALOAD, ringSlot));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new InsnNode(Opcodes.IALOAD));
        vm.vault.pushRawInt(il, 0x45D9F3B);
        il.add(new InsnNode(Opcodes.IMUL));
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new InsnNode(Opcodes.IXOR));
    }

    /**
     * Emits the randomized-ISA VM interpreter:
     * private static Object vmExec(int pc, int maxStack, int exOff, int exCnt, Object[] locals) throws Throwable
     */
    private static MethodNode buildVmExecMethod(VmContext vm) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, vm.vmExecMethod,
                "(IIII[Ljava/lang/Object;)Ljava/lang/Object;", null, new String[] { "java/lang/Throwable" });
        InsnList il = mn.instructions;
        String owner = vm.vault.owner();
        // Params: 0=pc, 1=maxStack, 2=exOff, 3=exCnt, 4=locals
        // Locals: 5=stack, 6=sp, 7=code, 8=ring, 9=sbox, 10=curPc, 11=tmpI, 12=op, 13=aObj, 14=bObj, 15=cObj, 16=i1, 17=i2, 18..19=l1, 20..21=l2, 22=tEx

        il.add(new VarInsnNode(Opcodes.ILOAD, 1));
        il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Object"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 5));
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ISTORE, 6));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vmCodeField, "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 7));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vault.ringField(), "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 8));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vault.sboxField(), "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 9));
        // Pre-initialize curPc (slot 10) BEFORE lLoop so exception handler lCatch always sees slot 10 as int!
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        il.add(new VarInsnNode(Opcodes.ISTORE, 10));

        LabelNode lLoop = new LabelNode();
        LabelNode lTryEnd = new LabelNode();
        LabelNode lCatch = new LabelNode();
        LabelNode lDefault = new LabelNode();
        LabelNode[] opLabels = new LabelNode[OP_COUNT];
        for (int i = 0; i < OP_COUNT; i++) opLabels[i] = new LabelNode();

        // Build physical-order TableSwitch labels: physOp -> logical handler label
        LabelNode[] physLabels = new LabelNode[OP_COUNT];
        for (int logical = 0; logical < OP_COUNT; logical++) {
            physLabels[vm.opMap[logical]] = opLabels[logical];
        }

        il.add(lLoop);
        // curPc = pc (used for exception table lookup if this instruction throws)
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        il.add(new VarInsnNode(Opcodes.ISTORE, 10));
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 12));
        il.add(new VarInsnNode(Opcodes.ILOAD, 12));
        il.add(new TableSwitchInsnNode(0, OP_COUNT - 1, lDefault, physLabels));

        // OP_CONST_I
        il.add(opLabels[OP_CONST_I]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CONST_L
        il.add(opLabels[OP_CONST_L]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new InsnNode(Opcodes.I2L));
        vm.vault.pushRawInt(il, 32);
        il.add(new InsnNode(Opcodes.LSHL));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new InsnNode(Opcodes.I2L));
        il.add(new LdcInsnNode(Long.valueOf(0xFFFFFFFFL)));
        il.add(new InsnNode(Opcodes.LAND));
        il.add(new InsnNode(Opcodes.LOR));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CONST_NULL
        il.add(opLabels[OP_CONST_NULL]);
        il.add(new InsnNode(Opcodes.ACONST_NULL));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CONST_STR
        il.add(opLabels[OP_CONST_STR]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        vm.vault.emitDecryptTableStringCall(il);
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CONST_CLS
        il.add(opLabels[OP_CONST_CLS]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_LOAD
        il.add(opLabels[OP_LOAD]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ALOAD, 4));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new InsnNode(Opcodes.AALOAD));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_STORE
        il.add(opLabels[OP_STORE]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitPop(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ASTORE, 13));
        il.add(new VarInsnNode(Opcodes.ALOAD, 4));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_POP
        il.add(opLabels[OP_POP]);
        il.add(new IincInsnNode(6, -1));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_DUP
        il.add(opLabels[OP_DUP]);
        il.add(new VarInsnNode(Opcodes.ALOAD, 5));
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new InsnNode(Opcodes.ISUB));
        il.add(new InsnNode(Opcodes.AALOAD));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_DUP_X1: [a, b] -> [b, a, b]
        il.add(opLabels[OP_DUP_X1]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14)); // b
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // a
        il.add(new VarInsnNode(Opcodes.ALOAD, 14)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 13)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 14)); emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_DUP_X2: [a, b, c] -> [c, a, b, c]
        il.add(opLabels[OP_DUP_X2]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 15)); // c
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14)); // b
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // a
        il.add(new VarInsnNode(Opcodes.ALOAD, 15)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 13)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 14)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 15)); emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_DUP2_CAT1: [a, b] -> [a, b, a, b]
        il.add(opLabels[OP_DUP2_CAT1]);
        il.add(new VarInsnNode(Opcodes.ALOAD, 5));
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        il.add(new InsnNode(Opcodes.ICONST_2));
        il.add(new InsnNode(Opcodes.ISUB));
        il.add(new InsnNode(Opcodes.AALOAD));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13));
        il.add(new VarInsnNode(Opcodes.ALOAD, 5));
        il.add(new VarInsnNode(Opcodes.ILOAD, 6));
        il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new InsnNode(Opcodes.ISUB));
        il.add(new InsnNode(Opcodes.AALOAD));
        il.add(new VarInsnNode(Opcodes.ASTORE, 14));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 14)); emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_SWAP
        il.add(opLabels[OP_SWAP]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14));
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 13));
        il.add(new VarInsnNode(Opcodes.ALOAD, 14)); emitPush(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 13)); emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ALU_I
        il.add(opLabels[OP_ALU_I]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // subOp
        LabelNode[] iAluLbl = new LabelNode[12];
        for (int k = 0; k < 12; k++) iAluLbl[k] = new LabelNode();
        LabelNode lIAluPush = new LabelNode();
        LabelNode lIAluBad = new LabelNode();
        // If subOp == 11 (NEG), pop 1 int; else pop b then a
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        vm.vault.pushRawInt(il, 11);
        il.add(new JumpInsnNode(Opcodes.IF_ICMPEQ, iAluLbl[11]));
        emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 17)); // b
        emitPopInt(il, 5, 6); // a on stack
        il.add(new VarInsnNode(Opcodes.ILOAD, 17)); // stack: [a, b]
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new TableSwitchInsnNode(0, 10, lIAluBad, Arrays.copyOf(iAluLbl, 11)));
        int[] iAluOps = { Opcodes.IADD, Opcodes.ISUB, Opcodes.IMUL, Opcodes.IDIV, Opcodes.IREM,
                Opcodes.IAND, Opcodes.IOR, Opcodes.IXOR, Opcodes.ISHL, Opcodes.ISHR, Opcodes.IUSHR };
        for (int k = 0; k < 11; k++) {
            il.add(iAluLbl[k]);
            il.add(new InsnNode(iAluOps[k]));
            il.add(new JumpInsnNode(Opcodes.GOTO, lIAluPush));
        }
        il.add(lIAluBad);
        il.add(new InsnNode(Opcodes.POP2));
        il.add(new JumpInsnNode(Opcodes.GOTO, lDefault));
        il.add(iAluLbl[11]);
        emitPopInt(il, 5, 6);
        il.add(new InsnNode(Opcodes.INEG));
        il.add(lIAluPush);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ALU_L
        il.add(opLabels[OP_ALU_L]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // subOp
        LabelNode[] lAluLbl = new LabelNode[13];
        for (int k = 0; k < 13; k++) lAluLbl[k] = new LabelNode();
        LabelNode lLAluPush = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new TableSwitchInsnNode(0, 12, lDefault, lAluLbl));
        int[] lBinOps = { Opcodes.LADD, Opcodes.LSUB, Opcodes.LMUL, Opcodes.LDIV, Opcodes.LREM, Opcodes.LAND, Opcodes.LOR, Opcodes.LXOR };
        for (int k = 0; k < 8; k++) {
            il.add(lAluLbl[k]);
            emitPopLong(il, 5, 6); il.add(new VarInsnNode(Opcodes.LSTORE, 20));
            emitPopLong(il, 5, 6); il.add(new VarInsnNode(Opcodes.LLOAD, 20));
            il.add(new InsnNode(lBinOps[k]));
            il.add(new JumpInsnNode(Opcodes.GOTO, lLAluPush));
        }
        int[] lShOps = { Opcodes.LSHL, Opcodes.LSHR, Opcodes.LUSHR };
        for (int k = 0; k < 3; k++) {
            il.add(lAluLbl[8 + k]);
            emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 17));
            emitPopLong(il, 5, 6); il.add(new VarInsnNode(Opcodes.ILOAD, 17));
            il.add(new InsnNode(lShOps[k]));
            il.add(new JumpInsnNode(Opcodes.GOTO, lLAluPush));
        }
        il.add(lAluLbl[11]); // LNEG
        emitPopLong(il, 5, 6);
        il.add(new InsnNode(Opcodes.LNEG));
        il.add(lLAluPush);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        il.add(lAluLbl[12]); // LCMP -> Integer
        emitPopLong(il, 5, 6); il.add(new VarInsnNode(Opcodes.LSTORE, 20));
        emitPopLong(il, 5, 6); il.add(new VarInsnNode(Opcodes.LLOAD, 20));
        il.add(new InsnNode(Opcodes.LCMP));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CONV: 0=I2L, 1=L2I, 2=I2B, 3=I2C, 4=I2S
        il.add(opLabels[OP_CONV]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        LabelNode[] cLbl = { new LabelNode(), new LabelNode(), new LabelNode(), new LabelNode(), new LabelNode() };
        il.add(new TableSwitchInsnNode(0, 4, lDefault, cLbl));
        il.add(cLbl[0]); emitPopInt(il, 5, 6); il.add(new InsnNode(Opcodes.I2L));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false));
        emitPush(il, 5, 6); il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        il.add(cLbl[1]); emitPopLong(il, 5, 6); il.add(new InsnNode(Opcodes.L2I));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6); il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        int[] i2Ops = { Opcodes.I2B, Opcodes.I2C, Opcodes.I2S };
        for (int k = 0; k < 3; k++) {
            il.add(cLbl[2 + k]); emitPopInt(il, 5, 6); il.add(new InsnNode(i2Ops[k]));
            il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
            emitPush(il, 5, 6); il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        }

        // OP_IINC
        il.add(opLabels[OP_IINC]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 17));
        il.add(new VarInsnNode(Opcodes.ALOAD, 4));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new VarInsnNode(Opcodes.ALOAD, 4));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new InsnNode(Opcodes.AALOAD));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
        il.add(new VarInsnNode(Opcodes.ILOAD, 17));
        il.add(new InsnNode(Opcodes.IADD));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ARR_NEW
        il.add(opLabels[OP_ARR_NEW]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 17)); // len
        LabelNode[] aLbl = new LabelNode[7];
        for (int k = 0; k < 7; k++) aLbl[k] = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new TableSwitchInsnNode(0, 6, lDefault, aLbl));
        int[] primT = { Opcodes.T_BYTE, Opcodes.T_INT, Opcodes.T_LONG, Opcodes.T_CHAR, Opcodes.T_BOOLEAN, Opcodes.T_SHORT };
        for (int k = 0; k < 6; k++) {
            il.add(aLbl[k]);
            il.add(new VarInsnNode(Opcodes.ILOAD, 17));
            il.add(new IntInsnNode(Opcodes.NEWARRAY, primT[k]));
            emitPush(il, 5, 6);
            il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        }
        il.add(aLbl[6]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ILOAD, 17));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/reflect/Array", "newInstance",
                "(Ljava/lang/Class;I)Ljava/lang/Object;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ARR_LEN
        il.add(opLabels[OP_ARR_LEN]);
        emitPop(il, 5, 6);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/reflect/Array", "getLength", "(Ljava/lang/Object;)I", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ARR_GET
        il.add(opLabels[OP_ARR_GET]);
        emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitPop(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/reflect/Array", "get", "(Ljava/lang/Object;I)Ljava/lang/Object;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, vm.vmNormRetMethod, "(Ljava/lang/Object;)Ljava/lang/Object;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_ARR_SET
        il.add(opLabels[OP_ARR_SET]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14)); // val
        emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // idx
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // arr
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new VarInsnNode(Opcodes.ALOAD, 14));
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getComponentType", "()Ljava/lang/Class;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, vm.vmCoerceArgMethod,
                "(Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/reflect/Array", "set", "(Ljava/lang/Object;ILjava/lang/Object;)V", false));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_JMP
        il.add(opLabels[OP_JMP]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 0));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_BRANCH
        il.add(opLabels[OP_BRANCH]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // cond
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 17)); // targetPc
        LabelNode[] bLbl = new LabelNode[16];
        for (int k = 0; k < 16; k++) bLbl[k] = new LabelNode();
        LabelNode lTakeBr = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new TableSwitchInsnNode(0, 15, lDefault, bLbl));
        int[] brZ = { Opcodes.IFEQ, Opcodes.IFNE, Opcodes.IFLT, Opcodes.IFGE, Opcodes.IFGT, Opcodes.IFLE };
        for (int k = 0; k < 6; k++) {
            il.add(bLbl[k]);
            emitPopInt(il, 5, 6);
            il.add(new JumpInsnNode(brZ[k], lTakeBr));
            il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        }
        int[] brCmp = { Opcodes.IF_ICMPEQ, Opcodes.IF_ICMPNE, Opcodes.IF_ICMPLT, Opcodes.IF_ICMPGE, Opcodes.IF_ICMPGT, Opcodes.IF_ICMPLE };
        for (int k = 0; k < 6; k++) {
            il.add(bLbl[6 + k]);
            emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ISTORE, 11));
            emitPopInt(il, 5, 6); il.add(new VarInsnNode(Opcodes.ILOAD, 11));
            il.add(new JumpInsnNode(brCmp[k], lTakeBr));
            il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        }
        il.add(bLbl[12]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14));
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ALOAD, 14));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPEQ, lTakeBr));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        il.add(bLbl[13]);
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ASTORE, 14));
        emitPop(il, 5, 6); il.add(new VarInsnNode(Opcodes.ALOAD, 14));
        il.add(new JumpInsnNode(Opcodes.IF_ACMPNE, lTakeBr));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        il.add(bLbl[14]);
        emitPop(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.IFNULL, lTakeBr));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        il.add(bLbl[15]);
        emitPop(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.IFNONNULL, lTakeBr));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        il.add(lTakeBr);
        il.add(new VarInsnNode(Opcodes.ILOAD, 17));
        il.add(new VarInsnNode(Opcodes.ISTORE, 0));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_TYPE_OP: sub(0=INSTANCEOF, 1=CHECKCAST), strId
        il.add(opLabels[OP_TYPE_OP]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 16));
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // targetCls
        LabelNode lCast = new LabelNode();
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new JumpInsnNode(Opcodes.IFNE, lCast));
        emitPop(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "isInstance", "(Ljava/lang/Object;)Z", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));
        il.add(lCast);
        emitPop(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 13));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "cast", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_CALL: callId -> resolve cached MethodHandle, pop & coerce args, invokeWithArguments, normalize & push ret
        il.add(opLabels[OP_CALL]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11);
        il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // callId
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vmCallMetaField, "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // meta[]
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        vm.vault.pushRawInt(il, 6);
        il.add(new InsnNode(Opcodes.IMUL));
        il.add(new VarInsnNode(Opcodes.ISTORE, 17)); // base = callId * 6

        // argc = meta[base+4] ^ ring[(base+21) & 127]
        emitReadMeta(il, 13, 8, 17, 4);
        il.add(new VarInsnNode(Opcodes.ISTORE, 11)); // argc
        // mh = resolveMh(callId)
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, vm.vmResolveMhMethod, "(I)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 14)); // mh
        // Object[] args = new Object[argc]
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Object"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 15)); // args
        // for (int k = argc - 1; k >= 0; k--) args[k] = coerceArg(pop(), mh.type().parameterType(k));
        LabelNode lArgLoop = new LabelNode();
        LabelNode lArgDone = new LabelNode();
        il.add(new IincInsnNode(11, -1));
        il.add(lArgLoop);
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        il.add(new JumpInsnNode(Opcodes.IFLT, lArgDone));
        il.add(new VarInsnNode(Opcodes.ALOAD, 15));
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        emitPop(il, 5, 6);
        il.add(new VarInsnNode(Opcodes.ALOAD, 14));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/invoke/MethodHandle"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandle", "type", "()Ljava/lang/invoke/MethodType;", false));
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodType", "parameterType", "(I)Ljava/lang/Class;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, vm.vmCoerceArgMethod,
                "(Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;", false));
        il.add(new InsnNode(Opcodes.AASTORE));
        il.add(new IincInsnNode(11, -1));
        il.add(new JumpInsnNode(Opcodes.GOTO, lArgLoop));

        il.add(lArgDone);
        il.add(new VarInsnNode(Opcodes.ALOAD, 14));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/invoke/MethodHandle"));
        il.add(new VarInsnNode(Opcodes.ALOAD, 15));
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "[Ljava/lang/Object;"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandle", "invokeWithArguments",
                "([Ljava/lang/Object;)Ljava/lang/Object;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 15)); // res
        // hasReturn = meta[base+5] ^ ring[(base+22) & 127]
        emitReadMeta(il, 13, 8, 17, 5);
        il.add(new JumpInsnNode(Opcodes.IFEQ, lLoop));
        il.add(new VarInsnNode(Opcodes.ALOAD, 15));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, vm.vmNormRetMethod, "(Ljava/lang/Object;)Ljava/lang/Object;", false));
        emitPush(il, 5, 6);
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // OP_THROW
        il.add(opLabels[OP_THROW]);
        emitPop(il, 5, 6);
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Throwable"));
        il.add(new InsnNode(Opcodes.ATHROW));

        // OP_RET
        il.add(opLabels[OP_RET]);
        emitPop(il, 5, 6);
        il.add(new InsnNode(Opcodes.ARETURN));

        // OP_RET_VOID
        il.add(opLabels[OP_RET_VOID]);
        il.add(new InsnNode(Opcodes.ACONST_NULL));
        il.add(new InsnNode(Opcodes.ARETURN));

        // OP_OPAQUE_TRAP: number-theoretic opaque predicate (((salt * (salt + 1)) & 1) != 0) -> ALWAYS false!
        il.add(opLabels[OP_OPAQUE_TRAP]);
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // fakeTargetPc
        emitFetchWord(vm, il, 7, 8, 9, 0, 11); il.add(new VarInsnNode(Opcodes.ISTORE, 17)); // salt
        il.add(new VarInsnNode(Opcodes.ILOAD, 17));
        il.add(new VarInsnNode(Opcodes.ILOAD, 17));
        il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new InsnNode(Opcodes.IADD));
        il.add(new InsnNode(Opcodes.IMUL));
        il.add(new InsnNode(Opcodes.ICONST_1));
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lLoop));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new VarInsnNode(Opcodes.ISTORE, 0));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        // Default illegal opcode
        il.add(lDefault);
        il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/IllegalStateException"));
        il.add(new InsnNode(Opcodes.DUP));
        il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "()V", false));
        il.add(new InsnNode(Opcodes.ATHROW));
        il.add(lTryEnd);

        // VM Exception Dispatcher: catches Throwable thrown inside [lLoop, lTryEnd) and matches encrypted vmExTable
        il.add(lCatch);
        il.add(new VarInsnNode(Opcodes.ASTORE, 22)); // tEx
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, owner, vm.vmExField, "[I"));
        il.add(new VarInsnNode(Opcodes.ASTORE, 13)); // exTab
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ISTORE, 16)); // k = 0
        LabelNode lExLoop = new LabelNode();
        LabelNode lExNext = new LabelNode();
        LabelNode lExRethrow = new LabelNode();
        LabelNode lExMatch = new LabelNode();

        il.add(lExLoop);
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new VarInsnNode(Opcodes.ILOAD, 3)); // exCnt
        il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, lExRethrow));
        // base = exOff + k * 4
        il.add(new VarInsnNode(Opcodes.ILOAD, 2));
        il.add(new VarInsnNode(Opcodes.ILOAD, 16));
        il.add(new InsnNode(Opcodes.ICONST_2));
        il.add(new InsnNode(Opcodes.ISHL));
        il.add(new InsnNode(Opcodes.IADD));
        il.add(new VarInsnNode(Opcodes.ISTORE, 17));
        // startPc = exTab[base] ^ ring[base & 127]
        emitReadEx(il, 13, 8, 17, 0);
        il.add(new VarInsnNode(Opcodes.ILOAD, 10)); // curPc
        il.add(new JumpInsnNode(Opcodes.IF_ICMPGT, lExNext)); // if startPc > curPc -> skip
        // endPc = exTab[base+1] ^ ring[(base+1) & 127]
        il.add(new VarInsnNode(Opcodes.ILOAD, 10)); // curPc
        emitReadEx(il, 13, 8, 17, 1);
        il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, lExNext)); // if curPc >= endPc -> skip
        // exClsId = exTab[base+3] ^ ring[(base+3) & 127]
        emitReadEx(il, 13, 8, 17, 3);
        il.add(new VarInsnNode(Opcodes.ISTORE, 11));
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        il.add(new JumpInsnNode(Opcodes.IFLT, lExMatch)); // -1 == catch-all (finally/Throwable)
        il.add(new VarInsnNode(Opcodes.ILOAD, 11));
        vm.vault.emitDecryptTableStringCall(il);
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new LdcInsnNode(Type.getObjectType(owner)));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName",
                "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ALOAD, 22));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "isInstance", "(Ljava/lang/Object;)Z", false));
        il.add(new JumpInsnNode(Opcodes.IFEQ, lExNext));

        il.add(lExMatch);
        // Reset stack, push tEx, jump to handlerPc
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ISTORE, 6));
        il.add(new VarInsnNode(Opcodes.ALOAD, 22));
        emitPush(il, 5, 6);
        emitReadEx(il, 13, 8, 17, 2);
        il.add(new VarInsnNode(Opcodes.ISTORE, 0));
        il.add(new JumpInsnNode(Opcodes.GOTO, lLoop));

        il.add(lExNext);
        il.add(new IincInsnNode(16, 1));
        il.add(new JumpInsnNode(Opcodes.GOTO, lExLoop));

        il.add(lExRethrow);
        il.add(new VarInsnNode(Opcodes.ALOAD, 22));
        il.add(new InsnNode(Opcodes.ATHROW));

        mn.tryCatchBlocks = new ArrayList<>();
        mn.tryCatchBlocks.add(new TryCatchBlockNode(lLoop, lTryEnd, lCatch, "java/lang/Throwable"));
        mn.maxLocals = 23;
        mn.maxStack = 10;
        return mn;
    }

    private static void emitReadEx(InsnList il, int exSlot, int ringSlot, int baseSlot, int off) {
        il.add(new VarInsnNode(Opcodes.ALOAD, exSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, baseSlot));
        if (off > 0) {
            il.add(new IntInsnNode(Opcodes.BIPUSH, off));
            il.add(new InsnNode(Opcodes.IADD));
        }
        il.add(new InsnNode(Opcodes.IALOAD));
        il.add(new VarInsnNode(Opcodes.ALOAD, ringSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, baseSlot));
        if (off > 0) {
            il.add(new IntInsnNode(Opcodes.BIPUSH, off));
            il.add(new InsnNode(Opcodes.IADD));
        }
        il.add(new IntInsnNode(Opcodes.BIPUSH, 127));
        il.add(new InsnNode(Opcodes.IAND));
        il.add(new InsnNode(Opcodes.IALOAD));
        il.add(new InsnNode(Opcodes.IXOR));
    }

    private static void emitPush(InsnList il, int stackSlot, int spSlot) {
        // Expects value on top of JVM stack -> stack[sp++] = val
        il.add(new VarInsnNode(Opcodes.ALOAD, stackSlot));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new VarInsnNode(Opcodes.ILOAD, spSlot));
        il.add(new IincInsnNode(spSlot, 1));
        il.add(new InsnNode(Opcodes.SWAP));
        il.add(new InsnNode(Opcodes.AASTORE));
    }

    private static void emitPop(InsnList il, int stackSlot, int spSlot) {
        il.add(new IincInsnNode(spSlot, -1));
        il.add(new VarInsnNode(Opcodes.ALOAD, stackSlot));
        il.add(new VarInsnNode(Opcodes.ILOAD, spSlot));
        il.add(new InsnNode(Opcodes.AALOAD));
    }

    private static void emitPopInt(InsnList il, int stackSlot, int spSlot) {
        emitPop(il, stackSlot, spSlot);
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
    }

    private static void emitPopLong(InsnList il, int stackSlot, int spSlot) {
        emitPop(il, stackSlot, spSlot);
        il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Long"));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Long", "longValue", "()J", false));
    }
}
