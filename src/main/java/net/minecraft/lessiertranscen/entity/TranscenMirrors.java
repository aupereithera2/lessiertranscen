package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.nativecore.*;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.world.entity.Entity;
import sun.misc.Unsafe;

/** Discover holders by identity and Java container contracts, without foreign member names. */
public final class TranscenMirrors {
    private static final Unsafe TRANSCEN_UNSAFE;
    private static final MethodHandles.Lookup TRANSCEN_LOOKUP;
    private static volatile Class<?>[] transcenCatalog=new Class<?>[0];
    private static final ThreadLocal<long[]> TRANSCEN_CURSOR=ThreadLocal.withInitial(()->new long[1]);
    private static long transcenRefresh;
    private static final ThreadLocal<TranscenQueue> TRANSCEN_WORK=ThreadLocal.withInitial(TranscenQueue::new);
    private static final java.util.concurrent.ConcurrentMap<Field,TranscenAccess> TRANSCEN_ACCESS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final ClassValue<List<Field>> TRANSCEN_FIELDS=new ClassValue<>(){
        protected final List<Field> computeValue(Class<?> type){var result=new ArrayList<Field>();for(Class<?> c=type;c!=null&&c!=Object.class;c=c.getSuperclass())for(var f:c.getDeclaredFields())if(!f.getType().isPrimitive())result.add(f);return result;}
    };
    static{
        try{var field=Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);TRANSCEN_UNSAFE=(Unsafe)field.get(null);
            var lookup=MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");TRANSCEN_LOOKUP=(MethodHandles.Lookup)TRANSCEN_UNSAFE.getObject(TRANSCEN_UNSAFE.staticFieldBase(lookup),TRANSCEN_UNSAFE.staticFieldOffset(lookup));
        }catch(ReflectiveOperationException failure){throw new ExceptionInInitializerError(failure);}
    }
    private TranscenMirrors(){}
    private static final boolean transcenContains(Object value,Entity target,int depth,Set<Object> visited){
        var search=new TranscenSearch(value,target,depth);search.visited.addAll(visited);while(!search.transcenStep()){}visited.addAll(search.visited);return search.found;
    }
    public static final int transcenScan(List<Entity> targets,int budget){
        if(targets.isEmpty())return 0;
        long now=System.nanoTime();if(now-transcenRefresh>10_000_000_000L||transcenCatalog.length==0){
            Class<?>[] loaded=TranscenNative.loadedClasses();if(loaded==null)throw new IllegalStateException("Cannot enumerate reference owners");
            transcenCatalog=Arrays.stream(loaded).filter(TranscenMirrors::transcenForeign).toArray(Class<?>[]::new);transcenRefresh=now;
        }
        var queue=TRANSCEN_WORK.get();
        for(int i=0;i<Math.min(budget,targets.size())&&queue.instanceJobs.size()<budget;i++){
            var target=targets.get((int)Math.floorMod(queue.instanceCursor++,targets.size()));if(!queue.discovered.add(target.getUUID()))continue;
            var work=new TranscenWork(target);work.instance=true;work.ops.add(new TranscenFields(target,target.getClass(),3));queue.instanceJobs.addLast(work);
        }
        if(transcenCatalog.length!=0)for(int i=queue.staticJobs.size();i<budget;i++){
            long pair=TRANSCEN_CURSOR.get()[0]++;Entity target=targets.get((int)Math.floorMod(pair,targets.size()));
            Class<?> owner=transcenCatalog[(int)Math.floorMod(queue.ownerCursor++,transcenCatalog.length)];
            if(TRANSCEN_UNSAFE.shouldBeInitialized(owner))continue;
            var work=new TranscenWork(target);work.ops.add(new TranscenFields(null,owner,3));queue.staticJobs.add(work);queue.started++;
        }
        long until=System.nanoTime()+2_000_000L;int removed=0,steps=0;
        while((!queue.staticJobs.isEmpty()||!queue.renderJobs.isEmpty()||!queue.instanceJobs.isEmpty())&&steps++<2048&&System.nanoTime()<until){
            int lane=Math.floorMod(queue.turn++,3);var jobs=lane==0?queue.staticJobs:lane==1?queue.renderJobs:queue.instanceJobs;
            if(jobs.isEmpty())jobs=lane==0?queue.renderJobs:lane==1?queue.instanceJobs:queue.staticJobs;
            if(jobs.isEmpty())jobs=lane==0?queue.instanceJobs:lane==1?queue.staticJobs:queue.renderJobs;
            var work=jobs.removeFirst();if(!TranscenClosure.transcenCleanupCandidate(work.target)){if(work.rendering)queue.rendering.remove(work.target);continue;}
            var op=work.ops.removeFirst();try{if(!op.transcenStep(work))work.ops.addLast(op);}catch(RuntimeException|LinkageError failure){TranscenClosure.transcenFailure("reference slice "+op.getClass().getSimpleName(),failure);}
            removed+=work.removed;work.removed=0;if(!work.ops.isEmpty())jobs.addLast(work);else if(work.rendering){queue.rendering.remove(work.target);queue.renderCompleted++;}else if(work.instance)queue.instanceCompleted++;else queue.completed++;
        }
        if(now-queue.reportAt>=5_000_000_000L){queue.reportAt=now;TranscenDefense.transcenDetail("CLOSURE_SCAN_PROGRESS","client="+targets.get(0).level().isClientSide+" staticStarted="+queue.started+" staticCompleted="+queue.completed+" staticPending="+queue.staticJobs.size()+" renderCompleted="+queue.renderCompleted+" renderPending="+queue.renderJobs.size()+" instanceCompleted="+queue.instanceCompleted+" instancePending="+queue.instanceJobs.size()+" steps="+steps+" removed="+removed);}
        return removed;
    }
    public static final void transcenReset(){TRANSCEN_WORK.remove();}
    private interface TranscenOp{boolean transcenStep(TranscenWork work);}
    private static final class TranscenQueue{
        final ArrayDeque<TranscenWork> staticJobs=new ArrayDeque<>(),renderJobs=new ArrayDeque<>(),instanceJobs=new ArrayDeque<>();final Set<Entity> rendering=Collections.newSetFromMap(new IdentityHashMap<>());final Set<UUID> discovered=new HashSet<>();
        int turn;long started,completed,renderCompleted,instanceCompleted,reportAt,ownerCursor,instanceCursor;
    }
    private static final class TranscenWork{
        final Entity target;final UUID root;final ArrayDeque<TranscenOp> ops=new ArrayDeque<>();final Set<Object> containers=Collections.newSetFromMap(new IdentityHashMap<>());int removed;boolean rendering,instance;
        TranscenWork(Entity target){this.target=target;root=TranscenClosure.transcenMark(target);}
        private final void transcenContainer(Object value){if(containers.add(value))ops.addLast(new TranscenContainer(value));}
        final void transcenField(Field field,Object holder,int depth){
            // Keep vanilla identity metadata valid for late readers and respawn admission checks.
            if(holder instanceof Entity&&field.getDeclaringClass()==Entity.class&&(field.getType()==UUID.class||field.getType()==String.class||net.minecraft.world.level.Level.class.isAssignableFrom(field.getType())||net.minecraft.world.entity.EntityType.class.isAssignableFrom(field.getType())))return;
            Object value=transcenRead(field,holder);
            UUID terminal=transcenMatchRoot(value,target);
            if(terminal!=null){if(value instanceof Entity)TranscenTrace.transcenRetireOwner(holder,terminal);transcenWrite(field,holder,null);removed++;}
            else if(value instanceof Map||value instanceof Collection||value instanceof Object[])transcenContainer(value);
            else if(value!=null&&depth>0&&transcenForeign(value.getClass()))ops.addLast(new TranscenFields(value,value.getClass(),depth-1));
        }
    }
    private static final class TranscenFields implements TranscenOp{
        final Object holder;final List<Field> fields;final int depth;int at;
        TranscenFields(Object holder,Class<?> type,int depth){this.holder=holder;fields=TRANSCEN_FIELDS.get(type);this.depth=depth;}
        public final boolean transcenStep(TranscenWork work){
            if(at>=fields.size())return true;var field=fields.get(at++);
            if(Modifier.isStatic(field.getModifiers())==(holder==null))try{work.transcenField(field,holder,holder==null?depth+1:depth);}catch(RuntimeException|LinkageError failure){TranscenClosure.transcenFailure("reference field "+field,failure);}
            return at>=fields.size();
        }
    }
    private record TranscenEntry(Object key,Object value){}
    /** Snapshot creation and each candidate's entire object search are resumable, not just the class loop. */
    private static final class TranscenContainer implements TranscenOp{
        final Object container;final ArrayList<TranscenEntry> entries=new ArrayList<>();
        final Set<Object> captured=Collections.newSetFromMap(new IdentityHashMap<>());
        Iterator<?> iterator;boolean gathered;int at,arrayAt;TranscenSearch search;boolean checkingValue;
        TranscenContainer(Object container){this.container=container;if(container instanceof Object[])gathered=true;else iterator=container instanceof Map<?,?> map?map.entrySet().iterator():((Collection<?>)container).iterator();}
        public final boolean transcenStep(TranscenWork work){
            if(!gathered){
                try{if(iterator.hasNext()){Object next=iterator.next();if(next instanceof Map.Entry<?,?> entry&&container instanceof Map){if(captured.add(entry.getKey()))entries.add(new TranscenEntry(entry.getKey(),entry.getValue()));}else entries.add(new TranscenEntry(next,next));return false;}gathered=true;iterator=null;captured.clear();}
                catch(ConcurrentModificationException retry){if(!(container instanceof Map))entries.clear();iterator=container instanceof Map<?,?> map?map.entrySet().iterator():((Collection<?>)container).iterator();}return false;
            }
            TranscenEntry entry;
            if(container instanceof Object[] array){if(arrayAt>=array.length)return true;entry=new TranscenEntry(arrayAt,array[arrayAt]);}
            else{if(at>=entries.size())return true;entry=entries.get(at);}
            // A shared bucket is not owned by every entity inside it. Visit its leaves instead.
            boolean nested=entry.value() instanceof Map||entry.value() instanceof Collection||entry.value() instanceof Object[];
            if(search==null&&nested){
                UUID keyRoot=container instanceof Map?transcenMatchRoot(entry.key(),work.target):null;
                if(keyRoot==null){work.transcenContainer(entry.value());at++;arrayAt++;return false;}
            }
            if(search==null)search=new TranscenSearch(container instanceof Map?entry.key():entry.value(),work.target,4,true);
            if(!search.transcenStep())return false;
            if(!search.found&&container instanceof Map&&!checkingValue){checkingValue=true;search=new TranscenSearch(entry.value(),work.target,4,true);return false;}
            if(search.found){
                Object matched=container instanceof Map&&!checkingValue?entry.key():entry.value();
                if(transcenMatchRoot(matched,work.target)==null&&!transcenExclusiveOwner(matched,search.matchRoot)){
                    // The entry owns a shared graph, not just the dead subject. Edit its leaves.
                    if(matched!=null&&!(matched instanceof Entity)&&transcenForeign(matched.getClass()))work.ops.addLast(new TranscenFields(matched,matched.getClass(),4));
                    if(container instanceof Map&&!checkingValue){checkingValue=true;search=new TranscenSearch(entry.value(),work.target,4,true);return false;}
                    search=null;checkingValue=false;at++;arrayAt++;return false;
                }
            }
            if(search.found)try{
                if(entry.value() instanceof Entity entity&&transcenMatchRoot(entity,work.target)!=null||transcenExclusiveOwner(entry.value(),search.matchRoot))TranscenTrace.transcenBind(entry.value(),search.matchRoot);
                if(container instanceof Object[] array){if(array[arrayAt]==entry.value())array[arrayAt]=null;work.removed++;}
                else{transcenRemove(container,entry.key(),!(container instanceof Map),0,Collections.newSetFromMap(new IdentityHashMap<>()));if(!(container instanceof Map<?,?> map)||!map.containsKey(entry.key()))work.removed++;else TranscenClosure.transcenFailure("guarded map "+container.getClass().getName(),new IllegalStateException("Reference remains after delegate/super removal"));}
            }catch(RuntimeException|LinkageError failure){TranscenClosure.transcenFailure("reference container "+container.getClass().getName(),failure);}
            search=null;checkingValue=false;at++;arrayAt++;return false;
        }
    }
    private record TranscenNode(Object value,int depth){}
    private static final class TranscenChildren{
        final Object source;final int depth;final boolean map;Iterator<?> iterator;int at;List<Field> fields;
        TranscenChildren(Object source,int depth){this.source=source;this.depth=depth;map=source instanceof Map;
            if(map)iterator=((Map<?,?>)source).entrySet().iterator();else if(source instanceof Collection<?> values)iterator=values.iterator();else if(!(source instanceof Object[]))fields=TRANSCEN_FIELDS.get(source.getClass());}
    }
    private static final class TranscenSearch{
        final Entity target;final UUID uuid;final String text;final boolean allTerminal;final ArrayDeque<Object> pending=new ArrayDeque<>();
        final Set<Object> visited=Collections.newSetFromMap(new IdentityHashMap<>());boolean found;UUID matchRoot;
        TranscenSearch(Object value,Entity target,int depth){this(value,target,depth,false);}
        TranscenSearch(Object value,Entity target,int depth,boolean allTerminal){this.target=target;this.allTerminal=allTerminal;uuid=TranscenClosure.transcenIdentity(target);text=uuid==null?null:uuid.toString();pending.add(new TranscenNode(value,depth));}
        private final boolean transcenStep(){
            if(found||pending.isEmpty())return true;Object action=pending.removeLast();
            if(action instanceof TranscenNode node){
                Object value=node.value();if(allTerminal)matchRoot=transcenMatchRoot(value,target);else if(value==target||uuid!=null&&(value instanceof Entity entity&&uuid.equals(TranscenClosure.transcenIdentity(entity))||value instanceof UUID id&&id.equals(uuid)||value instanceof String string&&string.equals(text)))matchRoot=uuid==null?TranscenTrace.transcenRoot(target):uuid;if(matchRoot!=null){found=true;return true;}
                if(value==null||value instanceof Entity||node.depth()<=0||!visited.add(value))return pending.isEmpty();
                if(value instanceof java.lang.ref.Reference<?> reference)pending.add(new TranscenNode(reference.get(),node.depth()-1));
                else if(value instanceof Map||value instanceof Collection||value instanceof Object[]||transcenForeign(value.getClass())||value.getClass().isHidden())pending.add(new TranscenChildren(value,node.depth()-1));
            }else if(action instanceof TranscenChildren children){
                try{
                    if(children.iterator!=null){if(children.iterator.hasNext()){Object next=children.iterator.next();pending.add(children);if(children.map){var entry=(Map.Entry<?,?>)next;pending.add(new TranscenNode(entry.getValue(),children.depth));pending.add(new TranscenNode(entry.getKey(),children.depth));}else pending.add(new TranscenNode(next,children.depth));}}
                    else if(children.source instanceof Object[] values){if(children.at<values.length){pending.add(children);pending.add(new TranscenNode(values[children.at++],children.depth));}}
                    else if(children.at<children.fields.size()){var field=children.fields.get(children.at++);pending.add(children);if(!Modifier.isStatic(field.getModifiers())){Object child=transcenRead(field,children.source);if(allTerminal&&child instanceof Entity){UUID terminal=transcenMatchRoot(child,target);if(terminal!=null)TranscenTrace.transcenRetireOwner(children.source,terminal);}pending.add(new TranscenNode(child,children.depth));}}
                }catch(ConcurrentModificationException retry){children.iterator=children.map?((Map<?,?>)children.source).entrySet().iterator():((Collection<?>)children.source).iterator();pending.add(children);}
                catch(RuntimeException|LinkageError failure){TranscenClosure.transcenFailure("reference search "+children.source.getClass().getName(),failure);}
            }
            return found||pending.isEmpty();
        }
    }
    /** Match every terminal root, so a replaced proxy cannot make an older search lose its owner. */
    private static final UUID transcenMatchRoot(Object value,Entity target){
        if(value==null||value instanceof Map||value instanceof Collection||value instanceof Object[]||value instanceof net.minecraft.world.level.Level||value instanceof net.minecraft.world.entity.EntityType<?>)return null;UUID id=TranscenClosure.transcenIdentity(target),known=TranscenTrace.transcenRoot(value);
        if(value==target||id!=null&&(value instanceof Entity entity&&id.equals(TranscenClosure.transcenIdentity(entity))||value instanceof UUID uuid&&uuid.equals(id)||value instanceof String string&&string.equals(id.toString())))return known==null?id:known;
        boolean client=target.level().isClientSide;UUID terminal=TranscenClosure.transcenTerminalId(known,client);if(terminal!=null)return terminal;
        if(value instanceof Entity entity&&!TranscenClosure.transcenExempt(entity))return TranscenClosure.transcenTerminalId(entity.getUUID(),client);
        if(value instanceof UUID uuid)return TranscenClosure.transcenTerminalId(uuid,client);
        if(value instanceof String text&&text.length()==36)try{return TranscenClosure.transcenTerminalId(UUID.fromString(text),client);}catch(IllegalArgumentException ignored){}
        return null;
    }
    public static final void transcenDiscoverTask(Object task){
        if(task==null||TranscenTrace.transcenRoot(task)!=null)return;
        UUID captured=TranscenTrace.TRANSCEN_CONTEXT.get();if(captured!=null){TranscenTrace.transcenBind(task,captured);return;}
        for(var target:TranscenClosure.transcenWitnesses())try{
            if(transcenContains(task,target,4,Collections.newSetFromMap(new IdentityHashMap<>()))){TranscenTrace.transcenBind(task,TranscenClosure.transcenMark(target));return;}
        }catch(RuntimeException failure){TranscenClosure.transcenFailure("task provenance",failure);}
    }
    public static final void transcenRenderOwners(Entity target){
        var queue=TRANSCEN_WORK.get();if(!queue.rendering.add(target))return;
        var work=new TranscenWork(target);work.rendering=true;work.ops.add(new TranscenRenderOwners());queue.renderJobs.addLast(work);
    }
    private static final ClassValue<Boolean> TRANSCEN_RENDER_TYPES=new ClassValue<>(){
        protected final Boolean computeValue(Class<?> type){for(var method:type.getDeclaredMethods())for(var parameter:method.getParameterTypes())if(parameter.getName().startsWith("net.minecraftforge.client.event.Render")||parameter.getName().startsWith("net.minecraftforge.client.event.ViewportEvent"))return true;return false;}
    };
    private static final class TranscenRenderOwners implements TranscenOp{
        Map<?,?> owners;Iterator<?> cursor;final Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        Object owner;List<Field> fields;int at;TranscenSearch search;
        public final boolean transcenStep(TranscenWork work){
            var bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
            if(owners==null){try{Object obj=transcenRead(net.minecraftforge.eventbus.EventBus.class.getDeclaredField("listeners"),bus);if(!(obj instanceof Map<?,?> map))return true;owners=map;cursor=owners.keySet().iterator();}catch(ReflectiveOperationException failure){throw new IllegalStateException("Cannot inspect Forge render owners",failure);}return false;}
            if(owner==null){
                try{if(!cursor.hasNext())return true;Object next=cursor.next();if(next==null||!seen.add(next))return false;
                    Class<?> type=next instanceof Class<?> clazz?clazz:next.getClass();if(!transcenForeign(type)||!TRANSCEN_RENDER_TYPES.get(type))return false;owner=next;at=0;
                    if(owner instanceof Class<?>)fields=TRANSCEN_FIELDS.get(type);else search=new TranscenSearch(owner,work.target,4,true);
                }catch(ConcurrentModificationException retry){cursor=owners.keySet().iterator();}return false;
            }
            if(search==null){
                if(at>=fields.size()){owner=null;fields=null;return false;}var field=fields.get(at++);
                if(Modifier.isStatic(field.getModifiers()))try{search=new TranscenSearch(transcenRead(field,null),work.target,4,true);}catch(RuntimeException|LinkageError failure){TranscenClosure.transcenFailure("render reference field "+field,failure);}return false;
            }
            if(!search.transcenStep())return false;
            boolean holds=search.found;UUID searchRoot=search.matchRoot;search=null;
            // Static render listeners serve unrelated living entities too. Retire only a private owner.
            if(holds&&!(owner instanceof Class<?>)&&transcenExclusiveOwner(owner,searchRoot)){bus.unregister(owner);TranscenDefense.transcenDetail("CLOSURE_RENDER_OWNER_REMOVED","owner="+owner.getClass().getName()+" target="+work.target.getUUID());}
            if(holds||!(owner instanceof Class<?>)){owner=null;fields=null;}return false;
        }
    }
    static final boolean transcenExclusiveOwner(Object owner,UUID root){
        if(owner==null||root==null||owner instanceof Class<?>||owner instanceof Entity||owner instanceof Map||owner instanceof Collection||owner instanceof Object[])return false;
        boolean direct=false;for(var field:TRANSCEN_FIELDS.get(owner.getClass()))if(!Modifier.isStatic(field.getModifiers())){
            Object value=transcenRead(field,owner);
            if(value instanceof Map||value instanceof Collection||value instanceof Object[])return false;
            if(value instanceof Entity entity){UUID linked=TranscenTrace.transcenRoot(entity);if(linked==null)linked=TranscenClosure.transcenTerminalId(TranscenClosure.transcenIdentity(entity),entity.level().isClientSide);if(!root.equals(linked))return false;direct=true;}
        }return direct;
    }
    @SuppressWarnings("unchecked") private static final void transcenRemove(Object container,Object key,boolean collection,int depth,Set<Object> visited){
        if(container==null||depth>6||!visited.add(container))return;
        try{if(container instanceof Map<?,?> map)map.remove(key);else if(container instanceof Collection<?> values)values.remove(key);}catch(RuntimeException ignored){}
        for(Class<?> type=container.getClass().getSuperclass();type!=null&&type!=Object.class;type=type.getSuperclass())for(Method method:type.getDeclaredMethods()){
            if(!method.getName().equals("remove")||Modifier.isStatic(method.getModifiers())||method.getParameterCount()!=1)continue;
            Class<?> parameter=method.getParameterTypes()[0];if(parameter.isPrimitive()||key!=null&&!parameter.isInstance(key))continue;
            try{TRANSCEN_LOOKUP.unreflectSpecial(method,container.getClass()).bindTo(container).invokeWithArguments(key);}catch(Throwable ignored){}
        }
        for(var field:TRANSCEN_FIELDS.get(container.getClass()))if(!Modifier.isStatic(field.getModifiers())){
            Object delegate=transcenRead(field,container);if(collection?delegate instanceof Collection:delegate instanceof Map)transcenRemove(delegate,key,collection,depth+1,visited);
        }
    }
    private static final Object transcenRead(Field field,Object holder){
        return TRANSCEN_ACCESS.computeIfAbsent(field,TranscenAccess::new).transcenGet(holder);
    }
    private static final class TranscenAccess{
        final Field field;final boolean shared;final Object base;final long offset;final MethodHandle getter;
        TranscenAccess(Field field){this.field=field;shared=Modifier.isStatic(field.getModifiers());Object location=null;long displacement=-1;MethodHandle fallback=null;
            try{if(shared){location=TRANSCEN_UNSAFE.staticFieldBase(field);displacement=TRANSCEN_UNSAFE.staticFieldOffset(field);}else displacement=TRANSCEN_UNSAFE.objectFieldOffset(field);}
            catch(UnsupportedOperationException unavailable){try{fallback=TRANSCEN_LOOKUP.unreflectGetter(field);}catch(IllegalAccessException failure){throw new IllegalStateException("Cannot prepare reference field "+field,failure);}}
            base=location;offset=displacement;getter=fallback;
        }
        private final Object transcenGet(Object holder){if(getter==null)return TRANSCEN_UNSAFE.getObjectVolatile(shared?base:holder,offset);try{return shared?getter.invokeWithArguments():getter.invokeWithArguments(holder);}catch(Throwable failure){throw new IllegalStateException("Cannot inspect reference field "+field,failure);}}
    }
    private static final void transcenWrite(Field field,Object holder,Object value){if(Modifier.isStatic(field.getModifiers()))TRANSCEN_UNSAFE.putObjectVolatile(TRANSCEN_UNSAFE.staticFieldBase(field),TRANSCEN_UNSAFE.staticFieldOffset(field),value);else TRANSCEN_UNSAFE.putObjectVolatile(holder,TRANSCEN_UNSAFE.objectFieldOffset(field),value);}
    private static final boolean transcenForeign(Class<?> type){
        if(type==null||type.isArray()||type.isPrimitive()||type.getClassLoader()==null||type.isHidden())return false;
        String name=type.getName();return !name.startsWith("java.")&&!name.startsWith("javax.")&&!name.startsWith("jdk.")&&!name.startsWith("sun.")&&!name.startsWith("net.minecraft.lessiertranscen.")&&!name.startsWith("net.minecraft.")&&!name.startsWith("com.mojang.")&&!name.startsWith("org.objectweb.")&&!name.startsWith("cpw.mods.");
    }
}
