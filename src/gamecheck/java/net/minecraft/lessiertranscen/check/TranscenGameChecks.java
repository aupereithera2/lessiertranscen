package net.minecraft.lessiertranscen.check;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.*;
@GameTestHolder(TranscenMod.MODID)
@PrefixGameTestTemplate(false)
public final class TranscenGameChecks {
    @GameTest(template="empty",timeoutTicks=640)
    public static void iceLifetime(GameTestHelper test){
        BlockPos relative=new BlockPos(2,2,2);BlockPos pos=test.absolutePos(relative);
        test.setBlock(relative,TranscenMod.ETERNAL_ICE.get());
        var pig=test.spawn(net.minecraft.world.entity.EntityType.PIG,new BlockPos(2,3,2));
        pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);pig.setHealth(1000);pig.setNoAi(true);float initial=pig.getHealth();
        test.runAfterDelay(10,()->{
            test.assertTrue(pig.getHealth()<=992,"Ice contact must deal damage every tick");
            test.assertTrue(pig.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)==0,"Ice contact must lock movement speed");
            test.assertTrue(test.getLevel().getBlockState(pos).is(TranscenMod.ETERNAL_ICE.get()),"Ice removed too early");
        });
        test.runAfterDelay(590,()->test.assertTrue(test.getLevel().getBlockState(pos).is(TranscenMod.ETERNAL_ICE.get()),"Ice must survive until 30 seconds"));
        test.runAfterDelay(604,()->{
            test.assertTrue(test.getLevel().getBlockState(pos).isAir(),"Ice must remove itself after 600 ticks");
            test.succeed();
        });
    }
}
