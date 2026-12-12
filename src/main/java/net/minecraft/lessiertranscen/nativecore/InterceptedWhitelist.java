package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.TranscenHiddenEntities;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.locating.IModFile;

import java.io.InputStream;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Physical-path and Module/CodeSource ownership whitelist.
 * Determines whether a class belongs to our own mod, real Minecraft, real Forge,
 * JDK/runtime libraries, or a foreign mod strictly by physical JAR/path/Module origin —
 * NEVER by package-name prefixes (so foreign mods masquerading under {@code net.minecraft.*}
 * or {@code net.minecraftforge.*} cannot bypass AllReturn / ConstMethodPatcher / erasure).
 */
public final class InterceptedWhitelist
{
    private static final boolean WIN32 = System.getProperty("os.name", "").startsWith("Windows");
    private static final String JAVA_HOME_ROOT;
    private static final String JAVA_HOME_PARENT_ROOT;

    private static final Module OWN_MODULE = InterceptedWhitelist.class.getModule();
    private static final Module MINECRAFT_MODULE = net.minecraft.world.entity.Entity.class.getModule();
    private static final Module FORGE_MODULE = MinecraftForge.class.getModule();
    private static final Module FMLCORE_MODULE = ModList.class.getModule();
    private static final Module EVENTBUS_MODULE;

    private static final Set<String> OWN_ROOTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> MINECRAFT_ROOTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> FORGE_ROOTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> FOREIGN_ROOTS = ConcurrentHashMap.newKeySet();
    private static final Set<ClassLoader> NON_GAME_LAYER_LOADERS = Collections.newSetFromMap(new IdentityHashMap<ClassLoader, Boolean>());

    /** Classloading/transformation pipeline interfaces that must never be gated by AllReturn (prevents classload recursion). */
    private static final Set<String> TRANSFORM_PIPELINE_INTERFACES = Set.of(
            "cpw/mods/modlauncher/serviceapi/ILaunchPluginService",
            "cpw/mods/modlauncher/api/ITransformationService",
            "cpw/mods/modlauncher/api/ITransformer",
            "cpw/mods/modlauncher/api/ILaunchHandlerService",
            "net/minecraftforge/forgespi/coremod/ICoreModProvider",
            "net/minecraftforge/forgespi/locating/IModLocator",
            "net/minecraftforge/forgespi/locating/IDependencyLocator",
            "net/minecraftforge/forgespi/earlywindow/GraphicsBootstrapper",
            "org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin",
            "org/spongepowered/asm/mixin/transformer/IMixinTransformer",
            "java/lang/instrument/ClassFileTransformer"
    );

    private static volatile IModFile minecraftModFile;
    private static volatile Set<String> ownClasses = Set.of();
    private static volatile Set<String> minecraftClasses = Set.of();
    private static volatile Set<String> forgeClasses = Set.of();
    private static volatile Set<String> foreignClasses = Set.of();
    private static volatile boolean modListIndexed;

    private static final ClassValue<Integer> CLASS_KIND_CACHE = new ClassValue<Integer>()
    {
        @Override
        protected Integer computeValue(Class<?> type)
        {
            return Integer.valueOf(classifyClass(type));
        }
    };

    private static final int kindOf(Class<?> type)
    {
        if (type == null || type.isPrimitive() || type.isArray()) return KIND_JDK_OR_LIB;
        return modListIndexed ? CLASS_KIND_CACHE.get(type).intValue() : classifyClass(type);
    }

    private static final int KIND_UNKNOWN = 0;
    private static final int KIND_OWN = 1;
    private static final int KIND_MINECRAFT = 2;
    private static final int KIND_FORGE = 3;
    private static final int KIND_JDK_OR_LIB = 4;
    private static final int KIND_FOREIGN = 5;

