package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.level.block.Block;

/** Existing deployed behavior: allow the fixed grid equivalents of the original hatches. */
final class FusionGridSockets {
    static Set<Block> withEquivalents(Collection<Block> original) {
        var result = new HashSet<>(original);
        if (GridEnergyHatches.enabled())
            for (Block block : original) result.add(GridEnergyHatches.replacementBlock(block));
        return Set.copyOf(result);
    }
    private FusionGridSockets() {}
}
