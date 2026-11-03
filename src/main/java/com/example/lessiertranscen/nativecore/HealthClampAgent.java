package com.example.lessiertranscen.nativecore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.ProtectionDomain;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Layer 2 of the health override: rewrites the <em>declarations</em> of {@code getHealth()F} and
 * {@code isDeadOrDying()Z} in every class that is not already owned by the mixin ({@code LivingEntity})
 * or by this mod itself.
 *
 * <p>Injection keeps the operand stack shape: the entity is parked in a thread-local at method entry and
 * the hook has the very same primitive signature (F)F / (Z)Z, so no reference is ever pushed into a float
 * slot and no frame has to be recomputed - the earlier SWAP based version made the JVM's GC abort with
 * "Illegal class file encountered".
 */
public final class HealthClampAgent {
   private static final String STUB_CLASS = "com.example.lessiertranscen.nativecore.AgentStub";
   private static final Object LOCK = new Object();
   private static boolean attempted;
   private static volatile String deadName = "isDeadOrDying";
   static volatile Instrumentation INST;
   private static final java.util.Set<String> REDEFINED = java.util.concurrent.ConcurrentHashMap.newKeySet();

   private HealthClampAgent() {
   }

   /** Called reflectively by {@link AgentStub}, on the mod side where ASM resolves. */
   public static void agentCall(String arguments, Instrumentation instrumentation) {
      deadName = resolveDeadName();
      install(instrumentation);
   }

   private static String resolveDeadName() {
      try {
         return net.minecraftforge.fml.util.ObfuscationReflectionHelper
               .findMethod(net.minecraft.world.entity.LivingEntity.class, "isDeadOrDying")
               .getName();
      } catch (Throwable ignored) {
         return "isDeadOrDying";
      }
   }

   private static void install(Instrumentation instrumentation) {
      if (instrumentation == null) {
         return;
      }
      INST = instrumentation;
      try {
         instrumentation.addTransformer(new AgentTransformer(), true);
      } catch (Throwable ignored) {
         return;
      }
      // Classes that were already loaded when the agent attached never see AgentTransformer, which is
      // exactly how village_mod's KlassHacker kept generating hidden classes. Redefine just those that
      // reference Lookup.defineHiddenClass: redefineClasses swaps method bodies only (our rewrite adds no
      // methods), so it is legal, and it is scoped narrowly to avoid touching Mixin-transformed classes.
      Thread redefine = new Thread(() -> {
         for (int round = 0; round < 60; round++) {
            try {
               redefineLoaderHelpers(instrumentation);
            } catch (Throwable ignored) {
               // best effort, retry next round
            }
            try {
               Thread.sleep(1000L);
            } catch (InterruptedException interrupted) {
               Thread.currentThread().interrupt();
               return;
            }
         }
      }, "engendersans-redefine");
      redefine.setDaemon(true);
      redefine.start();
      // Deliberately no broad retransformClasses: Mixin owns most of those classes and a second pass makes
      // the JVM abort with "attempted duplicate class definition".
   }

   /**
    * The mixin owns LivingEntity and this mod owns its own classes; rewriting either on top of the other
    * mechanism produced classes the GC rejected.
    */
   private static boolean skip(String className) {
      return className.startsWith("com.example.lessiertranscen.")
            || "net.minecraft.world.entity.LivingEntity".equals(className);
   }

   /**
    * Attach and wait a bounded time before returning. Other mods load their transformer helpers during
    * setup events that run after our constructor; an asynchronous attach left those classes untransformed
    * (that is how village_mod's hidden-class generator slipped through).
    */
   public static void loadBlocking(long timeoutMillis) {
      Thread thread = new Thread(HealthClampAgent::load, "engendersans-health-clamp-agent");
      thread.setDaemon(true);
      thread.start();
      try {
         thread.join(timeoutMillis);
      } catch (InterruptedException interrupted) {
         Thread.currentThread().interrupt();
      }
   }

   public static void loadAsync() {
      Thread thread = new Thread(HealthClampAgent::load, "engendersans-health-clamp-agent");
      thread.setDaemon(true);
      thread.start();
   }

