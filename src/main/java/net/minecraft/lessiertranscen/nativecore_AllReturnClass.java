package net.minecraft.lessiertranscen;

import java.nio.file.*;
import java.net.URL;
import java.util.*;
import net.minecraftforge.fml.ModList;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reversible primitive/void early returns, installed only by our existing CFLH. */
public final class nativecore_AllReturnClass
{
    public static volatile boolean transcenActive;
    public static volatile boolean transcenServer,transcenManualServer;
    private static volatile boolean transcenClient,transcenAutomaticServer,transcenAutomaticClient,transcenManualClient;
    private static volatile Set<String> transcenClasses=Set.of();
    private static final Set<String> TRANSCEN_STARTUP_TYPES=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final StackWalker TRANSCEN_STACK=StackWalker.getInstance();
    private static final Set<String> TRANSCEN_LIFECYCLE=Set.of(
        "getHealth","m_21223_","getMaxHealth","m_21233_","isAlive","m_6084_","isDeadOrDying","m_21224_",
        "hurt","m_6469_","setHealth","m_21153_","heal","m_5634_","die","m_6667_",
        "remove","m_142687_","setRemoved","m_142467_","isRemoved","m_213877_","discard","m_146870_",
        "removeAfterChangingDimensions","m_6089_","despawn","tick","m_8119_","baseTick","m_6153_","tickServer","m_5705_",
        "defineSynchedData","m_8097_","renderLevel","m_109599_");
    private static final String[] PICTURE_PACKAGES =
    {
            "/renderer/", "/model/", "/client/render", "/client/model",
            "/client/gui/", "/client/hud/", "/client/overlay/", "/hud/", "/gui/",
            "/overlay/", "/sky/", "/screen/",
    };
    private static final String[] PICTURE_TYPES =
    {
            "Render", "Model", "Layer", "Hud", "Gui", "Overlay", "Screen", "Sky",
            "HUD", "GUI", "SKY",
    };
    private static final String TRANSCEN_OWNER="net/minecraft/lessiertranscen/nativecore_AllReturnClass";
    private static final String BOOT_GATE_OWNER="jdk/internal/misc/LtGate";
    private static final String BOOT_GATE_METHOD="allReturnBlocked";
    private static final boolean BOOT_GATE_READY;
    private static final java.lang.invoke.MethodHandle BOOT_GATE_SET_ACTIVE;

    static
    {
        boolean ready=false;
        java.lang.invoke.MethodHandle setActive=null;
        try
        {
            net.minecraft.lessiertranscen.boot_Boot2.exportBootGatePackageToAll();
            Class<?> gateClass=Class.forName("jdk.internal.misc.LtGate",false,null);
            java.lang.invoke.MethodHandles.Lookup trusted=net.minecraft.lessiertranscen.boot_AliceHotSpot.trustedLookup();
            setActive=trusted.findStatic(gateClass,"setAllReturnActive",java.lang.invoke.MethodType.methodType(void.class,boolean.class));
            java.lang.invoke.MethodHandle setGate=trusted.findStatic(gateClass,"setAllReturnGate",java.lang.invoke.MethodType.methodType(void.class,java.util.function.BooleanSupplier.class));
            setGate.invokeExact((java.util.function.BooleanSupplier)new java.util.function.BooleanSupplier()
            {
                @Override
                public final boolean getAsBoolean()
                {
                    return nativecore_AllReturnClass.transcenBlocked();
                }
            });
            setActive.invokeExact(transcenActive);
            ready=true;
        }catch(Throwable ignored)
        {
        }
        BOOT_GATE_READY=ready;
        BOOT_GATE_SET_ACTIVE=setActive;
    }

    private static final void syncBootGate(boolean active)
    {
        if(BOOT_GATE_SET_ACTIVE!=null)
        {
            try
            {
                BOOT_GATE_SET_ACTIVE.invokeExact(active);
            }catch(Throwable ignored)
            {
            }
        }
    }

