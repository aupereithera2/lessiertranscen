import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * Conservative, Forge/JNI/HiddenClass-safe ASM 9 obfuscator for lessiertranscen:
 * 1) Class / Method / Field renaming (preserving packages & all external/reflection/JNI/coremod contracts)
 * 2) Pure-bytecode <clinit>-cached String encryption (~0% steady-state overhead, zero JCE deadlock risk)
 * 3) Selective LOOKUPSWITCH control-flow flattening (skipping hot paths & try-catch, verified per-method)
 */
public final class ObfuscateJar {
    private static final int ASM_API = Opcodes.ASM9;
    private static final String[] OBF_PREFIX_PACKAGES = {
        "net/minecraft/lessiertranscen/",
        "net/minecraft/alice/"
    };

    private static final Set<String> PINNED_CLASSES = new HashSet<>(Arrays.asList(
        "net/minecraft/lessiertranscen/TranscenMod",
        "net/minecraft/lessiertranscen/boot/TranscenEarlyWindowProvider_aafj",
        "net/minecraft/lessiertranscen/boot/TranscenEarlyServiceFallback_aalf",
        "net/minecraft/lessiertranscen/boot/Boot2",
        "net/minecraft/lessiertranscen/boot/NoCreateProcess",
        "net/minecraft/lessiertranscen/boot/CallStackResearcherClass",
        "net/minecraft/lessiertranscen/boot/TerminateProcessInterceptorClass",
        "net/minecraft/lessiertranscen/boot/AliceHotSpot",
        "net/minecraft/lessiertranscen/nativecore/TranscenPatch",
        "net/minecraft/lessiertranscen/entity/EntityAvatarClass",
        "net/minecraft/lessiertranscen/entity/EntityFireballClass",
        "net/minecraft/lessiertranscen/entity/TranscenArrowHidden",
        "net/minecraft/lessiertranscen/entity/EntityKillerPotionClass",
        "net/minecraft/lessiertranscen/entity/EntityTranscenLighntningClass",
        "net/minecraft/alice/log/Logger",
        "net/minecraft/alice/log/Logger$LogLevel",
        "net/minecraft/alice/injector/SymbolLookup",
        "net/minecraft/alice/util/Unsafe"
    ));

    private static final Set<String> NO_STRING_ENCRYPT_CLASSES = new HashSet<>(Arrays.asList(
        "net/minecraft/lessiertranscen/boot/TranscenEarlyWindowProvider_aafj",
        "net/minecraft/lessiertranscen/boot/TranscenEarlyServiceFallback_aalf",
        "net/minecraft/lessiertranscen/boot/NoCreateProcess",
        "net/minecraft/lessiertranscen/boot/CallStackResearcherClass",
        "net/minecraft/lessiertranscen/boot/TerminateProcessInterceptorClass"
    ));

    private static final Set<String> NO_CFF_CLASSES = new HashSet<>(Arrays.asList(
        "net/minecraft/lessiertranscen/entity/AvatarEntityDefenseClass",
        "net/minecraft/lessiertranscen/entity/AvatarLevelDefenseClass",
        "net/minecraft/lessiertranscen/entity/AvatarEntityGetterClass",
        "net/minecraft/lessiertranscen/entity/AvatarCoreModDefenseClass",
        "net/minecraft/lessiertranscen/entity/AvatarAbsoluteKillClass",
        "net/minecraft/lessiertranscen/client/AvatarAbsoluteKillRenderClass",
        "net/minecraft/lessiertranscen/client/SrpLiteAsyncSwordRendererClass",
        "net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect",
        "net/minecraft/lessiertranscen/nativecore/InterceptedWhitelist",
        "net/minecraft/lessiertranscen/nativecore/TranscenPatch",
        "net/minecraft/lessiertranscen/nativecore/TranscenFrameRepair",
        "net/minecraft/lessiertranscen/nativecore/TranscenFlowBridge",
        "net/minecraft/lessiertranscen/nativecore/TranscenProvenance",
        "net/minecraft/lessiertranscen/nativecore/ReflectionInterceptor"
    ));

    private static final Set<String> EXTRA_PINNED_NAMES = new HashSet<>(Arrays.asList(
        "<init>", "<clinit>", "main", "values", "valueOf",
        "equals", "hashCode", "toString", "clone", "finalize", "compareTo", "iterator", "close",
        "run", "call", "accept", "apply", "test", "get", "getAsBoolean", "heal",
        "transcenPatch", "transcenTransformFailed", "enterNativeDaemon", "dispatchJ", "dispatchO",
        "deoptTriggerCall", "probeDeoptCall", "transcenBindClass",
        "allowThreadControl", "allowProcess", "setAllReturnActive", "setAllReturnGate",
        "lookupValue", "readBytes", "MAIN", "info", "warn", "error", "debug", "trace",
        "serialVersionUID", "transcenPaused", "clientLevelAbsent"
    ));

    private static boolean isOwnClass(String internalName) {
        if (internalName == null) return false;
        for (String p : OBF_PREFIX_PACKAGES) {
            if (internalName.startsWith(p)) return true;
        }
        return false;
    }

    private static final class NameGen {
        private final Random random;

        NameGen(Random random) {
            this.random = random;
        }

        String next(Set<String> used) {
            while (true) {
                int digits = 1 + random.nextInt(6); // 1~6 digits
                int bound = 1;
                for (int i = 0; i < digits; i++) bound *= 10;
                int min = (digits == 1) ? 0 : (bound / 10);
                int num = min + random.nextInt(bound - min);
                String s = "jishengchongwudi" + num;
                if (used.add(s)) {
                    return s;
                }
            }
        }
    }

    private static final class ClassMeta {
        final String name;
        final String superName;
        final List<String> interfaces;
        final boolean isInterface;
        final Set<String> methodKeys = new HashSet<>();

        ClassMeta(String name, String superName, List<String> interfaces, boolean isInterface) {
            this.name = name;
            this.superName = superName;
            this.interfaces = interfaces == null ? Collections.emptyList() : interfaces;
            this.isInterface = isInterface;
        }
    }

