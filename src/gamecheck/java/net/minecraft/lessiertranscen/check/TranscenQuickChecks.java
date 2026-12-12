package net.minecraft.lessiertranscen.check;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.nativecore.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.UUID;
@GameTestHolder("lessiertranscen_quick") @PrefixGameTestTemplate(false)
public final class TranscenQuickChecks {
    @GameTest(template="empty",timeoutTicks=100)
    public static void rainDuration(GameTestHelper test){TranscenOwnerChecks.rainGeometry(test);}
    @GameTest(template="empty",timeoutTicks=100)
    public static void idleTargetAndRotation(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));TranscenOwnerChecks.transcenQuiet(avatar);
        var flight=new AvatarAIClass.FlightGoal(avatar);flight.tick();var center=avatar.position();double traveled=0;
        for(int i=0;i<400;i++){Vec3 before=avatar.position();flight.tick();avatar.travel(Vec3.ZERO);traveled+=before.distanceTo(avatar.position());test.assertTrue(avatar.position().distanceToSqr(center)<=1024.001,"Idle flight stays within 32m of its fixed center");}
        test.assertTrue(traveled>5,"Idle AI actually flies");
        float yaw=avatar.getYRot(),pitch=avatar.getXRot(),head=avatar.getYHeadRot();
        avatar.setYRot(yaw+100);avatar.setXRot(pitch+100);avatar.setYHeadRot(head+100);
        Entity entity=avatar;entity.yRot=yaw+100;LivingEntity living=avatar;living.yHeadRot=head+100;
        test.assertTrue(avatar.getYRot()==yaw&&avatar.getXRot()==pitch&&avatar.getYHeadRot()==head,"External setters and direct rotation writes are blocked");
        var pig=test.spawn(EntityType.PIG,new BlockPos(8,4,2));pig.setNoAi(true);new AvatarAIClass.TargetGoal(avatar).tick();
        test.assertTrue(avatar.getTarget()!=null&&AvatarAIClass.enemy(avatar.getTarget(),avatar)&&avatar.distanceToSqr(avatar.getTarget())<=65536,"Proactively selects a living target within 256m");
        var player=net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(world);player.getAbilities().instabuild=true;
        test.assertTrue(!AvatarAIClass.enemy(player,avatar)&&!AvatarAIClass.enemy(avatar,avatar),"Creative players and fellow avatars are excluded");player.getAbilities().instabuild=false;
        TranscenHiddenEntities.transcenDismiss((Zombie) avatar);pig.discard();test.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void bossPacketAndMixinGuard(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));TranscenOwnerChecks.transcenQuiet(avatar);
        var bar=new net.minecraft.server.level.ServerBossEvent(TranscenMod.avatarName(),net.minecraft.world.BossEvent.BossBarColor.RED,net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS);
        AvatarBossRegestryClass.transcenBind(world,avatar.getUUID(),bar.getId(),300,true);
        test.assertTrue(AvatarBossRegestryClass.transcenPacket(net.minecraft.network.protocol.game.ClientboundBossEventPacket.createRemovePacket(bar.getId())),"Unauthorized vanilla remove packet is rejected");
        bar.setProgress(0);test.assertTrue(AvatarBossRegestryClass.transcenPacket(net.minecraft.network.protocol.game.ClientboundBossEventPacket.createUpdateProgressPacket(bar)),"Unauthorized zero-progress packet is rejected");
        test.assertTrue(!AvatarBossRegestryClass.transcenPacket(net.minecraft.network.protocol.game.ClientboundBossEventPacket.createRemovePacket(UUID.randomUUID())),"Unrelated boss bars remain unaffected");
        try(var stream=TranscenQuickChecks.class.getClassLoader().getResourceAsStream("net/minecraft/client/renderer/GameRenderer.class")){
            var node=new ClassNode();new ClassReader(stream.readAllBytes()).accept(node,0);
            for(var method:node.methods)if(method.desc.equals("(FJZ)V")){method.instructions.clear();method.tryCatchBlocks.clear();if(method.localVariables!=null)method.localVariables.clear();method.instructions.add(new InsnNode(Opcodes.RETURN));}
            var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);
            var result=new ClassNode();new ClassReader(TranscenPatch.transcenPatch(TranscenQuickChecks.class.getClassLoader(),null,writer.toByteArray())).accept(result,0);
            boolean guarded=false;for(var method:result.methods)if(method.desc.equals("(FJZ)V"))for(var instruction:method.instructions)if(instruction.getOpcode()==Opcodes.RETURN){test.assertTrue(instruction.getPrevious() instanceof MethodInsnNode call&&call.name.equals("transcenFrame"),"Post-mixin frame guard survives an empty cancelled renderer");guarded=true;}
            test.assertTrue(guarded,"Actual client render method was tested");
        }catch(java.io.IOException error){throw new RuntimeException(error);}
        TranscenHiddenEntities.transcenDismiss((Zombie) avatar);test.assertTrue(!AvatarBossRegestryClass.transcenProtect(bar.getId()),"Authorized dismissal removes boss protection");test.succeed();
    }
    @GameTest(template="empty",timeoutTicks=60)
    public static void zeroExecutionAndEggReset(GameTestHelper test){
        var world=test.getLevel();var pig=test.spawn(EntityType.PIG,new BlockPos(2,4,2));pig.setNoAi(true);var id=pig.getUUID();
        AvatarAbsoluteDamageClass.apply(pig,world.damageSources().generic(),pig.getHealth());test.assertTrue(AvatarAbsoluteDamageClass.transcenPending(pig),"Ordinary attack reaching zero starts the complete execution");
        var orphan=UUID.randomUUID();AvatarBossRegestryClass.transcenBind(world,UUID.randomUUID(),orphan,300,true);
        world.setDayTime(18000);world.setWeatherParameters(0,6000,true,true);
        ItemAvatarSpawnEggClass.transcenClear(net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(world));
        test.assertTrue(world.getDayTime()==1000&&!world.getLevelData().isRaining()&&!world.getLevelData().isThundering(),"Egg applies time 1000 and vanilla weather clear");
        test.assertTrue(!AvatarBossRegestryClass.transcenProtect(orphan),"Egg removes orphaned protected bars as well");
        test.runAfterDelay(23,()->{test.assertTrue(world.getEntity(id)==null,"Zero-health attack completes physical removal");test.succeed();});
    }
}
