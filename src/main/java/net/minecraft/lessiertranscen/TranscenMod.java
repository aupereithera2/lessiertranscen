package net.minecraft.lessiertranscen;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.lessiertranscen.block.EternalIceBlock;
import net.minecraft.lessiertranscen.block.EternalIceBlockEntity;
import net.minecraft.lessiertranscen.entity.*;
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
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;

@Mod(TranscenMod.MODID)
public final class TranscenMod
{
    static
    {
        // Late-start self-recovery: even if a hostile IWP/ITransformationService bypassed both our
        // ImmediateWindowProvider and ITransformationService, bootstrap native + ntdll/jvm guards here.
        net.minecraft.lessiertranscen.boot.TranscenEarlyWindowProvider_aafj.bootstrapOnce();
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
        net.minecraft.lessiertranscen.network.NetworkPackets.transcenInit();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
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
                        net.minecraft.lessiertranscen.nativecore.TranscenPatch.transcenStart();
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

    public static final MutableComponent manifestationName()
    {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Manifestation").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }

    public static final MutableComponent avatarName()
    {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Avatar").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }
}
