package net.minecraft.alice;

import net.minecraft.alice.log.Logger;
import net.minecraft.alice.util.DebugUtil;
import net.minecraft.alice.util.ReflectionUtil;
import net.minecraft.alice.util.Unsafe;
import sun.jvm.hotspot.HotSpotAgent;
import sun.jvm.hotspot.debugger.Debugger;
import sun.jvm.hotspot.debugger.JVMDebugger;
import sun.jvm.hotspot.types.TypeDataBase;

import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;

public final class HSDB {
    public static final HotSpotAgent agent;
    public static final TypeDataBase typeDataBase;
    public static final Debugger debugger;

    static {
        System.setProperty("sun.jvm.hotspot.runtime.VM.disableVersionCheck", "true");
        try {
            Logger.debug(Logger.MAIN, "hotspot agent's class is loaded by: " + sun.jvm.hotspot.HSDB.class.getClassLoader());
            sun.jvm.hotspot.HSDB hsdbInstance = Unsafe.allocateInstance(sun.jvm.hotspot.HSDB.class);
            agent = new HotSpotAgent();
            if (Platform.jigsaw) {
                VarHandle vh = ReflectionUtil.findVarHandle(sun.jvm.hotspot.HSDB.class, "agent", HotSpotAgent.class);
                vh.set(hsdbInstance, agent);
            } else {
                Field f = ReflectionUtil.getField(sun.jvm.hotspot.HSDB.class, "agent");
                Unsafe.putObject(hsdbInstance, Unsafe.objectFieldOffset(f), agent);
            }
            agent.attach(0);
            if (Platform.jigsaw) {
                VarHandle vh = ReflectionUtil.findVarHandle(HotSpotAgent.class, "debugger", JVMDebugger.class);
                debugger = (Debugger) vh.get(agent);
            } else {
                Field f = ReflectionUtil.getField(HotSpotAgent.class, "debugger");
                debugger = Unsafe.getObject(agent, Unsafe.objectFieldOffset(f));
            }
            typeDataBase = agent.getTypeDataBase();
        } catch (Throwable e) {
            DebugUtil.printThrowableFully(e);
            throw new RuntimeException(e);
        }
    }

    private static final long KLASS_JAVA_MIRROR_OFFSET = typeDataBase.lookupType("Klass").getField("_java_mirror").getOffset();
    private static final sun.jvm.hotspot.types.AddressField CLDG_HEAD_FIELD;
    private static final long CLDG_HEAD_STATIC_ADDR;
    private static final long CLD_NEXT_OFFSET;
    private static final long CLD_KLASSES_OFFSET;
    private static final long CLD_UNLOADING_OFFSET;
    private static final long KLASS_NEXT_LINK_OFFSET;
    private static final long KLASS_LAYOUT_HELPER_OFFSET;
    private static final long IK_INIT_STATE_OFFSET;
    private static final int IK_STATE_LOADED;
    private static final boolean DIRECT_CLDG_READY;
    private static volatile int lastLoadedCount = 4096;

    static {
        sun.jvm.hotspot.types.AddressField headField = null;
        long headStaticAddr = 0L;
        long cldNext = -1L;
        long cldKlasses = -1L;
        long cldUnloading = -1L;
        long klassNextLink = -1L;
        long klassLayoutHelper = -1L;
        long ikInitState = -1L;
        int ikStateLoaded = 1;
        boolean directReady = false;
        try {
            sun.jvm.hotspot.types.Type cldgType = typeDataBase.lookupType("ClassLoaderDataGraph");
            headField = cldgType.getAddressField("_head");
            try {
                sun.jvm.hotspot.debugger.Address staticAddr = headField.getStaticFieldAddress();
                if (staticAddr != null) {
                    headStaticAddr = net.minecraft.alice.util.Converter.getAddressValue(staticAddr);
                }
            } catch (Throwable ignored) {
            }
            sun.jvm.hotspot.types.Type cldType = typeDataBase.lookupType("ClassLoaderData");
            cldNext = cldType.getField("_next").getOffset();
            cldKlasses = cldType.getField("_klasses").getOffset();
            try {
                sun.jvm.hotspot.types.Field unloadingField = cldType.getField("_unloading");
                if (unloadingField != null) {
                    cldUnloading = unloadingField.getOffset();
                }
            } catch (Throwable ignored) {
            }
            sun.jvm.hotspot.types.Type klassType = typeDataBase.lookupType("Klass");
            klassNextLink = klassType.getField("_next_link").getOffset();
            klassLayoutHelper = klassType.getField("_layout_helper").getOffset();
            sun.jvm.hotspot.types.Type ikType = typeDataBase.lookupType("InstanceKlass");
            ikInitState = ikType.getField("_init_state").getOffset();
            ikStateLoaded = typeDataBase.lookupIntConstant("InstanceKlass::loaded").intValue();
            directReady = headField != null && cldNext >= 0L && cldKlasses >= 0L
                    && klassNextLink >= 0L && klassLayoutHelper >= 0L && ikInitState >= 0L;
        } catch (Throwable ignored) {
        }
        CLDG_HEAD_FIELD = headField;
        CLDG_HEAD_STATIC_ADDR = headStaticAddr;
        CLD_NEXT_OFFSET = cldNext;
        CLD_KLASSES_OFFSET = cldKlasses;
        CLD_UNLOADING_OFFSET = cldUnloading;
        KLASS_NEXT_LINK_OFFSET = klassNextLink;
        KLASS_LAYOUT_HELPER_OFFSET = klassLayoutHelper;
        IK_INIT_STATE_OFFSET = ikInitState;
        IK_STATE_LOADED = ikStateLoaded;
        DIRECT_CLDG_READY = directReady;
    }

