package com.example.lessiertranscen.block;

import java.util.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.example.lessiertranscen.TranscenMod;
import net.minecraftforge.event.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.example.lessiertranscen.entity.TranscenDamage;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class EternalIceBlock extends BaseEntityBlock {
    private static final Map<LivingEntity,Long> LAST_DAMAGE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity,Long> CONTACT=Collections.synchronizedMap(new WeakHashMap<>());
    private static final UUID LOCK=UUID.fromString("91f781a4-c745-449e-af56-ed00b1813f88");
    public EternalIceBlock(Properties properties){super(properties);}
    public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new EternalIceBlockEntity(pos,state);}
    public RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
    public void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving){if(!level.isClientSide)level.scheduleTick(pos,this,1);}
    public void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        if(level.getBlockEntity(pos) instanceof EternalIceBlockEntity lifetime && lifetime.expired(level.getGameTime())){level.removeBlock(pos,false);return;}
        AABB contact=new AABB(pos).inflate(.015);
        for(LivingEntity living:level.getEntitiesOfClass(LivingEntity.class,contact,LivingEntity::isAlive))freeze(living,level);
        level.scheduleTick(pos,this,1);
    }
    public void entityInside(BlockState state,Level level,BlockPos pos,Entity entity){if(entity instanceof LivingEntity living)freeze(living,level);}
    public void stepOn(Level level,BlockPos pos,BlockState state,Entity entity){if(entity instanceof LivingEntity living)freeze(living,level);super.stepOn(level,pos,state,entity);}
    private static void freeze(LivingEntity entity,Level level){
        if(entity instanceof com.example.lessiertranscen.entity.TranscenZombieAvatar)return;
        entity.setDeltaMovement(Vec3.ZERO);entity.hurtMarked=true;
        CONTACT.put(entity,level.getGameTime());
        if(!level.isClientSide){
            var speed=entity.getAttribute(Attributes.MOVEMENT_SPEED);
            if(speed!=null&&speed.getModifier(LOCK)==null)speed.addTransientModifier(new AttributeModifier(LOCK,"lessiertranscen.eternal_ice",-1,AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        if(!level.isClientSide && !Objects.equals(LAST_DAMAGE.put(entity,level.getGameTime()),level.getGameTime())){
            entity.invulnerableTime=0;TranscenDamage.apply(entity,TranscenDamage.source(level,null,null),1F);
        }
    }
    @SubscribeEvent public static void thaw(LivingEvent.LivingTickEvent event){
        LivingEntity living=event.getEntity();Long time=CONTACT.get(living);if(time==null)return;
        if(living.level().getGameTime()<=time+1){living.setDeltaMovement(Vec3.ZERO);living.setSpeed(0);}
        else {CONTACT.remove(living);var speed=living.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null)speed.removeModifier(LOCK);}
    }
    public static boolean isFrozen(LivingEntity living){Long time=CONTACT.get(living);return time!=null&&living.level().getGameTime()<=time+1;}
    @SubscribeEvent public static void finishTick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        synchronized(CONTACT){for(var entry:CONTACT.entrySet()){LivingEntity living=entry.getKey();if(living!=null&&living.level()==event.level&&isFrozen(living)){living.setDeltaMovement(Vec3.ZERO);living.hurtMarked=true;}}}
    }
}
