package com.example.lessiertranscen.entity;

import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

public final class LessierTranscenLightning extends LightningBolt {
    private final Set<UUID> struck=new HashSet<>();
    private LivingEntity attacker;
    public LessierTranscenLightning(EntityType<? extends LightningBolt> type,Level level){super(type,level);setVisualOnly(true);}
    public void setAttacker(LivingEntity value){attacker=value;}
    public void tick(){
        if(level().isClientSide){TranscenAudio.transcenLightningEnter();try{super.tick();}finally{TranscenAudio.transcenLightningExit();}}
        else super.tick();
        if(!level().isClientSide && tickCount<=3)for(LivingEntity victim:level().getEntitiesOfClass(LivingEntity.class,new AABB(getX()-3,getY()-3,getZ()-3,getX()+3,getY()+6,getZ()+3),LivingEntity::isAlive)){
            if(victim==attacker || !struck.add(victim.getUUID()))continue;
            victim.invulnerableTime=0;
            TranscenDamage.apply(victim,TranscenDamage.source(level(),this,attacker),TranscenDamage.lightning(TranscenDamage.currentHealth(victim)));
        }
    }
}
