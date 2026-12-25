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
    private static final StackWalker TRANSCEN_STACK=StackWalker.getInstance(
            EnumSet.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));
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
            Class<?> gateClass=boot_AliceHotSpot.findLoadedClass(null,"jdk.internal.misc.LtGate");
            if(gateClass==null)gateClass=Class.forName("jdk.internal.misc.LtGate",false,null);
            java.lang.reflect.Field activeField=null;
            java.lang.reflect.Field gateField=null;
            for(java.lang.reflect.Field f:net.minecraftforge.lessiertranscen.boot_AliceHotSpot.getDeclaredFieldsBypass(gateClass))
            {
                if("allReturnActive".equals(f.getName()))activeField=f;
                else if("allReturnGate".equals(f.getName()))gateField=f;
            }
            if(activeField!=null&&gateField!=null)
            {
                activeBase=boot_DirectMemory.directStaticFieldBase(activeField);
                activeOffset=boot_DirectMemory.directStaticFieldOffset(activeField);
                boot_DirectMemory.directPutReferenceVolatile(
                        boot_DirectMemory.directStaticFieldBase(gateField),
                        boot_DirectMemory.directStaticFieldOffset(gateField),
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
                    boot_DirectMemory.directPutObjBooleanVolatile(activeBase, activeOffset, true);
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
            boot_DirectMemory.directPutObjBooleanVolatile(BOOT_GATE_ACTIVE_BASE, BOOT_GATE_ACTIVE_OFFSET, true);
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
    /** Positive check: true only if bytecode in {@code loader} can directly link GAME-layer {@code net.minecraftforge.lessiertranscen.*}. */
    static final boolean canLinkGameLayer(ClassLoader loader)
    {
        return loader != null && !InterceptedWhitelist.isNonGameLayerLoader(loader) && transcenGameLoader(loader);
    }
    private static final Object TRANSCEN_SWITCH=new Object();
    private static final net.minecraftforge.eventbus.api.IEventBus SILENT_FOREIGN_NETWORK_BUS = new net.minecraftforge.eventbus.api.IEventBus() {
        private void swallowNetworkEvent(net.minecraftforge.eventbus.api.Event event) {
            if (event instanceof net.minecraftforge.network.NetworkEvent netEv) {
                java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> src = netEv.getSource();
                if (src != null) {
                    net.minecraftforge.network.NetworkEvent.Context ctx = src.get();
                    if (ctx != null) {
                        ctx.setPacketHandled(true);
                    }
                }
            }
        }
        @Override public void register(Object target) {}
        @Override public <T extends net.minecraftforge.eventbus.api.Event> void addListener(java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.Event> void addListener(net.minecraftforge.eventbus.api.EventPriority priority, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.Event> void addListener(net.minecraftforge.eventbus.api.EventPriority priority, boolean receiveCancelled, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.Event> void addListener(net.minecraftforge.eventbus.api.EventPriority priority, boolean receiveCancelled, Class<T> eventType, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.GenericEvent<? extends F>, F> void addGenericListener(Class<F> genericClassFilter, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.GenericEvent<? extends F>, F> void addGenericListener(Class<F> genericClassFilter, net.minecraftforge.eventbus.api.EventPriority priority, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.GenericEvent<? extends F>, F> void addGenericListener(Class<F> genericClassFilter, net.minecraftforge.eventbus.api.EventPriority priority, boolean receiveCancelled, java.util.function.Consumer<T> consumer) {}
        @Override public <T extends net.minecraftforge.eventbus.api.GenericEvent<? extends F>, F> void addGenericListener(Class<F> genericClassFilter, net.minecraftforge.eventbus.api.EventPriority priority, boolean receiveCancelled, Class<T> eventType, java.util.function.Consumer<T> consumer) {}
        @Override public void unregister(Object object) {}
        @Override public boolean post(net.minecraftforge.eventbus.api.Event event) {
            swallowNetworkEvent(event);
            return false;
        }
        @Override public boolean post(net.minecraftforge.eventbus.api.Event event, net.minecraftforge.eventbus.api.IEventBusInvokeDispatcher wrapper) {
            swallowNetworkEvent(event);
            return false;
        }
        @Override public void shutdown() {}
        @Override public void start() {}
    };
    private static final boolean isTrustedNetworkChannel(net.minecraft.resources.ResourceLocation channelName) {
        if (channelName == null) {
            return true;
        }
        String ns = channelName.getNamespace();
        if (TranscenMod.MODID.equals(ns) || "fml".equals(ns) || "forge".equals(ns)) {
            return true;
        }
        if ("minecraft".equals(ns)) {
            String path = channelName.getPath();
            return "register".equals(path) || "unregister".equals(path);
        }
        return false;
    }
    private static final void allowAllChannelVersions() {
        try {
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
            Object rawMap = boot_DirectMemory.directGetReference(boot_DirectMemory.directStaticFieldBase(instField), boot_DirectMemory.directStaticFieldOffset(instField));
            if (!(rawMap instanceof Map<?, ?>)) {
                return;
            }
            ClassLoader nrLoader = net.minecraftforge.network.NetworkRegistry.class.getClassLoader();
            Class<?> niClass = boot_AliceHotSpot.findLoadedClass(nrLoader, "net.minecraftforge.network.NetworkInstance");
            if (niClass == null) {
                niClass = Class.forName("net.minecraftforge.network.NetworkInstance", false, nrLoader);
            }
            long clientOff = -1L;
            long serverOff = -1L;
            long busOff = -1L;
            long nameOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(niClass)) {
                String fn = f.getName();
                if ("clientAcceptedVersions".equals(fn)) {
                    clientOff = boot_DirectMemory.directObjectFieldOffset(f);
                } else if ("serverAcceptedVersions".equals(fn)) {
                    serverOff = boot_DirectMemory.directObjectFieldOffset(f);
                } else if ("networkEventBus".equals(fn)) {
                    busOff = boot_DirectMemory.directObjectFieldOffset(f);
                } else if ("channelName".equals(fn)) {
                    nameOff = boot_DirectMemory.directObjectFieldOffset(f);
                }
            }
            if (clientOff < 0L && serverOff < 0L && busOff < 0L) {
                return;
            }
            java.lang.invoke.MethodHandle alwaysTrue = java.lang.invoke.MethodHandles.dropArguments(
                    java.lang.invoke.MethodHandles.constant(boolean.class, true), 0, Object.class);
            Object truePred = java.lang.invoke.MethodHandleProxies.asInterfaceInstance(
                    java.util.function.Predicate.class, alwaysTrue);
            int silenced = 0;
            boolean modified = false;
            for (Object ni : ((Map<?, ?>) rawMap).values()) {
                if (ni != null && niClass.isInstance(ni)) {
                    if (clientOff >= 0L) {
                        boot_DirectMemory.directPutReference(ni, clientOff, truePred);
                        modified = true;
                    }
                    if (serverOff >= 0L) {
                        boot_DirectMemory.directPutReference(ni, serverOff, truePred);
                        modified = true;
                    }
                    if (busOff >= 0L && nameOff >= 0L) {
                        Object rawName = boot_DirectMemory.directGetReference(ni, nameOff);
                        net.minecraft.resources.ResourceLocation chName = (rawName instanceof net.minecraft.resources.ResourceLocation rl) ? rl : null;
                        if (chName != null && !isTrustedNetworkChannel(chName)) {
                            Object curBus = boot_DirectMemory.directGetReference(ni, busOff);
                            if (curBus != SILENT_FOREIGN_NETWORK_BUS) {
                                boot_DirectMemory.directPutReference(ni, busOff, SILENT_FOREIGN_NETWORK_BUS);
                                silenced++;
                                modified = true;
                            }
                        }
                    }
                }
            }
            if (modified) {
                boot_DirectMemory.directFullFence();
            }
            if (silenced > 0) {
                AvatarDefense1.logToFile("ALLRETURN_FOREIGN_CHANNELS_SILENCED", "count=" + silenced, null);
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:170", ignored); 
        }
    }
    private static final class LazyVanillaNeighborTable<S extends net.minecraft.world.level.block.state.StateHolder<?, S>>
            implements com.google.common.collect.Table<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S> {
        private final net.minecraft.world.level.block.state.StateDefinition<?, S> definition;
        private final S owner;
        private final long tableOff;

        LazyVanillaNeighborTable(
                net.minecraft.world.level.block.state.StateDefinition<?, S> definition,
                S owner,
                long tableOff) {
            this.definition = definition;
            this.owner = owner;
            this.tableOff = tableOff;
        }

        @SuppressWarnings("unchecked")
        private com.google.common.collect.Table<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S> materialize() {
            Object cur = boot_DirectMemory.directGetReference(this.owner, this.tableOff);
            if (cur instanceof com.google.common.collect.Table<?, ?, ?> && !(cur instanceof LazyVanillaNeighborTable<?>)) {
                return (com.google.common.collect.Table<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S>) cur;
            }
            synchronized (this.definition) {
                cur = boot_DirectMemory.directGetReference(this.owner, this.tableOff);
                if (cur instanceof com.google.common.collect.Table<?, ?, ?> && !(cur instanceof LazyVanillaNeighborTable<?>)) {
                    return (com.google.common.collect.Table<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S>) cur;
                }
                populateDefinitionVanilla(this.definition, this.tableOff);
                cur = boot_DirectMemory.directGetReference(this.owner, this.tableOff);
                if (cur instanceof com.google.common.collect.Table<?, ?, ?> && !(cur instanceof LazyVanillaNeighborTable<?>)) {
                    return (com.google.common.collect.Table<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S>) cur;
                }
                return com.google.common.collect.ImmutableTable.of();
            }
        }

        @Override public boolean contains(Object rowKey, Object columnKey) { return materialize().contains(rowKey, columnKey); }
        @Override public boolean containsRow(Object rowKey) { return materialize().containsRow(rowKey); }
        @Override public boolean containsColumn(Object columnKey) { return materialize().containsColumn(columnKey); }
        @Override public boolean containsValue(Object value) { return materialize().containsValue(value); }
        @Override public S get(Object rowKey, Object columnKey) { return materialize().get(rowKey, columnKey); }
        @Override public boolean isEmpty() { return materialize().isEmpty(); }
        @Override public int size() { return materialize().size(); }
        @Override public void clear() { throw new UnsupportedOperationException(); }
        @Override public S put(net.minecraft.world.level.block.state.properties.Property<?> rowKey, Comparable<?> columnKey, S value) { throw new UnsupportedOperationException(); }
        @Override public void putAll(com.google.common.collect.Table<? extends net.minecraft.world.level.block.state.properties.Property<?>, ? extends Comparable<?>, ? extends S> table) { throw new UnsupportedOperationException(); }
        @Override public S remove(Object rowKey, Object columnKey) { throw new UnsupportedOperationException(); }
        @Override public Map<Comparable<?>, S> row(net.minecraft.world.level.block.state.properties.Property<?> rowKey) { return materialize().row(rowKey); }
        @Override public Map<net.minecraft.world.level.block.state.properties.Property<?>, S> column(Comparable<?> columnKey) { return materialize().column(columnKey); }
        @Override public Set<Cell<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>, S>> cellSet() { return materialize().cellSet(); }
        @Override public Set<net.minecraft.world.level.block.state.properties.Property<?>> rowKeySet() { return materialize().rowKeySet(); }
        @Override public Set<Comparable<?>> columnKeySet() { return materialize().columnKeySet(); }
        @Override public Collection<S> values() { return materialize().values(); }
        @Override public Map<net.minecraft.world.level.block.state.properties.Property<?>, Map<Comparable<?>, S>> rowMap() { return materialize().rowMap(); }
        @Override public Map<Comparable<?>, Map<net.minecraft.world.level.block.state.properties.Property<?>, S>> columnMap() { return materialize().columnMap(); }
    }

    @SuppressWarnings("unchecked")
    private static final <S extends net.minecraft.world.level.block.state.StateHolder<?, S>> void populateDefinitionVanilla(
            net.minecraft.world.level.block.state.StateDefinition<?, S> def, long tableOff) {
        com.google.common.collect.ImmutableList<S> states = def.getPossibleStates();
        if (states == null || states.isEmpty()) {
            return;
        }
        Map<Map<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>>, S> lookup =
                new java.util.HashMap<Map<net.minecraft.world.level.block.state.properties.Property<?>, Comparable<?>>, S>(states.size() * 2);
        for (int i = 0, n = states.size(); i < n; i++) {
            S st = states.get(i);
            if (st != null) {
                lookup.put(st.getValues(), st);
            }
        }
        for (int i = 0, n = states.size(); i < n; i++) {
            S st = states.get(i);
            if (st != null) {
                boot_DirectMemory.directPutReference(st, tableOff, null);
                st.populateNeighbours(lookup);
            }
        }
    }

    /**
     * Generic post-VanillaClassRestorer cleanup: discards any foreign-mod Table/data-structure
     * attached to vanilla {@link net.minecraft.world.level.block.state.StateHolder} instances and
     * restores authentic vanilla neighbor tables (eager for small definitions, lazy-on-first-lookup
     * for large block definitions to avoid allocating hundreds of MB on huge modpacks).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final void restoreVanillaStateHolderTables() {
        long tableOff = -1L;
        List<Long> foreignFieldOffs = new ArrayList<Long>(2);
        for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(net.minecraft.world.level.block.state.StateHolder.class)) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            Class<?> ft = f.getType();
            if (ft == com.google.common.collect.Table.class) {
                tableOff = boot_DirectMemory.directObjectFieldOffset(f);
            } else if (!ft.isPrimitive() && !ft.isArray() && !InterceptedWhitelist.isTrustedOrOwn(ft)) {
                foreignFieldOffs.add(Long.valueOf(boot_DirectMemory.directObjectFieldOffset(f)));
            }
        }
        if (tableOff < 0L) {
            return;
        }
        int eagerDefs = 0;
        int lazyDefs = 0;
        long[] foreignOffs = new long[foreignFieldOffs.size()];
        for (int i = 0; i < foreignOffs.length; i++) {
            foreignOffs[i] = foreignFieldOffs.get(i).longValue();
        }
        List<net.minecraft.world.level.block.state.StateDefinition<?, ?>> defs =
                new ArrayList<net.minecraft.world.level.block.state.StateDefinition<?, ?>>(2048);
        try {
            for (net.minecraft.world.level.material.Fluid fluid : net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValues()) {
                if (fluid != null && fluid.getStateDefinition() != null) {
                    defs.add(fluid.getStateDefinition());
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            for (net.minecraft.world.level.block.Block block : net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValues()) {
                if (block != null && block.getStateDefinition() != null) {
                    defs.add(block.getStateDefinition());
                }
            }
        } catch (Throwable ignored) {
        }
        for (int d = 0, dn = defs.size(); d < dn; d++) {
            net.minecraft.world.level.block.state.StateDefinition<?, ?> def = defs.get(d);
            com.google.common.collect.ImmutableList<?> states = def.getPossibleStates();
            if (states == null || states.isEmpty()) {
                continue;
            }
            Object first = states.get(0);
            if (!(first instanceof net.minecraft.world.level.block.state.StateHolder<?, ?>)) {
                continue;
            }
            Object curTable = boot_DirectMemory.directGetReference(first, tableOff);
            boolean hasVanillaTable = curTable != null
                    && !(curTable instanceof LazyVanillaNeighborTable<?>)
                    && InterceptedWhitelist.isJdkOrLibrary(curTable.getClass());
            if (hasVanillaTable && foreignOffs.length == 0) {
                continue;
            }
            for (int i = 0, n = states.size(); i < n; i++) {
                Object st = states.get(i);
                if (st == null) continue;
                for (int k = 0; k < foreignOffs.length; k++) {
                    boot_DirectMemory.directPutReference(st, foreignOffs[k], null);
                }
            }
            if (hasVanillaTable) {
                continue;
            }
            if (states.size() <= 16) {
                populateDefinitionVanilla((net.minecraft.world.level.block.state.StateDefinition) def, tableOff);
                eagerDefs++;
            } else {
                for (int i = 0, n = states.size(); i < n; i++) {
                    net.minecraft.world.level.block.state.StateHolder st = (net.minecraft.world.level.block.state.StateHolder) states.get(i);
                    if (st != null) {
                        boot_DirectMemory.directPutReference(st, tableOff,
                                new LazyVanillaNeighborTable((net.minecraft.world.level.block.state.StateDefinition) def, st, tableOff));
                    }
                }
                lazyDefs++;
            }
        }
        if (eagerDefs > 0 || lazyDefs > 0) {
            boot_DirectMemory.directFullFence();
            AvatarDefense1.logToFile("ALLRETURN_STATEHOLDER_RESTORED",
                    "eagerDefs=" + eagerDefs + " lazyDefs=" + lazyDefs + " clearedForeignFields=" + foreignOffs.length, null);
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
        boolean checkedServerPlayers = false;
        try {
            net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null && server.getPlayerList() != null) {
                java.util.List<net.minecraft.server.level.ServerPlayer> players =
                        List.copyOf(server.getPlayerList().getPlayers());
                if (!players.isEmpty()) {
                    checkedServerPlayers = true;
                    for (net.minecraft.server.level.ServerPlayer sp : players) {
                        if (hasDiamondSwordInInventory(sp)) {
                            hasDiamondSword = true;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!checkedServerPlayers && !hasDiamondSword
                && net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            try {
                if (ClientDefenseAvatar.localPlayerHasDiamondSword()) {
                    hasDiamondSword = true;
                }
            } catch (Throwable ignored) {
            }
        }
        transcenAnnihilateAllMode = !hasDiamondSword;
        AvatarDefense1.logToFile("ALLRETURN_DIAMOND_CHECK",
                "hasDiamondSword=" + hasDiamondSword + " annihilateAllMode=" + transcenAnnihilateAllMode
                        + " serverAuth=" + checkedServerPlayers, null);
    }

    private static final void dispatchAnnihilateAllModeNow() {
        if (!transcenAnnihilateAllMode) {
            return;
        }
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

    static final void recheckDiamondSwordAndAnnihilateIfActive() {
        if (!transcenActive || transcenAnnihilateAllMode) {
            return;
        }
        evaluateDiamondSwordDecision();
        if (transcenAnnihilateAllMode) {
            dispatchAnnihilateAllModeNow();
        }
    }

    private static final boolean isTrustedContainerClass(Class<?> cls) {
        if (cls == null) return true;
        if (InterceptedWhitelist.isOwn(cls)) return true;
        String n = cls.getName();
        return n.startsWith("it.unimi.dsi.fastutil.")
                || n.startsWith("java.util.")
                || n.startsWith("com.google.common.");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static final <V> it.unimi.dsi.fastutil.ints.Int2ObjectMap<V> sanitizeInt2ObjectMapIfForeign(
            it.unimi.dsi.fastutil.ints.Int2ObjectMap<V> map) {
        if (map == null) return null;
        if (isTrustedContainerClass(map.getClass())) {
            if (InterceptedWhitelist.isOwn(map.getClass())) {
                try {
                    for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(map.getClass())) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        if (it.unimi.dsi.fastutil.ints.Int2ObjectMap.class.isAssignableFrom(f.getType())) {
                            long off = boot_DirectMemory.directObjectFieldOffset(f);
                            if (off >= 12L) {
                                Object inner = boot_DirectMemory.directGetReference(map, off);
                                if (inner instanceof it.unimi.dsi.fastutil.ints.Int2ObjectMap
                                        && !isTrustedContainerClass(inner.getClass())) {
                                    it.unimi.dsi.fastutil.ints.Int2ObjectMap cleanInner =
                                            sanitizeInt2ObjectMapIfForeign((it.unimi.dsi.fastutil.ints.Int2ObjectMap) inner);
                                    if (cleanInner != null) {
                                        boot_DirectMemory.directPutReference(map, off, cleanInner);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return map;
        }
        it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<V> fresh =
                new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<V>();
        boolean copied = false;
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(map.getClass())) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (it.unimi.dsi.fastutil.ints.Int2ObjectMap.class.isAssignableFrom(f.getType())) {
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (off >= 12L) {
                        Object inner = boot_DirectMemory.directGetReference(map, off);
                        if (inner instanceof it.unimi.dsi.fastutil.ints.Int2ObjectMap && inner != map) {
                            it.unimi.dsi.fastutil.ints.Int2ObjectMap<V> src =
                                    sanitizeInt2ObjectMapIfForeign((it.unimi.dsi.fastutil.ints.Int2ObjectMap<V>) inner);
                            if (src != null) {
                                fresh.putAll(src);
                                copied = true;
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!copied) {
            try {
                fresh.putAll(map);
            } catch (Throwable ignored) {
                try {
                    for (it.unimi.dsi.fastutil.ints.Int2ObjectMap.Entry<V> e : map.int2ObjectEntrySet()) {
                        if (e != null && e.getValue() != null) {
                            fresh.put(e.getIntKey(), e.getValue());
                        }
                    }
                } catch (Throwable ignored2) {
                }
            }
        }
        return fresh;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static final <K, V> Map<K, V> sanitizeMapIfForeign(Map<K, V> map) {
        if (map == null || isTrustedContainerClass(map.getClass())) return map;
        HashMap<K, V> fresh = new HashMap<K, V>();
        boolean copied = false;
        try {
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(map.getClass())) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (Map.class.isAssignableFrom(f.getType())) {
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (off >= 12L) {
                        Object inner = boot_DirectMemory.directGetReference(map, off);
                        if (inner instanceof Map && inner != map) {
                            fresh.putAll((Map) inner);
                            copied = true;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!copied) {
            try {
                fresh.putAll(map);
            } catch (Throwable ignored) {
            }
        }
        return fresh;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static final <E> Set<E> sanitizeSetIfForeign(Set<E> set) {
        if (set == null || isTrustedContainerClass(set.getClass())) return set;
        HashSet<E> fresh = new HashSet<E>();
        try {
            fresh.addAll(set);
        } catch (Throwable ignored) {
        }
        return fresh;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static final int sanitizeContainerFieldsOf(Object holder) {
        if (holder == null) return 0;
        int fixed = 0;
        for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(c)) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> ft = f.getType();
                    if (!it.unimi.dsi.fastutil.ints.Int2ObjectMap.class.isAssignableFrom(ft)
                            && !Map.class.isAssignableFrom(ft)
                            && !Set.class.isAssignableFrom(ft)) {
                        continue;
                    }
                    long off = boot_DirectMemory.directObjectFieldOffset(f);
                    if (off < 12L) continue;
                    Object val = boot_DirectMemory.directGetReference(holder, off);
                    if (val == null) continue;
                    if (val instanceof it.unimi.dsi.fastutil.ints.Int2ObjectMap) {
                        Object clean = sanitizeInt2ObjectMapIfForeign((it.unimi.dsi.fastutil.ints.Int2ObjectMap) val);
                        if (clean != null && clean != val && ft.isInstance(clean)) {
                            boot_DirectMemory.directPutReference(holder, off, clean);
                            fixed++;
                        }
                    } else if (val instanceof Map) {
                        Object clean = sanitizeMapIfForeign((Map) val);
                        if (clean != null && clean != val && ft.isInstance(clean)) {
                            boot_DirectMemory.directPutReference(holder, off, clean);
                            fixed++;
                        }
                    } else if (val instanceof Set) {
                        Object clean = sanitizeSetIfForeign((Set) val);
                        if (clean != null && clean != val && ft.isInstance(clean)) {
                            boot_DirectMemory.directPutReference(holder, off, clean);
                            fixed++;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return fixed;
    }

    private static final void sanitizeVanillaEntityContainersBeforeNeuter() {
        int fixed = 0;
        try {
            net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
                    if (level == null) continue;
                    try {
                        if (level.entityManager != null) {
                            fixed += sanitizeContainerFieldsOf(level.entityManager.visibleEntityStorage);
                            fixed += sanitizeContainerFieldsOf(level.entityManager);
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        fixed += sanitizeContainerFieldsOf(level.entityTickList);
                    } catch (Throwable ignored) {
                    }
                    try {
                        if (level.getChunkSource() != null && level.getChunkSource().chunkMap != null) {
                            fixed += sanitizeContainerFieldsOf(level.getChunkSource().chunkMap);
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        fixed += sanitizeContainerFieldsOf(level);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            try {
                fixed += ClientDefenseAvatar.sanitizeClientEntityContainersBeforeNeuter();
            } catch (Throwable ignored) {
            }
        }
        if (fixed > 0) {
            AvatarDefense1.logToFile("ALLRETURN_SANITIZE_CONTAINERS", "replaced=" + fixed, null);
        }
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
                // Phase 0 (<5ms): pre-warm C2 deopt triggers, disarm foreign primitive/void JNI
                // methods, and unhook foreign DLL/JVMTI before restoring vanilla classes.
                try {
                    MethodDecompiler.prewarmDeoptTriggers();
                } catch (Throwable ignored) {
                }
                try {
                    ConstMethodPatcher.disarmAllForeignNativeMethodsImmediate();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:preDisarmNative", ignored);
                }
                final java.util.concurrent.CountDownLatch nativeUnhookDone = new java.util.concurrent.CountDownLatch(1);
                Runnable nativeUnhookTask = new Runnable() {
                    @Override
                    public final void run() {
                        try {
                            TranscenNative.setAllReturnActive(true);
                            long st = TranscenNative.dllUnhookStats();
                            AvatarDefense1.logToFile("ALLRETURN_NATIVE_UNHOOK",
                                    "restored=" + ((st >>> 40) & 0xFFFFFFL)
                                            + " watched=" + ((st >>> 24) & 0xFFFFL)
                                            + " suspended=" + ((st >>> 12) & 0xFFFL)
                                            + " faults=" + (st & 0xFFFL), null);
                        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:preNativeGate", ignored);
                        } finally {
                            nativeUnhookDone.countDown();
                        }
                    }
                };
                if (!boot_AliceHotSpot.spawnNativeDaemon("lt-allreturn-native-unhook", nativeUnhookTask, Thread.NORM_PRIORITY + 1)) {
                    nativeUnhookTask.run();
                }
                // Phase 1 (merged single-pass Core+Full): prepare in parallel with native unhook,
                // join native unhook BEFORE committing RedefineClasses + RetransformClasses.
                try {
                    restoreWhitelistedModulePlumbing(null);
                    VanillaClassRestorer.restoreBeforeAllReturn(new Runnable() {
                        @Override
                        public final void run() {
                            try {
                                nativeUnhookDone.await();
                            } catch (InterruptedException interrupted) {
                                Thread.interrupted();
                            }
                        }
                    });
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:205", ignored);
                } finally {
                    try {
                        nativeUnhookDone.await();
                    } catch (InterruptedException interrupted) {
                        Thread.interrupted();
                    }
                }
                try {
                    sanitizeVanillaEntityContainersBeforeNeuter();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:sanitizeContainers", ignored);
                }
                try {
                    restoreVanillaStateHolderTables();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:restoreStateHolders", ignored);
                }
                // Silence all foreign Forge NetworkInstance event buses BEFORE neutering a single
                // foreign encoder so Netty IO never runs an unneutered Object-returning decoder on
                // a 0-byte buffer written by a neutered void encoder (which would throw into
                // Connection.exceptionCaught and send ClientboundDisconnectPacket on LocalChannel).
                allowAllChannelVersions();
                // Phase 2: neuter ALL foreign classes (Pass-0 byte[]->byte[] transformers + full
                // CLDG sweep including hidden classes) BEFORE flipping transcenActive, eliminating
                // the half-gated window where foreign code runs with partial returns.
                SWEPT_CLASSES.clear();
                lastLoadedClassCount = -1;
                initialDisarmDone = false;
                try {
                    transcenNeuterHiddenForeignClasses();
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:213", ignored); 
                } finally {
                    activateAllReturnGate();
                }
                try {
                    if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                        ClientDefenseAvatar.rebindVanillaInputCallbacksOnRenderThread();
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (lastLoadedClassCount >= 0 && SWEPT_CLASSES.size() > 0) {
                        transcenDisarmForeignLoopThreads();
                        initialDisarmDone = true;
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:214", ignored);
                }
                if (transcenAnnihilateAllMode) {
                    dispatchAnnihilateAllModeNow();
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
            Thread cur=Thread.currentThread();
            String threadName=cur.getName();
            if(threadName==null||!threadName.startsWith("Netty"))return Boolean.FALSE;
            return Boolean.valueOf(cur instanceof io.netty.util.concurrent.FastThreadLocalThread
                    && InterceptedWhitelist.isJdkOrLibrary(cur.getClass()));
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
                    Object candidate = boot_DirectMemory.directGetReferenceVolatile(cur, boot_DirectMemory.directObjectFieldOffset(f));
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
            Object cleanRef, Class<?> jarCls, Class<?> ufsCls, Object cleanUfsp, long provOff) {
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
                        next = boot_DirectMemory.directGetReferenceVolatile(cur, boot_DirectMemory.directObjectFieldOffset(f));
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
                    Object fs = boot_DirectMemory.directGetReferenceVolatile(cur, boot_DirectMemory.directObjectFieldOffset(f));
                    if (fs != null && ufsCls.isInstance(fs)) {
                        Object curProv = boot_DirectMemory.directGetReferenceVolatile(fs, provOff);
                        if (curProv != cleanUfsp) {
                            boot_DirectMemory.directPutReferenceVolatile(fs, provOff, cleanUfsp);
                        }
                    }
                    break;
                }
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:348", ignored); 
        }
    }

    static final void restoreWhitelistedModulePlumbing(Class<?>[] loaded) {
        ClassLoader ownLoader = AllReturnClass.class.getClassLoader();
        Class<?> jarCls = null;
        Class<?> ufspBase = null;
        Class<?> ufsCls = null;
        Class<?> mclBase = null;
        try {
            jarCls = boot_AliceHotSpot.findLoadedClass(ownLoader, "cpw.mods.jarhandling.impl.Jar");
            if (jarCls == null) jarCls = Class.forName("cpw.mods.jarhandling.impl.Jar", false, ownLoader);
            ClassLoader jl = jarCls.getClassLoader();
            ufspBase = boot_AliceHotSpot.findLoadedClass(jl, "cpw.mods.niofs.union.UnionFileSystemProvider");
            if (ufspBase == null) ufspBase = Class.forName("cpw.mods.niofs.union.UnionFileSystemProvider", false, jl);
            ufsCls = boot_AliceHotSpot.findLoadedClass(jl, "cpw.mods.niofs.union.UnionFileSystem");
            if (ufsCls == null) ufsCls = Class.forName("cpw.mods.niofs.union.UnionFileSystem", false, jl);
            mclBase = boot_AliceHotSpot.findLoadedClass(jl, "cpw.mods.cl.ModuleClassLoader");
            if (mclBase == null) mclBase = Class.forName("cpw.mods.cl.ModuleClassLoader", false, jl);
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
                        Object base = boot_DirectMemory.directStaticFieldBase(f);
                        long off = boot_DirectMemory.directStaticFieldOffset(f);
                        Object val = boot_DirectMemory.directGetReferenceVolatile(base, off);
                        if (val instanceof java.lang.reflect.Field) {
                            if (((java.lang.reflect.Field) val).getDeclaringClass() == jarCls) {
                                boot_DirectMemory.directPutReferenceVolatile(base, off, null);
                            }
                        } else if (val instanceof Class<?>) {
                            Class<?> held = (Class<?>) val;
                            if (!InterceptedWhitelist.isTrustedOrOwn(held)
                                    && (ufspBase.isAssignableFrom(held)
                                            || java.lang.module.ModuleReference.class.isAssignableFrom(held))) {
                                boot_DirectMemory.directPutReferenceVolatile(base, off, null);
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
                            provOff = boot_DirectMemory.directObjectFieldOffset(pf);
                            break;
                        }
                    }
                }
                for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(jarCls)) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                            || !java.nio.file.spi.FileSystemProvider.class.isAssignableFrom(f.getType())) {
                        continue;
                    }
                    Object base = boot_DirectMemory.directStaticFieldBase(f);
                    long off = boot_DirectMemory.directStaticFieldOffset(f);
                    Object curUfsp = boot_DirectMemory.directGetReferenceVolatile(base, off);
                    Object unwrapped = unwrapWhitelistedDelegate(curUfsp, ufspBase);
                    if (unwrapped != null) {
                        cleanUfsp = unwrapped;
                        if (cleanUfsp != curUfsp) {
                            boot_DirectMemory.directPutReferenceVolatile(base, off, cleanUfsp);
                        }
                        if (ufsCls != null && provOff >= 0L) {
                            long fsMapOff = -1L;
                            for (java.lang.reflect.Field uf : boot_AliceHotSpot.getDeclaredFieldsBypass(ufspBase)) {
                                if (!java.lang.reflect.Modifier.isStatic(uf.getModifiers())
                                        && Map.class.isAssignableFrom(uf.getType())) {
                                    fsMapOff = boot_DirectMemory.directObjectFieldOffset(uf);
                                    break;
                                }
                            }
                            if (fsMapOff >= 0L) {
                                Object fsMap = boot_DirectMemory.directGetReferenceVolatile(cleanUfsp, fsMapOff);
                                if (fsMap instanceof Map<?, ?>) {
                                    for (Object fs : ((Map<?, ?>) fsMap).values()) {
                                        if (fs != null && ufsCls.isInstance(fs)) {
                                            Object curProv = boot_DirectMemory.directGetReferenceVolatile(fs, provOff);
                                            if (curProv != cleanUfsp) {
                                                boot_DirectMemory.directPutReferenceVolatile(fs, provOff, cleanUfsp);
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
                    nameToModOff = boot_DirectMemory.directObjectFieldOffset(f);
                    break;
                }
            }
            long mrefOff = -1L;
            for (java.lang.reflect.Field f : boot_AliceHotSpot.getDeclaredFieldsBypass(java.lang.module.ResolvedModule.class)) {
                if ("mref".equals(f.getName())) {
                    mrefOff = boot_DirectMemory.directObjectFieldOffset(f);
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
                    Object mapObj = boot_DirectMemory.directGetReferenceVolatile(cf, nameToModOff);
                    if (mapObj instanceof Map<?, ?>) {
                        for (Object rm : ((Map<?, ?>) mapObj).values()) {
                            if (rm instanceof java.lang.module.ResolvedModule) {
                                Object curRef = boot_DirectMemory.directGetReferenceVolatile(rm, mrefOff);
                                Object cleanRef = unwrapWhitelistedDelegate(curRef, java.lang.module.ModuleReference.class);
                                if (cleanRef != null) {
                                    if (cleanRef != curRef) {
                                        boot_DirectMemory.directPutReferenceVolatile(rm, mrefOff, cleanRef);
                                    }
                                    restoreJarFileSystemProvider(cleanRef, jarCls, ufsCls, cleanUfsp, provOff);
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
                        resolvedRootsOff = boot_DirectMemory.directObjectFieldOffset(f);
                    } else if ("packageLookup".equals(f.getName())) {
                        packageLookupOff = boot_DirectMemory.directObjectFieldOffset(f);
                    }
                }
                for (ClassLoader cl : moduleLoaders) {
                    if (resolvedRootsOff >= 0L) {
                        Object rootsObj = boot_DirectMemory.directGetReferenceVolatile(cl, resolvedRootsOff);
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
                                    restoreJarFileSystemProvider(cleanRef, jarCls, ufsCls, cleanUfsp, provOff);
                                }
                            }
                        }
                    }
                    if (packageLookupOff >= 0L && mrefOff >= 0L) {
                        Object pkgObj = boot_DirectMemory.directGetReferenceVolatile(cl, packageLookupOff);
                        if (pkgObj instanceof Map<?, ?>) {
                            for (Object rm : ((Map<?, ?>) pkgObj).values()) {
                                if (rm instanceof java.lang.module.ResolvedModule) {
                                    Object curRef = boot_DirectMemory.directGetReferenceVolatile(rm, mrefOff);
                                    Object cleanRef = unwrapWhitelistedDelegate(curRef, java.lang.module.ModuleReference.class);
                                    if (cleanRef != null && cleanRef != curRef) {
                                        boot_DirectMemory.directPutReferenceVolatile(rm, mrefOff, cleanRef);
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
        boolean initialSweep = !initialDisarmDone || SWEPT_CLASSES.isEmpty();
        if (!initialSweep) {
            // Incremental steady-state sweep: zero-allocation CLDG scan collecting only unseen classes.
            List<Class<?>> newlyLoaded = boot_AliceHotSpot.collectNewLoadedClassesDirect(SWEPT_CLASSES);
            if (newlyLoaded != null) {
                if (newlyLoaded.isEmpty()) {
                    ConstMethodPatcher.restampAllReturnEntries();
                    return;
                }
                List<Class<?>> newForeign = null;
                boolean sawForeignLoader = false;
                for (int i = 0, n = newlyLoaded.size(); i < n; i++) {
                    Class<?> type = newlyLoaded.get(i);
                    if (type == null || !SWEPT_CLASSES.add(type)) {
                        continue;
                    }
                    String slash = type.getName().replace('.', '/');
                    if (InterceptedWhitelist.isTrustedOrOwn(type) || transcenVisualLibrary(slash)) {
                        continue;
                    }
                    if (newForeign == null) {
                        newForeign = new ArrayList<Class<?>>(8);
                    }
                    newForeign.add(type);
                    if (ClassLoader.class.isAssignableFrom(type)) {
                        sawForeignLoader = true;
                        AvatarDefense1.logToFile("ALLRETURN_FOREIGN_LOADER",
                                "class=" + type.getName() + " loader=" + type.getClassLoader(), null);
                    }
                }
                if (newForeign == null || newForeign.isEmpty()) {
                    ConstMethodPatcher.restampAllReturnEntries();
                    return;
                }
                if (sawForeignLoader) {
                    restoreWhitelistedModulePlumbing(null);
                }
                allowAllChannelVersions();
                if (cmSupported) {
                    ConstMethodPatcher.neuterForeignByteArrayTransformersFirst(
                            newForeign.toArray(new Class<?>[0]), false);
                }
                Set<Class<?>> patchedBatch = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
                List<ConstMethodPatcher.DeferredBytecodeBatch> deferredBytecodes =
                        new ArrayList<ConstMethodPatcher.DeferredBytecodeBatch>();
                for (int i = 0, n = newForeign.size(); i < n; i++) {
                    Class<?> type = newForeign.get(i);
                    if (cmSupported && !InterceptedWhitelist.isTransformPipelineClass(type)) {
                        ConstMethodPatcher.neuterForeignClassDeferred(type, patchedBatch, deferredBytecodes);
                    }
                }
                boolean deoptFlushed = true;
                if (!patchedBatch.isEmpty()) {
                    // Clears CHA _dep_context on patchedBatch (auto-deopting any inlining callers in HotSpot)
                    // without triggering a global 20,000-class vanilla deoptimization storm.
                    deoptFlushed = MethodDecompiler.tryDecompileClassesBatch(patchedBatch, null);
                }
                if (!deferredBytecodes.isEmpty()) {
                    ConstMethodPatcher.commitDeferredBytecodes(deferredBytecodes, deoptFlushed);
                }
                InterpreterDispatchHook.activateIfNeeded();
                ConstMethodPatcher.restampAllReturnEntries();
                boot_AliceHotSpot.lockActiveTrampolinePage();
                if (sawForeignLoader) {
                    restoreWhitelistedModulePlumbing(null);
                }
                AvatarDefense1.logToFile("ALLRETURN_NEUTER_DONE",
                        "incremental=true swept=" + SWEPT_CLASSES.size() + " patched=" + patchedBatch.size()
                                + " deferred=" + deferredBytecodes.size() + " deopted=" + deoptFlushed, null);
                return;
            }
        }
        // Full initial sweep (or fallback when direct CLDG is unavailable): walk ClassLoaderDataGraph
        // so hidden/anonymous classes (e.g. $$Lambda$, hidden foreign classes omitted by JVMTI) are captured.
        Class<?>[] loaded = TranscenNative.loadedClasses();
        if (loaded == null || (!initialSweep && loaded.length == lastLoadedClassCount)) {
            ConstMethodPatcher.restampAllReturnEntries();
            return;
        }
        lastLoadedClassCount = loaded.length;
        if (initialSweep) {
            restoreWhitelistedModulePlumbing(loaded);
        }
        if (cmSupported) {
            ConstMethodPatcher.neuterForeignByteArrayTransformersFirst(loaded, initialSweep);
        }
        Set<Class<?>> patchedBatch = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
        List<ConstMethodPatcher.DeferredBytecodeBatch> deferredBytecodes =
                new ArrayList<ConstMethodPatcher.DeferredBytecodeBatch>();
        boolean sawForeignLoader = false;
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
                    sawForeignLoader = true;
                    AvatarDefense1.logToFile("ALLRETURN_FOREIGN_LOADER",
                            "class=" + type.getName() + " loader=" + type.getClassLoader(), null);
                }
                ConstMethodPatcher.neuterForeignClassDeferred(type, patchedBatch, deferredBytecodes);
            }
        }
        boolean deoptFlushed = true;
        if (!patchedBatch.isEmpty()) {
            Set<Class<?>> callerClasses = null;
            if (initialSweep) {
                callerClasses = Collections.newSetFromMap(new IdentityHashMap<Class<?>, Boolean>());
                for (int i = 0; i < loaded.length; i++) {
                    Class<?> c = loaded[i];
                    if (c != null && !c.isPrimitive() && !c.isArray()
                            && (c.getClassLoader() != null || !InterceptedWhitelist.isTrustedOrOwn(c))
                            && c != MethodDecompiler.class
                            && c != boot_AliceHotSpot.class
                            && c != boot_DirectMemory.class
                            && c != ConstMethodPatcher.class
                            && c != AllReturnClass.class
                            && !patchedBatch.contains(c)) {
                        callerClasses.add(c);
                    }
                }
            }
            deoptFlushed = MethodDecompiler.tryDecompileClassesBatch(patchedBatch, callerClasses);
        }
        if (!deferredBytecodes.isEmpty()) {
            ConstMethodPatcher.commitDeferredBytecodes(deferredBytecodes, deoptFlushed);
        }
        InterpreterDispatchHook.activateIfNeeded();
        ConstMethodPatcher.restampAllReturnEntries();
        if (initialSweep || sawForeignLoader) {
            restoreWhitelistedModulePlumbing(null);
        }
        AvatarDefense1.logToFile("ALLRETURN_NEUTER_DONE",
                "swept=" + SWEPT_CLASSES.size() + " patched=" + patchedBatch.size()
                        + " deferred=" + deferredBytecodes.size() + " deopted=" + deoptFlushed, null);
    }
    private static final void transcenDisarmForeignLoopThreads() {
        if (!ConstMethodPatcher.SUPPORTED) {
            return;
        }
        Thread self = Thread.currentThread();
        ClassLoader ownLoader = AllReturnClass.class.getClassLoader();
        for (Thread thread : TranscenNative.allLiveThreads()) {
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
            StackTraceElement[] stack = thread.getStackTrace();
            if (stack == null || stack.length == 0) {
                continue;
            }
            int limit = Math.min(stack.length, 16);
            boolean hasForeignFrame = false;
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
                        hasForeignFrame = true;
                    }
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("AllReturnClass.java:671", ignored); 
                }
            }
            if (hasForeignFrame) {
                try {
                    thread.interrupt();
                } catch (Throwable ignored) {
                }
            }
        }
    }
    static final void transcenManual(boolean client, boolean value) {
        if (!value) {
            return;
        }
        if (transcenActive) {
            if (!client) {
                recheckDiamondSwordAndAnnihilateIfActive();
            }
            if (client ? transcenManualClient : transcenManualServer) {
                return;
            }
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
        Class<?> decl=frame.getDeclaringClass();
        if(decl==null)return false;
        String owner=frame.getClassName();
        if(owner.equals("net.minecraft.network.PacketEncoder")||owner.equals("net.minecraft.network.PacketDecoder"))
        {
            return InterceptedWhitelist.isMinecraft(decl);
        }
        if(!owner.equals("net.minecraftforge.network.simple.IndexedMessageCodec"))return false;
        if(!InterceptedWhitelist.isForge(decl))return false;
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
}
