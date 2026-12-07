package net.minecraft.lessiertranscen.entity;

import java.util.*;
import it.unimi.dsi.fastutil.ints.*;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraftforge.common.MinecraftForge;

/** Retire data after the death presentation; quarantined items keep late readers well-typed. */
public final class TranscenDissolution {
    private static final Map<SynchedEntityData,Int2ObjectMap<SynchedEntityData.DataItem<?>>> TRANSCEN_ARCHIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Entity> TRANSCEN_STARTED=Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private TranscenDissolution(){}
    public static final SynchedEntityData.DataItem<?> transcenItem(Object data,EntityDataAccessor<?> accessor){
        var archive=TRANSCEN_ARCHIVE.get(data);return archive==null?null:archive.get(accessor.getId());
    }
    public static final void transcenRetire(Entity entity){
        if(TranscenClosure.transcenExempt(entity)||!TRANSCEN_STARTED.add(entity))return;
        UUID root=TranscenClosure.transcenMark(entity);
        try(var scope=TranscenTrace.transcenEnter(root)){
            EntityInLevelCallback callback=entity.levelCallback;
            if(callback!=EntityInLevelCallback.NULL)for(var reason:Entity.RemovalReason.values())transcenAttempt(entity,"callback."+reason,()->callback.onRemove(reason));
            for(var reason:Entity.RemovalReason.values()){
                transcenAttempt(entity,"setRemoved."+reason,()->entity.setRemoved(reason));
                transcenAttempt(entity,"remove."+reason,()->entity.remove(reason));
            }
            transcenAttempt(entity,"discard",entity::discard);
            transcenAttempt(entity,"forge.remove",entity::onRemovedFromWorld);
            transcenAttempt(entity,"forge.listeners",()->MinecraftForge.EVENT_BUS.unregister(entity));
            transcenAttempt(entity,"persistentData",()->{var tag=entity.getPersistentData();for(String key:new ArrayList<>(tag.getAllKeys()))tag.remove(key);});
            transcenAttempt(entity,"synchedData",()->{
                var data=entity.getEntityData();var erased=new Int2ObjectOpenHashMap<SynchedEntityData.DataItem<?>>(data.itemsById);
                for(var item:erased.values())transcenEraseItem(item);
                TRANSCEN_ARCHIVE.put(data,erased);data.itemsById=new Int2ObjectOpenHashMap<>();
            });
        }
    }
    private static final void transcenAttempt(Entity entity,String stage,Runnable action){
        try{action.run();}catch(RuntimeException|LinkageError failure){com.mojang.logging.LogUtils.getLogger().warn("Retirement stage failed; continuing structural erasure: "+stage+" uuid="+entity.getUUID(),failure);}
    }
    @SuppressWarnings("unchecked") private static final void transcenEraseItem(SynchedEntityData.DataItem item){
        Object value=item.getValue(),erased=value;
        if(value instanceof Byte)erased=(byte)0;else if(value instanceof Short)erased=(short)0;
        else if(value instanceof Integer)erased=0;else if(value instanceof Long)erased=0L;
        else if(value instanceof Float)erased=0F;else if(value instanceof Double)erased=0D;
        else if(value instanceof Boolean)erased=false;else if(value instanceof String)erased="";
        else if(value instanceof Optional<?>)erased=Optional.empty();
        else if(value instanceof net.minecraft.nbt.CompoundTag)erased=new net.minecraft.nbt.CompoundTag();
        else if(value instanceof net.minecraft.nbt.ListTag)erased=new net.minecraft.nbt.ListTag();
        else if(value instanceof net.minecraft.world.item.ItemStack)erased=net.minecraft.world.item.ItemStack.EMPTY;
        else if(value instanceof net.minecraft.network.chat.Component)erased=net.minecraft.network.chat.Component.empty();
        else if(value instanceof net.minecraft.core.BlockPos)erased=net.minecraft.core.BlockPos.ZERO;
        else if(value instanceof net.minecraft.world.phys.Vec3)erased=net.minecraft.world.phys.Vec3.ZERO;
        else if(value instanceof UUID)erased=new UUID(0,0);else if(value instanceof Pose)erased=Pose.STANDING;
        item.setValue(erased);item.setDirty(true);
    }
}
