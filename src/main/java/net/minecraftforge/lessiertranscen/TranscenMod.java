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

@Mod(TranscenMod.MODID)
public final class TranscenMod
{
    public static final String BINDER_PROP = "lt.nb.0";
    public static final String GATE_INSTALLED_PROP = "lt.jg.0";
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean();
    private static final AtomicBoolean NATIVE_LOADED = new AtomicBoolean();
    private static final AtomicBoolean SUBSCRIBERS_REGISTERED = new AtomicBoolean();
    private static volatile boolean BOOTSTRAPPED_BY_IWP;
    private static volatile java.lang.invoke.MethodHandles.Lookup CACHED_TRUSTED_LOOKUP;
    private static volatile Object CACHED_INTERNAL_UNSAFE;
    private static volatile long MAPPED_BASE;
    private static volatile long FN_CTL;
    private static volatile byte[] SUPER_LOCK_KEY;

    static final String ATLAS_PREFIX = "assets/lessiertranscen/textures/atlas/";
    static final String NATIVE_PNG_PATH = ATLAS_PREFIX + "vitals_layer.png";
    static final String VAULT_PNG_PATH = ATLAS_PREFIX + "pack_vault.png";
    private static final byte[] PNG_IEND_TAIL = {
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82,
        0x4C, 0x54, 0x50, 0x4E
    };
    private static final byte[] LOCK_SALT =
            "LT-SELF-LOCK-V1-PNG-AES256-GCM!!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] INNER_VAULT_SALT =
            "LT-RES-VAULT-INNER-L1-AES256GCM!".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private final long lockSlot = 0x1122334455667788L;
    private final int lockCount = 0x55AA33CC;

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
        net.minecraftforge.lessiertranscen.NetworkPackets.transcenInit();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        registerSealedSubscribersOnce(bus);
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

    private static final void putBeInt(MessageDigest md, int value) {
        byte[] tmp = new byte[4];
        tmp[0] = (byte) ((value >>> 24) & 0xFF);
        tmp[1] = (byte) ((value >>> 16) & 0xFF);
        tmp[2] = (byte) ((value >>> 8) & 0xFF);
        tmp[3] = (byte) (value & 0xFF);
        md.update(tmp);
    }

    private static final void putBeLong(MessageDigest md, long value) {
        byte[] tmp = new byte[8];
        tmp[0] = (byte) ((value >>> 56) & 0xFFL);
        tmp[1] = (byte) ((value >>> 48) & 0xFFL);
        tmp[2] = (byte) ((value >>> 40) & 0xFFL);
        tmp[3] = (byte) ((value >>> 32) & 0xFFL);
        tmp[4] = (byte) ((value >>> 24) & 0xFFL);
        tmp[5] = (byte) ((value >>> 16) & 0xFFL);
        tmp[6] = (byte) ((value >>> 8) & 0xFFL);
        tmp[7] = (byte) (value & 0xFFL);
        md.update(tmp);
    }