   private static void load() {
      synchronized (LOCK) {
         if (attempted) {
            return;
         }
         attempted = true;
      }
      try {
         File jar = writeAgentJar();
         allowSelfAttach();
         String pid = Long.toString(ProcessHandle.current().pid());
         Class<?> virtualMachine = Class.forName("com.sun.tools.attach.VirtualMachine");
         Object machine = virtualMachine.getMethod("attach", String.class).invoke(null, pid);
         try {
            virtualMachine.getMethod("loadAgent", String.class).invoke(machine, jar.getAbsolutePath());
         } finally {
            try {
               virtualMachine.getMethod("detach").invoke(machine);
            } catch (Throwable ignored) {
               // courtesy only
            }
         }
      } catch (Throwable ignored) {
         // no agent: mixin + call-site plugin still apply
      }
   }

   private static void allowSelfAttach() {
      try {
         System.setProperty("jdk.attach.allowAttachSelf", "true");
         Class<?> hotSpot = Class.forName("sun.tools.attach.HotSpotVirtualMachine");
         Field flag = hotSpot.getDeclaredField("ALLOW_ATTACH_SELF");
         Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
         Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
         theUnsafe.setAccessible(true);
         Object unsafe = theUnsafe.get(null);
         Method base = unsafeType.getMethod("staticFieldBase", Field.class);
         Method offset = unsafeType.getMethod("staticFieldOffset", Field.class);
         Method putBoolean = unsafeType.getMethod("putBoolean", Object.class, long.class, boolean.class);
         putBoolean.invoke(unsafe, base.invoke(unsafe, flag), offset.invoke(unsafe, flag), true);
      } catch (Throwable ignored) {
         // attach below reports the failure
      }
   }

