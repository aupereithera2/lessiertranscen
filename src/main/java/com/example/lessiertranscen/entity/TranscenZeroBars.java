package com.example.lessiertranscen.entity;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
/** Zero-health presentation survives entity removal and lasts until it has actually been drawn. */
public final class TranscenZeroBars {
    public record TranscenEmpty(Level world,TranscenBossSync.TranscenBar bar,long until){}
    private static final Map<UUID,TranscenEmpty> TRANSCEN_EMPTY=new LinkedHashMap<>();
    private record TranscenNotice(int id,long until){}
    private static final Map<UUID,TranscenNotice> TRANSCEN_ENTITIES=new HashMap<>();
    private static final Set<UUID> TRANSCEN_SEEN=new LinkedHashSet<>(),TRANSCEN_DRAWN=new HashSet<>();
    private static final Set<LivingEntity> TRANSCEN_DEAD=Collections.newSetFromMap(new WeakHashMap<>());
    private static final ClassValue<List<Field>> TRANSCEN_FIELDS=new ClassValue<>(){
        protected List<Field> computeValue(Class<?> type){var fields=new ArrayList<Field>();for(Class<?> c=type;c!=null&&c!=Object.class;c=c.getSuperclass())for(var field:c.getDeclaredFields())if(!Modifier.isStatic(field.getModifiers())&&(Entity.class.isAssignableFrom(field.getType())||java.lang.ref.Reference.class.isAssignableFrom(field.getType())||Optional.class.isAssignableFrom(field.getType())))try{field.setAccessible(true);fields.add(field);}catch(RuntimeException ignored){}return List.copyOf(fields);}
    };
    private TranscenZeroBars(){}
    public static synchronized void transcenSeen(UUID id){TRANSCEN_SEEN.add(id);if(TRANSCEN_SEEN.size()>1024){var it=TRANSCEN_SEEN.iterator();it.next();it.remove();}}
    public static synchronized void transcenAccept(Level world,int id,UUID entity,LivingEntity present,List<TranscenBossSync.TranscenBar> bars){
        long now=net.minecraft.Util.getMillis();TRANSCEN_ENTITIES.entrySet().removeIf(entry->entry.getValue().until<now);TRANSCEN_ENTITIES.put(entity,new TranscenNotice(id,now+3000));
        if(present!=null)TRANSCEN_DEAD.add(present);
        for(var bar:bars)if(present!=null||TRANSCEN_SEEN.contains(bar.id())){TRANSCEN_EMPTY.put(bar.id(),new TranscenEmpty(world,bar,now+1500));TRANSCEN_DRAWN.remove(bar.id());}
    }
    public static synchronized boolean transcenProtect(UUID id){var view=TRANSCEN_EMPTY.get(id);return view!=null&&(!TRANSCEN_DRAWN.contains(id)||net.minecraft.Util.getMillis()<view.until);}
    public static synchronized List<TranscenEmpty> transcenBars(Level world){
        long now=net.minecraft.Util.getMillis();TRANSCEN_EMPTY.entrySet().removeIf(entry->entry.getValue().world!=world||now>=entry.getValue().until&&TRANSCEN_DRAWN.contains(entry.getKey()));
        TRANSCEN_DRAWN.retainAll(TRANSCEN_EMPTY.keySet());
        return List.copyOf(TRANSCEN_EMPTY.values());
    }
    public static synchronized void transcenDrawn(UUID id){TRANSCEN_DRAWN.add(id);}
    private static synchronized boolean transcenDead(LivingEntity entity){
        if(entity instanceof TranscenZombieAvatar||TranscenDamage.transcenIgnored(entity))return false;
        if(TRANSCEN_DEAD.contains(entity))return true;
        var notice=TRANSCEN_ENTITIES.get(entity.getUUID());if(notice!=null&&notice.id==entity.getId()&&notice.until>=net.minecraft.Util.getMillis()){TRANSCEN_DEAD.add(entity);return true;}return false;
    }
    public static float transcenHud(Object state,float reported){
        if(state instanceof LivingEntity living)return transcenDead(living)?0:reported;
        if(state==null)return reported;
        synchronized(TranscenZeroBars.class){if(TRANSCEN_ENTITIES.isEmpty()&&TRANSCEN_DEAD.isEmpty())return reported;}
        for(var field:TRANSCEN_FIELDS.get(state.getClass()))try{Object value=field.get(state);if(value instanceof java.lang.ref.Reference<?> ref)value=ref.get();if(value instanceof Optional<?> optional)value=optional.orElse(null);if(value instanceof LivingEntity living&&transcenDead(living))return 0;}catch(IllegalAccessException|RuntimeException ignored){}
        return reported;
    }
    public static synchronized void transcenClear(){TRANSCEN_EMPTY.clear();TRANSCEN_ENTITIES.clear();TRANSCEN_SEEN.clear();TRANSCEN_DRAWN.clear();TRANSCEN_DEAD.clear();}
}
