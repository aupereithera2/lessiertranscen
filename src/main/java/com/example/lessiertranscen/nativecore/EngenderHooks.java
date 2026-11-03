package com.example.lessiertranscen.nativecore;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.example.lessiertranscen.TranscenMod;
import com.example.lessiertranscen.entity.RawHealth;
import com.example.lessiertranscen.entity.TranscenExecution;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

/**
 * Sans' karma bookkeeping.
 *
 * <p>The 1.12.2 fork stored the "purple pollution" in the vanilla absorption amount. That hijacks a
 * real vanilla mechanic (absorption potions, golden hearts), so this port instead keeps karma in a
 * dedicated, client-synced {@code KARMA} attribute and leaves absorption completely alone. The
 * attribute is registered for every living entity type (see {@code EngenderSans#onModifyAttributes}),
 * defaults to 0, and is only ever written by Sans' attacks.
 */
public final class EngenderHooks {
   private EngenderHooks() {
   }

   /** Game tick of the last karma hit, so pollution only starts draining 0.1s after the last one. */
   private static final Map<UUID, Long> LAST_KARMA_TICK = new ConcurrentHashMap<>();
   /**
    * Highest value ever reported by {@code getHealth()} for the entity, compared with its
    * {@code getMaxHealth()} and the larger of the two used. Bosses such as the immortal golem keep a
    * custom pool far above their attribute maximum (100), so scaling by getMaxHealth() alone made every
    * karma hit worth a single point. Updated on every karma application.
    */
   private static final Map<UUID, Float> KARMA_REFERENCE = new ConcurrentHashMap<>();

   // ==== purple pollution (= KARMA attribute) ====

   /** Larger of the historical maximum getHealth() and getMaxHealth(). */
   private static float referenceOf(LivingEntity entity) {
      Float historical = KARMA_REFERENCE.get(entity.getUUID());
      return historical == null ? entity.getMaxHealth()
            : Math.max(historical.floatValue(), entity.getMaxHealth());
   }

   /** Records the highest health seen so far; called whenever karma is applied. */
   private static void bumpReference(LivingEntity entity) {
      float raw=RawHealth.get(entity),reported=entity.getHealth();
      float observed = Math.max(entity.getMaxHealth(),raw>0?Math.min(raw,reported):reported);
      KARMA_REFERENCE.merge(entity.getUUID(), Float.valueOf(observed),
            (a, b) -> Float.valueOf(Math.max(a.floatValue(), b.floatValue())));
   }

   public static void syncKarma(LivingEntity entity,float amount,float reference){setKarmaPollution(entity,amount);KARMA_REFERENCE.put(entity.getUUID(),reference);}
   public static float referenceValue(LivingEntity entity){return referenceOf(entity);}
   public static float getKarmaPollution(LivingEntity entity) {
      try {
         AttributeInstance instance = entity.getAttribute(TranscenMod.KARMA);
         return instance == null ? 0.0F : (float) instance.getBaseValue();
      } catch (RuntimeException stillConstructing) {
         // Entity construction reads getHealth before the AttributeMap has an owner; karma is 0 then.
         return 0.0F;
      }
   }

   private static final java.util.Set<Class<?>> KARMA_MISSING = java.util.concurrent.ConcurrentHashMap.newKeySet();

   /** A mob type registered after our attribute pass would otherwise crash the impact handler. */
   private static void warnMissingKarma(LivingEntity entity) {
      if (KARMA_MISSING.add(entity.getClass())) {
         System.err.println("[engendersans] no KARMA attribute on " + entity.getClass().getName());
      }
   }

   public static void setKarmaPollution(LivingEntity entity, float value) {
      try {
         AttributeInstance instance = entity.getAttribute(TranscenMod.KARMA);
         if (instance != null) {
            instance.setBaseValue(Math.max(0.0F, value));
         }
      } catch (RuntimeException ignored) {
         // not attached yet
      }
   }


