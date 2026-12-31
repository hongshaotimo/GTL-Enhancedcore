package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine;
import java.util.IdentityHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraftforge.registries.ForgeRegistries;

/** One optional independent socket per pattern. Preserve the original casing/IO counts and preview. */
public final class ThreadHatchPatterns {
    private ThreadHatchPatterns() {}

    public static PanelPortLayouts.Binding bind(Supplier<BlockPattern> source) {
        return bind(source,null);
    }
    public static PanelPortLayouts.Binding bind(Supplier<BlockPattern> source,net.minecraft.resources.ResourceLocation id) {
        var mapped = Suppliers.memoize(() -> PassivePorts.extend(id,extendFor(id,source.get())));
        return new PanelPortLayouts.Binding(source, StructurePatterns.inheritReplacement(source,
                () -> GtlMegastructurePatterns.resolvingOriginalFactory() ? source.get() : mapped.get()));
    }

    private static final int PORT = 1, CASING = 2, THREAD = 4;

    private static int inspect(SimplePredicate rule) {
        if (rule.candidates == null) return 0;
        var candidates = rule.candidates.get();
        if (candidates == null) return 0;
        int result = 0;
        for (var info : candidates) {
            if (info == null) continue;
            var block = info.getBlockState().getBlock();
            if (ThreadHatchMachine.THREAD_HATCH.isApplicable(block)) return THREAD;
            if (block instanceof IMachineBlock machine) {
                if (!(machine.getDefinition() instanceof MultiblockMachineDefinition)) result |= PORT;
            } else if (rule.minCount <= 0 && rule.minLayerCount <= 0) {
                var id = ForgeRegistries.BLOCKS.getKey(block);
                // The primitive furnace and the charcoal igniter have masonry shells, no
                // IO row. The simulation machine has just one stone cell below the controller.
                if (id != null && (id.getPath().contains("casing") || id.toString().equals("gtceu:firebricks")
                        || id.toString().equals("minecraft:bricks") || id.toString().equals("minecraft:stone")))
                    result |= CASING;
            }
        }
        return result;
    }

    /** The EIC's top muffler is a functional fixed block, not a general IO socket. */
    private static BlockPattern extendFor(net.minecraft.resources.ResourceLocation id, BlockPattern source) {
        if (source == null || !EicV1Structure.ID.equals(id)) return extend(source);
        var g = ((com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor)source).gtlEnhancedcore$getBlockMatches();
        boolean current = g.length == 25 && g[0].length == 35 && g[0][0].length == 43;
        boolean original = g.length == 5 && g[0].length == 8 && g[0][0].length == 5;
        if (!current && !original) return source;
        var bank = current ? g[24][1][4] : g[0][0][0];
        // The quota belongs only to the 48 original shared cells. Never use an ID suffix
        // ("casing") or the presence of any machine block to infer a replaceable socket.
        if (!bank.limited.stream().anyMatch(r -> r.minCount==40 && r.maxCount<0)) return source;
        var socket = Predicates.abilities(ThreadHatchMachine.THREAD_HATCH).setMaxGlobalLimited(1).setPreviewCount(0);
        return ResourcePatternRows.remap(source, cell -> {
            if(!cell.isController && (cell == bank || cell.common.equals(bank.common) && cell.limited.equals(bank.limited))) {
                return Stream.concat(cell.common.stream(),cell.limited.stream()).anyMatch(r -> (inspect(r)&THREAD)!=0) ? cell : new TraceabilityPredicate(cell).or(socket);
            }
            return cell;
        });
    }
    public static BlockPattern extend(BlockPattern source) {
        if (source == null) return null;
        var cache = new IdentityHashMap<SimplePredicate, Integer>();
        var flags = new IdentityHashMap<TraceabilityPredicate, Integer>();
        // Find eligible source predicates once, including on repeated rows. A rewrapped factory
        // must reuse the first global quota instead of introducing a second legal socket.
        ResourcePatternRows.remap(source, cell -> {
            if (!cell.isController && !cell.isAir() && !cell.isAny()) {
                int mask = Stream.concat(cell.common.stream(), cell.limited.stream())
                        .mapToInt(rule -> cache.computeIfAbsent(rule, ThreadHatchPatterns::inspect))
                        .reduce(0, (a, b) -> a | b);
                if (mask != 0) flags.put(cell, mask);
            }
            return cell;
        });
        if (flags.values().stream().anyMatch(mask -> (mask & THREAD) != 0)) return source;
        int target = flags.values().stream().anyMatch(mask -> (mask & PORT) != 0) ? PORT : CASING;
        var thread = Predicates.abilities(ThreadHatchMachine.THREAD_HATCH).setMaxGlobalLimited(1).setPreviewCount(0);
        return ResourcePatternRows.remap(source, cell -> (flags.getOrDefault(cell, 0) & target) != 0
                ? new TraceabilityPredicate(cell).or(thread) : cell);
    }
}
