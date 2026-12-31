package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.config.ForeignStructureBoundary;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/** Additional service positions. Never duplicate an ability, its limit or its preview counter. */
public final class PanelPortLayouts {
    private static final String ROOT = "/data/gtl_enhancedcore/panel_ports/";
    private static final Map<ResourceLocation, Plan> PLANS = load();

    private PanelPortLayouts() {}

    private record Plan(int[] size, int[] anchor, int[][] samples, List<String> casings, int sites) {}

    private static InputStream open(String name) throws IOException {
        var stream = PanelPortLayouts.class.getResourceAsStream(ROOT + name);
        if (stream == null) throw new IOException("Missing panel layout " + name);
        return stream;
    }

    private static Map<ResourceLocation, Plan> load() {
        try (var reader = new InputStreamReader(open("layouts.json"), StandardCharsets.UTF_8)) {
            Map<String, Plan> plans = new Gson().fromJson(reader, new TypeToken<Map<String, Plan>>() {}.getType());
            var result = new HashMap<ResourceLocation, Plan>();
            plans.forEach((id, plan) -> result.put(new ResourceLocation(id), plan));
            return Map.copyOf(result);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public record Binding(Supplier<BlockPattern> source, Supplier<BlockPattern> decorated) {}

    public static boolean applies(ResourceLocation id) {
        return PLANS.containsKey(id) && ForeignStructureBoundary.allow(id);
    }

    public static Binding bind(ResourceLocation id, Supplier<BlockPattern> source) {
        var layout = PLANS.get(id);
        Supplier<BlockPattern> attached = Suppliers.memoize(() -> expand(id, layout, source.get()));
        // Reading an addon's original factory must never return our remapped geometry.
        return new Binding(source, StructurePatterns.inheritReplacement(source,
                () -> GtlMegastructurePatterns.resolvingOriginalFactory() ? source.get() : attached.get()));
    }

    private static BitSet readMask(ResourceLocation id, int count, int volume) {
        try (var input = new GZIPInputStream(open(id.toString().replace(':', '_') + ".mask.gz"))) {
            int bytes = (volume + 7) / 8;
            var data = input.readNBytes(bytes + 1);
            var mask = BitSet.valueOf(data);
            if (data.length != bytes || mask.length() > volume || mask.cardinality() != count) {
                throw new IOException("Invalid panel mask for " + id);
            }
            return mask;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void collect(List<SimplePredicate> from, List<SimplePredicate> into) {
        for (var rule : from) {
            if (rule.candidates == null || rule.minLayerCount != -1 || rule.maxLayerCount != -1) continue;
            var items = rule.candidates.get();
            if (items == null || items.length == 0) continue;
            boolean parts = true;
            for (var info : items) {
                if (info == null || !(info.getBlockState().getBlock() instanceof IMachineBlock block)
                        || block.getDefinition() instanceof MultiblockMachineDefinition) {
                    parts = false;
                    break;
                }
            }
            if (parts && into.stream().noneMatch(existing -> existing == rule)) into.add(rule);
        }
    }

    private static BlockPattern expand(ResourceLocation id, Plan plan, BlockPattern source) {
        var access = (BlockPatternAccessor) source;
        var cells = access.gtlEnhancedcore$getBlockMatches();
        int w = cells[0][0].length, h = cells[0].length, depth = cells.length;
        if (!Arrays.equals(plan.size, new int[]{w, h, depth})
                || !Arrays.equals(plan.anchor, Arrays.copyOf(access.enhanced$getCenterOffset(), 3))) return source;
        var abilities = new TraceabilityPredicate();
        for (int[] sample : plan.samples) {
            var donor = cells[sample[2]][sample[1]][sample[0]];
            if (donor.isController || donor.isAny() || donor.isAir()) return source;
            int start = abilities.common.size() + abilities.limited.size();
            collect(donor.common, abilities.common);
            collect(donor.limited, abilities.limited);
            if (start == abilities.common.size() + abilities.limited.size()) return source;
        }
        // The optional service-panel overlay must not copy the EIC thread socket onto 1,009
        // reinforced panels. Keep the other panel abilities and the single original X-bank quota.
        if(EicV1Structure.ID.equals(id)) {
            java.util.function.Predicate<SimplePredicate> threadRule=rule->rule.candidates!=null &&
                    java.util.Arrays.stream(rule.candidates.get()).anyMatch(i->i!=null &&
                    com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine.THREAD_HATCH.isApplicable(i.getBlockState().getBlock()));
            abilities.common.removeIf(threadRule);
            abilities.limited.removeIf(threadRule);
        }
        var bits = readMask(id, plan.sites, w * h * depth);
        var cache = new IdentityHashMap<TraceabilityPredicate, Slot>();
        var copy = cells.clone();
        // Copy only affected rows. The original may have many aliases of each row.
        for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
            int x = i % w, y = i / w % h, z = i / (w * h);
            var current = cells[z][y][x];
            var slot = cache.get(current);
            if (slot == null) {
                var material = material(current, plan);
                if (material == null) return source; // different revision or optional upstream replacement
                slot = new Slot(current, abilities, material);
                cache.put(current, slot);
            }
            if (copy[z] == cells[z]) copy[z] = cells[z].clone();
            if (copy[z][y] == cells[z][y]) copy[z][y] = cells[z][y].clone();
            copy[z][y][x] = slot;
        }
        return ResourcePatternRows.rebuild(source, copy);
    }

    private static BlockState material(TraceabilityPredicate trace, Plan plan) {
        if (trace.isController || trace.isAny() || trace.isAir()
                || trace.common.size() + trace.limited.size() != 1) return null;
        var rule = (trace.common.isEmpty() ? trace.limited : trace.common).get(0);
        if (rule.candidates == null || rule.maxCount != -1 || rule.minLayerCount != -1
                || rule.maxLayerCount != -1) return null;
        var options = rule.candidates.get();
        if (options == null || options.length != 1 || options[0] == null) return null;
        var state = options[0].getBlockState();
        var block = state.getBlock();
        if (block instanceof IMachineBlock || !plan.casings.contains(String.valueOf(ForgeRegistries.BLOCKS.getKey(block)))) {
            return null;
        }
        return state;
    }

    private static final class Slot extends TraceabilityPredicate implements Supplier<BlockState> {
        private final TraceabilityPredicate original;
        private final BlockState material;

        Slot(TraceabilityPredicate source, TraceabilityPredicate abilities, BlockState material) {
            super(source);
            original = source;
            this.material = material;
            common.addAll(abilities.common);
            limited.addAll(abilities.limited);
        }

        @Override
        public BlockState get() {
            return material;
        }

        @Override
        public boolean test(MultiblockState state) {
            // Ordinary casings keep their original fast path and any minimum-shell counter.
            return state.getBlockState().is(material.getBlock()) ? original.test(state) : super.test(state);
        }
    }

    private static int project(BlockPos delta, BlockPos axis) {
        return delta.getX() * axis.getX() + delta.getY() * axis.getY() + delta.getZ() * axis.getZ();
    }

    /** Transform a formed part back into the active pattern, including mirrored and vertical layouts. */
    static Supplier<BlockState> materialAt(IMultiController controller, IMultiPart part) {
        if (!(controller.self() instanceof MultiblockControllerMachine machine)
                || !PLANS.containsKey(machine.getDefinition().getId())) return null;
        var pattern = machine.getPattern();
        if (pattern == null) return null;
        var access = (BlockPatternAccessor) pattern;
        var front = machine.getFrontFacing();
        var up = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        var delta = part.self().getPos().subtract(machine.getPos());
        var anchor = access.enhanced$getCenterOffset();
        int x = anchor[0] + project(delta, access.enhanced$chamberOffset(1, 0, 0, front, up, flip));
        int y = anchor[1] + project(delta, access.enhanced$chamberOffset(0, 1, 0, front, up, flip));
        int z = anchor[2] + project(delta, access.enhanced$chamberOffset(0, 0, 1, front, up, flip));
        var cells = access.gtlEnhancedcore$getBlockMatches();
        if (z < 0 || y < 0 || x < 0 || z >= cells.length || y >= cells[z].length || x >= cells[z][y].length)
            return null;
        return cells[z][y][x] instanceof Slot slot ? slot : null;
    }
}