   /** Sans hits a mob/player: lose 1% max health as real damage and accrue the same as karma. */
   public static void applyKarmaHit(LivingEntity entity) {applyKarmaHit(entity,Math.max(Math.max(entity.getMaxHealth(),custom_getHealthOf(entity))/99F,1F));}

   public static void applyKarmaHit(LivingEntity entity,float suppliedAmount) {
      if (entity == null) {
         return;
      }
      if(getKarmaPollution(entity)<=0&&RawHealth.get(entity)<=0&&!isForcedDead(entity)){
         float reported=custom_getHealthOf(entity);if(reported>0&&entity.isAlive())RawHealth.set(entity,reported);
      }
      bumpReference(entity);
      verifyClassIdentity(entity);
      // Sans' own summons (blasters, bones) must never enter the karma ledger: they start at 0 health and
      // were being flagged as spent, so they died before firing and the actual target took no damage.
      if (entity instanceof com.example.lessiertranscen.entity.TranscenZombieAvatar) {
         return;
      }
      float karmaBefore = getKarmaPollution(entity);
      float amount = suppliedAmount;
      setKarmaPollution(entity, karmaBefore + amount);
      diag("KARMA", entity.getClass().getName() + " uuid=" + entity.getUUID()
            + " karma=" + karmaBefore + "->" + getKarmaPollution(entity)
            + " amount=" + amount + " ref=" + referenceOf(entity)
            + " hp=" + entity.getHealth() + " raw=" + RawHealth.get(entity)
            + " hidden=" + entity.getClass().isHidden() + " removed=" + entity.isRemoved());
      LAST_KARMA_TICK.put(entity.getUUID(), entity.level().getGameTime());
      // Write the raw health slot, not setHealth(getHealth() - amount): getHealth() is already
      // clamped to maxHealth - karma by the LivingEntity#getHealth mixin, so reading it here would
      // deduct the karma cap a second time and double the 1% loss.
      RawHealth.set(entity, RawHealth.get(entity) - amount);
      if (entity instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
         AttributeInstance instance = entity.getAttribute(TranscenMod.KARMA);
         if (instance != null) {
            serverPlayer.connection.send(
                  new net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket(
                        entity.getId(), java.util.List.of(instance)));
         }
      }
   }

   /** Every tick, karma bleeds off 0.2% of its current value. */
   public static void decayKarmaPollution(LivingEntity entity) {
      // Permanent pollution: explicitly no time-based decay.
   }

   /** Real-health budget after karma takes a share of max health. */
   /**
    * How long karma waits after the last hit before it starts draining, scaled by how much of max
    * health it occupies: under 20% it barely lingers, at 80% or more it holds for 20s.
    */
   private static long karmaIdleTicks(LivingEntity entity, float pollution) {
      float ratio = entity.getMaxHealth() <= 0.0F ? 0.0F : pollution / entity.getMaxHealth();
      if (ratio < 0.2F) {
         return 6L;    // 0.3s
      }
      if (ratio < 0.4F) {
         return 20L;   // 1s
      }
      if (ratio < 0.6F) {
         return 60L;   // 3s
      }
      if (ratio < 0.8F) {
         return 200L;  // 10s
      }
      return 400L;     // 20s
   }

   public static float karmaCappedHealth(LivingEntity entity, float health) {
      if (entity == null) {
         return health;
      }
      float budget = Math.max(entity.getMaxHealth(), referenceOf(entity));
      float cap = budget - getKarmaPollution(entity);
      // No floor: once karma overshoots the pool the value goes negative on purpose, so every death
      // check (isDeadOrDying, getHealth() <= 0) fires immediately.
      return Math.min(health, cap);
   }

