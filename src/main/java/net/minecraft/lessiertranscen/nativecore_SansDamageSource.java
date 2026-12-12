package net.minecraft.lessiertranscen;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/**
 * The {@code "sans"} damage source, hardcoded.
 *
 * <p>1.12.2 built it as
 * {@code new DamageSource("sans").setDamageBypassesArmor().setDamageIsAbsolute().setMagicDamage()},
 * where the string was the message id and the flags were mutable fields. 1.20.1 removed both: the
 * message id lives on a datapack-registered {@code DamageType} and the bypass flags live in tags.
 *
 * <p>This subclass keeps everything in code instead: it is constructed on top of a vanilla
 * {@code DamageType} holder (only used as an identity carrier) and overrides the three accessors the
 * original's flags used to control. The bypass mixins test {@code instanceof nativecore_SansDamageSource}.
 */
public final class nativecore_SansDamageSource extends DamageSource
{
   public nativecore_SansDamageSource(Holder<DamageType> type)
   {
      super(type);
   }

   public nativecore_SansDamageSource(Holder<DamageType> type,net.minecraft.world.entity.Entity direct,net.minecraft.world.entity.Entity owner)
   {super(type,direct,owner);}
   @Override
   public final String getMsgId()
   {
      return "sans";
   }

   /** 1.12.2's absolute source had no hunger cost. */
   @Override
   public final float getFoodExhaustion()
   {
      return 0.0F;
   }

   /** 1.12.2 had no difficulty scaling. */
   @Override
   public final boolean scalesWithDifficulty()
   {
      return false;
   }

   @Override
   public final Component getLocalizedDeathMessage(LivingEntity victim)
   {
      return Component.translatable("death.attack.sans", victim.getDisplayName());
   }
}
