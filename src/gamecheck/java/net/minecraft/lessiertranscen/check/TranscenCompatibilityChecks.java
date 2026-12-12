package net.minecraft.lessiertranscen.check;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.nativecore.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;

@GameTestHolder(TranscenMod.MODID) @PrefixGameTestTemplate(false)
public final class TranscenCompatibilityChecks {
    @GameTest(template="empty",timeoutTicks=60)
    public static void untickedArrowExpiry(GameTestHelper test){
        var world=test.getLevel();var arrow=TranscenMod.TRANSCEN_ARROW.get().create(world);
        TranscenHiddenEntities.transcenLaunch((AbstractArrow) arrow, new Vec3(test.absolutePos(new BlockPos(2,2,2)).getX(),world.getMinBuildHeight()-32,test.absolutePos(new BlockPos(2,2,2)).getZ()),new Vec3(10,0,0));world.addFreshEntity(arrow);
        test.runAfterDelay(22,()->{test.assertTrue(arrow.isRemoved()&&world.entityManager.visibleEntityStorage.byId.get(arrow.getId())==null,"Arrows outside ticking sections still disappear after one second");test.succeed();});
    }
    @GameTest(template="empty",batch="transcenClear",timeoutTicks=100)
    public static void worldClearAndReload(GameTestHelper test){
        var world=test.getLevel();var old=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));var saved=new net.minecraft.nbt.CompoundTag();old.addAdditionalSaveData(saved);
        ItemAvatarSpawnEggClass.transcenClear(net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(world));
        test.assertTrue(old.isRemoved()&&AvatarEntityDefenseClass.transcenAll(world).isEmpty(),"Spawn egg authorized clear removes every retained avatar");
        var restored=TranscenMod.AVATAR.get().create(world);restored.setUUID(old.getUUID());restored.readAdditionalSaveData(saved);
        test.assertTrue(restored.isRemoved()&&TranscenHiddenEntities.isAvatar(restored)&&net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(restored),"An older unloaded snapshot cannot resurrect after an egg clear");
        var fresh=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(4,4,2));test.assertTrue(fresh.isAlive()&&TranscenHiddenEntities.isAvatar(fresh)&&!net.minecraft.lessiertranscen.nativecore.TranscenNative.isDismissed(fresh),"Fresh spawn eggs still work after a global clear");TranscenHiddenEntities.transcenDismiss((Zombie) fresh);test.succeed();
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void directTopologyDefense(GameTestHelper test){
        var world=test.getLevel();var avatar=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));
        Entity entity=avatar;var id=entity.getId();var uuid=entity.getUUID();var start=entity.position();var callback=entity.levelCallback;
        var section=world.entityManager.sectionStorage.getOrCreateSection(SectionPos.asLong(entity.blockPosition()));
        // Same vanilla storage operations as a complete direct-list remover. No heartbeat/repair here.
        entity.removalReason=Entity.RemovalReason.KILLED;
        entity.setRemoved(Entity.RemovalReason.KILLED);entity.onRemovedFromWorld();entity.invalidateCaps();
        entity.levelCallback.onRemove(Entity.RemovalReason.KILLED);
        for(var entry:section.storage.byClass.entrySet())entry.getValue().remove(entity);
        section.storage.allInstances.remove(entity);
        world.entityTickList.active.remove(id);
        world.entityManager.visibleEntityStorage.byId.remove(id);
        world.entityManager.visibleEntityStorage.byUuid.remove(uuid);
        world.entityManager.knownUuids.remove(uuid);
        world.getChunkSource().chunkMap.entityMap.remove(id);
        world.navigatingMobs.remove(avatar);
        entity.isAddedToWorld=false;entity.levelCallback=EntityInLevelCallback.NULL;
        entity.position=new Vec3(30000512,0,0);entity.blockPosition=new BlockPos(30000512,0,0);entity.setPosRaw(30000512,0,0);
        var replacement=new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(world.entityManager.visibleEntityStorage.byId);replacement.remove(id);world.entityManager.visibleEntityStorage.byId=replacement;
        var replacementTicks=new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>(world.entityTickList.active);replacementTicks.remove(id);world.entityTickList.active=replacementTicks;
        var replacementList=new ArrayList<>(section.storage.allInstances);replacementList.remove(entity);section.storage.allInstances=replacementList;
        test.assertTrue(entity.removalReason==null&&entity.isAddedToWorld&&entity.levelCallback==callback,"Removal flags and callback are protected before repair");
        test.assertTrue(world.entityManager.visibleEntityStorage.byId.get(id)==entity&&world.entityManager.visibleEntityStorage.byUuid.get(uuid)==entity&&world.entityManager.knownUuids.contains(uuid),"Both lookup maps and UUID membership remain physically present");
        test.assertTrue(world.entityTickList.active.get(id)==entity&&section.storage.contains(entity)&&world.getChunkSource().chunkMap.entityMap.get(id)!=null,"Ticking, physical section and tracking survive without resurrection");
        test.assertTrue(entity.position().equals(start)&&entity.blockPosition().equals(BlockPos.containing(start)),"Direct far-world teleport is rejected");
        var guarded=net.minecraft.lessiertranscen.nativecore.TranscenHolderProtect.transcenList(new ArrayList<Entity>(List.of(entity)),TranscenHolderProtect::transcenProtected);
        int visited=0;for(var iterator=guarded.iterator();iterator.hasNext();){iterator.next();iterator.remove();if(++visited>2)throw new AssertionError("Guard iterator must advance");}
        guarded.clear();guarded.removeIf(value->true);test.assertTrue(guarded.size()==1,"Bulk and iterator list removal are refused without looping");
        var ordinary=test.spawn(EntityType.PIG,new BlockPos(4,4,2));ordinary.discard();test.assertTrue(ordinary.isRemoved(),"Ordinary entity removal is unaffected");
        TranscenHiddenEntities.transcenDismiss((Zombie) avatar);test.assertTrue(entity.isRemoved()&&world.entityManager.visibleEntityStorage.byId.get(id)==null&&world.entityTickList.active.get(id)==null,"Authorized dismissal bypasses every defense immediately");
        test.succeed();
    }
    public static final class PrivateLedgerPig extends Pig {
        PrivateLedgerPig(net.minecraft.world.level.Level level){super(EntityType.PIG,level);AvatarAbsoluteDamageClass.set(this,0);}
        public float getHealth(){return 200;}
        public boolean isAlive(){return true;}
        public boolean isDeadOrDying(){return false;}
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void privateLedgerCoexistence(GameTestHelper test){
        var pig=new PrivateLedgerPig(test.getLevel());
        test.assertTrue(EngenderHooks.custom_getHealthOf(pig)==200&&EngenderHooks.custom_isAliveOf(pig)&&!EngenderHooks.custom_isDeadOrDyingOf(pig),"Untouched private ledgers cannot be misclassified as dead by the true health decoy");
        test.succeed();
    }
    public static final class CountedPig extends Pig {
        int boxes;
        CountedPig(net.minecraft.world.level.Level level){super(EntityType.PIG,level);setNoAi(true);}
        public AABB getBoundingBox(){boxes++;return super.getBoundingBox();}
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void indexedQueries(GameTestHelper test){
        var world=test.getLevel();var owner=test.spawn(TranscenMod.AVATAR.get(),new BlockPos(2,4,2));
        var distant=new CountedPig(world);distant.moveTo(owner.getX()+160,owner.getY(),owner.getZ());world.addFreshEntity(distant);distant.boxes=0;
        world.getEntitiesOfClass(Pig.class,owner.getBoundingBox().inflate(2));
        test.assertTrue(distant.boxes==0,"Small projectile/avoidance queries must not visit distant entity boxes");
        distant.discard();TranscenHiddenEntities.transcenDismiss((Zombie) owner);test.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void tesRendererAnchor(GameTestHelper test){
        try(var stream=TranscenCompatibilityChecks.class.getResourceAsStream("/net/minecraft/lessiertranscen/client/AvatarAbsoluteKillRenderClass.class")){
            var node=new org.objectweb.asm.tree.ClassNode();new org.objectweb.asm.ClassReader(stream.readAllBytes()).accept(node,0);
            int anchors=0;boolean falling=false;
            for(var method:node.methods){
                if(method.name.equals("transcenRender"))for(var instruction:method.instructions.toArray()){
                    if(instruction instanceof org.objectweb.asm.tree.MethodInsnNode call&&call.owner.equals("net/minecraft/client/renderer/entity/EntityRenderer")&&call.desc.equals("(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))anchors++;
                }
                if(method.name.equals("transcenRender")||method.name.equals("transcenTumble"))for(var instruction:method.instructions.toArray()){
                    if(instruction instanceof org.objectweb.asm.tree.FieldInsnNode field&&field.name.equals("TRANSCEN_CLIENT_TICKS"))falling=true;
                }
            }
            test.assertTrue(anchors==2&&falling,"Complete replacement contains real TES render injection anchors and retains falling pose");test.succeed();
        }catch(java.io.IOException error){throw new RuntimeException(error);}
    }
}
