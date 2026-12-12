package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.nativecore.AvatarDefense1;
import net.minecraft.lessiertranscen.nativecore.HiddenClassLoder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.level.Level;

/**
 * Loads all 5 mod entity classes exclusively as JVM hidden classes and instantiates them
 * via trusted MethodHandles (no reflective Constructor.newInstance / setAccessible overhead).
 */
public final class TranscenHiddenEntities
{
    private static final MethodHandles.Lookup LOOKUP = AliceHotSpot.trustedLookup();
    private static final MethodType CTOR_TYPE = MethodType.methodType(void.class, EntityType.class, Level.class);

    private static volatile Class<?> avatarClass;
    private static volatile Class<?> fireballClass;
    private static volatile Class<?> arrowClass;
    private static volatile Class<?> killerPotionClass;
    private static volatile Class<?> lightningClass;

    private static volatile MethodHandle avatarCtor;
    private static volatile MethodHandle fireballCtor;
    private static volatile MethodHandle arrowCtor;
    private static volatile MethodHandle killerPotionCtor;
    private static volatile MethodHandle lightningCtor;

    private TranscenHiddenEntities()
    {}

    public static final synchronized void transcenWarmAll()
    {
        ensureAvatar();
        ensureFireball();
        ensureArrow();
        ensureKillerPotion();
        ensureLightning();
    }

    public static final AttributeSupplier.Builder avatarAttributes()
    {
        return Zombie.createAttributes()
                .add(Attributes.MAX_HEALTH, 300)
                .add(Attributes.ARMOR, 32767)
                .add(Attributes.ARMOR_TOUGHNESS, 32767)
                .add(Attributes.KNOCKBACK_RESISTANCE, 32767)
                .add(Attributes.ATTACK_DAMAGE, 0)
                .add(Attributes.FOLLOW_RANGE, 512)
                .add(Attributes.MOVEMENT_SPEED, 0.3);
    }

    public static final boolean isAnyOwnEntity(Object value)
    {
        return value instanceof TranscenAvatarContract
                || value instanceof EntityFireballContractClass
                || value instanceof EntityTranscenArrowContractClass
                || value instanceof EntityKillerPotionContract
                || value instanceof EntityTranscenLighningContract;
    }

    public static final boolean isOwnHiddenClass(Class<?> cls)
    {
        if (cls == null) return false;
        return cls == avatarClass
                || cls == fireballClass
                || cls == arrowClass
                || cls == killerPotionClass
                || cls == lightningClass;
    }

    private static final Class<?> ensureAvatar()
    {
        if (avatarClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (avatarClass == null)
                {
                    Class<?> cls = HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityAvatarClass");
                    try
                    {
                        LOOKUP.findStatic(cls, "transcenBindClass", MethodType.methodType(void.class, Class.class)).invoke(cls);
                        avatarCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        avatarClass = cls;
                    } catch (Throwable failure)
                    {
                        AvatarDefense1.transcenFatal("bind hidden avatar entity class", failure);
                        throw new IllegalStateException(failure);
                    }
                }
            }
        }
        return avatarClass;
    }

    private static final Class<?> ensureFireball()
    {
        if (fireballClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (fireballClass == null)
                {
                    Class<?> cls = HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityFireballClass");
                    try
                    {
                        fireballCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        fireballClass = cls;
                    } catch (Throwable failure)
                    {
                        throw new IllegalStateException("Cannot bind hidden fireball entity", failure);
                    }
                }
            }
        }
        return fireballClass;
    }

    private static final Class<?> ensureArrow()
    {
        if (arrowClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (arrowClass == null)
                {
                    Class<?> cls = HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "TranscenArrowHidden");
                    try
                    {
                        arrowCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        arrowClass = cls;
                    } catch (Throwable failure)
                    {
                        throw new IllegalStateException("Cannot bind hidden arrow entity", failure);
                    }
                }
            }
        }
        return arrowClass;
    }

    private static final Class<?> ensureKillerPotion()
    {
        if (killerPotionClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (killerPotionClass == null)
                {
                    Class<?> cls = HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityKillerPotionClass");
                    try
                    {
                        killerPotionCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        killerPotionClass = cls;
                    } catch (Throwable failure)
                    {
                        throw new IllegalStateException("Cannot bind hidden killer potion entity", failure);
                    }
                }
            }
        }
        return killerPotionClass;
    }

    private static final Class<?> ensureLightning()
    {
        if (lightningClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (lightningClass == null)
                {
                    Class<?> cls = HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityTranscenLighntningClass");
                    try
                    {
                        lightningCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        lightningClass = cls;
                    } catch (Throwable failure)
                    {
                        throw new IllegalStateException("Cannot bind hidden lightning entity", failure);
                    }
                }
            }
        }
        return lightningClass;
    }

    public static final Zombie createAvatar(EntityType<Zombie> type, Level level)
    {
        ensureAvatar();
        return instantiate(avatarCtor, type, level);
    }

    public static final LargeFireball createFireball(EntityType<LargeFireball> type, Level level)
    {
        ensureFireball();
        return instantiate(fireballCtor, type, level);
    }

    static final LargeFireball newFireball(Level level)
    {
        return createFireball(TranscenMod.FIREBALL.get(), level);
    }

    public static final AbstractArrow createArrow(EntityType<AbstractArrow> type, Level level)
    {
        ensureArrow();
        return instantiate(arrowCtor, type, level);
    }

    static final AbstractArrow newArrow(Level level)
    {
        return createArrow(TranscenMod.TRANSCEN_ARROW.get(), level);
    }

    public static final ThrownPotion createKillerPotion(EntityType<ThrownPotion> type, Level level)
    {
        ensureKillerPotion();
        return instantiate(killerPotionCtor, type, level);
    }

    static final ThrownPotion newKillerPotion(Level level)
    {
        return createKillerPotion(TranscenMod.KILLER_SPLASH.get(), level);
    }

    public static final LightningBolt createLightning(EntityType<LightningBolt> type, Level level)
    {
        ensureLightning();
        return instantiate(lightningCtor, type, level);
    }

    static final LightningBolt newLightning(Level level)
    {
        return createLightning(TranscenMod.LIGHTNING.get(), level);
    }

    @SuppressWarnings("unchecked")
    private static final <T extends Entity> T instantiate(MethodHandle ctor, EntityType<?> type, Level level)
    {
        try
        {
            return (T) ctor.invoke(type, level);
        } catch (Throwable failure)
        {
            throw new IllegalStateException("Failed to instantiate hidden entity", failure);
        }
    }
}
