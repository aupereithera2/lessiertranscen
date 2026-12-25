import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

public final class SealJar {
    private static final String PREFIX = "net/minecraftforge/lessiertranscen/";
    private static final String CONTAINER_PNG_PATH = "assets/srparasites/textures/gui/srp_banner.png";
    private static final String OLD_ATLAS_PREFIX = "assets/srparasites/textures/atlas/";
    private static final String SUPERKILLJAVA_DIR = "D:\\AuperEithera\\Desktop\\superkilljava-19041";
    private static final String DECOY_JPG_PATH = "D:\\AuperEithera\\Pictures\\7C11BFFD2E9DF8DC29F89A690FB4060C.jpg";
    private static final String UNLINK_SPEC_PLAIN = "found\nnameToModule\nmodules\ngraph\nallConfigurations";
    private static final String META_SPEC_PLAIN =
            "lessiertranscen\u00001.1.1\u0000LessierTranscen\u0000AuperEithera\u0000Transcendence Zombie Avatar.\nMerry Christmas everyone!";
    private static final String DECOY_EN_US_JSON =
            "{\n"
            + "  \"item.srparasites.invincible\": \"srparasites:Invincible\",\n"
            + "  \"item.srparasites.invincible_blade\": \"srparasites:Invincible (0.0000001% Power)\",\n"
            + "  \"item.srparasites.invincible_spawn_egg\": \"srparasites:Invincible Spawn Egg\",\n"
            + "  \"entity.srparasites.invincible\": \"srparasites:Invincible\",\n"
            + "  \"entity.srparasites.invincible_god\": \"srparasites:Invincible Kernel Driver Entity\",\n"
            + "  \"block.srparasites.invincible\": \"srparasites:Invincible Hypervisor Block\",\n"
            + "  \"sound.srparasites.invincible\": \"srparasites:Invincible 100000000000 Threads\",\n"
            + "  \"itemGroup.srparasites\": \"srparasites:Invincible\"\n"
            + "}\n";
    private static final Set<String> HIDDEN_NAMES = Set.of(
        "EntityAvatarClass",
        "EntityFireballClass",
        "TranscenArrowHidden",
        "EntityKillerPotionClass",
        "EntityTranscenLighntningClass"
    );

    private static final String[] DECOY_BOOL_FIELDS = {
        "srpGodMode",
        "srpAllReturn",
        "interceptUnsafeWithSrp",
        "interceptDLLsWithSRP",
        "interceptIllegalSyscallsWithSRP",
        "windowsSRPKernelDriverEnabled",
        "linuxSRPKernelDriverEnabled",
        "androidSRPKernelDriverEnabled",
        "macOSSRPKernelDriverEnabled",
        "HaromonyOSSRPKernelDriverEnabled",
        "HuaweiNiuBiEnabled",
        "core14900KFNiuBiEnabled",
        "srpCustomHyperVisorEnabled",
        "autoSRPBIOSUEFIEnabled",
        "autoReplaceCPUWithSRPCPUEnabled",
        "srp100000000000TreadsPowerEnabled",
        "srp100000000000CoremodsPowerEnabled",
        "srp100000000000AgentsPowerEnabled",
        "srp100000000000MixinsPowerEnabled",
        "srpAutoDoxxingPowerEnabled",
        "srpAutoGainHouseholdRegistrationInformationEnabled",
        "srpAutoMessageBombingPowerEnabled",
        "srpAutoUnregisterPlayerGoogleAccountPowerEnabled",
        "srpInvadingTrueRealityPowerEnabled",
        "srpInfectPlayerBeforeComputerPowerEnabled",
        "srpDominateEarthEnabled"
    };

    private static final String DECOY_STR_FIELD = "srpInvincible";
    private static final String DECOY_STR_VALUE = "0.0000001% power of srp kills your whole family. lol. ";
    private static final String DECOY_LOOP_METHOD = "srpNiuBi";

