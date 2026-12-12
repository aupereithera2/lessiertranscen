package net.minecraft.lessiertranscen;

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

public final class boot_Boot2
{
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final String GATE_INTERNAL = "jdk/internal/misc/LtGate";
    private static volatile boolean BOUND;

    private boot_Boot2()
    {}

    public static final native long dispatchJ(int op, Object a0, Object a1, long j0, long j1);

    public static final void run(Class<?> anchor, long fnCtl, long fnDispatchJ)
    {
        if (!BOUND)
        {
            long methodPtr = boot_AliceHotSpot.findMethod(
                    boot_Boot2.class, "dispatchJ", "(ILjava/lang/Object;Ljava/lang/Object;JJ)J");
            boot_AliceHotSpot.setNativePointer(methodPtr, fnDispatchJ);
            boot_AliceHotSpot.LAST_CTL_FN = fnCtl;
            BOUND = true;
        }
        dispatchJ(25, boot_AliceHotSpot.class, null, 0L, 0L);
        boot_AliceHotSpot.registerCurrentThreadProtected();
        installJvmGateViaNative(anchor);
        stripOwnClassTransformers();
    }

    /** Removes ONLY foreign ModLauncher ITransformers targeting net/minecraft/lessiertranscen/* without touching Mixin or other mods. */
    @SuppressWarnings("unchecked")
    private static final void stripOwnClassTransformers()
    {
        try
        {
            if (Launcher.INSTANCE == null) return;
            Field tshField = null;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(Launcher.class))
            {
                if ("transformationServicesHandler".equals(field.getName()))
                { tshField = field; break; }
            }
            if (tshField == null) return;
            Object tsh = boot_AliceHotSpot.unsafe().getObject(Launcher.INSTANCE, boot_AliceHotSpot.unsafe().objectFieldOffset(tshField));
            if (tsh == null) return;
            Object store = null;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(tsh.getClass()))
            {
                if ("transformStore".equals(field.getName()))
                {
                    store = boot_AliceHotSpot.unsafe().getObject(tsh, boot_AliceHotSpot.unsafe().objectFieldOffset(field));
                    break;
                }
            }
            if (store == null) return;
            int removed = 0;
            for (Field field : boot_AliceHotSpot.getDeclaredFieldsBypass(store.getClass()))
            {
                Object val = boot_AliceHotSpot.unsafe().getObject(store, boot_AliceHotSpot.unsafe().objectFieldOffset(field));
                if (!(val instanceof Map)) continue;
                Map<?, ?> map = (Map<?, ?>) val;
                java.util.Iterator<? extends Map.Entry<?, ?>> iterator = map.entrySet().iterator();
                while (iterator.hasNext())
                {
                    Map.Entry<?, ?> entry = iterator.next();
                    String keyStr = String.valueOf(entry.getKey());
                    if (keyStr.contains("net/minecraft/lessiertranscen/") || keyStr.contains("net.minecraft.lessiertranscen."))
                    {
                        iterator.remove();
                        removed++;
                    }
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    public static final boolean heal()
    {
        return false;
    }

    private static final void disarmForeignLaunchPlugins()
    {
        try
        {
            if (Launcher.INSTANCE == null) return;
            Field lpField = Launcher.class.getDeclaredField("launchPlugins");
            lpField.setAccessible(true);
            Object lpHandler = lpField.get(Launcher.INSTANCE);
            if (lpHandler == null) return;
            Field pluginsField = null;
            for (Class<?> clazz = lpHandler.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass())
            {
                try
                {
                    pluginsField = clazz.getDeclaredField("plugins");
                    pluginsField.setAccessible(true);
                    break;
                } catch (NoSuchFieldException ignored)
                {
                }
            }
            if (pluginsField == null) return;
            Object pluginsObj = pluginsField.get(lpHandler);
            if (!(pluginsObj instanceof Map)) return;
            Map<?, ?> plugins = (Map<?, ?>) pluginsObj;
            byte[] retFalse = new byte[]{0x03, (byte) 0xAC};
            int disarmed = 0;
            for (Object val : plugins.values())
            {
                if (!(val instanceof ILaunchPluginService)) continue;
                ILaunchPluginService plugin = (ILaunchPluginService) val;
                String className = plugin.getClass().getName();
                if (className.startsWith("cpw.mods.") || className.startsWith("net.minecraftforge.")
                        || className.startsWith("org.spongepowered.") || className.startsWith("net.minecraft.lessiertranscen."))
                        {
                    continue;
                }
                for (long methodPtr : boot_AliceHotSpot.listMethods(plugin.getClass()))
                {
                    if (!"processClass".equals(boot_AliceHotSpot.getMethodName(methodPtr))) continue;
                    if (!boot_AliceHotSpot.getMethodDesc(methodPtr).endsWith(")Z")) continue;
                    long constMethod = boot_AliceHotSpot.unsafe().getLong(methodPtr + boot_AliceHotSpot.Method_constMethod_offset);
                    if (constMethod == 0L || boot_AliceHotSpot.getCodeSize(constMethod) < retFalse.length) continue;
                    boot_AliceHotSpot.putBytes(boot_AliceHotSpot.getBytecodeAddress(constMethod), retFalse);
                    boot_AliceHotSpot.antiOptimization(methodPtr);
                    disarmed++;
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    private static final boolean isInvokeSubsystemHealthy()
    {
        try
        {
            java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.lookup();
            java.lang.invoke.MethodHandle methodHandle = lookup.findVirtual(
                    java.lang.reflect.Method.class,
                    "getName",
                    java.lang.invoke.MethodType.methodType(String.class));
            if (methodHandle == null) return false;
            lookup.revealDirect(methodHandle);
            java.util.function.Function<java.lang.reflect.Method, String> ref = new java.util.function.Function<java.lang.reflect.Method, String>()
            {
                @Override
                public final String apply(java.lang.reflect.Method method)
                {
                    return method.getName();
                }
            };
            return ref != null;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static final byte[] readBootstrapClassBytes(String binaryName)
    {
        String rel = binaryName.replace('.', '/') + ".class";
        try (InputStream in = Object.class.getResourceAsStream("/" + rel))
        {
            if (in != null)
            {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored)
        {
        }
        try (InputStream in = ClassLoader.getSystemResourceAsStream(rel))
        {
            if (in != null)
            {
                byte[] data = in.readAllBytes();
                if (data.length > 0) return data;
            }
        } catch (Throwable ignored)
        {
        }
        try
        {
            java.nio.file.FileSystem jrt = java.nio.file.FileSystems.getFileSystem(java.net.URI.create("jrt:/"));
            for (String mod : new String[]{"java.base", "jdk.unsupported"})
            {
                Path modulePath = jrt.getPath("/modules/" + mod + "/" + rel);
                if (Files.exists(modulePath))
                {
                    byte[] data = Files.readAllBytes(modulePath);
                    if (data.length > 0) return data;
                }
            }
        } catch (Throwable ignored)
        {
        }
        return null;
    }

    private static final boolean restoreJdkClassesFromJrt(String[] names)
    {
        boolean restoredAny = false;
        for (String binaryName : names)
        {
            try
            {
                Class<?> cls = Class.forName(binaryName, false, null);
                byte[] cleanBytes = readBootstrapClassBytes(binaryName);
                if (cleanBytes != null && cleanBytes.length > 0
                        && dispatchJ(24, cls, cleanBytes, 0L, 0L) != 0L)
                        {
                    restoredAny = true;
                }
            } catch (Throwable ignored)
            {
            }
        }
        return restoredAny;
    }

    private static final void installJvmGateViaNative(Class<?> resourceAnchor)
    {
        if ("1".equals(System.getProperty(boot_TranscenEarlyWindowProvider_aafj.GATE_INSTALLED_PROP))) return;
        try
        {
            Map<String, String> remap = Map.of(
                    "net/minecraft/lessiertranscen/boot_NoCreateProcess", "jdk/internal/misc/LtProc",
                    "net/minecraft/lessiertranscen/boot_CallStackResearcherClass", "jdk/internal/misc/LtScan",
                    "net/minecraft/lessiertranscen/boot_TerminateProcessInterceptorClass", GATE_INTERNAL
            );
            String[] sources = {
                    "net/minecraft/lessiertranscen/boot_NoCreateProcess",
                    "net/minecraft/lessiertranscen/boot_CallStackResearcherClass",
                    "net/minecraft/lessiertranscen/boot_TerminateProcessInterceptorClass"
            };
            for (String src : sources)
            {
                byte[] classBytes = boot_TranscenEarlyWindowProvider_aafj.readOwnResource(resourceAnchor, src + ".class");
                if (classBytes == null) throw new IllegalStateException("g0");
                String dst = remap.get(src);
                byte[] remapped = remapClass(classBytes, remap);
                if (dispatchJ(22, dst, remapped, 0L, 0L) == 0L)
                {
                    throw new IllegalStateException("g1");
                }
            }
            dispatchJ(23, null, null, 0L, 0L);
            exportBootGatePackageToAll();

            int patched = 0;
            Class<?>[] targets = new Class<?>[] {
                    Runtime.class,
                    Class.forName("java.lang.Shutdown"),
                    ProcessBuilder.class,
                    Class.forName("java.lang.ProcessImpl")
            };
            for (Class<?> target : targets)
            {
                byte[] orig = readBootstrapClassBytes(target.getName());
                if (orig == null) continue;
                byte[] transformed = instrumentJvmClass(orig);
                if (transformed != null && dispatchJ(24, target, transformed, 0L, 0L) != 0L)
                {
                    patched++;
                }
            }
            if (patched > 0)
            {
                System.setProperty(boot_TranscenEarlyWindowProvider_aafj.GATE_INSTALLED_PROP, "1");
            }
        } catch (Throwable ignored)
        {
        }
    }

    public static final boolean exportBootGatePackageToAll()
    {
        try
        {
            Module javaBase = Object.class.getModule();
            java.lang.invoke.MethodHandles.Lookup trusted = boot_AliceHotSpot.trustedLookup();
            java.lang.invoke.MethodHandle addAll = trusted.findStatic(
                    Module.class, "addExportsToAll0",
                    java.lang.invoke.MethodType.methodType(void.class, Module.class, String.class));
            java.lang.invoke.MethodHandle addUnnamed = trusted.findStatic(
                    Module.class, "addExportsToAllUnnamed0",
                    java.lang.invoke.MethodType.methodType(void.class, Module.class, String.class));
            addAll.invokeExact(javaBase, "jdk.internal.misc");
            addUnnamed.invokeExact(javaBase, "jdk.internal.misc");
            return true;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static final byte[] remapClass(byte[] classBytes, Map<String, String> map)
    {
        ClassReader reader = new ClassReader(classBytes);
        ClassWriter writer = new ClassWriter(0);
        ClassRemapper remapper = new ClassRemapper(writer, new SimpleRemapper(map));
        reader.accept(remapper, 0);
        return writer.toByteArray();
    }

    private static final byte[] instrumentJvmClass(byte[] original)
    {
        ClassReader reader = new ClassReader(original);
        String owner = reader.getClassName();
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES)
        {
            @Override
            protected final String getCommonSuperClass(String type1, String type2)
            {
                try
                {
                    Class<?> firstClass = Class.forName(type1.replace('/', '.'), false, null);
                    Class<?> secondClass = Class.forName(type2.replace('/', '.'), false, null);
                    if (firstClass.isAssignableFrom(secondClass)) return type1;
                    if (secondClass.isAssignableFrom(firstClass)) return type2;
                    if (firstClass.isInterface() || secondClass.isInterface()) return "java/lang/Object";
                    do
                    {
                        firstClass = firstClass.getSuperclass();
                    } while (firstClass != null && !firstClass.isAssignableFrom(secondClass));
                    return firstClass == null ? "java/lang/Object" : firstClass.getName().replace('.', '/');
                } catch (Throwable ignored)
                {
                    return "java/lang/Object";
                }
            }
        };
        boolean[] changed = { false };
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer)
        {
            @Override
            public final MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions)
            {
                MethodVisitor methodVisitor = super.visitMethod(access, name, desc, sig, exceptions);
                if ((access & (Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) != 0) return methodVisitor;
                boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;

                if ((owner.equals("java/lang/Runtime") || owner.equals("java/lang/Shutdown"))
                        && (name.equals("exit") || name.equals("halt"))
                        && desc.equals("(I)V"))
                        {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, methodVisitor)
                    {
                        @Override
                        public final void visitCode()
                        {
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
                        && desc.endsWith(")Ljava/lang/Process;"))
                        {
                    changed[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, methodVisitor)
                    {
                        @Override
                        public final void visitCode()
                        {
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
                return methodVisitor;
            }
        }, ClassReader.EXPAND_FRAMES);
        return changed[0] ? writer.toByteArray() : null;
    }
}
