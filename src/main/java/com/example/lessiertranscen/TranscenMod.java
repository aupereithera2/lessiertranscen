package com.example.lessiertranscen;

import com.example.lessiertranscen.block.EternalIceBlock;
import com.example.lessiertranscen.entity.*;
import net.minecraft.network.chat.*;
import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.example.lessiertranscen.block.EternalIceBlockEntity;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;

@Mod(TranscenMod.MODID)
public final class TranscenMod {
    public static final String MODID = "lessiertranscen";
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<net.minecraft.sounds.SoundEvent> TRANSCEN_SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,MODID);
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_DANG=TRANSCEN_SOUNDS.register("avatar_dang",()->net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID,"avatar_dang")));
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> TRANSCEN_MANIFEST_MUSIC=TRANSCEN_SOUNDS.register("manifestation_music",()->net.minecraft.sounds.SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation(MODID,"manifestation_music")));
    public static final DeferredRegister<net.minecraft.world.entity.ai.attributes.Attribute> ATTRIBUTES=DeferredRegister.create(ForgeRegistries.ATTRIBUTES,MODID);
    public static final net.minecraft.world.entity.ai.attributes.Attribute KARMA=new net.minecraft.world.entity.ai.attributes.RangedAttribute("attribute.lessiertranscen.karma",0,0,Double.MAX_VALUE).setSyncable(true);
    public static final RegistryObject<net.minecraft.world.entity.ai.attributes.Attribute> ATTR_KARMA=ATTRIBUTES.register("karma",()->KARMA);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,MODID);
    public static final RegistryObject<EntityType<TranscenZombieAvatar>> AVATAR = ENTITIES.register("transcendence_zombie_avatar",
            () -> EntityType.Builder.of(TranscenZombieAvatar::new, MobCategory.MONSTER).sized(.6F,1.95F).fireImmune().clientTrackingRange(128).updateInterval(1).build(MODID+":transcendence_zombie_avatar"));
    public static final RegistryObject<EntityType<TranscenFireball>> FIREBALL = ENTITIES.register("transcen_fireball",
            () -> EntityType.Builder.<TranscenFireball>of(TranscenFireball::new,MobCategory.MISC).sized(1,1).clientTrackingRange(128).updateInterval(1).build(MODID+":transcen_fireball"));
    public static final RegistryObject<EntityType<TranscenArrow>> TRANSCEN_ARROW=ENTITIES.register("transcen_arrow",()->EntityType.Builder.<TranscenArrow>of(TranscenArrow::new,MobCategory.MISC).sized(.5F,.5F).clientTrackingRange(128).updateInterval(1).build(MODID+":transcen_arrow"));
    public static final RegistryObject<EntityType<TranscenKillerPotion>> KILLER_SPLASH=ENTITIES.register("killer_potion",()->EntityType.Builder.<TranscenKillerPotion>of(TranscenKillerPotion::new,MobCategory.MISC).sized(.25F,.25F).clientTrackingRange(128).updateInterval(1).build(MODID+":killer_potion"));
    public static final DeferredRegister<net.minecraft.world.effect.MobEffect> TRANSCEN_EFFECTS=DeferredRegister.create(ForgeRegistries.MOB_EFFECTS,MODID);
    public static final DeferredRegister<net.minecraft.world.item.alchemy.Potion> TRANSCEN_POTIONS=DeferredRegister.create(ForgeRegistries.POTIONS,MODID);
    public static final RegistryObject<net.minecraft.world.effect.MobEffect> KILLER_EFFECT=TRANSCEN_EFFECTS.register("killer",TranscenKillerEffect::new);
    public static final RegistryObject<net.minecraft.world.item.alchemy.Potion> KILLER_FORMULA=TRANSCEN_POTIONS.register("killer",()->new net.minecraft.world.item.alchemy.Potion(new net.minecraft.world.effect.MobEffectInstance(KILLER_EFFECT.get(),1,126)));
    public static final RegistryObject<Item> KILLER_POTION=ITEMS.register("killer_potion",TranscenKillerPotionItem::new);
    public static final RegistryObject<EntityType<LessierTranscenLightning>> LIGHTNING = ENTITIES.register("lessier_transcen_lightning",
            () -> EntityType.Builder.of(LessierTranscenLightning::new,MobCategory.MISC).sized(0,0).clientTrackingRange(128).updateInterval(1).build(MODID+":lessier_transcen_lightning"));
    public static final RegistryObject<Block> ETERNAL_ICE = BLOCKS.register("eternal_ice", () -> new EternalIceBlock(BlockBehaviour.Properties.copy(Blocks.BLUE_ICE).strength(1.0e9F,1.0e9F).isSuffocating((state,world,pos)->false)));
    public static final RegistryObject<BlockEntityType<EternalIceBlockEntity>> ICE_LIFETIME=BLOCK_ENTITIES.register("eternal_ice",()->BlockEntityType.Builder.of(EternalIceBlockEntity::new,ETERNAL_ICE.get()).build(null));
    // The original egg is purple 9120738 / red 14822266; reverse the two layers.
    public static final RegistryObject<Item> SPAWN_EGG = ITEMS.register("transcendence_zombie_avatar_spawn_egg",
            TranscenEgg::new);
    public static final RegistryObject<Item> ICE_ITEM = ITEMS.register("eternal_ice", () -> new BlockItem(ETERNAL_ICE.get(),new Item.Properties()));
    public TranscenMod() {
        com.example.lessiertranscen.network.TranscenPackets.transcenInit();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        TRANSCEN_EFFECTS.register(bus);TRANSCEN_POTIONS.register(bus);ATTRIBUTES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeModificationEvent event)->{for(var type:event.getTypes())if(!event.has(type,KARMA))event.add(type,KARMA);});
        bus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event)->event.enqueueWork(com.example.lessiertranscen.nativecore.TranscenWeave::transcenStart));
        TRANSCEN_SOUNDS.register(bus);ENTITIES.register(bus); ITEMS.register(bus); BLOCKS.register(bus);BLOCK_ENTITIES.register(bus);
        bus.addListener(this::attributes);
        bus.addListener((net.minecraftforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if(e.getTabKey()==CreativeModeTabs.SPAWN_EGGS) e.accept(SPAWN_EGG);
            if(e.getTabKey()==CreativeModeTabs.COMBAT)e.accept(KILLER_POTION);
            if(e.getTabKey()==CreativeModeTabs.BUILDING_BLOCKS) e.accept(ICE_ITEM);
        });
    }
    private void attributes(EntityAttributeCreationEvent e) { e.put(AVATAR.get(),TranscenZombieAvatar.transcenAttributes().build()); }
    public static MutableComponent manifestationName(){return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD,ChatFormatting.ITALIC).append(Component.literal(" Manifestation").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));}
    public static MutableComponent avatarName() {
        return Component.literal("TRANSCENDENCE ZOMBIE").withStyle(ChatFormatting.RED,ChatFormatting.BOLD,ChatFormatting.ITALIC)
                .append(Component.literal(" Avatar").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(false).withItalic(false)));
    }
}