   /** Called from the {@code LivingEntity#getHealth} mixin and the agent-rewritten overrides. */
   public static float clampHealth(LivingEntity entity, float health) {
      if(entity instanceof com.example.lessiertranscen.entity.TranscenZombieAvatar)return TranscenNative.read(entity);
      if(getKarmaPollution(entity)<=0&&!isForcedDead(entity)&&!com.example.lessiertranscen.entity.TranscenSeverance.transcenMarked(entity))return health;
      try {
         // Anti-cheat fallback defeat: several mods answer "you are not in my registry" with a negative
         // health value so the entity instantly dies. Vanilla health never goes below zero, so any
         // negative reading that we did not create ourselves is treated as full instead.
         if (health < 0.0F && !isForcedDead(entity)) {
            return Math.max(entity.getMaxHealth(), referenceOf(entity));
         }
         return com.example.lessiertranscen.entity.TranscenSeverance.transcenClampedHealth(entity,karmaCappedHealth(entity, health));
      } catch (RuntimeException stillConstructing) {
         return health;
      }
   }



   // ==== hero Sans: targets that read zero health but refuse to die ====

   private static final Map<UUID, Long> FORCED_DEAD = new ConcurrentHashMap<>();
   /** 3s of grace, then the entity is unregistered by hand. */
   private static final long FORCED_DEAD_GRACE_TICKS = 60L;