    private static final boolean isDirectCldgReady() {
        return DIRECT_CLDG_READY;
    }

    public static final Class<?>[] getLoadedClasses() {
        int cap = Math.max(4096, lastLoadedCount + 1024);
        final java.util.List<Class<?>> result = new java.util.ArrayList<Class<?>>(cap);
        if (DIRECT_CLDG_READY) {
            try {
                long cld = CLDG_HEAD_STATIC_ADDR != 0L
                        ? Unsafe.getLong(CLDG_HEAD_STATIC_ADDR)
                        : net.minecraft.alice.util.Converter.getAddressValue(CLDG_HEAD_FIELD.getValue());
                int cldGuard = 0;
                while (cld != 0L && ++cldGuard < 262144) {
                    long nextCld = Unsafe.getLong(cld + CLD_NEXT_OFFSET);
                    boolean unloading = CLD_UNLOADING_OFFSET >= 0L && Unsafe.getByte(cld + CLD_UNLOADING_OFFSET) != 0;
                    if (!unloading) {
                        long klass = Unsafe.getLong(cld + CLD_KLASSES_OFFSET);
                        int klassGuard = 0;
                        while (klass != 0L && ++klassGuard < 2097152) {
                            long nextKlass = Unsafe.getLong(klass + KLASS_NEXT_LINK_OFFSET);
                            // Match HotSpot ClassLoaderData::loaded_classes_do: skip allocated-only / scratch InstanceKlasses.
                            int layoutHelper = Unsafe.getInt(klass + KLASS_LAYOUT_HELPER_OFFSET);
                            if (layoutHelper >= 0) {
                                int initState = Unsafe.getByte(klass + IK_INIT_STATE_OFFSET) & 0xFF;
                                if (initState < IK_STATE_LOADED) {
                                    klass = nextKlass;
                                    continue;
                                }
                            }
                            long oopPtr = Unsafe.getLong(klass + KLASS_JAVA_MIRROR_OFFSET);
                            if (oopPtr != 0L) {
                                Object obj = net.minecraft.alice.util.MemoryUtil.getObjectFromOopHandle(oopPtr);
                                if (obj instanceof Class<?>) {
                                    result.add((Class<?>) obj);
                                }
                            }
                            klass = nextKlass;
                        }
                    }
                    cld = nextCld;
                }
                if (!result.isEmpty()) {
                    lastLoadedCount = result.size();
                    return result.toArray(new Class<?>[0]);
                }
            } catch (Throwable ignored) {
                result.clear();
            }
        }
        sun.jvm.hotspot.runtime.VM.getVM().getClassLoaderDataGraph().classesDo(new sun.jvm.hotspot.classfile.ClassLoaderDataGraph.ClassVisitor() {
            @Override
            public final void visit(sun.jvm.hotspot.oops.Klass klass) {
                if (klass == null) {
                    return;
                }
                try {
                    long klassAddr = net.minecraft.alice.util.Converter.getAddressValue(klass.getAddress());
                    if (klassAddr == 0L) {
                        return;
                    }
                    long oopPtr = Unsafe.getLong(klassAddr + KLASS_JAVA_MIRROR_OFFSET);
                    Object obj = net.minecraft.alice.util.MemoryUtil.getObjectFromOopHandle(oopPtr);
                    if (obj instanceof Class<?>) {
                        result.add((Class<?>) obj);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
        if (!result.isEmpty()) {
            lastLoadedCount = result.size();
        }
        return result.toArray(new Class<?>[0]);
    }
}
