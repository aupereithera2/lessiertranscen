package net.minecraft.lessiertranscen.check;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Pig;
import net.minecraftforge.gametest.*;
@GameTestHolder("lessiertranscen_idle") @PrefixGameTestTemplate(false)
public final class TranscenZeroChecks {
    public static final class DeadBoss extends Pig {
        public final BossEvent testBar=new ServerBossEvent(net.minecraft.network.chat.Component.literal("Zero test"),BossEvent.BossBarColor.RED,BossEvent.BossBarOverlay.PROGRESS);
        DeadBoss(net.minecraft.world.level.Level level){super(EntityType.PIG,level);setHealth(0);setNoAi(true);}
        public boolean isAlive(){return false;}
    }
    public static final class CachedHud {
        private final LivingEntity owner;
        CachedHud(LivingEntity owner){this.owner=owner;}
        public float getHealth(){return 200;}
    }
    @GameTest(template="empty",timeoutTicks=80)
    public static void deadLivingSelectionAndSweep(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));TranscenOwnerChecks.transcenQuiet(avatar);
        var victim=new DeadBoss(world);victim.moveTo(avatar.getX()+10,avatar.getY(),avatar.getZ());world.addFreshEntity(victim);
        test.assertTrue(!victim.isAlive()&&AvatarAIClass.enemy(victim,avatar),"LivingEntity target selection cannot depend on isAlive or positive health");
        new AvatarAIClass.TargetGoal(avatar).tick();test.assertTrue(avatar.getTarget()==victim,"A registered non-alive LivingEntity is targetable");avatar.setTarget(null);
        AvatarAIClass.tick(avatar);
        test.assertTrue(AvatarAbsoluteDamageClass.transcenPending(victim)&&victim.testBar.getProgress()==0,"Nearby zero-health LivingEntity starts execution and forces its base-typed boss event empty");
        var id=victim.getUUID();TranscenHiddenEntities.transcenDismiss((Zombie) avatar);test.runAfterDelay(23,()->{test.assertTrue(world.getEntity(id)==null,"Nearby zero-health execution completes removal");test.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=80)
    public static void removedEntityStillShowsZero(GameTestHelper test){
        var world=test.getLevel();var victim=test.spawn(EntityType.PIG,new BlockPos(2,4,2));var hud=new CachedHud(victim);
        var bar=new ServerBossEvent(net.minecraft.network.chat.Component.literal("Already removed"),BossEvent.BossBarColor.PURPLE,BossEvent.BossBarOverlay.NOTCHED_10);
        AvatarBossRegestryClass.transcenPacket(ClientboundBossEventPacket.createAddPacket(bar));
        int id=victim.getId();var uuid=victim.getUUID();victim.discard();
        AvatarAbsoluteDamageClass.transcenAccept(world,id,uuid,null,List.of(new AvatarAbsoluteKillClass.TranscenBar(bar.getId(),bar.getName(),bar.getColor(),bar.getOverlay())));
        test.assertTrue(!AvatarAbsoluteDamageClass.transcenBars(world).isEmpty()&&AvatarBossRegestryClass.transcenPacket(ClientboundBossEventPacket.createRemovePacket(bar.getId())),"Empty bar survives a remove packet even when the entity was already removed");
        test.assertTrue(hud.getHealth()==0,"A cached HUD with an entity reference is forced to report zero");
        AvatarAbsoluteDamageClass.transcenClear();test.assertTrue(hud.getHealth()==200,"Clearing the visual record releases its HUD override");test.succeed();
    }
}
