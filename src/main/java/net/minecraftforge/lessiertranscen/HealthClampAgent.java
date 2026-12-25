package net.minecraftforge.lessiertranscen;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Pure JVMTI bytecode rewriter for health/death contracts, reflective invocation hooks, and
 * foreign hidden-class loader interception. Uses zero JavaAgent / Attach / Instrumentation APIs;
 * all live class inspection and redefinition run directly through {@link TranscenNative} JVMTI.
 */
public final class HealthClampAgent
{
   private static volatile String deadName = "isDeadOrDying";
   private static volatile boolean jvmtiSweepStarted;
   private static volatile int lastSweepClassCount = -1;
   private static final Set<String> REDEFINED = ConcurrentHashMap.newKeySet();
   private static final Set<Class<?>> SCANNED = ConcurrentHashMap.newKeySet();
   private static final Map<String, String> SUPERS = new ConcurrentHashMap<>();

   /** Classes owned by Mixin or coremod where method-body rewrites must stay out of the way. */
   private static final Set<String> MIXIN_OWNED = Set.of(
         "net.minecraft.world.entity.LivingEntity",
         "net.minecraft.world.entity.Entity",
         "net.minecraft.network.syncher.SynchedEntityData");

   private static final Handle MH_BOOTSTRAP = new Handle(
         Opcodes.H_INVOKESTATIC,
         "net/minecraftforge/lessiertranscen/ReflectionInterceptor",
         "bootstrap",
         "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
         false);

   private static final Handle VH_BOOTSTRAP = new Handle(
         Opcodes.H_INVOKESTATIC,
         "net/minecraftforge/lessiertranscen/ReflectionInterceptor",
         "varHandleBootstrap",
         "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
         false);

   private static final String REFLECTION_INTERCEPTOR_OWNER = "net/minecraftforge/lessiertranscen/ReflectionInterceptor";
   private static final String HOLDER_PROTECT_OWNER = "net/minecraftforge/lessiertranscen/TranscenHolderProtect";
   private static final String LT_GATE_OWNER = BootGateBridge.GATE_OWNER;
   private static final Handle LT_GATE_MH_BOOTSTRAP = new Handle(
         Opcodes.H_INVOKESTATIC,
         LT_GATE_OWNER,
         "mhBootstrap",
         "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
         false);
   private static final Handle LT_GATE_VH_BOOTSTRAP = new Handle(
         Opcodes.H_INVOKESTATIC,
         LT_GATE_OWNER,
         "vhBootstrap",
         "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
         false);
   private static final Handle LT_GATE_BRIDGE_BOOTSTRAP = new Handle(
         Opcodes.H_INVOKESTATIC,
         LT_GATE_OWNER,
         "bridgeBootstrap",
         "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
         false);

   private HealthClampAgent()
   {
   }

   /**
    * Initializes resolved method names and starts the background JVMTI sweep that intercepts
    * already-loaded foreign classes referencing {@code MethodHandles.Lookup.defineHiddenClass}.
    */
   static final synchronized void startJvmtiSweep()
   {
      if (jvmtiSweepStarted)
      {
         return;
      }
      jvmtiSweepStarted = true;
      deadName = resolveDeadName();
      try
      {
         redefineLoaderHelpersJvmti();
      } catch (Throwable ignored)
      { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:78", ignored); 
      }
      net.minecraftforge.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("LessierTranscen-jvmti-sweep", new Runnable()
      {
         @Override
         public final void run()
         {
            int unchangedRounds = 0;
            for (int round = 1; round < 12; round++)
            {
               try
               {
                  Thread.sleep(round < 4 ? 1500L : 3000L);
               } catch (InterruptedException interrupted)
               {
                  Thread.interrupted();
               }
               try
               {
                  int before = lastSweepClassCount;
                  redefineLoaderHelpersJvmti();
                  if (before > 0 && lastSweepClassCount == before)
                  {
                     if (++unchangedRounds >= 3)
                     {
                        break;
                     }
                  } else
                  {
                     unchangedRounds = 0;
                  }
               } catch (Throwable ignored)
               { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:110", ignored); 
                  // Best-effort sweep; retry on subsequent rounds as late mods initialize.
               }
            }
         }
      }, Thread.MIN_PRIORITY);
   }

   private static final String resolveDeadName()
   {
      try
      {
         long[] methods = boot_AliceHotSpot.listMethods(net.minecraft.world.entity.LivingEntity.class);
         if (methods != null)
         {
            for (int i = 0; i < methods.length; i++)
            {
               String name = boot_AliceHotSpot.getMethodName(methods[i]);
               if (("m_21224_".equals(name) || "isDeadOrDying".equals(name))
                     && "()Z".equals(boot_AliceHotSpot.getMethodDesc(methods[i])))
               {
                  return name;
               }
            }
         }
      } catch (Throwable ignored)
      { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:126", ignored); 
      }
      return "isDeadOrDying";
   }

   /** Redefines already-loaded classes calling {@code Lookup.defineHiddenClass} directly via JVMTI. */
   private static final void redefineLoaderHelpersJvmti()
   {
      java.util.List<Class<?>> incremental = boot_AliceHotSpot.collectNewLoadedClassesDirect(SCANNED);
      Class<?>[] loadedFallback = null;
      if (incremental == null)
      {
         loadedFallback = TranscenNative.loadedClasses();
         if (loadedFallback == null || loadedFallback.length == lastSweepClassCount)
         {
            return;
         }
         lastSweepClassCount = loadedFallback.length;
      } else if (incremental.isEmpty())
      {
         return;
      }
      java.util.List<Class<?>> batchTypes = new java.util.ArrayList<Class<?>>();
      java.util.List<byte[]> batchBytes = new java.util.ArrayList<byte[]>();
      java.util.List<String> batchNames = new java.util.ArrayList<String>();
      int total = incremental != null ? incremental.size() : loadedFallback.length;
      for (int idx = 0; idx < total; idx++)
      {
         Class<?> type = incremental != null ? incremental.get(idx) : loadedFallback[idx];
         try
         {
            if (type == null || !SCANNED.add(type))
            {
               continue;
            }
            if (type.isHidden() || type.isInterface() || type.isArray() || type.isPrimitive())
            {
               continue;
            }
            if (InterceptedWhitelist.isOwn(type)
                  || InterceptedWhitelist.isJdkOrLibrary(type)
                  || InterceptedWhitelist.isForge(type))
            {
               continue;
            }
            String dotted = type.getName();
            if (REDEFINED.contains(dotted))
            {
               continue;
            }
            byte[] original = readBytes(type);
            if (original == null || !containsBytes(original, "defineHiddenClass"))
            {
               continue;
            }
            byte[] patchedBytes = rewrite(original, dotted, type.getClassLoader());
            if (patchedBytes == null)
            {
               continue;
            }
            batchTypes.add(type);
            batchBytes.add(patchedBytes);
            batchNames.add(dotted);
         } catch (Throwable ignored)
         { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:181", ignored); 
            // Skip unmodifiable or transient classes without disrupting game startup.
         }
      }
      if (!batchTypes.isEmpty())
      {
         Class<?>[] typeArr = batchTypes.toArray(new Class<?>[0]);
         byte[][] bytesArr = batchBytes.toArray(new byte[0][]);
         if (TranscenNative.redefineBatch(typeArr, bytesArr))
         {
            for (String dotted : batchNames)
            {
               REDEFINED.add(dotted);
               AvatarDefense1.transcenDetail("JVMTI_REDEFINED_HIDDEN_LOADER", dotted);
            }
         } else
         {
            for (int i = 0; i < typeArr.length; i++)
            {
               if (TranscenNative.redefine(typeArr[i], bytesArr[i]))
               {
                  String dotted = batchNames.get(i);
                  REDEFINED.add(dotted);
                  AvatarDefense1.transcenDetail("JVMTI_REDEFINED_HIDDEN_LOADER", dotted);
               }
            }
         }
      }
      if (incremental != null)
      {
         lastSweepClassCount = SCANNED.size();
      }
   }

   private static final byte[] readBytes(Class<?> type)
   {
      String slash = type.getName().replace('.', '/');
      if (InterceptedWhitelist.isOwn(type))
      {
         byte[] own = boot_Boot2.readCleanOwnClassBytes(slash);
         if (own != null && own.length >= 16) return own;
      } else
      {
         byte[] clean = InterceptedWhitelist.readCleanWhitelistedBytes(type, slash);
         if (clean != null && clean.length >= 16) return clean;
      }
      String resource = slash + ".class";
      ClassLoader loader = type.getClassLoader();
      try (InputStream in = loader == null
            ? ClassLoader.getSystemResourceAsStream(resource)
            : loader.getResourceAsStream(resource))
            {
         return in == null ? null : in.readAllBytes();
      } catch (Throwable failure)
      { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:197", failure); 
         return null;
      }
   }

   private static final String SIGHT_CALLS_OWNER = "net/minecraftforge/lessiertranscen/AvatarLevelDefenseClass";
   private static final String ENTITY_CALLS_OWNER = "net/minecraftforge/lessiertranscen/AvatarEntityDefenseClass";
   private static final String UNSAFE_INTERCEPTOR_OWNER = "net/minecraftforge/lessiertranscen/boot_UnsafeInterceptor";

   private static final boolean matchesHealthCall(String name, String descriptor)
   {
      if ("()F".equals(descriptor))
      {
         return "m_21223_".equals(name) || "getHealth".equals(name);
      }
      if ("()Z".equals(descriptor))
      {
         return "m_21224_".equals(name) || "isDeadOrDying".equals(name)
               || "m_6084_".equals(name) || "isAlive".equals(name) || deadName.equals(name);
      }
      return false;
   }

