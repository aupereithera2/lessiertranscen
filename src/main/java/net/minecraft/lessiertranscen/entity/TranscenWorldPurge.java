package net.minecraft.lessiertranscen.entity;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Explicit spawn-egg purge scope; normal combat and player-mode exemptions are unchanged. */
public final class TranscenWorldPurge {
    private static final ThreadLocal<Set<Entity>> TRANSCEN_ALLOWED=ThreadLocal.withInitial(()->Collections.newSetFromMap(new IdentityHashMap<>()));
    private TranscenWorldPurge(){}
    static final boolean transcenAllowed(Entity entity){return TRANSCEN_ALLOWED.get().contains(entity);}
    public static final void transcenClear(ServerLevel world,Collection<Entity> loaded,Player holder){
        var previous=TRANSCEN_ALLOWED.get();Set<Entity> targets=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var entity:loaded)if(entity!=holder&&!(entity instanceof TranscenAvatarContract)&&entity.level()==world)targets.add(entity);
        TRANSCEN_ALLOWED.set(targets);
        try{
            TranscenExecution.transcenPurgeBatch(world,targets);
            for(var entity:targets)if(entity instanceof ServerPlayer player)player.connection.disconnect(net.minecraft.network.chat.Component.literal("Entity cleared."));
        }finally{TRANSCEN_ALLOWED.set(previous);}
    }
}