    private nativecore_AllReturnClass()
    {}
    /** Explicitly authorized GeckoLib compatibility: animation/model library, not mod entities. */
    static final boolean transcenVisualLibrary(String name)
    {
        return name!=null&&(name.startsWith("software/bernie/geckolib/")||name.startsWith("software.bernie.geckolib."));
    }
    /** Startup/service-layer transformers cannot link game-layer handlers. */
    static final boolean transcenGameLoader(ClassLoader loader)
    {
        for(ClassLoader current=loader;current!=null;current=current.getParent())if(current==nativecore_AllReturnClass.class.getClassLoader())return true;
        return false;
    }
    private static final boolean transcenStartupApi(Class<?> type)
    {
        if(type.getClassLoader()==null)return false;
        if(nativecore_InterceptedWhitelist.isMinecraft(type)||nativecore_InterceptedWhitelist.isForge(type)||nativecore_InterceptedWhitelist.isOwn(type))return false;
        Module module=type.getModule();if(!module.isNamed()&&transcenGameLoader(type.getClassLoader()))return false;
        if(module.isNamed()&&module.getLayer()==ModuleLayer.boot())return false;
        return module.getLayer()!=nativecore_AllReturnClass.class.getModule().getLayer();
    }
    private static final boolean transcenRuntimeType(Class<?> type)
    {
        if(!transcenGameLoader(type.getClassLoader())||transcenStartupApi(type))return false;
        for(Class<?> parent=type.getSuperclass();parent!=null;parent=parent.getSuperclass())if(transcenStartupApi(parent))return false;
        for(Class<?> api:type.getInterfaces())if(transcenStartupApi(api))return false;
        return true;
    }
    private static final void transcenStartupType(String name)
    {TRANSCEN_STARTUP_TYPES.add(name);}
    private static final Object TRANSCEN_SWITCH=new Object();
    private static final void transcenRefreshSwitch()
    {
        transcenServer=transcenServer||transcenAutomaticServer||transcenManualServer;
        transcenClient=transcenClient||transcenAutomaticClient||transcenManualClient;
        boolean nextActive=transcenActive||transcenServer||transcenClient;
        boolean changed=transcenActive!=nextActive;
        transcenActive=nextActive;
        syncBootGate(nextActive);
        if(changed&&nextActive)
        {
            try
            {nativecore_TranscenNative.setAllReturnActive(true);}catch(Throwable ignored)
            {}
            SWEPT_CLASSES.clear();
            lastLoadedClassCount=-1;
            // Run heavy class/vtable/thread sweep strictly asynchronously so Server/Render threads never stall.
            transcenEnsureHiddenSweeper();
        }
    }
    private static final java.util.concurrent.atomic.AtomicBoolean HIDDEN_SWEEPER_STARTED=new java.util.concurrent.atomic.AtomicBoolean();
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
        net.minecraft.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("lt-hidden-sweep",new Runnable()
        {
            @Override
            public final void run()
            {
                boolean firstPass=true;
                while(true)
                {
                    try
                    {
                        if(!firstPass)Thread.sleep(3000L);
                        firstPass=false;
                        if(!transcenActive)continue;
                        transcenNeuterHiddenForeignClasses();
                        if(lastLoadedClassCount>=0&&SWEPT_CLASSES.size()>0)
                        {
                            // Disarm foreign loop threads once on activation, not repeatedly.
                            transcenDisarmForeignLoopThreads();
                            break;
                        }
                    }catch(InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    }catch(Throwable ignored)
                    {}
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
                    {}
                }
            }
        },Thread.MIN_PRIORITY);
    }
    private static final void transcenNeuterHiddenForeignClasses()
    {
        boolean cmSupported=nativecore_ConstMethodPatcher.SUPPORTED;
        boolean vtSupported=nativecore_ConstMethodPatcher.VTABLE_SUPPORTED;
        Class<?>[] loaded=nativecore_TranscenNative.loadedClasses();
        if(loaded==null||loaded.length==lastLoadedClassCount)return;
        lastLoadedClassCount=loaded.length;
        List<Class<?>> vtablePatched=new ArrayList<>();
        for(Class<?> type:loaded)
        {
            if(type==null||!SWEPT_CLASSES.add(type))continue;
            String slash=type.getName().replace('.','/');
            if(nativecore_InterceptedWhitelist.isTrustedOrOwn(type)||transcenVisualLibrary(slash))continue;
            if(type.isHidden())
            {
                if(transcenRuntimeType(type)&&cmSupported)
                {
                    nativecore_ConstMethodPatcher.neuterForeignClass(type);
                }
            }else if(nativecore_InterceptedWhitelist.isForeign(type)&&!picture(slash))
            {
                if(!nativecore_TranscenNative.isModifiable(type))
                {
                    if(transcenRuntimeType(type)&&cmSupported)nativecore_ConstMethodPatcher.neuterForeignClass(type);
                }else if(vtSupported&&nativecore_ConstMethodPatcher.neuterForeignVtableObjects(type,true)>0)
                {
                    vtablePatched.add(type);
                }
            }
        }
        if(!vtablePatched.isEmpty())
        {
            nativecore_MethodDecompiler.tryDecompileClassesBatch(vtablePatched,false);
        }
    }
    private static final void transcenDisarmForeignLoopThreads()
    {
        if(!nativecore_ConstMethodPatcher.SUPPORTED)return;
        Thread self=Thread.currentThread();
        for(Map.Entry<Thread,StackTraceElement[]> entry:Thread.getAllStackTraces().entrySet())
        {
            Thread thread=entry.getKey();
            if(thread==null||thread==self||!thread.isAlive())continue;
            String threadName=thread.getName();
            if(threadName==null||threadName.equals("Render thread")||threadName.equals("Server thread")
                    ||threadName.startsWith("Worker-")||threadName.startsWith("IO-Worker")
                    ||threadName.startsWith("Netty")||threadName.startsWith("ForkJoinPool")
                    ||threadName.startsWith("lt-")||threadName.startsWith("LessierTranscen"))continue;
            StackTraceElement[] stack=entry.getValue();
            if(stack==null||stack.length==0)continue;
            int limit=Math.min(stack.length,16);
            for(int i=0;i<limit;i++)
            {
                String className=stack[i].getClassName();
                if(className==null)continue;
                String internal=className.replace('.','/');
                if(!transcenForeign(internal))continue;
                try
                {
                    Class<?> targetClass=Class.forName(className,false,nativecore_AllReturnClass.class.getClassLoader());
                    nativecore_ConstMethodPatcher.neuterForeignClass(targetClass);
                }catch(Throwable ignored)
                {}
            }
        }
    }
    public static final void transcenManual(boolean client,boolean value)
    {if(value){nativecore_TranscenPatch.transcenAwait();nativecore_VanillaClassRestorer.restoreBeforeAllReturn();}boolean changed;synchronized(TRANSCEN_SWITCH)
    {changed=(client?transcenManualClient:transcenManualServer)!=value;if(client)transcenManualClient=value;else transcenManualServer=value;transcenRefreshSwitch();}if(changed)nativecore_AvatarDefense1.transcenEvent("ALLRETURN_MANUAL","client="+client+" enabled="+value);}
    static final void transcenClockSwitch(boolean value)
    {if(value)nativecore_VanillaClassRestorer.restoreBeforeAllReturn();synchronized(TRANSCEN_SWITCH)
    {transcenAutomaticServer=value;transcenRefreshSwitch();}}
    public static final void transcenSet(boolean client,boolean value)
    {
        if(!client&&value)
        {nativecore_EventDivinePossesionLauncherClass.transcenRequestAll(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(),"activation_request");return;}
        if(value){nativecore_TranscenPatch.transcenAwait();nativecore_VanillaClassRestorer.restoreBeforeAllReturn();}
        if((client?transcenAutomaticClient:transcenAutomaticServer)!=value)nativecore_AvatarDefense1.transcenEvent("ALLRETURN_STATE","client="+client+" automatic="+value);
        synchronized(TRANSCEN_SWITCH)
        {if(client)transcenAutomaticClient=value;else
        {transcenAutomaticServer=value;if(!value)transcenManualServer=false;}transcenRefreshSwitch();}
    }
    static final void transcenPrepare()
    {
        transcenClasses=nativecore_InterceptedWhitelist.indexModList();
        Class<?>[] loaded=nativecore_TranscenNative.loadedClasses();if(loaded==null)throw new IllegalStateException("Cannot enumerate classes during mandatory ownership indexing");
        for(Class<?> type:loaded)if(transcenStartupApi(type))TRANSCEN_STARTUP_TYPES.add(type.getName().replace('.','/'));
    }
    public static final boolean transcenForeign(String name)
    {
        if(transcenVisualLibrary(name))return false;
        return nativecore_InterceptedWhitelist.isForeignByIndex(name);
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
        if (nativecore_InterceptedWhitelist.isTransformPipelineType(node.name)
                || nativecore_InterceptedWhitelist.isTransformPipelineType(node.superName))
        {
            return true;
        }
        if (node.interfaces != null)
        {
            for (String iface : node.interfaces)
            {
                if (nativecore_InterceptedWhitelist.isTransformPipelineType(iface))
                {
                    return true;
                }
            }
        }
        if (node.superName != null && !"java/lang/Object".equals(node.superName) && loader != null)
        {
            Class<?> superCls = net.minecraft.lessiertranscen.boot_AliceHotSpot.findLoadedClass(loader, node.superName.replace('/', '.'));
            if (superCls != null && nativecore_InterceptedWhitelist.isTransformPipelineClass(superCls))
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
        if (nativecore_InterceptedWhitelist.isNonGameLayerLoader(loader))
        {
            return false;
        }
        if (!BOOT_GATE_READY && !transcenGameLoader(loader))
        {
            return false;
        }
        if (isTransformPipelineNode(node, loader))
        {
            nativecore_AvatarDefense1.transcenDetail("ALLRETURN_SKIP_PIPELINE", "class=" + node.name);
            return false;
        }
        if (nativecore_InterceptedWhitelist.isOwnResource(loader, node.name) || isPicture(node) || !nativecore_InterceptedWhitelist.isForeignResource(loader, node.name))
        {
            nativecore_AvatarDefense1.transcenDetail("ALLRETURN_SKIP","class="+node.name+" own="+nativecore_InterceptedWhitelist.isOwnResource(loader, node.name)+" picture="+isPicture(node));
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
        nativecore_AvatarDefense1.transcenDetail("ALLRETURN_GUARD","class="+node.name+" changed="+changed+" channel="+channel);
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
            if (nativecore_ConstMethodPatcher.isSafeEntityGetter(method.name)) return false;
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
        Class<?> superCls = net.minecraft.lessiertranscen.boot_AliceHotSpot.findLoadedClass(loader, superInternal.replace('/', '.'));
        if (superCls == null || superCls.isInterface())
        {
            return false;
        }
        String subPkg = packageOf(subInternal);
        for (Class<?> cur = superCls; cur != null && cur != Object.class; cur = cur.getSuperclass())
        {
            long methodPtr = net.minecraft.lessiertranscen.boot_AliceHotSpot.findMethod(cur, name, desc);
            if (methodPtr == 0L) continue;
            int acc = net.minecraft.lessiertranscen.boot_AliceHotSpot.getMethodAccessFlags(methodPtr);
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

    private static final boolean isPicture(ClassNode node)
    {
        if (picture(node.name) || picture(node.superName))
        {
            return true;
        }
        if (node.interfaces != null)
        {
            for (String each : node.interfaces)
            {
                if (picture(each))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static final boolean picture(String internalName)
    {
        if (internalName == null)
        {
            return false;
        }
        String lower = internalName.toLowerCase(java.util.Locale.ENGLISH);
        for (String part : PICTURE_PACKAGES)
        {
            if (lower.contains(part))
            {
                return true;
            }
        }
        int slash = internalName.lastIndexOf('/');
        String simple = slash < 0 ? internalName : internalName.substring(slash + 1);
        for (String type : PICTURE_TYPES)
        {
            if (simple.startsWith(type) || simple.contains(type))
            {
                return true;
            }
        }
        return simple.endsWith("Renderer");
    }

    private static final boolean transcenPicture(String name)
    {return name!=null&&(name.startsWith("net/minecraft/client/")||name.startsWith("com/mojang/blaze3d/"));}
}
