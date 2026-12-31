package com.gtl.enhancedcore.common.world.campus;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Baked landscape pieces shared by the harbor and canyon. No block entities or render ticks. */
public final class HarborGardenBlock extends Block implements SimpleWaterloggedBlock {
    public enum Piece {
        LAMP("quay_lantern", MapColor.GOLD, SoundType.LANTERN, 14, Block.box(2, 0, 2, 14, 16, 14)),
        REEF("coral_spray", MapColor.COLOR_PINK, SoundType.WET_GRASS, 0, Block.box(1, 0, 1, 15, 13, 15)),
        FLOWERS("hibiscus", MapColor.PLANT, SoundType.GRASS, 0, Block.box(1, 0, 1, 15, 13, 15)),
        PALM("palm_frond", MapColor.PLANT, SoundType.GRASS, 0, Block.box(0, 4, 0, 16, 13, 16)),
        TIP("palm_tip", MapColor.PLANT, SoundType.GRASS, 0, Block.box(0, 2, 0, 16, 14, 16)),
        SHOOTS("palm_shoots", MapColor.PLANT, SoundType.GRASS, 0, Block.box(0, 0, 0, 16, 14, 16)),
        BEND("palm_bend", MapColor.WOOD, SoundType.WOOD, 0, Block.box(0, 0, 0, 16, 16, 16)),
        FAN("palm_fan", MapColor.PLANT, SoundType.GRASS, 0, Block.box(0, 3, 0, 16, 13, 16)),
        AGAVE("canyon_agave", MapColor.PLANT, SoundType.GRASS, 0, Block.box(0, 0, 0, 16, 12, 16)),
        PEAR("canyon_pear", MapColor.PLANT, SoundType.GRASS, 0, Block.box(1, 0, 3, 15, 16, 13)),
        OCOTILLO("canyon_ocotillo", MapColor.COLOR_PINK, SoundType.GRASS, 0, Block.box(1, 0, 1, 15, 16, 15)),
        BEACON("canyon_lantern", MapColor.GOLD, SoundType.LANTERN, 15, Block.box(2, 0, 2, 14, 16, 14)),
        GEAR("canyon_gear", MapColor.GOLD, SoundType.METAL, 0, Block.box(0, 0, 7, 16, 16, 16)),
        DIAL("canyon_dial", MapColor.GOLD, SoundType.METAL, 9, Block.box(1, 1, 7, 15, 15, 16)),
        SUN("canyon_sun", MapColor.GOLD, SoundType.METAL, 13, Block.box(1, 1, 10, 15, 15, 16));

        public final String id;
        private final MapColor color;
        private final SoundType sound;
        private final int light;
        private final VoxelShape outline;

        Piece(String id, MapColor color, SoundType sound, int light, VoxelShape outline) {
            this.id = id;
            this.color = color;
            this.sound = sound;
            this.light = light;
            this.outline = outline;
        }

        public HarborGardenBlock block(Properties properties) {
            return new HarborGardenBlock(this, properties);
        }
    }

    private final VoxelShape[] outlines = new VoxelShape[4];

    private HarborGardenBlock(Piece piece, Properties properties) {
        super(properties.mapColor(piece.color).sound(piece.sound).strength(0.2F).lightLevel(state -> piece.light)
                .noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.DESTROY));
        // Wall-mounted pieces use the same quarter turns as their baked blockstates.
        var facing = Direction.NORTH;
        var shape = piece.outline;
        for (int i = 0; i < 4; i++) {
            outlines[facing.get2DDataValue()] = shape;
            var b = shape.bounds();
            shape = Shapes.box(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX);
            facing = facing.getClockWise();
        }
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(BlockStateProperties.WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return outlines[state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue()];
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }
}
