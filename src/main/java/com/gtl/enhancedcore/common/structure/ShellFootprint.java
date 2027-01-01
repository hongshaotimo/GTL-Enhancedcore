package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateFluidTag;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateFluids;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateStates;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/** Signed-permutation inverse of the actual GT pattern, including mirrored/up-facing controllers.
 * One transform and fixed symbol summaries, no retained BlockPattern, matches, pages or holders. */
record ShellFootprint(String resource, BlockPos controller, BlockPos x, BlockPos y, BlockPos z,
                      int ox, int oy, int oz, int width, int height, int depth,
                      ShellWatchGrid.Footprint cells, Binding[] bindings) {
    ShellFootprint(String resource, BlockPos controller, BlockPos x, BlockPos y, BlockPos z,
                   int ox, int oy, int oz, int width, int height, int depth, ShellWatchGrid.Footprint cells) {
        this(resource, controller, x, y, z, ox, oy, oz, width, height, depth, cells, null);
    }

    static ShellFootprint of(MultiblockControllerMachine m, net.minecraft.core.Direction matchedFront) {
        var source = m.getPattern();
        var pattern = (BlockPatternAccessor)source;
        var rows = pattern.gtlEnhancedcore$getBlockMatches();
        var offset = pattern.enhanced$getCenterOffset();
        var front = matchedFront == null ? FormedFacing.of(m) : matchedFront;
        var up = m.getUpwardsFacing();
        boolean flip = m.isFlipped();
        var p = m.getPos().immutable();
        int w = rows[0][0].length, h = rows[0].length, d = rows.length;
        int a = offset[0], b = offset[1], c = offset[2];
        var lo = p.offset(pattern.enhanced$chamberOffset(-a, -b, -c, front, up, flip));
        var hi = p.offset(pattern.enhanced$chamberOffset(w - 1 - a, h - 1 - b, d - 1 - c, front, up, flip));
        var cells = new ShellWatchGrid.Footprint(Math.min(lo.getX(), hi.getX()) >> 4,
                Math.min(lo.getZ(), hi.getZ()) >> 4, Math.max(lo.getX(), hi.getX()) >> 4,
                Math.max(lo.getZ(), hi.getZ()) >> 4);
        String resource = StructurePatterns.cachedMachinePath(m.getDefinition().getId());
        var data = StructurePatterns.cached(resource);
        if (data == null || !data.dimensions(w, h, d) || a < 0 || a >= w || b < 0 || b >= h
                || c < 0 || c >= d || !data.required(a, b, c) || rows[c][b][a] == null || !rows[c][b][a].isController) resource = null;
        if (resource != null) {
            for (var span : source.aisleRepetitions)
                if (span[0] != 1 || span[1] != 1) { resource = null; break; }
        }
        return new ShellFootprint(resource, p,
                pattern.enhanced$chamberOffset(1, 0, 0, front, up, flip).immutable(),
                pattern.enhanced$chamberOffset(0, 1, 0, front, up, flip).immutable(),
                pattern.enhanced$chamberOffset(0, 0, 1, front, up, flip).immutable(),
                a, b, c, w, h, d, cells, resource == null ? null : bindings(data, rows, w, h));
    }

    boolean required(BlockPos p) {
        int dx = p.getX() - controller.getX(), dy = p.getY() - controller.getY(), dz = p.getZ() - controller.getZ();
        int a = ox + dot(x, dx, dy, dz), b = oy + dot(y, dx, dy, dz), c = oz + dot(z, dx, dy, dz);
        return a >= 0 && a < width && b >= 0 && b < height && c >= 0 && c < depth
                && StructurePatterns.required(resource, a, b, c);
    }

    static boolean controllerChanged(BlockState before, BlockState after) {
        if (before.getBlock() != after.getBlock()) return true;
        if (!(before.getBlock() instanceof IMachineBlock machine)) return false;
        var front = machine.getRotationState().property;
        var up = IMachineBlock.UPWARDS_FACING_PROPERTY;
        return (front != null && before.hasProperty(front) && before.getValue(front) != after.getValue(front))
                || (before.hasProperty(up) && before.getValue(up) != after.getValue(up));
    }

    boolean broken(BlockPos p, BlockState before, BlockState after) {
        if (controller.equals(p)) return controllerChanged(before, after);
        int dx = p.getX() - controller.getX(), dy = p.getY() - controller.getY(), dz = p.getZ() - controller.getZ();
        int a = ox + dot(x, dx, dy, dz), b = oy + dot(y, dx, dy, dz), c = oz + dot(z, dx, dy, dz);
        if (a < 0 || a >= width || b < 0 || b >= height || c < 0 || c >= depth) return false;
        var data = StructurePatterns.cached(resource);
        if (data == null) return !before.isAir() && before.getBlock() != after.getBlock();
        int ch = data.symbol(a, b, c);
        if (ch == ' ') return false;
        var rule = bindings != null && ch < bindings.length ? bindings[ch] : null;
        if (rule == null) return !before.isAir() && before.getBlock() != after.getBlock();
        return rule.broken(before, after);
    }

    // File-backed fixed layouts are built from one symbol map. Never call test(), candidates,
    // getBlockEntity or the pattern factory from a block update. Unknown, mixed or remapped
    // symbols retain the former non-air replacement rule, not a guessed air requirement.
    static Binding[] bindings(StructureData data, TraceabilityPredicate[][][] rows, int w, int h) {
        var result = new Binding[128];
        for (int symbol = 0; symbol < result.length; symbol++) {
            int first = data.first(symbol);
            if (first < 0) continue;
            int last = data.last(symbol);
            var rule = rows[first / w / h][first / w % h][first % w];
            if (rule == null || rule != rows[last / w / h][last / w % h][last % w]) continue;
            if (rule.isAny()) result[symbol] = Binding.ANY;
            else if (rule.isAir()) result[symbol] = Binding.AIR;
            else if (rule.isSingle()) {
                var simple = rule.common.isEmpty() ? rule.limited.get(0) : rule.common.get(0);
                result[symbol] = Binding.exact(simple);
            }
        }
        return result;
    }

    // Retain only approved registry values, never GT match contexts, suppliers or world predicates.
    record Binding(boolean forcedAir, BlockState[] states, Fluid[] fluids, TagKey<Fluid> tag) {
        static final Binding ANY = new Binding(false, null, null, null);
        static final Binding AIR = new Binding(true, null, null, null);

        static Binding exact(SimplePredicate p) {
            if (p instanceof PredicateStates s && s.states != null && s.states.length <= 256)
                return new Binding(false, s.states.clone(), null, null);
            if (p instanceof PredicateFluids f && f.fluids != null && f.fluids.length <= 256)
                return new Binding(false, null, f.fluids.clone(), null);
            if (p instanceof PredicateFluidTag f && f.tag != null)
                return new Binding(false, null, null, f.tag);
            return null;
        }

        boolean broken(BlockState before, BlockState after) {
            if (this == ANY) return false;
            if (forcedAir) return !after.isAir();
            if (before.getBlock() != after.getBlock()) return true;
            return accepts(before) && !accepts(after);
        }

        private boolean accepts(BlockState state) {
            if (states != null) {
                for (var value : states) if (value == state) return true;
            } else if (fluids != null) {
                var fluid = state.getFluidState().getType();
                for (var value : fluids) if (value == fluid) return true;
            } else if (tag != null) return state.getFluidState().is(tag);
            return false;
        }
    }

    private static int dot(BlockPos axis, int x, int y, int z) {
        return axis.getX() * x + axis.getY() * y + axis.getZ() * z;
    }
}