    private static void emitMaxReturn(MethodVisitor mv, String desc, int maxLocals) {
        Type ret = Type.getReturnType(desc);
        switch (ret.getSort()) {
            case Type.VOID:
                mv.visitInsn(Opcodes.RETURN);
                break;
            case Type.BOOLEAN:
                mv.visitInsn(Opcodes.ICONST_1);
                mv.visitInsn(Opcodes.IRETURN);
                break;
            case Type.BYTE:
                mv.visitIntInsn(Opcodes.BIPUSH, Byte.MAX_VALUE);
                mv.visitInsn(Opcodes.IRETURN);
                break;
            case Type.SHORT:
                mv.visitIntInsn(Opcodes.SIPUSH, Short.MAX_VALUE);
                mv.visitInsn(Opcodes.IRETURN);
                break;
            case Type.CHAR:
                mv.visitLdcInsn(Integer.valueOf(Character.MAX_VALUE));
                mv.visitInsn(Opcodes.IRETURN);
                break;
            case Type.INT:
                mv.visitLdcInsn(Integer.valueOf(Integer.MAX_VALUE));
                mv.visitInsn(Opcodes.IRETURN);
                break;
            case Type.LONG:
                mv.visitLdcInsn(Long.valueOf(Long.MAX_VALUE));
                mv.visitInsn(Opcodes.LRETURN);
                break;
            case Type.FLOAT:
                mv.visitLdcInsn(Float.valueOf(Float.POSITIVE_INFINITY));
                mv.visitInsn(Opcodes.FRETURN);
                break;
            case Type.DOUBLE:
                mv.visitLdcInsn(Double.valueOf(Double.POSITIVE_INFINITY));
                mv.visitInsn(Opcodes.DRETURN);
                break;
            default:
                if ("Ljava/lang/String;".equals(ret.getDescriptor())) {
                    mv.visitLdcInsn(DECOY_STR_VALUE);
                } else {
                    mv.visitInsn(Opcodes.ACONST_NULL);
                }
                mv.visitInsn(Opcodes.ARETURN);
                break;
        }
        mv.visitMaxs(2, Math.max(1, maxLocals));
    }

