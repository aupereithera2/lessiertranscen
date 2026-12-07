package net.minecraft.lessiertranscen.entity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
/** Server bow layers and a narrowly scoped marker for this mod's client lightning sounds. */
public final class TranscenAudio {
    public static final ThreadLocal<Integer> TRANSCEN_LIGHTNING=ThreadLocal.withInitial(()->0);
    private TranscenAudio(){}
    static final void transcenLightningEnter(){TRANSCEN_LIGHTNING.set(TRANSCEN_LIGHTNING.get()+1);}
    static final void transcenLightningExit(){int depth=TRANSCEN_LIGHTNING.get()-1;if(depth<=0)TRANSCEN_LIGHTNING.remove();else TRANSCEN_LIGHTNING.set(depth);}
    static final void transcenArrowTick(net.minecraft.world.entity.monster.Zombie avatar){
        if(!(avatar.level() instanceof ServerLevel world))return;
        var listeners=world.players().stream().filter(player->avatar.distanceToSqr(player)<=64D*64).toList();
        if(listeners.isEmpty())return;
        var sound=BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.ARROW_SHOOT);
        for(int layer=0;layer<3;layer++){
            // Delivery is restricted to 64m; the larger attenuation radius keeps its boundary audible.
            var packet=new ClientboundSoundPacket(sound,SoundSource.HOSTILE,avatar.getX(),avatar.getEyeY(),avatar.getZ(),8F,1.12F+avatar.getRandom().nextFloat()*.08F,avatar.getRandom().nextLong());
            for(var player:listeners)player.connection.send(packet);
        }
    }
}