    private final Map<String, ClassNode> ownClasses = new LinkedHashMap<>();
    private final Map<String, byte[]> resources = new LinkedHashMap<>();
    private final Map<String, ClassMeta> classpathMeta = new HashMap<>();
    private final Random rng = new Random(0x5EED105EL);

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: ObfuscateJar <inputJar> <outputJar> [classpathFile]");
            System.exit(1);
        }
        File input = new File(args[0]);
        File output = new File(args[1]);
        File cpFile = args.length >= 3 ? new File(args[2]) : null;
        new ObfuscateJar().run(input, output, cpFile);
    }

    private void run(File input, File output, File cpFile) throws Exception {
        long t0 = System.currentTimeMillis();
        loadJar(input);
        loadExternalClasspath(cpFile);

        // Build metadata for own classes too
        for (ClassNode cn : ownClasses.values()) {
            ClassMeta meta = new ClassMeta(cn.name, cn.superName, cn.interfaces, (cn.access & Opcodes.ACC_INTERFACE) != 0);
            for (MethodNode mn : cn.methods) {
                meta.methodKeys.add(mn.name + mn.desc);
            }
            classpathMeta.put(cn.name, meta);
        }

        // Scan all string literals in JAR + transcen_coremoddefense.js so we NEVER break reflection/ASM/coremod strings
        Set<String> literalStrings = collectAllStringLiterals();

        // Pass 1: Conservative Class / Method / Field Renaming
        int[] renameStats = runRenamer(literalStrings);

        // Rebuild classpathMeta after renaming so COMPUTE_FRAMES sees renamed own classes
        for (ClassNode cn : ownClasses.values()) {
            ClassMeta meta = new ClassMeta(cn.name, cn.superName, cn.interfaces, (cn.access & Opcodes.ACC_INTERFACE) != 0);
            for (MethodNode mn : cn.methods) {
                meta.methodKeys.add(mn.name + mn.desc);
            }
            classpathMeta.put(cn.name, meta);
        }

        // Pass 2: String Encryption disabled (rename only)
        int encryptedStrings = 0;

        // Pass 3: Control-Flow Flattening disabled (rename + string encryption only)
        int flattenedMethods = 0;

        // Write output JAR with full COMPUTE_FRAMES + verification
        int verified = writeJar(output);
        long elapsed = System.currentTimeMillis() - t0;
        System.out.println("[ObfuscateJar] Done in " + elapsed + " ms: "
            + "renamedClasses=" + renameStats[0]
            + " renamedMethods=" + renameStats[1]
            + " renamedFields=" + renameStats[2]
            + " encryptedStrings=" + encryptedStrings
            + " flattenedMethods=" + flattenedMethods
            + " verifiedClasses=" + verified + "/" + ownClasses.size());
    }

    private void loadJar(File input) throws IOException {
        try (ZipFile zf = new ZipFile(input)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry entry = en.nextElement();
                if (entry.isDirectory()) continue;
                byte[] data = zf.getInputStream(entry).readAllBytes();
                String name = entry.getName();
                if (name.endsWith(".class")) {
                    ClassReader cr = new ClassReader(data);
                    ClassNode cn = new ClassNode();
                    cr.accept(cn, ClassReader.SKIP_FRAMES);
                    ownClasses.put(cn.name, cn);
                } else {
                    resources.put(name, data);
                }
            }
        }
    }

    private void loadExternalClasspath(File cpFile) {
        List<File> jars = new ArrayList<>();
        if (cpFile != null && cpFile.exists()) {
            try {
                for (String line : Files.readAllLines(cpFile.toPath(), StandardCharsets.UTF_8)) {
                    String s = line.trim();
                    if (!s.isEmpty()) jars.add(new File(s));
                }
            } catch (IOException ignored) {}
        }
        // Also scan JDK jmods
        File jmods = new File(System.getProperty("java.home"), "jmods");
        if (jmods.isDirectory()) {
            File[] mods = jmods.listFiles();
            if (mods != null) {
                for (File m : mods) {
                    if (m.getName().endsWith(".jmod")) jars.add(m);
                }
            }
        }
        for (File f : jars) {
            if (!f.exists() || !f.isFile()) continue;
            try (ZipFile zf = new ZipFile(f)) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String n = e.getName();
                    if (e.isDirectory() || !n.endsWith(".class") || n.endsWith("module-info.class")) continue;
                    String internal = n.startsWith("classes/") ? n.substring(8, n.length() - 6) : n.substring(0, n.length() - 6);
                    if (classpathMeta.containsKey(internal)) continue;
                    try (InputStream is = zf.getInputStream(e)) {
                        ClassReader cr = new ClassReader(is);
                        final List<String> ifaces = cr.getInterfaces() == null ? Collections.emptyList() : Arrays.asList(cr.getInterfaces());
                        final ClassMeta meta = new ClassMeta(cr.getClassName(), cr.getSuperName(), ifaces, (cr.getAccess() & Opcodes.ACC_INTERFACE) != 0);
                        cr.accept(new ClassVisitor(ASM_API) {
                            @Override
                            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                                meta.methodKeys.add(name + descriptor);
                                return null;
                            }
                        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                        classpathMeta.put(meta.name, meta);
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }
    }

    private Set<String> collectAllStringLiterals() {
        Set<String> out = new HashSet<>(EXTRA_PINNED_NAMES);
        for (ClassNode cn : ownClasses.values()) {
            for (FieldNode fn : cn.fields) {
                if (fn.value instanceof String) out.add((String) fn.value);
            }
            for (MethodNode mn : cn.methods) {
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof String) {
                        out.add((String) ((LdcInsnNode) insn).cst);
                    }
                }
            }
        }
        // Also parse string tokens from transcen_coremoddefense.js and META-INF/services/*
        for (Map.Entry<String, byte[]> entry : resources.entrySet()) {
            String key = entry.getKey();
            if (key.endsWith(".js") || key.startsWith("META-INF/services/")) {
                String text = new String(entry.getValue(), StandardCharsets.UTF_8);
                for (String token : text.split("[^A-Za-z0-9_./$]+")) {
                    if (!token.isEmpty()) out.add(token);
                }
            }
        }
        return out;
    }

    private boolean hasAnnotation(List<AnnotationNode> anns, String descFragment) {
        if (anns == null) return false;
        for (AnnotationNode a : anns) {
            if (a.desc != null && a.desc.contains(descFragment)) return true;
        }
        return false;
    }

    private boolean isExternalMethodOverride(String owner, String name, String desc) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        ClassMeta self = classpathMeta.get(owner);
        if (self == null) return true;
        if (self.superName != null) queue.add(self.superName);
        queue.addAll(self.interfaces);
        String key = name + desc;
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur == null || !visited.add(cur)) continue;
            ClassMeta meta = classpathMeta.get(cur);
            if (meta == null) {
                // Unknown external class -> conservatively assume override
                return true;
            }
            if (!isOwnClass(cur) && meta.methodKeys.contains(key)) {
                return true;
            }
            if (meta.superName != null) queue.add(meta.superName);
            queue.addAll(meta.interfaces);
        }
        return false;
    }

    private int[] runRenamer(Set<String> literalStrings) {
        Map<String, String> map = new HashMap<>();
        Map<String, NameGen> pkgGen = new HashMap<>();
        Map<String, Set<String>> pkgUsed = new HashMap<>();

        // Reserve all existing simple names in each package first
        for (String name : ownClasses.keySet()) {
            int slash = name.lastIndexOf('/');
            String pkg = slash >= 0 ? name.substring(0, slash + 1) : "";
            String simple = slash >= 0 ? name.substring(slash + 1) : name;
            pkgUsed.computeIfAbsent(pkg, k -> new HashSet<>()).add(simple);
        }

        // Build subclass map for hierarchy-safe method/field renaming
        Map<String, Set<String>> subClasses = new HashMap<>();
        for (ClassNode cn : ownClasses.values()) {
            if (cn.superName != null && ownClasses.containsKey(cn.superName)) {
                subClasses.computeIfAbsent(cn.superName, k -> new HashSet<>()).add(cn.name);
            }
            if (cn.interfaces != null) {
                for (String itf : cn.interfaces) {
                    if (ownClasses.containsKey(itf)) {
                        subClasses.computeIfAbsent(itf, k -> new HashSet<>()).add(cn.name);
                    }
                }
            }
        }

        int renamedClasses = 0;
        int renamedMethods = 0;
        int renamedFields = 0;

        // 1. Class renaming (conservative: keep @Mod, @EventBusSubscriber, pinned, and any class referenced by string literal)
        for (ClassNode cn : ownClasses.values()) {
            if (!isOwnClass(cn.name)) continue;
            String dotted = cn.name.replace('/', '.');
            int slashIdx = cn.name.lastIndexOf('/');
            String simpleName = slashIdx >= 0 ? cn.name.substring(slashIdx + 1) : cn.name;
            boolean pinned = PINNED_CLASSES.contains(cn.name)
                || literalStrings.contains(cn.name)
                || literalStrings.contains(dotted)
                || literalStrings.contains(simpleName + ".class")
                || hasAnnotation(cn.visibleAnnotations, "EventBusSubscriber")
                || hasAnnotation(cn.invisibleAnnotations, "EventBusSubscriber")
                || hasAnnotation(cn.visibleAnnotations, "fml/common/Mod;");
            if (pinned) continue;
            // Also keep outer-pinned enum/record/contract? No, inner anonymous classes like Foo$1 are completely safe to rename!
            int slash = cn.name.lastIndexOf('/');
            String pkg = slash >= 0 ? cn.name.substring(0, slash + 1) : "";
            NameGen gen = pkgGen.computeIfAbsent(pkg, k -> new NameGen(rng));
            Set<String> used = pkgUsed.computeIfAbsent(pkg, k -> new HashSet<>());
            String newSimple = gen.next(used);
            map.put(cn.name, pkg + newSimple);
            renamedClasses++;
        }

        // 2. Method renaming (hierarchy-safe; skip overrides, native, @SubscribeEvent, record accessors, literal-referenced names)
        Set<String> visitedMethods = new HashSet<>();
        Map<String, Set<String>> classUsedMethodKeys = new HashMap<>();
        for (ClassNode cn : ownClasses.values()) {
            Set<String> keys = new HashSet<>();
            for (MethodNode mn : cn.methods) {
                keys.add(mn.name + mn.desc);
            }
            classUsedMethodKeys.put(cn.name, keys);
        }
        NameGen globalMethodGen = new NameGen(rng);
        for (ClassNode cn : ownClasses.values()) {
            if (!isOwnClass(cn.name)) continue;
            if ((cn.access & Opcodes.ACC_ENUM) != 0) continue;
            boolean isBootTemplate = cn.name.equals("net/minecraft/lessiertranscen/boot/NoCreateProcess")
                || cn.name.equals("net/minecraft/lessiertranscen/boot/CallStackResearcherClass")
                || cn.name.equals("net/minecraft/lessiertranscen/boot/TerminateProcessInterceptorClass");
            if (isBootTemplate) continue;

            Set<String> recordComponents = new HashSet<>();
            if (cn.recordComponents != null) {
                for (RecordComponentNode rc : cn.recordComponents) {
                    recordComponents.add(rc.name);
                }
            }

            for (MethodNode mn : cn.methods) {
                String mKey = cn.name + "." + mn.name + mn.desc;
                if (visitedMethods.contains(mKey)) continue;
                if ((mn.access & (Opcodes.ACC_NATIVE | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) != 0) continue;
                if (literalStrings.contains(mn.name) || recordComponents.contains(mn.name)) continue;
                if (hasAnnotation(mn.visibleAnnotations, "SubscribeEvent") || hasAnnotation(mn.invisibleAnnotations, "SubscribeEvent")) continue;
                if (mn.name.startsWith("lambda$")) continue;

                boolean isPrivateOrStatic = (mn.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0;
                if (isPrivateOrStatic) {
                    if (isExternalMethodOverride(cn.name, mn.name, mn.desc)) continue;
                    Set<String> usedKeys = classUsedMethodKeys.get(cn.name);
                    String newName;
                    do {
                        newName = globalMethodGen.next(new HashSet<>());
                    } while (usedKeys.contains(newName + mn.desc));
                    usedKeys.add(newName + mn.desc);
                    map.put(mKey, newName);
                    visitedMethods.add(mKey);
                    renamedMethods++;
                } else {
                    // Virtual/interface method: collect entire own hierarchy group
                    Set<String> group = collectHierarchy(cn.name, subClasses);
                    boolean blocked = false;
                    for (String memberOwner : group) {
                        if (isExternalMethodOverride(memberOwner, mn.name, mn.desc)) {
                            blocked = true;
                            break;
                        }
                        ClassNode mc = ownClasses.get(memberOwner);
                        if (mc != null) {
                            for (MethodNode mm : mc.methods) {
                                if (mm.name.equals(mn.name) && mm.desc.equals(mn.desc)) {
                                    if ((mm.access & Opcodes.ACC_NATIVE) != 0
                                        || hasAnnotation(mm.visibleAnnotations, "SubscribeEvent")
                                        || hasAnnotation(mm.invisibleAnnotations, "SubscribeEvent")) {
                                        blocked = true;
                                        break;
                                    }
                                }
                            }
                        }
                        if (blocked) break;
                    }
                    if (blocked) continue;
                    String newName;
                    while (true) {
                        newName = globalMethodGen.next(new HashSet<>());
                        boolean collision = false;
                        for (String memberOwner : group) {
                            Set<String> usedKeys = classUsedMethodKeys.get(memberOwner);
                            if (usedKeys != null && usedKeys.contains(newName + mn.desc)) {
                                collision = true;
                                break;
                            }
                        }
                        if (!collision) break;
                    }
                    for (String memberOwner : group) {
                        Set<String> usedKeys = classUsedMethodKeys.get(memberOwner);
                        if (usedKeys != null) usedKeys.add(newName + mn.desc);
                        String gk = memberOwner + "." + mn.name + mn.desc;
                        map.put(gk, newName);
                        visitedMethods.add(gk);
                    }
                    renamedMethods++;
                }
            }
        }

        // 3. Field renaming (skip enums, record components, Boot2 templates, literal-referenced names)
        for (ClassNode cn : ownClasses.values()) {
            if (!isOwnClass(cn.name)) continue;
            if ((cn.access & Opcodes.ACC_ENUM) != 0) continue;
            boolean isBootTemplate = cn.name.equals("net/minecraft/lessiertranscen/boot/NoCreateProcess")
                || cn.name.equals("net/minecraft/lessiertranscen/boot/CallStackResearcherClass")
                || cn.name.equals("net/minecraft/lessiertranscen/boot/TerminateProcessInterceptorClass");
            if (isBootTemplate) continue;

            Set<String> recordComponents = new HashSet<>();
            if (cn.recordComponents != null) {
                for (RecordComponentNode rc : cn.recordComponents) {
                    recordComponents.add(rc.name);
                }
            }

            NameGen fGen = new NameGen(rng);
            Set<String> usedFields = new HashSet<>();
            for (FieldNode fn : cn.fields) usedFields.add(fn.name);

            for (FieldNode fn : cn.fields) {
                if ((fn.access & Opcodes.ACC_SYNTHETIC) != 0) continue;
                if (literalStrings.contains(fn.name) || recordComponents.contains(fn.name)) continue;
                String newName = fGen.next(usedFields);
                map.put(cn.name + "." + fn.name, newName);
                // Also propagate to subclasses that might access inherited field via subclass owner
                for (String sub : collectSubclasses(cn.name, subClasses)) {
                    map.putIfAbsent(sub + "." + fn.name, newName);
                }
                renamedFields++;
            }
        }

        // Apply SimpleRemapper to all own classes
        Remapper remapper = new SimpleRemapper(map);
        Map<String, ClassNode> remapped = new LinkedHashMap<>();
        for (ClassNode cn : ownClasses.values()) {
            ClassNode copy = new ClassNode();
            cn.accept(new ClassRemapper(copy, remapper));
            remapped.put(copy.name, copy);
        }
        ownClasses.clear();
        ownClasses.putAll(remapped);

        return new int[] { renamedClasses, renamedMethods, renamedFields };
    }

    private Set<String> collectHierarchy(String start, Map<String, Set<String>> subClasses) {
        Set<String> result = new LinkedHashSet<>();
        Deque<String> q = new ArrayDeque<>();
        q.add(start);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (cur == null || !ownClasses.containsKey(cur) || !result.add(cur)) continue;
            ClassNode cn = ownClasses.get(cur);
            if (cn.superName != null && ownClasses.containsKey(cn.superName)) q.add(cn.superName);
            if (cn.interfaces != null) {
                for (String itf : cn.interfaces) {
                    if (ownClasses.containsKey(itf)) q.add(itf);
                }
            }
            Set<String> subs = subClasses.get(cur);
            if (subs != null) q.addAll(subs);
        }
        return result;
    }

    private Set<String> collectSubclasses(String start, Map<String, Set<String>> subClasses) {
        Set<String> result = new LinkedHashSet<>();
        Deque<String> q = new ArrayDeque<>();
        Set<String> direct = subClasses.get(start);
        if (direct != null) q.addAll(direct);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (cur == null || !result.add(cur)) continue;
            Set<String> subs = subClasses.get(cur);
            if (subs != null) q.addAll(subs);
        }
        return result;
    }

    private int runStringEncryption() {
        int totalEncrypted = 0;
        for (ClassNode cn : ownClasses.values()) {
            if (!isOwnClass(cn.name)) continue;
            if ((cn.access & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION)) != 0) continue;
            if (NO_STRING_ENCRYPT_CLASSES.contains(cn.name)) continue;

            // Collect unique non-empty strings (cap packed UTF-8 safely under 55000 bytes per class)
            Map<String, Integer> pool = new LinkedHashMap<>();
            List<String> ordered = new ArrayList<>();
            int packedCharBudget = 0;
            List<LdcInsnNode> targets = new ArrayList<>();
            Map<LdcInsnNode, MethodNode> targetOwner = new IdentityHashMap<>();

            for (MethodNode mn : cn.methods) {
                if ((mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof String) {
                        String s = (String) ((LdcInsnNode) insn).cst;
                        if (s.isEmpty() || s.length() > 8000) continue;
                        Integer idx = pool.get(s);
                        if (idx == null) {
                            // Worst-case 3 UTF-8 bytes per char in constant pool + 2 length chars
                            if ((packedCharBudget + s.length() + 2) * 3 > 55000) continue;
                            idx = ordered.size();
                            pool.put(s, idx);
                            ordered.add(s);
                            packedCharBudget += s.length() + 2;
                        }
                        targets.add((LdcInsnNode) insn);
                        targetOwner.put((LdcInsnNode) insn, mn);
                    }
                }
            }
            if (ordered.isEmpty()) continue;

            String arrField = uniqueFieldName(cn, "jishengchongwudi" + (10000 + rng.nextInt(90000)));
            String pullMethod = uniqueMethodName(cn, "jishengchongwudi" + (10000 + rng.nextInt(90000)));
            int idxMask = rng.nextInt(0x7FFF) + 1;
            int k1 = (rng.nextInt(0xFFFE) + 1) & 0xFFFF;
            int k2 = ((rng.nextInt(0x7FFE) + 1) | 1) & 0xFFFF;

            // Pack all strings into one encrypted char-stream String:
            // Format: [len_0, chars_0..., len_1, chars_1...]
            // Each char c at position p is encrypted as: enc = ((c ^ ((k1 + p * k2) & 0xFFFF)) & 0xFFFF)
            // Keep encrypted chars in BMP excluding surrogates? Actually Java String UTF-16 handles any char 0..65535,
            // and ASM writes Modified UTF-8 cleanly for all char values including 0x0000 and surrogates.
            StringBuilder packed = new StringBuilder(packedCharBudget);
            for (String s : ordered) {
                packed.append((char) s.length());
                packed.append(s);
            }
            char[] encChars = new char[packed.length()];
            for (int p = 0; p < encChars.length; p++) {
                int mask = (k1 + p * k2) & 0xFFFF;
                encChars[p] = (char) ((packed.charAt(p) ^ mask) & 0xFFFF);
            }
            String encryptedBlob = new String(encChars);

            // Replace LDCs with: push (idx ^ idxMask); INVOKESTATIC cn.pullMethod(I)Ljava/lang/String;
            for (LdcInsnNode ldc : targets) {
                String s = (String) ldc.cst;
                int idx = pool.get(s);
                MethodNode mn = targetOwner.get(ldc);
                InsnList rep = new InsnList();
                rep.add(pushInt(idx ^ idxMask));
                rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, pullMethod, "(I)Ljava/lang/String;", false));
                mn.instructions.insertBefore(ldc, rep);
                mn.instructions.remove(ldc);
            }

            // Add private static final String[] arrField;
            cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                arrField, "[Ljava/lang/String;", null, null));

            // Add private static String pullMethod(int maskedIdx) { return arrField[maskedIdx ^ idxMask]; }
            MethodNode pull = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                pullMethod, "(I)Ljava/lang/String;", null, null);
            pull.instructions.add(new FieldInsnNode(Opcodes.GETSTATIC, cn.name, arrField, "[Ljava/lang/String;"));
            pull.instructions.add(new VarInsnNode(Opcodes.ILOAD, 0));
            pull.instructions.add(pushInt(idxMask));
            pull.instructions.add(new InsnNode(Opcodes.IXOR));
            pull.instructions.add(new InsnNode(Opcodes.AALOAD));
            pull.instructions.add(new InsnNode(Opcodes.ARETURN));
            cn.methods.add(pull);

            // Add private static String[] initMethod() so <clinit> stays tiny (2 instructions) and locals never clash!
            String initMethod = uniqueMethodName(cn, "jishengchongwudi" + (10000 + rng.nextInt(90000)));
            MethodNode init = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                initMethod, "()[Ljava/lang/String;", null, null);
            // Locals:
            // 0: char[] buf
            // 1: int totalLen
            // 2: int p
            // 3: String[] out
            // 4: int outIdx
            // 5: int segLen
            InsnList il = init.instructions;
            il.add(new LdcInsnNode(encryptedBlob));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toCharArray", "()[C", false));
            il.add(new VarInsnNode(Opcodes.ASTORE, 0));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new InsnNode(Opcodes.ARRAYLENGTH));
            il.add(new VarInsnNode(Opcodes.ISTORE, 1));
            il.add(new InsnNode(Opcodes.ICONST_0));
            il.add(new VarInsnNode(Opcodes.ISTORE, 2));

            // Decrypt loop: for (p = 0; p < totalLen; p++) buf[p] = (char)(buf[p] ^ ((k1 + p * k2) & 0xFFFF));
            LabelNode decLoop = new LabelNode();
            LabelNode decDone = new LabelNode();
            il.add(decLoop);
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new VarInsnNode(Opcodes.ILOAD, 1));
            il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, decDone));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new InsnNode(Opcodes.CALOAD));
            il.add(pushInt(k1));
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(pushInt(k2));
            il.add(new InsnNode(Opcodes.IMUL));
            il.add(new InsnNode(Opcodes.IADD));
            il.add(new InsnNode(Opcodes.IXOR));
            il.add(new InsnNode(Opcodes.I2C));
            il.add(new InsnNode(Opcodes.CASTORE));
            il.add(new IincInsnNode(2, 1));
            il.add(new JumpInsnNode(Opcodes.GOTO, decLoop));
            il.add(decDone);

            // Split into String[ordered.size()]
            il.add(pushInt(ordered.size()));
            il.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/String"));
            il.add(new VarInsnNode(Opcodes.ASTORE, 3));
            il.add(new InsnNode(Opcodes.ICONST_0));
            il.add(new VarInsnNode(Opcodes.ISTORE, 2)); // p = 0
            il.add(new InsnNode(Opcodes.ICONST_0));
            il.add(new VarInsnNode(Opcodes.ISTORE, 4)); // outIdx = 0

            LabelNode splitLoop = new LabelNode();
            LabelNode splitDone = new LabelNode();
            il.add(splitLoop);
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new VarInsnNode(Opcodes.ILOAD, 1));
            il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, splitDone));
            // segLen = buf[p++]
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new IincInsnNode(2, 1));
            il.add(new InsnNode(Opcodes.CALOAD));
            il.add(new VarInsnNode(Opcodes.ISTORE, 5));
            // out[outIdx++] = new String(buf, p, segLen);
            il.add(new VarInsnNode(Opcodes.ALOAD, 3));
            il.add(new VarInsnNode(Opcodes.ILOAD, 4));
            il.add(new IincInsnNode(4, 1));
            il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/String"));
            il.add(new InsnNode(Opcodes.DUP));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new VarInsnNode(Opcodes.ILOAD, 5));
            il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/String", "<init>", "([CII)V", false));
            il.add(new InsnNode(Opcodes.AASTORE));
            // p += segLen
            il.add(new VarInsnNode(Opcodes.ILOAD, 2));
            il.add(new VarInsnNode(Opcodes.ILOAD, 5));
            il.add(new InsnNode(Opcodes.IADD));
            il.add(new VarInsnNode(Opcodes.ISTORE, 2));
            il.add(new JumpInsnNode(Opcodes.GOTO, splitLoop));
            il.add(splitDone);
            il.add(new VarInsnNode(Opcodes.ALOAD, 3));
            il.add(new InsnNode(Opcodes.ARETURN));
            cn.methods.add(init);

            // Prepend arrField = initMethod() to <clinit>
            MethodNode clinit = getOrCreateClinit(cn);
            InsnList pre = new InsnList();
            pre.add(new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, initMethod, "()[Ljava/lang/String;", false));
            pre.add(new FieldInsnNode(Opcodes.PUTSTATIC, cn.name, arrField, "[Ljava/lang/String;"));
            clinit.instructions.insert(pre);

            totalEncrypted += ordered.size();
        }
        return totalEncrypted;
    }

    private int runControlFlowFlattening() {
        int flattened = 0;
        for (ClassNode cn : ownClasses.values()) {
            if (!isOwnClass(cn.name)) continue;
            if ((cn.access & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION)) != 0) continue;
            if (cn.name.startsWith("net/minecraft/lessiertranscen/boot/")) continue;
            if (NO_CFF_CLASSES.contains(cn.name)) continue;

            for (MethodNode mn : cn.methods) {
                if (mn.name.equals("<init>") || mn.name.equals("<clinit>")) continue;
                if ((mn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) != 0) continue;
                if (mn.tryCatchBlocks != null && !mn.tryCatchBlocks.isEmpty()) continue;
                int size = mn.instructions.size();
                if (size < 25 || size > 2500) continue;

                // Try flattening on a cloned instruction list; verify before committing!
                if (tryFlattenMethod(cn, mn)) {
                    flattened++;
                }
            }
        }
        return flattened;
    }

    private SimpleVerifier createVerifier(ClassNode cn) {
        Type currentType = Type.getObjectType(cn.name);
        Type superType = cn.superName != null ? Type.getObjectType(cn.superName) : null;
        List<Type> ifaceTypes = new ArrayList<>();
        if (cn.interfaces != null) {
            for (String itf : cn.interfaces) {
                ifaceTypes.add(Type.getObjectType(itf));
            }
        }
        boolean isIface = (cn.access & Opcodes.ACC_INTERFACE) != 0;
        return new SimpleVerifier(ASM_API, currentType, superType, ifaceTypes, isIface) {
            @Override
            protected boolean isInterface(Type type) {
                if (type.getSort() != Type.OBJECT) return false;
                ClassMeta m = classpathMeta.get(type.getInternalName());
                return m != null && m.isInterface;
            }

            @Override
            protected Type getSuperClass(Type type) {
                if (type.getSort() == Type.ARRAY) return Type.getObjectType("java/lang/Object");
                if (type.getSort() != Type.OBJECT) return null;
                ClassMeta m = classpathMeta.get(type.getInternalName());
                if (m == null || m.superName == null) return Type.getObjectType("java/lang/Object");
                return Type.getObjectType(m.superName);
            }

            @Override
            protected boolean isAssignableFrom(Type type1, Type type2) {
                if (type1.equals(type2)) return true;
                if (type1.equals(Type.getObjectType("java/lang/Object"))) return true;
                if (type2.equals(SimpleVerifier.NULL_TYPE)) {
                    return type1.getSort() == Type.OBJECT || type1.getSort() == Type.ARRAY;
                }
                if (type1.getSort() == Type.OBJECT && type2.getSort() == Type.OBJECT) {
                    return ObfuscateJar.this.isAssignableFrom(type1.getInternalName(), type2.getInternalName());
                }
                return false;
            }
        };
    }

    private boolean tryFlattenMethod(ClassNode cn, MethodNode mn) {
        // Analyze original method with SimpleVerifier to get exact reference types & stack-height-0 boundaries
        Frame<BasicValue>[] frames;
        try {
            Analyzer<BasicValue> analyzer = new Analyzer<>(createVerifier(cn));
            frames = analyzer.analyze(cn.name, mn);
        } catch (Throwable t) {
            return false;
        }

        AbstractInsnNode[] insns = mn.instructions.toArray();
        if (insns.length == 0 || frames.length != insns.length) return false;

        // Collect all jump target labels so every jump target starts a block
        Set<LabelNode> jumpTargets = new HashSet<>();
        for (AbstractInsnNode insn : insns) {
            if (insn instanceof JumpInsnNode) {
                jumpTargets.add(((JumpInsnNode) insn).label);
            } else if (insn instanceof TableSwitchInsnNode) {
                TableSwitchInsnNode ts = (TableSwitchInsnNode) insn;
                jumpTargets.add(ts.dflt);
                jumpTargets.addAll(ts.labels);
            } else if (insn instanceof LookupSwitchInsnNode) {
                LookupSwitchInsnNode ls = (LookupSwitchInsnNode) insn;
                jumpTargets.add(ls.dflt);
                jumpTargets.addAll(ls.labels);
            }
        }

        // Only flatten methods where every jump target has stack height 0 (standard Java bytecode)
        Map<LabelNode, Integer> labelIndex = new IdentityHashMap<>();
        for (int i = 0; i < insns.length; i++) {
            if (insns[i] instanceof LabelNode) {
                labelIndex.put((LabelNode) insns[i], i);
            }
        }
        for (LabelNode target : jumpTargets) {
            Integer idx = labelIndex.get(target);
            if (idx == null || frames[idx] == null || frames[idx].getStackSize() != 0) {
                return false;
            }
        }

        // Also bail if any frame has UNINITIALIZED_VALUE in locals (rare outside <init>)
        for (Frame<BasicValue> f : frames) {
            if (f == null) continue;
            for (int l = 0; l < f.getLocals(); l++) {
                BasicValue v = f.getLocal(l);
                if (v != null && v.getType() == null && v != BasicValue.UNINITIALIZED_VALUE) {
                    return false;
                }
            }
        }

        // Split into basic blocks at:
        // - index 0
        // - every jumpTarget label
        // - instruction immediately after any JumpInsnNode / Switch / Return / Throw (if stack == 0)
        // - plus split long linear blocks every ~18 insns at stack == 0 boundaries
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        int lastSplit = 0;
        for (int i = 1; i < insns.length; i++) {
            Frame<BasicValue> f = frames[i];
            if (f == null || f.getStackSize() != 0) continue;
            AbstractInsnNode prev = insns[i - 1];
            boolean afterTerm = isTerminator(prev);
            boolean isTarget = (insns[i] instanceof LabelNode) && jumpTargets.contains(insns[i]);
            boolean periodic = (i - lastSplit >= 18) && !(insns[i] instanceof LabelNode) && !(insns[i] instanceof LineNumberNode);
            if (afterTerm || isTarget || periodic) {
                starts.add(i);
                lastSplit = i;
            }
        }

        int blockCount = starts.size();
        if (blockCount < 3 || blockCount > 48) return false;

        // Map original LabelNodes to block index if they sit at the start of a block (skipping adjacent labels)
        Map<LabelNode, Integer> labelToBlock = new IdentityHashMap<>();
        for (int b = 0; b < blockCount; b++) {
            int s = starts.get(b);
            int e = (b + 1 < blockCount) ? starts.get(b + 1) : insns.length;
            for (int i = s; i < e; i++) {
                if (insns[i] instanceof LabelNode) {
                    labelToBlock.put((LabelNode) insns[i], b);
                } else if (!(insns[i] instanceof LineNumberNode) && !(insns[i] instanceof FrameNode)) {
                    break;
                }
            }
        }
        // Verify every jump target maps cleanly to a block start
        for (LabelNode target : jumpTargets) {
            if (!labelToBlock.containsKey(target)) return false;
        }

        // Determine types of all non-parameter local variables so we can default-initialize them before the dispatcher
        int paramLocals = (mn.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
        for (Type argType : Type.getArgumentTypes(mn.desc)) {
            paramLocals += argType.getSize();
        }
        int maxLocal = Math.max(mn.maxLocals, paramLocals);
        Type[] localTypes = new Type[maxLocal];
        for (Frame<BasicValue> f : frames) {
            if (f == null) continue;
            for (int l = paramLocals; l < Math.min(f.getLocals(), maxLocal); l++) {
                BasicValue bv = f.getLocal(l);
                if (bv != null && bv != BasicValue.UNINITIALIZED_VALUE && bv.getType() != null) {
                    Type t = bv.getType();
                    if (localTypes[l] == null) {
                        localTypes[l] = t;
                    } else if (!localTypes[l].equals(t)) {
                        // Local slot reused with different types across method -> skip flattening to guarantee 100% valid frames
                        return false;
                    }
                }
            }
        }

        // Allocate stateVar local
        int stateVar = maxLocal;
        int xorMask = rng.nextInt(0x3FFFFFFF) + 1;
        int[] stateKeys = new int[blockCount];
        Set<Integer> usedKeys = new HashSet<>();
        for (int b = 0; b < blockCount; b++) {
            int k;
            do {
                k = rng.nextInt(0x3FFFFFFF) + 1;
            } while (!usedKeys.add(k));
            stateKeys[b] = k;
        }

        LabelNode dispatchLabel = new LabelNode();
        LabelNode trapLabel = new LabelNode();
        LabelNode[] blockLabels = new LabelNode[blockCount];
        for (int b = 0; b < blockCount; b++) {
            blockLabels[b] = new LabelNode();
        }

        // Build each block's rewritten instruction list (cloned safely)
        Map<LabelNode, LabelNode> cloneLabels = new IdentityHashMap<>();
        for (AbstractInsnNode insn : insns) {
            if (insn instanceof LabelNode) {
                cloneLabels.put((LabelNode) insn, new LabelNode());
            }
        }

        List<InsnList> blockBodies = new ArrayList<>(blockCount);
        for (int b = 0; b < blockCount; b++) {
            int s = starts.get(b);
            int e = (b + 1 < blockCount) ? starts.get(b + 1) : insns.length;
            InsnList body = new InsnList();
            body.add(blockLabels[b]);

            boolean endsWithTerminator = false;
            for (int i = s; i < e; i++) {
                AbstractInsnNode insn = insns[i];
                if (insn instanceof FrameNode || insn instanceof LineNumberNode) continue;
                boolean isLast = (i == e - 1);

                if (insn instanceof JumpInsnNode) {
                    JumpInsnNode j = (JumpInsnNode) insn;
                    int targetBlock = labelToBlock.get(j.label);
                    if (j.getOpcode() == Opcodes.GOTO) {
                        body.add(pushInt(stateKeys[targetBlock] ^ xorMask));
                        body.add(new VarInsnNode(Opcodes.ISTORE, stateVar));
                        body.add(new JumpInsnNode(Opcodes.GOTO, dispatchLabel));
                        endsWithTerminator = true;
                    } else {
                        // Conditional jump: if taken -> set state = targetBlock; else fall through to next block
                        if (!isLast || b + 1 >= blockCount) return false;
                        LabelNode takenLabel = new LabelNode();
                        body.add(new JumpInsnNode(j.getOpcode(), takenLabel));
                        body.add(pushInt(stateKeys[b + 1] ^ xorMask));
                        body.add(new VarInsnNode(Opcodes.ISTORE, stateVar));
                        body.add(new JumpInsnNode(Opcodes.GOTO, dispatchLabel));
                        body.add(takenLabel);
                        body.add(pushInt(stateKeys[targetBlock] ^ xorMask));
                        body.add(new VarInsnNode(Opcodes.ISTORE, stateVar));
                        body.add(new JumpInsnNode(Opcodes.GOTO, dispatchLabel));
                        endsWithTerminator = true;
                    }
                } else if (insn instanceof TableSwitchInsnNode || insn instanceof LookupSwitchInsnNode) {
                    // Keep original switch intact by remapping its targets to blockLabels
                    if (insn instanceof TableSwitchInsnNode) {
                        TableSwitchInsnNode ts = (TableSwitchInsnNode) insn;
                        LabelNode[] newLabels = new LabelNode[ts.labels.size()];
                        for (int k = 0; k < newLabels.length; k++) {
                            newLabels[k] = blockLabels[labelToBlock.get(ts.labels.get(k))];
                        }
                        body.add(new TableSwitchInsnNode(ts.min, ts.max, blockLabels[labelToBlock.get(ts.dflt)], newLabels));
                    } else {
                        LookupSwitchInsnNode ls = (LookupSwitchInsnNode) insn;
                        int[] keys = new int[ls.keys.size()];
                        LabelNode[] newLabels = new LabelNode[ls.labels.size()];
                        for (int k = 0; k < keys.length; k++) {
                            keys[k] = ls.keys.get(k);
                            newLabels[k] = blockLabels[labelToBlock.get(ls.labels.get(k))];
                        }
                        body.add(new LookupSwitchInsnNode(blockLabels[labelToBlock.get(ls.dflt)], keys, newLabels));
                    }
                    endsWithTerminator = true;
                } else {
                    body.add(insn.clone(cloneLabels));
                    if (isReturnOrThrow(insn.getOpcode())) {
                        endsWithTerminator = true;
                    }
                }
            }
            if (!endsWithTerminator) {
                if (b + 1 >= blockCount) return false;
                body.add(pushInt(stateKeys[b + 1] ^ xorMask));
                body.add(new VarInsnNode(Opcodes.ISTORE, stateVar));
                body.add(new JumpInsnNode(Opcodes.GOTO, dispatchLabel));
            }
            blockBodies.add(body);
        }

        // Assemble flattened instruction list
        InsnList flat = new InsnList();
        // Default-initialize non-param locals (handles wide types properly)
        for (int l = paramLocals; l < maxLocal; l++) {
            Type t = localTypes[l];
            if (t == null) continue;
            switch (t.getSort()) {
                case Type.BOOLEAN:
                case Type.BYTE:
                case Type.CHAR:
                case Type.SHORT:
                case Type.INT:
                    flat.add(new InsnNode(Opcodes.ICONST_0));
                    flat.add(new VarInsnNode(Opcodes.ISTORE, l));
                    break;
                case Type.FLOAT:
                    flat.add(new InsnNode(Opcodes.FCONST_0));
                    flat.add(new VarInsnNode(Opcodes.FSTORE, l));
                    break;
                case Type.LONG:
                    flat.add(new InsnNode(Opcodes.LCONST_0));
                    flat.add(new VarInsnNode(Opcodes.LSTORE, l));
                    l++;
                    break;
                case Type.DOUBLE:
                    flat.add(new InsnNode(Opcodes.DCONST_0));
                    flat.add(new VarInsnNode(Opcodes.DSTORE, l));
                    l++;
                    break;
                default:
                    flat.add(new InsnNode(Opcodes.ACONST_NULL));
                    flat.add(new VarInsnNode(Opcodes.ASTORE, l));
                    break;
            }
        }

        // stateVar = stateKeys[0] ^ xorMask
        flat.add(pushInt(stateKeys[0] ^ xorMask));
        flat.add(new VarInsnNode(Opcodes.ISTORE, stateVar));

        // Dispatcher: LOOKUPSWITCH (sorted by stateKey)
        Integer[] orderByKey = new Integer[blockCount];
        for (int b = 0; b < blockCount; b++) orderByKey[b] = b;
        Arrays.sort(orderByKey, (a, b) -> Integer.compare(stateKeys[a], stateKeys[b]));
        int[] sortedKeys = new int[blockCount];
        LabelNode[] sortedLabels = new LabelNode[blockCount];
        for (int i = 0; i < blockCount; i++) {
            sortedKeys[i] = stateKeys[orderByKey[i]];
            sortedLabels[i] = blockLabels[orderByKey[i]];
        }

        flat.add(dispatchLabel);
        flat.add(new VarInsnNode(Opcodes.ILOAD, stateVar));
        flat.add(pushInt(xorMask));
        flat.add(new InsnNode(Opcodes.IXOR));
        flat.add(new LookupSwitchInsnNode(trapLabel, sortedKeys, sortedLabels));

        // Shuffle physical block layout
        List<Integer> shuffled = new ArrayList<>(blockCount);
        for (int b = 0; b < blockCount; b++) shuffled.add(b);
        Collections.shuffle(shuffled, rng);
        for (int b : shuffled) {
            flat.add(blockBodies.get(b));
        }

        // Trap default: aconst_null; athrow
        flat.add(trapLabel);
        flat.add(new InsnNode(Opcodes.ACONST_NULL));
        flat.add(new InsnNode(Opcodes.ATHROW));

        // Swap in temporarily and verify with ASM BasicVerifier!
        InsnList origInsns = mn.instructions;
        List<LocalVariableNode> origLvs = mn.localVariables;
        int origMaxLocals = mn.maxLocals;
        int origMaxStack = mn.maxStack;

        mn.instructions = flat;
        mn.localVariables = null;
        mn.maxLocals = stateVar + 1;
        mn.maxStack = Math.max(origMaxStack, 4) + 2;

        // Verify flattened method with exact SimpleVerifier before committing!
        try {
            Analyzer<BasicValue> verifier = new Analyzer<>(createVerifier(cn));
            verifier.analyze(cn.name, mn);
            return true;
        } catch (Throwable failed) {
            // Roll back cleanly if anything failed verification
            mn.instructions = origInsns;
            mn.localVariables = origLvs;
            mn.maxLocals = origMaxLocals;
            mn.maxStack = origMaxStack;
            return false;
        }
    }

    private static boolean isTerminator(AbstractInsnNode insn) {
        int op = insn.getOpcode();
        return insn instanceof JumpInsnNode
            || insn instanceof TableSwitchInsnNode
            || insn instanceof LookupSwitchInsnNode
            || isReturnOrThrow(op);
    }

    private static boolean isReturnOrThrow(int op) {
        return op == Opcodes.RETURN || op == Opcodes.IRETURN || op == Opcodes.LRETURN
            || op == Opcodes.FRETURN || op == Opcodes.DRETURN || op == Opcodes.ARETURN
            || op == Opcodes.ATHROW;
    }

    private static AbstractInsnNode pushInt(int v) {
        if (v >= -1 && v <= 5) return new InsnNode(Opcodes.ICONST_0 + v);
        if (v >= Byte.MIN_VALUE && v <= Byte.MAX_VALUE) return new IntInsnNode(Opcodes.BIPUSH, v);
        if (v >= Short.MIN_VALUE && v <= Short.MAX_VALUE) return new IntInsnNode(Opcodes.SIPUSH, v);
        return new LdcInsnNode(v);
    }

    private static String uniqueFieldName(ClassNode cn, String base) {
        Set<String> used = new HashSet<>();
        for (FieldNode fn : cn.fields) used.add(fn.name);
        String name = base;
        int i = 0;
        while (used.contains(name)) name = base + (i++);
        return name;
    }

    private static String uniqueMethodName(ClassNode cn, String base) {
        Set<String> used = new HashSet<>();
        for (MethodNode mn : cn.methods) used.add(mn.name);
        String name = base;
        int i = 0;
        while (used.contains(name)) name = base + (i++);
        return name;
    }

    private static MethodNode getOrCreateClinit(ClassNode cn) {
        for (MethodNode mn : cn.methods) {
            if (mn.name.equals("<clinit>") && mn.desc.equals("()V")) {
                return mn;
            }
        }
        MethodNode clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.instructions.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(clinit);
        return clinit;
    }

    private int writeJar(File output) throws IOException {
        int verified = 0;
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(output))) {
            for (ClassNode cn : ownClasses.values()) {
                // Strip debug metadata
                cn.sourceFile = null;
                cn.sourceDebug = null;
                for (MethodNode mn : cn.methods) {
                    mn.localVariables = null;
                }
                ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                    @Override
                    protected String getCommonSuperClass(String type1, String type2) {
                        return computeCommonSuper(type1, type2);
                    }
                };
                cn.accept(cw);
                byte[] bytes = cw.toByteArray();

                // Quick BasicVerifier pass on emitted bytecode
                ClassReader vr = new ClassReader(bytes);
                ClassNode vcn = new ClassNode();
                vr.accept(vcn, 0);
                for (MethodNode vmn : vcn.methods) {
                    if ((vmn.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                    try {
                        new Analyzer<>(new BasicVerifier()).analyze(vcn.name, vmn);
                    } catch (Throwable t) {
                        throw new IllegalStateException("Bytecode verification failed on " + vcn.name + "." + vmn.name + vmn.desc, t);
                    }
                }
                verified++;

                ZipEntry entry = new ZipEntry(cn.name + ".class");
                zos.putNextEntry(entry);
                zos.write(bytes);
                zos.closeEntry();
            }
            for (Map.Entry<String, byte[]> res : resources.entrySet()) {
                ZipEntry entry = new ZipEntry(res.getKey());
                zos.putNextEntry(entry);
                zos.write(res.getValue());
                zos.closeEntry();
            }
        }
        return verified;
    }

    private String computeCommonSuper(String type1, String type2) {
        if (type1 == null || type2 == null) return "java/lang/Object";
        if (type1.startsWith("L") && type1.endsWith(";")) type1 = type1.substring(1, type1.length() - 1);
        if (type2.startsWith("L") && type2.endsWith(";")) type2 = type2.substring(1, type2.length() - 1);
        if (type1.startsWith("[") || type2.startsWith("[")) return "java/lang/Object";
        if ("java/lang/Object".equals(type1) || "java/lang/Object".equals(type2)) return "java/lang/Object";
        if (type1.equals(type2)) return type1;
        if (isAssignableFrom(type1, type2)) return type1;
        if (isAssignableFrom(type2, type1)) return type2;
        ClassMeta m1 = classpathMeta.get(type1);
        ClassMeta m2 = classpathMeta.get(type2);
        if (m1 == null || m2 == null || m1.isInterface || m2.isInterface) return "java/lang/Object";
        String cur = m1.superName;
        while (cur != null && !"java/lang/Object".equals(cur)) {
            if (isAssignableFrom(cur, type2)) return cur;
            ClassMeta mc = classpathMeta.get(cur);
            cur = mc != null ? mc.superName : null;
        }
        return "java/lang/Object";
    }

    private boolean isAssignableFrom(String target, String candidate) {
        if ("java/lang/Object".equals(target) || target.equals(candidate)) return true;
        Deque<String> q = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        q.add(candidate);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (cur == null || !seen.add(cur)) continue;
            if (target.equals(cur)) return true;
            ClassMeta m = classpathMeta.get(cur);
            if (m == null) continue;
            if (m.superName != null) q.add(m.superName);
            q.addAll(m.interfaces);
        }
        return false;
    }
}
