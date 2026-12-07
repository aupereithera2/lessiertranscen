package net.minecraft.lessiertranscen.entity;

import java.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Retain only this mod's active skill entities; the persisted epoch also retires unloaded projectiles. */
@Mod.EventBusSubscriber(modid=net.minecraft.lessiertranscen.TranscenMod.MODID)
public final class TranscenSkillCleanup {
    private static final String TRANSCEN_EPOCH="TranscenSkillClearEpoch";
    private static final Map<Entity,Level> TRANSCEN_SKILLS=Collections.synchronizedMap(new IdentityHashMap<>());
    private TranscenSkillCleanup(){}
    private static final boolean transcenSkill(Entity entity){return entity instanceof TranscenArrowContract||entity instanceof TranscenFireballContract||entity instanceof TranscenKillerPotionContract||entity instanceof TranscenLightningContract;}
    @SubscribeEvent public static final void transcenJoin(EntityJoinLevelEvent event){
        var entity=event.getEntity();if(!transcenSkill(entity))return;
        if(event.getLevel() instanceof ServerLevel world){var data=entity.getPersistentData();long epoch=TranscenClearData.transcenCurrent(world);
            if(data.contains(TRANSCEN_EPOCH)&&data.getLong(TRANSCEN_EPOCH)<epoch){event.setCanceled(true);transcenRetire(entity);return;}
            data.putLong(TRANSCEN_EPOCH,epoch);
        }
        TRANSCEN_SKILLS.put(entity,event.getLevel());
    }
    @SubscribeEvent public static final void transcenLeave(EntityLeaveLevelEvent event){TRANSCEN_SKILLS.remove(event.getEntity());}
    @SubscribeEvent public static final void transcenUnload(LevelEvent.Unload event){synchronized(TRANSCEN_SKILLS){TRANSCEN_SKILLS.values().removeIf(world->world==event.getLevel());}}
    private static final void transcenRetire(Entity entity){
        if(entity instanceof TranscenArrowContract arrow)arrow.transcenVanish(!entity.level().isClientSide);
        else entity.discard();
        TRANSCEN_SKILLS.remove(entity);
    }
    public static final void transcenClear(Level world){
        Set<Entity> entities=Collections.newSetFromMap(new IdentityHashMap<>());
        synchronized(TRANSCEN_SKILLS){TRANSCEN_SKILLS.forEach((entity,level)->{if(level==world)entities.add(entity);});}
        if(world instanceof ServerLevel server)for(var entity:TranscenClosure.transcenEntities(server)){if(transcenSkill(entity))entities.add(entity);}
        else world.getEntities().getAll().forEach(entity->{if(transcenSkill(entity))entities.add(entity);});
        for(var entity:entities)transcenRetire(entity);
        TranscenArrowLifetime.transcenClear(world);
    }
    public static final void transcenClearClient(){
        Set<Level> worlds=Collections.newSetFromMap(new IdentityHashMap<>());
        synchronized(TRANSCEN_SKILLS){for(var world:TRANSCEN_SKILLS.values())if(world.isClientSide)worlds.add(world);}
        for(var world:worlds)transcenClear(world);
    }
}
