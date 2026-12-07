package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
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
    public final net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,Player player,InteractionHand hand){
        if(player.isShiftKeyDown()&&getPlayerPOVHitResult(level,player,net.minecraft.world.level.ClipContext.Fluid.ANY).getType()==net.minecraft.world.phys.HitResult.Type.MISS){
            if(!level.isClientSide){net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenManual(false,true);net.minecraft.lessiertranscen.network.TranscenPackets.transcenManualAllReturn(true);player.displayClientMessage(net.minecraft.network.chat.Component.literal("allReturn is on.").withStyle(net.minecraft.ChatFormatting.RED),false);}
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
        return super.use(level,player,hand);
    }
    public static final void transcenClear(Player player){
        if(player.level().isClientSide)return;
        var server=player.getServer();if(server==null)return;
        var source=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source,"time set 1000");
        server.getCommands().performPrefixedCommand(source,"weather clear");
        net.minecraft.lessiertranscen.nativecore.TranscenManifestClock.transcenReset();
        net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenSet(false,false);
        TranscenAnnihilation.transcenQuiet();
        TranscenClosure.transcenRetain();
        TranscenClearData.transcenAdvance(server.overworld());
        for(var level:server.getAllLevels()){
            var loaded=new java.util.ArrayList<>(TranscenClosure.transcenEntities(level));loaded.addAll(level.dragonParts.values());for(var other:java.util.List.copyOf(server.getPlayerList().getPlayers()))if(other.level()==level&&!loaded.contains(other))loaded.add(other);loaded.removeIf(entity->entity==player||entity instanceof TranscenAvatarContract);
            var avatars=new java.util.LinkedHashSet<>(TranscenPresence.transcenAll(level));
            for(var entity:level.getAllEntities())if(entity instanceof TranscenAvatarContract && entity instanceof net.minecraft.world.entity.monster.Zombie z)avatars.add(z);
            for(var avatar:avatars)if(avatar instanceof TranscenAvatarContract contract)contract.transcenDismiss();
            TranscenSkillCleanup.transcenClear(level);
            TranscenWorldPurge.transcenClear(level,loaded,player);
        }
        net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenSet(false,false);net.minecraft.lessiertranscen.network.TranscenPackets.transcenAllState(false);
        TranscenBossRegistry.transcenClear();TranscenZeroBars.transcenClear();net.minecraft.lessiertranscen.network.TranscenPackets.transcenBossReset();
        if(!net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenActive)net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreAll();
    }
    public final boolean onLeftClickEntity(ItemStack stack,Player player,Entity entity){transcenClear(player);return true;}
    @SubscribeEvent public static final void transcenBlock(PlayerInteractEvent.LeftClickBlock event){
        if(event.getItemStack().is(TranscenMod.SPAWN_EGG.get())){transcenClear(event.getEntity());event.setCanceled(true);}
    }
    @SubscribeEvent public static final void transcenAttack(AttackEntityEvent event){
        if(event.getEntity().getMainHandItem().is(TranscenMod.SPAWN_EGG.get())){transcenClear(event.getEntity());event.setCanceled(true);}
    }
}