   private static File writeAgentJar() throws Exception {
      Manifest manifest = new Manifest();
      Attributes attributes = manifest.getMainAttributes();
      attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
      attributes.put(new Attributes.Name("Agent-Class"), STUB_CLASS);
      attributes.put(new Attributes.Name("Premain-Class"), STUB_CLASS);
      attributes.put(new Attributes.Name("Can-Retransform-Classes"), "true");
      File jar = File.createTempFile("engendersans-agent", ".jar");
      jar.deleteOnExit();
      String path = STUB_CLASS.replace('.', '/') + ".class";
      try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar), manifest);
           InputStream in = HealthClampAgent.class.getClassLoader().getResourceAsStream(path)) {
         if (in == null) {
            throw new IllegalStateException("missing agent stub " + path);
         }
         out.putNextEntry(new JarEntry(path));
         in.transferTo(out);
         out.closeEntry();
      }
      return jar;
   }

   public static final class AgentTransformer implements ClassFileTransformer {
      @Override
      public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                              ProtectionDomain protectionDomain, byte[] classfileBuffer) {
         try {
            if (classfileBuffer == null || loader == null || className == null) {
               return null;
            }
            try {
               SUPERS.putIfAbsent(className, new ClassReader(classfileBuffer).getSuperName());
            } catch (Throwable ignored) {
               // header unreadable: no hierarchy info, the class is left alone
            }
            String dotted = className.replace('/', '.');
            if (dotted.startsWith("com.example.lessiertranscen.")) {
               return null;
            }
            return rewrite(classfileBuffer, dotted, loader);
         } catch (Throwable failure) {
            return null;
         }
      }
   }

   /** Classes the mixin already transforms; a second rewrite of the same class breaks its frames. */
   private static final java.util.Set<String> MIXIN_OWNED = java.util.Set.of(
         "net.minecraft.world.entity.LivingEntity",
         "net.minecraft.world.entity.Entity",
         "net.minecraft.network.syncher.SynchedEntityData");

   /** Infrastructure must never be rewritten. */
   private static final String[] EXCLUDED = {
         "net.minecraftforge.", "cpw.mods.", "org.spongepowered.", "org.objectweb.",
         "java.", "jdk.", "sun.", "com.sun.", "io.netty."
   };

   private static void agentLog(String message) {
      try {
         java.nio.file.Files.writeString(
               new java.io.File(System.getProperty("user.dir", "."), "engendersans-agent.log").toPath(),
               message + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8,
               java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      } catch (Throwable ignored) {
         // diagnostics only
      }
   }

   /** Redefines every already-loaded class that calls Lookup.defineHiddenClass. */
   private static void redefineLoaderHelpers(Instrumentation instrumentation) {
      int patched = 0;
      int failed = 0;
      for (Class<?> type : instrumentation.getAllLoadedClasses()) {
         try {
            if (!instrumentation.isModifiableClass(type) || type.isHidden() || type.isInterface()) {
               continue;
            }
            String dotted = type.getName();
            if (isExcluded(dotted) || dotted.startsWith("com.example.lessiertranscen.")) {
               continue;
            }
            if (REDEFINED.contains(dotted)) {
               continue;
            }
            byte[] original = readBytes(type);
            if (original == null || !containsBytes(original, "defineHiddenClass")) {
               continue;
            }
            byte[] patchedBytes = rewrite(original, dotted, type.getClassLoader());
            if (patchedBytes == null) {
               // no call site to change in this class: nothing to redefine
               if (containsBytes(original, "MethodHandles$Lookup")) {
                  agentLog("SKIP no-rewrite " + dotted);
               }
               continue;
            }
            instrumentation.redefineClasses(
                  new java.lang.instrument.ClassDefinition(type, patchedBytes));
            REDEFINED.add(dotted);
            patched++;
            agentLog("REDEFINED " + dotted);
         } catch (Throwable failure) {
            failed++;
            agentLog("REDEFINE-FAILED " + type.getName() + " " + failure);
         }
      }
      if (patched + failed > 0) {
         agentLog("REDEFINE done patched=" + patched + " failed=" + failed);
      }
   }

   private static byte[] readBytes(Class<?> type) {
      String resource = type.getName().replace('.', '/') + ".class";
      ClassLoader loader = type.getClassLoader();
      try (java.io.InputStream in = loader == null
            ? ClassLoader.getSystemResourceAsStream(resource)
            : loader.getResourceAsStream(resource)) {
         return in == null ? null : in.readAllBytes();
      } catch (Throwable failure) {
         return null;
      }
   }

   private static boolean isExcluded(String dotted) {
      for (String prefix : EXCLUDED) {
         if (dotted.startsWith(prefix)) {
            return true;
         }
      }
      return false;
   }

   /** name -> superName for every class this transformer has seen, in internal form. */
   private static final java.util.Map<String, String> SUPERS = new java.util.concurrent.ConcurrentHashMap<>();

   /**
    * True when the owner type is LivingEntity or one of its subclasses. Resolution walks the superclass
    * chain recorded from classes already seen; it never loads a class, because loading during a
    * transform re-enters the pipeline and made the JVM abort with "attempted duplicate class
    * definition" for the very class being defined.
    */
   private static boolean isLiving(String internalName) {
      String current = internalName;
      for (int guard = 0; current != null && guard < 16; guard++) {
         if ("net/minecraft/world/entity/LivingEntity".equals(current)) {
            return true;
         }
         current = SUPERS.get(current);
      }
      return false;
   }

   private static boolean matchesHealthCall(String name, String descriptor) {
      if ("()F".equals(descriptor)) {
         return "m_21223_".equals(name) || "getHealth".equals(name);
      }
      if ("()Z".equals(descriptor)) {
         return "m_21224_".equals(name) || "isDeadOrDying".equals(name)
               || "m_6084_".equals(name) || "isAlive".equals(name) || deadName.equals(name);
      }
      return false;
   }

   /**
    * Layer 3: redirects every call site of getHealth / isDeadOrDying / isAlive to our hooks, so a class
    * that keeps its own implementation can no longer feed the vanilla health system. Declarations are
    * rewritten in the same pass for classes the mixin does not own.
    */
   static byte[] rewrite(byte[] classfileBuffer, String dotted, ClassLoader loader) {
      final boolean excluded = isExcluded(dotted);
      final boolean mixinOwned = MIXIN_OWNED.contains(dotted);
      if (excluded && mixinOwned) {
         return null;
      }
      if (containsHook(classfileBuffer) && containsReadHook(classfileBuffer)) {
         return null;
      }
      ClassReader reader = new ClassReader(classfileBuffer);
      ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
      boolean[] changed = {false};
      reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
         @Override
         public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                          String[] exceptions) {
            MethodVisitor inner = super.visitMethod(access, name, descriptor, signature, exceptions);
            // static: a utility class can also own a tick()V (omnimobs' RemoveDeadEntities), and ALOAD 0
            // would make the verifier reject the class with "Bad local variable type".
            final boolean tickMethod = !excluded && !mixinOwned && (access & Opcodes.ACC_STATIC) == 0
                  && "()V".equals(descriptor) && ("m_8119_".equals(name) || "tick".equals(name));
            final boolean declaration = !excluded && !mixinOwned && (access & Opcodes.ACC_STATIC) == 0
                  && (("()F".equals(descriptor) && ("m_21223_".equals(name) || "getHealth".equals(name)))
                  || ("()Z".equals(descriptor) && ("m_21224_".equals(name) || "isDeadOrDying".equals(name))));
            final boolean calls = !excluded;
            if (!declaration && !calls && !tickMethod) {
               return inner;
            }
            final boolean isFloat = "()F".equals(descriptor);
            return new MethodVisitor(Opcodes.ASM9, inner) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  if (tickMethod) {
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks",
                           "onEntityTick", "(Ljava/lang/Object;)V", false);
                     changed[0] = true;
                  }
                  if (declaration) {
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks",
                           "enterRewritten", "(Ljava/lang/Object;)V", false);
                  }
               }

               @Override
               public void visitMethodInsn(int opcode, String owner, String callName, String callDesc, boolean itf) {
                  if (calls && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/invoke/MethodHandles$Lookup".equals(owner)
                        && "defineHiddenClass".equals(callName)
                        && "([BZ[Ljava/lang/invoke/MethodHandles$ClassOption;)Ljava/lang/invoke/MethodHandles$Lookup;".equals(callDesc)) {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks", "defineHiddenLookupIntercepted",
                           "(Ljava/lang/Object;[BZ[Ljava/lang/Object;)Ljava/lang/invoke/MethodHandles$Lookup;", false);
                     changed[0] = true;
                     return;
                  }
                  if(calls&&opcode==Opcodes.INVOKEVIRTUAL&&"java/lang/reflect/Method".equals(owner)&&"invoke".equals(callName)&&"(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;".equals(callDesc)){
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,"com/example/lessiertranscen/nativecore/EngenderHooks","invokeIntercepted","(Ljava/lang/reflect/Method;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;",false);changed[0]=true;return;
                  }
                  if (calls && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE)
                        && !owner.startsWith("java/") && !owner.startsWith("javax/") && !owner.startsWith("jdk/") && matchesHealthCall(callName, callDesc)) {
                     String hook;
                     String hookDesc;
                     if ("()F".equals(callDesc)) {
                        hook = "custom_getHealth";
                        hookDesc = "(Ljava/lang/Object;)F";
                     } else if ("m_6084_".equals(callName) || "isAlive".equals(callName)) {
                        hook = "custom_isAlive";
                        hookDesc = "(Ljava/lang/Object;)Z";
                     } else {
                        hook = "custom_isDeadOrDying";
                        hookDesc = "(Ljava/lang/Object;)Z";
                     }
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks", hook, hookDesc, false);
                     changed[0] = true;
                     return;
                  }
                  super.visitMethodInsn(opcode, owner, callName, callDesc, itf);
               }

               @Override
               public void visitInsn(int opcode) {
                  if (declaration && isFloat && opcode == Opcodes.FRETURN) {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks", "clampCurrent", "(F)F", false);
                     changed[0] = true;
                  } else if (declaration && !isFloat && opcode == Opcodes.IRETURN) {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "com/example/lessiertranscen/nativecore/EngenderHooks", "deadCurrent", "(Z)Z", false);
                     changed[0] = true;
                  }
                  super.visitInsn(opcode);
               }
            };
         }
      }, 0);
      return changed[0] ? writer.toByteArray() : null;
   }

   private static boolean containsBytes(byte[] haystack, String needleText) {
      byte[] needle = needleText.getBytes(java.nio.charset.StandardCharsets.UTF_8);
      outer:
      for (int i = 0; i + needle.length <= haystack.length; i++) {
         for (int k = 0; k < needle.length; k++) {
            if (haystack[i + k] != needle[k]) {
               continue outer;
            }
         }
         return true;
      }
      return false;
   }

   private static boolean containsHook(byte[] classfileBuffer) {
      return containsBytes(classfileBuffer, "clampCurrent");
   }

   private static boolean containsReadHook(byte[] classfileBuffer) {
      return containsBytes(classfileBuffer, "custom_getHealthOf");
   }

}
