package com.gtl.enhancedcore.common.world.campus;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlannedCampus;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One server-side search, scoped to the selected slot. Never writes blocks or changes flight permissions. */
final class CampusLanding {
    private static final int[] DISTANCES = {2, 3, 1, 4, 5, 6};
    private static final int[] MARKER_DISTANCES = {3, 2, 1, 4, 5, 6};
    private static final int[] SIDES = {0, -1, 1, -2, 2, -3, 3};
    private static final int[] HEIGHTS = {-1, 0, -2, 1, -3, 2};
    private final ServerLevel level;
    private final ServerPlayer player;
    private final PlotSettings settings;
    private final CampusPlanAccess.Plan plan;
    private final CampusPlanAccess.Target target;
    private final PlannedCampus.Plot plot;
    private final BlockPos controller;
    private final int ground;

    record Spot(BlockPos feet, BlockPos controller, Direction front, boolean hover) {
        float yaw(ServerPlayer player) {
            if (controller == null) return player.getYRot();
            return (float) Math.toDegrees(Math.atan2(feet.getX() - controller.getX(), controller.getZ() - feet.getZ()));
        }

        float pitch(ServerPlayer player) {
            if (controller == null) return player.getXRot();
            double horizontal = Math.hypot(controller.getX() - feet.getX(), controller.getZ() - feet.getZ());
            return (float) Math.toDegrees(Math.atan2(feet.getY() + player.getEyeHeight() - aim(player.serverLevel(), controller).y, horizontal));
        }
    }

    CampusLanding(ServerLevel level, ServerPlayer player, PlotSettings settings,
                  CampusPlanAccess.Plan plan, CampusPlanAccess.Target target) {
        this.level = level;
        this.player = player;
        this.settings = settings;
        this.plan = plan;
        this.target = target;
        plot = target.plot();
        ground = settings.surfaceY() + 1;
        controller = plot == null ? null : new BlockPos(plot.controllerX(), settings.surfaceY() + plot.controllerY(), plot.controllerZ());
    }

    Spot find() {
        if (plot == null) return forecourt();
        load(controller);
        Direction front = facing();
        Spot obscured = null;
        // Leave the floating name clear of Jade, but keep both the marker and the built controller in reach.
        int[] distances = level.getBlockState(controller).is(CampusDeviceBlocks.VIRTUAL_MARKER.get()) ? MARKER_DISTANCES : DISTANCES;
        for (int side : SIDES) for (int forward : distances) {
            BlockPos column = controller.relative(front, forward).relative(front.getClockWise(), side);
            load(column);
            for (int dy : HEIGHTS) {
                BlockPos at = column.above(dy);
                if (at.getY() < ground || !safe(at, false)) continue;
                Spot spot = new Spot(at, controller, front, false);
                if (visible(at)) return spot;
                if (obscured == null) obscured = spot;
            }
            if (player.getAbilities().mayfly) {
                for (int dy : HEIGHTS) {
                    BlockPos at = column.above(dy);
                    if (at.getY() >= ground && safe(at, true) && visible(at)) return new Spot(at, controller, front, true);
                }
            }
        }
        if (obscured != null) return obscured;
        // Tall controllers can have a real catwalk or a raised plinth far above surfaceY.
        Spot below = belowController(front);
        return below == null ? shore(front) : below;
    }

    boolean stillSafe(Spot spot) {
        return (controller == null || level.hasChunkAt(controller) && facing() == spot.front())
                && safe(spot.feet(), spot.hover());
    }

    private Direction facing() {
        var machine = MetaMachine.getMachine(level, controller);
        if (machine != null) {
            Direction actual = machine instanceof FormedFacing formed ? formed.enhancedcore$matchedFront() : null;
            if (actual == null && machine.hasFrontFacing()) actual = machine.getFrontFacing();
            if (actual != null && actual.getAxis().isHorizontal()) return actual;
        }
        // The authored direction survives replacement/removal of the ghost and retains per-copy rotation.
        var marker = FileCampus.of(settings.campusPresetId()).primary(plot);
        Direction planned = Direction.byName(marker.frontFacing());
        if (planned != null && planned.getAxis().isHorizontal()) return planned;
        Direction up = Direction.byName(marker.upwardsFacing());
        return up != null && up.getAxis().isHorizontal() ? up : Direction.NORTH;
    }

    private static Vec3 aim(ServerLevel level, BlockPos controller) {
        // The selectable part of a virtual marker only occupies the bottom quarter of its block.
        return level.getBlockState(controller).is(CampusDeviceBlocks.VIRTUAL_MARKER.get())
                ? Vec3.atBottomCenterOf(controller).add(0, .125, 0) : controller.getCenter();
    }

