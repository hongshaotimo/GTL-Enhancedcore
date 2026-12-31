package com.gtl.enhancedcore.common.world.campus;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** Static, chunk-baked instruments and garden ornaments for the Star Vault. */
public final class StarGardenBlock extends Block {
    public enum Piece {
        ARMILLARY("vault_armillary", SoundType.METAL, 10, 15),
        TELESCOPE("vault_refractor", SoundType.METAL, 0, 15),
        LAMP("vault_lamp", SoundType.LANTERN, 15, 16),
        STAR("vault_pendant", SoundType.LANTERN, 14, 16),
        LILY("vault_starlily", SoundType.GRASS, 2, 11),
        IRIS("vault_iris", SoundType.GRASS, 0, 15),
        WISTERIA("vault_wisteria", SoundType.GRASS, 0, 16),
        CLUSTER("vault_geode", SoundType.AMETHYST, 9, 14);

        public final String id;
        private final SoundType sound;
        private final int light;
        private final int height;

        Piece(String id, SoundType sound, int light, int height) {
            this.id = id;
            this.sound = sound;
            this.light = light;
            this.height = height;
        }

        public StarGardenBlock block(Properties properties) {
            return new StarGardenBlock(this, properties);
        }
    }

    private final VoxelShape outline;

    private StarGardenBlock(Piece piece, Properties properties) {
        super(properties.mapColor(piece.sound == SoundType.GRASS ? MapColor.PLANT : MapColor.GOLD)
                .sound(piece.sound).strength(0.2F).lightLevel(state -> piece.light)
                .noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.DESTROY));
        outline = Block.box(1, 0, 1, 15, piece.height, 15);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return outline;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }
}
