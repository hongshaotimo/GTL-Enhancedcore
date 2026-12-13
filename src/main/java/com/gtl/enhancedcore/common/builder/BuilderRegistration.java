package com.gtl.enhancedcore.common.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class BuilderRegistration {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, GTLEnhancedcore.MOD_ID);
    public static final RegistryObject<MenuType<BuilderMenu>> MENU = MENUS.register("multiblock_builder", () -> IForgeMenuType.create(BuilderMenu::new));
    public static BlockEntry<BuilderBlock> BLOCK;
    public static BlockEntityEntry<BuilderBlockEntity> ENTITY;

    private BuilderRegistration() {}

    public static void register(IEventBus bus) {
        MENUS.register(bus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, BuilderConfig.SPEC, "GTL-Enhancedcore/builder.toml");
        BLOCK = GTLEnhancedcore.REGISTRATE.block("multiblock_builder", BuilderBlock::new)
                .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_BLUE).strength(5, 6).sound(SoundType.METAL).requiresCorrectToolForDrops())
                .blockstate(NonNullBiConsumer.noop())
                .item().model(NonNullBiConsumer.noop()).build()
                .register();
        ENTITY = GTLEnhancedcore.REGISTRATE.blockEntity("multiblock_builder", BuilderBlockEntity::new)
                .validBlocks(BLOCK).register();
        bus.addListener((net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTab() == GTLEnhancedcore.MAIN_TAB.get()) event.accept(BLOCK.asStack());
        });
    }
}
