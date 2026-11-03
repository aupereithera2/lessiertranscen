package com.example.lessiertranscen.client;
import com.example.lessiertranscen.entity.*;
import com.example.lessiertranscen.nativecore.EngenderHooks;
import com.example.lessiertranscen.network.TranscenPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
public final class TranscenClientWire {
    public static void transcenZero(TranscenPackets.TranscenZero message){
        var world=Minecraft.getInstance().level;if(world==null)return;
        var entity=world.getEntity(message.id());var living=entity instanceof LivingEntity target&&entity.getUUID().equals(message.entity())?target:null;
        TranscenZeroBars.transcenAccept(world,message.id(),message.entity(),living,message.bars());
        if(living!=null)TranscenSeverance.transcenAccept(living,0);
    }
    public static void transcenBoss(TranscenPackets.TranscenBossBinding message){TranscenBossRegistry.transcenBind(Minecraft.getInstance().level,message.owner(),message.bar(),message.health(),message.active());}
    public static void transcenFacing(TranscenPackets.TranscenFacing message){var level=Minecraft.getInstance().level;if(level!=null&&level.getEntity(message.id()) instanceof TranscenZombieAvatar avatar&&avatar.getUUID().equals(message.owner()))avatar.transcenOrientation(message.yaw(),message.pitch(),message.head(),message.body());}
    public static void transcenAccept(TranscenPackets.TranscenMessage message){
        var world=Minecraft.getInstance().level;if(world==null)return;var entity=world.getEntity(message.id());if(entity==null||!entity.getUUID().equals(message.uuid()))return;
        switch(message.kind()){
            case 0->{if(entity instanceof LivingEntity living)TranscenSeverance.transcenAccept(living,message.value());}
            case 1->{TranscenExecution.transcenRemember(entity);TranscenExecution.transcenErase(entity);}
            case 2->{if(entity instanceof TranscenArrow arrow)arrow.transcenVanish(false);}
            case 3->{if(entity instanceof LivingEntity living)EngenderHooks.syncKarma(living,message.value(),message.extra());}
            case 4->{if(entity instanceof TranscenZombieAvatar avatar)avatar.transcenDismiss();}
        }
    }
}
