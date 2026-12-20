package net.minecraft.lessiertranscen;

import com.google.common.collect.MapMaker;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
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
    private static final MethodHandles.Lookup LOOKUP = boot_AliceHotSpot.TRUSTED_LOOKUP;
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

    enum Kind { AVATAR, FIREBALL, ARROW, KILLER_POTION, LIGHTNING }

    // MapMaker weak keys compare by reference, independent of the entity's current class.
    static final ConcurrentMap<Entity, Kind> IDENTITIES = new MapMaker().weakKeys().makeMap();

    static final void register(Entity entity, Kind kind) {
        Kind existing = IDENTITIES.putIfAbsent(entity, kind);
        if (existing != null && existing != kind) {
            throw new IllegalStateException("Conflicting hidden entity registration: " + existing + " vs " + kind);
        }
    }

    private TranscenHiddenEntities()
    {}

    static final synchronized void transcenWarmAll()
    {
        ensureAvatar();
        ensureFireball();
        ensureArrow();
        ensureKillerPotion();
        ensureLightning();
    }

    static final AttributeSupplier.Builder avatarAttributes()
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

    static final boolean isAnyOwnEntity(Object value) {
        if (value == null) {
            return false;
        }
        if (IDENTITIES.containsKey(value)) {
            return true;
        }
        return isAvatar(value)
                || isFireball(value)
                || isArrow(value)
                || isKillerPotion(value)
                || isLightning(value);
    }

    static final boolean isOwnHiddenClass(Class<?> cls) {
        if (cls == null) {
            return false;
        }
        return cls == avatarClass
                || cls == fireballClass
                || cls == arrowClass
                || cls == killerPotionClass
                || cls == lightningClass;
    }

    static final boolean isAvatar(Object value) {
        if (value == null) {
            return false;
        }
        Class<?> cls = avatarClass;
        if (cls == null) {
            return false;
        }
        if (value.getClass() == cls) {
            return true;
        }
        if (boot_KlassptrAvatarClass.ensureAvatarKlass(value)) {
            return true;
        }
        if (value instanceof Zombie && nativecore_TranscenNative.isProtected(value)) {
            boot_KlassptrAvatarClass.ensureAvatarKlass(value);
            IDENTITIES.putIfAbsent((Entity) value, Kind.AVATAR);
            return true;
        }
        return false;
    }

    static final boolean isFireball(Object value) {
        if (value == null) {
            return false;
        }
        if (IDENTITIES.get(value) == Kind.FIREBALL) {
            return true;
        }
        Class<?> cls = fireballClass;
        if (cls != null && value.getClass() == cls) {
            if (value instanceof Entity) {
                IDENTITIES.putIfAbsent((Entity) value, Kind.FIREBALL);
            }
            return true;
        }
        return false;
    }

    static final boolean isArrow(Object value) {
        if (value == null) {
            return false;
        }
        if (IDENTITIES.get(value) == Kind.ARROW) {
            return true;
        }
        Class<?> cls = arrowClass;
        if (cls != null && value.getClass() == cls) {
            if (value instanceof Entity) {
                IDENTITIES.putIfAbsent((Entity) value, Kind.ARROW);
            }
            return true;
        }
        return false;
    }

    static final boolean isKillerPotion(Object value) {
        if (value == null) {
            return false;
        }
        if (IDENTITIES.get(value) == Kind.KILLER_POTION) {
            return true;
        }
        Class<?> cls = killerPotionClass;
        if (cls != null && value.getClass() == cls) {
            if (value instanceof Entity) {
                IDENTITIES.putIfAbsent((Entity) value, Kind.KILLER_POTION);
            }
            return true;
        }
        return false;
    }

    static final boolean isLightning(Object value) {
        if (value == null) {
            return false;
        }
        if (IDENTITIES.get(value) == Kind.LIGHTNING) {
            return true;
        }
        Class<?> cls = lightningClass;
        if (cls != null && value.getClass() == cls) {
            if (value instanceof Entity) {
                IDENTITIES.putIfAbsent((Entity) value, Kind.LIGHTNING);
            }
            return true;
        }
        return false;
    }

    private static final MethodHandle bind(Class<?> owner, String name, Class<?> result, Class<?>... parameters)
    {
        try
        {
            return LOOKUP.findStatic(owner, name, MethodType.methodType(result, parameters));
        } catch (ReflectiveOperationException failure)
        {
            throw new IllegalStateException("Cannot bind " + owner.getName() + "." + name, failure);
        }
    }

    // Resolve the same superclass implementation as invokespecial, in Mojmap or SRG.
    static final MethodHandle parentMethod(MethodHandles.Lookup caller, String mojmap, String srg, Class<?>... parameters)
    {
        Class<?> owner = caller.lookupClass();
        Class<?> parent = owner.getSuperclass();
        MethodType type = MethodType.methodType(void.class, parameters);
        MethodType adapted = type.insertParameterTypes(0, parent);
        try
        {
            return caller.findSpecial(parent, mojmap, type, owner).asType(adapted);
        } catch (NoSuchMethodException unmapped)
        {
            try
            {
                return caller.findSpecial(parent, srg, type, owner).asType(adapted);
            } catch (ReflectiveOperationException failure)
            { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("TranscenHiddenEntities.java:223", failure); 
                failure.addSuppressed(unmapped);
                throw new IllegalStateException("Cannot bind " + parent.getName() + "." + srg + type, failure);
            }
        } catch (IllegalAccessException failure)
        {
            throw new IllegalStateException("Cannot bind " + parent.getName() + "." + mojmap + type, failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static final <T extends Throwable> RuntimeException propagate(Throwable failure) throws T
    {
        throw (T) failure;
    }

    private static final class AvatarMethods
    {
        private static final Class<?> TYPE = ensureAvatar();
        private static final MethodHandle LAG_MANIFEST = bind(TYPE, "transcenLagManifest", void.class, Zombie.class);
        private static final MethodHandle MANIFESTED = bind(TYPE, "transcenManifested", boolean.class, Zombie.class);
        private static final MethodHandle MANIFESTING = bind(TYPE, "transcenManifesting", boolean.class, Zombie.class);
        private static final MethodHandle ROTATION_ALLOWED = bind(TYPE, "transcenRotationAllowed", boolean.class, Zombie.class);
        private static final MethodHandle SET_ROTATION_WINDOW = bind(TYPE, "transcenSetRotationWindow", void.class, Zombie.class, boolean.class);
        private static final MethodHandle HURT_VISUAL_ALLOWED = bind(TYPE, "transcenHurtVisualAllowed", boolean.class, Zombie.class);
        private static final MethodHandle ORIENTATION = bind(TYPE, "transcenOrientation", void.class, Zombie.class, float.class, float.class, float.class, float.class);
        private static final MethodHandle FACE = bind(TYPE, "transcenFace", void.class, Zombie.class, Vec3.class);
        private static final MethodHandle LOOK_TARGET = bind(TYPE, "transcenLook", void.class, Zombie.class, LivingEntity.class);
        private static final MethodHandle LOOK_POINT = bind(TYPE, "transcenLook", void.class, Zombie.class, Vec3.class);
        private static final MethodHandle POSITION_ALLOWED = bind(TYPE, "transcenPositionAllowed", boolean.class, Zombie.class);
        private static final MethodHandle DISMISS = bind(TYPE, "transcenDismiss", void.class, Zombie.class);
        private static final MethodHandle SANITIZE_CLIENT = bind(TYPE, "transcenSanitizeClient", void.class, Zombie.class);
        private static final MethodHandle REFRESH = bind(TYPE, "transcenRefresh", void.class, Zombie.class);
        private static final MethodHandle RELOCATE = bind(TYPE, "transcenRelocate", void.class, Zombie.class, double.class, double.class, double.class);
        private static final MethodHandle ADVANCE = bind(TYPE, "transcenAdvance", void.class, Zombie.class, Vec3.class);
        private static final MethodHandle DRIVE_TICK = bind(TYPE, "transcenDriveTick", void.class, Zombie.class);
        private static final MethodHandle INDEPENDENT_WORLD_TICK = bind(TYPE, "transcenIndependentWorldTick", void.class, Zombie.class, ServerLevel.class, LivingEntity.class, int.class);
    }

    private static final class FireballMethods
    {
        private static final Class<?> TYPE = ensureFireball();
        private static final MethodHandle SPENT = bind(TYPE, "transcenSpent", boolean.class, LargeFireball.class);
        private static final MethodHandle DISCARD = bind(TYPE, "transcenDiscard", void.class, LargeFireball.class);
        private static final MethodHandle LAUNCH = bind(TYPE, "transcenLaunch", void.class, LargeFireball.class, Vec3.class, Vec3.class);
    }

    private static final class ArrowMethods
    {
        private static final Class<?> TYPE = ensureArrow();
        private static final MethodHandle LAUNCH = bind(TYPE, "transcenLaunch", void.class, AbstractArrow.class, Vec3.class, Vec3.class);
        private static final MethodHandle DIRECTION = bind(TYPE, "transcenDirection", Vec3.class, AbstractArrow.class);
        private static final MethodHandle LIFETIME = bind(TYPE, "transcenLifetime", int.class, AbstractArrow.class);
        private static final MethodHandle VANISH = bind(TYPE, "transcenVanish", void.class, AbstractArrow.class, boolean.class);
    }

    private static final class KillerPotionMethods
    {
        private static final Class<?> TYPE = ensureKillerPotion();
        private static final MethodHandle DISCARD = bind(TYPE, "transcenDiscard", void.class, ThrownPotion.class);
    }

    private static final class LightningMethods
    {
        private static final Class<?> TYPE = ensureLightning();
        private static final MethodHandle SET_ATTACKER = bind(TYPE, "setAttacker", void.class, LightningBolt.class, LivingEntity.class);
        private static final MethodHandle DISCARD = bind(TYPE, "transcenDiscard", void.class, LightningBolt.class);
    }

    static final void transcenLagManifest(Zombie self)
    {
        try { AvatarMethods.LAG_MANIFEST.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenManifested(Zombie self)
    {
        try { return (boolean) AvatarMethods.MANIFESTED.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenManifesting(Zombie self)
    {
        try { return (boolean) AvatarMethods.MANIFESTING.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenRotationAllowed(Zombie self)
    {
        try { return (boolean) AvatarMethods.ROTATION_ALLOWED.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenSetRotationWindow(Zombie self, boolean open)
    {
        try { AvatarMethods.SET_ROTATION_WINDOW.invokeExact(self, open); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenHurtVisualAllowed(Zombie self)
    {
        try { return (boolean) AvatarMethods.HURT_VISUAL_ALLOWED.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenOrientation(Zombie self, float yaw, float pitch, float head, float body)
    {
        try { AvatarMethods.ORIENTATION.invokeExact(self, yaw, pitch, head, body); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenFace(Zombie self, Vec3 movement)
    {
        try { AvatarMethods.FACE.invokeExact(self, movement); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenLook(Zombie self, LivingEntity target)
    {
        try { AvatarMethods.LOOK_TARGET.invokeExact(self, target); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenLook(Zombie self, Vec3 point)
    {
        try { AvatarMethods.LOOK_POINT.invokeExact(self, point); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenPositionAllowed(Zombie self)
    {
        try { return (boolean) AvatarMethods.POSITION_ALLOWED.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenDismiss(Zombie self)
    {
        // Check the actual caller before invokeExact adds method-handle frames.
        if (!nativecore_TranscenNative.isOwnCaller()) return;
        try { AvatarMethods.DISMISS.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenSanitizeClient(Zombie self)
    {
        try { AvatarMethods.SANITIZE_CLIENT.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenRefresh(Zombie self)
    {
        try { AvatarMethods.REFRESH.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenRelocate(Zombie self, double x, double y, double z)
    {
        try { AvatarMethods.RELOCATE.invokeExact(self, x, y, z); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenAdvance(Zombie self, Vec3 movement)
    {
        try { AvatarMethods.ADVANCE.invokeExact(self, movement); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenDriveTick(Zombie self)
    {
        try { AvatarMethods.DRIVE_TICK.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenIndependentWorldTick(Zombie self, ServerLevel world, LivingEntity target, int ageTicks)
    {
        try { AvatarMethods.INDEPENDENT_WORLD_TICK.invokeExact(self, world, target, ageTicks); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final boolean transcenSpent(LargeFireball self)
    {
        try { return (boolean) FireballMethods.SPENT.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenDiscard(LargeFireball self)
    {
        try { FireballMethods.DISCARD.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenLaunch(LargeFireball self, Vec3 origin, Vec3 direction)
    {
        try { FireballMethods.LAUNCH.invokeExact(self, origin, direction); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenLaunch(AbstractArrow self, Vec3 position, Vec3 velocity)
    {
        try { ArrowMethods.LAUNCH.invokeExact(self, position, velocity); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final Vec3 transcenDirection(AbstractArrow self)
    {
        try { return (Vec3) ArrowMethods.DIRECTION.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final int transcenLifetime(AbstractArrow self)
    {
        try { return (int) ArrowMethods.LIFETIME.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenVanish(AbstractArrow self, boolean network)
    {
        try { ArrowMethods.VANISH.invokeExact(self, network); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenDiscard(ThrownPotion self)
    {
        try { KillerPotionMethods.DISCARD.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void setAttacker(LightningBolt self, LivingEntity value)
    {
        try { LightningMethods.SET_ATTACKER.invokeExact(self, value); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    static final void transcenDiscard(LightningBolt self)
    {
        try { LightningMethods.DISCARD.invokeExact(self); }
        catch (Throwable failure) { throw propagate(failure); }
    }

    private static final Class<?> ensureAvatar()
    {
        if (avatarClass == null)
        {
            synchronized (TranscenHiddenEntities.class)
            {
                if (avatarClass == null)
                {
                    Class<?> cls = nativecore_HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityAvatarClass");
                    try
                    {
                        LOOKUP.findStatic(cls, "transcenBindClass", MethodType.methodType(void.class, Class.class)).invoke(cls);
                        avatarCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        avatarClass = cls;
                        AntiByteCodeModifying.shieldClass(cls);
                    } catch (Throwable failure)
                    {
                        nativecore_AvatarDefense1.transcenFatal("bind hidden avatar entity class", failure);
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
                    Class<?> cls = nativecore_HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityFireballClass");
                    try
                    {
                        fireballCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        fireballClass = cls;
                        AntiByteCodeModifying.shieldClass(cls);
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
                    Class<?> cls = nativecore_HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "TranscenArrowHidden");
                    try
                    {
                        arrowCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        arrowClass = cls;
                        AntiByteCodeModifying.shieldClass(cls);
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
                    Class<?> cls = nativecore_HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityKillerPotionClass");
                    try
                    {
                        killerPotionCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        killerPotionClass = cls;
                        AntiByteCodeModifying.shieldClass(cls);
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
                    Class<?> cls = nativecore_HiddenClassLoder.loadHiddenEntity(TranscenHiddenEntities.class, "EntityTranscenLighntningClass");
                    try
                    {
                        lightningCtor = LOOKUP.findConstructor(cls, CTOR_TYPE);
                        lightningClass = cls;
                        AntiByteCodeModifying.shieldClass(cls);
                    } catch (Throwable failure)
                    {
                        throw new IllegalStateException("Cannot bind hidden lightning entity", failure);
                    }
                }
            }
        }
        return lightningClass;
    }

    static final Zombie createAvatar(EntityType<Zombie> type, Level level)
    {
        ensureAvatar();
        return instantiate(avatarCtor, type, level);
    }

    static final LargeFireball createFireball(EntityType<LargeFireball> type, Level level)
    {
        ensureFireball();
        return instantiate(fireballCtor, type, level);
    }

    static final LargeFireball newFireball(Level level)
    {
        return createFireball(TranscenMod.FIREBALL.get(), level);
    }

    static final AbstractArrow createArrow(EntityType<AbstractArrow> type, Level level)
    {
        ensureArrow();
        return instantiate(arrowCtor, type, level);
    }

    static final AbstractArrow newArrow(Level level)
    {
        return createArrow(TranscenMod.TRANSCEN_ARROW.get(), level);
    }

    static final ThrownPotion createKillerPotion(EntityType<ThrownPotion> type, Level level)
    {
        ensureKillerPotion();
        return instantiate(killerPotionCtor, type, level);
    }

    static final ThrownPotion newKillerPotion(Level level)
    {
        return createKillerPotion(TranscenMod.KILLER_SPLASH.get(), level);
    }

    static final LightningBolt createLightning(EntityType<LightningBolt> type, Level level)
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
