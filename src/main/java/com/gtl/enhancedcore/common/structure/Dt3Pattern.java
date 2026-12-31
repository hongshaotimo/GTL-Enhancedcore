package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferRegistry;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/** One set of ports. The X/Y/Z symbols describe coils, never inventory ownership. */
public final class Dt3Pattern {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "dimensionally_transcendent_plasma_forge");
    public static final String ROOT = "/data/gtl_enhancedcore/structures/gtl/" + ID.getPath();
    public static final String PORTS = "EnhancedcoreDT3Ports";
    public static final String COIL = "EnhancedcoreDT3Coil";
    public static final int MATERIAL = 0, POWER = 3, LASER = 4, PARALLEL = 5;
    private static final String CASING = "gtlcore:dimensionally_transcendent_casing";
    private static final String[] COILS = {"kubejs:infinity_coil_block", "kubejs:hypogen_coil_block",
            "kubejs:eternity_coil_block", "gtceu:heatproof_machine_casing"};
    private static final int[] TEMP = {36_000, 62_000, 96_000, 0};

    private Dt3Pattern() {}

    public static boolean enabled(ResourceLocation id) {
        return ID.equals(id) && MachineOverrideConfig.current().replaceOriginalStructures();
    }

    public static boolean matches(BlockPattern pattern) {
        if (pattern == null || pattern.aisleRepetitions.length != 100) return false;
        var accessor = (BlockPatternAccessor) (Object) pattern;
        var center = accessor.enhanced$getCenterOffset();
        var cells = accessor.gtlEnhancedcore$getBlockMatches();
        return cells[0].length == 126 && cells[0][0].length == 173
                && center[0] == 86 && center[1] == 3 && center[2] == 99;
    }

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> original) {
        return StructurePatterns.markReplacement(ID, GtlMegastructurePatterns.wrapFactory(original, Dt3Pattern::build));
    }

    public static int temperature(Block coil) {
        if (coil == null) return 0;
        String id = String.valueOf(ForgeRegistries.BLOCKS.getKey(coil));
        for (int i = 0; i < COILS.length; i++) if (COILS[i].equals(id)) return TEMP[i];
        return 0;
    }

    private static BlockPattern build(BlockPattern source) {
        if (matches(source)) return source;
        var old = ((BlockPatternAccessor) (Object) source).gtlEnhancedcore$getBlockMatches();
        if (old.length != 33 || old[0].length != 24 || old[0][0].length != 33)
            throw new IllegalStateException("DT-3: review changed upstream GTL forge pattern");
        var result = StructurePatterns.start(ROOT + ".pattern.gz");
        try (var input = new InputStreamReader(Objects.requireNonNull(
                Dt3Pattern.class.getResourceAsStream(ROOT + ".rules.json")), StandardCharsets.UTF_8)) {
            var spec = JsonParser.parseReader(input).getAsJsonObject();
            if (!"DT-3".equals(spec.get("revision").getAsString())) throw new IllegalStateException("Not DT-3");
            for (var entry : spec.getAsJsonObject("bindings").entrySet()) {
                var binding = entry.getValue().getAsJsonObject();
                if (binding.get("mode").getAsString().equals("block"))
                    result.where(entry.getKey().charAt(0), Predicates.states(state(binding.get("block").getAsString())));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        result.where('@', old[16][2][16]);
        Block uru = block("kubejs:uruium_coil_block");
        var base = Predicates.heatingCoils();
        result.where('X', Predicates.custom(s -> s.getBlockState().is(uru) && base.test(s),
                () -> new BlockInfo[]{BlockInfo.fromBlockState(uru.defaultBlockState())}));
        result.where('Y', Predicates.blocks(uru));
        var known = new LinkedHashMap<Block, Integer>();
        for (int i = 0; i < COILS.length; i++) known.put(block(COILS[i]), TEMP[i]);
        result.where('Z', Predicates.custom(s -> {
            var coil = s.getBlockState().getBlock();
            return known.containsKey(coil) && s.getMatchContext().getOrPut(COIL, coil) == coil;
        }, () -> known.keySet().stream().map(b -> BlockInfo.fromBlockState(b.defaultBlockState())).toArray(BlockInfo[]::new)));

        var nativePorts = old[3][0][16];
        var ivPorts = IvBufferRegistry.materialPorts(-1);
        var materials = port(ivPorts, MATERIAL);
        result.where('a', materials).where('b', materials).where('c', materials);
        var energy = port(nativePorts, POWER);
        var laser = port(nativePorts, LASER);
        var parallel = port(nativePorts, PARALLEL);
        result.where('u', materials.or(energy).or(laser).or(parallel));
        result.where('p', energy).where('l', laser).where('q', parallel);
        BlockPattern built = result.build();
        if (!matches(built)) throw new IllegalStateException("DT-3 geometry anchor mismatch");
        return built;
    }

    private static int role(Block block) {
        if (PartAbility.PARALLEL_HATCH.isApplicable(block)) return PARALLEL;
        if (PartAbility.INPUT_LASER.isApplicable(block)) return LASER;
        if (PartAbility.INPUT_ENERGY.isApplicable(block) || PartAbility.SUBSTATION_INPUT_ENERGY.isApplicable(block))
            return POWER;
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id != null && id.getNamespace().equals("gtmadvancedhatch") && id.getPath().endsWith("_net_energy_input_hatch"))
            return POWER;
        if (IvBufferRegistry.contains(id) || PartAbility.IMPORT_ITEMS.isApplicable(block) || PartAbility.IMPORT_FLUIDS.isApplicable(block)
                || PartAbility.EXPORT_ITEMS.isApplicable(block) || PartAbility.EXPORT_FLUIDS.isApplicable(block))
            return MATERIAL;
        return -1;
    }

    private static TraceabilityPredicate port(TraceabilityPredicate source, int group) {
        Block casing = block(CASING);
        // Retain the original SimplePredicate identities (including all native limits).
        var nativeRule = new TraceabilityPredicate(source);
        var candidates = new LinkedHashMap<Block, BlockInfo>();
        candidates.put(casing, BlockInfo.fromBlockState(casing.defaultBlockState()));
        Predicate<SimplePredicate> retain = p -> {
            if (p.candidates == null) return false;
            boolean applicable = false;
            for (var info : p.candidates.get()) {
                if (info == null) continue;
                var block = info.getBlockState().getBlock();
                int role = role(block);
                if (role != group) continue;
                candidates.putIfAbsent(block, info);
                applicable = true;
            }
            return applicable;
        };
        nativeRule.common.removeIf(retain.negate());
        nativeRule.limited.removeIf(retain.negate());
        if (nativeRule.common.isEmpty() && nativeRule.limited.isEmpty())
            throw new IllegalStateException("DT-3: no native hatch matches for port group " + group);
        return Predicates.custom(s -> {
            if (s.getBlockState().is(casing)) return true;
            var block = s.getBlockState().getBlock();
            int role = role(block);
            if (role != group) return false;
            var ports = s.getMatchContext().getOrCreate(PORTS, Long2IntOpenHashMap::new);
            long pos = s.getPos().asLong();
            // Check across the four original sockets AND all six universal sockets.
            // Multiple native energy hatch families do not necessarily share a counter.
            if (role != MATERIAL && !ports.containsKey(pos)) {
                int remaining = role == POWER ? 2 : 1;
                for (int existing : ports.values()) if (existing == role && --remaining == 0) return false;
            }
            if (!nativeRule.test(s) || !(s.getTileEntity() instanceof IMachineBlockEntity be)
                    || !(be.getMetaMachine() instanceof IMultiPart)) return false;
            ports.put(pos, role);
            return true;
        }, Suppliers.memoize(() -> candidates.values().toArray(BlockInfo[]::new)));
    }

    private static Block block(String id) {
        return Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)), "Missing DT-3 block " + id);
    }

    private static BlockState state(String input) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), input, false).blockState();
        } catch (CommandSyntaxException ex) {
            throw new IllegalStateException("DT-3 invalid block state " + input, ex);
        }
    }
}