    private boolean visible(BlockPos feet) {
        var eye = Vec3.atBottomCenterOf(feet).add(0, player.getEyeHeight(), 0);
        var hit = level.clip(new ClipContext(eye, aim(level, controller),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(controller);
    }

    private Spot belowController(Direction front) {
        BlockPos best = null;
        for (int side : SIDES) for (int forward : DISTANCES) {
            BlockPos column = controller.relative(front, forward).relative(front.getClockWise(), side);
            var support = new BlockPos.MutableBlockPos();
            int bottom = best == null ? ground : best.getY() + 1;
            for (int y = controller.getY() - 4; y >= bottom; y--) {
                support.set(column.getX(), y - 1, column.getZ());
                if (level.getBlockState(support).isAir()) continue;
                BlockPos feet = support.above();
                if (safe(feet, false)) {
                    best = feet;
                    break;
                }
            }
        }
        return best == null ? null : new Spot(best, controller, front, false);
    }

    private Spot shore(Direction front) {
        // A suspended machine can span hundreds of water columns. Locate the bank in the immutable
        // terrain first, then validate the actual blocks there. Do not generate a line of chunks.
        var campus = FileCampus.of(settings.campusPresetId());
        BlockPos start = new BlockPos(controller.getX(), ground, controller.getZ());
        int edge = switch (front) {
            case NORTH -> controller.getZ() - plot.z();
            case SOUTH -> plot.maxZ() - controller.getZ();
            case WEST -> controller.getX() - plot.x();
            case EAST -> plot.maxX() - controller.getX();
            default -> throw new IllegalStateException("Vertical approach");
        };
        for (int distance = 1; distance <= edge + 16; distance++) {
            BlockPos at = start.relative(front, distance);
            if (!plan.bounds().contains(at.getX(), at.getZ())) break;
            // Quays stand above the waterline. Air at deck height can hide water, ice or
            // submerged vegetation. Only firm, dry land at deck height starts a bank.
            String surface = campus.surfaceBlock(settings, at.getX(), at.getZ());
            if (surface == null || surface.equals("minecraft:air") || surface.equals("minecraft:water")
                    || surface.startsWith("minecraft:water[") || surface.contains("waterlogged=true")) continue;
            if (distance == 1) return null;
            for (int step = 0; step <= 5; step++) for (int side : SIDES) {
                BlockPos column = at.relative(front, step).relative(front.getClockWise(), side);
                load(column);
                for (int dy = 0; dy <= 3; dy++) {
                    BlockPos feet = column.above(dy);
                    if (safe(feet, false)) return new Spot(feet, controller, front, false);
                }
            }
            break;
        }
        return null;
    }

    private Spot forecourt() {
        BlockPos origin = new BlockPos(target.arrivalX(), ground, target.arrivalZ());
        load(origin);
        for (int r = 0; r <= 8; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
            BlockPos at = origin.offset(x, 0, z);
            if ((at.getX() >> 4) != (origin.getX() >> 4) || (at.getZ() >> 4) != (origin.getZ() >> 4)) continue;
            if (safe(at, false)) return new Spot(at, null, null, false);
        }
        return null;
    }

    private void load(BlockPos pos) {
        if (!level.hasChunkAt(pos)) level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, true);
    }

    private boolean safe(BlockPos feet, boolean hover) {
        if (feet.getY() <= level.getMinBuildHeight() || hover && !player.getAbilities().mayfly) return false;
        var box = player.getDimensions(Pose.STANDING).makeBoundingBox(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        var border = level.getWorldBorder();
        if (box.maxY > level.getMaxBuildHeight() || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) return false;
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - 1.0E-7); x++)
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - 1.0E-7); z++) {
                BlockPos support = new BlockPos(x, feet.getY() - 1, z);
                if (!level.hasChunkAt(support) || !plan.bounds().contains(x, z)) return false;
                BlockState floor = level.getBlockState(support);
                if ((!hover && !floor.isFaceSturdy(level, support, Direction.UP)) || !floor.getFluidState().isEmpty() || hazard(floor)) return false;
                for (int y = feet.getY(); y <= Mth.floor(box.maxY - 1.0E-7); y++) {
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    if (!state.getFluidState().isEmpty() || hazard(state)) return false;
                }
                if (plot == null || !plot.contains(x, z))
                    for (var other : plan.plots()) if (other != plot && other.contains(x, z)) return false;
            }
        return level.noCollision(player, box);
    }

    private static boolean hazard(BlockState state) {
        return state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.END_PORTAL) || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_GATEWAY);
    }
}
