package net.minecraftforge.lessiertranscen;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

public final class ItemAvatarSpawnEggClass extends ForgeSpawnEggItem
{
    public ItemAvatarSpawnEggClass()
    {super(TranscenMod.AVATAR,14822266,9120738,new Properties());}
    public final net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,Player player,InteractionHand hand)
    {
        if(player.isShiftKeyDown()&&getPlayerPOVHitResult(level,player,net.minecraft.world.level.ClipContext.Fluid.ANY).getType()==net.minecraft.world.phys.HitResult.Type.MISS)
        {
            if(!level.isClientSide)
            {net.minecraftforge.lessiertranscen.AllReturnClass.transcenManual(false,true);net.minecraftforge.lessiertranscen.NetworkPackets.transcenManualAllReturn(true);player.displayClientMessage(net.minecraft.network.chat.Component.literal("allReturn is on.").withStyle(net.minecraft.ChatFormatting.RED),false);}
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
        return super.use(level,player,hand);
    }
    static final void transcenClear(Player player)
    {
        if(player.level().isClientSide)return;
        net.minecraft.server.MinecraftServer server=player.getServer();if(server==null)return;
        net.minecraft.commands.CommandSourceStack source=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source,"time set 1000");
        server.getCommands().performPrefixedCommand(source,"weather clear");
        net.minecraftforge.lessiertranscen.EventDivinePossesionLauncherClass.transcenReset();
        TranscenAnnihilation.transcenQuiet=true;
        AvatarAbsoluteKillClass.transcenRetain();
        AvatarKillselfClass.transcenAdvance(server.overworld());
        java.util.UUID holderId=player.getUUID();
        for(net.minecraft.server.level.ServerLevel level:server.getAllLevels())
        {
            java.util.Set<net.minecraft.world.entity.monster.Zombie> avatars=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<net.minecraft.world.entity.monster.Zombie,Boolean>());
            avatars.addAll(AvatarEntityDefenseClass.transcenAll(level));
            for(TranscenAuthority.AvatarState state:TranscenAuthority.allServerStates())
            {
                if(state!=null&&state.shell!=null&&state.shell.level()==level)avatars.add(state.shell);
            }
            java.util.Set<Entity> loadedSet=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Entity,Boolean>());
            loadedSet.addAll(AvatarAbsoluteKillClass.transcenEntities(level));
            loadedSet.addAll(AvatarLevelDefenseClass.queryAllEntities(level));
            loadedSet.addAll(level.dragonParts.values());
            for(Entity entity:level.getAllEntities())loadedSet.add(entity);
            for(net.minecraft.server.level.ServerPlayer other:java.util.List.copyOf(server.getPlayerList().getPlayers()))if(other.level()==level)loadedSet.add(other);
            java.util.List<Entity> loaded=new java.util.ArrayList<Entity>(loadedSet.size());
            for(Entity entity:loadedSet)
            {
                if(entity==null)continue;
                if(TranscenHiddenEntities.isAvatar(entity))
                {
                    if(entity instanceof net.minecraft.world.entity.monster.Zombie)avatars.add((net.minecraft.world.entity.monster.Zombie)entity);
                    continue;
                }
                if(entity==player||(holderId!=null&&holderId.equals(entity.getUUID()))||AvatarAbsoluteDamageClass.transcenIgnored(entity))continue;
                loaded.add(entity);
            }
            for(net.minecraft.world.entity.monster.Zombie avatar:avatars)
            {
                if(TranscenHiddenEntities.isAvatar(avatar))TranscenHiddenEntities.transcenDismiss((Zombie) avatar);
            }
            TranscenAuthority.clearWorld(level);
            AvatarRessurectClass.transcenClear(level);
            net.minecraftforge.lessiertranscen.TranscenNative.releaseWorld(level);
            AvatarKillselfClass.transcenClear(level);
            AvatarKillselfClass.transcenClear(level,loaded,player);
        }
        net.minecraftforge.lessiertranscen.NetworkPackets.transcenAllState(false);
        AvatarBossRegestryClass.transcenClear();AvatarAbsoluteDamageClass.transcenClear();net.minecraftforge.lessiertranscen.NetworkPackets.transcenBossReset();
        if(!net.minecraftforge.lessiertranscen.AllReturnClass.transcenActive)
        {
            // Defer restoreAll briefly so the client Render thread finishes TranscenRemove +
            // TranscenBossReset client sweep before foreign entity/renderer methods are restored.
            final net.minecraft.server.MinecraftServer restoreServer = server;
            restoreServer.tell(new net.minecraft.server.TickTask(restoreServer.getTickCount() + 2, new Runnable()
            {
                @Override public final void run()
                {
                    if(!net.minecraftforge.lessiertranscen.AllReturnClass.transcenActive)
                    {
                        net.minecraftforge.lessiertranscen.ConstMethodPatcher.restoreAll();
                    }
                }
            }));
        }
    }
    public final boolean onLeftClickEntity(ItemStack stack,Player player,Entity entity)
    {transcenClear(player);return true;}
}
