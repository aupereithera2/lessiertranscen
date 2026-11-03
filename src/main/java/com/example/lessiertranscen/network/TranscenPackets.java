package com.example.lessiertranscen.network;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.nativecore.EngenderHooks;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
public final class TranscenPackets {
    private static final SimpleChannel TRANSCEN_WIRE=NetworkRegistry.newSimpleChannel(new ResourceLocation(TranscenMod.MODID,"wire"),()->"0.1.2","0.1.2"::equals,"0.1.2"::equals);
    private static boolean transcenReady;
    public record TranscenMessage(int kind,int id,UUID uuid,float value,float extra){}
    public static synchronized void transcenInit(){if(transcenReady)return;transcenReady=true;
        TRANSCEN_WIRE.registerMessage(0,TranscenMessage.class,(message,out)->{out.writeVarInt(message.kind);out.writeVarInt(message.id);out.writeUUID(message.uuid);out.writeFloat(message.value);out.writeFloat(message.extra);},in->new TranscenMessage(in.readVarInt(),in.readVarInt(),in.readUUID(),in.readFloat(),in.readFloat()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenClientWire.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(1,TranscenClear.class,(message,out)->{},in->new TranscenClear(),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{var player=context.getSender();if(player!=null&&player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))com.example.lessiertranscen.entity.TranscenEgg.transcenClear(player);});context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        TRANSCEN_WIRE.registerMessage(2,TranscenBossBinding.class,(message,out)->{out.writeUUID(message.owner);out.writeUUID(message.bar);out.writeVarInt(message.health);out.writeBoolean(message.active);},in->new TranscenBossBinding(in.readUUID(),in.readUUID(),in.readVarInt(),in.readBoolean()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenClientWire.transcenBoss(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(3,TranscenBossReset.class,(message,out)->{},in->new TranscenBossReset(),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->{com.example.lessiertranscen.entity.TranscenBossRegistry.transcenClear();com.example.lessiertranscen.entity.TranscenZeroBars.transcenClear();DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenManifestVisual.transcenClear());});context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(4,TranscenFacing.class,(message,out)->{out.writeVarInt(message.id);out.writeUUID(message.owner);out.writeFloat(message.yaw);out.writeFloat(message.pitch);out.writeFloat(message.head);out.writeFloat(message.body);},in->new TranscenFacing(in.readVarInt(),in.readUUID(),in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenClientWire.transcenFacing(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(5,TranscenZero.class,(message,out)->{out.writeVarInt(message.id);out.writeUUID(message.entity);out.writeCollection(message.bars,(buffer,bar)->{buffer.writeUUID(bar.id());buffer.writeComponent(bar.name());buffer.writeEnum(bar.color());buffer.writeEnum(bar.overlay());});},in->new TranscenZero(in.readVarInt(),in.readUUID(),in.readList(buffer->new com.example.lessiertranscen.entity.TranscenBossSync.TranscenBar(buffer.readUUID(),buffer.readComponent(),buffer.readEnum(net.minecraft.world.BossEvent.BossBarColor.class),buffer.readEnum(net.minecraft.world.BossEvent.BossBarOverlay.class)))),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenClientWire.transcenZero(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        TRANSCEN_WIRE.registerMessage(6,TranscenForm.class,(message,out)->{out.writeUUID(message.owner);out.writeResourceLocation(message.world);out.writeInt(message.phase);out.writeLong(message.since);},in->new TranscenForm(in.readUUID(),in.readResourceLocation(),in.readInt(),in.readLong()),(message,supplier)->{
            var context=supplier.get();context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.example.lessiertranscen.client.TranscenManifestVisual.transcenAccept(message)));context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public record TranscenForm(UUID owner,ResourceLocation world,int phase,long since){}
    public static void transcenForm(com.example.lessiertranscen.entity.TranscenZombieAvatar avatar,int phase,long since){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenForm(avatar.getUUID(),avatar.level().dimension().location(),phase,since));}
    public static void transcenAllState(boolean active){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenForm(new UUID(0,0),new ResourceLocation("minecraft","overworld"),-1,active?1:0));}
    private static void transcenSend(Entity entity,int kind,float value,float extra){if(entity.level().isClientSide)return;transcenInit();TRANSCEN_WIRE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->entity),new TranscenMessage(kind,entity.getId(),entity.getUUID(),value,extra));}
    public static void transcenCut(Entity entity,float health){transcenSend(entity,0,health,0);}
    public static void transcenRemove(Entity entity,boolean arrow){transcenSend(entity,arrow?2:1,0,0);}
    public static void transcenKarma(LivingEntity entity,float reference){transcenSend(entity,3,EngenderHooks.getKarmaPollution(entity),reference);}
    public static void transcenDismiss(Entity entity){transcenSend(entity,4,0,0);}
    public record TranscenClear(){}
    public record TranscenBossBinding(UUID owner,UUID bar,int health,boolean active){}
    public record TranscenBossReset(){}
    public record TranscenFacing(int id,UUID owner,float yaw,float pitch,float head,float body){}
    public record TranscenZero(int id,UUID entity,java.util.List<com.example.lessiertranscen.entity.TranscenBossSync.TranscenBar> bars){}
    public static void transcenZero(LivingEntity entity,java.util.List<com.example.lessiertranscen.entity.TranscenBossSync.TranscenBar> bars){TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(()->entity.level().dimension()),new TranscenZero(entity.getId(),entity.getUUID(),bars));}
    private static TranscenFacing transcenFacing(com.example.lessiertranscen.entity.TranscenZombieAvatar avatar){return new TranscenFacing(avatar.getId(),avatar.getUUID(),avatar.getYRot(),avatar.getXRot(),avatar.getYHeadRot(),avatar.yBodyRot);}
    public static void transcenOrientation(com.example.lessiertranscen.entity.TranscenZombieAvatar avatar){TRANSCEN_WIRE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->avatar),transcenFacing(avatar));}
    public static void transcenOrientation(com.example.lessiertranscen.entity.TranscenZombieAvatar avatar,net.minecraft.server.level.ServerPlayer player){TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),transcenFacing(avatar));}
    public static void transcenBoss(com.example.lessiertranscen.entity.TranscenZombieAvatar avatar,net.minecraft.server.level.ServerBossEvent bar,net.minecraft.server.level.ServerPlayer player,boolean active){
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(()->player),new TranscenBossBinding(avatar.getUUID(),bar.getId(),com.example.lessiertranscen.nativecore.TranscenNative.read(avatar),active));
    }
    public static void transcenBossReset(){TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(),new TranscenBossReset());}
    public static void transcenClearRequest(){TRANSCEN_WIRE.sendToServer(new TranscenClear());}
}
