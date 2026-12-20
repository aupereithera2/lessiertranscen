package net.minecraftforge.lessiertranscen;

import java.util.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class EternalIceBlock extends BaseEntityBlock
{
    public static volatile Block INSTANCE;
    private static volatile Thread EXPIRING_THREAD;
    private static volatile Thread SERVER_THREAD;
    private static final Map<LivingEntity,Long> LAST_DAMAGE=Collections.synchronizedMap(new WeakHashMap<>());
    private static final java.util.concurrent.ConcurrentHashMap<Entity,Long> CONTACT=new java.util.concurrent.ConcurrentHashMap<>();
    private static final UUID LOCK=UUID.fromString("91f781a4-c745-449e-af56-ed00b1813f88");
    public EternalIceBlock(Properties properties)
    {super(properties);INSTANCE=this;}
    public final BlockEntity newBlockEntity(BlockPos pos,BlockState state)
    {return new EternalIceBlockEntity(pos,state);}
    public final RenderShape getRenderShape(BlockState state)
    {return RenderShape.MODEL;}
    public final void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving)
    {if(!level.isClientSide)
    {SERVER_THREAD=Thread.currentThread();level.scheduleTick(pos,this,1);}}
    public final void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {
        SERVER_THREAD=Thread.currentThread();
        BlockEntity blockEntity=level.getBlockEntity(pos);
        if(blockEntity instanceof EternalIceBlockEntity && EternalIceBlockEntity.expired(((EternalIceBlockEntity)blockEntity), level.getGameTime()))
        {
            EXPIRING_THREAD=Thread.currentThread();
            try
            {level.removeBlock(pos,false);}finally
            {EXPIRING_THREAD=null;}
            return;
        }
        final AABB contact=new AABB(pos).inflate(.015);
        for(Entity entity:level.getEntitiesOfClass(Entity.class,contact))freeze(entity,level);
        for(LivingEntity living:net.minecraftforge.lessiertranscen.AvatarLevelDefenseClass.queryLiving(level,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,64.0*64.0,new java.util.function.Predicate<LivingEntity>()
        {
            @Override
            public final boolean test(LivingEntity candidate)
            {
                return candidate.getBoundingBox()!=null&&candidate.getBoundingBox().intersects(contact);
            }
        }))freeze(living,level);
        level.scheduleTick(pos,this,1);
    }
    static final boolean blockLevelSet(Level level,BlockPos pos,BlockState next)
    {
        Block ice=INSTANCE;
        if(ice==null||level==null||level.isClientSide||Thread.currentThread()==EXPIRING_THREAD)return false;
        if(next!=null&&next.getBlock()==ice)return false;
        return level.getBlockState(pos).getBlock()==ice;
    }
    static final boolean blockChunkSet(net.minecraft.world.level.chunk.LevelChunk chunk,BlockPos pos,BlockState next)
    {
        Block ice=INSTANCE;
        if(ice==null||chunk==null||chunk.getLevel().isClientSide||Thread.currentThread()==EXPIRING_THREAD)return false;
        if(next!=null&&next.getBlock()==ice)return false;
        return chunk.getBlockState(pos).getBlock()==ice;
    }
    static final boolean blockSectionSet(net.minecraft.world.level.chunk.LevelChunkSection section,int x,int y,int z,BlockState next)
    {
        Block ice=INSTANCE;
        if(ice==null||section==null||Thread.currentThread()!=SERVER_THREAD||Thread.currentThread()==EXPIRING_THREAD)return false;
        if(next!=null&&next.getBlock()==ice)return false;
        return section.getBlockState(x,y,z).getBlock()==ice;
    }
    public final void entityInside(BlockState state,Level level,BlockPos pos,Entity entity)
    {freeze(entity,level);}
    public final void stepOn(Level level,BlockPos pos,BlockState state,Entity entity)
    {freeze(entity,level);super.stepOn(level,pos,state,entity);}
    private static final void freeze(Entity entity,Level level)
    {
        if(entity==null||TranscenHiddenEntities.isAvatar(entity)||net.minecraftforge.lessiertranscen.TranscenHiddenEntities.isAnyOwnEntity(entity)||AvatarAbsoluteDamageClass.transcenIgnored(entity))return;
        long now=level.getGameTime();
        Long prev=CONTACT.put(entity,now);
        if(prev!=null&&prev.longValue()==now)return;
        entity.setDeltaMovement(Vec3.ZERO);entity.hurtMarked=true;
        entity.xo=entity.xOld=entity.getX();
        entity.yo=entity.yOld=entity.getY();
        entity.zo=entity.zOld=entity.getZ();
        if(entity instanceof LivingEntity)
        {
            LivingEntity living=(LivingEntity)entity;
            if(!level.isClientSide)
            {
                try
                {
                    AttributeInstance speed=living.getAttribute(Attributes.MOVEMENT_SPEED);
                    if(speed!=null&&speed.getModifier(LOCK)==null)speed.addTransientModifier(new AttributeModifier(LOCK,"lessiertranscen.eternal_ice",-1,AttributeModifier.Operation.MULTIPLY_TOTAL));
                }catch(Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EternalIceBlock.java:107", ignored); }
            }
            if(!level.isClientSide && !Objects.equals(LAST_DAMAGE.put(living,now),now))
            {
                living.invulnerableTime=0;AvatarAbsoluteDamageClass.apply(living,AvatarAbsoluteDamageClass.source(level,null,null),1F);
            }
        }
    }
    @SubscribeEvent public static final void thaw(LivingEvent.LivingTickEvent event)
    {
        LivingEntity living=event.getEntity();Long time=CONTACT.get(living);if(time==null)return;
        if(!AvatarAbsoluteDamageClass.transcenIgnored(living)&&living.level().getGameTime()<=time+1)
        {living.setDeltaMovement(Vec3.ZERO);living.setSpeed(0);}
        else
        {CONTACT.remove(living);try
        {AttributeInstance speed=living.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null)speed.removeModifier(LOCK);}catch(Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EternalIceBlock.java:123", ignored); }}
    }
    static final boolean isFrozen(Entity entity)
    {
        if(entity==null||CONTACT.isEmpty())return false;
        Long time=CONTACT.get(entity);
        if(time==null||AvatarAbsoluteDamageClass.transcenIgnored(entity))return false;
        Level lvl=entity.level();
        return lvl!=null&&lvl.getGameTime()<=time+1L;
    }
    @SubscribeEvent public static final void finishTick(TickEvent.LevelTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        transcenLevelTick(event.level);
    }
    static final void transcenLevelTick(Level world)
    {
        if(world==null||CONTACT.isEmpty())return;
        long now=world.getGameTime();
        for(Iterator<Map.Entry<Entity,Long>> iterator=CONTACT.entrySet().iterator();iterator.hasNext();)
        {
            Map.Entry<Entity,Long> entry=iterator.next();
            Entity entity=entry.getKey();
            if(entity==null||entity.level()!=world)continue;
            if(!entity.isRemoved()&&!AvatarAbsoluteDamageClass.transcenIgnored(entity)&&now<=entry.getValue()+1)
            {
                entity.setDeltaMovement(Vec3.ZERO);
                entity.hurtMarked=true;
                if(entity instanceof LivingEntity)((LivingEntity)entity).setSpeed(0);
            }else
            {
                iterator.remove();
                if(entity instanceof LivingEntity)
                {
                    LivingEntity living=(LivingEntity)entity;
                    try
                    {AttributeInstance speed=living.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null)speed.removeModifier(LOCK);}catch(Throwable ignored)
                    { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EternalIceBlock.java:160", ignored); }
                }
            }
        }
    }
}
