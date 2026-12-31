package com.gtl.enhancedcore.common.world.campus;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Seasonal scenery. Baked geometry only, with no item, loot, block entity or random ticks. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WinterGardenBlock extends Block {
    public enum Piece {
        BOUGH("cedar_bough", MapColor.PLANT, SoundType.GRASS, 0, 16, 16),
        DRIFT("cedar_drift", MapColor.SNOW, SoundType.SNOW, 0, 16, 4),
        BERRIES("cedar_berries", MapColor.PLANT, SoundType.GRASS, 0, 16, 14),
        LAMP("cedar_lantern", MapColor.GOLD, SoundType.LANTERN, 15, 12, 16),
        CHIME("cedar_chime", MapColor.GOLD, SoundType.METAL, 11, 10, 16),
        WREATH("cedar_wreath", MapColor.PLANT, SoundType.GRASS, 0, 16, 16),
        GARLAND("cedar_garland", MapColor.PLANT, SoundType.GRASS, 0, 16, 14),
        GARLAND_RISE("cedar_garland_rise", MapColor.PLANT, SoundType.GRASS, 0, 16, 16),
        STAR("cedar_star", MapColor.GOLD, SoundType.METAL, 14, 14, 16),
        LOGS("cedar_log_pile", MapColor.WOOD, SoundType.WOOD, 0, 16, 13),
        ICICLES("cedar_icicles", MapColor.ICE, SoundType.GLASS, 0, 16, 16);

        public final String id;
        private final MapColor map;
        private final SoundType sound;
        private final int light, width, height;

        Piece(String id, MapColor map, SoundType sound, int light, int width, int height) {
            this.id = id;
            this.map = map;
            this.sound = sound;
            this.light = light;
            this.width = width;
            this.height = height;
        }

        public ResourceLocation key() { return new ResourceLocation(GTLEnhancedcore.MOD_ID, id); }
        public WinterGardenBlock create() { return new WinterGardenBlock(this); }
    }

    private final VoxelShape outline;

    private WinterGardenBlock(Piece piece) {
        super(Properties.of().mapColor(piece.map).sound(piece.sound).strength(0.18F)
                .lightLevel(state -> piece.light).noLootTable().noOcclusion().noCollission()
                .pushReaction(PushReaction.DESTROY));
        int inset = (16 - piece.width) / 2;
        outline = Block.box(inset, 0, inset, 16-inset, piece.height, 16-inset);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.BLOCKS, registrar -> {
            for (Piece piece : Piece.values()) registrar.register(piece.key(), piece.create());
        });
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return outline;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Colors {
        private Colors() {}

        @SubscribeEvent
        public static void register(RegisterColorHandlersEvent.Block event) {
            event.register((state, level, pos, index) -> 0x517969, ForgeRegistries.BLOCKS.getValue(Piece.BOUGH.key()));
        }
    }
}
