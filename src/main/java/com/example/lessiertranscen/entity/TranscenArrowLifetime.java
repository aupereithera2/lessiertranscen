package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import java.util.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
/** Lifetime also advances when a high-speed arrow leaves the ticking chunks. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenArrowLifetime {
    private static final Map<Level,Map<TranscenArrow,Long>> TRANSCEN_ENDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private TranscenArrowLifetime(){}
    public static void transcenTrack(TranscenArrow arrow){synchronized(TRANSCEN_ENDS){TRANSCEN_ENDS.computeIfAbsent(arrow.level(),level->new IdentityHashMap<>()).put(arrow,arrow.level().getGameTime()+Math.max(0,20-arrow.transcenLifetime()));}}
    public static void transcenForget(TranscenArrow arrow){synchronized(TRANSCEN_ENDS){var entries=TRANSCEN_ENDS.get(arrow.level());if(entries!=null)entries.remove(arrow);}}
    @SubscribeEvent public static void transcenTick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var expired=new ArrayList<TranscenArrow>();
        synchronized(TRANSCEN_ENDS){var entries=TRANSCEN_ENDS.get(event.level);if(entries==null)return;long now=event.level.getGameTime();for(var entry:entries.entrySet())if(now>=entry.getValue())expired.add(entry.getKey());}
        for(var arrow:expired)arrow.transcenVanish(true);
    }
    @SubscribeEvent public static void transcenUnload(LevelEvent.Unload event){synchronized(TRANSCEN_ENDS){TRANSCEN_ENDS.remove(event.getLevel());}}
}
