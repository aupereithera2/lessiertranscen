package net.minecraft.lessiertranscen.check;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.nativecore.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

@GameTestHolder(TranscenMod.MODID) @PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenOwnerChecks {
    public static void transcenQuiet(Zombie avatar){try{for(var field:Mob.class.getDeclaredFields())if(net.minecraft.world.entity.ai.goal.GoalSelector.class.isAssignableFrom(field.getType())){field.setAccessible(true);((net.minecraft.world.entity.ai.goal.GoalSelector)field.get(avatar)).removeAllGoals(goal->true);}}catch(ReflectiveOperationException error){throw new RuntimeException(error);}}
    private static final AtomicReference<List<Entity>> TRANSCEN_CAPTURE=new AtomicReference<>();
    @SubscribeEvent public static void transcenJoined(EntityJoinLevelEvent event){var list=TRANSCEN_CAPTURE.get();if(list!=null&&(TranscenHiddenEntities.isKillerPotion(event.getEntity())||TranscenHiddenEntities.isArrow(event.getEntity())))list.add(event.getEntity());}
    @GameTest(template="empty",timeoutTicks=3000)
    public static void nativeAuthority(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,2,2));
        transcenQuiet(avatar);
        test.assertTrue(avatar instanceof Zombie,"Zombie inheritance must be preserved");
        test.assertTrue(TranscenNative.read(avatar)==300,"DLL owns initial health");
        avatar.getAttribute(Attributes.ARMOR).setBaseValue(30);
        test.assertTrue(!avatar.hurt(world.damageSources().generic(),4),"Post-armor damage under one must be ignored");
        test.assertTrue(avatar.hurt(world.damageSources().generic(),10)&&TranscenNative.read(avatar)==299,"Qualifying hit deducts exactly one");
        long hit=System.nanoTime();
        test.assertTrue(!avatar.hurt(world.damageSources().genericKill(),Float.MAX_VALUE),"Cooldown blocks repeated hurt");
        avatar.setHealth(0);avatar.getEntityData().set(LivingEntity.DATA_HEALTH_ID,0F);
        test.assertTrue(avatar.getHealth()==299&&avatar.getEntityData().get(LivingEntity.DATA_HEALTH_ID)==299F,"Java and direct metadata cannot own native health");
        try(var input=TranscenOwnerChecks.class.getResourceAsStream("/net/minecraft/lessiertranscen/entity/EntityAvatarClass.class")){
            if(input!=null){
                var node=new ClassNode();new ClassReader(input.readAllBytes()).accept(node,0);
                for(var method:node.methods)if(method.name.equals("getHealth")&&method.desc.equals("()F")){method.instructions.clear();method.tryCatchBlocks.clear();if(method.localVariables!=null)method.localVariables.clear();method.instructions.add(new LdcInsnNode(9999F));method.instructions.add(new InsnNode(Opcodes.FRETURN));}
                var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);
                if(TranscenNative.isModifiable(avatar.getClass()))test.assertTrue(TranscenNative.redefine(avatar.getClass(),writer.toByteArray()),"Test must actually redefine getHealth");
            }
            test.assertTrue(avatar.getHealth()==299,"Native class hook must restore DLL truth after method tampering");
        }catch(java.io.IOException error){throw new RuntimeException(error);}
        var saved=new CompoundTag();avatar.addAdditionalSaveData(saved);
        test.assertTrue(saved.getByteArray("TranscenNativeHealth").length>=28&&!saved.contains("TranscenTrueHealth"),"Save must contain authenticated ciphertext rather than plaintext HP");
        var restored=TranscenMod.AVATAR.get().create(world);restored.setUUID(avatar.getUUID());restored.readAdditionalSaveData(saved);
        test.assertTrue(TranscenNative.read(restored)==299,"Encrypted snapshot restores the same health before world registration");
        var corrupt=saved.copy();byte[] bytes=corrupt.getByteArray("TranscenNativeHealth");bytes[bytes.length-1]^=1;corrupt.putByteArray("TranscenNativeHealth",bytes);
        var rejected=TranscenMod.AVATAR.get().create(world);rejected.setUUID(avatar.getUUID());rejected.readAdditionalSaveData(corrupt);
        test.assertTrue(TranscenNative.read(rejected)==0,"Tampered ciphertext fails closed");
        var id=avatar.getId();var uuid=avatar.getUUID();world.entityManager.visibleEntityStorage.byId.remove(id);world.entityManager.visibleEntityStorage.byUuid.remove(uuid);world.entityTickList.active.remove(id);
        avatar.removalReason=Entity.RemovalReason.DISCARDED;avatar.dead=true;AvatarRessurectClass.transcenMaintain(world);
        test.assertTrue(world.entityManager.visibleEntityStorage.byId.get(id)==avatar&&world.entityTickList.active.get(id)==avatar&&!avatar.dead&&avatar.removalReason==null,"Storage repair retains DLL health");
        test.onEachTick(()->{if(System.nanoTime()-hit<260_000_000L)return;test.assertTrue(avatar.hurt(world.damageSources().genericKill(),Float.MAX_VALUE)&&TranscenNative.read(avatar)==298,"Damage resumes after 250ms and still deducts only one");TranscenHiddenEntities.transcenDismiss((Zombie) avatar);test.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=100000)
    public static void nativeDepletion(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,2,2));long start=System.nanoTime();int[] accepted={0};
        transcenQuiet(avatar);
        test.onEachTick(()->{
            if(avatar.hurt(world.damageSources().genericKill(),Float.MAX_VALUE))accepted[0]++;
            if(TranscenNative.read(avatar)>0)return;
            test.assertTrue(accepted[0]==300,"Exactly 300 qualifying accepted hits exhaust native HP");
            test.assertTrue(System.nanoTime()-start>=74_000_000_000L,"250ms native cooldown cannot be bypassed by accelerated game ticks");
            var uuid=avatar.getUUID();avatar.remove(Entity.RemovalReason.KILLED);test.assertTrue(avatar.isRemoved()&&world.getEntity(uuid)==null,"Native zero health releases all removal protection");test.succeed();
        });
    }
    public static final class GuardedZombie extends Zombie {
        GuardedZombie(net.minecraft.world.level.Level level){super(EntityType.ZOMBIE,level);getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);super.setHealth(200);setNoAi(true);}
        public float getHealth(){return 1000;}
        public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return false;}
        public void setHealth(float health){}
        public boolean isDeadOrDying(){return false;}
        public boolean isAlive(){return true;}
        public void die(net.minecraft.world.damagesource.DamageSource source){}
        public void remove(Entity.RemovalReason reason){}
    }
    public static final class OrdinaryState {public float getHealth(){return 7;}public boolean isAlive(){return false;}}
    @GameTest(template="empty",timeoutTicks=1000)
    public static void karmaAndCutter(GameTestHelper test){
        var world=test.getLevel();var victim=new GuardedZombie(world);victim.moveTo(test.absolutePos(new BlockPos(2,2,2)),0,0);world.addFreshEntity(victim);
        test.assertTrue(AvatarAbsoluteDamageClass.apply(victim,world.damageSources().generic(),40),"Bottom damage bypasses rejected hurt");
        test.assertTrue(AvatarAbsoluteDamageClass.get(victim)==160&&victim.getHealth()==160,"Copied karma declaration clamp and true write");
        try{test.assertTrue((Float)victim.getClass().getMethod("getHealth").invoke(victim)==160,"Actual reflective invoke must see clamped health");var handle=java.lang.invoke.MethodHandles.lookup().findVirtual(GuardedZombie.class,"getHealth",java.lang.invoke.MethodType.methodType(float.class));test.assertTrue((float)handle.invoke(victim)==160,"MethodHandle invocation must see the declaration clamp");}catch(Throwable error){throw new RuntimeException(error);}
        var state=new OrdinaryState();test.assertTrue(state.getHealth()==7&&!state.isAlive(),"Unrelated non-entity methods retain behavior");
        float debt=EngenderHooks.getKarmaPollution(victim);var uuid=victim.getUUID();
        test.runAfterDelay(30,()->{
            test.assertTrue(EngenderHooks.getKarmaPollution(victim)==debt,"No passive karma decay");
            AvatarAbsoluteDamageClass.transcenExecute(victim,null);
            test.assertTrue(EngenderHooks.custom_getHealthOf(victim)<=0,"Execute applies 100% current bottom health plus Cutter zero cap");
        });
        test.runAfterDelay(60,()->{test.assertTrue(world.getEntity(uuid)==null&&victim.removalReason==Entity.RemovalReason.DISCARDED,"Complete Cutter chain physically purges a resistant target after 21 ticks");test.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void arrowAndKiller(GameTestHelper test){
        var world=test.getLevel();var wither=test.spawn(EntityType.WITHER,new BlockPos(8,2,2));wither.setNoAi(true);wither.setHealth(150);
        var zombie=test.spawn(EntityType.ZOMBIE,new BlockPos(6,2,2));zombie.setNoAi(true);float zombieHealth=AvatarAbsoluteDamageClass.get(zombie);
        test.setBlock(new BlockPos(5,3,2),Blocks.STONE);
        var arrow=TranscenMod.TRANSCEN_ARROW.get().create(world);Vec3 start=net.minecraft.world.phys.Vec3.atCenterOf(test.absolutePos(new BlockPos(2,3,2)));TranscenHiddenEntities.transcenLaunch((AbstractArrow) arrow, start,new Vec3(10,0,0));world.addFreshEntity(arrow);
        arrow.setDeltaMovement(new Vec3(-100,10,30));arrow.setPos(start.x+50,start.y,start.z);arrow.remove(Entity.RemovalReason.DISCARDED);arrow.setRemoved(Entity.RemovalReason.DISCARDED);
        test.assertTrue(!arrow.isRemoved()&&arrow.getDeltaMovement().equals(new Vec3(10,0,0)),"Arrow ignores motion, position and removal redirection");
        arrow.tick();test.assertTrue(Math.abs(arrow.getX()-start.x-10)<.0001,"Arrow travels exactly 200m/s through a wall");
        test.assertTrue(AvatarAbsoluteDamageClass.currentHealth(wither)==50,"Arrow ignores Wither half-health shield");
        for(int i=1;i<20;i++)arrow.tick();test.assertTrue(arrow.isRemoved(),"Arrow removes itself at 20 ticks through the explicit two-side path");
        var pig=test.spawn(EntityType.PIG,new BlockPos(4,2,12));pig.setNoAi(true);
        var potion=TranscenMod.KILLER_SPLASH.get().create(world);potion.setItem(TranscenMod.KILLER_POTION.get().getDefaultInstance());var center=Vec3.atCenterOf(test.absolutePos(new BlockPos(3,2,12)));potion.setPos(center);world.addFreshEntity(potion);
        try{var lookup=java.lang.invoke.MethodHandles.privateLookupIn(potion.getClass(),net.minecraft.lessiertranscen.boot.AliceHotSpot.trustedLookup());lookup.findVirtual(potion.getClass(),"onHit",java.lang.invoke.MethodType.methodType(void.class,HitResult.class)).invoke(potion,new BlockHitResult(center,Direction.UP,net.minecraft.core.BlockPos.containing(center),false));}catch(Throwable error){throw new RuntimeException(error);}
        test.assertTrue(EngenderHooks.custom_getHealthOf(pig)<=0&&potion.isRemoved(),"Real Killer Potion splash executes living targets and removes spent potion");
        var lines=new ArrayList<net.minecraft.network.chat.Component>();TranscenMod.KILLER_POTION.get().appendHoverText(TranscenMod.KILLER_POTION.get().getDefaultInstance(),world,lines,net.minecraft.world.item.TooltipFlag.Default.NORMAL);test.assertTrue(lines.stream().anyMatch(line->line.getString().equals("Killer 127")),"Exact Killer 127 tooltip");test.succeed();
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void rainGeometry(GameTestHelper test){
        var world=test.getLevel();var owner=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));var target=test.spawn(EntityType.PIG,new BlockPos(2,4,12));target.setNoAi(true);
        transcenQuiet(owner);
        var rain=new AvatarSkillsClass();var captured=new ArrayList<Entity>();TRANSCEN_CAPTURE.set(captured);try{for(int i=0;i<40;i++)AvatarSkillsClass.transcenTick(rain, owner,target);}finally{TRANSCEN_CAPTURE.set(null);}
        var potions=captured.stream().filter(e->TranscenHiddenEntities.isKillerPotion(e)).toList();var arrows=captured.stream().filter(e->TranscenHiddenEntities.isArrow(e)).map(e->(AbstractArrow)e).toList();
        test.assertTrue(potions.size()==500&&arrows.size()==800,"Exactly 500 potions and 800 arrows per four-times-duration burst");
        for(var potion:potions){double surface=world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,potion.getBlockX(),potion.getBlockZ());test.assertTrue(Math.abs(potion.getX()-target.getX())<=32&&Math.abs(potion.getZ()-target.getZ())<=32&&potion.getY()>=target.getY()+20&&potion.getY()>=surface+32,"Potion rain geometry");}
        Vec3 direction=TranscenHiddenEntities.transcenDirection(arrows.get(0));test.assertTrue(Math.abs(direction.length()-10)<.00001,"Arrow rain uses 200m/s");for(var arrow:arrows)test.assertTrue(TranscenHiddenEntities.transcenDirection(arrow).equals(direction),"All rain arrows are parallel, never individually homing");
        var second=new ArrayList<Entity>();TRANSCEN_CAPTURE.set(second);try{AvatarSkillsClass.transcenTick(rain, owner,target);}finally{TRANSCEN_CAPTURE.set(null);}test.assertTrue(second.isEmpty(),"Cooldown blocks an immediate second burst");for(var entity:captured){if(TranscenHiddenEntities.isArrow(entity))TranscenHiddenEntities.transcenVanish((AbstractArrow) entity, true);else if(TranscenHiddenEntities.isKillerPotion(entity))TranscenHiddenEntities.transcenDiscard((ThrownPotion) entity);else entity.discard();}TranscenHiddenEntities.transcenDismiss((Zombie) owner);target.discard();test.succeed();
    }
}
