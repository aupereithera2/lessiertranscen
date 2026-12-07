package net.minecraft.lessiertranscen.entity;

import java.lang.ref.*;
import java.util.*;
import java.util.concurrent.Callable;

/** Weak identity provenance, with lexical contexts that also survive executor hand-offs. */
public final class TranscenTrace {
    private static final ReferenceQueue<Object> TRANSCEN_QUEUE=new ReferenceQueue<>();
    private static final Map<TranscenIdentity,UUID> TRANSCEN_LINKS=new HashMap<>();
    private static final Map<TranscenIdentity,UUID> TRANSCEN_RETIRED=new HashMap<>();
    private static volatile boolean transcenEnabled;
    private static final ClassValue<java.util.concurrent.atomic.AtomicBoolean> TRANSCEN_TYPES=new ClassValue<>(){protected final java.util.concurrent.atomic.AtomicBoolean computeValue(Class<?> type){return new java.util.concurrent.atomic.AtomicBoolean();}};
    static final ThreadLocal<UUID> TRANSCEN_CONTEXT=new ThreadLocal<>();
    private TranscenTrace(){}
    private static final class TranscenIdentity extends WeakReference<Object>{
        final int transcenHash;
        TranscenIdentity(Object value,boolean queued){super(value,queued?TRANSCEN_QUEUE:null);transcenHash=System.identityHashCode(value);}
        public final int hashCode(){return transcenHash;}
        public final boolean equals(Object value){return this==value||value instanceof TranscenIdentity other&&get()!=null&&get()==other.get();}
    }
    public static final synchronized void transcenBind(Object value,UUID root){
        if(value==null||root==null||value instanceof net.minecraft.world.entity.Entity entity&&TranscenClosure.transcenExempt(entity))return;
        if(value instanceof String||value instanceof Number||value instanceof Enum<?>||value instanceof Class<?>||value instanceof UUID||value instanceof Map||value instanceof Collection||value instanceof Object[]||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.world.entity.EntityType<?>||value instanceof net.minecraft.server.MinecraftServer)return;
        transcenEnabled=true;TRANSCEN_TYPES.get(value.getClass()).set(true);
        Reference<?> old;while((old=TRANSCEN_QUEUE.poll())!=null){TRANSCEN_LINKS.remove(old);TRANSCEN_RETIRED.remove(old);}
        TRANSCEN_LINKS.put(new TranscenIdentity(value,true),root);
    }
    public static final UUID transcenRoot(Object value){if(!transcenEnabled||value==null||!TRANSCEN_TYPES.get(value.getClass()).get())return null;synchronized(TranscenTrace.class){return TRANSCEN_LINKS.get(new TranscenIdentity(value,false));}}
    static final synchronized void transcenRetireOwner(Object owner,UUID root){if(!TranscenMirrors.transcenExclusiveOwner(owner,root))return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    static final synchronized void transcenFreezeController(Object owner,UUID root){if(owner==null||root==null)return;transcenBind(owner,root);TRANSCEN_RETIRED.put(new TranscenIdentity(owner,true),root);}
    static final UUID transcenRetiredRoot(Object value){if(!transcenEnabled||value==null||!TRANSCEN_TYPES.get(value.getClass()).get())return null;synchronized(TranscenTrace.class){return TRANSCEN_RETIRED.get(new TranscenIdentity(value,false));}}
    static final TranscenScope transcenEnter(UUID root){return new TranscenScope(root);}
    public static final class TranscenScope implements AutoCloseable{
        private final UUID transcenPrevious=TRANSCEN_CONTEXT.get();
        private TranscenScope(UUID root){if(root==null)TRANSCEN_CONTEXT.remove();else TRANSCEN_CONTEXT.set(root);}
        public final void close(){if(transcenPrevious==null)TRANSCEN_CONTEXT.remove();else TRANSCEN_CONTEXT.set(transcenPrevious);}
    }
    public static final void transcenLink(Object owner,Object value){
        if(!transcenEnabled)return;
        UUID root=transcenRoot(owner);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root!=null){
            // Referencing an already loaded combat target does not make it a respawn descendant.
            if(value instanceof net.minecraft.world.entity.Entity entity&&transcenRoot(entity)==null&&transcenPresent(entity))return;
            transcenBind(value,root);TranscenClosure.transcenObserve(value,root);
        }
    }
    private static final boolean transcenPresent(net.minecraft.world.entity.Entity entity){
        if(entity.level() instanceof net.minecraft.server.level.ServerLevel world)return world.entityManager.visibleEntityStorage.byId.get(entity.getId())==entity||world.entityManager.visibleEntityStorage.byUuid.get(entity.uuid)==entity;
        if(entity.level() instanceof net.minecraft.client.multiplayer.ClientLevel world)return world.entityStorage.entityStorage.byId.get(entity.getId())==entity||world.entityStorage.entityStorage.byUuid.get(entity.uuid)==entity;
        return entity.isAddedToWorld;
    }
    public static final Runnable transcenRunnable(Runnable task){
        if(task==null)return null;UUID root=transcenRoot(task);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root==null)return task;final UUID captured=root;transcenBind(task,root);
        return ()->{try(var scope=transcenEnter(captured)){task.run();}};
    }
    public static final <T> Callable<T> transcenCallable(Callable<T> task){
        if(task==null)return null;UUID root=transcenRoot(task);if(root==null)root=TRANSCEN_CONTEXT.get();
        if(root==null)return task;final UUID captured=root;transcenBind(task,root);
        return ()->{try(var scope=transcenEnter(captured)){return task.call();}};
    }
    private static final UUID transcenCapture(Object task){UUID root=transcenRoot(task);return root==null?TRANSCEN_CONTEXT.get():root;}
    public static final <T> java.util.function.Supplier<T> transcenSupplier(java.util.function.Supplier<T> task){UUID root=transcenCapture(task);if(root==null||task==null)return task;return ()->{try(var scope=transcenEnter(root)){return task.get();}};}
    public static final <T> java.util.function.Consumer<T> transcenConsumer(java.util.function.Consumer<T> task){UUID root=transcenCapture(task);if(root==null||task==null)return task;return value->{try(var scope=transcenEnter(root)){task.accept(value);}};}
    public static final <T,R> java.util.function.Function<T,R> transcenFunction(java.util.function.Function<T,R> task){UUID root=transcenCapture(task);if(root==null||task==null)return task;return value->{try(var scope=transcenEnter(root)){return task.apply(value);}};}
    public static final <T,U> java.util.function.BiConsumer<T,U> transcenBiConsumer(java.util.function.BiConsumer<T,U> task){UUID root=transcenCapture(task);if(root==null||task==null)return task;return (a,b)->{try(var scope=transcenEnter(root)){task.accept(a,b);}};}
    public static final <T,U,R> java.util.function.BiFunction<T,U,R> transcenBiFunction(java.util.function.BiFunction<T,U,R> task){UUID root=transcenCapture(task);if(root==null||task==null)return task;return (a,b)->{try(var scope=transcenEnter(root)){return task.apply(a,b);}};}
    public static final synchronized void transcenClear(){TRANSCEN_LINKS.clear();TRANSCEN_RETIRED.clear();TRANSCEN_CONTEXT.remove();transcenEnabled=false;}
}
