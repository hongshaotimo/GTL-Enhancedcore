// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class Te1Placement {
    private Te1Placement() {
    }

    public static Placement at(MultiblockControllerMachine m, Direction front, Direction upwards, boolean flipped) {
        BlockPatternAccessor pattern = (BlockPatternAccessor)m.getPattern();
        return new Placement(
            m.getPos().offset(pattern.enhanced$chamberOffset(-40, -2, -51, front, upwards, flipped)),
            pattern.enhanced$chamberOffset(1, 0, 0, front, upwards, flipped),
            pattern.enhanced$chamberOffset(0, 1, 0, front, upwards, flipped),
            pattern.enhanced$chamberOffset(0, 0, 1, front, upwards, flipped)
        );
    }

    public static Placement at(BlockPos controller, Direction front, Direction upwards, boolean flipped) {
        if (front.getAxis().isHorizontal() && (upwards == Direction.UP || upwards == Direction.NORTH)) {
            BlockPos left = new BlockPos(front.getCounterClockWise().getNormal());
            BlockPos z = new BlockPos(front.getNormal());
            BlockPos y = new BlockPos(Direction.UP.getNormal());
            BlockPos x = flipped ? left.multiply(-1) : left;
            return new Placement(controller.offset(x.multiply(-40)).offset(y.multiply(-2)).offset(z.multiply(-51)), x, y, z);
        } else {
            throw new IllegalArgumentException("Use the native TE-1 machine transform for nonupright fixtures");
        }
    }

    public static BlockPos bedrock(MultiblockControllerMachine m) {
        return at(m, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped()).origin();
    }

    public static BlockPos bedrock(BlockPos controller, Direction front, Direction upwards, boolean flipped) {
        return at(controller, front, upwards, flipped).origin();
    }
}
