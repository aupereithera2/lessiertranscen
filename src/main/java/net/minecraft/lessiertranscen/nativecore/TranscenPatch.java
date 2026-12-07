package net.minecraft.lessiertranscen.nativecore;
import net.minecraft.lessiertranscen.entity.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import net.minecraft.world.entity.*;

/** MC health/death contracts and the separately switchable CFLH allReturn. */
public final class TranscenPatch
{
    private static volatile boolean transcenInstalled;
    private record TranscenClassKey(ClassLoader loader,String name)
    {}
    private static final Set<TranscenClassKey> TRANSCEN_SEEN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.CompletableFuture<Void> TRANSCEN_BOOT=new java.util.concurrent.CompletableFuture<>();
    public static final void transcenAwait()
    {
        try
        {TRANSCEN_BOOT.join();}catch(Throwable failure)
        {AvatarDefense1.transcenFatal("await mandatory defense readiness",failure);}
    }
    private static final Set<Class<?>> TRANSCEN_READY=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Set<Class<?>> TRANSCEN_SKIP_RETRANSFORM=Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private TranscenPatch()
    {}
    public static final synchronized void transcenStart()
    {
        if(transcenInstalled)return;
        try
        {
        AvatarDefense1.transcenOpen();AvatarDefense1.transcenPhase("INDEXING");
        // Resolve ASM and handler classes before enabling the recursive VM class-load callback.
        new ClassNode();new ClassWriter(0);new InsnList();AllReturnClass.transcenPrepare();Class.forName("net.minecraft.lessiertranscen.boot.KlassptrAvatarClass");Class.forName("net.minecraft.lessiertranscen.boot.UnsafeInterceptor");Class.forName("net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarKillselfClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarEntityGetterClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarLevelDefenseClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarEntityDefenseClass");Class.forName("net.minecraft.lessiertranscen.entity.AvatarLevelDefenseClass");Class.forName("net.minecraft.lessiertranscen.entity.TranscenAuthority");Class.forName("net.minecraft.lessiertranscen.nativecore.TranscenProvenance");Class.forName("net.minecraft.lessiertranscen.nativecore.HealthFieldAnalyser");
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(TranscenNative.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(TranscenHolderProtect.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(AvatarRessurectClass.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(AvatarEntityDefenseClass.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(net.minecraft.lessiertranscen.boot.UnsafeInterceptor.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(AvatarEntityDefenseClass.class);
        net.minecraft.lessiertranscen.boot.KlassptrAvatarClass.protectClassMetadata(AvatarLevelDefenseClass.class);
        TranscenFrameRepair.transcenWarm();FirstProtect.transcenWarm();
        if(!TranscenNative.install(TranscenPatch.class))throw new IllegalStateException("Native class-load health protection unavailable");
        transcenInstalled=true;AvatarDefense1.transcenPhase("NATIVE_INSTALLED");transcenRequired(Entity.class);transcenEnsure(net.minecraft.world.entity.monster.Zombie.class);transcenEnsure(LivingEntity.class);transcenRequired(net.minecraft.network.syncher.SynchedEntityData.class);transcenRequired(net.minecraft.world.level.entity.EntityTickList.class);
        HealthClampAgent.startJvmtiSweep();
        final Class<?>[] loaded=TranscenNative.loadedClasses();
        if(loaded==null)throw new IllegalStateException("JVMTI loaded-class enumeration failed");
        transcenVerifyOwnLoaded(loaded);
        AvatarDefense1.transcenEvent("LOADED_CLASSES","count="+loaded.length);
        for(Class<?> type:loaded)
        {String name=type.getName();if(name.equals("net.minecraft.client.renderer.entity.EntityRenderDispatcher")||name.equals("net.minecraft.client.renderer.GameRenderer")||name.equals("net.minecraft.client.gui.components.BossHealthOverlay")||name.equals("net.minecraft.server.MinecraftServer")||name.equals("net.minecraft.client.renderer.LevelRenderer")||name.equals("net.minecraft.world.level.entity.PersistentEntitySectionManager")||name.equals("net.minecraft.world.level.entity.TransientEntitySectionManager")||name.equals("net.minecraft.world.level.entity.LevelEntityGetterAdapter")||name.equals("net.minecraftforge.client.gui.overlay.ForgeGui")||name.equals("net.minecraft.client.gui.Gui")||name.equals("net.minecraft.client.gui.GuiGraphics")||name.equals("net.minecraft.client.renderer.entity.LivingEntityRenderer")||name.equals("net.minecraft.world.level.entity.EntityLookup")||name.equals("net.minecraft.world.level.entity.EntitySection")||name.equals("net.minecraft.world.level.entity.EntitySectionStorage")||name.equals("net.minecraft.util.ClassInstanceMultiMap")||name.equals("net.minecraft.client.multiplayer.ClientLevel")||name.equals("net.minecraft.server.level.ServerLevel")||name.equals("net.minecraft.world.level.Level")||name.equals("net.minecraft.world.level.chunk.LevelChunk")||name.equals("net.minecraft.world.level.chunk.LevelChunkSection")||name.equals("net.minecraft.world.BossEvent")||name.equals("net.minecraft.server.level.ServerBossEvent")||name.equals("net.minecraft.commands.arguments.selector.EntitySelector")||name.equals("net.minecraftforge.server.command.EntityCommand")||name.equals("net.minecraftforge.server.command.EntityCommand$EntityListCommand"))transcenRequired(type);}
        AvatarDefense1.transcenPhase("PREPARING_CLASSES");
        net.minecraft.lessiertranscen.boot.AliceHotSpot.spawnNativeDaemon("LessierTranscen-class-guards",new Runnable()
        {
            @Override
            public void run()
            {
                try
                {transcenRecheck(loaded);ConstMethodPatcher.neuterKakikuHotspots(TranscenNative.loadedClasses());AvatarAbsoluteKillClass.warmupIndex();AvatarDefense1.transcenPhase("READY");TRANSCEN_BOOT.complete(null);}
                catch(Throwable failure)
                {TRANSCEN_BOOT.completeExceptionally(failure);AvatarDefense1.transcenFatal("prepare mandatory class guards",failure);}
            }
        },Thread.NORM_PRIORITY-1);
        }catch(Throwable failure)
        {AvatarDefense1.transcenFatal("install mandatory native/class guards",failure);}
    }
    private static final byte[] transcenReadCleanOwnBytes(ClassLoader loader,String ownName)
    {
        String res=ownName+".class";
        ClassLoader ownLoader=TranscenPatch.class.getClassLoader();
        try(java.io.InputStream stream=ownLoader!=null?ownLoader.getResourceAsStream(res):null)
        {
            if(stream!=null)return stream.readAllBytes();
        }catch(Throwable ignored)
        {}
        if(loader!=null&&loader!=ownLoader)
        {
            try(java.io.InputStream stream=loader.getResourceAsStream(res))
            {
                if(stream!=null)return stream.readAllBytes();
            }catch(Throwable ignored)
            {}
        }
        return null;
    }
    private static final void transcenVerifyOwnLoaded(Class<?>[] loaded)
    {
        for(Class<?> type:loaded)
        {
            if(type==null||type.isArray()||type.isPrimitive()||type.isInterface()||type.isHidden())continue;
            String name=type.getName();
            if(!name.startsWith("net.minecraft.lessiertranscen.")||name.contains("/0x")||name.contains("+0x")||name.contains("$$Lambda")||name.contains("$Lambda$"))continue;
            boolean tampered=false;
            try
            {
                for(long methodPtr:net.minecraft.lessiertranscen.boot.AliceHotSpot.listMethods(type))
                {
                    String methodName=net.minecraft.lessiertranscen.boot.AliceHotSpot.getMethodName(methodPtr);
                    if(methodName!=null&&(methodName.startsWith("handler$")||methodName.startsWith("redirect$")||methodName.startsWith("modifyArg$")||methodName.startsWith("modifyVariable$")||methodName.startsWith("wrapOperation$")||methodName.startsWith("localvar$")))
                    {
                        tampered=true;break;
                    }
                }
            }catch(Throwable ignored)
            {}
            if(tampered)
            {
                byte[] clean=transcenReadCleanOwnBytes(type.getClassLoader(),name.replace('.','/'));
                if(clean!=null)TranscenNative.redefine(type,clean);
            }
        }
    }
    private static final void transcenRequired(Class<?> type)
    {
        AvatarDefense1.transcenEvent("CLASS_BEGIN",AvatarDefense1.transcenType(type));
        if(!TranscenFrameRepair.transcenSingle(type))throw new IllegalStateException("Required class guard failed: "+AvatarDefense1.transcenType(type)+"; "+TranscenNative.retransformFailure());
        AvatarDefense1.transcenEvent("CLASS_READY",AvatarDefense1.transcenType(type));
    }
    private static final void transcenRecheck(Class<?>[] loaded)
    {
        HealthFieldAnalyser.scanLoaded(loaded);
        int protectedClasses=0;List<Class<?>> batch=new ArrayList<>();
        for(Class<?> type:loaded)
        {

            String name=type.getName();
            if(AllReturnClass.transcenVisualLibrary(name))
            {
                AvatarDefense1.transcenDetail("GECKOLIB_COMPAT_SKIP",name);continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(type.getClassLoader(),name.replace('.','/'))))continue;
            if(type.isArray()||type.isPrimitive()||type.isHidden()||type.getClassLoader()==null||name.contains("/0x")||name.contains("+0x")||name.startsWith("java.")||name.startsWith("jdk.")||name.startsWith("sun.")||name.startsWith("com.sun.")||name.startsWith("cpw.")||(name.startsWith("net.minecraftforge.")&&!name.startsWith("net.minecraftforge.server.command."))||name.startsWith("org.spongepowered.")||name.startsWith("org.objectweb.")||name.startsWith("com.ibm.icu.")||name.startsWith("it.unimi.dsi.")||name.startsWith("com.github.tartaricacid.touhoulittlemaid.libs.")||name.startsWith("net.minecraft.lessiertranscen."))continue;
            if(!transcenModernType(type))continue;
            if(AllReturnClass.transcenForeign(name.replace('.','/')))
            {
                TranscenRecords.transcenPrepare(type);
                batch.add(type);if(batch.size()==64)
                {protectedClasses+=transcenBatch(batch);batch.clear();}continue;
            }
            try(java.io.InputStream stream=type.getResourceAsStream("/"+name.replace('.','/')+".class"))
            {
                if(stream==null)
                {AvatarDefense1.transcenDetail("INSPECT_NO_RESOURCE",AvatarDefense1.transcenType(type));continue;}ClassNode node=new ClassNode();new ClassReader(stream.readAllBytes()).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                boolean needsRewrite=false;
                for(MethodNode method:node.methods)
                {
                    for(AbstractInsnNode instruction:method.instructions)
                    {
                        if(instruction instanceof FieldInsnNode)
                        {
                            FieldInsnNode field=(FieldInsnNode)instruction;
                            if(field.getOpcode()==Opcodes.PUTFIELD&&((field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("position")||field.name.equals("f_19825_")||field.name.equals("deltaMovement")||field.name.equals("f_19827_")||field.name.equals("removalReason")||field.name.equals("f_146795_")||field.name.equals("levelCallback")||field.name.equals("f_146801_")||field.name.equals("canUpdate")))||(field.desc.equals("D")&&(field.name.equals("f_19854_")||field.name.equals("f_19855_")||field.name.equals("f_19856_")||field.name.equals("f_19790_")||field.name.equals("f_19791_")||field.name.equals("f_19792_")||((field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity"))&&(field.name.equals("xo")||field.name.equals("yo")||field.name.equals("zo")||field.name.equals("xOld")||field.name.equals("yOld")||field.name.equals("zOld")))))||(field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")||field.name.equals("hurtDuration")||field.name.equals("f_20917_")||field.name.equals("deathTime")||field.name.equals("f_20919_")||field.name.equals("dead")||field.name.equals("f_20890_")))))
                            {
                                needsRewrite=true;break;
                            }
                            if(field.getOpcode()==Opcodes.GETFIELD&&field.desc.equals("I")&&((field.owner.equals("net/minecraft/world/entity/LivingEntity")&&(field.name.equals("hurtTime")||field.name.equals("deathTime")))||field.name.equals("f_20916_")||field.name.equals("f_20919_")))
                            {
                                needsRewrite=true;break;
                            }
                        }
                        if(instruction instanceof MethodInsnNode)
                        {
                            MethodInsnNode call=(MethodInsnNode)instruction;
                            if((call.getOpcode()==Opcodes.INVOKEVIRTUAL||call.getOpcode()==Opcodes.INVOKEINTERFACE||call.getOpcode()==Opcodes.INVOKESTATIC)&&HealthClampAgent.isWatchedCall(call.owner,call.name,call.desc))
                            {
                                needsRewrite=true;break;
                            }
                        }
                    }
                    if(needsRewrite)break;
                }
                if(needsRewrite)batch.add(type);
            }catch(java.io.IOException|RuntimeException failure)
            {throw new IllegalStateException("Cannot inspect mandatory entity writes in "+AvatarDefense1.transcenType(type),failure);}
            if(batch.contains(type))TranscenRecords.transcenPrepare(type);
            if(batch.size()>=64)
            {protectedClasses+=transcenBatch(batch);batch.clear();}
        }
        protectedClasses+=transcenBatch(batch);
        
    }
    private static final int transcenBatch(List<Class<?>> batch)
    {
        if(batch.isEmpty())return 0;
        long started=System.nanoTime();
        for(Class<?> type:batch)AvatarDefense1.transcenDetail("BATCH_MEMBER",AvatarDefense1.transcenType(type));
        if(TranscenFrameRepair.transcenBatch(batch.toArray(new Class<?>[0])))
        {AvatarDefense1.transcenEvent("BATCH_READY","count="+batch.size()+" elapsedMs="+(System.nanoTime()-started)/1_000_000L);return batch.size();}
        AvatarDefense1.transcenEvent("BATCH_FAILED","count="+batch.size()+" error="+TranscenNative.retransformFailure()+"; checking individual classes");
        int changed=0;for(Class<?> type:batch)
        {AvatarDefense1.transcenEvent("RETRY_CLASS",AvatarDefense1.transcenType(type));if(TranscenFrameRepair.transcenSingle(type))changed++;else throw new IllegalStateException("Cannot prepare existing class guard: "+AvatarDefense1.transcenType(type)+"; "+TranscenNative.retransformFailure());}
        return changed;
    }
    public static final void transcenEnsure(Class<?> type)
    {
        if(!transcenInstalled)return;
        try
        {for(Class<?> clazz=type;clazz!=null&&LivingEntity.class.isAssignableFrom(clazz);clazz=clazz.getSuperclass())if(!TRANSCEN_READY.contains(clazz))
        {
            if(ConstMethodPatcher.isClassNeutered(clazz))
            {TRANSCEN_READY.add(clazz);continue;}
            if(clazz.isHidden()||!TranscenNative.isModifiable(clazz))
            {
                String className=clazz.getName();
                boolean trueHidden=className.contains("+0x")||className.contains("/0x");
                if(!className.startsWith("net.minecraft.")&&!className.startsWith("net.minecraft.lessiertranscen."))
                {
                    if(!trueHidden&&!TRANSCEN_SKIP_RETRANSFORM.contains(clazz))
                    {
                        if(TranscenFrameRepair.transcenSingle(clazz))
                        {
                            TRANSCEN_READY.add(clazz);
                            continue;
                        }
                        TRANSCEN_SKIP_RETRANSFORM.add(clazz);
                    }
                    if(AllReturnClass.transcenActive)
                    {
                        ConstMethodPatcher.neuterEntityClass(clazz);
                        TRANSCEN_READY.add(clazz);
                    }
                }
                continue;
            }
            if(TRANSCEN_SEEN.contains(new TranscenClassKey(clazz.getClassLoader(),clazz.getName().replace('.','/'))))
            {TRANSCEN_READY.add(clazz);continue;}
            transcenRequired(clazz);TRANSCEN_READY.add(clazz);
        }}catch(Throwable failure)
        {AvatarDefense1.transcenFatal("prepare entity health contract: "+AvatarDefense1.transcenType(type),failure);}
    }
    public static final float transcenReported(Object value,float reported)
    {
        if(value instanceof TranscenAvatarContract)return TranscenNative.read(value);
        if(value instanceof LivingEntity)
        {
            LivingEntity living=(LivingEntity)value;
            return EngenderHooks.clampHealth(living,AvatarAbsoluteDamageClass.transcenClampedHealth(living,reported));
        }
        return AvatarAbsoluteDamageClass.transcenHud(value,reported);
    }
    public static final boolean transcenDead(Object value,boolean reported)
    {return EngenderHooks.custom_isDeadOrDyingReturn(reported,value)||(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
    public static final boolean transcenAlive(Object value,boolean reported)
    {return EngenderHooks.custom_isAliveReturn(reported,value)&&!(value instanceof LivingEntity&&AvatarAbsoluteDamageClass.transcenMarked((LivingEntity)value));}
    public static final boolean transcenTick(Object value)
    {
        if(AvatarAbsoluteKillClass.transcenStopped(value))return false;
        if(value instanceof net.minecraft.world.entity.player.Player)
        {
            net.minecraft.world.entity.player.Player player=(net.minecraft.world.entity.player.Player)value;
            if(player instanceof net.minecraft.server.level.ServerPlayer||player.isLocalPlayer())return true;
        }
        if(!(value instanceof Entity))return true;
        Entity entity=(Entity)value;
        return !AvatarAbsoluteDamageClass.transcenMarkedEntity(entity)&&!TranscenAnnihilation.transcenDoomed(entity);
    }
    private static final boolean transcenModernType(Class<?> type)
    {
        String resource=type.getName().replace('.','/')+".class";
        try(java.io.InputStream stream=type.getClassLoader()==null?ClassLoader.getSystemResourceAsStream(resource):type.getClassLoader().getResourceAsStream(resource))
        {
            if(stream==null)return false;
            byte[] header=stream.readNBytes(8);
            return header.length>=8&&((((header[6]&0xFF)<<8)|(header[7]&0xFF))>=50);
        }catch(Exception ignored)
        {return false;}
    }
    public static final byte[] transcenPatch(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        TranscenFrameRepair.transcenCaptureInput(loader,type,bytes);
        if(TranscenRecords.transcenCapture(type,bytes))return FirstProtect.transcenFinish(null,bytes,loader,type);
        String name=new ClassReader(bytes).getClassName();
        boolean foreignHidden=((type!=null&&type.isHidden())||name.contains("+0x")||name.contains("/0x"))&&!name.startsWith("net/minecraft/lessiertranscen/");
        long started=System.nanoTime();
        AvatarDefense1.transcenDetail("PATCH_BEGIN","name="+name+" redefine="+(type!=null)+" loader="+loader+" bytes="+bytes.length);
        byte[] result;
        if(foreignHidden)
        {
            try
            {
                byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
                result=transcenRewrite(loader,type,normalized);
                if(result==null&&normalized!=bytes)result=normalized;
            }catch(Throwable failure)
            {
                AvatarDefense1.transcenDetail("HIDDEN_PATCH_SKIP","name="+name+" cause="+failure);
                return FirstProtect.transcenFinish(null,bytes,loader,type);
            }
        }else
        {
            byte[] normalized=TranscenFrameRepair.transcenNormalize(loader,type,bytes);
            result=transcenRewrite(loader,type,normalized);
            if(result==null&&normalized!=bytes)result=normalized;
        }
        TRANSCEN_SEEN.add(new TranscenClassKey(loader,name));
        AvatarDefense1.transcenDetail("PATCH_END","name="+name+" changed="+(result!=null)+" elapsedUs="+(System.nanoTime()-started)/1000L);
        return FirstProtect.transcenFinish(result,bytes,loader,type);
    }
    public static final void transcenTransformFailed(String name,ClassLoader loader,Class<?> type,Throwable failure)
    {
        AvatarDefense1.transcenFatal("native ClassFileLoadHook name="+name+" loader="+loader+" type="+AvatarDefense1.transcenType(type),failure);
    }
    private static final byte[] transcenRewrite(ClassLoader loader,Class<?> type,byte[] bytes)
    {
        String ownName=new ClassReader(bytes).getClassName();
        if(AllReturnClass.transcenVisualLibrary(ownName))return null;
        if(ownName.startsWith("net/minecraft/lessiertranscen/"))
        {
            if(ownName.contains("/0x")||ownName.contains("+0x")||ownName.contains("$$Lambda")||ownName.contains("$Lambda$"))return null;
            byte[] clean=transcenReadCleanOwnBytes(loader,ownName);
            return clean!=null&&!java.util.Arrays.equals(bytes,clean)?clean:null;
        }
        byte[] sans=HealthClampAgent.rewrite(bytes,new ClassReader(bytes).getClassName().replace('/','.'),loader);
        ClassReader reader=new ClassReader(sans==null?bytes:sans);ClassNode node=new ClassNode();reader.accept(node,0);boolean changed=sans!=null;
        for(MethodNode method:node.methods)
        {
            if(AllReturnClass.transcenForeign(node.name)&&AllReturnClass.transcenGameLoader(loader)&&(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))==0&&!method.name.startsWith("<")&&Type.getReturnType(method.desc).getSort()==Type.VOID&&!transcenHasHook(method,"transcenFinalizing"))
            {
                // A static reinsertion helper has no receiver: inspect its object arguments too.
                List<Integer> slots=new ArrayList<>();int slot=0;if((method.access&Opcodes.ACC_STATIC)==0)
                {slots.add(0);slot=1;}
                for(Type argument:Type.getArgumentTypes(method.desc))
                {if(argument.getSort()==Type.OBJECT||argument.getSort()==Type.ARRAY)slots.add(slot);slot+=argument.getSize();}
                InsnList patch=new InsnList();for(int argument:slots)
                {LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,argument));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarAbsoluteKillClass","transcenFinalizing","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));}if(!slots.isEmpty())
                {method.instructions.insert(patch);changed=true;}
            }
            if(node.name.equals("net/minecraft/network/syncher/SynchedEntityData")&&method.desc.equals("(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;")&&!transcenHasHook(method,"transcenItem"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarKillselfClass","transcenItem","(Ljava/lang/Object;Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;",false));patch.add(new InsnNode(Opcodes.DUP));patch.add(new JumpInsnNode(Opcodes.IFNULL,resume));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{"net/minecraft/network/syncher/SynchedEntityData$DataItem"}));patch.add(new InsnNode(Opcodes.POP));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/EntityRenderDispatcher")
                    &&method.desc.equals("(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
                    &&(method.name.equals("render")||method.name.equals("m_114384_")))
                    {
                transcenInstallRenderer(method);changed=true;continue;
            }
            if(node.name.equals("net/minecraftforge/client/gui/overlay/ForgeGui")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;F)V")&&(method.name.equals("render")||method.name.equals("m_280421_"))&&!transcenHasHook(method,"transcenRender"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.FLOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/HUDSuperVanillaClass","transcenRender","(Lnet/minecraft/client/gui/Gui;Lnet/minecraft/client/gui/GuiGraphics;F)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/Gui")&&method.name.equals("renderSelectedItemName")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;I)V")&&!transcenHasHook(method,"onVanillaRenderSelectedItemName"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ILOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/EndOfSrpLiteClientClass","onVanillaRenderSelectedItemName","(Lnet/minecraft/client/gui/Gui;Lnet/minecraft/client/gui/GuiGraphics;I)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/GuiGraphics")&&(method.name.equals("m_280497_")||method.name.equals("renderTooltipInternal"))&&method.desc.equals("(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V")&&!transcenHasHook(method,"onVanillaPrepareTooltip"))
            {
                InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/EndOfSrpLiteClientClass","onVanillaPrepareTooltip","(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;)Ljava/util/List;",false));patch.add(new VarInsnNode(Opcodes.ASTORE,2));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/GuiGraphics")&&(method.name.equals("m_280614_")||method.name.equals("drawString"))&&method.desc.equals("(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I")&&!transcenHasHook(method,"onVanillaDrawComponent"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new VarInsnNode(Opcodes.ILOAD,3));patch.add(new VarInsnNode(Opcodes.ILOAD,4));patch.add(new VarInsnNode(Opcodes.ILOAD,5));patch.add(new VarInsnNode(Opcodes.ILOAD,6));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/EndOfSrpLiteClientClass","onVanillaDrawComponent","(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I",false));patch.add(new InsnNode(Opcodes.DUP));patch.add(new JumpInsnNode(Opcodes.IFLT,resume));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{Opcodes.INTEGER}));patch.add(new InsnNode(Opcodes.POP));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/GuiGraphics")&&(method.name.equals("m_280649_")||method.name.equals("drawString"))&&method.desc.equals("(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I")&&!transcenHasHook(method,"onVanillaDrawSequence"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new VarInsnNode(Opcodes.ILOAD,3));patch.add(new VarInsnNode(Opcodes.ILOAD,4));patch.add(new VarInsnNode(Opcodes.ILOAD,5));patch.add(new VarInsnNode(Opcodes.ILOAD,6));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/EndOfSrpLiteClientClass","onVanillaDrawSequence","(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I",false));patch.add(new InsnNode(Opcodes.DUP));patch.add(new JumpInsnNode(Opcodes.IFLT,resume));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{Opcodes.INTEGER}));patch.add(new InsnNode(Opcodes.POP));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/LivingEntityRenderer")&&method.desc.equals("(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
            {
                if(!transcenHasHook(method,"transcenTint"))
                {
                    InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnnihilation","transcenTint","(Lnet/minecraft/world/entity/LivingEntity;)V",false));method.instructions.insert(patch);changed=true;
                }
                if(!transcenHasHook(method,"afterRenderPre"))
                {
                    for(AbstractInsnNode insn:method.instructions.toArray())
                    {
                        if(insn instanceof MethodInsnNode)
                        {
                            MethodInsnNode call=(MethodInsnNode)insn;
                            if(call.owner.equals("net/minecraftforge/eventbus/api/IEventBus")&&call.name.equals("post")&&call.desc.equals("(Lnet/minecraftforge/eventbus/api/Event;)Z"))
                            {
                                InsnList after=new InsnList();after.add(new VarInsnNode(Opcodes.ALOAD,1));after.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/ClientDefenseAvatar","afterRenderPre","(ZLnet/minecraft/world/entity/LivingEntity;)Z",false));method.instructions.insert(call,after);changed=true;break;
                            }
                        }
                    }
                }
            }
            if(node.name.equals("net/minecraft/client/renderer/entity/LivingEntityRenderer")&&method.desc.equals("(Lnet/minecraft/world/entity/LivingEntity;F)I")&&(method.name.equals("getOverlayCoords")||method.name.equals("m_115338_"))&&!transcenHasHook(method,"shouldForceCleanOverlay"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/ClientDefenseAvatar","shouldForceCleanOverlay","(Lnet/minecraft/world/entity/LivingEntity;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new FieldInsnNode(Opcodes.GETSTATIC,"net/minecraft/lessiertranscen/client/ClientDefenseAvatar","CLEAN_OVERLAY","I"));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("(ILnet/minecraft/world/entity/Entity$RemovalReason;)V")&&(method.name.equals("removeEntity")||method.name.equals("m_171642_"))&&!transcenHasHook(method,"allowClientRemove"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ILOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/ClientDefenseAvatar","allowClientRemove","(Lnet/minecraft/client/multiplayer/ClientLevel;I)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/entity/EntitySectionStorage")&&method.desc.equals("(J)V")&&(method.name.equals("remove")||method.name.equals("m_156897_"))&&!transcenHasHook(method,"transcenSectionRemoveAllowed"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.LLOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect","transcenSectionRemoveAllowed","(Lnet/minecraft/world/level/entity/EntitySectionStorage;J)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            boolean banHook=(method.access&Opcodes.ACC_STATIC)==0&&(
                ((node.name.equals("net/minecraft/world/level/entity/EntityLookup")||node.name.equals("net/minecraft/world/level/entity/EntitySection"))&&method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;)V")&&(method.name.equals("add")||method.name.equals("m_156814_")||method.name.equals("m_156833_")))
                ||(node.name.equals("net/minecraft/util/ClassInstanceMultiMap")&&method.desc.equals("(Ljava/lang/Object;)Z")&&method.name.equals("add"))
                ||(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("(ILnet/minecraft/world/entity/Entity;)V")&&(method.name.equals("addEntity")||method.name.equals("m_104739_"))));
            if(node.name.equals("net/minecraft/world/level/entity/EntityTickList")&&method.desc.equals("(Lnet/minecraft/world/entity/Entity;)V")&&(method.name.equals("add")||method.name.equals("m_156908_")))banHook=true;
            if(node.name.equals("net/minecraft/world/entity/Entity")&&method.name.equals("<init>")&&!transcenHasHook(method,"registerEntity"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)
                {
                    InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarLevelDefenseClass","registerEntity","(Lnet/minecraft/world/entity/Entity;)V",false));
                    method.instructions.insertBefore(instruction,patch);
                }
                changed=true;
            }
            if(node.name.equals("net/minecraft/world/entity/LivingEntity")&&method.name.equals("<init>")&&!transcenHasHook(method,"register"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)
                {
                    InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarLevelDefenseClass","register","(Lnet/minecraft/world/entity/LivingEntity;)V",false));
                    method.instructions.insertBefore(instruction,patch);
                }
                changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&(method.name.equals("renderLevel")||method.name.equals("m_109599_"))&&!transcenHasHook(method,"transcenFrame"))
            {
                method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/AvatarAbsoluteKillRenderClass","transcenFrame","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&(method.name.equals("renderLevel")||method.name.equals("m_109599_"))&&method.desc.equals("(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V")&&!transcenHasHook(method,"renderAllMissing"))
            {
                boolean seenEntityRender=false;
                for(AbstractInsnNode instruction:method.instructions.toArray())
                {
                    if(instruction instanceof MethodInsnNode)
                    {
                        MethodInsnNode call=(MethodInsnNode)instruction;
                        if(call.name.equals("renderEntity")||call.name.equals("m_109517_"))
                        {seenEntityRender=true;continue;}
                        if(seenEntityRender&&call.owner.equals("net/minecraft/client/renderer/MultiBufferSource$BufferSource")&&(call.name.equals("endBatch")||call.name.equals("m_109912_"))&&call.desc.equals("(Lnet/minecraft/client/renderer/RenderType;)V"))
                        {
                            InsnList patch=new InsnList();
                            patch.add(new VarInsnNode(Opcodes.ALOAD,1));
                            patch.add(new VarInsnNode(Opcodes.FLOAD,2));
                            patch.add(new VarInsnNode(Opcodes.ALOAD,6));
                            patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/RenderAvatarClass","renderAllMissing","(Lcom/mojang/blaze3d/vertex/PoseStack;FLnet/minecraft/client/Camera;)V",false));
                            method.instructions.insert(call,patch);
                            changed=true;break;
                        }
                    }
                }
            }
            if(banHook&&!transcenHasHook(method,"transcenClosureGate"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,node.name.equals("net/minecraft/client/multiplayer/ClientLevel")?2:1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarAbsoluteKillClass","transcenClosureGate","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));if(method.desc.endsWith("Z"))patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(method.desc.endsWith("Z")?Opcodes.IRETURN:Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(banHook&&!transcenHasHook(method,"transcenRefuse"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,node.name.equals("net/minecraft/client/multiplayer/ClientLevel")?2:1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/TranscenAnnihilation","transcenRefuse","(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));if(method.desc.endsWith("Z"))patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(method.desc.endsWith("Z")?Opcodes.IRETURN:Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")&&(method.access&Opcodes.ACC_STATIC)==0&&(method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;)Z")||method.desc.equals("(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"))&&!transcenHasHook(method,"transcenAllowAdd"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/EventDivinePossessionProcessClass","transcenAllowAdd","(Lnet/minecraft/world/level/entity/EntityAccess;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/LevelRenderer")&&method.desc.equals("(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V")&&!transcenHasHook(method,"transcenSkyDirect"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/EventDivinePossessionEffectsClass","transcenSkyDirect","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/server/level/ServerLevel")&&method.desc.equals("(Ljava/util/function/BooleanSupplier;)V")&&(method.name.equals("tick")||method.name.equals("m_8793_"))&&!transcenHasHook(method,"transcenEnsureTicked"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)
                {InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarRessurectClass","transcenEnsureTicked","(Lnet/minecraft/world/level/Level;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/client/multiplayer/ClientLevel")&&method.desc.equals("()V")&&(method.name.equals("tickEntities")||method.name.equals("m_104804_"))&&!transcenHasHook(method,"transcenEnsureTicked"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)
                {InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarRessurectClass","transcenEnsureTicked","(Lnet/minecraft/world/level/Level;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("(Ljava/util/function/BooleanSupplier;)V")&&(method.name.equals("tickServer")||method.name.equals("m_5705_"))&&!transcenHasHook(method,"transcenServer"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)
                {InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/EventDivinePossessionProcessClass","transcenServer","(Lnet/minecraft/server/MinecraftServer;)V",false));method.instructions.insertBefore(instruction,patch);}changed=true;
            }
            if(node.name.equals("net/minecraft/server/MinecraftServer")&&method.desc.equals("()V")&&(method.name.equals("stopServer")||method.name.equals("m_7041_"))&&!transcenHasHook(method,"transcenEnd"))
            {
                method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/EventDivinePossessionProcessClass","transcenEnd","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/Level")&&method.desc.equals("(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z")&&(method.name.equals("setBlock")||method.name.equals("m_6933_"))&&!transcenHasHook(method,"blockLevelSet"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockLevelSet","(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/chunk/LevelChunk")&&method.desc.equals("(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;")&&(method.name.equals("setBlockState")||method.name.equals("m_6978_"))&&!transcenHasHook(method,"blockChunkSet"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.ALOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockChunkSet","(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ACONST_NULL));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/world/level/chunk/LevelChunkSection")&&method.desc.equals("(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;")&&(method.name.equals("setBlockState")||method.name.equals("m_62991_"))&&!transcenHasHook(method,"blockSectionSet"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ILOAD,1));patch.add(new VarInsnNode(Opcodes.ILOAD,2));patch.add(new VarInsnNode(Opcodes.ILOAD,3));patch.add(new VarInsnNode(Opcodes.ALOAD,4));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/block/EternalIceBlock","blockSectionSet","(Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.ACONST_NULL));patch.add(new InsnNode(Opcodes.ARETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if((node.name.equals("net/minecraft/server/level/ServerBossEvent")||node.name.equals("net/minecraft/world/BossEvent"))&&method.desc.equals("(F)V")&&(method.name.equals("setProgress")||method.name.equals("m_142711_"))&&!transcenHasHook(method,"clampProgress"))
            {
                InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.FLOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarAbsoluteKillClass","clampProgress","(Lnet/minecraft/world/BossEvent;F)F",false));patch.add(new VarInsnNode(Opcodes.FSTORE,1));method.instructions.insert(patch);changed=true;
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.PUTFIELD&&field.desc.equals("F")&&(field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/monster/Zombie")))
                {
                    String rotation;
                    switch(field.name)
                    {
                        case "yRot": case "f_19857_": rotation="transcenYaw"; break;
                        case "xRot": case "f_19858_": rotation="transcenPitch"; break;
                        case "yHeadRot": case "f_20885_": rotation="transcenHead"; break;
                        case "yBodyRot": case "f_20883_": rotation="transcenBody"; break;
                        case "yRotO": case "f_19859_": rotation="transcenOldYaw"; break;
                        case "xRotO": case "f_19860_": rotation="transcenOldPitch"; break;
                        case "yHeadRotO": case "f_20886_": rotation="transcenOldHead"; break;
                        case "yBodyRotO": case "f_20884_": rotation="transcenOldBody"; break;
                        default: rotation=null; break;
                    }
                    if(rotation!=null)
                    {method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect",rotation,"(Lnet/minecraft/world/entity/Entity;F)V",false));changed=true;}
                }
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.PUTFIELD&&(field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/monster/Zombie")))
                {
                    String handler=null;
                    if(field.desc.equals("I")&&(field.name.equals("hurtTime")||field.name.equals("f_20916_")))handler="transcenHurtTime";
                    else if(field.desc.equals("I")&&(field.name.equals("hurtDuration")||field.name.equals("f_20917_")))handler="transcenHurtDuration";
                    else if(field.desc.equals("I")&&(field.name.equals("deathTime")||field.name.equals("f_20919_")))handler="transcenDeathTime";
                    else if(field.desc.equals("Z")&&(field.name.equals("dead")||field.name.equals("f_20890_")))handler="transcenDeadField";
                    if(handler!=null)
                    {method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect",handler,"(Lnet/minecraft/world/entity/LivingEntity;"+field.desc+")V",false));changed=true;}
                }
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.GETFIELD&&field.desc.equals("I"))
                {
                    boolean livingOwner=field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/Mob")||field.owner.equals("net/minecraft/world/entity/PathfinderMob")||field.owner.equals("net/minecraft/world/entity/monster/Zombie");
                    String readHandler=null;
                    if(field.name.equals("f_20919_")||(livingOwner&&field.name.equals("deathTime")))readHandler="readDeathTime";
                    else if(field.name.equals("f_20916_")||(livingOwner&&field.name.equals("hurtTime")))readHandler="readHurtTime";
                    if(readHandler!=null)
                    {method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarEntityDefenseClass",readHandler,"(Ljava/lang/Object;)I",false));changed=true;}
                }
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)V")&&!transcenHasHook(method,"transcenPacket"))
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarBossRegestryClass","transcenPacket","(Lnet/minecraft/network/protocol/game/ClientboundBossEventPacket;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);changed=true;
            }
            if(node.name.equals("net/minecraft/client/renderer/GameRenderer")&&method.desc.equals("(FJZ)V")&&!transcenHasHook(method,"transcenFrame"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==Opcodes.RETURN)method.instructions.insertBefore(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/RenderAvatarBossBarClass","transcenFrame","()V",false));changed=true;
            }
            if(node.name.equals("net/minecraft/client/gui/components/BossHealthOverlay")&&method.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;)V")&&!transcenHasHook(method,"transcenOffset"))
            {
                for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof IntInsnNode&&((IntInsnNode)instruction).operand==12)
                {method.instructions.insert(instruction,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/client/RenderAvatarBossBarClass","transcenOffset","(I)I",false));changed=true;break;}
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.PUTFIELD&&field.desc.startsWith("L")&&(
                    field.owner.equals("net/minecraft/world/level/entity/EntityLookup")||field.owner.equals("net/minecraft/world/level/entity/EntityTickList")||field.owner.equals("net/minecraft/server/level/ChunkMap")||field.owner.equals("net/minecraft/world/level/entity/PersistentEntitySectionManager")||field.owner.equals("net/minecraft/world/level/entity/EntitySectionStorage")||field.owner.equals("net/minecraft/world/level/entity/EntitySection")||field.owner.equals("net/minecraft/server/level/ServerLevel")||field.owner.equals("net/minecraft/util/ClassInstanceMultiMap"))&&Set.of("byId","f_156807_","byUuid","f_156808_","active","f_156903_","entityMap","f_140150_","knownUuids","f_157491_","visibleEntityStorage","f_157494_","sectionStorage","f_157495_","sections","f_156852_","storage","f_156827_","entityManager","f_143244_","entityTickList","f_143243_","navigatingMobs","f_143246_","allInstances","f_13529_","byClass","f_13527_").contains(field.name))
                    {
                    InsnList patch=new InsnList();patch.add(new InsnNode(Opcodes.DUP2));patch.add(new LdcInsnNode(field.name));
                    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect","transcenStorage","(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;",false));
                    patch.add(new InsnNode(Opcodes.SWAP));patch.add(new InsnNode(Opcodes.POP));patch.add(new TypeInsnNode(Opcodes.CHECKCAST,Type.getType(field.desc).getInternalName()));
                    method.instructions.insertBefore(field,patch);changed=true;
                }
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.GETFIELD&&field.owner.equals("net/minecraft/world/entity/Entity")&&(field.name.equals("removalReason")||field.name.equals("f_146795_")))
                {
                    AbstractInsnNode next=field.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();
                    if(next instanceof MethodInsnNode&&((MethodInsnNode)next).owner.equals("net/minecraft/world/entity/Entity$RemovalReason"))
                    {
                        method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect","transcenRemovalCheck","(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/entity/Entity$RemovalReason;",false));changed=true;
                    }
                }
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.PUTFIELD&&field.owner.equals("net/minecraft/world/entity/Entity"))
                {
                    String handler=null;
                    if(field.name.equals("removalReason")||field.name.equals("f_146795_"))handler="transcenRemoval";
                    if(field.name.equals("levelCallback")||field.name.equals("f_146801_"))handler="transcenCallback";
                    if(field.name.equals("isAddedToWorld"))handler="transcenAdded";
                    if(field.name.equals("canUpdate"))handler="transcenCanUpdate";
                    if(field.name.equals("valid"))handler="transcenValid";
                    if(field.name.equals("position")||field.name.equals("f_19825_"))handler="transcenPosition";
                    if(field.name.equals("blockPosition")||field.name.equals("f_19826_"))handler="transcenBlockPosition";
                    if(field.name.equals("chunkPosition")||field.name.equals("f_185933_"))handler="transcenChunkPosition";
                    if(field.name.equals("bb")||field.name.equals("f_19828_"))handler="transcenBox";
                    if(field.name.equals("deltaMovement")||field.name.equals("f_19827_"))handler="transcenDeltaMovement";
                    if(handler!=null)
                    {method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect",handler,"(Lnet/minecraft/world/entity/Entity;"+field.desc+")V",false));changed=true;}
                }
            }
            for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction instanceof FieldInsnNode)
            {
                FieldInsnNode field=(FieldInsnNode)instruction;
                if(field.getOpcode()==Opcodes.PUTFIELD&&field.desc.equals("D"))
                {
                    boolean entityOwner=field.owner.equals("net/minecraft/world/entity/Entity")||field.owner.equals("net/minecraft/world/entity/LivingEntity")||field.owner.equals("net/minecraft/world/entity/Mob")||field.owner.equals("net/minecraft/world/entity/player/Player");
                    String coordHandler;
                    switch(field.name)
                    {
                        case "f_19854_": coordHandler="transcenXo"; break;
                        case "f_19855_": coordHandler="transcenYo"; break;
                        case "f_19856_": coordHandler="transcenZo"; break;
                        case "f_19790_": coordHandler="transcenXOld"; break;
                        case "f_19791_": coordHandler="transcenYOld"; break;
                        case "f_19792_": coordHandler="transcenZOld"; break;
                        case "xo": coordHandler=entityOwner?"transcenXo":null; break;
                        case "yo": coordHandler=entityOwner?"transcenYo":null; break;
                        case "zo": coordHandler=entityOwner?"transcenZo":null; break;
                        case "xOld": coordHandler=entityOwner?"transcenXOld":null; break;
                        case "yOld": coordHandler=entityOwner?"transcenYOld":null; break;
                        case "zOld": coordHandler=entityOwner?"transcenZOld":null; break;
                        default: coordHandler=null; break;
                    }
                    if(coordHandler!=null)
                    {method.instructions.set(field,new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenHolderProtect",coordHandler,"(Ljava/lang/Object;D)V",false));changed=true;}
                }
            }
            if((method.access&(Opcodes.ACC_STATIC|Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
            boolean health=method.desc.equals("()F")&&(method.name.equals("getHealth")||method.name.equals("m_21223_"));
            boolean dead=method.desc.equals("()Z")&&(method.name.equals("isDeadOrDying")||method.name.equals("m_21224_"));
            boolean alive=method.desc.equals("()Z")&&(method.name.equals("isAlive")||method.name.equals("m_6084_"));
            boolean tick=method.desc.equals("()V")&&(method.name.equals("tick")||method.name.equals("m_8119_")||method.name.equals("m_8119_Z"));
            if(node.name.equals("net/minecraft/world/entity/LivingEntity")&&method.desc.equals("(Lnet/minecraft/world/damagesource/DamageSource;F)V")&&(method.name.equals("actuallyHurt")||method.name.equals("m_6475_")))
            {
                boolean found=false;for(AbstractInsnNode insn:method.instructions.toArray())if(insn instanceof MethodInsnNode&&((MethodInsnNode)insn).name.equals("absorbKarmaDamage"))found=true;
                if(!found)for(AbstractInsnNode insn:method.instructions.toArray())if(insn instanceof MethodInsnNode)
                {
                    MethodInsnNode call=(MethodInsnNode)insn;
                    if(call.name.equals("getAbsorptionAmount")||call.name.equals("m_6103_"))
                    {
                        AbstractInsnNode before=insn.getPrevious();
                        while(before!=null&&!(before instanceof VarInsnNode&&((VarInsnNode)before).getOpcode()==Opcodes.FLOAD&&((VarInsnNode)before).var==2))before=before.getPrevious();
                        if(before!=null)
                        {InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new VarInsnNode(Opcodes.ALOAD,1));patch.add(new VarInsnNode(Opcodes.FLOAD,2));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/EngenderHooks","absorbKarmaDamage","(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",false));patch.add(new VarInsnNode(Opcodes.FSTORE,2));method.instructions.insertBefore(before,patch);changed=true;}break;
                    }
                }
            }
            if(!health&&!dead&&!alive&&!tick)continue;
            if(!tick&&!transcenHasHook(method,"transcenForcedZero"))
            {
                InsnList entry=new InsnList();LabelNode normal=new LabelNode();entry.add(new VarInsnNode(Opcodes.ALOAD,0));
                entry.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/entity/AvatarAbsoluteDamageClass","transcenForcedZero","(Ljava/lang/Object;)Z",false));
                entry.add(new JumpInsnNode(Opcodes.IFEQ,normal));entry.add(new InsnNode(health?Opcodes.FCONST_0:dead?Opcodes.ICONST_1:Opcodes.ICONST_0));
                entry.add(new InsnNode(health?Opcodes.FRETURN:Opcodes.IRETURN));entry.add(normal);entry.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
                method.instructions.insert(entry);changed=true;
            }
            String handler=health?"transcenReported":dead?"transcenDead":alive?"transcenAlive":"transcenTick";
            boolean present=false;for(AbstractInsnNode insn:method.instructions.toArray())if(insn instanceof MethodInsnNode)
            {MethodInsnNode call=(MethodInsnNode)insn;if(call.owner.equals("net/minecraft/lessiertranscen/nativecore/TranscenPatch")&&call.name.equals(handler))present=true;}
            if(present)continue;
            if(tick)
            {
                InsnList patch=new InsnList();LabelNode resume=new LabelNode();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenPatch",handler,"(Ljava/lang/Object;)Z",false));patch.add(new JumpInsnNode(Opcodes.IFNE,resume));patch.add(new InsnNode(Opcodes.RETURN));patch.add(resume);patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(patch);
            }else for(AbstractInsnNode instruction:method.instructions.toArray())if(instruction.getOpcode()==(health?Opcodes.FRETURN:Opcodes.IRETURN))
            {
                InsnList patch=new InsnList();patch.add(new VarInsnNode(Opcodes.ALOAD,0));patch.add(new InsnNode(Opcodes.SWAP));patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"net/minecraft/lessiertranscen/nativecore/TranscenPatch",handler,health?"(Ljava/lang/Object;F)F":"(Ljava/lang/Object;Z)Z",false));method.instructions.insertBefore(instruction,patch);
            }
            changed=true;
        }
        changed|=TranscenProvenance.transcenApply(node,loader);
        changed|=AllReturnClass.transcenGuard(node,loader);
        if(!changed)return null;
        if(node.version<50)return null;
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
    private static final void transcenInstallRenderer(MethodNode target)
    {
        String resource="/net/minecraft/lessiertranscen/client/AvatarAbsoluteKillRenderClass.class";
        try(java.io.InputStream stream=TranscenPatch.class.getResourceAsStream(resource))
        {
            if(stream==null)throw new IllegalStateException("Independent render template unavailable");
            ClassNode template=new ClassNode();new ClassReader(stream.readAllBytes()).accept(template,0);
            for(MethodNode source:template.methods)if(source.name.equals("transcenRender"))
            {
                int calls=0;
                for(AbstractInsnNode insn:source.instructions)if(insn instanceof MethodInsnNode)
                {MethodInsnNode call=(MethodInsnNode)insn;if(call.owner.equals("net/minecraft/client/renderer/entity/EntityRenderer")&&(call.name.equals("render")||call.name.equals("m_7392_")))calls++;}
                if(calls!=2)throw new IllegalStateException("Render template must retain both vanilla renderer call sites: "+calls);
                target.instructions=source.instructions;target.tryCatchBlocks=source.tryCatchBlocks;
                target.localVariables=source.localVariables;target.maxStack=source.maxStack;target.maxLocals=source.maxLocals;
                target.visibleLocalVariableAnnotations=source.visibleLocalVariableAnnotations;target.invisibleLocalVariableAnnotations=source.invisibleLocalVariableAnnotations;
                AvatarDefense1.transcenEvent("ENTITY_RENDER_REPLACED","Java ASM; independent implementation; vanilla render calls="+calls);
                return;
            }
            throw new IllegalStateException("Independent renderer entry not found");
        }catch(java.io.IOException failure)
        {throw new IllegalStateException("Cannot read independent render template",failure);}
    }
    private static final boolean transcenHasHook(MethodNode method,String name)
    {for(AbstractInsnNode instruction:method.instructions)if(instruction instanceof MethodInsnNode)
    {MethodInsnNode call=(MethodInsnNode)instruction;if(call.owner.startsWith("net/minecraft/lessiertranscen/")&&call.name.equals(name))return true;}return false;}
}
