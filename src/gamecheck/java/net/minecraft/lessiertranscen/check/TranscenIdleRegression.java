package net.minecraft.lessiertranscen.check;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.gametest.*;
@GameTestHolder("lessiertranscen_idle") @PrefixGameTestTemplate(false)
public final class TranscenIdleRegression {
    @GameTest(template="empty",timeoutTicks=500)
    public static void realIdleTicksAndAngleWrap(GameTestHelper test){
        var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));
        try{for(var field:Mob.class.getDeclaredFields())if(net.minecraft.world.entity.ai.goal.GoalSelector.class.isAssignableFrom(field.getType())){field.setAccessible(true);((net.minecraft.world.entity.ai.goal.GoalSelector)field.get(avatar)).removeAllGoals(goal->goal instanceof AvatarAIClass.TargetGoal);}}catch(ReflectiveOperationException error){throw new RuntimeException(error);}
        var initial=avatar.position();var start=new net.minecraft.world.phys.Vec3(initial.x,Math.max(initial.y,test.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,avatar.getBlockX(),avatar.getBlockZ())+10D),initial.z);float old=avatar.yRotO;
        TranscenHolderProtect.transcenOldYaw(avatar,old+360);test.assertTrue(avatar.yRotO==old+360,"Equivalent yaw normalization must not be refused");
        TranscenHolderProtect.transcenOldYaw(avatar,old+377);test.assertTrue(avatar.yRotO==old+360,"Non-equivalent external interpolation rotation remains blocked");
        double[] traveled={0};var previous=new net.minecraft.world.phys.Vec3[]{start};
        test.onEachTick(()->{
            if(avatar.tickCount==0)return;
            traveled[0]+=avatar.position().distanceTo(previous[0]);previous[0]=avatar.position();
            test.assertTrue(avatar.position().distanceToSqr(start)<=1024.001,"Natural idle flight remains within 32m");
            test.assertTrue(avatar.getY()+1.0e-6>=test.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,avatar.getBlockX(),avatar.getBlockZ())+10D,"Idle flight stays at least 10m above the surface");
            if(avatar.tickCount<400)return;
            test.assertTrue(traveled[0]>10&&avatar.getHealth()==300,"400 real vanilla ticks complete without attacks, health loss or a frozen angle loop");
            TranscenHiddenEntities.transcenDismiss((Zombie) avatar);test.succeed();
        });
    }
}
