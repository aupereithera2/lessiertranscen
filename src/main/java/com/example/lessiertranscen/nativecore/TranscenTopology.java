package com.example.lessiertranscen.nativecore;

import com.example.lessiertranscen.entity.*;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;

/** Guards the actual vanilla stores. Removing an entry is refused before it disappears. */
public final class TranscenTopology {
    private TranscenTopology() {}
    public static boolean transcenProtected(Object value) {
        return value instanceof TranscenZombieAvatar avatar && avatar.transcenRegistered() && !avatar.transcenDismissed() && TranscenNative.read(avatar)>0;
    }
    public static void transcenRemoval(Entity entity,Entity.RemovalReason value) {if(value==null||!transcenProtected(entity))entity.removalReason=value;}
    public static void transcenCallback(Entity entity,EntityInLevelCallback value) {
        if(transcenProtected(entity)&&value==EntityInLevelCallback.NULL)return;
        entity.levelCallback=entity instanceof TranscenZombieAvatar&&value!=EntityInLevelCallback.NULL&&!(value instanceof TranscenCallback)?new TranscenCallback(entity,value):value;
    }
    public static Entity.RemovalReason transcenRemovalCheck(Entity entity){return transcenProtected(entity)&&entity.removalReason==null?Entity.RemovalReason.DISCARDED:entity.removalReason;}
    private record TranscenCallback(Entity entity,EntityInLevelCallback delegate) implements EntityInLevelCallback {
        public void onMove(){delegate.onMove();}
        public void onRemove(Entity.RemovalReason reason){if(!transcenProtected(entity))delegate.onRemove(reason);}
    }
    public static void transcenAdded(Entity entity,boolean value) {if(value||!transcenProtected(entity))entity.isAddedToWorld=value;}
    public static void transcenValid(Entity entity,boolean value) {if(value)entity.reviveCaps();else if(!transcenProtected(entity))entity.invalidateCaps();}
    private static boolean transcenPositionBlocked(Entity entity){return transcenProtected(entity)&&!((TranscenZombieAvatar)entity).transcenPositionAllowed();}
    public static void transcenPosition(Entity entity,net.minecraft.world.phys.Vec3 value){if(!transcenPositionBlocked(entity))entity.position=value;}
    public static void transcenBlockPosition(Entity entity,net.minecraft.core.BlockPos value){if(!transcenPositionBlocked(entity))entity.blockPosition=value;}
    public static void transcenChunkPosition(Entity entity,net.minecraft.world.level.ChunkPos value){if(!transcenPositionBlocked(entity))entity.chunkPosition=value;}
    public static void transcenBox(Entity entity,net.minecraft.world.phys.AABB value){if(!transcenPositionBlocked(entity))entity.bb=value;}
    private static boolean transcenRotationBlocked(Entity entity){return transcenProtected(entity)&&!((TranscenZombieAvatar)entity).transcenRotationAllowed();}
    public static void transcenYaw(Entity entity,float value){if(!transcenRotationBlocked(entity))entity.yRot=value;}
    public static void transcenPitch(Entity entity,float value){if(!transcenRotationBlocked(entity))entity.xRot=value;}
    public static void transcenHead(Entity entity,float value){if(!transcenRotationBlocked(entity))((net.minecraft.world.entity.LivingEntity)entity).yHeadRot=value;}
    public static void transcenBody(Entity entity,float value){if(!transcenRotationBlocked(entity))((net.minecraft.world.entity.LivingEntity)entity).yBodyRot=value;}
    // LivingEntity normalizes interpolation angles with +/-360 loops. Equivalent-angle writes
    // must complete or the vanilla loop spins forever, even when the entity is idle.
    public static void transcenOldYaw(Entity entity,float value){if(!transcenRotationBlocked(entity)||value==entity.getYRot()||value==entity.yRotO+360F||value==entity.yRotO-360F)entity.yRotO=value;}
    public static void transcenOldPitch(Entity entity,float value){if(!transcenRotationBlocked(entity)||value==entity.getXRot()||value==entity.xRotO+360F||value==entity.xRotO-360F)entity.xRotO=value;}
    public static void transcenOldHead(Entity entity,float value){var living=(net.minecraft.world.entity.LivingEntity)entity;if(!transcenRotationBlocked(entity)||value==living.yHeadRot||value==living.yHeadRotO+360F||value==living.yHeadRotO-360F)living.yHeadRotO=value;}
    public static void transcenOldBody(Entity entity,float value){var living=(net.minecraft.world.entity.LivingEntity)entity;if(!transcenRotationBlocked(entity)||value==living.yBodyRot||value==living.yBodyRotO+360F||value==living.yBodyRotO-360F)living.yBodyRotO=value;}
    private static boolean transcenStored(Object value){return transcenProtected(value)||value instanceof net.minecraft.server.level.ChunkMap.TrackedEntity tracked&&transcenProtected(tracked.entity);}
    @SuppressWarnings({"unchecked","rawtypes"})
    private static Int2ObjectMap transcenMergeIds(Int2ObjectMap old,Int2ObjectMap incoming){
        Int2ObjectMap result=incoming;
        if(old!=null)for(Object object:old.int2ObjectEntrySet()){
            var entry=(Int2ObjectMap.Entry)object;
            if(transcenStored(entry.getValue())&&result.get(entry.getIntKey())!=entry.getValue()){
                if(result==incoming)result=new Int2ObjectOpenHashMap(incoming);
                result.put(entry.getIntKey(),entry.getValue());
            }
        }
        return transcenIds(result,(key,value)->transcenStored(value));
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static List transcenMergeList(List old,List incoming){
        List result=incoming;
        if(old!=null)for(Object value:old)if(transcenSectionProtected(value)&&!result.contains(value)){
            if(result==incoming)result=new ArrayList(incoming);result.add(value);
        }
        return transcenList(result,TranscenTopology::transcenSectionProtected);
    }
    /** Field replacement is guarded as well as remove/clear; replacement stores retain protected entries. */
    @SuppressWarnings({"unchecked","rawtypes"})
    public static Object transcenStorage(Object owner,Object proposed,String field){
        if(proposed==null)return proposed;
        if(owner instanceof net.minecraft.world.level.entity.EntityLookup lookup){
            if(field.equals("byId")||field.equals("f_156807_"))return transcenMergeIds(lookup.byId,(Int2ObjectMap)proposed);
            if(field.equals("byUuid")||field.equals("f_156808_")){
                Map next=(Map)proposed;if(lookup.byUuid!=null)for(Object object:lookup.byUuid.entrySet()){
                    var entry=(Map.Entry)object;if(transcenProtected(entry.getValue())&&next.get(entry.getKey())!=entry.getValue()){
                        if(next==proposed)next=new HashMap(next);next.put(entry.getKey(),entry.getValue());
                    }
                }
                return transcenMap(next,(key,value)->transcenProtected(value));
            }
        }
        if(owner instanceof net.minecraft.world.level.entity.EntityTickList ticks&&(field.equals("active")||field.equals("f_156903_")))return transcenMergeIds(ticks.active,(Int2ObjectMap)proposed);
        if(owner instanceof net.minecraft.server.level.ChunkMap map&&(field.equals("entityMap")||field.equals("f_140150_")))return transcenMergeIds(map.entityMap,(Int2ObjectMap)proposed);
        if(owner instanceof net.minecraft.world.level.entity.PersistentEntitySectionManager manager&&(field.equals("knownUuids")||field.equals("f_157491_"))){
            Set<UUID> next=(Set<UUID>)proposed;
            if(manager.knownUuids!=null)for(Object value:manager.knownUuids)if(value instanceof UUID uuid&&TranscenAnchor.transcenKnownUuid(uuid)&&!next.contains(uuid)){
                if(next==proposed)next=new HashSet<>(next);next.add(uuid);
            }
            return transcenSet(next,TranscenAnchor::transcenKnownUuid);
        }
        if(owner instanceof net.minecraft.server.level.ServerLevel world&&(field.equals("navigatingMobs")||field.equals("f_143246_"))){
            Set next=(Set)proposed;if(world.navigatingMobs!=null)for(var entity:world.navigatingMobs)if(transcenProtected(entity)&&!next.contains(entity)){
                if(next==proposed)next=new HashSet(next);next.add(entity);
            }
            return transcenSet(next,TranscenTopology::transcenProtected);
        }
        if(owner instanceof net.minecraft.util.ClassInstanceMultiMap storage){
            if(field.equals("allInstances")||field.equals("f_13529_"))return transcenMergeList(storage.allInstances,(List)proposed);
            if(field.equals("byClass")||field.equals("f_13527_")){
                Map<Class<?>,List<Object>> next=(Map)proposed;
                if(storage.byClass!=null)for(Object object:storage.byClass.entrySet()){
                    var entry=(Map.Entry<Class<?>,List<Object>>)object;
                    if(entry.getValue().stream().anyMatch(TranscenTopology::transcenSectionProtected)){
                        if(next==proposed)next=new HashMap<>(next);
                        next.put(entry.getKey(),transcenMergeList(entry.getValue(),next.getOrDefault(entry.getKey(),List.of())));
                    }
                }
                return transcenTypes(next);
            }
        }
        return proposed;
    }

    public static <K,V> Map<K,V> transcenMap(Map<K,V> source,BiPredicate<K,V> protectedEntry) {
        if(source instanceof TranscenMap)return source;
        return new TranscenMap<>(source,protectedEntry);
    }
    public static <V> Int2ObjectMap<V> transcenIds(Int2ObjectMap<V> source,BiPredicate<Integer,V> protectedEntry) {
        return source instanceof TranscenIds?source:new TranscenIds<>(source,protectedEntry);
    }
    public static <V> List<V> transcenList(List<V> source,Predicate<V> protectedValue) {
        return source instanceof TranscenList?source:new TranscenList<>(source,protectedValue);
    }
    public static boolean transcenSectionProtected(Object value){return transcenProtected(value)&&!((TranscenZombieAvatar)value).transcenPositionAllowed();}
    public static <V> Map<Class<?>,List<V>> transcenTypes(Map<Class<?>,List<V>> source){
        return source instanceof TranscenTypes?source:new TranscenTypes<>(source);
    }
    public static <V> Set<V> transcenSet(Set<V> source,Predicate<V> protectedValue) {
        if(source instanceof TranscenSet)return source;
        return new TranscenSet<>(source,protectedValue);
    }
    private static final class TranscenMap<K,V> extends AbstractMap<K,V> {
        private final Map<K,V> delegate;
        private final BiPredicate<K,V> guard;
        TranscenMap(Map<K,V> source,BiPredicate<K,V> guard){this.delegate=source;this.guard=guard;}
        public int size(){return delegate.size();}
        public boolean containsKey(Object key){return delegate.containsKey(key);}
        public V get(Object key){return delegate.get(key);}
        public V put(K key,V value){V old=delegate.get(key);return old!=null&&old!=value&&guard.test(key,old)?old:delegate.put(key,value);}
        @SuppressWarnings("unchecked") public V remove(Object key){V old=delegate.get(key);return old!=null&&guard.test((K)key,old)?null:delegate.remove(key);}
        public Set<Entry<K,V>> entrySet(){return new AbstractSet<>(){
            public int size(){return delegate.size();}
            public Iterator<Entry<K,V>> iterator(){var iterator=delegate.entrySet().iterator();return new Iterator<>(){
                private Entry<K,V> current;
                public boolean hasNext(){return iterator.hasNext();}
                public Entry<K,V> next(){current=iterator.next();K key=current.getKey();return new SimpleEntry<>(key,current.getValue()){
                    public V setValue(V value){V old=TranscenMap.this.put(key,value);super.setValue(TranscenMap.this.get(key));return old;}
                };}
                public void remove(){if(current==null)throw new IllegalStateException();if(!guard.test(current.getKey(),current.getValue()))iterator.remove();current=null;}
            };}
        };}
    }
    private static final class TranscenIds<V> extends AbstractInt2ObjectMap<V> {
        private final Map<Integer,V> delegate;
        TranscenIds(Int2ObjectMap<V> source,BiPredicate<Integer,V> guard){delegate=new TranscenMap<>(source,guard);}
        public int size(){return delegate.size();}
        public boolean containsKey(int key){return delegate.containsKey(key);}
        public V get(int key){return delegate.get(key);}
        public V put(int key,V value){return delegate.put(key,value);}
        public V remove(int key){return delegate.remove(key);}
        public void clear(){delegate.clear();}
        public ObjectSet<Int2ObjectMap.Entry<V>> int2ObjectEntrySet(){return new AbstractObjectSet<>(){
            public int size(){return delegate.size();}
            public ObjectIterator<Int2ObjectMap.Entry<V>> iterator(){var iterator=delegate.entrySet().iterator();return new ObjectIterator<>(){
                public boolean hasNext(){return iterator.hasNext();}
                public Int2ObjectMap.Entry<V> next(){var entry=iterator.next();return new BasicEntry<>(entry.getKey().intValue(),entry.getValue()){
                    public V setValue(V value){return delegate.put(entry.getKey(),value);}
                };}
                public void remove(){iterator.remove();}
            };}
        };}
    }
    private static final class TranscenList<V> extends AbstractList<V> {
        private final List<V> delegate;
        private final Predicate<V> guard;
        TranscenList(List<V> source,Predicate<V> guard){delegate=source;this.guard=guard;}
        public V get(int index){return delegate.get(index);}
        public int size(){return delegate.size();}
        public V set(int index,V value){V old=get(index);return old!=value&&guard.test(old)?old:delegate.set(index,value);}
        public void add(int index,V value){delegate.add(index,value);}
        public V remove(int index){V old=get(index);return guard.test(old)?old:delegate.remove(index);}
        public boolean remove(Object value){int index=delegate.indexOf(value);if(index<0||guard.test(delegate.get(index)))return false;delegate.remove(index);return true;}
        public boolean removeIf(Predicate<? super V> filter){return delegate.removeIf(value->!guard.test(value)&&filter.test(value));}
        public void clear(){removeIf(value->true);}
        public boolean removeAll(Collection<?> values){return removeIf(values::contains);}
        public boolean retainAll(Collection<?> values){return removeIf(value->!values.contains(value));}
        protected void removeRange(int from,int to){for(int i=to-1;i>=from;i--)if(!guard.test(delegate.get(i)))delegate.remove(i);}
        public Iterator<V> iterator(){return listIterator(0);}
        public ListIterator<V> listIterator(int start){
            if(start<0||start>size())throw new IndexOutOfBoundsException(start);
            return new ListIterator<>(){
                private int cursor=start,last=-1;
                public boolean hasNext(){return cursor<size();}public boolean hasPrevious(){return cursor>0;}
                public int nextIndex(){return cursor;}public int previousIndex(){return cursor-1;}
                public V next(){if(!hasNext())throw new NoSuchElementException();last=cursor++;return get(last);}
                public V previous(){if(!hasPrevious())throw new NoSuchElementException();last=--cursor;return get(last);}
                public void remove(){if(last<0)throw new IllegalStateException();if(!guard.test(delegate.get(last))){delegate.remove(last);if(last<cursor)cursor--;}last=-1;}
                public void set(V value){if(last<0)throw new IllegalStateException();TranscenList.this.set(last,value);}
                public void add(V value){TranscenList.this.add(cursor++,value);last=-1;}
            };
        }
    }
    private static final class TranscenTypes<V> extends AbstractMap<Class<?>,List<V>> {
        private final Map<Class<?>,List<V>> delegate;
        TranscenTypes(Map<Class<?>,List<V>> source){source.replaceAll((type,list)->transcenList(list,TranscenTopology::transcenSectionProtected));delegate=transcenMap(source,(type,list)->list.stream().anyMatch(TranscenTopology::transcenSectionProtected));}
        public List<V> get(Object key){return delegate.get(key);}
        public boolean containsKey(Object key){return delegate.containsKey(key);}
        public List<V> put(Class<?> type,List<V> list){return delegate.put(type,transcenList(list,TranscenTopology::transcenSectionProtected));}
        public Set<Map.Entry<Class<?>,List<V>>> entrySet(){return delegate.entrySet();}
    }
    private static final class TranscenSet<V> extends AbstractSet<V> {
        private final Set<V> delegate;private final Predicate<V> guard;
        TranscenSet(Set<V> source,Predicate<V> guard){delegate=source;this.guard=guard;}
        public int size(){return delegate.size();}
        public boolean contains(Object value){return delegate.contains(value);}
        public boolean add(V value){return delegate.add(value);}
        public Iterator<V> iterator(){var iterator=delegate.iterator();return new Iterator<>(){
            private V current;private boolean ready;
            public boolean hasNext(){return iterator.hasNext();}
            public V next(){ready=true;return current=iterator.next();}
            public void remove(){if(!ready)throw new IllegalStateException();if(!guard.test(current))iterator.remove();ready=false;}
        };}
    }
}
