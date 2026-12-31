package com.gtl.enhancedcore.common.world.campus;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;

/** Permanent ornamental foliage. No growth, leaf-distance propagation or decay ticks. */
public final class MapleCanopyBlock extends HalfTransparentBlock {
    public static final String ID = "maple_canopy";
    private static final int[] FOLIAGE = {0xf03b24, 0xff7721, 0xffc923, 0xbe2420, 0xffaa21};
    private static final IntegerProperty SHADE = IntegerProperty.create("shade", 0, FOLIAGE.length - 1);

    public MapleCanopyBlock(Properties properties) {
        super(properties.strength(0.2F).sound(SoundType.GRASS).noOcclusion().noLootTable()
                .isSuffocating((s, world, pos) -> false).isViewBlocking((s, world, pos) -> false)
                .mapColor(state -> switch (state.getValue(SHADE)) {
                    case 0, 3 -> MapColor.COLOR_RED;
                    case 1 -> MapColor.COLOR_ORANGE;
                    default -> MapColor.COLOR_YELLOW;
                }));
        registerDefaultState(stateDefinition.any().setValue(SHADE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHADE);
    }

    static int color(BlockState state) {
        return FOLIAGE[state.getValue(SHADE)];
    }
}
