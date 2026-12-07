package net.minecraft.lessiertranscen.network;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.nativecore.EngenderHooks;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
public final class TranscenPackets {
    private static final String TRANSCEN_PROTOCOL="0.1.2-precise1";
    private static final SimpleChannel TRANSCEN_WIRE=NetworkRegistry.newSimpleChannel(new ResourceLocation(TranscenMod.MODID,"wire"),()->TRANSCEN_PROTOCOL,TRANSCEN_PROTOCOL::equals,TRANSCEN_PROTOCOL::equals);
    private static boolean transcenReady;
    public record TranscenMessage(int kind,int id,UUID uuid,float value,float extra){}
    public static final synchronized void transcenInit(){if(transcenReady)return;transcenReady=true;
        TRANSCEN_WIRE.registerMessage(0,TranscenMessage.class,(message,out)->{out.writeVarInt(message.kind);out.writeVarInt(message.id);out.writeUUID(message.uuid);out.writeFloat(message.value);out.writeFloat(message.extra);},in->new TranscenMessage(in.readVarInt(),in.readVarInt(),in.readUUID(),in.readFloat(),in.readFloat()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenClientWire.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(1,TranscenClear.class,(message,out)->{},in->new TranscenClear(),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{var player=context.getSender();if(player!=null&&player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))net.minecraft.lessiertranscen.entity.TranscenEgg.transcenClear(player);});context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        TRANSCEN_WIRE.registerMessage(2,TranscenBossBinding.class,(message,out)->{out.writeUUID(message.owner);out.writeUUID(message.bar);out.writeVarInt(message.health);out.writeBoolean(message.active);},in->new TranscenBossBinding(in.readUUID(),in.readUUID(),in.readVarInt(),in.readBoolean()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenClientWire.transcenBoss(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(3,TranscenBossReset.class,(message,out)->{},in->new TranscenBossReset(),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{net.minecraft.lessiertranscen.entity.TranscenBossRegistry.transcenClear();net.minecraft.lessiertranscen.entity.TranscenZeroBars.transcenClear();DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{net.minecraft.lessiertranscen.entity.TranscenSkillCleanup.transcenClearClient();var world=net.minecraft.client.Minecraft.getInstance().level;if(world!=null)net.minecraft.lessiertranscen.entity.TranscenSkillCleanup.transcenClear(world);net.minecraft.lessiertranscen.client.TranscenManifestVisual.transcenClear();});});context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(4,TranscenFacing.class,(message,out)->{out.writeVarInt(message.id);out.writeUUID(message.owner);out.writeFloat(message.yaw);out.writeFloat(message.pitch);out.writeFloat(message.head);out.writeFloat(message.body);},in->new TranscenFacing(in.readVarInt(),in.readUUID(),in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenClientWire.transcenFacing(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(5,TranscenZero.class,(message,out)->{out.writeVarInt(message.id);out.writeUUID(message.entity);out.writeCollection(message.bars,(buffer,bar)->{buffer.writeUUID(bar.id());buffer.writeComponent(bar.name());buffer.writeEnum(bar.color());buffer.writeEnum(bar.overlay());});},in->new TranscenZero(in.readVarInt(),in.readUUID(),in.readList(buffer->new net.minecraft.lessiertranscen.entity.TranscenBossSync.TranscenBar(buffer.readUUID(),buffer.readComponent(),buffer.readEnum(net.minecraft.world.BossEvent.BossBarColor.class),buffer.readEnum(net.minecraft.world.BossEvent.BossBarOverlay.class)))),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenClientWire.transcenZero(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(6,TranscenForm.class,(message,out)->{out.writeUUID(message.owner);out.writeResourceLocation(message.world);out.writeInt(message.phase);out.writeLong(message.since);},in->new TranscenForm(in.readUUID(),in.readResourceLocation(),in.readInt(),in.readLong()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenManifestVisual.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(7,TranscenAnnihilationNotice.class,(message,out)->{out.writeVarInt(message.kind);out.writeVarInt(message.id);out.writeUUID(message.uuid);out.writeUtf(message.type);out.writeResourceLocation(message.world);out.writeDouble(message.point.x);out.writeDouble(message.point.y);out.writeDouble(message.point.z);},in->new TranscenAnnihilationNotice(in.readVarInt(),in.readVarInt(),in.readUUID(),in.readUtf(),in.readResourceLocation(),new net.minecraft.world.phys.Vec3(in.readDouble(),in.readDouble(),in.readDouble())),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.entity.TranscenAnnihilation.transcenClient(message.kind,message.id,message.uuid,message.type,message.world,message.point)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(8,TranscenSeal.class,(message,out)->{out.writeResourceLocation(message.world);out.writeUUID(message.root);out.writeUUID(message.target);out.writeVarInt(message.id);},in->new TranscenSeal(in.readResourceLocation(),in.readUUID(),in.readUUID(),in.readVarInt()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenClientClosure.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(9,TranscenReceipt.class,(message,out)->{out.writeUUID(message.root);out.writeUUID(message.target);out.writeVarInt(message.mask);},in->new TranscenReceipt(in.readUUID(),in.readUUID(),in.readVarInt()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{var player=context.getSender();if(player!=null)net.minecraft.lessiertranscen.entity.TranscenClosure.transcenReceipt(player,message.root,message.target,message.mask);});context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        TRANSCEN_WIRE.registerMessage(10,TranscenAwakening.class,(message,out)->{out.writeUUID(message.owner);out.writeResourceLocation(message.world);out.writeLong(message.token);out.writeLong(message.epoch);out.writeVarInt(message.phase);},in->new TranscenAwakening(in.readUUID(),in.readResourceLocation(),in.readLong(),in.readLong(),in.readVarInt()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.client.TranscenAwakeningClient.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(11,TranscenAwakeningAck.class,(message,out)->{out.writeUUID(message.owner);out.writeLong(message.token);out.writeLong(message.epoch);},in->new TranscenAwakeningAck(in.readUUID(),in.readLong(),in.readLong()),(message,supplier)->{
            var context=supplier.get();var player=context.getSender();if(player!=null)net.minecraft.lessiertranscen.nativecore.TranscenManifestClock.transcenAck(player,message.owner,message.token,message.epoch);context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        TRANSCEN_WIRE.registerMessage(12,TranscenManualAllReturn.class,(message,out)->out.writeBoolean(message.active),in->new TranscenManualAllReturn(in.readBoolean()),(message,supplier)->{var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenManual(true,message.active)));context.setPacketHandled(true);},Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(13,TranscenAvatarSnapshot.class,(m,out)->{out.writeUUID(m.uuid);out.writeResourceLocation(m.dim);out.writeVarInt(m.entityId);out.writeDouble(m.x);out.writeDouble(m.y);out.writeDouble(m.z);out.writeFloat(m.yaw);out.writeFloat(m.pitch);out.writeFloat(m.headYaw);out.writeFloat(m.bodyYaw);out.writeVarInt(m.health);out.writeVarInt(m.phase);out.writeVarInt(m.ageTicks);},in->new TranscenAvatarSnapshot(in.readUUID(),in.readResourceLocation(),in.readVarInt(),in.readDouble(),in.readDouble(),in.readDouble(),in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat(),in.readVarInt(),in.readVarInt(),in.readVarInt()),(m,supplier)->{var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->net.minecraft.lessiertranscen.entity.TranscenAuthority.acceptClientSnapshot(m.uuid,m.dim,m.entityId,m.x,m.y,m.z,m.yaw,m.pitch,m.headYaw,m.bodyYaw,m.health,m.phase,m.ageTicks)));context.setPacketHandled(true);},Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public record TranscenAvatarSnapshot(UUID uuid,ResourceLocation dim,int entityId,double x,double y,double z,float yaw,float pitch,float headYaw,float bodyYaw,int health,int phase,int ageTicks){}
    public static final void transcenAvatarSnapshot(UUID uuid,ResourceLocation dim,int entityId,double x,double y,double z,float yaw,float pitch,float headYaw,float bodyYaw,int health,int phase,int ageTicks){
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenAvatarSnapshot(uuid,dim,entityId,x,y,z,yaw,pitch,headYaw,bodyYaw,health,phase,ageTicks));
    }
    public record TranscenManualAllReturn(boolean active){}
    public static final void transcenManualAllReturn(boolean active){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenManualAllReturn(active));}
    public record TranscenAwakening(UUID owner,ResourceLocation world,long token,long epoch,int phase){}
    public record TranscenAwakeningAck(UUID owner,long token,long epoch){}
    public static final void transcenAwakening(net.minecraft.server.level.ServerPlayer player,UUID owner,ResourceLocation world,long token,long epoch,int phase){TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),new TranscenAwakening(owner,world,token,epoch,phase));}
    public static final void transcenAwakeningAck(UUID owner,long token,long epoch){TRANSCEN_WIRE.sendToServer(new TranscenAwakeningAck(owner,token,epoch));}
    public record TranscenSeal(ResourceLocation world,UUID root,UUID target,int id){}
    public record TranscenReceipt(UUID root,UUID target,int mask){}
    public static final void transcenSeal(net.minecraft.server.level.ServerLevel world,UUID root,UUID target,int id){TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(world::dimension),new TranscenSeal(world.dimension().location(),root,target,id));}
    public static final void transcenReceipt(UUID root,UUID target,int mask){TRANSCEN_WIRE.sendToServer(new TranscenReceipt(root,target,mask));}
    public record TranscenAnnihilationNotice(int kind,int id,UUID uuid,String type,ResourceLocation world,net.minecraft.world.phys.Vec3 point){}
    public static final void transcenAnnihilation(net.minecraft.server.level.ServerLevel world,int kind,int id,UUID uuid,String type,net.minecraft.world.phys.Vec3 point){TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(world::dimension),new TranscenAnnihilationNotice(kind,id,uuid,type,world.dimension().location(),point));}
    public record TranscenForm(UUID owner,ResourceLocation world,int phase,long since){}
    public static final void transcenForm(net.minecraft.world.entity.monster.Zombie avatar,int phase,long since){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenForm(avatar.getUUID(),avatar.level().dimension().location(),phase,since));}
    public static final void transcenAllState(boolean active){if(active&&net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenManualServer){transcenManualAllReturn(true);return;}TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenForm(new UUID(0,0),new ResourceLocation("minecraft","overworld"),-1,active?1:0));}
    private static final void transcenSend(Entity entity,int kind,float value,float extra){if(entity.level().isClientSide)return;transcenInit();TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(()->entity.level().dimension()),new TranscenMessage(kind,entity.getId(),entity.getUUID(),value,extra));}
    public static final void transcenCut(Entity entity,float health){transcenSend(entity,0,health,0);}
    public static final void transcenRemove(Entity entity,boolean arrow){transcenSend(entity,arrow?2:1,0,0);}
    public static final void transcenKarma(LivingEntity entity,float reference){transcenSend(entity,3,EngenderHooks.getKarmaPollution(entity),reference);}
    public static final void transcenDismiss(Entity entity){transcenSend(entity,4,0,0);}
    public static final void transcenHealth(Entity entity,int health){transcenSend(entity,5,health,0);}
    public static final void transcenHealth(Entity entity,net.minecraft.server.level.ServerPlayer player,int health){if(entity.level().isClientSide)return;transcenInit();TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),new TranscenMessage(5,entity.getId(),entity.getUUID(),health,0));}
    public record TranscenClear(){}
    public record TranscenBossBinding(UUID owner,UUID bar,int health,boolean active){}
    public record TranscenBossReset(){}
    public record TranscenFacing(int id,UUID owner,float yaw,float pitch,float head,float body){}
    public record TranscenZero(int id,UUID entity,java.util.List<net.minecraft.lessiertranscen.entity.TranscenBossSync.TranscenBar> bars){}
    public static final void transcenZero(LivingEntity entity,java.util.List<net.minecraft.lessiertranscen.entity.TranscenBossSync.TranscenBar> bars){TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(()->entity.level().dimension()),new TranscenZero(entity.getId(),entity.getUUID(),bars));}
    private static final TranscenFacing transcenFacing(net.minecraft.world.entity.monster.Zombie avatar){return new TranscenFacing(avatar.getId(),avatar.getUUID(),avatar.getYRot(),avatar.getXRot(),avatar.getYHeadRot(),avatar.yBodyRot);}
    public static final void transcenOrientation(net.minecraft.world.entity.monster.Zombie avatar){TRANSCEN_WIRE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->avatar),transcenFacing(avatar));}
    public static final void transcenOrientation(net.minecraft.world.entity.monster.Zombie avatar,net.minecraft.server.level.ServerPlayer player){TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),transcenFacing(avatar));}
    public static final void transcenBoss(net.minecraft.world.entity.monster.Zombie avatar,net.minecraft.server.level.ServerBossEvent bar,net.minecraft.server.level.ServerPlayer player,boolean active){
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),new TranscenBossBinding(avatar.getUUID(),bar.getId(),net.minecraft.lessiertranscen.nativecore.TranscenNative.read(avatar),active));
    }
    public static final void transcenBossReset(){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenBossReset());}
    public static final void transcenClearRequest(){TRANSCEN_WIRE.sendToServer(new TranscenClear());}
}
