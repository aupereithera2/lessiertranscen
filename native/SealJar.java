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
    private static final String ATLAS_PREFIX = "assets/lessiertranscen/textures/atlas/";
    private static final String DECOY_JPG_PATH = "D:\\AuperEithera\\Pictures\\7C11BFFD2E9DF8DC29F89A690FB4060C.jpg";
    private static final byte[] VAULT_TAG = { 0x4C, 0x54, 0x56, 0x32 };
    private static final byte[] UNLINK_TAG = { 0x4C, 0x54, 0x55, 0x4C };
    private static final String UNLINK_SPEC_PLAIN = "found\nnameToModule\nmodules\ngraph\nallConfigurations";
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

    private static boolean isVaultedResource(String name) {
        if (name.endsWith("/")) {
            return false;
        }
        if (name.startsWith(ATLAS_PREFIX)) {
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
        if (name.equals("assets/") || name.equals("assets/lessiertranscen/")
                || name.equals("assets/lessiertranscen/lang/")
                || name.equals("assets/lessiertranscen/textures/")
                || name.equals("assets/lessiertranscen/textures/atlas/")
                || name.equals("assets/lessiertranscen/sounds/")) {
            return false;
        }
        return name.startsWith("assets/lessiertranscen/")
                || name.startsWith("data/");
    }

    public static void main(String[] args) throws Exception {
        File jarFile = new File(args[0]);
        File dllFile = new File(args[1]);
        byte[] dllTextSha256 = PackNative.computeDllTextSha256(dllFile.toPath());
        byte[] superKey = PackNative.deriveExpectedSuperLockKey(dllTextSha256);
        File tmpJar = new File(jarFile.getParentFile(), jarFile.getName() + ".sealing");
        File decoyJpgFile = new File(DECOY_JPG_PATH);
        if (!decoyJpgFile.isFile()) {
            throw new IllegalStateException("Decoy JPG missing: " + DECOY_JPG_PATH);
        }
        byte[] decoyJpgBytes = Files.readAllBytes(decoyJpgFile.toPath());
        int sealedHiddenCount = 0;
        int sealedClassCount = 0;
        int decoyTexCount = 0;
        int decoySoundCount = 0;
        java.util.LinkedHashMap<String, byte[]> vaultEntries = new java.util.LinkedHashMap<String, byte[]>();
        try (ZipFile zin = new ZipFile(jarFile);
             ZipOutputStream zout = new ZipOutputStream(new FileOutputStream(tmpJar))) {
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
                if (name.equals("META-INF/services/cpw.mods.modlauncher.api.ITransformationService")) {
                    continue;
                }
                if (isVaultedResource(name)) {
                    vaultEntries.put(name, data);
                    if (name.equals("assets/lessiertranscen/lang/en_us.json")) {
                        ZipEntry decoyLang = new ZipEntry(name);
                        decoyLang.setTime(entry.getTime());
                        zout.putNextEntry(decoyLang);
                        zout.write(DECOY_EN_US_JSON.getBytes(StandardCharsets.UTF_8));
                        zout.closeEntry();
                    } else if (name.startsWith("assets/lessiertranscen/textures/") && !name.startsWith(ATLAS_PREFIX)) {
                        decoyTexCount++;
                        ZipEntry decoyTex = new ZipEntry("assets/lessiertranscen/textures/srparasites_invincible_" + decoyTexCount + ".jpg");
                        decoyTex.setTime(entry.getTime());
                        zout.putNextEntry(decoyTex);
                        zout.write(decoyJpgBytes);
                        zout.closeEntry();
                    } else if (name.startsWith("assets/lessiertranscen/sounds/")) {
                        decoySoundCount++;
                        ZipEntry decoySound = new ZipEntry("assets/lessiertranscen/sounds/srparasites_invincible_audio_" + decoySoundCount + ".jpg");
                        decoySound.setTime(entry.getTime());
                        zout.putNextEntry(decoySound);
                        zout.write(decoyJpgBytes);
                        zout.closeEntry();
                    }
                    continue;
                }

                if (name.startsWith(PREFIX) && name.endsWith(".class")) {
                    String simple = name.substring(PREFIX.length(), name.length() - 6);
                    String internal = name.substring(0, name.length() - 6);
                    if (HIDDEN_NAMES.contains(simple)) {
                        byte[] png = PackNative.sealPngWithKey(data, internal, superKey);
                        ZipEntry outEntry = new ZipEntry(ATLAS_PREFIX + "h_" + simple + ".png");
                        outEntry.setTime(entry.getTime());
                        zout.putNextEntry(outEntry);
                        zout.write(png);
                        zout.closeEntry();
                        sealedHiddenCount++;
                        continue;
                    }
                    for (String h : HIDDEN_NAMES) {
                        if (simple.startsWith(h + "$")) {
                            throw new IllegalStateException("Hidden entity class must not have nested class: " + name);
                        }
                    }
                    if (!simple.startsWith("boot_")
                            && !simple.equals("TranscenMod")
                            && !simple.startsWith("TranscenMod$")) {
                        byte[] png = PackNative.sealPngWithKey(data, internal, superKey);
                        ZipEntry pngEntry = new ZipEntry(ATLAS_PREFIX + "c_" + simple + ".png");
                        pngEntry.setTime(entry.getTime());
                        zout.putNextEntry(pngEntry);
                        zout.write(png);
                        zout.closeEntry();

                        byte[] decoy = hollowDecoy(data, simple);
                        ZipEntry decoyEntry = new ZipEntry(name);
                        decoyEntry.setTime(entry.getTime());
                        zout.putNextEntry(decoyEntry);
                        zout.write(decoy);
                        zout.closeEntry();
                        sealedClassCount++;
                        continue;
                    }
                }

                ZipEntry outEntry = new ZipEntry(name);
                outEntry.setTime(entry.getTime());
                zout.putNextEntry(outEntry);
                zout.write(data);
                zout.closeEntry();
            }

            // Write double-layer AES-256-GCM zero-resident resource vault PNG
            if (!vaultEntries.isEmpty()) {
                java.io.ByteArrayOutputStream vaultOut = new java.io.ByteArrayOutputStream();
                vaultOut.write(PackNative.validPngHeader());
                vaultOut.write(VAULT_TAG);
                writeBeInt(vaultOut, vaultEntries.size());
                int idx = 0;
                for (java.util.Map.Entry<String, byte[]> ve : vaultEntries.entrySet()) {
                    byte[] encPath = PackNative.sealSuperDoubleLayerBytes(
                            ve.getKey().getBytes(StandardCharsets.UTF_8), "idx:" + idx, superKey);
                    byte[] encData = PackNative.sealSuperDoubleLayerBytes(
                            ve.getValue(), "dat:" + ve.getKey(), superKey);
                    writeBeInt(vaultOut, encPath.length);
                    vaultOut.write(encPath);
                    writeBeInt(vaultOut, encData.length);
                    vaultOut.write(encData);
                    idx++;
                }
                ZipEntry vaultEntry = new ZipEntry(ATLAS_PREFIX + "pack_vault.png");
                zout.putNextEntry(vaultEntry);
                zout.write(vaultOut.toByteArray());
                zout.closeEntry();
            }

            // Write double-layer AES-256-GCM self-locked SERVICE-layer unlink spec PNG
            {
                byte[] encSpec = PackNative.sealSuperDoubleLayerBytes(
                        UNLINK_SPEC_PLAIN.getBytes(StandardCharsets.UTF_8), "unlink-spec", superKey);
                java.io.ByteArrayOutputStream ulOut = new java.io.ByteArrayOutputStream();
                ulOut.write(PackNative.validPngHeader());
                ulOut.write(UNLINK_TAG);
                writeBeInt(ulOut, encSpec.length);
                ulOut.write(encSpec);
                ZipEntry ulEntry = new ZipEntry(ATLAS_PREFIX + "unlink_spec.png");
                zout.putNextEntry(ulEntry);
                zout.write(ulOut.toByteArray());
                zout.closeEntry();
            }
        }
        if (sealedHiddenCount != HIDDEN_NAMES.size()) {
            throw new IllegalStateException("Expected " + HIDDEN_NAMES.size() + " hidden entity classes, sealed " + sealedHiddenCount);
        }
        if (!jarFile.delete() || !tmpJar.renameTo(jarFile)) {
            throw new IllegalStateException("Failed to replace sealed JAR: " + jarFile);
        }

        // Layer 4: insert a 22-byte empty EOCD marker right after META-INF/MANIFEST.MF so
        // sequential JarInputStream scanners see 0 entries while JarFile/SecureJar read normally.
        byte[] rawJar = Files.readAllBytes(jarFile.toPath());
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
                Files.write(jarFile.toPath(), patchedJar);
            }
        }
        System.out.println("[lessiertranscen] Sealed " + sealedHiddenCount + " hidden entities (PNG-only) + "
                + sealedClassCount + " mod classes (PNG + SRP decoy .class) + "
                + vaultEntries.size() + " double-layer vault resources (" + decoyTexCount + " tex + " + decoySoundCount + " sound JPG decoys) into " + jarFile.getName());
    }
}
