package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gtl.enhancedcore.client.renderer.ImpulseRenderer;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;

/** Original controller casing and overlays. The world model is drawn by GiantMachinePass. */
public final class NeutronStarInfinityRenderer extends WorkableCasingMachineRenderer {
    public NeutronStarInfinityRenderer() {
        super(new ResourceLocation("ae2", "block/mysterious_cube_core"),
                com.gregtechceu.gtceu.GTCEu.id("block/multiblock/fusion_reactor"));
    }

    @Override
    public void render(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(entity.getLevel() instanceof TrackedDummyWorld) || !ImpulseShell.enabled()
                || !(entity instanceof IMachineBlockEntity holder)
                || !(holder.getMetaMachine() instanceof InfinitySingularityCompressorMachine machine) || !machine.isFormed()) return;
        var placement = ImpulseShell.placement(machine);
        var delta = placement.origin().subtract(entity.getBlockPos());
        var basis = placement.basis().scale(-1, 1, -1);
        // LDLib stores the scene camera separately. The TESR pose only places the controller.
        var frame = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose())
                .translate(delta.getX() + .5f, delta.getY() + .5f, delta.getZ() + .5f).mul(basis);
        ImpulseRenderer.preview(frame, basis, RenderSystem.getProjectionMatrix(), partial);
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
    @Override public int getViewDistance() { return 768; }
}
