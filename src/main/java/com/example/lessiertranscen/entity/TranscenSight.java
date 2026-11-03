package com.example.lessiertranscen.entity;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.phys.AABB;

/** Query projections retain the registered instance without rewriting unrelated entities. */
public final class TranscenSight {
    private static final Map<Object,Level> TRANSCEN_CONTEXT=Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<LevelEntityGetter<?>,TranscenView> TRANSCEN_VIEWS=Collections.synchronizedMap(new IdentityHashMap<>());
    private TranscenSight(){}
    public static void transcenBind(Level level,LevelEntityGetter<?> getter){
        if(!TRANSCEN_CONTEXT.containsKey(level)){
            TRANSCEN_CONTEXT.put(level,level);
            for(Class<?> c=level.getClass();c!=null&&c!=Object.class;c=c.getSuperclass()){
                if(!c.getName().startsWith("net.minecraft."))continue;
                for(Field field:c.getDeclaredFields())if(PersistentEntitySectionManager.class.isAssignableFrom(field.getType())||TransientEntitySectionManager.class.isAssignableFrom(field.getType())){
                    try{field.setAccessible(true);Object manager=field.get(level);if(manager!=null)TRANSCEN_CONTEXT.put(manager,level);}
                    catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot associate vanilla entity manager",error);}
                }
            }
        }
        if(getter==null)return;
        if(TRANSCEN_CONTEXT.get(getter)==level)return;
        TRANSCEN_CONTEXT.put(getter,level);
        if(getter instanceof TranscenView view){transcenBind(level,view.transcenDelegate);return;}
        for(Class<?> c=getter.getClass();c!=null&&c!=Object.class;c=c.getSuperclass()){
            if(!c.getName().startsWith("net.minecraft."))continue;
            for(Field field:c.getDeclaredFields())if(EntityLookup.class.isAssignableFrom(field.getType())){
                try{field.setAccessible(true);Object lookup=field.get(getter);if(lookup!=null)TRANSCEN_CONTEXT.put(lookup,level);}
                catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot associate vanilla entity query",error);}
            }
        }
    }
    public static void transcenClear(Level level){synchronized(TRANSCEN_CONTEXT){TRANSCEN_CONTEXT.values().removeIf(v->v==level);}synchronized(TRANSCEN_VIEWS){TRANSCEN_VIEWS.values().removeIf(v->v.transcenWorld==level);}}
    private static Level transcenLevel(Object context){return context instanceof Level level?level:TRANSCEN_CONTEXT.get(context);}
    private static List<TranscenZombieAvatar> transcenAvatars(Object context){return TranscenPresence.transcenAll(transcenLevel(context));}
    public static EntityAccess transcenId(EntityAccess original,Object context,int id){for(var avatar:transcenAvatars(context))if(TranscenAnchor.transcenKey(avatar)==id)return avatar;return original;}
    public static EntityAccess transcenUuid(EntityAccess original,Object context,UUID id){for(var avatar:transcenAvatars(context))if(TranscenAnchor.transcenSign(avatar).equals(id))return avatar;return original;}
    public static Iterable<EntityAccess> transcenIterable(Iterable<? extends EntityAccess> original,Object context){
        var retained=transcenAvatars(context);
        return ()->new Iterator<>(){
            private final Iterator<TranscenZombieAvatar> protectedIterator=retained.iterator();
            private final Iterator<? extends EntityAccess> ordinary=original==null?Collections.emptyIterator():original.iterator();
            private EntityAccess next;
            public boolean hasNext(){
                if(next!=null)return true;
                if(protectedIterator.hasNext()){next=protectedIterator.next();return true;}
                while(ordinary.hasNext()){var entity=ordinary.next();if(entity!=null&&!retained.contains(entity)){next=entity;return true;}}
                return false;
            }
            public EntityAccess next(){if(!hasNext())throw new NoSuchElementException();var result=next;next=null;return result;}
        };
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    public static LevelEntityGetter<?> transcenView(LevelEntityGetter<?> original,Object context){
        Level level=transcenLevel(context);
        if(level==null)return original;
        transcenBind(level,original);
        return original instanceof TranscenView?original:TRANSCEN_VIEWS.computeIfAbsent(original,key->new TranscenView(level,(LevelEntityGetter)key));
    }
    private static Iterable<? extends EntityAccess> transcenContents(Object context){
        if(context instanceof EntityLookup<?> lookup)return lookup.getAllEntities();
        if(context instanceof LevelEntityGetter<?> getter)return getter.getAll();
        return List.of();
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void transcenTyped(Object context,EntityTypeTest test,AABB bounds,AbortableIterationConsumer consumer){
        for(EntityAccess entity:transcenIterable(transcenContents(context),context)){
            if(bounds!=null&&!entity.getBoundingBox().intersects(bounds))continue;
            Object cast=test.tryCast(entity);
            if(cast!=null&&consumer.accept(cast).shouldAbort())return;
        }
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void transcenBounded(Object context,AABB bounds,Consumer consumer){
        for(EntityAccess entity:transcenIterable(transcenContents(context),context))if(entity.getBoundingBox().intersects(bounds))consumer.accept(entity);
    }
    public static int transcenCount(Object context){int count=0;for(var ignored:transcenIterable(transcenContents(context),context))count++;return count;}
    private static final class TranscenView implements LevelEntityGetter<EntityAccess> {
        private final Level transcenWorld;
        private final LevelEntityGetter<EntityAccess> transcenDelegate;
        TranscenView(Level world,LevelEntityGetter<EntityAccess> delegate){transcenWorld=world;transcenDelegate=delegate;}
        public EntityAccess get(int id){for(var avatar:transcenAvatars(transcenWorld))if(TranscenAnchor.transcenKey(avatar)==id)return avatar;return transcenDelegate==null?null:transcenDelegate.get(id);}
        public EntityAccess get(UUID id){if(id==null)return null;for(var avatar:transcenAvatars(transcenWorld))if(id.equals(TranscenAnchor.transcenSign(avatar)))return avatar;return transcenDelegate==null?null:transcenDelegate.get(id);}
        public Iterable<EntityAccess> getAll(){return transcenIterable(transcenDelegate==null?List.of():transcenDelegate.getAll(),transcenWorld);}
        public <U extends EntityAccess> void get(EntityTypeTest<EntityAccess,U> test,AbortableIterationConsumer<U> consumer){
            var protectedEntities=transcenAvatars(transcenWorld);
            for(var entity:protectedEntities){U cast=test.tryCast(entity);if(cast!=null&&consumer.accept(cast).shouldAbort())return;}
            if(transcenDelegate!=null)transcenDelegate.get(test,entity->protectedEntities.contains(entity)?AbortableIterationConsumer.Continuation.CONTINUE:consumer.accept(entity));
        }
        public void get(AABB bounds,Consumer<EntityAccess> consumer){
            var protectedEntities=transcenAvatars(transcenWorld);
            for(var entity:protectedEntities)if(entity.getBoundingBox().intersects(bounds))consumer.accept(entity);
            if(transcenDelegate!=null)transcenDelegate.get(bounds,entity->{if(!protectedEntities.contains(entity))consumer.accept(entity);});
        }
        public <U extends EntityAccess> void get(EntityTypeTest<EntityAccess,U> test,AABB bounds,AbortableIterationConsumer<U> consumer){
            var protectedEntities=transcenAvatars(transcenWorld);
            for(var entity:protectedEntities)if(entity.getBoundingBox().intersects(bounds)){U cast=test.tryCast(entity);if(cast!=null&&consumer.accept(cast).shouldAbort())return;}
            if(transcenDelegate!=null)transcenDelegate.get(test,bounds,entity->protectedEntities.contains(entity)?AbortableIterationConsumer.Continuation.CONTINUE:consumer.accept(entity));
        }
    }
}