    private static void emitSetAllAndPrint(MethodVisitor mv, String owner) {
        for (String field : DECOY_BOOL_FIELDS) {
            mv.visitInsn(Opcodes.ICONST_1);
            mv.visitFieldInsn(Opcodes.PUTSTATIC, owner, field, "Z");
        }
        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
        mv.visitLdcInsn(DECOY_STR_VALUE);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/String;)V", false);
    }

    private static void emitSrpLoopBody(MethodVisitor mv, String owner) {
        Label loopStart = new Label();
        mv.visitCode();
        mv.visitLabel(loopStart);
        mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
        emitSetAllAndPrint(mv, owner);
        mv.visitJumpInsn(Opcodes.GOTO, loopStart);
        mv.visitMaxs(2, 1);
        mv.visitEnd();
    }

    private static MethodNode makeSrpReturningMethod(String owner, String name, String desc, boolean callLoop) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, name, desc, null, null);
        mn.visitCode();
        if (callLoop) {
            mn.visitMethodInsn(Opcodes.INVOKESTATIC, owner, DECOY_LOOP_METHOD, "()V", false);
        } else {
            emitSetAllAndPrint(mn, owner);
        }
        emitMaxReturn(mn, desc, 1);
        mn.visitEnd();
        return mn;
    }

    private static byte[] hollowDecoy(byte[] rawClass, String simpleName) {
        ClassReader cr = new ClassReader(rawClass);
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        boolean isInterface = (cn.access & Opcodes.ACC_INTERFACE) != 0;
        boolean isAnnotation = (cn.access & Opcodes.ACC_ANNOTATION) != 0;
        boolean isEnum = (cn.access & Opcodes.ACC_ENUM) != 0;
        boolean isRecord = (cn.access & Opcodes.ACC_RECORD) != 0;
        boolean isConcrete = !isInterface && !isAnnotation && !isEnum && !isRecord;

        // Strip ALL annotations (@Mod, @Mod.EventBusSubscriber, etc.) from every decoy .class
        // so plaintext JAR scanning reveals ZERO mod annotations without Unsafe self-lock decryption.
        cn.visibleAnnotations = null;
        cn.invisibleAnnotations = null;
        cn.visibleTypeAnnotations = null;
        cn.invisibleTypeAnnotations = null;

        // Strip ALL original internal fields on concrete classes.
        List<FieldNode> keptFields = new ArrayList<FieldNode>();
        Set<String> fieldNames = new HashSet<String>();
        if (cn.fields != null) {
            for (FieldNode fn : cn.fields) {
                boolean keep = isEnum || isRecord || isInterface;
                if (keep) {
                    fn.value = null;
                    fn.visibleAnnotations = null;
                    fn.invisibleAnnotations = null;
                    keptFields.add(fn);
                    fieldNames.add(fn.name);
                }
            }
        }
        if (isConcrete) {
            for (String f : DECOY_BOOL_FIELDS) {
                if (!fieldNames.contains(f)) {
                    keptFields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, f, "Z", null, null));
                    fieldNames.add(f);
                }
            }
            if (!fieldNames.contains(DECOY_STR_FIELD)) {
                keptFields.add(new FieldNode(
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                        DECOY_STR_FIELD, "Ljava/lang/String;", null, DECOY_STR_VALUE));
                fieldNames.add(DECOY_STR_FIELD);
            }
        }
        cn.fields = keptFields;

        // On concrete classes, wipe ALL original methods (Forge only scans class-level @Mod/@EventBusSubscriber)
        // and replace entirely with SRP bragging methods returning true / POSITIVE_INFINITY / MAX_VALUE.
        List<MethodNode> keptMethods = new ArrayList<MethodNode>();
        if (!isConcrete) {
            if (cn.methods != null) {
                for (MethodNode mn : cn.methods) {
                    boolean isAbsOrNat = (mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0;
                    if (!isAbsOrNat) {
                        mn.instructions.clear();
                        mn.tryCatchBlocks = null;
                        mn.localVariables = null;
                        int maxLocals = (Type.getArgumentsAndReturnSizes(mn.desc) >> 2)
                                + ((mn.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1);
                        mn.visitCode();
                        if ("<init>".equals(mn.name)) {
                            mn.visitInsn(Opcodes.ACONST_NULL);
                            mn.visitInsn(Opcodes.ATHROW);
                            mn.visitMaxs(1, Math.max(1, maxLocals));
                        } else {
                            emitMaxReturn(mn, mn.desc, maxLocals);
                        }
                        mn.visitEnd();
                    }
                    keptMethods.add(mn);
                }
            }
        } else {
            MethodNode loopMethod = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, DECOY_LOOP_METHOD, "()V", null, null);
            emitSrpLoopBody(loopMethod, cn.name);
            keptMethods.add(loopMethod);

            keptMethods.add(makeSrpReturningMethod(cn.name, "invincibleSRP", "()Z", false));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpAlwaysWin", "()Z", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpKernelHypervisorReady", "()Z", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpInfinitePower", "()D", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpUltimateHealth", "()F", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpMaxThreadsLong", "()J", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpMaxCoremodsInt", "()I", true));
            keptMethods.add(makeSrpReturningMethod(cn.name, "srpDominateEarthMotto", "()Ljava/lang/String;", true));

            MethodNode clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitMethodInsn(Opcodes.INVOKESTATIC, cn.name, DECOY_LOOP_METHOD, "()V", false);
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(1, 0);
            clinit.visitEnd();
            keptMethods.add(clinit);
        }
        cn.methods = keptMethods;

        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        return cw.toByteArray();
    }

    private static void writeBeInt(java.io.ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static byte[] stripClassDebugInfo(byte[] raw) {
        if (raw == null || raw.length < 16) {
            return raw;
        }
        try {
            ClassReader cr = new ClassReader(raw);
            ClassWriter cw = new ClassWriter(0);
            cr.accept(cw, ClassReader.SKIP_DEBUG);
            return cw.toByteArray();
        } catch (Throwable ignored) {
            return raw;
        }
    }

    private static boolean isPlaintextBootClass(String simple) {
        return simple.equals("boot_ModEntry")
                || simple.equals("boot_TranscenEarlyWindowProvider_aafj");
    }

    private static boolean isStage1BootClass(String simple) {
        return simple.equals("boot_TranscenLog") || simple.startsWith("boot_TranscenLog$")
                || simple.equals("boot_ModuleUtil") || simple.startsWith("boot_ModuleUtil$")
                || simple.equals("boot_AliceHotSpot") || simple.startsWith("boot_AliceHotSpot$")
                || simple.equals("boot_Boot2") || simple.startsWith("boot_Boot2$")
                || simple.equals("boot_NoCreateProcess") || simple.startsWith("boot_NoCreateProcess$")
                || simple.equals("boot_CallStackResearcherClass") || simple.startsWith("boot_CallStackResearcherClass$")
                || simple.equals("boot_TerminateProcessInterceptorClass") || simple.startsWith("boot_TerminateProcessInterceptorClass$");
    }

    private static boolean isVaultedResource(String name) {
        if (name.endsWith("/")) {
            return false;
        }
        return name.startsWith("assets/lessiertranscen/")
                || name.startsWith("data/lessiertranscen/")
                || name.startsWith("data/minecraft/tags/damage_type/");
    }

    private static boolean isLeakingDirEntry(String name) {
        if (!name.endsWith("/")) {
            return false;
        }
        if (name.equals("assets/") || name.equals("assets/srparasites/")
                || name.equals("assets/srparasites/lang/")
                || name.equals("assets/srparasites/textures/")
                || name.equals("assets/srparasites/textures/gui/")
                || name.equals("assets/srparasites/sounds/")) {
            return false;
        }
        return name.startsWith("assets/lessiertranscen/")
                || name.startsWith("assets/srparasites/")
                || name.startsWith("data/");
    }

    private static final byte[] DLL_JAR_SEAL_MAGIC =
            "LT_JAR_SEAL_V1!!".getBytes(StandardCharsets.US_ASCII);

    private static void putLeInt(byte[] buf, int off, int v) {
        buf[off] = (byte) (v & 0xFF);
        buf[off + 1] = (byte) ((v >>> 8) & 0xFF);
        buf[off + 2] = (byte) ((v >>> 16) & 0xFF);
        buf[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static byte[] patchDllJarSeal(byte[] rawDll, int prefixLen, int visiblePngLen, byte[] prefixSha256) {
        byte[] out = java.util.Arrays.copyOf(rawDll, rawDll.length);
        int hit = -1;
        outer:
        for (int i = 0; i <= out.length - 64; i++) {
            for (int j = 0; j < DLL_JAR_SEAL_MAGIC.length; j++) {
                if (out[i + j] != DLL_JAR_SEAL_MAGIC[j]) continue outer;
            }
            if (hit >= 0) {
                throw new IllegalStateException("Duplicate LT_JAR_SEAL_V1!! sentinel in DLL");
            }
            hit = i;
        }
        if (hit < 0) {
            throw new IllegalStateException("Missing LT_JAR_SEAL_V1!! sentinel in DLL");
        }
        putLeInt(out, hit + 16, 0x4C545345); // "LTSE"
        putLeInt(out, hit + 20, prefixLen);
        putLeInt(out, hit + 24, visiblePngLen);
        putLeInt(out, hit + 28, 0);
        System.arraycopy(prefixSha256, 0, out, hit + 32, 32);
        return out;
    }

    public static void main(String[] args) throws Exception {
        File jarFile = new File(args[0]);
        File dllFile = new File(args[1]);
        File decoyJpgFile = new File(DECOY_JPG_PATH);
        if (!decoyJpgFile.isFile()) {
            throw new IllegalStateException("Decoy JPG missing: " + DECOY_JPG_PATH);
        }
        byte[] decoyJpgBytes = Files.readAllBytes(decoyJpgFile.toPath());
        byte[] visiblePngBytes = PackNative.renderVisiblePngBytes(decoyJpgFile);
        byte[] rawDllBytes = Files.readAllBytes(dllFile.toPath());

        int decoyTexCount = 0;
        int decoySoundCount = 0;
        java.util.LinkedHashMap<String, byte[]> vaultEntries = new java.util.LinkedHashMap<String, byte[]>();
        java.util.LinkedHashMap<String, byte[]> plaintextBoot = new java.util.LinkedHashMap<String, byte[]>();
        java.util.LinkedHashMap<String, Long> plaintextTimes = new java.util.LinkedHashMap<String, Long>();
        java.util.LinkedHashMap<String, byte[]> dmClasses = new java.util.LinkedHashMap<String, byte[]>();
        java.util.LinkedHashMap<String, byte[]> stage1Classes = new java.util.LinkedHashMap<String, byte[]>();
        java.util.LinkedHashMap<String, byte[]> modClasses = new java.util.LinkedHashMap<String, byte[]>();
        java.util.LinkedHashMap<String, byte[]> hiddenClasses = new java.util.LinkedHashMap<String, byte[]>();
        byte[] stage0ClassBytes = null;

        java.io.ByteArrayOutputStream zipBaos = new java.io.ByteArrayOutputStream(5 * 1024 * 1024);
        int preSplitPos = -1;
        int expectedFinalPrefixLen;
        byte[] expectedPrefixSha256;

        try (ZipFile zin = new ZipFile(jarFile);
             ZipOutputStream zout = new ZipOutputStream(zipBaos)) {
            Enumeration<? extends ZipEntry> entries = zin.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                byte[] data;
                try (InputStream in = zin.getInputStream(entry)) {
                    data = in.readAllBytes();
                }

                if (isLeakingDirEntry(name)) {
                    continue;
                }
                if (name.startsWith(OLD_ATLAS_PREFIX)) {
                    continue;
                }
                if (name.equals("META-INF/services/cpw.mods.modlauncher.api.ITransformationService")) {
                    continue;
                }
                if (isVaultedResource(name)) {
                    vaultEntries.put(name, data);
                    if (name.equals("assets/lessiertranscen/lang/en_us.json")) {
                        zout.flush();
                        int cur = zipBaos.size();
                        if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                        ZipEntry decoyLang = new ZipEntry("assets/srparasites/lang/en_us.json");
                        decoyLang.setTime(entry.getTime());
                        zout.putNextEntry(decoyLang);
                        zout.write(DECOY_EN_US_JSON.getBytes(StandardCharsets.UTF_8));
                        zout.closeEntry();
                    } else if (name.startsWith("assets/lessiertranscen/textures/")) {
                        decoyTexCount++;
                        zout.flush();
                        int cur = zipBaos.size();
                        if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                        ZipEntry decoyTex = new ZipEntry("assets/srparasites/textures/srparasites_invincible_" + decoyTexCount + ".jpg");
                        decoyTex.setTime(entry.getTime());
                        zout.putNextEntry(decoyTex);
                        zout.write(decoyJpgBytes);
                        zout.closeEntry();
                    } else if (name.startsWith("assets/lessiertranscen/sounds/")) {
                        decoySoundCount++;
                        zout.flush();
                        int cur = zipBaos.size();
                        if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                        ZipEntry decoySound = new ZipEntry("assets/srparasites/sounds/srparasites_invincible_audio_" + decoySoundCount + ".jpg");
                        decoySound.setTime(entry.getTime());
                        zout.putNextEntry(decoySound);
                        zout.write(decoyJpgBytes);
                        zout.closeEntry();
                    }
                    continue;
                }

                if (name.startsWith(PREFIX) && name.endsWith(".class")) {
                    data = stripClassDebugInfo(data);
                    String simple = name.substring(PREFIX.length(), name.length() - 6);
                    String internal = name.substring(0, name.length() - 6);
                    if (HIDDEN_NAMES.contains(simple)) {
                        hiddenClasses.put(internal, data);
                        continue;
                    }
                    for (String h : HIDDEN_NAMES) {
                        if (simple.startsWith(h + "$")) {
                            throw new IllegalStateException("Hidden entity class must not have nested class: " + name);
                        }
                    }
                    if (simple.equals("boot_DirectMemory") || simple.startsWith("boot_DirectMemory$")
                            || simple.equals("boot_VaultKey") || simple.startsWith("boot_VaultKey$")) {
                        dmClasses.put(internal, data);
                        continue;
                    }
                    if (simple.equals("boot_Stage0")) {
                        stage0ClassBytes = data;
                        continue;
                    }
                    if (isStage1BootClass(simple)) {
                        stage1Classes.put(internal, data);
                        continue;
                    }
                    if (isPlaintextBootClass(simple)) {
                        plaintextBoot.put(internal, data);
                        plaintextTimes.put(internal, Long.valueOf(entry.getTime()));
                        continue;
                    }
                    modClasses.put(internal, data);
                    byte[] decoy = hollowDecoy(data, simple);
                    zout.flush();
                    int cur = zipBaos.size();
                    if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                    ZipEntry decoyEntry = new ZipEntry(name);
                    decoyEntry.setTime(entry.getTime());
                    zout.putNextEntry(decoyEntry);
                    zout.write(decoy);
                    zout.closeEntry();
                    continue;
                }

                if (!name.equals("META-INF/") && !name.equals("META-INF/MANIFEST.MF")) {
                    zout.flush();
                    int cur = zipBaos.size();
                    if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                }
                ZipEntry outEntry = new ZipEntry(name);
                outEntry.setTime(entry.getTime());
                zout.putNextEntry(outEntry);
                zout.write(data);
                zout.closeEntry();
            }

            if (plaintextBoot.size() != 2) {
                throw new IllegalStateException("Expected strictly 2 plaintext boot classes, found " + plaintextBoot.keySet());
            }
            if (dmClasses.isEmpty() || stage0ClassBytes == null) {
                throw new IllegalStateException("Missing Stage-0 classes (" + dmClasses.size() + ") or boot_Stage0 (" + (stage0ClassBytes != null) + ")");
            }
            if (stage1Classes.isEmpty()) {
                throw new IllegalStateException("Missing Stage-1 bootstrap classes");
            }
            if (hiddenClasses.size() != HIDDEN_NAMES.size()) {
                throw new IllegalStateException("Expected " + HIDDEN_NAMES.size() + " hidden entity classes, found " + hiddenClasses.size());
            }

            // Obfuscate the 2 minimal plaintext boot classes: rename all fields & non-ABI methods to jishengchongwudi*,
            // remap all cross-references across every Stage 0/1/2 class, then apply Super String Encryption + MBA + Super CFF.
            int[] nextNameCounter = new int[] { 1 };
            java.util.Map<String, String> memberRemap = BootObfuscator.buildMemberRemap(plaintextBoot, nextNameCounter);
            org.objectweb.asm.commons.SimpleRemapper remapper = new org.objectweb.asm.commons.SimpleRemapper(memberRemap);
            stage0ClassBytes = BootObfuscator.remapClassBytes(stage0ClassBytes, remapper);
            for (java.util.Map.Entry<String, byte[]> e : dmClasses.entrySet()) {
                e.setValue(BootObfuscator.remapClassBytes(e.getValue(), remapper));
            }
            for (java.util.Map.Entry<String, byte[]> e : stage1Classes.entrySet()) {
                e.setValue(BootObfuscator.remapClassBytes(e.getValue(), remapper));
            }
            for (java.util.Map.Entry<String, byte[]> e : modClasses.entrySet()) {
                e.setValue(BootObfuscator.remapClassBytes(e.getValue(), remapper));
            }
            for (java.util.Map.Entry<String, byte[]> e : hiddenClasses.entrySet()) {
                e.setValue(BootObfuscator.remapClassBytes(e.getValue(), remapper));
            }
            BootObfuscator.ObfStats obfStats = new BootObfuscator.ObfStats();
            for (java.util.Map.Entry<String, byte[]> e : plaintextBoot.entrySet()) {
                byte[] renamed = BootObfuscator.remapClassBytes(e.getValue(), remapper);
                byte[] superObf = BootObfuscator.superObfuscateAndVerify(
                        renamed, SealJar.class.getClassLoader(), nextNameCounter, obfStats);
                e.setValue(superObf);
            }
            if (obfStats.cffMethods < 6 || obfStats.vmMethods < 10) {
                throw new IllegalStateException("Expected Mini-VM >=10 & Super-CFF >=6 across the 2 boot classes, got vm=" + obfStats.vmMethods + " cff=" + obfStats.cffMethods);
            }
            // Write ONLY the 2 obfuscated + CFF-flattened plaintext classes into the JAR
            for (java.util.Map.Entry<String, byte[]> e : plaintextBoot.entrySet()) {
                zout.flush();
                int cur = zipBaos.size();
                if (cur > 0 && (preSplitPos < 0 || cur < preSplitPos)) preSplitPos = cur;
                ZipEntry outEntry = new ZipEntry(e.getKey() + ".class");
                Long t = plaintextTimes.get(e.getKey());
                if (t != null) outEntry.setTime(t.longValue());
                zout.putNextEntry(outEntry);
                zout.write(e.getValue());
                zout.closeEntry();
            }
            byte[] finalModEntryBytes = plaintextBoot.get(PREFIX + "boot_ModEntry");
            byte[] finalIwpBytes = plaintextBoot.get(PREFIX + "boot_TranscenEarlyWindowProvider_aafj");
            if (finalModEntryBytes == null || finalIwpBytes == null) {
                throw new IllegalStateException("Missing final plaintext boot entry bytes");
            }
            byte[] stage0AnchorBytes = new byte[finalModEntryBytes.length + finalIwpBytes.length];
            System.arraycopy(finalModEntryBytes, 0, stage0AnchorBytes, 0, finalModEntryBytes.length);
            System.arraycopy(finalIwpBytes, 0, stage0AnchorBytes, finalModEntryBytes.length, finalIwpBytes.length);

            // Compute exact finalized pre-banner ZIP prefix (including Layer-4 22-byte empty EOCD) + visible PNG hash
            zout.flush();
            byte[] rawPrefix = zipBaos.toByteArray();
            byte[] stop22 = new byte[22];
            stop22[0] = 0x50;
            stop22[1] = 0x4B;
            stop22[2] = 0x05;
            stop22[3] = 0x06;
            expectedFinalPrefixLen = rawPrefix.length + (preSplitPos > 0 ? 22 : 0);
            java.security.MessageDigest prefixMd = java.security.MessageDigest.getInstance("SHA-256");
            if (preSplitPos > 0) {
                prefixMd.update(rawPrefix, 0, preSplitPos);
                prefixMd.update(stop22);
                prefixMd.update(rawPrefix, preSplitPos, rawPrefix.length - preSplitPos);
            } else {
                prefixMd.update(rawPrefix);
            }
            prefixMd.update(visiblePngBytes);
            prefixMd.update(new byte[] {
                (byte) ((expectedFinalPrefixLen >>> 24) & 0xFF),
                (byte) ((expectedFinalPrefixLen >>> 16) & 0xFF),
                (byte) ((expectedFinalPrefixLen >>> 8) & 0xFF),
                (byte) (expectedFinalPrefixLen & 0xFF)
            });
            expectedPrefixSha256 = prefixMd.digest();

            // Seal the pre-banner + visible-PNG SHA-256 directly into DLL .rdata BEFORE computing .text hash & Stage-1 bundle
            byte[] patchedDllBytes = patchDllJarSeal(
                    rawDllBytes, expectedFinalPrefixLen, visiblePngBytes.length, expectedPrefixSha256);
            byte[] dllTextSha256 = PackNative.computeDllTextSha256(patchedDllBytes);
            byte[] superKey = PackNative.deriveExpectedSuperLockKey(dllTextSha256);

            // Build the strictly ordered 4-stage encrypted sections inside ONE real viewable PNG:
            //   Sec 0 = Stage 0 (5-layer Stage0Armor bound to the 2 obfuscated disk entry classes -> boot_DirectMemory* + boot_VaultKey)
            //   Sec 1 = Stage 1 (kBoot -> masked native DLL + 25 Stage-1 boot classes)
            //   Sec 2 = Key suffix (AES-256-GCM passphrase locked)
            //   Sec 3 = Stage 2 (SuperLockKey + InnerVaultKey -> 486 mod classes + 5 hidden + 31 resources + unlink + meta)
            //   Sec 4 = Outer Stage (bound to the 2 obfuscated disk entry classes -> boot_Stage0.class)
            byte[] sec0 = Stage0Armor.sealDirectMemoryRaw(dmClasses, stage0AnchorBytes);
            byte[] sec1 = PackNative.sealStage1BundleBytes(patchedDllBytes, stage1Classes);
            byte[] sec2 = PackNative.sealKeySuffixBlob();
            String[] metaCheck = META_SPEC_PLAIN.split("\u0000", 5);
            if (metaCheck.length != 5 || !"lessiertranscen".equals(metaCheck[0]) || !"1.1.1".equals(metaCheck[1])
                    || !metaCheck[4].contains("\nMerry Christmas everyone!")) {
                throw new IllegalStateException("Invalid META_SPEC_PLAIN split: len=" + metaCheck.length);
            }
            byte[] sec3 = PackNative.sealStage2Archive(
                    modClasses, hiddenClasses, vaultEntries, UNLINK_SPEC_PLAIN, META_SPEC_PLAIN, superKey);
            byte[] sec4 = PackNative.sealOuterStage0Section(stage0ClassBytes, finalModEntryBytes, finalIwpBytes);

            java.util.List<byte[]> secList = new java.util.ArrayList<byte[]>();
            secList.add(sec0);
            secList.add(sec1);
            secList.add(sec2);
            secList.add(sec3);
            secList.add(sec4);
            File skjDir = new File(SUPERKILLJAVA_DIR);
            int skjCount = 0;
            if (skjDir.isDirectory()) {
                File[] skjFiles = skjDir.listFiles();
                if (skjFiles != null) {
                    java.io.ByteArrayOutputStream inertOut = new java.io.ByteArrayOutputStream();
                    for (File skjFile : skjFiles) {
                        if (skjFile.isFile()) {
                            byte[] rawSkj = Files.readAllBytes(skjFile.toPath());
                            byte[] fnBytes = skjFile.getName().getBytes(StandardCharsets.UTF_8);
                            byte[] encSkj = PackNative.sealPngWithKey(rawSkj, "skj:" + skjFile.getName(), superKey);
                            writeBeInt(inertOut, fnBytes.length);
                            inertOut.write(fnBytes);
                            writeBeInt(inertOut, encSkj.length);
                            inertOut.write(encSkj);
                            skjCount++;
                        }
                    }
                    if (skjCount > 0) {
                        secList.add(inertOut.toByteArray());
                    }
                }
            }
            byte[] singleRealPng = PackNative.buildSingleRealPngContainerFromPng(
                    visiblePngBytes, secList.toArray(new byte[0][]));

            java.util.zip.CRC32 pngCrc = new java.util.zip.CRC32();
            pngCrc.update(singleRealPng);
            ZipEntry pngEntry = new ZipEntry(CONTAINER_PNG_PATH);
            pngEntry.setMethod(ZipEntry.STORED);
            pngEntry.setSize(singleRealPng.length);
            pngEntry.setCompressedSize(singleRealPng.length);
            pngEntry.setCrc(pngCrc.getValue());
            zout.putNextEntry(pngEntry);
            zout.write(singleRealPng);
            zout.closeEntry();
            System.out.println("[lessiertranscen] Super-obfuscated 2 plaintext boot classes: renamed=" + memberRemap.size()
                    + " (jishengchongwudi*), MiniVM=(methods=" + obfStats.vmMethods
                    + " realInsns=" + obfStats.vmRealInsns
                    + " decoyInsns=" + obfStats.vmDecoyInsns
                    + " callTargets=" + obfStats.vmCallTargets
                    + "), IndyErased=" + obfStats.indyCallsErased
                    + ", strTable=" + obfStats.strTableEntries
                    + ", stringsEncrypted=(A=" + obfStats.stringsDecA
                    + " B=" + obfStats.stringsDecB + " C_indy=" + obfStats.stringsDecC
                    + " clearedConstVal=" + obfStats.constValueFieldsCleared
                    + " decoys=" + obfStats.decoyStringsInjected
                    + "), mbaConsts=" + obfStats.mbaConstsObfuscated
                    + ", SuperCFF=" + obfStats.cffMethods + " methods (real=" + obfStats.cffRealStates
                    + " bridges=" + obfStats.cffBridgeStates + " decoys=" + obfStats.cffDecoyStates
                    + " twoLevel=" + obfStats.cffTwoLevelDispatchers + ")");
            System.out.println("[lessiertranscen] Packed 1 real PNG (" + CONTAINER_PNG_PATH + ", " + singleRealPng.length
                    + " bytes, STORED): OuterSec4=boot_Stage0 (" + sec4.length + "B)"
                    + ", Stage0=" + dmClasses.size() + " DM+VK classes (" + sec0.length + "B)"
                    + ", Stage1=DLL+" + stage1Classes.size() + " boot classes (" + sec1.length + "B)"
                    + ", Suffix=(" + sec2.length + "B)"
                    + ", Stage2=" + modClasses.size() + " mod + " + hiddenClasses.size() + " hidden + "
                    + vaultEntries.size() + " vault + unlink + meta (" + sec3.length + "B)"
                    + (skjCount > 0 ? ", InertSec5=" + skjCount : ""));
        }

        // Layer 4: insert a 22-byte empty EOCD marker right after META-INF/MANIFEST.MF so
        // sequential JarInputStream scanners see 0 entries while JarFile/SecureJar read normally.
        byte[] rawJar = zipBaos.toByteArray();
        byte[] finalJar = rawJar;
        ByteBuffer srcBuf = ByteBuffer.wrap(rawJar).order(ByteOrder.LITTLE_ENDIAN);
        int eocd = -1;
        for (int i = rawJar.length - 22; i >= 0; i--) {
            if (srcBuf.getInt(i) == 0x06054b50) {
                eocd = i;
                break;
            }
        }
        if (eocd >= 0) {
            int cenCount = srcBuf.getShort(eocd + 10) & 0xFFFF;
            int cenOff = srcBuf.getInt(eocd + 16);
            int splitPos = -1;
            int p = cenOff;
            for (int i = 0; i < cenCount; i++) {
                int locOff = srcBuf.getInt(p + 42);
                int nlen = srcBuf.getShort(p + 28) & 0xFFFF;
                int elen = srcBuf.getShort(p + 30) & 0xFFFF;
                int clen = srcBuf.getShort(p + 32) & 0xFFFF;
                String entryName = new String(rawJar, p + 46, nlen, StandardCharsets.UTF_8);
                if (!entryName.equals("META-INF/") && !entryName.equals("META-INF/MANIFEST.MF") && locOff > 0) {
                    if (splitPos < 0 || locOff < splitPos) {
                        splitPos = locOff;
                    }
                }
                p += 46 + nlen + elen + clen;
            }
            if (splitPos != preSplitPos) {
                throw new IllegalStateException("splitPos mismatch: expected " + preSplitPos + " got " + splitPos);
            }
            if (splitPos > 0) {
                byte[] stop = new byte[22];
                stop[0] = 0x50;
                stop[1] = 0x4B;
                stop[2] = 0x05;
                stop[3] = 0x06;
                byte[] patchedJar = new byte[rawJar.length + 22];
                System.arraycopy(rawJar, 0, patchedJar, 0, splitPos);
                System.arraycopy(stop, 0, patchedJar, splitPos, 22);
                System.arraycopy(rawJar, splitPos, patchedJar, splitPos + 22, rawJar.length - splitPos);
                ByteBuffer dstBuf = ByteBuffer.wrap(patchedJar).order(ByteOrder.LITTLE_ENDIAN);
                int q = cenOff + 22;
                for (int i = 0; i < cenCount; i++) {
                    int oldLoc = dstBuf.getInt(q + 42);
                    if (oldLoc >= splitPos) {
                        dstBuf.putInt(q + 42, oldLoc + 22);
                    }
                    int nlen = dstBuf.getShort(q + 28) & 0xFFFF;
                    int elen = dstBuf.getShort(q + 30) & 0xFFFF;
                    int clen = dstBuf.getShort(q + 32) & 0xFFFF;
                    q += 46 + nlen + elen + clen;
                }
                dstBuf.putInt(eocd + 22 + 16, cenOff + 22);
                finalJar = patchedJar;
            }
        }

        // Build-time self-check mirroring native.c lt_verify_disk_jar_hash_or_fastfail
        ByteBuffer chk = ByteBuffer.wrap(finalJar).order(ByteOrder.LITTLE_ENDIAN);
        int sig = chk.getInt(expectedFinalPrefixLen);
        int method = chk.getShort(expectedFinalPrefixLen + 8) & 0xFFFF;
        int compSz = chk.getInt(expectedFinalPrefixLen + 18);
        int uncompSz = chk.getInt(expectedFinalPrefixLen + 22);
        int nlen = chk.getShort(expectedFinalPrefixLen + 26) & 0xFFFF;
        int elen = chk.getShort(expectedFinalPrefixLen + 28) & 0xFFFF;
        String gotName = new String(finalJar, expectedFinalPrefixLen + 30, nlen, StandardCharsets.UTF_8);
        int dataOff = expectedFinalPrefixLen + 30 + nlen + elen;
        int afterBanner = dataOff + compSz;
        if (sig != 0x04034B50 || method != 0 || !CONTAINER_PNG_PATH.equals(gotName)
                || compSz != uncompSz || chk.getInt(afterBanner) != 0x02014B50
                || chk.getInt(finalJar.length - 22) != 0x06054B50
                || (chk.getShort(finalJar.length - 2) & 0xFFFF) != 0) {
            throw new IllegalStateException("Final JAR native-seal structure self-check failed!");
        }
        java.security.MessageDigest verifyMd = java.security.MessageDigest.getInstance("SHA-256");
        verifyMd.update(finalJar, 0, expectedFinalPrefixLen);
        verifyMd.update(finalJar, dataOff, visiblePngBytes.length);
        verifyMd.update(new byte[] {
            (byte) ((expectedFinalPrefixLen >>> 24) & 0xFF),
            (byte) ((expectedFinalPrefixLen >>> 16) & 0xFF),
            (byte) ((expectedFinalPrefixLen >>> 8) & 0xFF),
            (byte) (expectedFinalPrefixLen & 0xFF)
        });
        if (!java.util.Arrays.equals(verifyMd.digest(), expectedPrefixSha256)) {
            throw new IllegalStateException("Final JAR prefix SHA-256 self-check mismatch!");
        }

        Files.write(jarFile.toPath(), finalJar);
        System.out.println("[lessiertranscen] Sealed single-PNG JAR " + jarFile.getName()
                + " (prefixSeal@" + expectedFinalPrefixLen + ", visPng=" + visiblePngBytes.length + "B, "
                + decoyTexCount + " tex + " + decoySoundCount + " sound JPG decoys)");
    }
}
