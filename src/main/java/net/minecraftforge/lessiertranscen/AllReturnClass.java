package net.minecraftforge.lessiertranscen;

import java.nio.file.*;
import java.net.URL;
import java.util.*;
import net.minecraftforge.fml.ModList;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reversible primitive/void early returns, installed only by our existing CFLH. */
public final class AllReturnClass
{
    public static volatile boolean transcenActive;
    public static volatile boolean transcenAnnihilateAllMode;
    public static volatile boolean transcenServer,transcenManualServer;
    private static volatile boolean transcenClient,transcenAutomaticServer,transcenAutomaticClient,transcenManualClient;
    private static final StackWalker TRANSCEN_STACK=StackWalker.getInstance();
    private static final Set<String> TRANSCEN_LIFECYCLE=Set.of(
        "getHealth","m_21223_","getMaxHealth","m_21233_","isAlive","m_6084_","isDeadOrDying","m_21224_",
        "hurt","m_6469_","setHealth","m_21153_","heal","m_5634_","die","m_6667_",
        "remove","m_142687_","setRemoved","m_142467_","isRemoved","m_213877_","discard","m_146870_",
        "removeAfterChangingDimensions","m_6089_","despawn","tick","m_8119_","baseTick","m_6153_","tickServer","m_5705_",
        "defineSynchedData","m_8097_","renderLevel","m_109599_");
    private static final String TRANSCEN_OWNER="net/minecraftforge/lessiertranscen/AllReturnClass";
    private static final String BOOT_GATE_OWNER="jdk/internal/misc/LtGate";
    private static final String BOOT_GATE_METHOD="allReturnBlocked";
    private static final boolean BOOT_GATE_READY;
    private static final Object BOOT_GATE_ACTIVE_BASE;
    private static final long BOOT_GATE_ACTIVE_OFFSET;

    static
    {
        boolean ready=false;
        Object activeBase=null;
        long activeOffset=-1L;
        try
        {
            net.minecraftforge.lessiertranscen.boot_Boot2.exportBootGatePackageToAll();
            Class<?> gateClass=Class.forName("jdk.internal.misc.LtGate",false,null);
            jdk.internal.misc.Unsafe u=net.minecraftforge.lessiertranscen.boot_AliceHotSpot.UNSAFE;
            java.lang.reflect.Field activeField=null;
            java.lang.reflect.Field gateField=null;
            for(java.lang.reflect.Field f:net.minecraftforge.lessiertranscen.boot_AliceHotSpot.getDeclaredFieldsBypass(gateClass))
            {
                if("allReturnActive".equals(f.getName()))activeField=f;
                else if("allReturnGate".equals(f.getName()))gateField=f;
            }
            if(activeField!=null&&gateField!=null)
            {
                activeBase=u.staticFieldBase(activeField);
                activeOffset=u.staticFieldOffset(activeField);
                u.putReferenceVolatile(
                        u.staticFieldBase(gateField),
                        u.staticFieldOffset(gateField),
                        new java.util.function.BooleanSupplier()
                        {
                            @Override
                            public final boolean getAsBoolean()
                            {
                                return AllReturnClass.transcenBlocked();
                            }
                        });
                if(transcenActive)
                {
                    u.putBooleanVolatile(activeBase,activeOffset,true);
                }
                ready=true;
            }
        }catch(Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:79", ignored); 
        }
        BOOT_GATE_READY=ready;
        BOOT_GATE_ACTIVE_BASE=activeBase;
        BOOT_GATE_ACTIVE_OFFSET=activeOffset;
    }

    private static final void syncBootGate(boolean active)
    {
        if(active&&BOOT_GATE_ACTIVE_BASE!=null&&BOOT_GATE_ACTIVE_OFFSET>=0L)
        {
            net.minecraftforge.lessiertranscen.boot_AliceHotSpot.UNSAFE.putBooleanVolatile(
                    BOOT_GATE_ACTIVE_BASE,BOOT_GATE_ACTIVE_OFFSET,true);
        }
    }

