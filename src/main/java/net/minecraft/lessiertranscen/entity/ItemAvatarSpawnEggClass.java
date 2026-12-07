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
public final class ItemAvatarSpawnEggClass extends ForgeSpawnEggItem
{
    public ItemAvatarSpawnEggClass()
    {super(TranscenMod.AVATAR,14822266,9120738,new Properties());}
    public final net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,Player player,InteractionHand hand)
    {
        if(player.isShiftKeyDown()&&getPlayerPOVHitResult(level,player,net.minecraft.world.level.ClipContext.Fluid.ANY).getType()==net.minecraft.world.phys.HitResult.Type.MISS)
        {
            if(!level.isClientSide)
            {net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenManual(false,true);net.minecraft.lessiertranscen.network.NetworkPackets.transcenManualAllReturn(true);player.displayClientMessage(net.minecraft.network.chat.Component.literal("allReturn is on.").withStyle(net.minecraft.ChatFormatting.RED),false);}
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
        return super.use(level,player,hand);
    }
    public static final void transcenClear(Player player)
    {
        if(player.level().isClientSide)return;
        net.minecraft.server.MinecraftServer server=player.getServer();if(server==null)return;
        net.minecraft.commands.CommandSourceStack source=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source,"time set 1000");
        server.getCommands().performPrefixedCommand(source,"weather clear");
        net.minecraft.lessiertranscen.nativecore.EventDivinePossesionLauncherClass.transcenReset();
        net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenSet(false,false);
        TranscenAnnihilation.transcenQuiet();
        AvatarAbsoluteKillClass.transcenRetain();
        AvatarKillselfClass.transcenAdvance(server.overworld());
        for(net.minecraft.server.level.ServerLevel level:server.getAllLevels())
        {
            java.util.List<Entity> loaded=new java.util.ArrayList<Entity>(AvatarAbsoluteKillClass.transcenEntities(level));
            loaded.addAll(level.dragonParts.values());
            for(net.minecraft.server.level.ServerPlayer other:java.util.List.copyOf(server.getPlayerList().getPlayers()))if(other.level()==level&&!loaded.contains(other))loaded.add(other);
            for(java.util.Iterator<Entity> iterator=loaded.iterator();iterator.hasNext();)
            {Entity entity=iterator.next();if(entity==player||entity instanceof TranscenAvatarContract)iterator.remove();}
            java.util.Set<net.minecraft.world.entity.monster.Zombie> avatars=new java.util.LinkedHashSet<net.minecraft.world.entity.monster.Zombie>(AvatarEntityDefenseClass.transcenAll(level));
            for(Entity entity:level.getAllEntities())if(entity instanceof TranscenAvatarContract&&entity instanceof net.minecraft.world.entity.monster.Zombie)avatars.add((net.minecraft.world.entity.monster.Zombie)entity);
            for(net.minecraft.world.entity.monster.Zombie avatar:avatars)if(avatar instanceof TranscenAvatarContract)((TranscenAvatarContract)avatar).transcenDismiss();
            AvatarKillselfClass.transcenClear(level);
            AvatarKillselfClass.transcenClear(level,loaded,player);
        }
        net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenSet(false,false);net.minecraft.lessiertranscen.network.NetworkPackets.transcenAllState(false);
        AvatarBossRegestryClass.transcenClear();AvatarAbsoluteDamageClass.transcenClear();net.minecraft.lessiertranscen.network.NetworkPackets.transcenBossReset();
        if(!net.minecraft.lessiertranscen.nativecore.AllReturnClass.transcenActive)net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.restoreAll();
    }
    public final boolean onLeftClickEntity(ItemStack stack,Player player,Entity entity)
    {transcenClear(player);return true;}
    @SubscribeEvent public static final void transcenBlock(PlayerInteractEvent.LeftClickBlock event)
    {
        if(event.getItemStack().is(TranscenMod.SPAWN_EGG.get()))
        {transcenClear(event.getEntity());event.setCanceled(true);}
    }
    @SubscribeEvent public static final void transcenAttack(AttackEntityEvent event)
    {
        if(event.getEntity().getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))
        {transcenClear(event.getEntity());event.setCanceled(true);}
    }
}