   /**
    * Marks the entity dead from Sans' side; every vanilla death check starts reporting it.
    *
    * <p>{@code putIfAbsent}, not {@code put}: the attacks keep hitting an entity that already reads
    * dead, so a plain put would push the deadline forward on every hit and the grace period would
    * never expire.
    */
   /** Every step of the forced-death chain goes to engendersans-forced.log. */
   private static void forcedLog(String message) {
      try {
         java.nio.file.Files.writeString(
               new java.io.File(System.getProperty("user.dir", "."), "engendersans-forced.log").toPath(),
               message + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8,
               java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      } catch (Throwable ignored) {
         // diagnostics must never break the game
      }
   }

   private static String snapshot(LivingEntity entity) {
      return "health=" + entity.getHealth()
            + " maxHealth=" + entity.getMaxHealth()
            + " rawSlot=" + RawHealth.get(entity)
            + " isDeadOrDying=" + entity.isDeadOrDying()
            + " isAlive=" + entity.isAlive()
            + " isRemoved=" + entity.isRemoved()
            + " karma=" + getKarmaPollution(entity)
            + " reference=" + referenceOf(entity);
   }

   public static void forceDeath(LivingEntity entity) {
      if (entity == null || entity.level() == null) {
         return;
      }
      if (entity instanceof com.example.lessiertranscen.entity.TranscenZombieAvatar) {
         return;   // our own summons are not targets
      }
      Long registered = FORCED_DEAD.putIfAbsent(entity.getUUID(),
            Long.valueOf(entity.level().getGameTime() + FORCED_DEAD_GRACE_TICKS));
      if (registered == null) {
         forcedLog("REGISTER " + entity.getClass().getSimpleName() + " " + snapshot(entity)
               + " grace=" + FORCED_DEAD_GRACE_TICKS + " tick=" + entity.level().getGameTime());
      }
   }

   // ==== hooks used by the java agent (override declarations) ====

   private static final ThreadLocal<Object> CURRENT_ENTITY = new ThreadLocal<>();

   public static void enterRewritten(Object self) {
      CURRENT_ENTITY.set(self);
   }

   public static float clampCurrent(float reported) {
      Object self = CURRENT_ENTITY.get();
      return self instanceof LivingEntity living ? clampHealth(living, reported) : com.example.lessiertranscen.entity.TranscenZeroBars.transcenHud(self,reported);
   }

   public static boolean deadCurrent(boolean reported) {
      Object self = CURRENT_ENTITY.get();
      return reported || (self instanceof LivingEntity living && isForcedDead(living));
   }

   // ==== hidden class defence ====

   private static final java.util.Map<java.util.UUID, Class<?>> ORIGINAL_CLASS =
         new java.util.concurrent.ConcurrentHashMap<>();
   private static final java.util.Map<java.util.UUID, Long> HIDDEN_LOG_TICK =
         new java.util.concurrent.ConcurrentHashMap<>();

   private static void hiddenLog(String message) {
      try {
         java.io.File dir = new java.io.File(System.getProperty("user.dir", "."));
         java.nio.file.Files.writeString(new java.io.File(dir, "engendersans-hidden.log").toPath(),
               message + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8,
               java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      } catch (Throwable ignored) {
         // diagnostics only
      }
   }

   private static final java.util.Map<String, Long> DIAG_LAST = new java.util.concurrent.ConcurrentHashMap<>();

   /** Throttled diag of the damage chain. */
   public static void diag(String key, String message) {
      try {
         long now = System.currentTimeMillis();
         Long last = DIAG_LAST.get(key);
         if (last != null && now - last.longValue() < 500L) {
            return;
         }
         DIAG_LAST.put(key, Long.valueOf(now));
         java.nio.file.Files.writeString(
               new java.io.File(System.getProperty("user.dir", "."), "engendersans-diag.log").toPath(),
               key + " | " + message + System.lineSeparator(),
               java.nio.charset.StandardCharsets.UTF_8,
               java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      } catch (Throwable ignored) {
      }
   }

   /** A hidden class is never legitimate for a world entity; unwrap it to its base class. */
   public static Class<?> effectiveClass(Object self) {
      if (self == null) {
         return null;
      }
      Class<?> type = self.getClass();
      while (type != null && type.isHidden()) {
         type = type.getSuperclass();
      }
      return type;
   }

   /**
    * (2) Runtime identity check: whatever a mod does to the object header, {@code getClass()} has to
    * report the swapped class, so comparing it with the class seen the first time is unavoidable evidence.
    */
   public static void verifyClassIdentity(LivingEntity entity) {
      if (entity == null) {
         return;
      }
      Class<?> now = entity.getClass();
      if (!now.isHidden()) {
         ORIGINAL_CLASS.putIfAbsent(entity.getUUID(), now);
      }
      Class<?> before = ORIGINAL_CLASS.putIfAbsent(entity.getUUID(), now);
      boolean swapped = now.isHidden() || (before != null && before != now);
      if (!swapped) {
         return;
      }
      long gameTime = entity.level() == null ? 0L : entity.level().getGameTime();
      Long last = HIDDEN_LOG_TICK.get(entity.getUUID());
      if (last == null || gameTime - last.longValue() > 40L) {
         HIDDEN_LOG_TICK.put(entity.getUUID(), Long.valueOf(gameTime));
         hiddenLog("SWAP " + entity.getUUID() + " before=" + (before == null ? "?" : before.getName())
               + " after=" + now.getName() + " hidden=" + now.isHidden()
               + " base=" + (effectiveClass(entity) == null ? "?" : effectiveClass(entity).getName()));
      }
      // Undo the swap instead of tolerating it: after this the entity is a plain base-class instance and
      // every normal layer (declaration rewrite, call sites, karma) applies again.
      if (now.isHidden()) {
         restoreClassPointer(entity);
      }
      // Detection only: killing here made any entity that swapped its class die the instant it spawned,
      // which is the opposite of useful. The swap is neutralised by normalising to the base class and by
      // reading the vanilla health slot; the entity stays fightable and karma still grinds it down.
   }

   /**
    * (1) Call-site hook for {@code MethodHandles.Lookup.defineHiddenClass}. The bytes are dumped so the
    * generated class can be inspected, and the base class is returned instead, which silently degrades
    * the trick to "plain subclass of the original".
    */
   public static java.lang.invoke.MethodHandles.Lookup defineHiddenLookupIntercepted(Object receiver,byte[] bytes,boolean nestmate,Object[] options){
      try{
         var lookup=(java.lang.invoke.MethodHandles.Lookup)receiver;
         var base=Class.forName(superNameOf(bytes).replace('/','.'),false,lookup.lookupClass().getClassLoader());
         if(LivingEntity.class.isAssignableFrom(base))return java.lang.invoke.MethodHandles.privateLookupIn(base,lookup);
         var typed=java.util.Arrays.copyOf(options,options.length,java.lang.invoke.MethodHandles.Lookup.ClassOption[].class);
         return lookup.defineHiddenClass(bytes,nestmate,typed);
      }catch(IllegalAccessException|ClassNotFoundException failure){throw new IllegalStateException(failure);}
   }
   public static Object invokeIntercepted(java.lang.reflect.Method method,Object target,Object[] arguments) throws java.lang.IllegalAccessException,java.lang.reflect.InvocationTargetException {
      String name=method.getName();
      if(target instanceof LivingEntity&&LivingEntity.class.isAssignableFrom(method.getDeclaringClass())&&method.getParameterCount()==0){
         if(method.getReturnType()==float.class&&(name.equals("getHealth")||name.equals("m_21223_")))return custom_getHealth(target);
         if(method.getReturnType()==boolean.class&&(name.equals("isDeadOrDying")||name.equals("m_21224_")))return custom_isDeadOrDying(target);
         if(method.getReturnType()==boolean.class&&(name.equals("isAlive")||name.equals("m_6084_")))return custom_isAlive(target);
      }
      return method.invoke(target,arguments);
   }
   public static float absorbKarmaDamage(LivingEntity entity,net.minecraft.world.damagesource.DamageSource source,float amount){
      if(source.is(com.example.lessiertranscen.entity.TranscenDamage.SUPER_DAMAGE))return amount;
      float absorbed=Math.min(getKarmaPollution(entity),Math.max(0,amount));if(absorbed>0)setKarmaPollution(entity,getKarmaPollution(entity)-absorbed);return amount-absorbed;
   }
   public static Class<?> defineHiddenIntercepted(Object lookup, byte[] bytes, boolean nestmate, Object[] options) {
      try {
         String base = superNameOf(bytes);
         String dumpName = "hidden-" + System.currentTimeMillis() + "-" + base.replace('/', '.') + ".class";
         java.io.File dir = new java.io.File(System.getProperty("user.dir", "."),
               "engendersans-hidden-classes");
         dir.mkdirs();
         java.nio.file.Files.write(new java.io.File(dir, dumpName).toPath(), bytes);
         hiddenLog("INTERCEPTED defineHiddenClass base=" + base + " bytes=" + bytes.length + " dump=" + dumpName);
         ClassLoader loader = lookup instanceof java.lang.invoke.MethodHandles.Lookup l
               ? l.lookupClass().getClassLoader()
               : Thread.currentThread().getContextClassLoader();
         return Class.forName(base.replace('/', '.'), false, loader);
      } catch (Throwable failure) {
         hiddenLog("INTERCEPTED defineHiddenClass failed: " + failure);
         throw new IllegalStateException("hidden class definition denied", failure);
      }
   }

   /**
    * Undo a klass pointer swap: write the base class' Klass* back into the object header. The mod's hidden
    * subclass only adds methods (its own generator only references {@code <init>} and {@code m_21223_}),
    * so the instance layout is unchanged and restoring the base class is safe.
    *
    * @return true when the pointer was rewritten and the object now reports the base class
    */
   public static boolean restoreClassPointer(Object self) {
      if (self == null) {
         return false;
      }
      Class<?> now = self.getClass();
      Class<?> base = effectiveClass(self);
      if (base == null || base == now) {
         return false;
      }
      try {
         var bean=java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class);
         if(!Boolean.parseBoolean(bean.getVMOption("UseCompressedClassPointers").getValue()))return false;
         for(var field:now.getDeclaredFields())if(!java.lang.reflect.Modifier.isStatic(field.getModifiers()))return false;
         java.lang.reflect.Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
         theUnsafe.setAccessible(true);
         Object unsafe = theUnsafe.get(null);
         java.lang.reflect.Method getInt = unsafe.getClass().getMethod("getInt", Object.class, long.class);
         java.lang.reflect.Method putInt = unsafe.getClass().getMethod("putInt", Object.class, long.class, int.class);

         // Sample instance of the base class: build one through its (EntityType, Level) constructor, read
         // the Klass* out of its header, and drop it - it is never added to a level.
         Object sample = baseSample(base, self);
         if (sample == null) {
            hiddenLog("RESTORE sample-null base=" + base.getName() + " self=" + now.getName());
            return false;
         }
         int baseKlass = ((Integer) getInt.invoke(unsafe, sample, Long.valueOf(8L))).intValue();
         putInt.invoke(unsafe, self, Long.valueOf(8L), Integer.valueOf(baseKlass));
         boolean ok = self.getClass() == base;
         hiddenLog("RESTORE " + self.getClass().getName() + " -> " + base.getName() + " ok=" + ok);
         return ok;
      } catch (Throwable failure) {
         hiddenLog("RESTORE failed: " + failure);
         return false;
      }
   }

   /** A throwaway instance of the base class, used only to read its Klass* out of an object header. */
   private static Object baseSample(Class<?> base, Object self) {
      if (!(self instanceof LivingEntity living)) {
         return null;
      }
      // Prefer an existing instance of the base class: no side effects at all.
      if (living.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
         try {
            for (net.minecraft.world.entity.Entity candidate : serverLevel.getAllEntities()) {
               if (candidate.getClass() == base) {
                  return candidate;
               }
            }
         } catch (Throwable ignored) {
            // fall through to construction
         }
      }
      try {
         java.lang.reflect.Constructor<?> ctor = base.getDeclaredConstructor(
               net.minecraft.world.entity.EntityType.class, net.minecraft.world.level.Level.class);
         ctor.setAccessible(true);
         Object made = ctor.newInstance(living.getType(), living.level());
         hiddenLog("RESTORE sample-built base=" + base.getName());
         return made;
      } catch (Throwable failure) {
         hiddenLog("RESTORE sample-failed base=" + base.getName() + " cause=" + failure
               + (failure.getCause() == null ? "" : " / " + failure.getCause()));
         return null;
      }
   }

   /** Minimal constant-pool walk to read the super class name of a class file. */
   private static String superNameOf(byte[] bytes) {
      int at = 8;
      int count = ((bytes[at] & 0xFF) << 8) | (bytes[at + 1] & 0xFF);
      at += 2;
      String[] utf8 = new String[count];
      int[] classNameIndex = new int[count];
      for (int i = 1; i < count; i++) {
         int tag = bytes[at] & 0xFF;
         at++;
         switch (tag) {
            case 1 -> {
               int length = ((bytes[at] & 0xFF) << 8) | (bytes[at + 1] & 0xFF);
               at += 2;
               utf8[i] = new String(bytes, at, length, java.nio.charset.StandardCharsets.UTF_8);
               at += length;
            }
            case 7 -> {
               classNameIndex[i] = ((bytes[at] & 0xFF) << 8) | (bytes[at + 1] & 0xFF);
               at += 2;
            }
            case 8, 16, 19, 20 -> at += 2;
            case 15 -> at += 3;
            case 3, 4, 9, 10, 11, 12, 17, 18 -> at += 4;
            case 5, 6 -> {
               at += 8;
               i++;
            }
            default -> throw new IllegalStateException("unknown constant pool tag " + tag);
         }
      }
      int superIndex = ((bytes[at + 4] & 0xFF) << 8) | (bytes[at + 5] & 0xFF);
      int nameIndex = classNameIndex[superIndex];
      return utf8[nameIndex];
   }

   /**
    * Injected at the head of every {@code tick()}. TTM drives its removal from the entity's own tick
    * instead of a level sweep, which is dimension independent: the sweep used to see the entry expire in
    * a level that did not hold the entity and drop the timer before the owning level ever ran.
    */
   public static void onEntityTick(Object self) {
      if (!(self instanceof LivingEntity living)) {
         return;
      }
      if (living.getClass().isHidden()) {
         verifyClassIdentity(living);
      }
      // Removal is deliberately NOT done here. This runs inside the entity's own tick, and pulling the
      // entity out of the level mid-tick left other mods holding stale references (which surfaced as a
      // hard client crash with no Java exception at all). The level-end sweep in tickForcedDeaths()
      // performs the removal instead, after every entity has finished ticking.
   }

   // ==== hooks used by the launch plugin (call sites) ====

   /** Declaration hook: takes the original return value first, entity second (natural stack order). */
   public static float custom_getHealthReturn(float reported, Object self) {
      return self instanceof LivingEntity living ? clampHealth(living, reported) : reported;
   }

   public static boolean custom_isDeadOrDyingReturn(boolean reported, Object self) {
      return reported || (self instanceof LivingEntity living && isDeadNow(living));
   }

   public static boolean custom_isAliveReturn(boolean reported, Object self) {
      return reported && !(self instanceof LivingEntity living && isDeadNow(living));
   }

   /** Call-site hook: reads the raw health slot, so a private ledger or an override cannot hide it. */
   private static final java.util.Map<Class<?>, java.lang.reflect.Method> GET_HEALTH_METHODS =
         new java.util.concurrent.ConcurrentHashMap<>();

   private static java.lang.reflect.Method getHealthMethod(Class<?> type) {
      return GET_HEALTH_METHODS.computeIfAbsent(type, t -> {
         try {
            java.lang.reflect.Method m = t.getMethod("getHealth");
            m.setAccessible(true);
            return m;
         } catch (Throwable ignored) {
            try {
               java.lang.reflect.Method m = t.getMethod("m_21223_");
               m.setAccessible(true);
               return m;
            } catch (Throwable alsoIgnored) {
               return null;
            }
         }
      });
   }

   /**
    * Call-site hook: the receiver is passed as Object so the rewritten call always verifies, whatever
    * the static type was. Entities go through the karma clamp; anything else (TES' EntityState, ...) falls
    * back to its own method, so no caller loses behaviour.
    */
   public static float custom_getHealth(Object self) {
      if (self instanceof LivingEntity living) {
         return custom_getHealthOf(living);
      }
      if (self == null) {
         return 0.0F;
      }
      java.lang.reflect.Method method = getHealthMethod(self.getClass());
      if (method == null) {
         return 0.0F;
      }
      try {
         return com.example.lessiertranscen.entity.TranscenZeroBars.transcenHud(self,((Number) method.invoke(self)).floatValue());
      } catch (Throwable ignored) {
         return 0.0F;
      }
   }

   public static boolean custom_isDeadOrDying(Object self) {
      if (self instanceof LivingEntity living) {
         return custom_isDeadOrDyingOf(living);
      }
      return originalBoolean(self,"isDeadOrDying","m_21224_",false);
   }

   public static boolean custom_isAlive(Object self) {
      if (self instanceof LivingEntity living) {
         return custom_isAliveOf(living);
      }
      return originalBoolean(self,"isAlive","m_6084_",self!=null);
   }

   private static boolean originalBoolean(Object self,String official,String srg,boolean fallback){
      if(self==null)return false;
      try{java.lang.reflect.Method method;try{method=self.getClass().getMethod(official);}catch(NoSuchMethodException missing){method=self.getClass().getMethod(srg);}method.setAccessible(true);return (Boolean)method.invoke(self);}catch(ReflectiveOperationException failure){return fallback;}
   }
   private static final ThreadLocal<java.util.Set<LivingEntity>> TRANSCEN_READING=ThreadLocal.withInitial(()->java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
   public static float custom_getHealthOf(LivingEntity entity) {
      Float sansHealth = sansHealthOrNull(entity);
      if (sansHealth != null) {
         return sansHealth.floatValue();
      }
      if(getKarmaPollution(entity)<=0&&!isForcedDead(entity)&&!com.example.lessiertranscen.entity.TranscenSeverance.transcenMarked(entity)){
         var reading=TRANSCEN_READING.get();if(!reading.add(entity))return RawHealth.get(entity);
         try{return entity.getHealth();}finally{reading.remove(entity);}
      }
      float raw = RawHealth.get(entity);
      if (raw <= 0.0F && !isForcedDead(entity)) {
         // their ledger says dead, but the vanilla slot still holds a live value: trust the slot
         float slot = entity.getHealth();
         if (slot > 0.0F) {
            return clampHealth(entity, slot);
         }
      }
      return clampHealth(entity, raw);
   }

   public static boolean custom_isDeadOrDyingOf(LivingEntity entity) {
      return isDeadNow(entity)||entity.isDeadOrDying();
   }

   public static boolean custom_isAliveOf(LivingEntity entity) {
      return !isDeadNow(entity)&&entity.isAlive();
   }

   /**
    * Sans stores its real health in its own map, so every read hook has to consult that first; the
    * vanilla health slot is decoy data that any mod may overwrite without killing it.
    */
   private static Float sansHealthOrNull(LivingEntity entity) {
      return entity instanceof com.example.lessiertranscen.entity.TranscenZombieAvatar
            ? Float.valueOf(TranscenNative.read(entity)) : null;
   }

   private static boolean isDeadNow(LivingEntity entity) {
      if (isForcedDead(entity)) {
         return true;
      }
      Float sansHealth = sansHealthOrNull(entity);
      if (sansHealth != null) {
         return sansHealth.floatValue() <= 0.0F;
      }
      return getKarmaPollution(entity)>0&&RawHealth.get(entity)<=0.0F;
   }

   public static boolean isForcedDead(LivingEntity entity) {
      return entity != null && FORCED_DEAD.containsKey(entity.getUUID());
   }

   /** Grace expired: drop anything still standing, so a boss with its own health ledger dies too. */
   public static void tickForcedDeaths(ServerLevel level) {
      if (FORCED_DEAD.isEmpty()) {
         return;
      }
      long now = level.getGameTime();
      for (Iterator<Map.Entry<UUID, Long>> it = FORCED_DEAD.entrySet().iterator(); it.hasNext(); ) {
         Map.Entry<UUID, Long> entry = it.next();
         if (now <= entry.getValue().longValue()) {
            if (now % 5 == 0L) {
               Entity pending = level.getEntity(entry.getKey());
               forcedLog("TICK " + entry.getKey() + " leftTicks=" + (entry.getValue().longValue() - now)
                     + (pending instanceof LivingEntity livingPending ? " " + snapshot(livingPending) : " not-found"));
            }
            continue;
         }
         Entity found = level.getEntity(entry.getKey());
         if (found == null) {
            // The entity is not in this dimension. Every level calls this sweep, so the entry has to stay
            // until the level that actually holds it runs; dropping it here is what made 130 of 141
            // registrations expire without ever reaching forceRemove.
            if (now > entry.getValue().longValue() + 200L) {
               it.remove();   // gone for good: unloaded, killed by something else, or never came back
            }
            continue;
         }
         forcedLog("EXPIRE " + entry.getKey() + " found=true"
               + (found instanceof LivingEntity livingEntity ? " " + snapshot(livingEntity) : ""));
         if (found instanceof LivingEntity living && !living.isRemoved()) {
            forceRemove(living);
            forcedLog("AFTER forceRemove " + entry.getKey() + " " + snapshot(living));
         }
         it.remove();
      }
   }

   /**
    * Removes the entity without going through {@code remove}/{@code setRemoved}: the removal reason is
    * written straight into the field and {@code levelCallback.onRemove} is invoked, which is the hook
    * EntitySectionStorage and ChunkMap listen to.
    */
   public static void forceRemove(LivingEntity entity) {
      // Use the separately requested Cutter execution chain: detach from the client-level
      // and server-level storages, the ChunkMap tracking table and the tick lists, on whichever side it
      // runs, instead of the previous reflection poking at removalReason + levelCallback only.
      try {
         TranscenExecution.transcenErase(entity);
      } catch (Throwable failure) {
         forcedLog("ERASE failed " + entity.getClass().getName() + " " + failure);
      }
   }

   private static Field fieldOfType(Class<?> owner, Class<?> type) {
      for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
         for (Field field : current.getDeclaredFields()) {
            if (field.getType() == type) {
               field.setAccessible(true);
               return field;
            }
         }
      }
      return null;
   }

   /** Drops the per-entity karma bookkeeping (called on death and on respawn). */
   public static void clearKarma(UUID id) {
      if (id == null) {
         return;
      }
      LAST_KARMA_TICK.remove(id);
      FORCED_DEAD.remove(id);
      KARMA_REFERENCE.remove(id);
   }
}
