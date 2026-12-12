package net.minecraft.lessiertranscen;

/**
 * Sans' health channels. Only the values Sans actually uses are carried over from the fork; the
 * numeric values are copied verbatim from {@code nativecore_EngenderHealthLimits} of the 1.12.2 source.
 */
public final class nativecore_EngenderHealthLimits
{
   private nativecore_EngenderHealthLimits()
   {
   }

   /** Sans 命中时扣目标最大生命的 5% 真血，并把这 5% 累加进污染值。 */
   public static final float KARMA_HIT_FRACTION = 0.05F;

   /** Karma only starts draining 0.1s (2 ticks) after the last karma hit. */

   /** 污染每 tick 自然衰减 0.2%（乘 0.998）。 */
   public static final float KARMA_DECAY_PER_TICK = 0.998F;

   /** 命中本 mod 生物时额外 5 点数据槽伤害。 */
   public static final float EXTRA_FIVE = 5.0F;

   /** Karma only starts draining 0.1s (2 ticks) after the last karma hit. */
}