   /**
    * Matches entity-getter call sites (SRG and Mojang names) and returns {@code [hookName, hookDesc]}
    * on {@link net.minecraftforge.lessiertranscen.AvatarLevelDefenseClass}, or {@code null} if unrelated.
    */
   private static final String[] resolveEntityGetterHook(String owner, String name, String desc)
   {
      if (owner == null || name == null || desc == null
            || owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/")
            || owner.startsWith("net/minecraftforge/lessiertranscen/"))
            {
         return null;
      }
      switch (desc)
      {
         case "()Ljava/lang/Iterable;":
            if ("m_104735_".equals(name) || ("entitiesForRendering".equals(name) && (owner.startsWith("net/minecraft/") || owner.contains("Level"))))
            {
               return new String[]{"entitiesForRendering", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
            }
            if ("m_8583_".equals(name) || ("getAllEntities".equals(name) && (owner.endsWith("ServerLevel") || owner.contains("Level"))))
            {
               return new String[]{"getAllEntities", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
            }
            if ("m_142273_".equals(name) || ("getAll".equals(name) && owner.contains("LevelEntityGetter")))
            {
               return new String[]{"getterGetAll", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
            }
            if ("m_156811_".equals(name) || ("getAllEntities".equals(name) && owner.endsWith("EntityLookup")))
            {
               return new String[]{"lookupGetAll", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
            }
            return null;
         case "(I)Lnet/minecraft/world/entity/Entity;":
            return ("m_6815_".equals(name) || ("getEntity".equals(name) && owner.startsWith("net/minecraft/")))
                  ? new String[]{"levelGetEntityById", "(Ljava/lang/Object;I)Lnet/minecraft/world/entity/Entity;"}
                  : null;
         case "(Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;":
            return ("m_8791_".equals(name) || ("getEntity".equals(name) && owner.startsWith("net/minecraft/")))
                  ? new String[]{"serverGetEntityByUuid", "(Ljava/lang/Object;Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;"}
                  : null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V":
            return ("m_260826_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"levelGetEntitiesLimit", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V"}
                  : null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;)V":
            return ("m_261153_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"levelGetEntitiesInto", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;)V"}
                  : null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I)V":
            return ("m_261178_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"serverGetEntitiesLimit", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I)V"}
                  : null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;)Ljava/util/List;":
            return ("m_143280_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"serverGetEntitiesList", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;)Ljava/util/List;"}
                  : null;
         case "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;":
            return ("m_6249_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"getEntitiesByEntityPred", "(Ljava/lang/Object;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"}
                  : null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;":
            return ("m_142425_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"getEntitiesByTestPred", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"}
                  : null;
         case "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;":
            return ("m_6443_".equals(name) || "getEntitiesOfClass".equals(name))
                  ? new String[]{"getEntitiesOfClassPred", "(Ljava/lang/Object;Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"}
                  : null;
         case "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;":
            return ("m_45933_".equals(name) || "getEntities".equals(name))
                  ? new String[]{"getEntitiesByEntity", "(Ljava/lang/Object;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"}
                  : null;
         case "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;":
            return ("m_45976_".equals(name) || "getEntitiesOfClass".equals(name))
                  ? new String[]{"getEntitiesOfClass", "(Ljava/lang/Object;Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"}
                  : null;
         case "(I)Lnet/minecraft/world/level/entity/EntityAccess;":
            if ("m_142597_".equals(name) || "get".equals(name))
            {
               return new String[]{"getterGetById", "(Ljava/lang/Object;I)Lnet/minecraft/world/level/entity/EntityAccess;"};
            }
            if ("m_156812_".equals(name) || "getEntity".equals(name))
            {
               return new String[]{"lookupGetById", "(Ljava/lang/Object;I)Lnet/minecraft/world/level/entity/EntityAccess;"};
            }
            return null;
         case "(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;":
            if ("m_142694_".equals(name) || "get".equals(name))
            {
               return new String[]{"getterGetByUuid", "(Ljava/lang/Object;Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;"};
            }
            if ("m_156819_".equals(name) || "getEntity".equals(name))
            {
               return new String[]{"lookupGetByUuid", "(Ljava/lang/Object;Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;"};
            }
            return null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V":
            if ("m_142690_".equals(name) || "get".equals(name))
            {
               return new String[]{"getterGetTyped", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V"};
            }
            if ("m_260822_".equals(name) || "getEntities".equals(name))
            {
               return new String[]{"lookupGetTyped", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V"};
            }
            return null;
         case "(Lnet/minecraft/world/phys/AABB;Ljava/util/function/Consumer;)V":
            return ("m_142232_".equals(name) || "get".equals(name))
                  ? new String[]{"getterGetBounded", "(Ljava/lang/Object;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Consumer;)V"}
                  : null;
         case "(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V":
            if (owner.endsWith("EntitySectionStorage"))
            {
               if ("m_188362_".equals(name) || "forEachAccessibleNonEmptySection".equals(name))
               {
                  return new String[]{"sectionStorageForEach", "(Ljava/lang/Object;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V"};
               }
               if ("m_261111_".equals(name) || "getEntities".equals(name))
               {
                  return new String[]{"sectionStorageGetEntities", "(Ljava/lang/Object;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V"};
               }
            }
            return null;
         case "(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V":
            if (owner.endsWith("EntitySectionStorage") && ("m_261191_".equals(name) || "getEntities".equals(name)))
            {
               return new String[]{"sectionStorageGetEntitiesTyped", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V"};
            }
            return ("m_142137_".equals(name) || "get".equals(name))
                  ? new String[]{"getterGetTypedBounded", "(Ljava/lang/Object;Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V"}
                  : null;
         case "(J)Lnet/minecraft/world/level/entity/EntitySection;":
            return (owner.endsWith("EntitySectionStorage") && ("m_156895_".equals(name) || "getSection".equals(name)))
                  ? new String[]{"sectionStorageGetSection", "(Ljava/lang/Object;J)Lnet/minecraft/world/level/entity/EntitySection;"}
                  : null;
         case "(J)Ljava/util/stream/LongStream;":
            return (owner.endsWith("EntitySectionStorage") && ("m_156861_".equals(name) || "getExistingSectionPositionsInChunk".equals(name)))
                  ? new String[]{"sectionStorageGetSectionPositions", "(Ljava/lang/Object;J)Ljava/util/stream/LongStream;"}
                  : null;
         case "(J)Ljava/util/stream/Stream;":
            return (owner.endsWith("EntitySectionStorage") && ("m_156888_".equals(name) || "getExistingSectionsInChunk".equals(name)))
                  ? new String[]{"sectionStorageGetSectionsInChunk", "(Ljava/lang/Object;J)Ljava/util/stream/Stream;"}
                  : null;
         case "()Lit/unimi/dsi/fastutil/longs/LongSet;":
            return (owner.endsWith("EntitySectionStorage") && ("m_156857_".equals(name) || "getAllChunksWithExistingSections".equals(name)))
                  ? new String[]{"sectionStorageGetAllChunks", "(Ljava/lang/Object;)Lit/unimi/dsi/fastutil/longs/LongSet;"}
                  : null;
         case "()I":
            return ("m_156821_".equals(name) || ("count".equals(name) && owner.endsWith("EntityLookup")))
                  ? new String[]{"lookupCount", "(Ljava/lang/Object;)I"}
                  : null;
         case "()Lnet/minecraft/world/level/entity/LevelEntityGetter;":
            return ("m_142646_".equals(name) || ("getEntities".equals(name) && owner.contains("Level")))
                  ? new String[]{"levelGetEntityGetter", "(Ljava/lang/Object;)Lnet/minecraft/world/level/entity/LevelEntityGetter;"}
                  : null;
         case "(Ljava/util/function/BooleanSupplier;)V":
            return ("m_8793_".equals(name) || ("tick".equals(name) && owner.endsWith("ServerLevel")))
                  ? new String[]{"serverLevelTick", "(Ljava/lang/Object;Ljava/util/function/BooleanSupplier;)V"}
                  : null;
         case "()V":
            return ("m_104804_".equals(name) || ("tickEntities".equals(name) && owner.endsWith("ClientLevel")))
                  ? new String[]{"clientLevelTickEntities", "(Ljava/lang/Object;)V"}
                  : null;
         case "(Lnet/minecraft/commands/CommandSourceStack;)Ljava/util/List;":
            return (("m_121160_".equals(name) || "findEntities".equals(name)) && owner.endsWith("EntitySelector"))
                  ? new String[]{"selectorFindEntities", "(Ljava/lang/Object;Lnet/minecraft/commands/CommandSourceStack;)Ljava/util/List;"}
                  : null;
         default:
            return null;
      }
   }

   /**
    * Recovers b-layer entity query call sites in vanilla/Forge classes that a foreign mod
    * pre-redirected to its own static helper (e.g. {@code PhantomRedirectHooks.redirectGetAll}
    * or {@code MomentEntityAccess.momentAll}) before our ClassFileLoadHook ran.
    */
   private static final String[] resolveForeignStaticGetterRedirect(String owner, String desc) {
      if (owner == null || desc == null
            || owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/")
            || owner.startsWith("net/minecraftforge/lessiertranscen/")) {
         return null;
      }
      String[] target;
      if ("(Lnet/minecraft/world/level/entity/LevelEntityGetter;)Ljava/lang/Iterable;".equals(desc)) {
         target = new String[]{"getterGetAll", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
      } else if ("(Lnet/minecraft/server/level/ServerLevel;)Lnet/minecraft/world/level/entity/LevelEntityGetter;".equals(desc)
            || "(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/level/entity/LevelEntityGetter;".equals(desc)) {
         target = new String[]{"levelGetEntityGetter", "(Ljava/lang/Object;)Lnet/minecraft/world/level/entity/LevelEntityGetter;"};
      } else if ("(Lnet/minecraft/server/level/ServerLevel;)Ljava/lang/Iterable;".equals(desc)) {
         target = new String[]{"getAllEntities", "(Ljava/lang/Object;)Ljava/lang/Iterable;"};
      } else if ("(Ljava/lang/Object;Ljava/lang/Iterable;)Ljava/lang/Iterable;".equals(desc)
            || "(Lnet/minecraft/world/level/Level;Ljava/lang/Iterable;)Ljava/lang/Iterable;".equals(desc)
            || "(Lnet/minecraft/server/level/ServerLevel;Ljava/lang/Iterable;)Ljava/lang/Iterable;".equals(desc)) {
         target = new String[]{"cleanEntityIterable", "(Ljava/lang/Object;Ljava/lang/Iterable;)Ljava/lang/Iterable;"};
      } else if ("(Ljava/lang/Iterable;)Ljava/lang/Iterable;".equals(desc)) {
         target = new String[]{"cleanEntityIterableSingle", "(Ljava/lang/Iterable;)Ljava/lang/Iterable;"};
      } else if ("(Ljava/lang/Iterable;Ljava/util/function/Consumer;)V".equals(desc)) {
         target = new String[]{"safeEntityForEach", "(Ljava/lang/Iterable;Ljava/util/function/Consumer;)V"};
      } else if ("(Lnet/minecraft/commands/arguments/selector/EntitySelector;Lnet/minecraft/commands/CommandSourceStack;)Ljava/util/List;".equals(desc)) {
         target = new String[]{"selectorFindEntities", "(Ljava/lang/Object;Lnet/minecraft/commands/CommandSourceStack;)Ljava/util/List;"};
      } else {
         return null;
      }
      return InterceptedWhitelist.isForeignByIndex(owner) ? target : null;
   }

   /**
    * Matches high-value {@code Entity}/{@code LivingEntity} lifecycle call sites and returns
    * {@code [hookName, hookDesc]} on {@link net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass}.
    */
   private static final String[] resolveEntityCallHook(String owner, String name, String desc)
   {
      if (owner == null || name == null || desc == null
            || owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/")
            || owner.startsWith("net/minecraftforge/lessiertranscen/"))
            {
         return null;
      }
      boolean entityOwner = owner.startsWith("net/minecraft/world/entity/")
            || "net/minecraft/world/level/entity/EntityAccess".equals(owner)
            || "net/minecraftforge/common/extensions/IForgeEntity".equals(owner);
      switch (desc)
      {
         case "()Z":
            if ("m_213877_".equals(name) || ("isRemoved".equals(name) && entityOwner))
            {
               return new String[]{"isRemoved", "(Ljava/lang/Object;)Z"};
            }
            if ("canUpdate".equals(name) && entityOwner)
            {
               return new String[]{"canUpdate", "(Ljava/lang/Object;)Z"};
            }
            if ("m_20145_".equals(name) || ("isInvisible".equals(name) && entityOwner))
            {
               return new String[]{"isInvisible", "(Ljava/lang/Object;)Z"};
            }
            if ("m_6087_".equals(name) || ("isPickable".equals(name) && entityOwner))
            {
               return new String[]{"isPickable", "(Ljava/lang/Object;)Z"};
            }
            if ("isAddedToWorld".equals(name) && entityOwner)
            {
               return new String[]{"isAddedToWorld", "(Ljava/lang/Object;)Z"};
            }
            return null;
         case "()F":
            return ("m_21233_".equals(name) || ("getMaxHealth".equals(name) && entityOwner))
                  ? new String[]{"getMaxHealth", "(Ljava/lang/Object;)F"}
                  : null;
         case "()Lnet/minecraft/world/phys/AABB;":
            return ("m_20191_".equals(name) || ("getBoundingBox".equals(name) && entityOwner))
                  ? new String[]{"getBoundingBox", "(Ljava/lang/Object;)Lnet/minecraft/world/phys/AABB;"}
                  : null;
         case "()Lnet/minecraft/world/entity/EntityType;":
            return ("m_6095_".equals(name) || ("getType".equals(name) && entityOwner))
                  ? new String[]{"getType", "(Ljava/lang/Object;)Lnet/minecraft/world/entity/EntityType;"}
                  : null;
         case "(Z)V":
            return ("canUpdate".equals(name) && entityOwner)
                  ? new String[]{"setCanUpdate", "(Ljava/lang/Object;Z)V"}
                  : null;
         case "()Lnet/minecraft/world/entity/Entity$RemovalReason;":
            return ("m_146911_".equals(name) || "getRemovalReason".equals(name))
                  ? new String[]{"getRemovalReason", "(Ljava/lang/Object;)Lnet/minecraft/world/entity/Entity$RemovalReason;"}
                  : null;
         case "(Lnet/minecraft/world/entity/Entity$RemovalReason;)V":
            if ("m_142687_".equals(name) || "remove".equals(name))
            {
               return new String[]{"remove", "(Ljava/lang/Object;Lnet/minecraft/world/entity/Entity$RemovalReason;)V"};
            }
            if ("m_142467_".equals(name) || "setRemoved".equals(name))
            {
               return new String[]{"setRemoved", "(Ljava/lang/Object;Lnet/minecraft/world/entity/Entity$RemovalReason;)V"};
            }
            return null;
         case "()V":
            if ("m_146870_".equals(name) || ("discard".equals(name) && entityOwner))
            {
               return new String[]{"discard", "(Ljava/lang/Object;)V"};
            }
            if ("m_6074_".equals(name) || ("kill".equals(name) && entityOwner))
            {
               return new String[]{"kill", "(Ljava/lang/Object;)V"};
            }
            if ("m_8119_".equals(name) || ("tick".equals(name) && entityOwner))
            {
               return new String[]{"tick", "(Ljava/lang/Object;)V"};
            }
            return null;
         case "(Lnet/minecraft/world/damagesource/DamageSource;)V":
            return ("m_6667_".equals(name) || "die".equals(name))
                  ? new String[]{"die", "(Ljava/lang/Object;Lnet/minecraft/world/damagesource/DamageSource;)V"}
                  : null;
         case "(F)V":
            if ("m_21153_".equals(name) || ("setHealth".equals(name) && entityOwner))
            {
               return new String[]{"setHealth", "(Ljava/lang/Object;F)V"};
            }
            if ("m_5634_".equals(name) || ("heal".equals(name) && entityOwner))
            {
               return new String[]{"heal", "(Ljava/lang/Object;F)V"};
            }
            return null;
         default:
            return null;
      }
   }

   private static final String[] resolveUnsafeWriteHook(String owner, String name, String desc)
   {
      if (!"sun/misc/Unsafe".equals(owner) && !"jdk/internal/misc/Unsafe".equals(owner))
      {
         return null;
      }
      switch (desc)
      {
         case "(Ljava/lang/Object;JZ)V":
            if ("putBoolean".equals(name)) return new String[]{"callPutBoolean", "(Ljava/lang/Object;Ljava/lang/Object;JZ)V"};
            if ("putBooleanVolatile".equals(name) || "putBooleanOpaque".equals(name) || "putBooleanRelease".equals(name))
            {
               return new String[]{"callPutBooleanVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JZ)V"};
            }
            return null;
         case "(Ljava/lang/Object;JB)V":
            if ("putByte".equals(name)) return new String[]{"callPutByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)V"};
            if ("putByteVolatile".equals(name) || "putByteOpaque".equals(name) || "putByteRelease".equals(name))
            {
               return new String[]{"callPutByteVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JB)V"};
            }
            return null;
         case "(Ljava/lang/Object;JS)V":
            if ("putShort".equals(name)) return new String[]{"callPutShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)V"};
            if ("putShortUnaligned".equals(name)) return new String[]{"callPutShortUnaligned", "(Ljava/lang/Object;Ljava/lang/Object;JS)V"};
            if ("putShortVolatile".equals(name) || "putShortOpaque".equals(name) || "putShortRelease".equals(name))
            {
               return new String[]{"callPutShortVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JS)V"};
            }
            return null;
         case "(Ljava/lang/Object;JSZ)V":
            return "putShortUnaligned".equals(name)
                  ? new String[]{"callPutShortUnalignedBE", "(Ljava/lang/Object;Ljava/lang/Object;JSZ)V"} : null;
         case "(Ljava/lang/Object;JC)V":
            if ("putChar".equals(name)) return new String[]{"callPutChar", "(Ljava/lang/Object;Ljava/lang/Object;JC)V"};
            if ("putCharUnaligned".equals(name)) return new String[]{"callPutCharUnaligned", "(Ljava/lang/Object;Ljava/lang/Object;JC)V"};
            if ("putCharVolatile".equals(name) || "putCharOpaque".equals(name) || "putCharRelease".equals(name))
            {
               return new String[]{"callPutCharVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JC)V"};
            }
            return null;
         case "(Ljava/lang/Object;JCZ)V":
            return "putCharUnaligned".equals(name)
                  ? new String[]{"callPutCharUnalignedBE", "(Ljava/lang/Object;Ljava/lang/Object;JCZ)V"} : null;
         case "(Ljava/lang/Object;JI)V":
            if ("putInt".equals(name)) return new String[]{"callPutInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)V"};
            if ("putIntUnaligned".equals(name)) return new String[]{"callPutIntUnaligned", "(Ljava/lang/Object;Ljava/lang/Object;JI)V"};
            if ("putOrderedInt".equals(name)) return new String[]{"callPutOrderedInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)V"};
            if ("putIntVolatile".equals(name) || "putIntOpaque".equals(name) || "putIntRelease".equals(name))
            {
               return new String[]{"callPutIntVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JI)V"};
            }
            return null;
         case "(Ljava/lang/Object;JIZ)V":
            return "putIntUnaligned".equals(name)
                  ? new String[]{"callPutIntUnalignedBE", "(Ljava/lang/Object;Ljava/lang/Object;JIZ)V"} : null;
         case "(Ljava/lang/Object;JJ)V":
            if ("putLong".equals(name)) return new String[]{"callPutLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)V"};
            if ("putLongUnaligned".equals(name)) return new String[]{"callPutLongUnaligned", "(Ljava/lang/Object;Ljava/lang/Object;JJ)V"};
            if ("putOrderedLong".equals(name)) return new String[]{"callPutOrderedLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)V"};
            if ("putLongVolatile".equals(name) || "putLongOpaque".equals(name) || "putLongRelease".equals(name))
            {
               return new String[]{"callPutLongVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JJ)V"};
            }
            return null;
         case "(Ljava/lang/Object;JJZ)V":
            return "putLongUnaligned".equals(name)
                  ? new String[]{"callPutLongUnalignedBE", "(Ljava/lang/Object;Ljava/lang/Object;JJZ)V"} : null;
         case "(Ljava/lang/Object;JF)V":
            if ("putFloat".equals(name)) return new String[]{"callPutFloat", "(Ljava/lang/Object;Ljava/lang/Object;JF)V"};
            if ("putFloatVolatile".equals(name) || "putFloatOpaque".equals(name) || "putFloatRelease".equals(name))
            {
               return new String[]{"callPutFloatVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JF)V"};
            }
            return null;
         case "(Ljava/lang/Object;JD)V":
            if ("putDouble".equals(name)) return new String[]{"callPutDouble", "(Ljava/lang/Object;Ljava/lang/Object;JD)V"};
            if ("putDoubleVolatile".equals(name) || "putDoubleOpaque".equals(name) || "putDoubleRelease".equals(name))
            {
               return new String[]{"callPutDoubleVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JD)V"};
            }
            return null;
         case "(Ljava/lang/Object;J)Ljava/lang/Object;":
            if ("getObject".equals(name) || "getReference".equals(name))
            {
               return new String[]{"callGetObject", "(Ljava/lang/Object;Ljava/lang/Object;J)Ljava/lang/Object;"};
            }
            if ("getObjectVolatile".equals(name) || "getReferenceVolatile".equals(name)
                  || "getObjectAcquire".equals(name) || "getReferenceAcquire".equals(name)
                  || "getObjectOpaque".equals(name) || "getReferenceOpaque".equals(name))
                  {
               return new String[]{"callGetObjectVolatile", "(Ljava/lang/Object;Ljava/lang/Object;J)Ljava/lang/Object;"};
            }
            return null;
         case "(Ljava/lang/Object;JLjava/lang/Object;)V":
            if ("putObject".equals(name) || "putReference".equals(name))
            {
               return new String[]{"callPutObject", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;)V"};
            }
            if ("putOrderedObject".equals(name))
            {
               return new String[]{"callPutOrderedObject", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;)V"};
            }
            if ("putObjectVolatile".equals(name) || "putReferenceVolatile".equals(name)
                  || "putObjectRelease".equals(name) || "putReferenceRelease".equals(name)
                  || "putObjectOpaque".equals(name) || "putReferenceOpaque".equals(name))
                  {
               return new String[]{"callPutObjectVolatile", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;)V"};
            }
            return null;
         case "(Ljava/lang/Object;JZZ)Z":
            if (name.startsWith("compareAndSetBoolean") || name.startsWith("weakCompareAndSetBoolean"))
               return new String[]{"callCompareAndSetBoolean", "(Ljava/lang/Object;Ljava/lang/Object;JZZ)Z"};
            if (name.startsWith("compareAndExchangeBoolean"))
               return new String[]{"callCompareAndExchangeBoolean", "(Ljava/lang/Object;Ljava/lang/Object;JZZ)Z"};
            return null;
         case "(Ljava/lang/Object;JBB)Z":
            return (name.startsWith("compareAndSetByte") || name.startsWith("weakCompareAndSetByte"))
                  ? new String[]{"callCompareAndSetByte", "(Ljava/lang/Object;Ljava/lang/Object;JBB)Z"} : null;
         case "(Ljava/lang/Object;JBB)B":
            return name.startsWith("compareAndExchangeByte")
                  ? new String[]{"callCompareAndExchangeByte", "(Ljava/lang/Object;Ljava/lang/Object;JBB)B"} : null;
         case "(Ljava/lang/Object;JSS)Z":
            return (name.startsWith("compareAndSetShort") || name.startsWith("weakCompareAndSetShort"))
                  ? new String[]{"callCompareAndSetShort", "(Ljava/lang/Object;Ljava/lang/Object;JSS)Z"} : null;
         case "(Ljava/lang/Object;JSS)S":
            return name.startsWith("compareAndExchangeShort")
                  ? new String[]{"callCompareAndExchangeShort", "(Ljava/lang/Object;Ljava/lang/Object;JSS)S"} : null;
         case "(Ljava/lang/Object;JCC)Z":
            return (name.startsWith("compareAndSetChar") || name.startsWith("weakCompareAndSetChar"))
                  ? new String[]{"callCompareAndSetChar", "(Ljava/lang/Object;Ljava/lang/Object;JCC)Z"} : null;
         case "(Ljava/lang/Object;JCC)C":
            return name.startsWith("compareAndExchangeChar")
                  ? new String[]{"callCompareAndExchangeChar", "(Ljava/lang/Object;Ljava/lang/Object;JCC)C"} : null;
         case "(Ljava/lang/Object;JII)Z":
            return ("compareAndSwapInt".equals(name) || "compareAndSetInt".equals(name) || name.startsWith("weakCompareAndSetInt"))
                  ? new String[]{"callCompareAndSwapInt", "(Ljava/lang/Object;Ljava/lang/Object;JII)Z"}
                  : null;
         case "(Ljava/lang/Object;JII)I":
            return name.startsWith("compareAndExchangeInt")
                  ? new String[]{"callCompareAndExchangeInt", "(Ljava/lang/Object;Ljava/lang/Object;JII)I"}
                  : null;
         case "(Ljava/lang/Object;JJJ)Z":
            return ("compareAndSwapLong".equals(name) || "compareAndSetLong".equals(name) || name.startsWith("weakCompareAndSetLong"))
                  ? new String[]{"callCompareAndSwapLong", "(Ljava/lang/Object;Ljava/lang/Object;JJJ)Z"}
                  : null;
         case "(Ljava/lang/Object;JJJ)J":
            return name.startsWith("compareAndExchangeLong")
                  ? new String[]{"callCompareAndExchangeLong", "(Ljava/lang/Object;Ljava/lang/Object;JJJ)J"}
                  : null;
         case "(Ljava/lang/Object;JFF)Z":
            return (name.startsWith("compareAndSetFloat") || name.startsWith("weakCompareAndSetFloat"))
                  ? new String[]{"callCompareAndSetFloat", "(Ljava/lang/Object;Ljava/lang/Object;JFF)Z"} : null;
         case "(Ljava/lang/Object;JFF)F":
            return name.startsWith("compareAndExchangeFloat")
                  ? new String[]{"callCompareAndExchangeFloat", "(Ljava/lang/Object;Ljava/lang/Object;JFF)F"} : null;
         case "(Ljava/lang/Object;JDD)Z":
            return (name.startsWith("compareAndSetDouble") || name.startsWith("weakCompareAndSetDouble"))
                  ? new String[]{"callCompareAndSetDouble", "(Ljava/lang/Object;Ljava/lang/Object;JDD)Z"} : null;
         case "(Ljava/lang/Object;JDD)D":
            return name.startsWith("compareAndExchangeDouble")
                  ? new String[]{"callCompareAndExchangeDouble", "(Ljava/lang/Object;Ljava/lang/Object;JDD)D"} : null;
         case "(Ljava/lang/Object;JLjava/lang/Object;Ljava/lang/Object;)Z":
            return ("compareAndSwapObject".equals(name) || "compareAndSetObject".equals(name)
                  || "compareAndSetReference".equals(name) || name.startsWith("weakCompareAndSetReference")
                  || name.startsWith("weakCompareAndSetObject"))
                  ? new String[]{"callCompareAndSwapObject", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;Ljava/lang/Object;)Z"}
                  : null;
         case "(Ljava/lang/Object;JLjava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;":
            return (name.startsWith("compareAndExchangeReference") || name.startsWith("compareAndExchangeObject"))
                  ? new String[]{"callCompareAndExchangeObject", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"}
                  : null;
         case "(Ljava/lang/Object;JZ)Z":
            return name.startsWith("getAndSetBoolean")
                  ? new String[]{"callGetAndSetBoolean", "(Ljava/lang/Object;Ljava/lang/Object;JZ)Z"} : null;
         case "(Ljava/lang/Object;JB)B":
            if (name.startsWith("getAndSetByte")) return new String[]{"callGetAndSetByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)B"};
            if (name.startsWith("getAndAddByte")) return new String[]{"callGetAndAddByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)B"};
            if (name.startsWith("getAndBitwiseOrByte")) return new String[]{"callGetAndBitwiseOrByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)B"};
            if (name.startsWith("getAndBitwiseAndByte")) return new String[]{"callGetAndBitwiseAndByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)B"};
            if (name.startsWith("getAndBitwiseXorByte")) return new String[]{"callGetAndBitwiseXorByte", "(Ljava/lang/Object;Ljava/lang/Object;JB)B"};
            return null;
         case "(Ljava/lang/Object;JS)S":
            if (name.startsWith("getAndSetShort")) return new String[]{"callGetAndSetShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)S"};
            if (name.startsWith("getAndAddShort")) return new String[]{"callGetAndAddShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)S"};
            if (name.startsWith("getAndBitwiseOrShort")) return new String[]{"callGetAndBitwiseOrShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)S"};
            if (name.startsWith("getAndBitwiseAndShort")) return new String[]{"callGetAndBitwiseAndShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)S"};
            if (name.startsWith("getAndBitwiseXorShort")) return new String[]{"callGetAndBitwiseXorShort", "(Ljava/lang/Object;Ljava/lang/Object;JS)S"};
            return null;
         case "(Ljava/lang/Object;JC)C":
            return name.startsWith("getAndSetChar")
                  ? new String[]{"callGetAndSetChar", "(Ljava/lang/Object;Ljava/lang/Object;JC)C"} : null;
         case "(Ljava/lang/Object;JI)I":
            if (name.startsWith("getAndSetInt")) return new String[]{"callGetAndSetInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)I"};
            if (name.startsWith("getAndAddInt")) return new String[]{"callGetAndAddInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)I"};
            if (name.startsWith("getAndBitwiseOrInt")) return new String[]{"callGetAndBitwiseOrInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)I"};
            if (name.startsWith("getAndBitwiseAndInt")) return new String[]{"callGetAndBitwiseAndInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)I"};
            if (name.startsWith("getAndBitwiseXorInt")) return new String[]{"callGetAndBitwiseXorInt", "(Ljava/lang/Object;Ljava/lang/Object;JI)I"};
            return null;
         case "(Ljava/lang/Object;JJ)J":
            if (name.startsWith("getAndSetLong")) return new String[]{"callGetAndSetLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)J"};
            if (name.startsWith("getAndAddLong")) return new String[]{"callGetAndAddLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)J"};
            if (name.startsWith("getAndBitwiseOrLong")) return new String[]{"callGetAndBitwiseOrLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)J"};
            if (name.startsWith("getAndBitwiseAndLong")) return new String[]{"callGetAndBitwiseAndLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)J"};
            if (name.startsWith("getAndBitwiseXorLong")) return new String[]{"callGetAndBitwiseXorLong", "(Ljava/lang/Object;Ljava/lang/Object;JJ)J"};
            return null;
         case "(Ljava/lang/Object;JF)F":
            return name.startsWith("getAndSetFloat")
                  ? new String[]{"callGetAndSetFloat", "(Ljava/lang/Object;Ljava/lang/Object;JF)F"} : null;
         case "(Ljava/lang/Object;JD)D":
            return name.startsWith("getAndSetDouble")
                  ? new String[]{"callGetAndSetDouble", "(Ljava/lang/Object;Ljava/lang/Object;JD)D"} : null;
         case "(Ljava/lang/Object;JLjava/lang/Object;)Ljava/lang/Object;":
            return (name.startsWith("getAndSetObject") || name.startsWith("getAndSetReference"))
                  ? new String[]{"callGetAndSetObject", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;)Ljava/lang/Object;"}
                  : null;
         case "(Ljava/lang/Object;JJB)V":
            return "setMemory".equals(name)
                  ? new String[]{"callSetMemoryObj", "(Ljava/lang/Object;Ljava/lang/Object;JJB)V"}
                  : null;
         case "(Ljava/lang/Object;JLjava/lang/Object;JJ)V":
            return "copyMemory".equals(name)
                  ? new String[]{"callCopyMemoryObj", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;JJ)V"}
                  : null;
         case "(Ljava/lang/Object;JLjava/lang/Object;JJJ)V":
            return "copySwapMemory".equals(name)
                  ? new String[]{"callCopySwapMemory", "(Ljava/lang/Object;Ljava/lang/Object;JLjava/lang/Object;JJJ)V"}
                  : null;
         case "(JB)V":
            return "putByte".equals(name) ? new String[]{"callPutByteAddr", "(Ljava/lang/Object;JB)V"} : null;
         case "(JS)V":
            return "putShort".equals(name) ? new String[]{"callPutShortAddr", "(Ljava/lang/Object;JS)V"} : null;
         case "(JC)V":
            return "putChar".equals(name) ? new String[]{"callPutCharAddr", "(Ljava/lang/Object;JC)V"} : null;
         case "(JI)V":
            return "putInt".equals(name) ? new String[]{"callPutIntAddr", "(Ljava/lang/Object;JI)V"} : null;
         case "(JJ)V":
            if ("putLong".equals(name)) return new String[]{"callPutLongAddr", "(Ljava/lang/Object;JJ)V"};
            if ("putAddress".equals(name)) return new String[]{"callPutAddress", "(Ljava/lang/Object;JJ)V"};
            return null;
         case "(JF)V":
            return "putFloat".equals(name) ? new String[]{"callPutFloatAddr", "(Ljava/lang/Object;JF)V"} : null;
         case "(JD)V":
            return "putDouble".equals(name) ? new String[]{"callPutDoubleAddr", "(Ljava/lang/Object;JD)V"} : null;
         case "(JJB)V":
            return "setMemory".equals(name) ? new String[]{"callSetMemoryAddr", "(Ljava/lang/Object;JJB)V"} : null;
         case "(JJJ)V":
            return "copyMemory".equals(name) ? new String[]{"callCopyMemoryAddr", "(Ljava/lang/Object;JJJ)V"} : null;
         default:
            return null;
      }
   }

   private static final String[] resolveFieldSetHook(String owner, String name, String desc)
   {
      if (!"java/lang/reflect/Field".equals(owner)) return null;
      switch (name)
      {
         case "get":
            return "(Ljava/lang/Object;)Ljava/lang/Object;".equals(desc)
                  ? new String[]{"fieldGet", "(Ljava/lang/reflect/Field;Ljava/lang/Object;)Ljava/lang/Object;"} : null;
         case "set":
            return "(Ljava/lang/Object;Ljava/lang/Object;)V".equals(desc)
                  ? new String[]{"fieldSet", "(Ljava/lang/reflect/Field;Ljava/lang/Object;Ljava/lang/Object;)V"} : null;
         case "setBoolean":
            return "(Ljava/lang/Object;Z)V".equals(desc)
                  ? new String[]{"fieldSetBoolean", "(Ljava/lang/reflect/Field;Ljava/lang/Object;Z)V"} : null;
         case "setByte":
            return "(Ljava/lang/Object;B)V".equals(desc)
                  ? new String[]{"fieldSetByte", "(Ljava/lang/reflect/Field;Ljava/lang/Object;B)V"} : null;
         case "setShort":
            return "(Ljava/lang/Object;S)V".equals(desc)
                  ? new String[]{"fieldSetShort", "(Ljava/lang/reflect/Field;Ljava/lang/Object;S)V"} : null;
         case "setChar":
            return "(Ljava/lang/Object;C)V".equals(desc)
                  ? new String[]{"fieldSetChar", "(Ljava/lang/reflect/Field;Ljava/lang/Object;C)V"} : null;
         case "setInt":
            return "(Ljava/lang/Object;I)V".equals(desc)
                  ? new String[]{"fieldSetInt", "(Ljava/lang/reflect/Field;Ljava/lang/Object;I)V"} : null;
         case "setLong":
            return "(Ljava/lang/Object;J)V".equals(desc)
                  ? new String[]{"fieldSetLong", "(Ljava/lang/reflect/Field;Ljava/lang/Object;J)V"} : null;
         case "setFloat":
            return "(Ljava/lang/Object;F)V".equals(desc)
                  ? new String[]{"fieldSetFloat", "(Ljava/lang/reflect/Field;Ljava/lang/Object;F)V"} : null;
         case "setDouble":
            return "(Ljava/lang/Object;D)V".equals(desc)
                  ? new String[]{"fieldSetDouble", "(Ljava/lang/reflect/Field;Ljava/lang/Object;D)V"} : null;
         default:
            return null;
      }
   }

   private static final String[] resolveArraySetHook(String owner, String name, String desc)
   {
      if (!"java/lang/reflect/Array".equals(owner)) return null;
      switch (name)
      {
         case "get":
            return "(Ljava/lang/Object;)Ljava/lang/Object;".equals(desc)
                  ? new String[]{"fieldGet", "(Ljava/lang/reflect/Field;Ljava/lang/Object;)Ljava/lang/Object;"} : null;
         case "set":
            return "(Ljava/lang/Object;ILjava/lang/Object;)V".equals(desc)
                  ? new String[]{"arraySet", "(Ljava/lang/Object;ILjava/lang/Object;)V"} : null;
         case "setBoolean":
            return "(Ljava/lang/Object;IZ)V".equals(desc)
                  ? new String[]{"arraySetBoolean", "(Ljava/lang/Object;IZ)V"} : null;
         case "setByte":
            return "(Ljava/lang/Object;IB)V".equals(desc)
                  ? new String[]{"arraySetByte", "(Ljava/lang/Object;IB)V"} : null;
         case "setShort":
            return "(Ljava/lang/Object;IS)V".equals(desc)
                  ? new String[]{"arraySetShort", "(Ljava/lang/Object;IS)V"} : null;
         case "setChar":
            return "(Ljava/lang/Object;IC)V".equals(desc)
                  ? new String[]{"arraySetChar", "(Ljava/lang/Object;IC)V"} : null;
         case "setInt":
            return "(Ljava/lang/Object;II)V".equals(desc)
                  ? new String[]{"arraySetInt", "(Ljava/lang/Object;II)V"} : null;
         case "setLong":
            return "(Ljava/lang/Object;IJ)V".equals(desc)
                  ? new String[]{"arraySetLong", "(Ljava/lang/Object;IJ)V"} : null;
         case "setFloat":
            return "(Ljava/lang/Object;IF)V".equals(desc)
                  ? new String[]{"arraySetFloat", "(Ljava/lang/Object;IF)V"} : null;
         case "setDouble":
            return "(Ljava/lang/Object;ID)V".equals(desc)
                  ? new String[]{"arraySetDouble", "(Ljava/lang/Object;ID)V"} : null;
         default:
            return null;
      }
   }

   private static final boolean isVarHandleWriteName(String name)
   {
      return name != null && ("set".equals(name) || "setVolatile".equals(name) || "setOpaque".equals(name)
            || "setRelease".equals(name) || "compareAndSet".equals(name)
            || name.startsWith("compareAndExchange") || name.startsWith("weakCompareAndSet")
            || name.startsWith("getAndSet") || name.startsWith("getAndAdd")
            || name.startsWith("getAndBitwise"));
   }

   private static final boolean isVarHandleReadName(String name)
   {
      return name != null && ("get".equals(name) || "getVolatile".equals(name)
            || "getAcquire".equals(name) || "getOpaque".equals(name));
   }

   private static final boolean matchesVarHandleWrite(String owner, String name)
   {
      return owner != null
            && ("java/lang/invoke/VarHandle".equals(owner) || owner.startsWith("java/lang/invoke/VarHandle"))
            && (isVarHandleWriteName(name) || isVarHandleReadName(name));
   }

   private static final String RENDER_DISPATCHER_DESC =
         "(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
   private static final String SHOULD_RENDER_DESC =
         "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z";
   private static final String OVERLAY_COORDS_DESC =
         "(Lnet/minecraft/world/entity/LivingEntity;F)I";

   private static final boolean matchesRenderDispatcherCall(String owner, String name, String desc)
   {
      return "net/minecraft/client/renderer/entity/EntityRenderDispatcher".equals(owner)
            && RENDER_DISPATCHER_DESC.equals(desc)
            && ("m_114384_".equals(name) || "render".equals(name));
   }

   private static final boolean matchesShouldRenderCall(String owner, String name, String desc)
   {
      return "net/minecraft/client/renderer/entity/EntityRenderDispatcher".equals(owner)
            && SHOULD_RENDER_DESC.equals(desc)
            && ("m_114397_".equals(name) || "shouldRender".equals(name));
   }

   private static final boolean matchesOverlayCoordsCall(String owner, String name, String desc)
   {
      return "net/minecraft/client/renderer/entity/LivingEntityRenderer".equals(owner)
            && OVERLAY_COORDS_DESC.equals(desc)
            && ("m_115338_".equals(name) || "getOverlayCoords".equals(name));
   }

   private static final boolean matchesOverlayVCall(String owner, String name, String desc)
   {
      return "net/minecraft/client/renderer/texture/OverlayTexture".equals(owner)
            && "(Z)I".equals(desc)
            && ("m_118096_".equals(name) || "v".equals(name));
   }

   private static final String[] resolveSynchedDataHook(String owner, String name, String desc)
   {
      if (!"net/minecraft/network/syncher/SynchedEntityData".equals(owner))
      {
         return null;
      }
      switch (desc)
      {
         case "(Lnet/minecraft/network/syncher/EntityDataAccessor;)Ljava/lang/Object;":
            return ("m_135370_".equals(name) || "get".equals(name))
                  ? new String[]{"synchedGet", "(Lnet/minecraft/network/syncher/SynchedEntityData;Lnet/minecraft/network/syncher/EntityDataAccessor;)Ljava/lang/Object;"}
                  : null;
         case "(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V":
            return ("m_135381_".equals(name) || "set".equals(name))
                  ? new String[]{"synchedSet", "(Lnet/minecraft/network/syncher/SynchedEntityData;Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V"}
                  : null;
         case "(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V":
            return ("m_276349_".equals(name) || "set".equals(name))
                  ? new String[]{"synchedSetForce", "(Lnet/minecraft/network/syncher/SynchedEntityData;Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V"}
                  : null;
         case "(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;":
            return ("m_135379_".equals(name) || "getItem".equals(name))
                  ? new String[]{"synchedGetItem", "(Lnet/minecraft/network/syncher/SynchedEntityData;Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;"}
                  : null;
         default:
            return null;
      }
   }

   private static final boolean matchesDirectEntityRendererCall(String owner, String name, String desc)
   {
      if (owner == null || name == null || desc == null
            || owner.startsWith("net/minecraftforge/lessiertranscen/")
            || owner.equals("net/minecraft/client/renderer/entity/EntityRenderDispatcher"))
            {
         return false;
      }
      if (!desc.startsWith("(L") || !desc.endsWith(";FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
      {
         return false;
      }
      return "m_7392_".equals(name) || ("render".equals(name) && owner.endsWith("Renderer"));
   }

   private static final String CLIENT_CALLS_OWNER = "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass";

   private static final String[] resolveWorldContainerHook(String owner, String name, String desc) {
      if (owner == null || name == null || desc == null) {
         return null;
      }
      if ("net/minecraft/world/level/entity/PersistentEntitySectionManager".equals(owner)) {
         if ("(Lnet/minecraft/world/level/entity/EntityAccess;)Z".equals(desc)) {
            if ("m_157533_".equals(name) || "addNewEntity".equals(name)) {
               return new String[]{"pesmAddNewEntity", "(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;Lnet/minecraft/world/level/entity/EntityAccess;)Z"};
            }
            if ("addNewEntityWithoutEvent".equals(name)) {
               return new String[]{"pesmAddNewEntityWithoutEvent", "(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;Lnet/minecraft/world/level/entity/EntityAccess;)Z"};
            }
         } else if ("(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z".equals(desc)) {
            if ("m_157538_".equals(name) || "addEntity".equals(name)) {
               return new String[]{"pesmAddEntity", "(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"};
            }
            if ("addEntityWithoutEvent".equals(name)) {
               return new String[]{"pesmAddEntityWithoutEvent", "(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"};
            }
         }
         return null;
      }
      if ("net/minecraft/world/level/entity/EntityLookup".equals(owner)
            && "(Lnet/minecraft/world/level/entity/EntityAccess;)V".equals(desc)
            && ("m_156814_".equals(name) || "add".equals(name))) {
         return new String[]{"entityLookupAdd", "(Lnet/minecraft/world/level/entity/EntityLookup;Lnet/minecraft/world/level/entity/EntityAccess;)V"};
      }
      if ("net/minecraft/world/level/entity/EntitySection".equals(owner)
            && "(Lnet/minecraft/world/level/entity/EntityAccess;)V".equals(desc)
            && ("m_188346_".equals(name) || "add".equals(name))) {
         return new String[]{"entitySectionAdd", "(Lnet/minecraft/world/level/entity/EntitySection;Lnet/minecraft/world/level/entity/EntityAccess;)V"};
      }
      if ("net/minecraft/world/level/entity/EntityTickList".equals(owner)) {
         if ("(Lnet/minecraft/world/entity/Entity;)V".equals(desc)
               && ("m_156908_".equals(name) || "add".equals(name))) {
            return new String[]{"entityTickListAdd", "(Lnet/minecraft/world/level/entity/EntityTickList;Lnet/minecraft/world/entity/Entity;)V"};
         }
         if ("(Ljava/util/function/Consumer;)V".equals(desc)
               && ("m_156910_".equals(name) || "forEach".equals(name))) {
            return new String[]{"entityTickListForEach", "(Lnet/minecraft/world/level/entity/EntityTickList;Ljava/util/function/Consumer;)V"};
         }
      }
      if ("net/minecraft/util/ClassInstanceMultiMap".equals(owner)
            && "(Ljava/lang/Object;)Z".equals(desc)
            && "add".equals(name)) {
         return new String[]{"multiMapAdd", "(Lnet/minecraft/util/ClassInstanceMultiMap;Ljava/lang/Object;)Z"};
      }
      if ("net/minecraft/world/level/entity/EntitySectionStorage".equals(owner)
            && "(J)V".equals(desc)
            && ("m_156897_".equals(name) || "remove".equals(name))) {
         return new String[]{"sectionStorageRemove", "(Lnet/minecraft/world/level/entity/EntitySectionStorage;J)V"};
      }
      if ("net/minecraft/server/MinecraftServer".equals(owner)) {
         if ("(Ljava/util/function/BooleanSupplier;)V".equals(desc) && ("m_5705_".equals(name) || "tickServer".equals(name))) {
            return new String[]{"serverTickServer", "(Lnet/minecraft/server/MinecraftServer;Ljava/util/function/BooleanSupplier;)V"};
         }
         if ("()V".equals(desc) && ("m_7041_".equals(name) || "stopServer".equals(name))) {
            return new String[]{"serverStopServer", "(Lnet/minecraft/server/MinecraftServer;)V"};
         }
         return null;
      }
      if (("net/minecraft/world/level/Level".equals(owner)
            || "net/minecraft/server/level/ServerLevel".equals(owner)
            || "net/minecraft/client/multiplayer/ClientLevel".equals(owner))
            && "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z".equals(desc)
            && ("m_6933_".equals(name) || "setBlock".equals(name))) {
         return new String[]{"levelSetBlock", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"};
      }
      if ("net/minecraft/world/level/chunk/LevelChunk".equals(owner)
            && "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;".equals(desc)
            && ("m_6978_".equals(name) || "setBlockState".equals(name))) {
         return new String[]{"chunkSetBlockState", "(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"};
      }
      if ("net/minecraft/world/level/chunk/LevelChunkSection".equals(owner)) {
         if ("(IIILnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;".equals(desc)
               && ("m_62986_".equals(name) || "setBlockState".equals(name))) {
            return new String[]{"sectionSetBlockState4", "(Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;"};
         }
         if ("(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;".equals(desc)
               && ("m_62991_".equals(name) || "setBlockState".equals(name))) {
            return new String[]{"sectionSetBlockState", "(Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"};
         }
         return null;
      }
      if (("net/minecraft/world/BossEvent".equals(owner) || "net/minecraft/server/level/ServerBossEvent".equals(owner))
            && "(F)V".equals(desc)
            && ("m_142711_".equals(name) || "setProgress".equals(name))) {
         return new String[]{"bossSetProgress", "(Lnet/minecraft/world/BossEvent;F)V"};
      }
      return null;
   }

   private static final String[] resolveClientCallHook(String owner, String name, String desc) {
      if (owner == null || name == null || desc == null) {
         return null;
      }
      if ("net/minecraft/client/multiplayer/ClientLevel".equals(owner)) {
         if ("(ILnet/minecraft/world/entity/Entity;)V".equals(desc) && ("m_104739_".equals(name) || "addEntity".equals(name))) {
            return new String[]{"clientAddEntityCall", "(Lnet/minecraft/client/multiplayer/ClientLevel;ILnet/minecraft/world/entity/Entity;)V"};
         }
         if ("(ILnet/minecraft/world/entity/Entity$RemovalReason;)V".equals(desc) && ("m_171642_".equals(name) || "removeEntity".equals(name))) {
            return new String[]{"clientRemoveEntityCall", "(Lnet/minecraft/client/multiplayer/ClientLevel;ILnet/minecraft/world/entity/Entity$RemovalReason;)V"};
         }
         return null;
      }
      if ("net/minecraft/client/Minecraft".equals(owner)
            && "(Lnet/minecraft/client/gui/screens/Screen;)V".equals(desc)
            && ("m_91152_".equals(name) || "setScreen".equals(name))) {
         return new String[]{"minecraftSetScreenCall", "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/Screen;)V"};
      }
      if ("net/minecraft/client/renderer/GameRenderer".equals(owner)
            && "(FJZ)V".equals(desc)
            && ("m_109093_".equals(name) || "render".equals(name))) {
         return new String[]{"gameRendererRenderCall", "(Lnet/minecraft/client/renderer/GameRenderer;FJZ)V"};
      }
      if ("net/minecraft/client/renderer/LevelRenderer".equals(owner)) {
         if ("(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V".equals(desc)
               && ("m_109599_".equals(name) || "renderLevel".equals(name))) {
            return new String[]{"levelRendererRenderLevelCall", "(Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V"};
         }
         if ("(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V".equals(desc)
               && ("m_202423_".equals(name) || "renderSky".equals(name))) {
            return new String[]{"levelRendererRenderSkyCall", "(Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V"};
         }
         if ("(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V".equals(desc)
               && ("m_253054_".equals(name) || "renderClouds".equals(name))) {
            return new String[]{"levelRendererRenderCloudsCall", "(Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V"};
         }
         return null;
      }
      if ("net/minecraft/client/gui/Gui".equals(owner) || "net/minecraftforge/client/gui/overlay/ForgeGui".equals(owner)) {
         if ("(Lnet/minecraft/client/gui/GuiGraphics;F)V".equals(desc) && ("m_280421_".equals(name) || "render".equals(name))) {
            return new String[]{"guiRenderCall", "(Lnet/minecraft/client/gui/Gui;Lnet/minecraft/client/gui/GuiGraphics;F)V"};
         }
         if ("(Lnet/minecraft/client/gui/GuiGraphics;I)V".equals(desc) && "renderSelectedItemName".equals(name)) {
            return new String[]{"guiRenderSelectedItemNameCall", "(Lnet/minecraft/client/gui/Gui;Lnet/minecraft/client/gui/GuiGraphics;I)V"};
         }
         return null;
      }
      if ("net/minecraft/client/gui/components/BossHealthOverlay".equals(owner)) {
         if ("(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)V".equals(desc) && ("m_93711_".equals(name) || "update".equals(name))) {
            return new String[]{"bossOverlayUpdateCall", "(Lnet/minecraft/client/gui/components/BossHealthOverlay;Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)V"};
         }
         if ("(Lnet/minecraft/client/gui/GuiGraphics;)V".equals(desc) && ("m_280652_".equals(name) || "render".equals(name))) {
            return new String[]{"bossOverlayRenderCall", "(Lnet/minecraft/client/gui/components/BossHealthOverlay;Lnet/minecraft/client/gui/GuiGraphics;)V"};
         }
         return null;
      }
      if ("net/minecraft/client/gui/GuiGraphics".equals(owner)) {
         if ("(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V".equals(desc)
               && ("m_280497_".equals(name) || "renderTooltipInternal".equals(name))) {
            return new String[]{"guiGraphicsRenderTooltipInternalCall", "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V"};
         }
         if ("(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I".equals(desc)
               && ("m_280614_".equals(name) || "drawString".equals(name))) {
            return new String[]{"guiGraphicsDrawComponentCall", "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"};
         }
         if ("(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I".equals(desc)
               && ("m_280649_".equals(name) || "drawString".equals(name))) {
            return new String[]{"guiGraphicsDrawSequenceCall", "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I"};
         }
         return null;
      }
      return null;
   }

   private static final boolean isEntityGetterCall(String owner, String name, String desc)
   {
      return resolveEntityGetterHook(owner, name, desc) != null;
   }

   static final boolean isWatchedCall(String owner, String name, String desc)
   {
      return resolveEntityGetterHook(owner, name, desc) != null
            || resolveForeignStaticGetterRedirect(owner, desc) != null
            || resolveWorldContainerHook(owner, name, desc) != null
            || resolveClientCallHook(owner, name, desc) != null
            || resolveEntityCallHook(owner, name, desc) != null
            || resolveSynchedDataHook(owner, name, desc) != null
            || resolveUnsafeWriteHook(owner, name, desc) != null
            || resolveFieldSetHook(owner, name, desc) != null
            || resolveArraySetHook(owner, name, desc) != null
            || matchesVarHandleWrite(owner, name)
            || ("java/lang/invoke/VarHandle".equals(owner) && "toMethodHandle".equals(name))
            || ("java/lang/invoke/MethodHandles$Lookup".equals(owner)
                && ("findStatic".equals(name) || "findSetter".equals(name) || "findStaticSetter".equals(name)
                    || "unreflectSetter".equals(name) || "findGetter".equals(name)
                    || "findStaticGetter".equals(name) || "unreflectGetter".equals(name)))
            || matchesRenderDispatcherCall(owner, name, desc)
            || matchesShouldRenderCall(owner, name, desc)
            || matchesOverlayCoordsCall(owner, name, desc)
            || matchesOverlayVCall(owner, name, desc)
            || matchesDirectEntityRendererCall(owner, name, desc)
            || ("com/mojang/brigadier/CommandDispatcher".equals(owner) && "execute".equals(name)
                && "(Lcom/mojang/brigadier/ParseResults;)I".equals(desc))
            || HealthFieldAnalyser.isWatchedGetter(owner, name, desc)
            || (owner != null && !owner.startsWith("java/") && !owner.startsWith("javax/") && !owner.startsWith("jdk/")
            && matchesHealthCall(name, desc));
   }

   /**
    * Rewrites call sites of {@code getHealth}/{@code isDeadOrDying}/{@code isAlive},
    * {@code Method.invoke}, and {@code Lookup.defineHiddenClass}, plus health/death declarations on
    * foreign classes. Invoked directly from the JVMTI {@code ClassFileLoadHook} pipeline.
    */
   static final byte[] rewrite(byte[] classfileBuffer, String dotted, ClassLoader loader)
   {
      if (AllReturnClass.transcenVisualLibrary(dotted))
      {
         return null;
      }
      if (loader == null || classfileBuffer == null || classfileBuffer.length < 8)
      {
         return null;
      }
      final int majorVersion = ((classfileBuffer[6] & 0xFF) << 8) | (classfileBuffer[7] & 0xFF);
      if (majorVersion < 50)
      {
         return null;
      }
      if (dotted == null || InterceptedWhitelist.isOwnResource(loader, dotted.replace('.', '/')))
      {
         return null;
      }
      final boolean isRealMc = InterceptedWhitelist.isMinecraftResource(loader, dotted);
      final boolean isRealForge = InterceptedWhitelist.isForgeResource(loader, dotted);
      final boolean canLinkGame = AllReturnClass.canLinkGameLayer(loader);
      final boolean canBridgeBoot = !canLinkGame && BootGateBridge.isReady();
      if (!canLinkGame && !canBridgeBoot)
      {
         return null;
      }
      final boolean canInterceptMh = majorVersion >= 51
            && !isRealMc
            && !dotted.contains("+0x")
            && !dotted.contains("/0x")
            && (canLinkGame || canBridgeBoot);
      final byte[] originalRecordInput = classfileBuffer;
      ClassReader reader = new ClassReader(classfileBuffer);
      try
      {
         SUPERS.putIfAbsent(reader.getClassName(), reader.getSuperName());
      } catch (Throwable ignored)
      { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("HealthClampAgent.java:958", ignored); 
      }
      classfileBuffer = TranscenRecords.transcenNormalize(loader, null, classfileBuffer, reader);
      if (classfileBuffer != originalRecordInput)
      {
         reader = new ClassReader(classfileBuffer);
      }
      final boolean excluded = InterceptedWhitelist.isInfraExcluded(loader, dotted);
      final boolean forgeCommand = canLinkGame && isRealForge && dotted.startsWith("net.minecraftforge.server.command.");
      final boolean forgeGuiOverlay = canLinkGame && isRealForge && dotted.startsWith("net.minecraftforge.client.gui.overlay.");
      final boolean brigadierNode = canLinkGame && "com.mojang.brigadier.tree.CommandNode".equals(dotted);
      final boolean vanillaCommands = canLinkGame && "net.minecraft.commands.Commands".equals(dotted);
      final boolean listenerListClass = canLinkGame && "net.minecraftforge.eventbus.ListenerList".equals(dotted);
      final boolean mixinOwned = MIXIN_OWNED.contains(dotted);
      if (excluded && !forgeCommand && !forgeGuiOverlay && !brigadierNode && !listenerListClass) {
         return classfileBuffer == originalRecordInput ? null : classfileBuffer;
      }
      final boolean hasTickHook = containsBytes(classfileBuffer, "onEntityTick");
      final boolean hasDeclHook = containsBytes(classfileBuffer, "enterRewritten");
      final boolean isTargetWorld = canLinkGame && ("net.minecraft.server.level.ServerLevel".equals(dotted)
            || "net.minecraft.client.multiplayer.ClientLevel".equals(dotted));
      final boolean hasWorldInitHook = isTargetWorld && containsBytes(classfileBuffer, "onWorldConstructed");
      ClassWriter writer = new ClassWriter(reader, 0);
      boolean[] changed = {false};
      reader.accept(new ClassVisitor(Opcodes.ASM9, writer)
      {
         @Override
         public final MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                          String[] exceptions)
                                          {
            MethodVisitor inner = super.visitMethod(access, name, descriptor, signature, exceptions);
            if (listenerListClass && "register".equals(name)
                  && "(ILnet/minecraftforge/eventbus/api/EventPriority;Lnet/minecraftforge/eventbus/api/IEventListener;)V".equals(descriptor))
            {
               changed[0] = true;
               return new MethodVisitor(Opcodes.ASM9, inner)
               {
                  @Override
                  public final void visitCode()
                  {
                     super.visitCode();
                     org.objectweb.asm.Label allow = new org.objectweb.asm.Label();
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER,
                           "isBlockedListenerList", "(Ljava/lang/Object;)Z", false);
                     super.visitJumpInsn(Opcodes.IFEQ, allow);
                     super.visitInsn(Opcodes.RETURN);
                     super.visitLabel(allow);
                     super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                  }

                  @Override
                  public final void visitMaxs(int maxStack, int maxLocals)
                  {
                     super.visitMaxs(Math.min(0xFFFF, Math.max(maxStack, 2)), maxLocals);
                  }
               };
            }
            if (brigadierNode && "getCommand".equals(name) && "()Lcom/mojang/brigadier/Command;".equals(descriptor))
            {
               // Restore pure vanilla CommandNode.getCommand() body (strips Mixin injection without SCHEMA_CHANGED).
               changed[0] = true;
               return new MethodVisitor(Opcodes.ASM9, null)
               {
                  @Override
                  public final void visitEnd()
                  {
                     inner.visitCode();
                     inner.visitVarInsn(Opcodes.ALOAD, 0);
                     inner.visitFieldInsn(Opcodes.GETFIELD, "com/mojang/brigadier/tree/CommandNode",
                           "command", "Lcom/mojang/brigadier/Command;");
                     inner.visitInsn(Opcodes.ARETURN);
                     inner.visitMaxs(1, 1);
                     inner.visitEnd();
                  }
               };
            }
            final boolean tickMethod = canLinkGame && !excluded && !mixinOwned && !hasTickHook && (access & Opcodes.ACC_STATIC) == 0
                  && "()V".equals(descriptor) && ("m_8119_".equals(name) || "tick".equals(name));
            final boolean declaration = canLinkGame && !excluded && !mixinOwned && !hasDeclHook && (access & Opcodes.ACC_STATIC) == 0
                  && (("()F".equals(descriptor) && ("m_21223_".equals(name) || "getHealth".equals(name)))
                  || ("()Z".equals(descriptor) && ("m_21224_".equals(name) || "isDeadOrDying".equals(name))));
            final boolean worldCtor = isTargetWorld && !hasWorldInitHook && "<init>".equals(name);
            final boolean calls = !excluded || forgeGuiOverlay;
            final boolean getterCalls = canLinkGame && (!excluded || forgeCommand || forgeGuiOverlay);
            if (!declaration && !calls && !tickMethod && !getterCalls && !worldCtor)
            {
               return inner;
            }
            final boolean isFloat = "()F".equals(descriptor);
            return new MethodVisitor(Opcodes.ASM9, inner)
            {
               // Tracks strictly linear, unescaped non-own ANEWARRAY literal initializers
               // (anewarray T -> [dup, const_idx > lastIdx, simple ref load, aastore]+).
               // Every target slot is mathematically guaranteed to be null and the array cannot
               // be our own/internal protected array, so emitting raw AASTORE is 100% zero-weakening
               // and avoids triggering HotSpot 17 C2 GraphKit::use_exception_state crash inside
               // wrapAllTryCatchNode-wrapped foreign methods (e.g. annihilation GhostProbe::coords).
               private int freshArrState = 0;
               private int freshArrLastIdx = -1;
               private int freshArrCurIdx = -1;

               private void resetFreshArr()
               {
                  freshArrState = 0;
                  freshArrLastIdx = -1;
                  freshArrCurIdx = -1;
               }

               @Override
               public final void visitCode()
               {
                  resetFreshArr();
                  super.visitCode();
                  if (tickMethod)
                  {
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/EngenderHooks",
                           "onEntityTick", "(Ljava/lang/Object;)V", false);
                     changed[0] = true;
                  }
                  if (declaration)
                  {
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/EngenderHooks",
                           "enterRewritten", "(Ljava/lang/Object;)V", false);
                  }
               }

               @Override
               public final void visitMethodInsn(int opcode, String owner, String callName, String callDesc, boolean itf)
               {
                  resetFreshArr();
                  if (vanillaCommands && opcode == Opcodes.INVOKEVIRTUAL
                        && "com/mojang/brigadier/CommandDispatcher".equals(owner)
                        && "execute".equals(callName)
                        && "(Lcom/mojang/brigadier/ParseResults;)I".equals(callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER,
                           "executeCommandSafe", "(Ljava/lang/Object;Lcom/mojang/brigadier/ParseResults;)I", false);
                     changed[0] = true;
                     return;
                  }
                  if (getterCalls && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE))
                  {
                     if (forgeCommand
                           && "java/lang/Iterable".equals(owner)
                           && "forEach".equals(callName)
                           && "(Ljava/util/function/Consumer;)V".equals(callDesc))
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER,
                              "safeEntityForEach", "(Ljava/lang/Iterable;Ljava/util/function/Consumer;)V", false);
                        changed[0] = true;
                        return;
                     }
                     String[] getterHook = resolveEntityGetterHook(owner, callName, callDesc);
                     if (getterHook != null)
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER, getterHook[0], getterHook[1], false);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (getterCalls && opcode == Opcodes.INVOKESTATIC
                        && (forgeCommand || forgeGuiOverlay || isRealMc)) {
                     String[] staticRedirect = resolveForeignStaticGetterRedirect(owner, callDesc);
                     if (staticRedirect != null) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER, staticRedirect[0], staticRedirect[1], false);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKEVIRTUAL) {
                     String[] worldHook = resolveWorldContainerHook(owner, callName, callDesc);
                     if (worldHook != null) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, SIGHT_CALLS_OWNER, worldHook[0], worldHook[1], false);
                        changed[0] = true;
                        return;
                     }
                     String[] clientHook = resolveClientCallHook(owner, callName, callDesc);
                     if (clientHook != null) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, CLIENT_CALLS_OWNER, clientHook[0], clientHook[1], false);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (canLinkGame && calls && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE))
                  {
                     String[] entityHook = resolveEntityCallHook(owner, callName, callDesc);
                     if (entityHook != null)
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, ENTITY_CALLS_OWNER, entityHook[0], entityHook[1], false);
                        changed[0] = true;
                        return;
                     }
                     if (!"net.minecraft.network.syncher.SynchedEntityData".equals(dotted))
                     {
                        String[] synchedHook = resolveSynchedDataHook(owner, callName, callDesc);
                        if (synchedHook != null)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, ENTITY_CALLS_OWNER, synchedHook[0], synchedHook[1], false);
                           changed[0] = true;
                           return;
                        }
                     }
                  }
                  if (calls && canInterceptMh && opcode == Opcodes.INVOKESTATIC)
                  {
                     if (!isRealForge)
                     {
                        String arrOwner = canLinkGame ? HOLDER_PROTECT_OWNER : LT_GATE_OWNER;
                        if ("java/lang/System".equals(owner) && "arraycopy".equals(callName)
                              && "(Ljava/lang/Object;ILjava/lang/Object;II)V".equals(callDesc))
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, arrOwner,
                                 "guardedArrayCopy", "(Ljava/lang/Object;ILjava/lang/Object;II)V", false);
                           changed[0] = true;
                           return;
                        }
                        if ("java/util/Arrays".equals(owner) && "fill".equals(callName))
                        {
                           if ("([Ljava/lang/Object;Ljava/lang/Object;)V".equals(callDesc))
                           {
                              super.visitMethodInsn(Opcodes.INVOKESTATIC, arrOwner,
                                    "guardedArraysFill", "([Ljava/lang/Object;Ljava/lang/Object;)V", false);
                              changed[0] = true;
                              return;
                           }
                           if ("([Ljava/lang/Object;IILjava/lang/Object;)V".equals(callDesc))
                           {
                              super.visitMethodInsn(Opcodes.INVOKESTATIC, arrOwner,
                                    "guardedArraysFillRange", "([Ljava/lang/Object;IILjava/lang/Object;)V", false);
                              changed[0] = true;
                              return;
                           }
                        }
                     }
                     String[] arrayHook = resolveArraySetHook(owner, callName, callDesc);
                     if (arrayHook != null)
                     {
                        if (canLinkGame)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER, arrayHook[0], arrayHook[1], false);
                        } else
                        {
                           super.visitInvokeDynamicInsn("R$" + arrayHook[0], arrayHook[1], LT_GATE_BRIDGE_BOOTSTRAP);
                        }
                        changed[0] = true;
                        return;
                     }
                     if (matchesVarHandleWrite(owner, callName)
                           && callDesc != null && callDesc.startsWith("(Ljava/lang/invoke/VarHandle;")
                           && ((Type.getArgumentsAndReturnSizes(callDesc) >> 2) < 254))
                     {
                        super.visitInvokeDynamicInsn(callName, callDesc, canLinkGame ? VH_BOOTSTRAP : LT_GATE_VH_BOOTSTRAP);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (calls && canInterceptMh && opcode == Opcodes.INVOKEVIRTUAL)
                  {
                     String[] unsafeHook = resolveUnsafeWriteHook(owner, callName, callDesc);
                     if (unsafeHook != null)
                     {
                        if (canLinkGame)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, UNSAFE_INTERCEPTOR_OWNER, unsafeHook[0], unsafeHook[1], false);
                        } else
                        {
                           super.visitInvokeDynamicInsn("U$" + unsafeHook[0], unsafeHook[1], LT_GATE_BRIDGE_BOOTSTRAP);
                        }
                        changed[0] = true;
                        return;
                     }
                     String[] fieldHook = resolveFieldSetHook(owner, callName, callDesc);
                     if (fieldHook != null)
                     {
                        if (canLinkGame)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER, fieldHook[0], fieldHook[1], false);
                        } else
                        {
                           super.visitInvokeDynamicInsn("R$" + fieldHook[0], fieldHook[1], LT_GATE_BRIDGE_BOOTSTRAP);
                        }
                        changed[0] = true;
                        return;
                     }
                     if ("java/lang/invoke/VarHandle".equals(owner)
                           && "toMethodHandle".equals(callName)
                           && "(Ljava/lang/invoke/VarHandle$AccessMode;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                     {
                        String vhDesc = "(Ljava/lang/invoke/VarHandle;Ljava/lang/invoke/VarHandle$AccessMode;)Ljava/lang/invoke/MethodHandle;";
                        if (canLinkGame)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER,
                                 "varHandleToMethodHandle", vhDesc, false);
                        } else
                        {
                           super.visitInvokeDynamicInsn("R$varHandleToMethodHandle", vhDesc, LT_GATE_BRIDGE_BOOTSTRAP);
                        }
                        changed[0] = true;
                        return;
                     }
                     if (matchesVarHandleWrite(owner, callName) && ((Type.getArgumentsAndReturnSizes(callDesc) >> 2) < 254))
                     {
                        super.visitInvokeDynamicInsn(
                              callName,
                              "(Ljava/lang/invoke/VarHandle;" + callDesc.substring(1),
                              canLinkGame ? VH_BOOTSTRAP : LT_GATE_VH_BOOTSTRAP);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKEVIRTUAL && matchesRenderDispatcherCall(owner, callName, callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                           "transcenRenderCall",
                           "(Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;" + RENDER_DISPATCHER_DESC.substring(1),
                           false);
                     changed[0] = true;
                     return;
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKEVIRTUAL && matchesShouldRenderCall(owner, callName, callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                           "transcenShouldRenderCall",
                           "(Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;" + SHOULD_RENDER_DESC.substring(1),
                           false);
                     changed[0] = true;
                     return;
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKEVIRTUAL
                        && !dotted.startsWith("net.minecraft.client.renderer.entity.")
                        && !"m_7392_".equals(name) && !"render".equals(name)
                        && matchesDirectEntityRendererCall(owner, callName, callDesc))
                        {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                           "transcenDirectEntityRender",
                           "(Lnet/minecraft/client/renderer/entity/EntityRenderer;Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
                           false);
                     changed[0] = true;
                     return;
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKESTATIC && matchesOverlayCoordsCall(owner, callName, callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                           "transcenOverlayCoordsCall",
                           OVERLAY_COORDS_DESC,
                           false);
                     changed[0] = true;
                     return;
                  }
                  if (canLinkGame && calls && opcode == Opcodes.INVOKESTATIC && matchesOverlayVCall(owner, callName, callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/AvatarAbsoluteKillRenderClass",
                           "transcenOverlayVCall",
                           "(Z)I",
                           false);
                     changed[0] = true;
                     return;
                  }
                  if (calls && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/invoke/MethodHandles$Lookup".equals(owner)
                        && "defineHiddenClass".equals(callName)
                        && "([BZ[Ljava/lang/invoke/MethodHandles$ClassOption;)Ljava/lang/invoke/MethodHandles$Lookup;".equals(callDesc))
                        {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           canLinkGame ? "net/minecraftforge/lessiertranscen/EngenderHooks" : LT_GATE_OWNER,
                           "defineHiddenLookupIntercepted",
                           "(Ljava/lang/Object;[BZ[Ljava/lang/Object;)Ljava/lang/invoke/MethodHandles$Lookup;", false);
                     changed[0] = true;
                     return;
                  }
                  if (calls && canInterceptMh && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/invoke/MethodHandles$Lookup".equals(owner))
                        {
                     String lookupHook = null;
                     String lookupDesc = null;
                     if ("findStatic".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindStatic";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findVirtual".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindVirtual";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findSpecial".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindSpecial";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("unreflect".equals(callName)
                           && "(Ljava/lang/reflect/Method;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupUnreflect";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/reflect/Method;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findSetter".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindSetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findStaticSetter".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindStaticSetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("unreflectSetter".equals(callName)
                           && "(Ljava/lang/reflect/Field;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupUnreflectSetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/reflect/Field;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findGetter".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindGetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("findStaticGetter".equals(callName)
                           && "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupFindStaticGetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/invoke/MethodHandle;";
                     } else if ("unreflectGetter".equals(callName)
                           && "(Ljava/lang/reflect/Field;)Ljava/lang/invoke/MethodHandle;".equals(callDesc))
                           {
                        lookupHook = "lookupUnreflectGetter";
                        lookupDesc = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/reflect/Field;)Ljava/lang/invoke/MethodHandle;";
                     }
                     if (lookupHook != null)
                     {
                        if (canLinkGame)
                        {
                           super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER, lookupHook, lookupDesc, false);
                        } else
                        {
                           super.visitInvokeDynamicInsn("R$" + lookupHook, lookupDesc, LT_GATE_BRIDGE_BOOTSTRAP);
                        }
                        changed[0] = true;
                        return;
                     }
                  }
                  if (calls && opcode == Opcodes.INVOKEINTERFACE
                        && "java/lang/instrument/Instrumentation".equals(owner))
                        {
                     if ("retransformClasses".equals(callName) && "([Ljava/lang/Class;)V".equals(callDesc))
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                              canLinkGame ? REFLECTION_INTERCEPTOR_OWNER : LT_GATE_OWNER,
                              "instRetransform",
                              canLinkGame ? "(Ljava/lang/instrument/Instrumentation;[Ljava/lang/Class;)V" : "(Ljava/lang/Object;[Ljava/lang/Class;)V",
                              false);
                        changed[0] = true;
                        return;
                     }
                     if ("redefineClasses".equals(callName) && "([Ljava/lang/instrument/ClassDefinition;)V".equals(callDesc))
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                              canLinkGame ? REFLECTION_INTERCEPTOR_OWNER : LT_GATE_OWNER,
                              "instRedefine",
                              canLinkGame ? "(Ljava/lang/instrument/Instrumentation;[Ljava/lang/instrument/ClassDefinition;)V" : "(Ljava/lang/Object;[Ljava/lang/Object;)V",
                              false);
                        changed[0] = true;
                        return;
                     }
                     if ("getAllLoadedClasses".equals(callName) && "()[Ljava/lang/Class;".equals(callDesc))
                     {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                              canLinkGame ? REFLECTION_INTERCEPTOR_OWNER : LT_GATE_OWNER,
                              "instGetAllLoadedClasses",
                              canLinkGame ? "(Ljava/lang/instrument/Instrumentation;)[Ljava/lang/Class;" : "(Ljava/lang/Object;)[Ljava/lang/Class;",
                              false);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (calls && canInterceptMh && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/Thread".equals(owner)
                        && "setPriority".equals(callName)
                        && "(I)V".equals(callDesc))
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           canLinkGame ? REFLECTION_INTERCEPTOR_OWNER : LT_GATE_OWNER,
                           "threadSetPriority",
                           "(Ljava/lang/Thread;I)V", false);
                     changed[0] = true;
                     return;
                  }
                  if (calls && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/reflect/Method".equals(owner)
                        && "invoke".equals(callName)
                        && "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;".equals(callDesc))
                        {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           canLinkGame ? "net/minecraftforge/lessiertranscen/EngenderHooks" : LT_GATE_OWNER,
                           "invokeIntercepted",
                           "(Ljava/lang/reflect/Method;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                     changed[0] = true;
                     return;
                  }
                  if (calls && canInterceptMh && opcode == Opcodes.INVOKEVIRTUAL
                        && "java/lang/invoke/MethodHandle".equals(owner))
                        {
                     if (("invoke".equals(callName) || "invokeExact".equals(callName))
                           && ((Type.getArgumentsAndReturnSizes(callDesc) >> 2) < 254))
                           {
                        super.visitInvokeDynamicInsn(
                              callName,
                              "(Ljava/lang/invoke/MethodHandle;" + callDesc.substring(1),
                              canLinkGame ? MH_BOOTSTRAP : LT_GATE_MH_BOOTSTRAP);
                        changed[0] = true;
                        return;
                     }
                     if ("invokeWithArguments".equals(callName))
                     {
                        if ("([Ljava/lang/Object;)Ljava/lang/Object;".equals(callDesc))
                        {
                           String d = "(Ljava/lang/invoke/MethodHandle;[Ljava/lang/Object;)Ljava/lang/Object;";
                           if (canLinkGame)
                           {
                              super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER,
                                    "invokeWithArguments", d, false);
                           } else
                           {
                              super.visitInvokeDynamicInsn("R$invokeWithArguments", d, LT_GATE_BRIDGE_BOOTSTRAP);
                           }
                           changed[0] = true;
                           return;
                        }
                        if ("(Ljava/util/List;)Ljava/lang/Object;".equals(callDesc))
                        {
                           String d = "(Ljava/lang/invoke/MethodHandle;Ljava/util/List;)Ljava/lang/Object;";
                           if (canLinkGame)
                           {
                              super.visitMethodInsn(Opcodes.INVOKESTATIC, REFLECTION_INTERCEPTOR_OWNER,
                                    "invokeWithArgumentsList", d, false);
                           } else
                           {
                              super.visitInvokeDynamicInsn("R$invokeWithArgumentsList", d, LT_GATE_BRIDGE_BOOTSTRAP);
                           }
                           changed[0] = true;
                           return;
                        }
                     }
                  }
                  if (canLinkGame && calls && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE || opcode == Opcodes.INVOKESTATIC))
                  {
                     if (HealthFieldAnalyser.isWatchedFloatGetter(owner, callName, callDesc))
                     {
                        super.visitInsn(Opcodes.DUP);
                        super.visitMethodInsn(opcode, owner, callName, callDesc, itf);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                              "net/minecraftforge/lessiertranscen/HealthFieldAnalyser", "clampFloat",
                              "(Ljava/lang/Object;F)F", false);
                        changed[0] = true;
                        return;
                     }
                     if (HealthFieldAnalyser.isWatchedDoubleGetter(owner, callName, callDesc))
                     {
                        super.visitInsn(Opcodes.DUP);
                        super.visitMethodInsn(opcode, owner, callName, callDesc, itf);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                              "net/minecraftforge/lessiertranscen/HealthFieldAnalyser", "clampDouble",
                              "(Ljava/lang/Object;D)D", false);
                        changed[0] = true;
                        return;
                     }
                  }
                  if (calls && (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE)
                        && !owner.startsWith("java/") && !owner.startsWith("javax/") && !owner.startsWith("jdk/")
                        && matchesHealthCall(callName, callDesc))
                        {
                     String hook;
                     String hookDesc;
                     if ("()F".equals(callDesc))
                     {
                        hook = "custom_getHealth";
                        hookDesc = "(Ljava/lang/Object;)F";
                     } else if ("m_6084_".equals(callName) || "isAlive".equals(callName))
                     {
                        hook = "custom_isAlive";
                        hookDesc = "(Ljava/lang/Object;)Z";
                     } else
                     {
                        hook = "custom_isDeadOrDying";
                        hookDesc = "(Ljava/lang/Object;)Z";
                     }
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           canLinkGame ? "net/minecraftforge/lessiertranscen/EngenderHooks" : LT_GATE_OWNER,
                           hook, hookDesc, false);
                     changed[0] = true;
                     return;
                  }
                  super.visitMethodInsn(opcode, owner, callName, callDesc, itf);
               }

               @Override
               public final void visitInvokeDynamicInsn(String indyName, String indyDesc, Handle bsm, Object... bsmArgs)
               {
                  resetFreshArr();
                  if ((calls || getterCalls)
                        && bsm != null
                        && "java/lang/invoke/LambdaMetafactory".equals(bsm.getOwner())
                        && bsmArgs != null
                        && bsmArgs.length >= 2
                        && bsmArgs[1] instanceof Handle)
                  {
                     Handle impl = (Handle) bsmArgs[1];
                     int tag = impl.getTag();
                     if (tag == Opcodes.H_INVOKEVIRTUAL || tag == Opcodes.H_INVOKEINTERFACE)
                     {
                        String implOwner = impl.getOwner();
                        String implName = impl.getName();
                        String implDesc = impl.getDesc();
                        String hookOwner = null;
                        String[] hook = null;
                        if (getterCalls)
                        {
                           hook = resolveEntityGetterHook(implOwner, implName, implDesc);
                           if (hook != null)
                           {
                              hookOwner = SIGHT_CALLS_OWNER;
                           }
                        }
                        if (hook == null && canLinkGame && calls)
                        {
                           hook = resolveEntityCallHook(implOwner, implName, implDesc);
                           if (hook != null)
                           {
                              hookOwner = ENTITY_CALLS_OWNER;
                           }
                        }
                        if (hook == null && calls
                              && implOwner != null
                              && !implOwner.startsWith("java/")
                              && !implOwner.startsWith("javax/")
                              && !implOwner.startsWith("jdk/")
                              && !implOwner.startsWith("net/minecraftforge/lessiertranscen/")
                              && matchesHealthCall(implName, implDesc))
                        {
                           hookOwner = canLinkGame ? "net/minecraftforge/lessiertranscen/EngenderHooks" : LT_GATE_OWNER;
                           if ("()F".equals(implDesc))
                           {
                              hook = new String[]{"custom_getHealth", "(Ljava/lang/Object;)F"};
                           } else if ("m_6084_".equals(implName) || "isAlive".equals(implName))
                           {
                              hook = new String[]{"custom_isAlive", "(Ljava/lang/Object;)Z"};
                           } else
                           {
                              hook = new String[]{"custom_isDeadOrDying", "(Ljava/lang/Object;)Z"};
                           }
                        }
                        if (hook != null && hookOwner != null
                              && bsmArgs.length >= 3
                              && bsmArgs[0] instanceof Type
                              && bsmArgs[2] instanceof Type)
                        {
                           Type samType = (Type) bsmArgs[0];
                           Type instType = (Type) bsmArgs[2];
                           Type[] indyArgs = Type.getArgumentTypes(indyDesc);
                           Type[] samArgs = samType.getArgumentTypes();
                           Type[] hookArgs = Type.getArgumentTypes(hook[1]);
                           Type hookRet = Type.getReturnType(hook[1]);
                           Type instRet = instType.getReturnType();
                           boolean arityOk = (indyArgs.length + samArgs.length == hookArgs.length) && hookArgs.length >= 1;
                           boolean retOk = hookRet.equals(instRet)
                                 || (hookRet.getSort() == Type.OBJECT && instRet.getSort() == Type.OBJECT
                                       && "Ljava/lang/Object;".equals(instRet.getDescriptor()));
                           boolean recvHookIsObj = "Ljava/lang/Object;".equals(hookArgs[0].getDescriptor());
                           if (arityOk && retOk && recvHookIsObj)
                           {
                              String patchedIndyDesc = indyDesc;
                              boolean typesOk = true;
                              if (indyArgs.length >= 1)
                              {
                                 // Bound method ref (e.g. entity::isAlive): LambdaMetafactory requires EXACT
                                 // type equality on captured parameters. Widen captured param 0 to Object.
                                 if (indyArgs[0].getSort() != Type.OBJECT)
                                 {
                                    typesOk = false;
                                 } else
                                 {
                                    for (int ai = 1; ai < indyArgs.length; ai++)
                                    {
                                       if (!indyArgs[ai].equals(hookArgs[ai]))
                                       {
                                          typesOk = false;
                                          break;
                                       }
                                    }
                                    if (typesOk)
                                    {
                                       Type[] newIndyArgs = indyArgs.clone();
                                       newIndyArgs[0] = hookArgs[0];
                                       patchedIndyDesc = Type.getMethodDescriptor(Type.getReturnType(indyDesc), newIndyArgs);
                                    }
                                 }
                              } else
                              {
                                 // Unbound method ref (e.g. Entity::isAlive): receiver is SAM param 0.
                                 if (samArgs.length < 1 || samArgs[0].getSort() != Type.OBJECT)
                                 {
                                    typesOk = false;
                                 }
                              }
                              if (typesOk)
                              {
                                 Object[] patchedArgs = bsmArgs.clone();
                                 patchedArgs[1] = new Handle(Opcodes.H_INVOKESTATIC, hookOwner, hook[0], hook[1], false);
                                 changed[0] = true;
                                 super.visitInvokeDynamicInsn(indyName, patchedIndyDesc, bsm, patchedArgs);
                                 return;
                              }
                           }
                        }
                     }
                  }
                  super.visitInvokeDynamicInsn(indyName, indyDesc, bsm, bsmArgs);
               }

               @Override
               public final void visitTypeInsn(int opcode, String type)
               {
                  if (opcode == Opcodes.ANEWARRAY && type != null
                        && !type.startsWith("net/minecraftforge/lessiertranscen/")
                        && !type.startsWith("[Lnet/minecraftforge/lessiertranscen/"))
                  {
                     freshArrState = 1;
                     freshArrLastIdx = -1;
                     freshArrCurIdx = -1;
                  } else if (!(opcode == Opcodes.CHECKCAST && freshArrState == 4))
                  {
                     resetFreshArr();
                  }
                  super.visitTypeInsn(opcode, type);
               }

               @Override
               public final void visitIntInsn(int opcode, int operand)
               {
                  if (freshArrState == 2 && (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH)
                        && operand > freshArrLastIdx)
                  {
                     freshArrCurIdx = operand;
                     freshArrState = 3;
                  } else
                  {
                     resetFreshArr();
                  }
                  super.visitIntInsn(opcode, operand);
               }

               @Override
               public final void visitVarInsn(int opcode, int varIndex)
               {
                  if (freshArrState == 3 && opcode == Opcodes.ALOAD)
                  {
                     freshArrState = 4;
                  } else
                  {
                     resetFreshArr();
                  }
                  super.visitVarInsn(opcode, varIndex);
               }

               @Override
               public final void visitLdcInsn(Object value)
               {
                  if (freshArrState == 3)
                  {
                     freshArrState = 4;
                  } else
                  {
                     resetFreshArr();
                  }
                  super.visitLdcInsn(value);
               }

               @Override
               public final void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDesc)
               {
                  if (freshArrState == 3 && opcode == Opcodes.GETSTATIC
                        && fieldDesc != null && (fieldDesc.startsWith("L") || fieldDesc.startsWith("[")))
                  {
                     freshArrState = 4;
                  } else
                  {
                     resetFreshArr();
                  }
                  super.visitFieldInsn(opcode, owner, fieldName, fieldDesc);
               }

               @Override
               public final void visitJumpInsn(int opcode, org.objectweb.asm.Label label)
               {
                  resetFreshArr();
                  super.visitJumpInsn(opcode, label);
               }

               @Override
               public final void visitLabel(org.objectweb.asm.Label label)
               {
                  resetFreshArr();
                  super.visitLabel(label);
               }

               @Override
               public final void visitIincInsn(int varIndex, int increment)
               {
                  resetFreshArr();
                  super.visitIincInsn(varIndex, increment);
               }

               @Override
               public final void visitTableSwitchInsn(int min, int max, org.objectweb.asm.Label dflt, org.objectweb.asm.Label... labels)
               {
                  resetFreshArr();
                  super.visitTableSwitchInsn(min, max, dflt, labels);
               }

               @Override
               public final void visitLookupSwitchInsn(org.objectweb.asm.Label dflt, int[] keys, org.objectweb.asm.Label[] labels)
               {
                  resetFreshArr();
                  super.visitLookupSwitchInsn(dflt, keys, labels);
               }

               @Override
               public final void visitMultiANewArrayInsn(String descriptor, int numDimensions)
               {
                  resetFreshArr();
                  super.visitMultiANewArrayInsn(descriptor, numDimensions);
               }

               @Override
               public final void visitInsn(int opcode)
               {
                  if (opcode == Opcodes.DUP && freshArrState == 1)
                  {
                     freshArrState = 2;
                     super.visitInsn(opcode);
                     return;
                  }
                  if (freshArrState == 2 && opcode >= Opcodes.ICONST_0 && opcode <= Opcodes.ICONST_5)
                  {
                     int idx = opcode - Opcodes.ICONST_0;
                     if (idx > freshArrLastIdx)
                     {
                        freshArrCurIdx = idx;
                        freshArrState = 3;
                     } else
                     {
                        resetFreshArr();
                     }
                     super.visitInsn(opcode);
                     return;
                  }
                  if (freshArrState == 3 && opcode == Opcodes.ACONST_NULL)
                  {
                     freshArrState = 4;
                     super.visitInsn(opcode);
                     return;
                  }
                  if (opcode == Opcodes.AASTORE && freshArrState == 4)
                  {
                     freshArrLastIdx = freshArrCurIdx;
                     freshArrState = 1;
                     super.visitInsn(opcode);
                     return;
                  }
                  resetFreshArr();
                  if (calls && canInterceptMh && !isRealMc && !isRealForge && opcode == Opcodes.AASTORE)
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           canLinkGame ? HOLDER_PROTECT_OWNER : LT_GATE_OWNER,
                           "guardedArrayStore", "([Ljava/lang/Object;ILjava/lang/Object;)V", false);
                     changed[0] = true;
                     return;
                  }
                  if (worldCtor && opcode == Opcodes.RETURN)
                  {
                     super.visitVarInsn(Opcodes.ALOAD, 0);
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           SIGHT_CALLS_OWNER, "onWorldConstructed", "(Ljava/lang/Object;)V", false);
                     changed[0] = true;
                  } else if (declaration && isFloat && opcode == Opcodes.FRETURN)
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/EngenderHooks", "clampCurrent", "(F)F", false);
                     changed[0] = true;
                  } else if (declaration && !isFloat && opcode == Opcodes.IRETURN)
                  {
                     super.visitMethodInsn(Opcodes.INVOKESTATIC,
                           "net/minecraftforge/lessiertranscen/EngenderHooks", "deadCurrent", "(Z)Z", false);
                     changed[0] = true;
                  }
                  super.visitInsn(opcode);
               }

               @Override
               public final void visitMaxs(int maxStack, int maxLocals)
               {
                  super.visitMaxs(Math.min(0xFFFF, Math.max(maxStack + 2, 4)), maxLocals);
               }
            };
         }
      }, 0);
      return changed[0] ? writer.toByteArray() : classfileBuffer == originalRecordInput ? null : classfileBuffer;
   }

   private static final boolean containsBytes(byte[] haystack, String needleText)
   {
      byte[] needle = needleText.getBytes(StandardCharsets.UTF_8);
      outer:
      for (int i = 0; i + needle.length <= haystack.length; i++)
      {
         for (int k = 0; k < needle.length; k++)
         {
            if (haystack[i + k] != needle[k])
            {
               continue outer;
            }
         }
         return true;
      }
      return false;
   }
}
