package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Original controller casing and overlays. The world model is drawn by GiantMachinePass. */
public final class NeutronStarInfinityRenderer extends WorkableCasingMachineRenderer {
    public NeutronStarInfinityRenderer() {
        super(new ResourceLocation("ae2", "block/mysterious_cube_core"),
                com.gregtechceu.gtceu.GTCEu.id("block/multiblock/fusion_reactor"));
    }

    static double[] toActualRelativeOffset(BlockPattern pattern, double x, double y, double z,
                                                  Direction facing, Direction upwardsFacing,
                                                  boolean isFlipped) {
        double[] local = { x, y, z };
        double[] world = new double[3];
        RelativeDirection[] structureDir = pattern.structureDir;

        if (facing == Direction.UP || facing == Direction.DOWN) {
            Direction actualUp = facing == Direction.DOWN ? upwardsFacing : upwardsFacing.getOpposite();
            for (int i = 0; i < 3; i++) {
                setAxis(world, structureDir[i].getActualFacing(actualUp), local[i]);
            }
            int xOffset = upwardsFacing.getStepX();
            int zOffset = upwardsFacing.getStepZ();
            if (xOffset == 0) {
                double tmp = world[2];
                world[2] = zOffset > 0 ? world[1] : -world[1];
                world[1] = zOffset > 0 ? -tmp : tmp;
            } else {
                double tmp = world[0];
                world[0] = xOffset > 0 ? world[1] : -world[1];
                world[1] = xOffset > 0 ? -tmp : tmp;
            }
            if (isFlipped) {
                if (upwardsFacing == Direction.NORTH || upwardsFacing == Direction.SOUTH) {
                    world[0] = -world[0];
                } else {
                    world[2] = -world[2];
                }
            }
        } else {
            for (int i = 0; i < 3; i++) {
                setAxis(world, structureDir[i].getActualFacing(facing), local[i]);
            }
            if (upwardsFacing == Direction.WEST || upwardsFacing == Direction.EAST) {
                int xOffset = upwardsFacing == Direction.EAST
                        ? facing.getClockWise().getStepX()
                        : facing.getClockWise().getOpposite().getStepX();
                int zOffset = upwardsFacing == Direction.EAST
                        ? facing.getClockWise().getStepZ()
                        : facing.getClockWise().getOpposite().getStepZ();
                if (xOffset == 0) {
                    double tmp = world[2];
                    world[2] = zOffset > 0 ? -world[1] : world[1];
                    world[1] = zOffset > 0 ? tmp : -tmp;
                } else {
                    double tmp = world[0];
                    world[0] = xOffset > 0 ? -world[1] : world[1];
                    world[1] = xOffset > 0 ? tmp : -tmp;
                }
            } else if (upwardsFacing == Direction.SOUTH) {
                world[1] = -world[1];
                if (facing.getStepX() == 0) {
                    world[0] = -world[0];
                } else {
                    world[2] = -world[2];
                }
            }
            if (isFlipped) {
                if (upwardsFacing == Direction.NORTH || upwardsFacing == Direction.SOUTH) {
                    if (facing == Direction.NORTH || facing == Direction.SOUTH) {
                        world[0] = -world[0];
                    } else {
                        world[2] = -world[2];
                    }
                } else {
                    world[1] = -world[1];
                }
            }
        }
        return world;
    }

    private static void setAxis(double[] result, Direction direction, double value) {
        switch (direction) {
            case UP -> result[1] = value;
            case DOWN -> result[1] = -value;
            case WEST -> result[0] = -value;
            case EAST -> result[0] = value;
            case NORTH -> result[2] = -value;
            case SOUTH -> result[2] = value;
        }
    }

    @Override public boolean hasTESR(BlockEntity entity) { return true; }
    @Override public boolean isGlobalRenderer(BlockEntity entity) { return true; }
    @Override public int getViewDistance() { return com.gtl.enhancedcore.client.renderer.MachineView.controllerDistance(320); }
}