    static
    {
        String jh = System.getProperty("java.home", "");
        JAVA_HOME_ROOT = normalizeRawPath(jh);
        JAVA_HOME_PARENT_ROOT = JAVA_HOME_ROOT.endsWith("/jre")
                ? JAVA_HOME_ROOT.substring(0, JAVA_HOME_ROOT.length() - 4)
                : JAVA_HOME_ROOT;

        Module ebMod = null;
        try
        {
            ebMod = net.minecraftforge.eventbus.api.IEventBus.class.getModule();
        } catch (Throwable ignored)
        {
        }
        EVENTBUS_MODULE = ebMod;

        addClassRoot(OWN_ROOTS, InterceptedWhitelist.class);
        try
        {
            addClassRoot(OWN_ROOTS, Class.forName("net.minecraft.lessiertranscen.boot.TranscenEarlyWindowProvider_aafj", false, InterceptedWhitelist.class.getClassLoader()));
        } catch (Throwable ignored)
        {
        }
        addClassRoot(MINECRAFT_ROOTS, net.minecraft.world.entity.Entity.class);
        addClassRoot(MINECRAFT_ROOTS, net.minecraft.world.level.Level.class);
        addClassRoot(MINECRAFT_ROOTS, net.minecraft.server.MinecraftServer.class);
        try
        {
            addClassRoot(MINECRAFT_ROOTS, Class.forName("net.minecraft.client.Minecraft", false, net.minecraft.world.entity.Entity.class.getClassLoader()));
        } catch (Throwable ignored)
        {
        }
        addClassRoot(FORGE_ROOTS, ModList.class);
        addClassRoot(FORGE_ROOTS, MinecraftForge.class);
        try
        {
            addClassRoot(FORGE_ROOTS, net.minecraftforge.eventbus.api.IEventBus.class);
        } catch (Throwable ignored)
        {
        }
        collectAncestorLayerLoaders();
    }

    private static final void collectAncestorLayerLoaders()
    {
        try
        {
            ModuleLayer ownLayer = OWN_MODULE != null ? OWN_MODULE.getLayer() : null;
            if (ownLayer == null) return;
            ClassLoader ownLoader = InterceptedWhitelist.class.getClassLoader();
            Deque<ModuleLayer> queue = new ArrayDeque<ModuleLayer>(ownLayer.parents());
            Set<ModuleLayer> visited = Collections.newSetFromMap(new IdentityHashMap<ModuleLayer, Boolean>());
            while (!queue.isEmpty())
            {
                ModuleLayer layer = queue.poll();
                if (layer == null || layer == ownLayer || !visited.add(layer)) continue;
                for (Module m : layer.modules())
                {
                    ClassLoader cl = m.getClassLoader();
                    if (cl != null && cl != ownLoader)
                    {
                        NON_GAME_LAYER_LOADERS.add(cl);
                    }
                }
                for (ModuleLayer parent : layer.parents())
                {
                    if (parent != null && !visited.contains(parent))
                    {
                        queue.add(parent);
                    }
                }
            }
        } catch (Throwable ignored)
        {
        }
    }

    /** True for Bootstrap, Platform, App, or Forge SERVICE/PLUGIN/MC-BOOTSTRAP ancestor layer loaders. */
    public static final boolean isNonGameLayerLoader(ClassLoader loader)
    {
        if (loader == null) return true;
        if (loader == ClassLoader.getPlatformClassLoader() || loader == ClassLoader.getSystemClassLoader())
        {
            return true;
        }
        return NON_GAME_LAYER_LOADERS.contains(loader);
    }

    /** True if the internal class/interface name is a JVM/ModLauncher/Mixin class-transformation pipeline type. */
    public static final boolean isTransformPipelineType(String internalName)
    {
        return internalName != null && TRANSFORM_PIPELINE_INTERFACES.contains(internalName);
    }

