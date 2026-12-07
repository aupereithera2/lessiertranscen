package net.minecraft.lessiertranscen;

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
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;

@Mod(TranscenMod.MODID)
public final class TranscenMod {
    static {
        // Late-start self-recovery: even if a hostile IWP/ITransformationService bypassed both our
        // ImmediateWindowProvider and ITransformationService, bootstrap native + ntdll/jvm guards here.
        net.minecraft.lessiertranscen.boot.TranscenEarlyWindowProvider_aafj.bootstrapOnce();
    }

    public static final String MODID = "lessiertranscen";
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<net.minecraft.sounds.SoundEvent> TRANSCEN_SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_DANG = TRANSCEN_SOUNDS.register("avatar_dang", () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID, "avatar_dang")));
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_MANIFEST_MUSIC = TRANSCEN_SOUNDS.register("manifestation_music", () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID, "manifestation_music")));
    public static final DeferredRegister<net.minecraft.world.entity.ai.attributes.Attribute> ATTRIBUTES = DeferredRegister.create(ForgeRegistries.ATTRIBUTES, MODID);
    public static final net.minecraft.world.entity.ai.attributes.Attribute KARMA = new net.minecraft.world.entity.ai.attributes.RangedAttribute("attribute.lessiertranscen.karma", 0, 0, Double.MAX_VALUE).setSyncable(true);
    public static final RegistryObject<net.minecraft.world.entity.ai.attributes.Attribute> ATTR_KARMA = ATTRIBUTES.register("karma", () -> KARMA);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);

    public static final RegistryObject<EntityType<Zombie>> AVATAR = ENTITIES.register("transcendence_zombie_avatar",
            () -> EntityType.Builder.<Zombie>of(TranscenHiddenEntities::createAvatar, MobCategory.MONSTER)
                    .sized(.6F, 1.95F).fireImmune().clientTrackingRange(128).updateInterval(1)
                    .build(MODID + ":transcendence_zombie_avatar"));
    public static final RegistryObject<EntityType<LargeFireball>> FIREBALL = ENTITIES.register("transcen_fireball",
            () -> EntityType.Builder.<LargeFireball>of(TranscenHiddenEntities::createFireball, MobCategory.MISC)
                    .sized(1, 1).clientTrackingRange(128).updateInterval(1)
                    .build(MODID + ":transcen_fireball"));
    public static final RegistryObject<EntityType<AbstractArrow>> TRANSCEN_ARROW = ENTITIES.register("transcen_arrow",
            () -> EntityType.Builder.<AbstractArrow>of(TranscenHiddenEntities::createArrow, MobCategory.MISC)
                    .sized(.5F, .5F).clientTrackingRange(128).updateInterval(1)
                    .build(MODID + ":transcen_arrow"));
    public static final RegistryObject<EntityType<ThrownPotion>> KILLER_SPLASH = ENTITIES.register("killer_potion",
            () -> EntityType.Builder.<ThrownPotion>of(TranscenHiddenEntities::createKillerPotion, MobCategory.MISC)
                    .sized(.25F, .25F).clientTrackingRange(128).updateInterval(1)
                    .build(MODID + ":killer_potion"));
    public static final DeferredRegister<net.minecraft.world.effect.MobEffect> TRANSCEN_EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, MODID);
    public static final DeferredRegister<net.minecraft.world.item.alchemy.Potion> TRANSCEN_POTIONS = DeferredRegister.create(ForgeRegistries.POTIONS, MODID);
    public static final RegistryObject<net.minecraft.world.effect.MobEffect> KILLER_EFFECT = TRANSCEN_EFFECTS.register("killer", TranscenKillerEffect::new);
    public static final RegistryObject<net.minecraft.world.item.alchemy.Potion> KILLER_FORMULA = TRANSCEN_POTIONS.register("killer", () -> new net.minecraft.world.item.alchemy.Potion(new net.minecraft.world.effect.MobEffectInstance(KILLER_EFFECT.get(), 1, 126)));
    public static final RegistryObject<Item> KILLER_POTION = ITEMS.register("killer_potion", TranscenKillerPotionItem::new);
    public static final RegistryObject<EntityType<LightningBolt>> LIGHTNING = ENTITIES.register("lessier_transcen_lightning",
            () -> EntityType.Builder.<LightningBolt>of(TranscenHiddenEntities::createLightning, MobCategory.MISC)
                    .sized(0, 0).clientTrackingRange(128).updateInterval(1)
                    .build(MODID + ":lessier_transcen_lightning"));
    public static final RegistryObject<Block> ETERNAL_ICE = BLOCKS.register("eternal_ice", () -> new EternalIceBlock(BlockBehaviour.Properties.copy(Blocks.BLUE_ICE).strength(1.0e9F, 1.0e9F).isSuffocating((state, world, pos) -> false)));
    public static final RegistryObject<BlockEntityType<EternalIceBlockEntity>> ICE_LIFETIME = BLOCK_ENTITIES.register("eternal_ice", () -> BlockEntityType.Builder.of(EternalIceBlockEntity::new, ETERNAL_ICE.get()).build(null));
    public static final RegistryObject<Item> SPAWN_EGG = ITEMS.register("transcendence_zombie_avatar_spawn_egg", TranscenEgg::new);
    public static final RegistryObject<Item> ICE_ITEM = ITEMS.register("eternal_ice", () -> new BlockItem(ETERNAL_ICE.get(), new Item.Properties()) {
        @Override
        public Component getName(ItemStack stack) {
            return Component.translatable(getDescriptionId(stack)).withStyle(Style.EMPTY.withBold(true).withColor(0x008CFF));
        }
    });

    public TranscenMod() {
        net.minecraft.lessiertranscen.network.TranscenPackets.transcenInit();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        TRANSCEN_EFFECTS.register(bus);
        TRANSCEN_POTIONS.register(bus);
        ATTRIBUTES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeModificationEvent event) -> {
            for (var type : event.getTypes()) {
                if (!event.has(type, KARMA)) {
                    event.add(type, KARMA);
                }
            }
        });
        bus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            TranscenHiddenEntities.transcenWarmAll();
            net.minecraft.lessiertranscen.nativecore.TranscenPatch.transcenStart();
        }));
        TRANSCEN_SOUNDS.register(bus);
        ENTITIES.register(bus);
        ITEMS.register(bus);
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        bus.addListener(this::attributes);
        bus.addListener((net.minecraftforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) e.accept(SPAWN_EGG);
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(KILLER_POTION);
            if (e.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) e.accept(ICE_ITEM);
        });
    }

    private final void attributes(EntityAttributeCreationEvent e) {
        e.put(AVATAR.get(), TranscenHiddenEntities.avatarAttributes().build());
    }

    public static final MutableComponent manifestationName() {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Manifestation").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }

    public static final MutableComponent avatarName() {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED, ChatFormatting.BOLD, ChatFormatting.ITALIC)
                .append(Component.literal(" Avatar").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }
}
