package com.example.lessiertranscen.entity;

import com.example.lessiertranscen.TranscenMod;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The independently retained entity is authoritative for queries, as in the reference. */
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenPresence {
    private static final AtomicReference<TranscenZombieAvatar> TRANSCEN_SERVER=new AtomicReference<>();
    private static final AtomicReference<TranscenZombieAvatar> TRANSCEN_CLIENT=new AtomicReference<>();
    private static AtomicReference<TranscenZombieAvatar> transcenSlot(Level level){return level.isClientSide?TRANSCEN_CLIENT:TRANSCEN_SERVER;}
    public static void transcenEnroll(TranscenZombieAvatar avatar){transcenSlot(avatar.level()).compareAndSet(null,avatar);}
    public static List<TranscenZombieAvatar> transcenAll(Level level){
        if(level==null)return List.of();
        var result=new ArrayList<>(TranscenAnchor.transcenRetained(level));
        var first=transcenSlot(level).get();if(first!=null&&first.level()==level&&first.getHealth()>0&&!result.contains(first))result.add(first);
        return List.copyOf(result);
    }
    public static TranscenZombieAvatar transcenResolve(Level level){
        if(level==null)return null;
        var avatar=transcenSlot(level).get();
        return avatar!=null&&avatar.level()==level&&avatar.getHealth()>0?avatar:null;
    }
    public static TranscenZombieAvatar transcenClientAvatar(){return TRANSCEN_CLIENT.get();}
    public static void transcenClientPosition(double x,double y,double z){
        var avatar=TRANSCEN_CLIENT.get();
        if(avatar!=null&&avatar.getHealth()>0)avatar.transcenRelocate(x,y,z);
    }
    public static void transcenRelease(TranscenZombieAvatar avatar){TranscenAnchor.transcenForget(avatar);transcenSlot(avatar.level()).compareAndSet(avatar,null);}
    @SubscribeEvent public static void transcenUnload(LevelEvent.Unload event){
        if(event.getLevel() instanceof Level level){var avatar=transcenSlot(level).get();if(avatar!=null&&avatar.level()==level)transcenRelease(avatar);TranscenSight.transcenClear(level);TranscenAnchor.transcenClear(level);}
    }
}
