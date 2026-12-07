package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.TranscenMod;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
public final class ItemKillerPotionClass extends SplashPotionItem
{
    public ItemKillerPotionClass()
    {super(new Item.Properties().stacksTo(16));}
    public final Component getName(ItemStack stack)
    {return Component.translatable("item.lessiertranscen.killer_potion").withStyle(net.minecraft.ChatFormatting.RED,net.minecraft.ChatFormatting.BOLD);}
    public final ItemStack getDefaultInstance()
    {return PotionUtils.setPotion(new ItemStack(this),TranscenMod.KILLER_FORMULA.get());}
    public final void appendHoverText(ItemStack stack,Level level,List<Component> lines,TooltipFlag flag)
    {lines.add(Component.literal("Killer 127").withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));}
    public final InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand)
    {
        ItemStack stack=player.getItemInHand(hand);
        if(level instanceof net.minecraft.server.level.ServerLevel)
        {net.minecraft.server.level.ServerLevel server=(net.minecraft.server.level.ServerLevel)level;net.minecraft.world.entity.projectile.ThrownPotion potion=TranscenHiddenEntities.newKillerPotion(server);potion.setOwner(player);potion.setItem(stack.copyWithCount(1));potion.setPos(player.getX(),player.getEyeY()-.1,player.getZ());potion.shootFromRotation(player,player.getXRot(),player.getYRot(),-20,1F,1);AvatarRessurectClass.transcenAddEntityDirect(server,potion);}
        level.playSound(null,player.getX(),player.getY(),player.getZ(),net.minecraft.sounds.SoundEvents.SPLASH_POTION_THROW,net.minecraft.sounds.SoundSource.PLAYERS,.5F,1F);
        if(!player.getAbilities().instabuild)stack.shrink(1);return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
