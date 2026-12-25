package net.minecraftforge.lessiertranscen;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.*;

public final class TranscenMod
{
    public static final String BINDER_PROP = "lt.nb.0";
    public static final String GATE_INSTALLED_PROP = "lt.jg.0";
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static final AtomicBoolean NATIVE_LOADED = new AtomicBoolean();
    private static final AtomicBoolean SUBSCRIBERS_REGISTERED = new AtomicBoolean();
    private static volatile boolean BOOTSTRAPPED_BY_IWP;
    private static volatile long MAPPED_BASE;
    private static volatile long FN_CTL;
    private static volatile byte[] SUPER_LOCK_KEY;

    static final String CONTAINER_PNG_PATH = boot_Stage0.CONTAINER_PNG_PATH;

    static
    {
        bootstrapOnce();
    }

    public static final String MODID = "lessiertranscen";
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<net.minecraft.sounds.SoundEvent> TRANSCEN_SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_DANG = TRANSCEN_SOUNDS.register("avatar_dang", new Supplier<net.minecraft.sounds.SoundEvent>()
    {
        @Override
        public final net.minecraft.sounds.SoundEvent get()
        {
            return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID, "avatar_dang"));
        }
    });
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_MANIFEST_MUSIC = TRANSCEN_SOUNDS.register("manifestation_music", new Supplier<net.minecraft.sounds.SoundEvent>()
    {
        @Override
        public final net.minecraft.sounds.SoundEvent get()
        {
            return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID, "manifestation_music"));
        }
    });
    public static final DeferredRegister<net.minecraft.world.entity.ai.attributes.Attribute> ATTRIBUTES = DeferredRegister.create(ForgeRegistries.ATTRIBUTES, MODID);
    public static final net.minecraft.world.entity.ai.attributes.Attribute KARMA = new net.minecraft.world.entity.ai.attributes.RangedAttribute("attribute.lessiertranscen.karma", 0, 0, Double.MAX_VALUE).setSyncable(true);
    public static final RegistryObject<net.minecraft.world.entity.ai.attributes.Attribute> ATTR_KARMA = ATTRIBUTES.register("karma", new Supplier<net.minecraft.world.entity.ai.attributes.Attribute>()
    {
        @Override
        public final net.minecraft.world.entity.ai.attributes.Attribute get()
        {
            return KARMA;
        }
    });
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);

    public static final RegistryObject<EntityType<Zombie>> AVATAR = ENTITIES.register("transcendence_zombie_avatar",
            new Supplier<EntityType<Zombie>>()
            {
                @Override
                public final EntityType<Zombie> get()
                {
                    return EntityType.Builder.<Zombie>of(new EntityType.EntityFactory<Zombie>()
                    {
                        @Override
                        public final Zombie create(EntityType<Zombie> entityType, Level level)
                        {
                            return TranscenHiddenEntities.createAvatar(entityType, level);
                        }
                    }, MobCategory.MONSTER)
                            .sized(.6F, 1.95F).fireImmune().clientTrackingRange(128).updateInterval(1)
                            .build(MODID + ":transcendence_zombie_avatar");
                }
            });
    public static final RegistryObject<EntityType<LargeFireball>> FIREBALL = ENTITIES.register("transcen_fireball",
            new Supplier<EntityType<LargeFireball>>()
            {
                @Override
                public final EntityType<LargeFireball> get()
                {
                    return EntityType.Builder.<LargeFireball>of(new EntityType.EntityFactory<LargeFireball>()
                    {
                        @Override
                        public final LargeFireball create(EntityType<LargeFireball> entityType, Level level)
                        {
                            return TranscenHiddenEntities.createFireball(entityType, level);
                        }
                    }, MobCategory.MISC)
                            .sized(1, 1).clientTrackingRange(128).updateInterval(1)
                            .build(MODID + ":transcen_fireball");
                }
            });
    public static final RegistryObject<EntityType<AbstractArrow>> TRANSCEN_ARROW = ENTITIES.register("transcen_arrow",
            new Supplier<EntityType<AbstractArrow>>()
            {
                @Override
                public final EntityType<AbstractArrow> get()
                {
                    return EntityType.Builder.<AbstractArrow>of(new EntityType.EntityFactory<AbstractArrow>()
                    {
                        @Override
                        public final AbstractArrow create(EntityType<AbstractArrow> entityType, Level level)
                        {
                            return TranscenHiddenEntities.createArrow(entityType, level);
                        }
                    }, MobCategory.MISC)
                            .sized(.5F, .5F).clientTrackingRange(128).updateInterval(1)
                            .build(MODID + ":transcen_arrow");
                }
            });
    public static final RegistryObject<EntityType<ThrownPotion>> KILLER_SPLASH = ENTITIES.register("killer_potion",
            new Supplier<EntityType<ThrownPotion>>()
            {
                @Override
                public final EntityType<ThrownPotion> get()
                {
                    return EntityType.Builder.<ThrownPotion>of(new EntityType.EntityFactory<ThrownPotion>()
                    {
                        @Override
                        public final ThrownPotion create(EntityType<ThrownPotion> entityType, Level level)
                        {
                            return TranscenHiddenEntities.createKillerPotion(entityType, level);
                        }
                    }, MobCategory.MISC)
                            .sized(.25F, .25F).clientTrackingRange(128).updateInterval(1)
                            .build(MODID + ":killer_potion");
                }
            });
    public static final DeferredRegister<net.minecraft.world.effect.MobEffect> TRANSCEN_EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, MODID);
    public static final DeferredRegister<net.minecraft.world.item.alchemy.Potion> TRANSCEN_POTIONS = DeferredRegister.create(ForgeRegistries.POTIONS, MODID);
    public static final RegistryObject<net.minecraft.world.effect.MobEffect> KILLER_EFFECT = TRANSCEN_EFFECTS.register("killer", new Supplier<net.minecraft.world.effect.MobEffect>()
    {
        @Override
        public final net.minecraft.world.effect.MobEffect get()
        {
            return new EffectKillerClass();
        }
    });
    public static final RegistryObject<net.minecraft.world.item.alchemy.Potion> KILLER_FORMULA = TRANSCEN_POTIONS.register("killer", new Supplier<net.minecraft.world.item.alchemy.Potion>()
    {
        @Override
        public final net.minecraft.world.item.alchemy.Potion get()
        {
            return new net.minecraft.world.item.alchemy.Potion(new net.minecraft.world.effect.MobEffectInstance(KILLER_EFFECT.get(), 1, 126));
        }
    });
    public static final RegistryObject<Item> KILLER_POTION = ITEMS.register("killer_potion", new Supplier<Item>()
    {
        @Override
        public final Item get()
        {
            return new ItemKillerPotionClass();
        }
    });
    public static final RegistryObject<EntityType<LightningBolt>> LIGHTNING = ENTITIES.register("lessier_transcen_lightning",
            new Supplier<EntityType<LightningBolt>>()
            {
                @Override
                public final EntityType<LightningBolt> get()
                {
                    return EntityType.Builder.<LightningBolt>of(new EntityType.EntityFactory<LightningBolt>()
                    {
                        @Override
                        public final LightningBolt create(EntityType<LightningBolt> entityType, Level level)
                        {
                            return TranscenHiddenEntities.createLightning(entityType, level);
                        }
                    }, MobCategory.MISC)
                            .sized(0, 0).clientTrackingRange(128).updateInterval(1)
                            .build(MODID + ":lessier_transcen_lightning");
                }
            });
    public static final RegistryObject<Block> ETERNAL_ICE = BLOCKS.register("eternal_ice", new Supplier<Block>()
    {
        @Override
        public final Block get()
        {
            return new EternalIceBlock(BlockBehaviour.Properties.copy(Blocks.BLUE_ICE).strength(1.0e9F, 1.0e9F).isSuffocating(new BlockBehaviour.StatePredicate()
            {
                @Override
                public final boolean test(BlockState state, BlockGetter world, BlockPos pos)
                {
                    return false;
                }
            }));
        }
    });
    public static final RegistryObject<BlockEntityType<EternalIceBlockEntity>> ICE_LIFETIME = BLOCK_ENTITIES.register("eternal_ice", new Supplier<BlockEntityType<EternalIceBlockEntity>>()
    {
        @Override
        public final BlockEntityType<EternalIceBlockEntity> get()
        {
            return BlockEntityType.Builder.of(new BlockEntityType.BlockEntitySupplier<EternalIceBlockEntity>()
            {
                @Override
                public final EternalIceBlockEntity create(BlockPos pos, BlockState state)
                {
                    return new EternalIceBlockEntity(pos, state);
                }
            }, ETERNAL_ICE.get()).build(null);
        }
    });
    public static final RegistryObject<Item> SPAWN_EGG = ITEMS.register("transcendence_zombie_avatar_spawn_egg", new Supplier<Item>()
    {
        @Override
        public final Item get()
        {
            return new ItemAvatarSpawnEggClass();
        }
    });
    public static final RegistryObject<Item> END_OF_SRP_LITE = ITEMS.register("end_of_srp_lite", new Supplier<Item>()
    {
        @Override
        public final Item get()
        {
            return new ItemEndOfSrpLiteClass();
        }
    });
    public static final RegistryObject<Item> ICE_ITEM = ITEMS.register("eternal_ice", new Supplier<Item>()
    {
        @Override
        public final Item get()
        {
            return new BlockItem(ETERNAL_ICE.get(), new Item.Properties())
            {
                @Override
                public final Component getName(ItemStack stack)
                {
                    return Component.translatable(getDescriptionId(stack)).withStyle(Style.EMPTY.withBold(true).withColor(0x008CFF));
                }
            };
        }
    });

    public TranscenMod()
    {
        boot_TranscenLog.traceBoot("ctor:enter", false);
        net.minecraftforge.lessiertranscen.NetworkPackets.transcenInit();
        boot_TranscenLog.traceBoot("ctor:network-done", false);
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        registerSealedSubscribersOnce(bus);
        boot_TranscenLog.traceBoot("ctor:subscribers-done", false);
        TRANSCEN_EFFECTS.register(bus);
        TRANSCEN_POTIONS.register(bus);
        ATTRIBUTES.register(bus);
        bus.addListener(new Consumer<net.minecraftforge.event.entity.EntityAttributeModificationEvent>()
        {
            @Override
            public final void accept(net.minecraftforge.event.entity.EntityAttributeModificationEvent event)
            {
                for (EntityType<? extends LivingEntity> entityType : event.getTypes())
                {
                    if (!event.has(entityType, KARMA))
                    {
                        event.add(entityType, KARMA);
                    }
                }
            }
        });
        bus.addListener(new Consumer<net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent>()
        {
            @Override
            public final void accept(net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event)
            {
                event.enqueueWork(new Runnable()
                {
                    @Override
                    public final void run()
                    {
                        TranscenHiddenEntities.transcenWarmAll();
                        net.minecraftforge.lessiertranscen.TranscenPatch.transcenStart();
                    }
                });
            }
        });
        TRANSCEN_SOUNDS.register(bus);
        ENTITIES.register(bus);
        ITEMS.register(bus);
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        bus.addListener(new Consumer<EntityAttributeCreationEvent>()
        {
            @Override
            public final void accept(EntityAttributeCreationEvent event)
            {
                attributes(event);
            }
        });
        bus.addListener(new Consumer<net.minecraftforge.event.BuildCreativeModeTabContentsEvent>()
        {
            @Override
            public final void accept(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event)
            {
                if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(SPAWN_EGG);
                if (event.getTabKey() == CreativeModeTabs.COMBAT)
                {
                    event.accept(KILLER_POTION);
                    event.accept(END_OF_SRP_LITE);
                }
                if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) event.accept(ICE_ITEM);
            }
        });
    }

    private static final void attributes(EntityAttributeCreationEvent event)
    {
        event.put(AVATAR.get(), TranscenHiddenEntities.avatarAttributes().build());
    }

    static final MutableComponent manifestationName()
    {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Manifestation").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }

    static final MutableComponent avatarName()
    {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Avatar").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }

    static final byte[] deriveSelfLockKey() throws Throwable {
        return boot_VaultKey.deriveSelfLockKey();
    }

    static final byte[] deriveInnerVaultKey() throws Throwable {
        return boot_VaultKey.deriveInnerVaultKey();
    }

    static final void installSuperKey(byte[] key) {
        if (key != null && key.length == 32) {
            SUPER_LOCK_KEY = Arrays.copyOf(key, 32);
            boot_VaultKey.installSuperKey(key);
        }
    }

    static final boolean hasSuperKey() {
        byte[] cached = SUPER_LOCK_KEY;
        return cached != null && cached.length == 32;
    }

    static final byte[] currentSuperKeyCopy() {
        byte[] cached = SUPER_LOCK_KEY;
        if (cached != null && cached.length == 32) {
            return Arrays.copyOf(cached, 32);
        }
        return boot_VaultKey.currentSuperKeyCopy();
    }

    static final byte[] unsealDoubleLayerBytes(byte[] blob, String aadLabel) throws Throwable {
        return boot_VaultKey.unsealDoubleLayerBytes(blob, aadLabel);
    }

    static final byte[] unsealPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return boot_VaultKey.unsealPngPayload(pngBytes, aadLabel);
    }

    static final byte[] unsealSuperPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return boot_VaultKey.unsealSuperPngPayload(pngBytes, aadLabel);
    }

    static final java.lang.invoke.MethodHandles.Lookup bootstrapTrustedLookup()
    {
        return boot_DirectMemory.TRUSTED_LOOKUP;
    }

    static final Object bootstrapInternalUnsafe()
    {
        return boot_DirectMemory.optionalInternalUnsafe();
    }

    private static final Path resolveOwnJarPath() {
        try {
            CodeSource codeSource = TranscenMod.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                URI uri = codeSource.getLocation().toURI();
                String uriText = uri.toString();
                if (uriText.startsWith("union:")) {
                    String inner = uriText.substring("union:".length());
                    int bang = inner.indexOf('!');
                    if (bang >= 0) inner = inner.substring(0, bang);
                    int pct = inner.lastIndexOf('%');
                    if (pct > 0 && inner.length() - pct <= 6) {
                        boolean digits = true;
                        for (int i = pct + 1; i < inner.length(); i++) {
                            char ch = inner.charAt(i);
                            if (ch != '#' && (ch < '0' || ch > '9')) {
                                digits = false;
                                break;
                            }
                        }
                        if (digits) inner = inner.substring(0, pct);
                    }
                    if (inner.startsWith("/") && inner.length() > 2 && inner.charAt(2) == ':') {
                        inner = inner.substring(1);
                    }
                    inner = java.net.URLDecoder.decode(inner, java.nio.charset.StandardCharsets.UTF_8);
                    return Path.of(inner).toAbsolutePath().normalize();
                }
                return Path.of(uri).toAbsolutePath().normalize();
            }
        } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:jar", ignored);
        }
        return null;
    }

    static final byte[] readOwnResource(Class<?> anchor, String relPath) throws Exception
    {
        String clean = relPath.startsWith("/") ? relPath.substring(1) : relPath;
        try (InputStream in = anchor.getResourceAsStream("/" + clean))
        {
            if (in != null) return in.readAllBytes();
        }
        ClassLoader classLoader = anchor.getClassLoader();
        if (classLoader != null)
        {
            try (InputStream in = classLoader.getResourceAsStream(clean))
            {
                if (in != null) return in.readAllBytes();
            }
        }
        Path jar = resolveOwnJarPath();
        if (jar != null && Files.isRegularFile(jar))
        {
            try (java.util.zip.ZipFile zipFile = new java.util.zip.ZipFile(jar.toFile()))
            {
                java.util.zip.ZipEntry zipEntry = zipFile.getEntry(clean);
                if (zipEntry != null)
                {
                    try (InputStream in = zipFile.getInputStream(zipEntry))
                    {
                        return in.readAllBytes();
                    }
                }
            }
        }
        return null;
    }

    private static final void loadNativeOnce(Class<?> resourceAnchor) throws Exception
    {
        if (NATIVE_LOADED.get()) return;
        synchronized (TranscenMod.class)
        {
            if (NATIVE_LOADED.get()) return;
            if (java.io.File.separatorChar != '\\')
            {
                throw new IllegalStateException("p0");
            }
            long[] peBuf;
            try {
                peBuf = boot_VaultKey.unsealStage1AndDefine(resourceAnchor);
            } catch (Exception failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("p5", failure);
            }
            try {
                boolean mapped = false;
                try {
                    mapped = boot_AliceHotSpot.manualMapAndLoadNative(peBuf[0], (int) peBuf[1]);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:map", ignored);
                    mapped = false;
                }
                if (!mapped) {
                    throw new IllegalStateException("p2");
                }
                MAPPED_BASE = boot_AliceHotSpot.LAST_MAPPED_BASE;
                FN_CTL = boot_AliceHotSpot.LAST_CTL_FN;
                if (FN_CTL == 0L && MAPPED_BASE != 0L) {
                    FN_CTL = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_ctl");
                }
                boot_ModuleUtil.openAll();
                NATIVE_LOADED.set(true);
            } finally {
                if (peBuf != null && peBuf.length >= 2 && peBuf[0] != 0L) {
                    boot_DirectMemory.directSetMemory(peBuf[0], peBuf[1], (byte) 0);
                    boot_DirectMemory.directFreeMemory(peBuf[0]);
                }
            }
        }
    }

    static final void bootstrapOnce()
    {
        if (!BOOTSTRAPPED.compareAndSet(false, true))
        {
            return;
        }
        try
        {
            if (boot_ModEntry.hasEarlyServiceFlag())
            {
                BOOTSTRAPPED_BY_IWP = true;
                Object existing = System.getProperties().get(BINDER_PROP);
                long[] binderAddrs = null;
                if (existing instanceof Object[])
                {
                    Object[] arr = (Object[]) existing;
                    if (arr.length >= 1 && arr[0] instanceof long[])
                    {
                        binderAddrs = (long[]) arr[0];
                    }
                    if (arr.length >= 4 && arr[3] instanceof byte[])
                    {
                        installSuperKey((byte[]) arr[3]);
                    } else if (arr.length >= 3 && arr[2] instanceof byte[])
                    {
                        installSuperKey((byte[]) arr[2]);
                    }
                } else if (existing instanceof long[])
                {
                    binderAddrs = (long[]) existing;
                }
                if (binderAddrs != null && binderAddrs.length >= 1 && binderAddrs[0] != 0L)
                {
                    FN_CTL = binderAddrs[0];
                    if (binderAddrs.length >= 2)
                    {
                        MAPPED_BASE = binderAddrs[1];
                    }
                    NATIVE_LOADED.set(true);
                }
                return;
            }
            if (boot_VaultKey.hasSuperKey())
            {
                installSuperKey(boot_VaultKey.currentSuperKeyCopy());
            }
            boot_TranscenLog.traceBoot("bootstrapOnce:enter", true);
            boot_Stage0.ensureDirectMemoryUnlocked(TranscenMod.class);
            boot_TranscenLog.traceBoot("stage0:done", false);
            boot_DirectMemory.ensureInitialized();
            boot_TranscenLog.traceBoot("dm:done channel=" + boot_DirectMemory.getActiveChannel()
                    + " x64=" + boot_DirectMemory.isX64StubsInstalled()
                    + " stubs=" + boot_DirectMemory.getLockedStubCount(), false);
            Object existing = System.getProperties().get(BINDER_PROP);
            long[] binderAddrs = null;
            if (existing instanceof Object[])
            {
                Object[] arr = (Object[]) existing;
                if (arr.length >= 1 && arr[0] instanceof long[])
                {
                    binderAddrs = (long[]) arr[0];
                }
                if (arr.length >= 4 && arr[3] instanceof byte[])
                {
                    installSuperKey((byte[]) arr[3]);
                } else if (arr.length >= 3 && arr[2] instanceof byte[])
                {
                    installSuperKey((byte[]) arr[2]);
                }
            } else if (existing instanceof long[])
            {
                binderAddrs = (long[]) existing;
            }
            if (binderAddrs != null && binderAddrs.length >= 1 && binderAddrs[0] != 0L)
            {
                FN_CTL = binderAddrs[0];
                if (binderAddrs.length >= 2) {
                    MAPPED_BASE = binderAddrs[1];
                }
                BOOTSTRAPPED_BY_IWP = boot_ModEntry.isEarlyServiceMode();
                NATIVE_LOADED.set(true);
                if (hasSuperKey()) {
                    // Already held by TranscenMod; do not touch IWP class on non-IWP path.
                }
            } else
            {
                boot_TranscenLog.modmainBootstrapThread = Thread.currentThread();
                try
                {
                    boot_TranscenLog.traceBoot("loadNative:start", false);
                    loadNativeOnce(TranscenMod.class);
                    boot_TranscenLog.traceBoot("loadNative:done loaded=" + NATIVE_LOADED.get()
                            + " fnCtlOk=" + (FN_CTL != 0L) + " mappedOk=" + (MAPPED_BASE != 0L), false);
                    if (NATIVE_LOADED.get() && FN_CTL != 0L)
                    {
                        boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                        boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
                        boot_TranscenLog.traceBoot("boot2:invoke", false);
                        Class<?> stage2 = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
                        boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                                        stage2,
                                        "run",
                                        java.lang.invoke.MethodType.methodType(
                                                void.class, Class.class, long.class, long.class))
                                .invokeExact(TranscenMod.class, FN_CTL, MAPPED_BASE);
                        boot_TranscenLog.traceBoot("boot2:returned", false);
                    }
                } finally
                {
                    boot_TranscenLog.modmainBootstrapThread = null;
                }
                return;
            }
            if (NATIVE_LOADED.get() && FN_CTL != 0L)
            {
                boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
                Class<?> stage2 = Class.forName("net.minecraftforge.lessiertranscen.boot_Boot2");
                boot_AliceHotSpot.TRUSTED_LOOKUP.findStatic(
                                stage2,
                                "run",
                                java.lang.invoke.MethodType.methodType(
                                        void.class, Class.class, long.class, long.class))
                        .invokeExact(TranscenMod.class, FN_CTL, MAPPED_BASE);
                if (hasSuperKey() && !boot_TranscenEarlyWindowProvider_aafj.hasSuperKey()) {
                    boot_TranscenEarlyWindowProvider_aafj.installSuperKey(currentSuperKeyCopy());
                } else if (!hasSuperKey() && boot_TranscenEarlyWindowProvider_aafj.hasSuperKey()) {
                    installSuperKey(boot_TranscenEarlyWindowProvider_aafj.currentSuperKeyCopy());
                }
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:boot", ignored);
        }
    }

    private static final void registerSealedSubscribersOnce(IEventBus modBus)
    {
        if (BOOTSTRAPPED_BY_IWP || !SUBSCRIBERS_REGISTERED.compareAndSet(false, true))
        {
            return;
        }
        IEventBus forgeBus = MinecraftForge.EVENT_BUS;
        String[] forgeCommon = {
            "net.minecraftforge.lessiertranscen.AvatarAbsoluteDamageClass",
            "net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass",
            "net.minecraftforge.lessiertranscen.AvatarEntityDefenseClass",
            "net.minecraftforge.lessiertranscen.AvatarKillselfClass",
            "net.minecraftforge.lessiertranscen.AvatarNoSelfDamage",
            "net.minecraftforge.lessiertranscen.AvatarRessurectClass",
            "net.minecraftforge.lessiertranscen.EternalIceBlock",
            "net.minecraftforge.lessiertranscen.EventDivinePossessionProcessClass",
            "net.minecraftforge.lessiertranscen.TranscenArrowLifetime"
        };
        for (int i = 0; i < forgeCommon.length; i++)
        {
            try
            {
                boot_TranscenLog.traceBoot("sub:common:start:" + i + ":" + forgeCommon[i], false);
                forgeBus.register(Class.forName(forgeCommon[i], true, TranscenMod.class.getClassLoader()));
                boot_TranscenLog.traceBoot("sub:common:done:" + i, false);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:regForgeCommon", ignored);
            }
        }
        if (FMLEnvironment.dist == Dist.CLIENT)
        {
            String[] forgeClient = {
                "net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass",
                "net.minecraftforge.lessiertranscen.EventDivinePossessionEffectsClass",
                "net.minecraftforge.lessiertranscen.LighningTranscendenceEffectsClass"
            };
            for (int i = 0; i < forgeClient.length; i++)
            {
                try
                {
                    boot_TranscenLog.traceBoot("sub:client:start:" + i + ":" + forgeClient[i], false);
                    forgeBus.register(Class.forName(forgeClient[i], true, TranscenMod.class.getClassLoader()));
                    boot_TranscenLog.traceBoot("sub:client:done:" + i, false);
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:regForgeClient", ignored);
                }
            }
            try
            {
                boot_TranscenLog.traceBoot("sub:modclient:start", false);
                modBus.register(Class.forName("net.minecraftforge.lessiertranscen.ClientTranscenMod", true, TranscenMod.class.getClassLoader()));
                boot_TranscenLog.traceBoot("sub:modclient:done", false);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:regModClient", ignored);
            }
        }
    }
}
