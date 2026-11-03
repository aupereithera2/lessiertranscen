package com.example.lessiertranscen.entity;
import com.example.lessiertranscen.TranscenMod;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=TranscenMod.MODID)
public final class TranscenEgg extends ForgeSpawnEggItem {
    public TranscenEgg(){super(TranscenMod.AVATAR,14822266,9120738,new Properties());}
    public static void transcenClear(Player player){
        if(player.level().isClientSide)return;
        var server=player.getServer();if(server==null)return;
        var source=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source,"time set 1000");
        server.getCommands().performPrefixedCommand(source,"weather clear");
        TranscenClearData.transcenAdvance(server.overworld());
        for(var level:server.getAllLevels()){
            var avatars=new java.util.LinkedHashSet<>(TranscenPresence.transcenAll(level));
            for(var entity:level.getAllEntities())if(entity instanceof TranscenZombieAvatar avatar)avatars.add(avatar);
            for(var avatar:avatars)avatar.transcenDismiss();
            var lightning=new java.util.ArrayList<Entity>();for(var entity:level.getAllEntities())if(entity instanceof LessierTranscenLightning)lightning.add(entity);for(var entity:lightning)entity.discard();
        }
        com.example.lessiertranscen.nativecore.TranscenAllReturn.transcenSet(false,false);com.example.lessiertranscen.network.TranscenPackets.transcenAllState(false);
        TranscenBossRegistry.transcenClear();TranscenZeroBars.transcenClear();com.example.lessiertranscen.network.TranscenPackets.transcenBossReset();
    }
    public boolean onLeftClickEntity(ItemStack stack,Player player,Entity entity){transcenClear(player);return true;}
    @SubscribeEvent public static void transcenBlock(PlayerInteractEvent.LeftClickBlock event){
        if(event.getItemStack().is(TranscenMod.SPAWN_EGG.get())){transcenClear(event.getEntity());event.setCanceled(true);}
    }
    @SubscribeEvent public static void transcenAttack(AttackEntityEvent event){
        if(event.getEntity().getMainHandItem().is(TranscenMod.SPAWN_EGG.get())){transcenClear(event.getEntity());event.setCanceled(true);}
    }
}