    private AllReturnClass()
    {}
    /** Explicitly authorized GeckoLib compatibility: animation/model library, not mod entities. */
    static final boolean transcenVisualLibrary(String name)
    {
        return name!=null&&(name.startsWith("software/bernie/geckolib/")||name.startsWith("software.bernie.geckolib."));
    }
    /** Startup/service-layer transformers cannot link game-layer handlers. */
    static final boolean transcenGameLoader(ClassLoader loader)
    {
        for(ClassLoader current=loader;current!=null;current=current.getParent())if(current==AllReturnClass.class.getClassLoader())return true;
        return false;
    }
    private static final boolean transcenStartupApi(Class<?> type)
    {
        if(type.getClassLoader()==null)return false;
        if(InterceptedWhitelist.isMinecraft(type)||InterceptedWhitelist.isForge(type)||InterceptedWhitelist.isOwn(type))return false;
        Module module=type.getModule();if(!module.isNamed()&&transcenGameLoader(type.getClassLoader()))return false;
        if(module.isNamed()&&module.getLayer()==ModuleLayer.boot())return false;
        return module.getLayer()!=AllReturnClass.class.getModule().getLayer();
    }
    private static final boolean transcenRuntimeType(Class<?> type)
    {
        if(!transcenGameLoader(type.getClassLoader())||transcenStartupApi(type))return false;
        for(Class<?> parent=type.getSuperclass();parent!=null;parent=parent.getSuperclass())if(transcenStartupApi(parent))return false;
        for(Class<?> api:type.getInterfaces())if(transcenStartupApi(api))return false;
        return true;
    }
    private static final Object TRANSCEN_SWITCH=new Object();
    private static final void allowAllChannelVersions() {
        try {
            jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
            java.lang.reflect.Field instField = null;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraftforge.network.NetworkRegistry.class)) {
                if ("instances".equals(f.getName())) {
                    instField = f;
                    break;
                }
            }
            if (instField == null) {
                return;
            }
            Object rawMap = u.getReference(u.staticFieldBase(instField), u.staticFieldOffset(instField));
            if (!(rawMap instanceof Map<?, ?>)) {
                return;
            }
            Class<?> niClass = Class.forName("net.minecraftforge.network.NetworkInstance", false,
                    net.minecraftforge.network.NetworkRegistry.class.getClassLoader());
            long clientOff = -1L;
            long serverOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(niClass)) {
                if ("clientAcceptedVersions".equals(f.getName())) {
                    clientOff = u.objectFieldOffset(f);
                } else if ("serverAcceptedVersions".equals(f.getName())) {
                    serverOff = u.objectFieldOffset(f);
                }
            }
            if (clientOff < 0L && serverOff < 0L) {
                return;
            }
            java.lang.invoke.MethodHandle alwaysTrue = java.lang.invoke.MethodHandles.dropArguments(
                    java.lang.invoke.MethodHandles.constant(boolean.class, true), 0, Object.class);
            Object truePred = java.lang.invoke.MethodHandleProxies.asInterfaceInstance(
                    java.util.function.Predicate.class, alwaysTrue);
            for (Object ni : ((Map<?, ?>) rawMap).values()) {
                if (ni != null && niClass.isInstance(ni)) {
                    if (clientOff >= 0L) {
                        u.putReference(ni, clientOff, truePred);
                    }
                    if (serverOff >= 0L) {
                        u.putReference(ni, serverOff, truePred);
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:170", ignored); 
        }
    }
    private static final void activateAllReturnGate() {
        boot_KlassptrAvatarClass.restoreAllCoreSingletons();
        allowAllChannelVersions();
        transcenActive = true;
        syncBootGate(true);
        try {
            TranscenNative.setAllReturnActive(true);
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:187", ignored); 
        }
        SWEPT_CLASSES.clear();
        lastLoadedClassCount = -1;
        initialDisarmDone = false;
    }
    private static final void transcenRefreshSwitch() {
        transcenServer = transcenServer || transcenAutomaticServer || transcenManualServer;
        transcenClient = transcenClient || transcenAutomaticClient || transcenManualClient;
        if (transcenActive || RESTORE_LAUNCHED.get() || (!transcenServer && !transcenClient)) {
            return;
        }
        // allReturn is permanent once activated: restore core vanilla classes first on worker thread
        // (zero hitch on caller thread, eliminates the window where vanilla calls blocked foreign hooks),
        // then immediately open the allReturn gate and finish sweeping remaining vanilla & foreign classes.
        triggerAsyncRestoreAndSweep();
    }
    private static final boolean isDiamondSwordStack(net.minecraft.world.item.ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(net.minecraft.world.item.Items.DIAMOND_SWORD);
    }

    static final boolean hasDiamondSwordInInventory(net.minecraft.world.entity.player.Player player) {
        if (player == null) {
            return false;
        }
        try {
            net.minecraft.world.entity.player.Inventory inv = player.getInventory();
            if (inv != null) {
                for (int i = 0, n = inv.items.size(); i < n; i++) {
                    if (isDiamondSwordStack(inv.items.get(i))) return true;
                }
                for (int i = 0, n = inv.offhand.size(); i < n; i++) {
                    if (isDiamondSwordStack(inv.offhand.get(i))) return true;
                }
                for (int i = 0, n = inv.armor.size(); i < n; i++) {
                    if (isDiamondSwordStack(inv.armor.get(i))) return true;
                }
            }
            net.minecraft.world.inventory.AbstractContainerMenu menu = player.containerMenu;
            if (menu != null && isDiamondSwordStack(menu.getCarried())) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static final void evaluateDiamondSwordDecision() {
        boolean hasDiamondSword = false;
        try {
            net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null && server.getPlayerList() != null) {
                for (net.minecraft.server.level.ServerPlayer sp : List.copyOf(server.getPlayerList().getPlayers())) {
                    if (hasDiamondSwordInInventory(sp)) {
                        hasDiamondSword = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!hasDiamondSword && net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            try {
                if (ClientDefenseAvatar.localPlayerHasDiamondSword()) {
                    hasDiamondSword = true;
                }
            } catch (Throwable ignored) {
            }
        }
        transcenAnnihilateAllMode = !hasDiamondSword;
        AvatarDefense1.transcenEvent("ALLRETURN_DIAMOND_CHECK",
                "hasDiamondSword=" + hasDiamondSword + " annihilateAllMode=" + transcenAnnihilateAllMode);
    }

    private static final java.util.concurrent.atomic.AtomicBoolean RESTORE_LAUNCHED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final void triggerAsyncRestoreAndSweep() {
        if (!RESTORE_LAUNCHED.compareAndSet(false, true)) {
            return;
        }
        evaluateDiamondSwordDecision();
        net.minecraftforge.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("lt-allreturn-restore", new Runnable() {
            @Override
            public final void run() {
                try {
                    restoreWhitelistedModulePlumbing(null);
                    VanillaClassRestorer.restoreCoreBeforeAllReturn();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:203", ignored); 
                } finally {
                    activateAllReturnGate();
                }
                try {
                    VanillaClassRestorer.restoreBeforeAllReturn();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:205", ignored); 
                }
                try {
                    transcenNeuterHiddenForeignClasses();
                    if (lastLoadedClassCount >= 0 && SWEPT_CLASSES.size() > 0) {
                        transcenDisarmForeignLoopThreads();
                        initialDisarmDone = true;
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:213", ignored); 
                }
                if (transcenAnnihilateAllMode) {
                    try {
                        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                        if (server != null) {
                            server.execute(new Runnable() {
                                @Override
                                public final void run() {
                                    try {
                                        ItemEndOfSrpLiteClass.triggerAllReturnAnnihilation(server);
                                    } catch (Throwable ignored) {
                                    }
                                    try {
                                        NetworkPackets.transcenForceDeathScreen();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            });
                        }
                    } catch (Throwable ignored) {
                    }
                    if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                        try {
                            ClientDefenseAvatar.forceOpenDeathScreenDirect();
                        } catch (Throwable ignored) {
                        }
                    }
                }
                // Fast re-stamp window catches HotSpot Method::clear_code() resets when not_entrant nmethods sweep.
                for (int i = 0; i < 15; i++) {
                    try {
                        Thread.sleep(50L);
                        ConstMethodPatcher.restampAllReturnEntries();
                        AntiByteCodeModifying.verifyAndHeal();
                    } catch (InterruptedException interrupted) {
                        Thread.interrupted();
                    } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:222", ignored); 
                    }
                }
                transcenEnsureHiddenSweeper();
            }
        }, Thread.NORM_PRIORITY + 1);
    }
    private static final java.util.concurrent.atomic.AtomicBoolean HIDDEN_SWEEPER_STARTED=new java.util.concurrent.atomic.AtomicBoolean();
    private static volatile boolean initialDisarmDone;
    private static final Set<Class<?>> SWEPT_CLASSES=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static volatile int lastLoadedClassCount;
    private static final ThreadLocal<Boolean> IS_NETTY_THREAD=ThreadLocal.withInitial(new java.util.function.Supplier<Boolean>()
    {
        @Override
        public final Boolean get()
        {
            String threadName=Thread.currentThread().getName();
            return threadName!=null&&threadName.startsWith("Netty");
        }
    });
    private static final void transcenEnsureHiddenSweeper()
    {
        if(!HIDDEN_SWEEPER_STARTED.compareAndSet(false,true))return;
        net.minecraftforge.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("lt-hidden-sweep",new Runnable()
        {
            @Override
            public final void run()
            {
                while(!initialDisarmDone)
                {
                    try
                    {
                        Thread.sleep(3000L);
                        if(!transcenActive)continue;
                        transcenNeuterHiddenForeignClasses();
                        if(lastLoadedClassCount>=0&&SWEPT_CLASSES.size()>0)
                        {
                            // Disarm foreign loop threads once on activation, not repeatedly.
                            transcenDisarmForeignLoopThreads();
                            initialDisarmDone=true;
                            break;
                        }
                    }catch(InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    }catch(Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:267", ignored); }
                }
                while(true)
                {
                    try
                    {
                        Thread.sleep(3000L);
                        if(!transcenActive)continue;
                        transcenNeuterHiddenForeignClasses();
                    }catch(InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    }catch(Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:280", ignored); }
                }
            }
        },Thread.NORM_PRIORITY);
    }
    private static final Object unwrapWhitelistedDelegate(Object wrapper, Class<?> expectedType) {
        jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
        Object cur = wrapper;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            Class<?> cls = cur.getClass();
            if (InterceptedWhitelist.isTrustedOrOwn(cls)) {
                return expectedType.isInstance(cur) ? cur : null;
            }
            Object next = null;
            for (Class<?> c = cls; c != null && c != Object.class && next == null; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                        continue;
                    }
                    Object candidate = u.getReferenceVolatile(cur, u.objectFieldOffset(f));
                    if (candidate != null && candidate != cur && expectedType.isInstance(candidate)) {
                        next = candidate;
                        break;
                    }
                }
            }
            cur = next;
        }
        return (cur != null && expectedType.isInstance(cur) && InterceptedWhitelist.isTrustedOrOwn(cur.getClass()))
                ? cur : null;
    }

    private static final void restoreJarFileSystemProvider(
            jdk.internal.misc.Unsafe u, Object cleanRef, Class<?> jarCls, Class<?> ufsCls, Object cleanUfsp, long provOff) {
        if (cleanRef == null || jarCls == null || ufsCls == null || cleanUfsp == null || provOff < 0L) {
            return;
        }
        try {
            Object cur = cleanRef;
            for (int depth = 0; depth < 3 && cur != null && !jarCls.isInstance(cur); depth++) {
                Object next = null;
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(cur.getClass())) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                        continue;
                    }
                    if ("jar".equals(f.getName())) {
                        next = u.getReferenceVolatile(cur, u.objectFieldOffset(f));
                        break;
                    }
                }
                cur = next;
            }
            if (cur == null || !jarCls.isInstance(cur)) {
                return;
            }
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(jarCls)) {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && ufsCls.isAssignableFrom(f.getType())) {
                    Object fs = u.getReferenceVolatile(cur, u.objectFieldOffset(f));
                    if (fs != null && ufsCls.isInstance(fs)) {
                        Object curProv = u.getReferenceVolatile(fs, provOff);
                        if (curProv != cleanUfsp) {
                            u.putReferenceVolatile(fs, provOff, cleanUfsp);
                        }
                    }
                    break;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:348", ignored); 
        }
    }

    static final void restoreWhitelistedModulePlumbing(Class<?>[] loaded) {
        jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
        ClassLoader ownLoader = AllReturnClass.class.getClassLoader();
        Class<?> jarCls = null;
        Class<?> ufspBase = null;
        Class<?> ufsCls = null;
        Class<?> mclBase = null;
        try {
            jarCls = Class.forName("cpw.mods.jarhandling.impl.Jar", false, ownLoader);
            ufspBase = Class.forName("cpw.mods.niofs.union.UnionFileSystemProvider", false, jarCls.getClassLoader());
            ufsCls = Class.forName("cpw.mods.niofs.union.UnionFileSystem", false, jarCls.getClassLoader());
            mclBase = Class.forName("cpw.mods.cl.ModuleClassLoader", false, jarCls.getClassLoader());
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:364", ignored); 
        }
        if (loaded != null && jarCls != null && ufspBase != null) {
            for (int i = 0; i < loaded.length; i++) {
                Class<?> type = loaded[i];
                if (type == null || type.isPrimitive() || type.isArray() || type.isInterface()
                        || InterceptedWhitelist.isTrustedOrOwn(type)) {
                    continue;
                }
                try {
                    for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(type)) {
                        if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                            continue;
                        }
                        Object base = u.staticFieldBase(f);
                        long off = u.staticFieldOffset(f);
                        Object val = u.getReferenceVolatile(base, off);
                        if (val instanceof java.lang.reflect.Field) {
                            if (((java.lang.reflect.Field) val).getDeclaringClass() == jarCls) {
                                u.putReferenceVolatile(base, off, null);
                            }
                        } else if (val instanceof Class<?>) {
                            Class<?> held = (Class<?>) val;
                            if (!InterceptedWhitelist.isTrustedOrOwn(held)
                                    && (ufspBase.isAssignableFrom(held)
                                            || java.lang.module.ModuleReference.class.isAssignableFrom(held))) {
                                u.putReferenceVolatile(base, off, null);
                            }
                        }
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:394", ignored); 
                }
            }
        }
        Object cleanUfsp = null;
        long provOff = -1L;
        if (jarCls != null && ufspBase != null) {
            try {
                if (ufsCls != null) {
                    for (java.lang.reflect.Field pf : boot_AliceHotSpot.getDeclaredFieldsBypass(ufsCls)) {
                        if (!java.lang.reflect.Modifier.isStatic(pf.getModifiers())
                                && java.nio.file.spi.FileSystemProvider.class.isAssignableFrom(pf.getType())) {
                            provOff = u.objectFieldOffset(pf);
                            break;
                        }
                    }
                }
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(jarCls)) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            || !java.nio.file.spi.FileSystemProvider.class.isAssignableFrom(f.getType())) {
                        continue;
                    }
                    Object base = u.staticFieldBase(f);
                    long off = u.staticFieldOffset(f);
                    Object curUfsp = u.getReferenceVolatile(base, off);
                    Object unwrapped = unwrapWhitelistedDelegate(curUfsp, ufspBase);
                    if (unwrapped != null) {
                        cleanUfsp = unwrapped;
                        if (cleanUfsp != curUfsp) {
                            u.putReferenceVolatile(base, off, cleanUfsp);
                        }
                        if (ufsCls != null && provOff >= 0L) {
                            long fsMapOff = -1L;
                            for (java.lang.reflect.Field uf : boot_AliceHotSpot.getDeclaredFieldsBypass(ufspBase)) {
                                if (!java.lang.reflect.Modifier.isStatic(uf.getModifiers())
                                        && Map.class.isAssignableFrom(uf.getType())) {
                                    fsMapOff = u.objectFieldOffset(uf);
                                    break;
                                }
                            }
                            if (fsMapOff >= 0L) {
                                Object fsMap = u.getReferenceVolatile(cleanUfsp, fsMapOff);
                                if (fsMap instanceof Map<?, ?>) {
                                    for (Object fs : ((Map<?, ?>) fsMap).values()) {
                                        if (fs != null && ufsCls.isInstance(fs)) {
                                            Object curProv = u.getReferenceVolatile(fs, provOff);
                                            if (curProv != cleanUfsp) {
                                                u.putReferenceVolatile(fs, provOff, cleanUfsp);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:450", ignored); 
            }
        }
        try {
            long nameToModOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(java.lang.module.Configuration.class)) {
                if ("nameToModule".equals(f.getName())) {
                    nameToModOff = u.objectFieldOffset(f);
                    break;
                }
            }
            long mrefOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(java.lang.module.ResolvedModule.class)) {
                if ("mref".equals(f.getName())) {
                    mrefOff = u.objectFieldOffset(f);
                    break;
                }
            }
            Set<ClassLoader> moduleLoaders = Collections.newSetFromMap(new IdentityHashMap<ClassLoader, Boolean>());
            for (ClassLoader cl = ownLoader; cl != null; cl = cl.getParent()) {
                if (mclBase != null && mclBase.isInstance(cl)) {
                    moduleLoaders.add(cl);
                }
            }
            if (nameToModOff >= 0L && mrefOff >= 0L) {
                Deque<java.lang.module.Configuration> cfQueue = new ArrayDeque<java.lang.module.Configuration>();
                Set<java.lang.module.Configuration> visited = Collections.newSetFromMap(
                        new IdentityHashMap<java.lang.module.Configuration, Boolean>());
                Module ownMod = AllReturnClass.class.getModule();
                if (ownMod != null && ownMod.getLayer() != null) {
                    Deque<ModuleLayer> layerQueue = new ArrayDeque<ModuleLayer>();
                    Set<ModuleLayer> visitedLayers = Collections.newSetFromMap(new IdentityHashMap<ModuleLayer, Boolean>());
                    layerQueue.add(ownMod.getLayer());
                    while (!layerQueue.isEmpty()) {
                        ModuleLayer layer = layerQueue.poll();
                        if (layer == null || !visitedLayers.add(layer)) {
                            continue;
                        }
                        if (layer.configuration() != null) {
                            cfQueue.add(layer.configuration());
                        }
                        if (mclBase != null) {
                            for (Module m : layer.modules()) {
                                ClassLoader mcl = m.getClassLoader();
                                if (mcl != null && mclBase.isInstance(mcl)) {
                                    moduleLoaders.add(mcl);
                                }
                            }
                        }
                        for (ModuleLayer parent : layer.parents()) {
                            if (parent != null && !visitedLayers.contains(parent)) {
                                layerQueue.add(parent);
                            }
                        }
                    }
                }
                while (!cfQueue.isEmpty()) {
                    java.lang.module.Configuration cf = cfQueue.poll();
                    if (cf == null || !visited.add(cf)) {
                        continue;
                    }
                    Object mapObj = u.getReferenceVolatile(cf, nameToModOff);
                    if (mapObj instanceof Map<?, ?>) {
                        for (Object rm : ((Map<?, ?>) mapObj).values()) {
                            if (rm instanceof java.lang.module.ResolvedModule) {
                                Object curRef = u.getReferenceVolatile(rm, mrefOff);
                                Object cleanRef = unwrapWhitelistedDelegate(curRef, java.lang.module.ModuleReference.class);
                                if (cleanRef != null) {
                                    if (cleanRef != curRef) {
                                        u.putReferenceVolatile(rm, mrefOff, cleanRef);
                                    }
                                    restoreJarFileSystemProvider(u, cleanRef, jarCls, ufsCls, cleanUfsp, provOff);
                                }
                            }
                        }
                    }
                    for (java.lang.module.Configuration parentCf : cf.parents()) {
                        if (parentCf != null && !visited.contains(parentCf)) {
                            cfQueue.add(parentCf);
                        }
                    }
                }
            }
            if (mclBase != null) {
                long resolvedRootsOff = -1L;
                long packageLookupOff = -1L;
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(mclBase)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    if ("resolvedRoots".equals(f.getName())) {
                        resolvedRootsOff = u.objectFieldOffset(f);
                    } else if ("packageLookup".equals(f.getName())) {
                        packageLookupOff = u.objectFieldOffset(f);
                    }
                }
                for (ClassLoader cl : moduleLoaders) {
                    if (resolvedRootsOff >= 0L) {
                        Object rootsObj = u.getReferenceVolatile(cl, resolvedRootsOff);
                        if (rootsObj instanceof Map<?, ?>) {
                            @SuppressWarnings("unchecked")
                            Map<Object, Object> rootsMap = (Map<Object, Object>) rootsObj;
                            for (Map.Entry<Object, Object> entry : new ArrayList<Map.Entry<Object, Object>>(rootsMap.entrySet())) {
                                Object curRef = entry.getValue();
                                Object cleanRef = unwrapWhitelistedDelegate(curRef, java.lang.module.ModuleReference.class);
                                if (cleanRef != null) {
                                    if (cleanRef != curRef) {
                                        try {
                                            rootsMap.put(entry.getKey(), cleanRef);
                                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:559", ignored); 
                                        }
                                    }
                                    restoreJarFileSystemProvider(u, cleanRef, jarCls, ufsCls, cleanUfsp, provOff);
                                }
                            }
                        }
                    }
                    if (packageLookupOff >= 0L && mrefOff >= 0L) {
                        Object pkgObj = u.getReferenceVolatile(cl, packageLookupOff);
                        if (pkgObj instanceof Map<?, ?>) {
                            for (Object rm : ((Map<?, ?>) pkgObj).values()) {
                                if (rm instanceof java.lang.module.ResolvedModule) {
                                    Object curRef = u.getReferenceVolatile(rm, mrefOff);
                                    Object cleanRef = unwrapWhitelistedDelegate(curRef, java.lang.module.ModuleReference.class);
                                    if (cleanRef != null && cleanRef != curRef) {
                                        u.putReferenceVolatile(rm, mrefOff, cleanRef);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:583", ignored); 
        }
    }

    private static final void transcenNeuterHiddenForeignClasses() {
        boolean cmSupported = ConstMethodPatcher.SUPPORTED;
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null || loaded.length == lastLoadedClassCount) {
            ConstMethodPatcher.restampAllReturnEntries();
            return;
        }
        lastLoadedClassCount = loaded.length;
        restoreWhitelistedModulePlumbing(loaded);
        Set<Class<?>> patchedBatch = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        List<ConstMethodPatcher.DeferredBytecodeBatch> deferredBytecodes =
                new ArrayList<ConstMethodPatcher.DeferredBytecodeBatch>();
        for (int i = 0; i < loaded.length; i++) {
            Class<?> type = loaded[i];
            if (type == null || !SWEPT_CLASSES.add(type)) {
                continue;
            }
            String slash = type.getName().replace('.', '/');
            if (InterceptedWhitelist.isTrustedOrOwn(type) || transcenVisualLibrary(slash)) {
                continue;
            }
            if (cmSupported && !InterceptedWhitelist.isTransformPipelineClass(type)) {
                if (ClassLoader.class.isAssignableFrom(type)) {
                    AvatarDefense1.logToFile("ALLRETURN_FOREIGN_LOADER",
                            "class=" + type.getName() + " loader=" + type.getClassLoader(), null);
                }
                ConstMethodPatcher.neuterForeignClassDeferred(type, patchedBatch, deferredBytecodes);
            }
        }
        boolean deoptFlushed = true;
        if (!patchedBatch.isEmpty()) {
            Set<Class<?>> callerClasses = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
            for (int i = 0; i < loaded.length; i++) {
                Class<?> c = loaded[i];
                if (c != null && !c.isPrimitive() && !c.isArray() && c.getClassLoader() != null
                        && c != MethodDecompiler.class
                        && c != boot_AliceHotSpot.class
                        && !InterceptedWhitelist.isOwn(c)
                        && !patchedBatch.contains(c)) {
                    callerClasses.add(c);
                }
            }
            deoptFlushed = MethodDecompiler.tryDecompileClassesBatch(patchedBatch, callerClasses);
        }
        if (!deferredBytecodes.isEmpty()) {
            ConstMethodPatcher.commitDeferredBytecodes(deferredBytecodes, deoptFlushed);
        }
        InterpreterDispatchHook.activateIfNeeded();
        ConstMethodPatcher.restampAllReturnEntries();
        restoreWhitelistedModulePlumbing(null);
    }
    private static final void transcenDisarmForeignLoopThreads() {
        if (!ConstMethodPatcher.SUPPORTED) {
            return;
        }
        Thread self = Thread.currentThread();
        ClassLoader ownLoader = AllReturnClass.class.getClassLoader();
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (thread == null || thread == self || !thread.isAlive()) {
                continue;
            }
            String threadName = thread.getName();
            if (threadName == null || threadName.equals("Render thread") || threadName.equals("Server thread")
                    || threadName.startsWith("Worker-") || threadName.startsWith("IO-Worker")
                    || threadName.startsWith("Netty") || threadName.startsWith("ForkJoinPool")
                    || threadName.startsWith("lt-") || threadName.startsWith("LessierTranscen")) {
                continue;
            }
            StackTraceElement[] stack = entry.getValue();
            if (stack == null || stack.length == 0) {
                continue;
            }
            int limit = Math.min(stack.length, 16);
            for (int i = 0; i < limit; i++) {
                String className = stack[i].getClassName();
                if (className == null) {
                    continue;
                }
                String internal = className.replace('.', '/');
                if (transcenVisualLibrary(internal)) {
                    continue;
                }
                try {
                    Class<?> targetClass = boot_AliceHotSpot.findLoadedClass(ownLoader, className);
                    if (targetClass != null && !InterceptedWhitelist.isTrustedOrOwn(targetClass)) {
                        ConstMethodPatcher.neuterForeignClass(targetClass);
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:671", ignored); 
                }
            }
        }
    }
    static final void transcenManual(boolean client, boolean value) {
        if (!value || ((client ? transcenManualClient : transcenManualServer) && transcenActive)) {
            return;
        }
        TranscenPatch.transcenAwait();
        boolean changed;
        synchronized (TRANSCEN_SWITCH) {
            changed = !(client ? transcenManualClient : transcenManualServer);
            if (client) {
                transcenManualClient = true;
            } else {
                transcenManualServer = true;
            }
            transcenRefreshSwitch();
        }
        if (changed) {
            AvatarDefense1.transcenEvent("ALLRETURN_MANUAL", "client=" + client + " enabled=true");
        }
    }
    static final void transcenClockSwitch(boolean value) {
        if (!value || (transcenAutomaticServer && transcenActive)) {
            return;
        }
        synchronized (TRANSCEN_SWITCH) {
            transcenAutomaticServer = true;
            transcenRefreshSwitch();
        }
    }
    static final void transcenSet(boolean client, boolean value) {
        if (!value) {
            return;
        }
        if (!client) {
            EventDivinePossesionLauncherClass.transcenRequestAll(
                    net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), "activation_request");
            return;
        }
        if (transcenAutomaticClient && transcenActive) {
            return;
        }
        TranscenPatch.transcenAwait();
        if (!transcenAutomaticClient) {
            AvatarDefense1.transcenEvent("ALLRETURN_STATE", "client=true automatic=true");
        }
        synchronized (TRANSCEN_SWITCH) {
            transcenAutomaticClient = true;
            transcenRefreshSwitch();
        }
    }
    static final void transcenPrepare() {
        InterceptedWhitelist.indexModList();
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null) {
            throw new IllegalStateException("Cannot enumerate classes during mandatory ownership indexing");
        }
    }
    static final boolean transcenForeign(String name)
    {
        if(transcenVisualLibrary(name))return false;
        return InterceptedWhitelist.isForeignByIndex(name);
    }
    private static final java.util.function.Function<java.util.stream.Stream<StackWalker.StackFrame>,Boolean> NETTY_INFRA_WALKER=
            new java.util.function.Function<java.util.stream.Stream<StackWalker.StackFrame>,Boolean>()
    {
        @Override
        public final Boolean apply(java.util.stream.Stream<StackWalker.StackFrame> frames)
        {
            for(Iterator<StackWalker.StackFrame> iterator=frames.iterator();iterator.hasNext();)
            {
                if(transcenInfrastructure(iterator.next()))return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
    };
    /** Fast O(1) gate: avoids StackWalker on every hot gameplay/render call (only Netty I/O walks). */
    public static final boolean transcenBlocked()
    {
        if(!transcenActive)return false;
        if(!IS_NETTY_THREAD.get())return true;
        return !Boolean.TRUE.equals(TRANSCEN_STACK.walk(NETTY_INFRA_WALKER));
    }
    private static final boolean transcenInfrastructure(StackWalker.StackFrame frame)
    {
        String owner=frame.getClassName();
        if(owner.equals("net.minecraft.network.PacketEncoder")||owner.equals("net.minecraft.network.PacketDecoder"))return true;
        if(!owner.equals("net.minecraftforge.network.simple.IndexedMessageCodec"))return false;
        // tryDecode also dispatches gameplay handlers: NEVER bypass its entire call tree.
        if(frame.getMethodName().equals("tryEncode"))return true;
        String descriptor=frame.getDescriptor();
        return descriptor.equals("(Lnet/minecraft/network/FriendlyByteBuf;Ljava/util/function/Function;)Ljava/lang/Object;")
            ||descriptor.equals("(Ljava/lang/Object;ILjava/util/function/BiConsumer;)V");
    }
    private static final boolean isTransformPipelineNode(ClassNode node, ClassLoader loader)
    {
        if (InterceptedWhitelist.isTransformPipelineType(node.name)
                || InterceptedWhitelist.isTransformPipelineType(node.superName))
        {
            return true;
        }
        if (node.interfaces != null)
        {
            for (String iface : node.interfaces)
            {
                if (InterceptedWhitelist.isTransformPipelineType(iface))
                {
                    return true;
                }
            }
        }
        if (node.superName != null && !"java/lang/Object".equals(node.superName) && loader != null)
        {
            Class<?> superCls = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.findLoadedClass(loader, node.superName.replace('/', '.'));
            if (superCls != null && InterceptedWhitelist.isTransformPipelineClass(superCls))
            {
                return true;
            }
        }
        return false;
    }
    static final boolean transcenGuard(ClassNode node, ClassLoader loader)
    {
        if (loader == null || node == null)
        {
            return false;
        }
        if (InterceptedWhitelist.isNonGameLayerLoader(loader))
        {
            return false;
        }
        if (!BOOT_GATE_READY && !transcenGameLoader(loader))
        {
            return false;
        }
        if ("java/lang/reflect/Proxy".equals(node.superName) || isTransformPipelineNode(node, loader))
        {
            AvatarDefense1.transcenDetail("ALLRETURN_SKIP_PIPELINE", "class=" + node.name);
            return false;
        }
        if (transcenVisualLibrary(node.name) || !InterceptedWhitelist.isForeignResource(loader, node.name))
        {
            AvatarDefense1.transcenDetail("ALLRETURN_SKIP","class="+node.name+" own="+InterceptedWhitelist.isOwnResource(loader, node.name));
            return false;
        }
        boolean changed = false;
        boolean channel = holdsChannel(node);
        for (MethodNode method : new ArrayList<>(node.methods))
        {
            if (transcenGuardMethod(node, method, channel, loader))
            {
                changed = true;
            }
        }
        AvatarDefense1.transcenDetail("ALLRETURN_GUARD","class="+node.name+" changed="+changed+" channel="+channel);
        return changed;
    }

    private static final boolean transcenGuardMethod(ClassNode node, MethodNode method, boolean channelHolder, ClassLoader loader)
    {
        if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
        {
            return false;
        }
        if (channelHolder && isChannelVersionMethod(method))
        {
            return false;
        }
        if (method.name.startsWith("access$"))
        {
            return false;
        }
        if (method.name.startsWith("<"))
        {
            return false;
        }
        if (TRANSCEN_LIFECYCLE.contains(method.name))
        {
            return false;
        }
        if (method.instructions == null || method.instructions.size() == 0)
        {
            return false;
        }
        int sort = Type.getReturnType(method.desc).getSort();
        if (sort == Type.METHOD)
        {
            return false;
        }
        boolean objectReturn = (sort == Type.OBJECT || sort == Type.ARRAY);
        if (objectReturn)
        {
            if ((node.access & Opcodes.ACC_INTERFACE) != 0 || (node.access & Opcodes.ACC_SUPER) == 0) return false;
            if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) return false;
            if (ConstMethodPatcher.isSafeEntityGetter(method.name)) return false;
            if (node.superName == null || "java/lang/Object".equals(node.superName)) return false;
            if (!hasConcreteSuperMethod(loader, node.name, node.superName, method.name, method.desc)) return false;
        }
        String gateOwner = BOOT_GATE_READY ? BOOT_GATE_OWNER : TRANSCEN_OWNER;
        String gateMethod = BOOT_GATE_READY ? BOOT_GATE_METHOD : "transcenBlocked";
        for (AbstractInsnNode instruction : method.instructions)
        {
            if (instruction instanceof MethodInsnNode)
            {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if ((TRANSCEN_OWNER.equals(call.owner) && "transcenBlocked".equals(call.name))
                        || (BOOT_GATE_OWNER.equals(call.owner) && BOOT_GATE_METHOD.equals(call.name)))
                {
                    return false;
                }
            }
            if (instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.getOpcode() == Opcodes.GETSTATIC
                        && TRANSCEN_OWNER.equals(field.owner)
                        && "transcenActive".equals(field.name))
                {
                    method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, gateOwner, gateMethod, "()Z", false));
                    return true;
                }
            }
        }
        InsnList patch = new InsnList();
        LabelNode resume = new LabelNode();
        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, gateOwner, gateMethod, "()Z", false));
        patch.add(new JumpInsnNode(Opcodes.IFEQ, resume));
        if (objectReturn)
        {
            patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
            int localSlot = 1;
            for (Type arg : Type.getArgumentTypes(method.desc))
            {
                patch.add(new VarInsnNode(arg.getOpcode(Opcodes.ILOAD), localSlot));
                localSlot += arg.getSize();
            }
            patch.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, node.superName, method.name, method.desc, false));
            patch.add(new InsnNode(Opcodes.ARETURN));
        }
        else
        {
            switch (sort)
            {
                case Type.VOID:
                    patch.add(new InsnNode(Opcodes.RETURN));
                    break;
                case Type.LONG:
                    patch.add(new InsnNode(Opcodes.LCONST_0));
                    patch.add(new InsnNode(Opcodes.LRETURN));
                    break;
                case Type.FLOAT:
                    patch.add(new InsnNode(Opcodes.FCONST_0));
                    patch.add(new InsnNode(Opcodes.FRETURN));
                    break;
                case Type.DOUBLE:
                    patch.add(new InsnNode(Opcodes.DCONST_0));
                    patch.add(new InsnNode(Opcodes.DRETURN));
                    break;
                default:
                    patch.add(new InsnNode(Opcodes.ICONST_0));
                    patch.add(new InsnNode(Opcodes.IRETURN));
                    break;
            }
        }
        patch.add(resume);
        if ((node.version & 0xFFFF) >= Opcodes.V1_6)
        {
            patch.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        }
        method.instructions.insert(patch);
        return true;
    }

    private static final boolean hasConcreteSuperMethod(
            ClassLoader loader, String subInternal, String superInternal, String name, String desc)
    {
        Class<?> superCls = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.findLoadedClass(loader, superInternal.replace('/', '.'));
        if (superCls == null || superCls.isInterface())
        {
            return false;
        }
        String subPkg = packageOf(subInternal);
        for (Class<?> cur = superCls; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            long methodPtr = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.findMethod(cur, name, desc);
            if (methodPtr == 0L) continue;
            int acc = net.minecraftforge.lessiertranscen.boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
            if ((acc & (java.lang.reflect.Modifier.ABSTRACT | java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.STATIC)) != 0)
            {
                return false;
            }
            if ((acc & (java.lang.reflect.Modifier.PUBLIC | java.lang.reflect.Modifier.PROTECTED)) != 0)
            {
                return true;
            }
            return subPkg.equals(packageOf(cur.getName().replace('.', '/')));
        }
        return false;
    }

    private static final String packageOf(String internalName)
    {
        int slash = internalName.lastIndexOf('/');
        return slash < 0 ? "" : internalName.substring(0, slash);
    }

    private static final boolean holdsChannel(ClassNode node)
    {
        if (node.fields != null)
        {
            for (FieldNode field : node.fields)
            {
                if (field.desc != null
                        && field.desc.equals("Lnet/minecraftforge/network/simple/SimpleChannel;"))
                {
                    return true;
                }
            }
        }
        if (node.methods != null)
        {
            for (MethodNode method : node.methods)
            {
                if (method.instructions == null)
                {
                    continue;
                }
                for (AbstractInsnNode cursor = method.instructions.getFirst(); cursor != null;
                        cursor = cursor.getNext())
                {
                    if (!(cursor instanceof MethodInsnNode))
                    {
                        continue;
                    }
                    MethodInsnNode call = (MethodInsnNode) cursor;
                    if (call.owner != null
                            && call.owner.startsWith("net/minecraftforge/network/NetworkRegistry"))
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static final boolean isChannelVersionMethod(MethodNode method)
    {
        if ("()Ljava/lang/String;".equals(method.desc))
        {
            return returnsVersionString(method);
        }
        if ("(Ljava/lang/String;)Z".equals(method.desc))
        {
            return returnsConstantBoolean(method) || onlyComparesStrings(method);
        }
        return false;
    }

    private static final boolean returnsVersionString(MethodNode method)
    {
        if (method.instructions == null)
        {
            return false;
        }
        boolean returned = false;
        for (AbstractInsnNode cursor = method.instructions.getFirst(); cursor != null;
                cursor = cursor.getNext())
        {
            int opcode = cursor.getOpcode();
            if (opcode < 0)
            {
                continue;
            }
            if (opcode == Opcodes.ARETURN)
            {
                returned = true;
                continue;
            }
            if (cursor instanceof LdcInsnNode)
            {
                if (!(((LdcInsnNode) cursor).cst instanceof String))
                {
                    return false;
                }
                continue;
            }
            if (cursor instanceof FieldInsnNode)
            {
                FieldInsnNode field = (FieldInsnNode) cursor;
                if (field.getOpcode() != Opcodes.GETSTATIC && field.getOpcode() != Opcodes.GETFIELD)
                {
                    return false;
                }
                if (field.desc == null || !field.desc.equals("Ljava/lang/String;"))
                {
                    return false;
                }
                continue;
            }
            if (opcode == Opcodes.ALOAD || opcode == Opcodes.CHECKCAST)
            {
                continue;
            }
            return false;
        }
        return returned;
    }

    private static final boolean returnsConstantBoolean(MethodNode method)
    {
        if (method.instructions == null)
        {
            return false;
        }
        boolean loaded = false;
        boolean returned = false;
        for (AbstractInsnNode cursor = method.instructions.getFirst(); cursor != null;
                cursor = cursor.getNext())
        {
            int opcode = cursor.getOpcode();
            if (opcode < 0)
            {
                continue;
            }
            if (opcode == Opcodes.ICONST_0 || opcode == Opcodes.ICONST_1)
            {
                loaded = true;
                continue;
            }
            if (opcode == Opcodes.IRETURN)
            {
                returned = true;
                continue;
            }
            if (opcode == Opcodes.ALOAD || opcode == Opcodes.POP)
            {
                continue;
            }
            return false;
        }
        return loaded && returned;
    }

    private static final boolean onlyComparesStrings(MethodNode method)
    {
        if (method.instructions == null)
        {
            return false;
        }
        boolean compared = false;
        for (AbstractInsnNode cursor = method.instructions.getFirst(); cursor != null;
                cursor = cursor.getNext())
        {
            int opcode = cursor.getOpcode();
            if (opcode < 0)
            {
                continue;
            }
            if (cursor instanceof MethodInsnNode)
            {
                MethodInsnNode call = (MethodInsnNode) cursor;
                if (!isStringCompareCall(call))
                {
                    return false;
                }
                compared = true;
                continue;
            }
            if (cursor instanceof FieldInsnNode)
            {
                FieldInsnNode field = (FieldInsnNode) cursor;
                if (field.getOpcode() != Opcodes.GETSTATIC
                        || field.desc == null || !field.desc.equals("Ljava/lang/String;"))
                {
                    return false;
                }
                continue;
            }
            if (cursor instanceof LdcInsnNode)
            {
                if (!(((LdcInsnNode) cursor).cst instanceof String))
                {
                    return false;
                }
                continue;
            }
            if (cursor instanceof TypeInsnNode)
            {
                if (cursor.getOpcode() == Opcodes.NEW)
                {
                    return false;
                }
                continue;
            }
            if (cursor instanceof JumpInsnNode
                    || cursor instanceof LabelNode
                    || cursor instanceof InsnNode)
            {
                switch (opcode)
                {
                    case Opcodes.ALOAD:
                    case Opcodes.ILOAD:
                    case Opcodes.IRETURN:
                    case Opcodes.ICONST_0:
                    case Opcodes.ICONST_1:
                    case Opcodes.ICONST_2:
                    case Opcodes.ICONST_3:
                    case Opcodes.ICONST_M1:
                    case Opcodes.IFEQ:
                    case Opcodes.IFNE:
                    case Opcodes.IFLT:
                    case Opcodes.IFGE:
                    case Opcodes.IFGT:
                    case Opcodes.IFLE:
                    case Opcodes.IF_ICMPEQ:
                    case Opcodes.IF_ICMPNE:
                    case Opcodes.IF_ICMPLT:
                    case Opcodes.IF_ICMPGE:
                    case Opcodes.IF_ICMPGT:
                    case Opcodes.IF_ICMPLE:
                    case Opcodes.IFNULL:
                    case Opcodes.IFNONNULL:
                    case Opcodes.GOTO:
                    case Opcodes.CHECKCAST:
                    case Opcodes.POP:
                        continue;
                    default:
                        return false;
                }
            }
            return false;
        }
        return compared;
    }

    private static final boolean isStringCompareCall(MethodInsnNode call)
    {
        if (call.owner == null || call.name == null)
        {
            return false;
        }
        if ("java/lang/String".equals(call.owner))
        {
            return call.name.equals("equals")
                    || call.name.equals("equalsIgnoreCase")
                    || call.name.equals("contentEquals")
                    || call.name.equals("startsWith")
                    || call.name.equals("endsWith")
                    || call.name.equals("compareTo")
                    || call.name.equals("compareToIgnoreCase")
                    || call.name.equals("isEmpty")
                    || call.name.equals("contains")
                    || call.name.equals("length");
        }
        if ("java/util/Objects".equals(call.owner) || "java/lang/Object".equals(call.owner))
        {
            return call.name.equals("equals");
        }
        return false;
    }

    private static final boolean transcenPicture(String name)
    {return name!=null&&(name.startsWith("net/minecraft/client/")||name.startsWith("com/mojang/blaze3d/"));}
}
