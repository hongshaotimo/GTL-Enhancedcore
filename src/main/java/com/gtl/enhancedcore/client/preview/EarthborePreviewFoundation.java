package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.common.structure.EarthboreSiteCondition;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/** TE-1 requires an existing piece of terrain that neither the blueprint nor the terminal places.
 * Supply that real block only while evaluating the otherwise unchanged native predicate in a JEI dummy.
 * Never add it to the page, material list, blueprint, terminal, or game world. */
final class EarthborePreviewFoundation implements AutoCloseable {
    private static final BlockInfo SAMPLE = new BlockInfo(Blocks.BEDROCK.defaultBlockState());
    private final TrackedDummyWorld world;
    private final BlockPos pos;
    private final BlockInfo before;
    private EarthborePreviewFoundation(TrackedDummyWorld world, BlockPos pos, BlockInfo before) {
        this.world = world; this.pos = pos; this.before = before;
    }
    static EarthborePreviewFoundation open(MultiblockState state, BlockPatternAccessor pattern, BlockPos controllerPos,
                                           Direction facing, Direction up, boolean mirrored) {
        if (!(state.getWorld() instanceof TrackedDummyWorld world)) return null;
        var controller = state.getController();
        if (controller == null || !EarthboreSiteCondition.ID.equals(controller.self().getDefinition().getId())) return null;
        var cells = pattern.gtlEnhancedcore$getBlockMatches();
        var c = pattern.enhanced$getCenterOffset();
        if (cells.length != 100 || cells[47].length != 131 || cells[47][0].length != 125
                || c.length < 5 || c[0] != 102 || c[1] != 2 || c[4] != 98
                || !EarthboreSiteCondition.isSite(cells[47][0][62])) return null;
        var pos = controllerPos.offset(pattern.enhanced$chamberOffset(-40, -2, -51, facing, up, mirrored));
        if (!world.getBlockState(pos).isAir()) return null; // existing real bedrock passes; other solids must fail
        var before = world.renderedBlocks.get(pos);
        world.addBlock(pos, SAMPLE);
        return new EarthborePreviewFoundation(world, pos, before);
    }
    @Override public void close() {
        if (before == null) world.removeBlock(pos);
        else world.addBlock(pos, before);
    }
}