    /** True if the given loaded class implements a JVM/ModLauncher/Mixin class-transformation pipeline interface. */
    public static final boolean isTransformPipelineClass(Class<?> type)
    {
        if (type == null || type.isPrimitive() || type.isArray()) return false;
        for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            String curInternal = cur.getName().replace('.', '/');
            if (TRANSFORM_PIPELINE_INTERFACES.contains(curInternal)) return true;
            for (Class<?> iface : cur.getInterfaces())
            {
                if (implementsTransformPipelineInterface(iface)) return true;
            }
        }
        return false;
    }

    private static final boolean implementsTransformPipelineInterface(Class<?> iface)
    {
        if (iface == null) return false;
        if (TRANSFORM_PIPELINE_INTERFACES.contains(iface.getName().replace('.', '/'))) return true;
        for (Class<?> superIface : iface.getInterfaces())
        {
            if (implementsTransformPipelineInterface(superIface)) return true;
        }
        return false;
    }

    private static final boolean isForgeInfrastructureLoader(ClassLoader loader)
    {
        if (loader == null) return false;
        Module loaderMod = loader.getClass().getModule();
        if (loaderMod != null && loaderMod.isNamed())
        {
            if (loaderMod == FORGE_MODULE || loaderMod == FMLCORE_MODULE || (EVENTBUS_MODULE != null && loaderMod == EVENTBUS_MODULE))
            {
                return true;
            }
        }
        String loaderName = loader.getClass().getName();
        return loaderName.startsWith("net.minecraftforge.eventbus.ASMEventHandler$");
    }

    private InterceptedWhitelist()
    {}

    private static final void addClassRoot(Set<String> target, Class<?> cls)
    {
        String loc = physicalLocationOf(cls);
        if (loc != null && !loc.isEmpty())
        {
            target.add(loc);
        }
    }

    public static final String normalizePath(Path path)
    {
        if (path == null) return "";
        try
        {
            return normalizeRawPath(path.toAbsolutePath().normalize().toString());
        } catch (Throwable ignored)
        {
            return normalizeRawPath(path.toString());
        }
    }

    public static final String normalizeLocation(URL url)
    {
        if (url == null) return null;
        return normalizeRawPath(url.toString());
    }

    public static final String normalizeRawPath(String raw)
    {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (s.startsWith("jrt:") || s.startsWith("JRT:"))
        {
            return "jrt:";
        }
        boolean changed = true;
        while (changed)
        {
            changed = false;
            if (s.startsWith("jar:"))
            {
                s = s.substring(4);
                changed = true;
            } else if (s.startsWith("union:"))
            {
                s = s.substring(6);
                changed = true;
            } else if (s.startsWith("file:"))
            {
                s = s.substring(5);
                changed = true;
            }
        }
        int bang = s.indexOf("!/");
        if (bang >= 0)
        {
            s = s.substring(0, bang);
        } else if (s.endsWith("!"))
        {
            s = s.substring(0, s.length() - 1);
        }
        // Strip Forge SecureJar union id suffix (%23163 or #163)
        int pctHash = s.lastIndexOf("%23");
        if (pctHash > 0 && isAllDigits(s, pctHash + 3))
        {
            s = s.substring(0, pctHash);
        } else
        {
            int hash = s.lastIndexOf('#');
            if (hash > 0 && isAllDigits(s, hash + 1))
            {
                s = s.substring(0, hash);
            }
        }
        try
        {
            s = URLDecoder.decode(s, StandardCharsets.UTF_8.name());
        } catch (Throwable ignored)
        {
        }
        s = s.replace('\\', '/');
        while (s.length() > 1 && s.endsWith("/"))
        {
            s = s.substring(0, s.length() - 1);
        }
        if (WIN32)
        {
            while (s.length() >= 3 && s.charAt(0) == '/' && s.charAt(2) == ':')
            {
                s = s.substring(1);
            }
            s = s.toLowerCase(Locale.ENGLISH);
        }
        return s;
    }

    private static final boolean isAllDigits(String s, int from)
    {
        if (from >= s.length()) return false;
        for (int i = from; i < s.length(); i++)
        {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static final String physicalLocationOf(Class<?> cls)
    {
        if (cls == null) return null;
        try
        {
            ProtectionDomain pd = cls.getProtectionDomain();
            if (pd == null) return null;
            CodeSource cs = pd.getCodeSource();
            if (cs == null) return null;
            URL url = cs.getLocation();
            if (url == null) return null;
            String norm = normalizeLocation(url);
            return (norm == null || norm.isEmpty()) ? null : norm;
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    /**
     * Reads clean, un-Mixined Minecraft/Forge-patched bytecode directly from the physical
     * {@code minecraft} SecureJar mod file (never from runtime-transformed memory).
     */
    public static final byte[] readCleanMinecraftBytes(String internalName)
    {
        if (internalName == null || internalName.isEmpty()) return null;
        String resource = internalName + ".class";
        IModFile mcFile = minecraftModFile;
        if (mcFile != null)
        {
            try
            {
                Path p = mcFile.findResource(resource);
                if (p != null && Files.isRegularFile(p))
                {
                    return Files.readAllBytes(p);
                }
            } catch (Throwable ignored)
            {
            }
        }
        ClassLoader mcLoader = net.minecraft.world.entity.Entity.class.getClassLoader();
        if (mcLoader != null)
        {
            try
            {
                URL url = mcLoader.getResource(resource);
                if (url != null && matchesRoot(normalizeLocation(url), MINECRAFT_ROOTS))
                {
                    try (InputStream in = url.openStream())
                    {
                        if (in != null) return in.readAllBytes();
                    }
                }
            } catch (Throwable ignored)
            {
            }
        }
        return null;
    }

    private static final boolean matchesRoot(String loc, Set<String> roots)
    {
        if (loc == null || loc.isEmpty()) return false;
        if (roots.contains(loc)) return true;
        for (String root : roots)
        {
            if (root == null || root.isEmpty()) continue;
            if (!root.endsWith(".jar") && loc.startsWith(root + "/"))
            {
                return true;
            }
        }
        return false;
    }

    private static final boolean isUnderJavaHome(String loc)
    {
        if (loc == null || loc.isEmpty()) return false;
        if (loc.equals("jrt:") || loc.startsWith("jrt:")) return true;
        if (!JAVA_HOME_ROOT.isEmpty() && (loc.equals(JAVA_HOME_ROOT) || loc.startsWith(JAVA_HOME_ROOT + "/"))) return true;
        if (!JAVA_HOME_PARENT_ROOT.isEmpty() && (loc.equals(JAVA_HOME_PARENT_ROOT) || loc.startsWith(JAVA_HOME_PARENT_ROOT + "/"))) return true;
        return false;
    }

    private static final boolean isModDirectoryPath(String loc)
    {
        if (loc == null || loc.isEmpty()) return false;
        return loc.contains("/mods/") || loc.contains("/coremods/");
    }

    private static final boolean isLibraryDirectoryPath(String loc)
    {
        if (loc == null || loc.isEmpty()) return false;
        return loc.contains("/libraries/") || loc.contains("/.gradle/caches/");
    }

    /** Indexes physical JAR/dir roots and exact class sets from Forge ModList. */
    public static final Set<String> indexModList()
    {
        Set<String> ownSet = new HashSet<>();
        Set<String> mcSet = new HashSet<>();
        Set<String> forgeSet = new HashSet<>();
        Set<String> foreignSet = new HashSet<>();
        ModList modList = ModList.get();
        if (modList != null)
        {
            for (net.minecraftforge.forgespi.language.IModFileInfo file : modList.getModFiles())
            {
                int bucket = KIND_FOREIGN;
                List<String> modDescriptions = new ArrayList<>();
                for (net.minecraftforge.forgespi.language.IModInfo mod : file.getMods())
                {
                    String modId = mod.getModId();
                    if (modId.equals(TranscenMod.MODID))
                    {
                        bucket = KIND_OWN;
                        break;
                    }
                    if (modId.equals("minecraft"))
                    {
                        bucket = KIND_MINECRAFT;
                        minecraftModFile = file.getFile();
                        break;
                    }
                    if (modId.equals("forge"))
                    {
                        bucket = KIND_FORGE;
                        break;
                    }
                    modDescriptions.add(modId + "@" + mod.getVersion());
                }
                String fileRoot = normalizePath(file.getFile().getFilePath());
                if (!fileRoot.isEmpty())
                {
                    if (bucket == KIND_OWN) OWN_ROOTS.add(fileRoot);
                    else if (bucket == KIND_MINECRAFT) MINECRAFT_ROOTS.add(fileRoot);
                    else if (bucket == KIND_FORGE) FORGE_ROOTS.add(fileRoot);
                    else FOREIGN_ROOTS.add(fileRoot);
                }
                Path root = file.getFile().findResource("");
                if (bucket == KIND_FOREIGN)
                {
                    AvatarDefense1.transcenEvent("INDEX_MOD", "file=" + file.getFile().getFileName() + " mods=" + modDescriptions + " root=" + root);
                }
                Set<String> targetSet = bucket == KIND_OWN ? ownSet
                        : bucket == KIND_MINECRAFT ? mcSet
                        : bucket == KIND_FORGE ? forgeSet
                        : foreignSet;
                try (java.util.stream.Stream<Path> paths = Files.walk(root))
                {
                    for (Iterator<Path> iterator = paths.iterator(); iterator.hasNext(); )
                    {
                        Path path = iterator.next();
                        if (path.getFileName() != null && path.getFileName().toString().endsWith(".class"))
                        {
                            String name = root.relativize(path).toString().replace('\\', '/');
                            targetSet.add(name.substring(0, name.length() - 6));
                        }
                    }
                } catch (java.io.IOException failure)
                {
                    if (bucket == KIND_FOREIGN)
                    {
                        throw new IllegalStateException("Cannot index mod class ownership: " + file.getFile().getFileName(), failure);
                    }
                }
            }
        }
        ownClasses = Set.copyOf(ownSet);
        minecraftClasses = Set.copyOf(mcSet);
        forgeClasses = Set.copyOf(forgeSet);
        foreignClasses = Set.copyOf(foreignSet);
        modListIndexed = true;
        return foreignClasses;
    }

    private static final int classifyClass(Class<?> type)
    {
        if (type == null || type.isPrimitive() || type.isArray())
        {
            return KIND_JDK_OR_LIB;
        }
        if (TranscenHiddenEntities.isOwnHiddenClass(type))
        {
            return KIND_OWN;
        }
        ClassLoader loader = type.getClassLoader();
        if (loader == null)
        {
            return KIND_JDK_OR_LIB;
        }
        if (isForgeInfrastructureLoader(loader))
        {
            return KIND_FORGE;
        }
        Module mod = type.getModule();
        if (mod != null && mod.isNamed())
        {
            if (mod == OWN_MODULE) return KIND_OWN;
            if (mod == MINECRAFT_MODULE) return KIND_MINECRAFT;
            if (mod == FORGE_MODULE || mod == FMLCORE_MODULE || (EVENTBUS_MODULE != null && mod == EVENTBUS_MODULE)) return KIND_FORGE;
            if (mod.getLayer() == ModuleLayer.boot()) return KIND_JDK_OR_LIB;
            if (OWN_MODULE != null && OWN_MODULE.isNamed() && mod.getLayer() != OWN_MODULE.getLayer())
            {
                return KIND_JDK_OR_LIB;
            }
        }
        if (NON_GAME_LAYER_LOADERS.contains(loader))
        {
            return KIND_JDK_OR_LIB;
        }
        if (isTransformPipelineClass(type))
        {
            return KIND_JDK_OR_LIB;
        }
        String loc = physicalLocationOf(type);
        if (loc != null)
        {
            if (matchesRoot(loc, OWN_ROOTS)) return KIND_OWN;
            if (matchesRoot(loc, MINECRAFT_ROOTS)) return KIND_MINECRAFT;
            if (matchesRoot(loc, FORGE_ROOTS)) return KIND_FORGE;
            if (isUnderJavaHome(loc)) return KIND_JDK_OR_LIB;
            if (matchesRoot(loc, FOREIGN_ROOTS)) return KIND_FOREIGN;
            if (isModDirectoryPath(loc)) return KIND_FOREIGN;
            if (isLibraryDirectoryPath(loc)) return KIND_JDK_OR_LIB;
        }
        String internal = type.getName().replace('.', '/');
        if (ownClasses.contains(internal)) return KIND_OWN;
        if (minecraftClasses.contains(internal)) return KIND_MINECRAFT;
        if (forgeClasses.contains(internal)) return KIND_FORGE;
        if (foreignClasses.contains(internal)) return KIND_FOREIGN;

        if (loader == ClassLoader.getPlatformClassLoader() || loader == ClassLoader.getSystemClassLoader())
        {
            return KIND_JDK_OR_LIB;
        }
        if (mod != null && mod.isNamed() && OWN_MODULE != null && mod.getLayer() != OWN_MODULE.getLayer())
        {
            return KIND_JDK_OR_LIB;
        }
        return KIND_FOREIGN;
    }

    public static final boolean isOwn(Class<?> type)
    {
        return type != null && kindOf(type) == KIND_OWN;
    }

    public static final boolean isMinecraft(Class<?> type)
    {
        return type != null && kindOf(type) == KIND_MINECRAFT;
    }

    public static final boolean isForge(Class<?> type)
    {
        return type != null && kindOf(type) == KIND_FORGE;
    }

    public static final boolean isJdkOrLibrary(Class<?> type)
    {
        return type == null || kindOf(type) == KIND_JDK_OR_LIB;
    }

    /** True for our own mod, real Minecraft, real Forge, and JDK/runtime libraries (physical-path verified). */
    public static final boolean isTrustedOrOwn(Class<?> type)
    {
        if (type == null || type.isPrimitive() || type.isArray()) return true;
        int kind = kindOf(type);
        return kind == KIND_OWN || kind == KIND_MINECRAFT || kind == KIND_FORGE || kind == KIND_JDK_OR_LIB;
    }

    /** True if and only if this class physically comes from a foreign mod (regardless of package name). */
    public static final boolean isForeign(Class<?> type)
    {
        return type != null && !type.isPrimitive() && !type.isArray()
                && kindOf(type) == KIND_FOREIGN;
    }

    /** Physical resource check before a Class object exists (during CFLH/ASM). */
    public static final boolean isOwnResource(ClassLoader loader, String internalName)
    {
        if (internalName == null) return false;
        if (ownClasses.contains(internalName)) return true;
        if (loader != null)
        {
            try
            {
                URL url = loader.getResource(internalName + ".class");
                if (url != null && matchesRoot(normalizeLocation(url), OWN_ROOTS))
                {
                    return true;
                }
            } catch (Throwable ignored)
            {
            }
        }
        return false;
    }

    /** Physical resource check before a Class object exists (during CFLH/ASM). */
    public static final boolean isTrustedResource(ClassLoader loader, String internalName)
    {
        if (internalName == null) return true;
        if (ownClasses.contains(internalName) || minecraftClasses.contains(internalName) || forgeClasses.contains(internalName))
        {
            return true;
        }
        if (loader == null || isForgeInfrastructureLoader(loader)) return true;
        try
        {
            URL url = loader.getResource(internalName + ".class");
            if (url != null)
            {
                String loc = normalizeLocation(url);
                if (matchesRoot(loc, OWN_ROOTS) || matchesRoot(loc, MINECRAFT_ROOTS) || matchesRoot(loc, FORGE_ROOTS) || isUnderJavaHome(loc))
                {
                    return true;
                }
                if (matchesRoot(loc, FOREIGN_ROOTS) || isModDirectoryPath(loc))
                {
                    return false;
                }
                if (isLibraryDirectoryPath(loc))
                {
                    return true;
                }
            }
        } catch (Throwable ignored)
        {
        }
        return false;
    }

    /** Physical resource check for foreign mod class during CFLH/ASM (zero package-prefix bypass). */
    public static final boolean isForeignResource(ClassLoader loader, String internalName)
    {
        if (internalName == null) return false;
        if (isNonGameLayerLoader(loader) || isForgeInfrastructureLoader(loader)) return false;
        if (ownClasses.contains(internalName) || minecraftClasses.contains(internalName) || forgeClasses.contains(internalName))
        {
            return false;
        }
        if (loader != null)
        {
            try
            {
                URL url = loader.getResource(internalName + ".class");
                if (url != null)
                {
                    String loc = normalizeLocation(url);
                    if (matchesRoot(loc, OWN_ROOTS) || matchesRoot(loc, MINECRAFT_ROOTS) || matchesRoot(loc, FORGE_ROOTS) || isUnderJavaHome(loc))
                    {
                        return false;
                    }
                    if (matchesRoot(loc, FOREIGN_ROOTS) || isModDirectoryPath(loc))
                    {
                        return true;
                    }
                    if (isLibraryDirectoryPath(loc))
                    {
                        return false;
                    }
                }
            } catch (Throwable ignored)
            {
            }
        }
        return foreignClasses.contains(internalName);
    }

    /** Exact ModList physical-JAR membership check when only an internal name is available. */
    public static final boolean isForeignByIndex(String internalName)
    {
        if (internalName == null) return false;
        if (ownClasses.contains(internalName) || minecraftClasses.contains(internalName) || forgeClasses.contains(internalName))
        {
            return false;
        }
        return foreignClasses.contains(internalName);
    }

    /** For testing or dynamic registration of additional known physical roots. */
    public static final void registerForeignRoot(String normalizedPath)
    {
        String norm = normalizeRawPath(normalizedPath);
        if (!norm.isEmpty())
        {
            FOREIGN_ROOTS.add(norm);
        }
    }
}