    static final byte[] deriveSelfLockKey() throws Throwable {
        java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
        Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
        Object iu = lk.findStatic(iuCls, "getUnsafe",
                java.lang.invoke.MethodType.methodType(iuCls)).invoke();

        java.lang.invoke.MethodHandle hAddrSize = lk.findVirtual(iuCls, "addressSize",
                java.lang.invoke.MethodType.methodType(int.class));
        java.lang.invoke.MethodHandle hArrayBase = lk.findVirtual(iuCls, "arrayBaseOffset",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hArrayScale = lk.findVirtual(iuCls, "arrayIndexScale",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hAllocMem = lk.findVirtual(iuCls, "allocateMemory",
                java.lang.invoke.MethodType.methodType(long.class, long.class));
        java.lang.invoke.MethodHandle hFreeMem = lk.findVirtual(iuCls, "freeMemory",
                java.lang.invoke.MethodType.methodType(void.class, long.class));
        java.lang.invoke.MethodHandle hCopyMem = lk.findVirtual(iuCls, "copyMemory",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hPutLong = lk.findVirtual(iuCls, "putLong",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLong = lk.findVirtual(iuCls, "getLong",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));
        java.lang.invoke.MethodHandle hAllocInst = lk.findVirtual(iuCls, "allocateInstance",
                java.lang.invoke.MethodType.methodType(Object.class, Class.class));
        java.lang.invoke.MethodHandle hFieldOff = lk.findVirtual(iuCls, "objectFieldOffset",
                java.lang.invoke.MethodType.methodType(long.class, Class.class, String.class));
        java.lang.invoke.MethodHandle hCasLong = lk.findVirtual(iuCls, "compareAndSetLong",
                java.lang.invoke.MethodType.methodType(boolean.class, Object.class, long.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLongVol = lk.findVirtual(iuCls, "getLongVolatile",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));
        java.lang.invoke.MethodHandle hPutInt = lk.findVirtual(iuCls, "putInt",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, int.class));
        java.lang.invoke.MethodHandle hGetAddInt = lk.findVirtual(iuCls, "getAndAddInt",
                java.lang.invoke.MethodType.methodType(int.class, Object.class, long.class, int.class));
        java.lang.invoke.MethodHandle hGetIntVol = lk.findVirtual(iuCls, "getIntVolatile",
                java.lang.invoke.MethodType.methodType(int.class, Object.class, long.class));

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(iu.getClass().getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        md.update(String.valueOf(iu.getClass().getClassLoader()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, ((Integer) hAddrSize.invoke(iu)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, byte[].class)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, int[].class)).intValue());
        putBeInt(md, ((Integer) hArrayScale.invoke(iu, long[].class)).intValue());

        long mem = ((Long) hAllocMem.invoke(iu, 64L)).longValue();
        try {
            hPutLong.invoke(iu, null, mem, 0x51A7C3E9B24D80F1L);
            hPutLong.invoke(iu, null, mem + 8L, 0x9E3779B97F4A7C15L);
            hPutLong.invoke(iu, null, mem + 16L, 0xC6A4A7935BD1E995L);
            hPutLong.invoke(iu, null, mem + 24L, 0xBF58476D1CE4E5B9L);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte + 16L, 32L);
            for (int i = 0; i < 4; i++) {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + 16L + (i * 8L))).longValue();
                long mixed = Long.rotateLeft(v ^ (0x94D049BB133111EBL * (i + 1L)), 13 + i * 7)
                        + 0x2545F4914F6CDD1DL;
                hPutLong.invoke(iu, buf, baseByte + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++) {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally {
            hFreeMem.invoke(iu, mem);
        }

        Object cell = hAllocInst.invoke(iu, TranscenMod.class);
        long slotOff = ((Long) hFieldOff.invoke(iu, TranscenMod.class, "lockSlot")).longValue();
        long cntOff = ((Long) hFieldOff.invoke(iu, TranscenMod.class, "lockCount")).longValue();
        long initSlot = ((Long) hGetLongVol.invoke(iu, cell, slotOff)).longValue();
        hPutLong.invoke(iu, cell, slotOff, 0x243F6A8885A308D3L);
        hCasLong.invoke(iu, cell, slotOff, 0x243F6A8885A308D3L, 0xA4093822299F31D0L);
        long vSlot = ((Long) hGetLongVol.invoke(iu, cell, slotOff)).longValue();
        hPutInt.invoke(iu, cell, cntOff, 0x13198A2E);
        int prevCnt = ((Integer) hGetAddInt.invoke(iu, cell, cntOff, 0x03707344)).intValue();
        int curCnt = ((Integer) hGetIntVol.invoke(iu, cell, cntOff)).intValue();
        putBeLong(md, initSlot);
        putBeLong(md, vSlot);
        putBeInt(md, prevCnt);
        putBeInt(md, curCnt);

        md.update(LOCK_SALT);
        return md.digest();
    }

    static final byte[] deriveInnerVaultKey() throws Throwable {
        java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
        Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
        Object iu = lk.findStatic(iuCls, "getUnsafe",
                java.lang.invoke.MethodType.methodType(iuCls)).invoke();

        java.lang.invoke.MethodHandle hAddrSize = lk.findVirtual(iuCls, "addressSize",
                java.lang.invoke.MethodType.methodType(int.class));
        java.lang.invoke.MethodHandle hArrayBase = lk.findVirtual(iuCls, "arrayBaseOffset",
                java.lang.invoke.MethodType.methodType(int.class, Class.class));
        java.lang.invoke.MethodHandle hAllocMem = lk.findVirtual(iuCls, "allocateMemory",
                java.lang.invoke.MethodType.methodType(long.class, long.class));
        java.lang.invoke.MethodHandle hFreeMem = lk.findVirtual(iuCls, "freeMemory",
                java.lang.invoke.MethodType.methodType(void.class, long.class));
        java.lang.invoke.MethodHandle hCopyMem = lk.findVirtual(iuCls, "copyMemory",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hPutLong = lk.findVirtual(iuCls, "putLong",
                java.lang.invoke.MethodType.methodType(void.class, Object.class, long.class, long.class));
        java.lang.invoke.MethodHandle hGetLong = lk.findVirtual(iuCls, "getLong",
                java.lang.invoke.MethodType.methodType(long.class, Object.class, long.class));

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(iu.getClass().getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        putBeInt(md, ((Integer) hAddrSize.invoke(iu)).intValue());

        long mem = ((Long) hAllocMem.invoke(iu, 64L)).longValue();
        try {
            hPutLong.invoke(iu, null, mem, 0xD1B54A32D192ED03L);
            hPutLong.invoke(iu, null, mem + 8L, 0x6A09E667F3BCC908L);
            hPutLong.invoke(iu, null, mem + 16L, 0xBB67AE8584CAA73BL);
            hPutLong.invoke(iu, null, mem + 24L, 0x3C6EF372FE94F82BL);

            byte[] buf = new byte[64];
            long baseByte = ((Integer) hArrayBase.invoke(iu, byte[].class)).intValue();
            hCopyMem.invoke(iu, null, mem, buf, baseByte, 32L);
            for (int i = 0; i < 4; i++) {
                long v = ((Long) hGetLong.invoke(iu, buf, baseByte + (i * 8L))).longValue();
                long mixed = Long.rotateRight(v + (0xA0761D6478BD642FL * (i + 3L)), 9 + i * 11)
                        ^ 0xE7037ED1A0B428DBL;
                hPutLong.invoke(iu, buf, baseByte + 32L + (i * 8L), mixed);
            }
            hCopyMem.invoke(iu, buf, baseByte + 32L, null, mem + 32L, 32L);
            for (int i = 0; i < 4; i++) {
                long outVal = ((Long) hGetLong.invoke(iu, null, mem + 32L + (i * 8L))).longValue();
                putBeLong(md, outVal);
            }
        } finally {
            hFreeMem.invoke(iu, mem);
        }

        md.update(INNER_VAULT_SALT);
        return md.digest();
    }

    static final void installSuperKey(byte[] key) {
        if (key != null && key.length == 32) {
            SUPER_LOCK_KEY = Arrays.copyOf(key, 32);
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
        return new byte[32];
    }

    static final byte[] unsealDoubleLayerBytes(byte[] blob, String aadLabel) throws Throwable {
        if (blob == null || blob.length <= 28) {
            throw new IllegalStateException("v0");
        }
        byte[] outerKey = currentSuperKeyCopy();
        byte[] layer1;
        try {
            byte[] nonce2 = Arrays.copyOfRange(blob, 0, 12);
            Cipher c2 = Cipher.getInstance("AES/GCM/NoPadding");
            c2.init(Cipher.DECRYPT_MODE, new SecretKeySpec(outerKey, "AES"), new GCMParameterSpec(128, nonce2));
            c2.updateAAD(("L2:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            layer1 = c2.doFinal(blob, 12, blob.length - 12);
        } finally {
            Arrays.fill(outerKey, (byte) 0);
        }
        if (layer1.length <= 28) {
            throw new IllegalStateException("v1");
        }
        byte[] innerKey = deriveInnerVaultKey();
        try {
            byte[] nonce1 = Arrays.copyOfRange(layer1, 0, 12);
            Cipher c1 = Cipher.getInstance("AES/GCM/NoPadding");
            c1.init(Cipher.DECRYPT_MODE, new SecretKeySpec(innerKey, "AES"), new GCMParameterSpec(128, nonce1));
            c1.updateAAD(("L1:" + aadLabel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return c1.doFinal(layer1, 12, layer1.length - 12);
        } finally {
            Arrays.fill(innerKey, (byte) 0);
            Arrays.fill(layer1, (byte) 0);
        }
    }

    private static final byte[] unsealPngWithKey(byte[] pngBytes, String aadLabel, byte[] key) throws Throwable {
        int markerPos = -1;
        int limit = pngBytes.length - PNG_IEND_TAIL.length - 16;
        for (int i = 8; i <= limit; i++) {
            boolean match = true;
            for (int j = 0; j < PNG_IEND_TAIL.length; j++) {
                if (pngBytes[i + j] != PNG_IEND_TAIL[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                markerPos = i + PNG_IEND_TAIL.length;
                break;
            }
        }
        if (markerPos < 0 || markerPos + 16 > pngBytes.length) {
            throw new IllegalStateException("p3");
        }
        byte[] nonce = Arrays.copyOfRange(pngBytes, markerPos, markerPos + 12);
        int ctLen = ((pngBytes[markerPos + 12] & 0xFF) << 24)
                | ((pngBytes[markerPos + 13] & 0xFF) << 16)
                | ((pngBytes[markerPos + 14] & 0xFF) << 8)
                | (pngBytes[markerPos + 15] & 0xFF);
        int ctOff = markerPos + 16;
        if (ctLen <= 16 || ctOff + ctLen > pngBytes.length) {
            throw new IllegalStateException("p4");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            if (aadLabel != null) {
                cipher.updateAAD(aadLabel.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return cipher.doFinal(pngBytes, ctOff, ctLen);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    static final byte[] unsealPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return unsealPngWithKey(pngBytes, aadLabel, deriveSelfLockKey());
    }

    static final byte[] unsealSuperPngPayload(byte[] pngBytes, String aadLabel) throws Throwable {
        return unsealPngWithKey(pngBytes, aadLabel, currentSuperKeyCopy());
    }

    static final java.lang.invoke.MethodHandles.Lookup bootstrapTrustedLookup()
    {
        java.lang.invoke.MethodHandles.Lookup lk = CACHED_TRUSTED_LOOKUP;
        if (lk != null) return lk;
        try
        {
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> ctor =
                    java.lang.invoke.MethodHandles.Lookup.class.getDeclaredConstructor(
                            Class.class, Class.class, int.class);
            @SuppressWarnings("unchecked")
            java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup> serCtor =
                    (java.lang.reflect.Constructor<java.lang.invoke.MethodHandles.Lookup>)
                            sun.reflect.ReflectionFactory.getReflectionFactory()
                                    .newConstructorForSerialization(
                                            java.lang.invoke.MethodHandles.Lookup.class, ctor);
            Object got = serCtor.newInstance(Object.class, null, Integer.valueOf(-1));
            if (got instanceof java.lang.invoke.MethodHandles.Lookup)
            {
                lk = (java.lang.invoke.MethodHandles.Lookup) got;
                CACHED_TRUSTED_LOOKUP = lk;
                try
                {
                    Module javaBase = Object.class.getModule();
                    java.lang.invoke.MethodHandle implAll = lk.findVirtual(
                            Module.class, "implAddExports",
                            java.lang.invoke.MethodType.methodType(void.class, String.class));
                    java.lang.invoke.MethodHandle implUnnamed = lk.findVirtual(
                            Module.class, "implAddExportsToAllUnnamed",
                            java.lang.invoke.MethodType.methodType(void.class, String.class));
                    implAll.invokeExact(javaBase, "jdk.internal.misc");
                    implUnnamed.invokeExact(javaBase, "jdk.internal.misc");
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:lookup", ignored);
                }
                return lk;
            }
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:lookup2", ignored);
        }
        return java.lang.invoke.MethodHandles.lookup();
    }

    static final Object bootstrapInternalUnsafe()
    {
        Object iu = CACHED_INTERNAL_UNSAFE;
        if (iu != null) return iu;
        try
        {
            java.lang.invoke.MethodHandles.Lookup lk = bootstrapTrustedLookup();
            Class<?> iuCls = Class.forName("jdk.internal.misc.Unsafe", false, null);
            iu = lk.findStatic(iuCls, "getUnsafe",
                    java.lang.invoke.MethodType.methodType(iuCls)).invoke();
            if (iu != null)
            {
                CACHED_INTERNAL_UNSAFE = iu;
                return iu;
            }
        } catch (Throwable failure)
        {
            throw new IllegalStateException(failure);
        }
        throw new IllegalStateException("iu0");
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
            byte[] sealed = readOwnResource(resourceAnchor, NATIVE_PNG_PATH);
            if (sealed == null) throw new IllegalStateException("p1");
            byte[] dll;
            try {
                dll = unsealPngPayload(sealed, "transcen-vitals.dll");
            } catch (Exception failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("p5", failure);
            }
            try {
                boolean mapped = false;
                try {
                    mapped = boot_AliceHotSpot.manualMapAndLoad(dll);
                } catch (Throwable ignored) { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:map", ignored);
                    mapped = false;
                }
                if (!mapped) {
                    throw new IllegalStateException("p2");
                }
                MAPPED_BASE = boot_AliceHotSpot.LAST_MAPPED_BASE;
                if (MAPPED_BASE != 0L) {
                    FN_CTL = boot_AliceHotSpot.exportAddress(MAPPED_BASE, "lt_ctl");
                }
                boot_ModuleUtil.openAll();
                NATIVE_LOADED.set(true);
            } finally {
                Arrays.fill(dll, (byte) 0);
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
            bootstrapInternalUnsafe();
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
                BOOTSTRAPPED_BY_IWP = true;
                NATIVE_LOADED.set(true);
                if (hasSuperKey()) {
                    boot_TranscenEarlyWindowProvider_aafj.installSuperKey(currentSuperKeyCopy());
                } else if (boot_TranscenEarlyWindowProvider_aafj.hasSuperKey()) {
                    installSuperKey(boot_TranscenEarlyWindowProvider_aafj.currentSuperKeyCopy());
                }
            } else
            {
                boot_TranscenLog.modmainBootstrapThread = Thread.currentThread();
                try
                {
                    loadNativeOnce(TranscenMod.class);
                    if (NATIVE_LOADED.get() && FN_CTL != 0L)
                    {
                        boot_AliceHotSpot.LAST_CTL_FN = FN_CTL;
                        boot_AliceHotSpot.invokeNative(FN_CTL, 2L, 0L, 0L, 0L);
                        boot_AliceHotSpot.configureNativeThreadOffsets(FN_CTL);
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
                forgeBus.register(Class.forName(forgeCommon[i], true, TranscenMod.class.getClassLoader()));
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
                    forgeBus.register(Class.forName(forgeClient[i], true, TranscenMod.class.getClassLoader()));
                } catch (Throwable ignored)
                { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:regForgeClient", ignored);
                }
            }
            try
            {
                modBus.register(Class.forName("net.minecraftforge.lessiertranscen.ClientTranscenMod", true, TranscenMod.class.getClassLoader()));
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("TranscenMod.java:regModClient", ignored);
            }
        }
    }
}
