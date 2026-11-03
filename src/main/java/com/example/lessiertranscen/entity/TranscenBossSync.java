package com.example.lessiertranscen.entity;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.entity.LivingEntity;
/** Discover vanilla boss-event fields by type, without naming any foreign mod's members. */
public final class TranscenBossSync {
    public record TranscenBar(UUID id,net.minecraft.network.chat.Component name,net.minecraft.world.BossEvent.BossBarColor color,net.minecraft.world.BossEvent.BossBarOverlay overlay){}
    private static final Map<LivingEntity,List<TranscenBar>> TRANSCEN_SNAPSHOTS=Collections.synchronizedMap(new WeakHashMap<>());
    private TranscenBossSync(){}
    private static Set<ServerBossEvent> transcenFind(LivingEntity target){
        Set<ServerBossEvent> result=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Class<?> type=target.getClass();type!=null&&type!=Object.class;type=type.getSuperclass())for(Field field:type.getDeclaredFields()){
            if(Modifier.isStatic(field.getModifiers()))continue;
            if(!net.minecraft.world.BossEvent.class.isAssignableFrom(field.getType())&&!Map.class.isAssignableFrom(field.getType())&&!Collection.class.isAssignableFrom(field.getType()))continue;
            try{field.setAccessible(true);Object value=field.get(target);if(value instanceof ServerBossEvent bar)result.add(bar);else if(value instanceof Map<?,?> map){for(var item:map.values())if(item instanceof ServerBossEvent bar)result.add(bar);}else if(value instanceof Collection<?> items){for(var item:items)if(item instanceof ServerBossEvent bar)result.add(bar);}}catch(ReflectiveOperationException|RuntimeException ignored){}
        }
        return result;
    }
    public static void transcenRemember(LivingEntity target){
        var bars=transcenFind(target);if(!bars.isEmpty())TRANSCEN_SNAPSHOTS.put(target,bars.stream().map(bar->new TranscenBar(bar.getId(),bar.getName().copy(),bar.getColor(),bar.getOverlay())).toList());
    }
    public static void transcenZero(LivingEntity target){
        if(!(target.level() instanceof net.minecraft.server.level.ServerLevel level)||target instanceof TranscenZombieAvatar||TranscenDamage.transcenIgnored(target))return;
        transcenRemember(target);
        var views=TRANSCEN_SNAPSHOTS.getOrDefault(target,List.of());
        com.example.lessiertranscen.network.TranscenPackets.transcenZero(target,views);
        for(var bar:transcenFind(target))send(bar,0);
        level.getChunkSource().broadcastAndSend(target,new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(target.getId(),List.of(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID,0F))));
    }
    public static void update(LivingEntity target){
        if(target.level().isClientSide)return;
        Set<ServerBossEvent> sent=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Class<?> type=target.getClass();type!=null&&type!=Object.class;type=type.getSuperclass()){
            for(Field field:type.getDeclaredFields()){
                if(Modifier.isStatic(field.getModifiers())||!ServerBossEvent.class.isAssignableFrom(field.getType()))continue;
                try{field.setAccessible(true);if(field.get(target) instanceof ServerBossEvent bar&&sent.add(bar)){
                    var max=target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
                    send(bar,TranscenDamage.currentHealth(target)/Math.max(1,max==null?target.getMaxHealth():(float)max.getValue()));
                }}
                catch(ReflectiveOperationException|RuntimeException ignored){}
            }
        }
    }
    public static void send(ServerBossEvent bar,float progress){
        bar.setProgress(net.minecraft.util.Mth.clamp(progress,0,1));
        var packet=ClientboundBossEventPacket.createUpdateProgressPacket(bar);
        for(var player:bar.getPlayers())player.connection.send(packet);
    }
}
