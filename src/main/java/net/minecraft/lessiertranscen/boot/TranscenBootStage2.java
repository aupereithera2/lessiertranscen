package net.minecraft.lessiertranscen.boot;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

public final class TranscenBootStage2 {
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final String GATE_INTERNAL = "jdk/internal/misc/LtGate";
    private static volatile boolean BOUND;

    private TranscenBootStage2() {}

    public static final native long dispatchJ(int op, Object a0, Object a1, long j0, long j1);

    public static final void run(Class<?> anchor, long fnCtl, long fnDispatchJ) {
        if (!BOUND) {
            long mj = AliceHotSpot.findMethod(
                    TranscenBootStage2.class, "dispatchJ", "(ILjava/lang/Object;Ljava/lang/Object;JJ)J");
            AliceHotSpot.setNativePointer(mj, fnDispatchJ);
            AliceHotSpot.LAST_CTL_FN = fnCtl;
            BOUND = true;
        }
        dispatchJ(25, AliceHotSpot.class, null, 0L, 0L);
        AliceHotSpot.registerCurrentThreadProtected();
        installJvmGateViaNative(anchor);
        stripOwnClassTransformers();
    }

    /** Removes ONLY foreign ModLauncher ITransformers targeting net/minecraft/lessiertranscen/* without touching Mixin or other mods. */
    @SuppressWarnings("unchecked")
    private static final void stripOwnClassTransformers() {
        try {
            if (Launcher.INSTANCE == null) return;
            Field tshField = null;
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(Launcher.class)) {
                if ("transformationServicesHandler".equals(f.getName())) { tshField = f; break; }
            }
            if (tshField == null) return;
            Object tsh = AliceHotSpot.unsafe().getObject(Launcher.INSTANCE, AliceHotSpot.unsafe().objectFieldOffset(tshField));
            if (tsh == null) return;
            Object store = null;
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(tsh.getClass())) {
                if ("transformStore".equals(f.getName())) {
                    store = AliceHotSpot.unsafe().getObject(tsh, AliceHotSpot.unsafe().objectFieldOffset(f));
                    break;
                }
            }
            if (store == null) return;
            int removed = 0;
            for (Field f : AliceHotSpot.getDeclaredFieldsBypass(store.getClass())) {
                Object val = AliceHotSpot.unsafe().getObject(store, AliceHotSpot.unsafe().objectFieldOffset(f));
                if (!(val instanceof Map<?, ?> map)) continue;
                var it = map.entrySet().iterator();
                while (it.hasNext()) {
                    var entry = it.next();
                    String keyStr = String.valueOf(entry.getKey());
                    if (keyStr.contains("net/minecraft/lessiertranscen/") || keyStr.contains("net.minecraft.lessiertranscen.")) {
                        it.remove();
                        removed++;
                    }
                }
            }
            if (DEBUG && removed > 0) System.err.println("[lt-ts] stripped=" + removed);
        } catch (Throwable t) {
            if (DEBUG) t.printStackTrace(System.err);
        }
    }

    public static final boolean heal() {
        return false;
    }

    private static final void disarmForeignLaunchPlugins() {
        try {
            if (Launcher.INSTANCE == null) return;
            Field lpField = Launcher.class.getDeclaredField("launchPlugins");
            lpField.setAccessible(true);
            Object lpHandler = lpField.get(Launcher.INSTANCE);
            if (lpHandler == null) return;
            Field pluginsField = null;
            for (Class<?> c = lpHandler.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    pluginsField = c.getDeclaredField("plugins");
                    pluginsField.setAccessible(true);
                    break;
                } catch (NoSuchFieldException ignored) {
                }
            }
            if (pluginsField == null) return;
            Object pluginsObj = pluginsField.get(lpHandler);
            if (!(pluginsObj instanceof Map<?, ?> plugins)) return;
            byte[] retFalse = new byte[]{0x03, (byte) 0xAC};
            int disarmed = 0;
            for (Object val : plugins.values()) {
                if (!(val instanceof ILaunchPluginService plugin)) continue;
                String cn = plugin.getClass().getName();
                if (cn.startsWith("cpw.mods.") || cn.startsWith("net.minecraftforge.")
                        || cn.startsWith("org.spongepowered.") || cn.startsWith("net.minecraft.lessiertranscen.")) {
                    continue;
                }
                for (long m : AliceHotSpot.listMethods(plugin.getClass())) {
                    if (!"processClass".equals(AliceHotSpot.getMethodName(m))) continue;
                    if (!AliceHotSpot.getMethodDesc(m).endsWith(")Z")) continue;
                    long cm = AliceHotSpot.unsafe().getLong(m + AliceHotSpot.Method_constMethod_offset);
                    if (cm == 0L || AliceHotSpot.getCodeSize(cm) < retFalse.length) continue;
                    AliceHotSpot.putBytes(AliceHotSpot.getBytecodeAddress(cm), retFalse);
                    AliceHotSpot.antiOptimization(m);
                    disarmed++;
                }
            }
            if (DEBUG && disarmed > 0) System.err.println("[lt-lp] disarmed=" + disarmed);
        } catch (Throwable t) {
            if (DEBUG) t.printStackTrace(System.err);
        }
    }

    private static final boolean isInvokeSubsystemHealthy() {
        try {
            var lookup = java.lang.invoke.MethodHandles.lookup();
            var mh = lookup.findVirtual(
                    java.lang.reflect.Method.class,
                    "getName",
                    java.lang.invoke.MethodType.methodType(String.class));
            if (mh == null) return false;
            lookup.revealDirect(mh);
            java.util.function.Function<java.lang.reflect.Method, String> ref = java.lang.reflect.Method::getName;
            return ref != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final byte[] readBootstrapClassBytes(String binaryName) {
        String rel = binaryName.replace('.', '/') + ".class";
        try (InputStream in = Object.class.getResourceAsStream("/" + rel)) {
            if (in != null) {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored) {
        }
        try (InputStream in = ClassLoader.getSystemResourceAsStream(rel)) {
            if (in != null) {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored) {
        }
        try {
            java.nio.file.FileSystem jrt = java.nio.file.FileSystems.getFileSystem(java.net.URI.create("jrt:/"));
            for (String mod : new String[]{"java.base", "jdk.unsupported"}) {
                Path p = jrt.getPath("/modules/" + mod + "/" + rel);
                if (Files.exists(p)) {
                    byte[] data = Files.readAllBytes(p);
                    if (data.length > 0) return data;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final boolean restoreJdkClassesFromJrt(String[] names) {
        boolean restoredAny = false;
        for (String binaryName : names) {
            try {
                Class<?> cls = Class.forName(binaryName, false, null);
                byte[] cleanBytes = readBootstrapClassBytes(binaryName);
                if (cleanBytes != null && cleanBytes.length > 0
                        && dispatchJ(24, cls, cleanBytes, 0L, 0L) != 0L) {
                    restoredAny = true;
                }
            } catch (Throwable ignored) {
            }
        }
        return restoredAny;
    }

    private static final void installJvmGateViaNative(Class<?> resourceAnchor) {
        if ("1".equals(System.getProperty(TranscenEarlyWindowProvider_aafj.GATE_INSTALLED_PROP))) return;
        try {
            Map<String, String> remap = Map.of(
                    "net/minecraft/lessiertranscen/boot/TranscenDummyProcess", "jdk/internal/misc/LtProc",
                    "net/minecraft/lessiertranscen/boot/StackConsumer", "jdk/internal/misc/LtScan",
                    "net/minecraft/lessiertranscen/boot/TranscenJvmGate", GATE_INTERNAL
            );
            String[] sources = {
                    "net/minecraft/lessiertranscen/boot/TranscenDummyProcess",
                    "net/minecraft/lessiertranscen/boot/StackConsumer",
                    "net/minecraft/lessiertranscen/boot/TranscenJvmGate"
            };
            for (String src : sources) {
                byte[] classBytes = TranscenEarlyWindowProvider_aafj.readOwnResource(resourceAnchor, src + ".class");
                if (classBytes == null) throw new IllegalStateException("g0");
                String dst = remap.get(src);
                byte[] remapped = remapClass(classBytes, remap);
                if (dispatchJ(22, dst, remapped, 0L, 0L) == 0L) {
                    throw new IllegalStateException("g1");
                }
            }
            dispatchJ(23, null, null, 0L, 0L);

            int patched = 0;
            Class<?>[] targets = new Class<?>[] {
                    Runtime.class,
                    Class.forName("java.lang.Shutdown"),
                    ProcessBuilder.class,
                    Class.forName("java.lang.ProcessImpl")
            };
            for (Class<?> target : targets) {
                String res = target.getName().replace('.', '/') + ".class";
                byte[] orig;
                try (InputStream in = ClassLoader.getSystemResourceAsStream(res)) {
                    if (in == null) continue;
                    orig = in.readAllBytes();
                }
                byte[] transformed = instrumentJvmClass(orig);
                if (transformed != null && dispatchJ(24, target, transformed, 0L, 0L) != 0L) {
                    patched++;
                }
            }
            if (patched > 0) {
                System.setProperty(TranscenEarlyWindowProvider_aafj.GATE_INSTALLED_PROP, "1");
                if (DEBUG) System.err.println("[lt-g] " + patched);
            }
        } catch (Throwable t) {
            if (DEBUG) t.printStackTrace(System.err);
        }
    }

    private static final byte[] remapClass(byte[] classBytes, Map<String, String> map) {
        ClassReader cr = new ClassReader(classBytes);
        ClassWriter cw = new ClassWriter(0);
        ClassRemapper remapper = new ClassRemapper(cw, new SimpleRemapper(map));
        cr.accept(remapper, 0);
        return cw.toByteArray();
    }

    private static final byte[] instrumentJvmClass(byte[] original) {
        ClassReader cr = new ClassReader(original);
        String owner = cr.getClassName();
        ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected final String getCommonSuperClass(String type1, String type2) {
                try {
                    Class<?> c1 = Class.forName(type1.replace('/', '.'), false, null);
                    Class<?> c2 = Class.forName(type2.replace('/', '.'), false, null);
                    if (c1.isAssignableFrom(c2)) return type1;
                    if (c2.isAssignableFrom(c1)) return type2;
                    if (c1.isInterface() || c2.isInterface()) return "java/lang/Object";
                    do {
                        c1 = c1.getSuperclass();
                    } while (c1 != null && !c1.isAssignableFrom(c2));
                    return c1 == null ? "java/lang/Object" : c1.getName().replace('.', '/');
                } catch (Throwable ignored) {
                    return "java/lang/Object";
                }
            }
        };
        boolean[] changed = { false };
        cr.accept(new ClassVisitor(Opcodes.ASM9, cw) {
            @Override
            public final MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, desc, sig, exceptions);
                if ((access & (Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) != 0) return mv;
                boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;

                if ((owner.equals("java/lang/Runtime") || owner.equals("java/lang/Shutdown"))
                        && (name.equals("exit") || name.equals("halt"))
                        && desc.equals("(I)V")) {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override
                        public final void visitCode() {
                            super.visitCode();
                            Label allow = new Label();
                            super.visitVarInsn(Opcodes.ILOAD, isStatic ? 0 : 1);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, GATE_INTERNAL, "allowExit", "(I)Z", false);
                            super.visitJumpInsn(Opcodes.IFNE, allow);
                            super.visitInsn(Opcodes.RETURN);
                            super.visitLabel(allow);
                        }
                    };
                }

                if ((owner.equals("java/lang/ProcessBuilder") || owner.equals("java/lang/ProcessImpl"))
                        && name.equals("start")
                        && desc.endsWith(")Ljava/lang/Process;")) {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override
                        public final void visitCode() {
                            super.visitCode();
                            Label allow = new Label();
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, GATE_INTERNAL,
                                    "interceptProcess", "(Ljava/lang/Object;)Ljava/lang/Process;", false);
                            super.visitInsn(Opcodes.DUP);
                            super.visitJumpInsn(Opcodes.IFNULL, allow);
                            super.visitInsn(Opcodes.ARETURN);
                            super.visitLabel(allow);
                            super.visitInsn(Opcodes.POP);
                        }
                    };
                }
                return mv;
            }
        }, ClassReader.EXPAND_FRAMES);
        return changed[0] ? cw.toByteArray() : null;
    }
}
