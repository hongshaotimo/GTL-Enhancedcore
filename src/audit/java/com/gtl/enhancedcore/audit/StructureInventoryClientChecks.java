package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.structure.NativeStructureHollowing;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Exports the live registered multiblock patterns from an isolated title-screen audit. */
@Mod("enhancedcore_audit")
public final class StructureInventoryClientChecks {
    private static final char[] SYMBOLS = symbols();
    private boolean done;

    private static void checkDormantRules() throws Exception {
        // Different symbols may have different meanings for identical BlockStates. Conversely
        // a repeated symbol with different sampled predicates must not be treated as forced air.
        String row = "C.ASF DDV";
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.util.zip.GZIPOutputStream(bytes)) {
            out.write((row.length() + " 1 1\n" + row).getBytes(StandardCharsets.US_ASCII));
        }
        var data = StructureData.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
        var empty = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var off = Blocks.REDSTONE_LAMP.defaultBlockState();
        var on = off.cycle(BlockStateProperties.LIT);
        var dry = Blocks.OAK_STAIRS.defaultBlockState();
        var wet = dry.setValue(BlockStateProperties.WATERLOGGED, true);
        var samples = new TraceabilityPredicate[][][]{{{
                Predicates.controller(Predicates.blocks(Blocks.STONE)), Predicates.air(), Predicates.any(),
                Predicates.states(off), Predicates.fluids(Fluids.WATER), Predicates.any(), Predicates.air(),
                Predicates.blocks(Blocks.REDSTONE_LAMP), Predicates.air()}}};
        // This audit-only mod deliberately gets no new public production API.
        var shape = Class.forName("com.gtl.enhancedcore.common.structure.ShellFootprint");
        var mappings = shape.getDeclaredMethod("bindings", StructureData.class,
                TraceabilityPredicate[][][].class, int.class, int.class);
        var changes = shape.getDeclaredMethod("controllerChanged", BlockState.class, BlockState.class);
        check(mappings.trySetAccessible() && changes.trySetAccessible(), "Dormant rule audit access");
        var rules = (Object[]) mappings.invoke(null, data, samples, row.length(), 1);
        check(rules['D'] == null && rules[' '] == null, "Mixed defaults must not force air");
        var broken = rules['.'].getClass().getDeclaredMethod("broken", BlockState.class, BlockState.class);
        check(broken.trySetAccessible(), "Dormant state audit access");
        check((boolean) broken.invoke(rules['.'], empty, stone)
                        && !(boolean) broken.invoke(rules['.'], empty, Blocks.CAVE_AIR.defaultBlockState())
                        && (boolean) broken.invoke(rules['V'], empty, wet)
                        && !(boolean) broken.invoke(rules['A'], stone, empty)
                        && (boolean) broken.invoke(rules['S'], off, on)
                        && !(boolean) broken.invoke(rules['S'], on, off)
                        && (boolean) broken.invoke(rules['F'], wet, dry)
                        && !(boolean) broken.invoke(rules['F'], dry, wet)
                        && (boolean) changes.invoke(null, stone, empty) && !(boolean) changes.invoke(null, off, on),
                "Dormant transitions under transformed GT");
        samples[0][0][3] = Predicates.states(off, on);
        var dynamic = (Object[]) mappings.invoke(null, data, samples, row.length(), 1);
        check(!(boolean) broken.invoke(dynamic['S'], off, on) && !(boolean) broken.invoke(dynamic['S'], on, off),
                "Both states permitted under transformed GT");
    }

    public StructureInventoryClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END
                || !Boolean.getBoolean("gtl.enhancedcore.structureInventoryAudit")) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.getOverlay() != null || minecraft.screen == null) return;
        done = true;
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> machines = new ArrayList<>();
        List<Map<String, String>> failures = new ArrayList<>();
        Path gameDirectory = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            boolean summary = Boolean.getBoolean("gtl.enhancedcore.inventorySummary");
            Path root = Path.of(System.getProperty("gtl.enhancedcore.inventoryRoot",
                    "C:/IDEA/GTL-Enhancedcore/_audit/structure-inventory-20261021")).toAbsolutePath().normalize();
            check(gameDirectory.startsWith(root) && !gameDirectory.equals(root)
                    && minecraft.level == null && minecraft.player == null && minecraft.getSingleplayerServer() == null,
                    "Isolated title screen; no world opened");
            check(Files.isRegularFile(gameDirectory.resolve("structure-inventory.marker")),
                    "Explicit task-owned structure inventory marker");
            checkDormantRules();
            result.put("dormantRules", "PASS");
            Path output = gameDirectory.resolve("structure-patterns");
            if (!summary) Files.createDirectories(output);
            int definitions = 0;
            // Export singles and parts too, without constructing a holder, machine, inventory or world.
            var local = new IdentityHashMap<MachineDefinition, Boolean>();
            for (var machine : GTLEnhancedcoreMachines.all()) {
                check(local.put(machine, Boolean.TRUE) == null, "Duplicate local definition: " + machine.getId());
            }
            var registry = new ArrayList<Map<String, Object>>();
            for (var machine : GTRegistries.MACHINES.values()) {
                boolean inCatalog = local.remove(machine) != null;
                check(machine.getId().getNamespace().equals("gtl_enhancedcore") == inCatalog,
                        "Registry and local catalog differ: " + machine.getId());
                registry.add(describe(machine, inCatalog));
                if (!(machine instanceof MultiblockMachineDefinition definition)) continue;
                definitions++;
                try {
                    BlockPattern pattern = definition.getPatternFactory().get();
                    if (pattern == null) throw new IllegalStateException("null pattern");
                    var grid = ((BlockPatternAccessor) pattern).gtlEnhancedcore$getBlockMatches();
                    var entry = summary ? summarize(definition, pattern, grid) : export(definition, pattern, grid, output);
                    machines.add(entry);
                } catch (Throwable error) {
                    failures.add(Map.of("id", definition.getId().toString(), "error", error.toString()));
                }
            }
            check(local.isEmpty(), "Missing registry entries from GTLEnhancedcoreMachines.all()");
            result.put("machineDefinitions", registry);
            result.put("status", failures.isEmpty() && definitions > 0 ? "PASS" : "FAIL");
            result.put("scope", "All registered MultiblockMachineDefinition patterns after the startup structure switch; title screen only");
            result.put("registeredMultiblockDefinitions", definitions);
            result.put("patternsExported", machines.size());
            result.put("patternFailures", failures.size());
            result.put("removedFixedHiddenCells", NativeStructureHollowing.removedCellsByMachine());
            result.put("machines", machines);
            result.put("failures", failures);
        } catch (Throwable error) {
            result.put("status", "FAIL");
            result.put("error", error.toString());
            error.printStackTrace();
        }
        try {
            Files.writeString(gameDirectory.resolve("structure-inventory.json"),
                    new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(result),
                    StandardCharsets.UTF_8);
        } catch (Exception error) { error.printStackTrace(); }
        minecraft.stop();
    }

    private static Map<String, Object> describe(MachineDefinition definition, boolean inCatalog) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("id", definition.getId().toString());
        entry.put("tier", definition.getTier());
        entry.put("multiblock", definition instanceof MultiblockMachineDefinition);
        entry.put("inEnhancedCatalog", inCatalog);
        var types = definition.getRecipeTypes();
        var recipes = new ArrayList<String>();
        if (types != null) for (var type : types) {
            recipes.add(type == null ? "<null>" : String.valueOf(type.registryName));
        }
        entry.put("recipeTypes", recipes);
        return entry;
    }

    private static Map<String, Object> summarize(MultiblockMachineDefinition definition, BlockPattern pattern,
            TraceabilityPredicate[][][] grid) {
        int depth = grid.length, height = grid[0].length, width = grid[0][0].length;
        check(width > 0 && pattern.aisleRepetitions.length == depth, "empty or missing repetitions");
        // Inspect references and counters only, never call a matcher or create a candidate BE.
        // Cache immutable source rows by identity rather than retaining one object per cell.
        var identities = new IdentityHashMap<TraceabilityPredicate[], Map.Entry<Integer, SimplePredicate[]>>();
        var finiteKinds = new IdentityHashMap<TraceabilityPredicate, List<SimplePredicate>>();
        var allFiniteRules = new IdentityHashMap<SimplePredicate, Boolean>();
        int controllers = 0, maxRules = 0, groups = 0;
        long finiteMinimum = 0, finiteMaximum = 0, groupRulePairs = 0, layerPairsMin = 0, layerPairsMax = 0;
        for (int z = 0; z < depth; z++) {
            var aisle = grid[z];
            check(aisle.length == height, "ragged height");
            var aisleRules = new IdentityHashMap<SimplePredicate, Boolean>();
            int least = pattern.aisleRepetitions[z][0], most = pattern.aisleRepetitions[z][1];
            for (var row : aisle) {
                check(row.length == width, "ragged width");
                var cached = identities.get(row);
                var rowRules = cached == null ? new IdentityHashMap<SimplePredicate, Boolean>() : null;
                int sites = 0;
                for (var trace : row) {
                    check(trace != null, "missing predicate");
                    if (trace.isController) controllers++;
                    if (cached != null || trace.isAny() || trace.limited.isEmpty()) continue;
                    var finite = finiteKinds.get(trace);
                    if (finite == null) {
                        var found = new IdentityHashMap<SimplePredicate, Boolean>();
                        int raw = 0;
                        for (var rule : trace.limited) {
                            if (rule.minCount > 0 || rule.minLayerCount > 0 || rule.maxCount >= 0 || rule.maxLayerCount >= 0) {
                                raw++;
                                found.put(rule, Boolean.TRUE);
                                allFiniteRules.put(rule, Boolean.TRUE);
                            }
                        }
                        maxRules = Math.max(maxRules, raw); // retain K's raw list-size upper bound
                        finite = List.copyOf(found.keySet());
                        finiteKinds.put(trace, finite);
                        if (!finite.isEmpty()) {
                            groups++;
                            groupRulePairs += finite.size();
                        }
                    }
                    if (!finite.isEmpty()) {
                        sites++;
                        for (var rule : finite) rowRules.put(rule, Boolean.TRUE);
                    }
                }
                if (cached == null) {
                    cached = Map.entry(sites, rowRules.keySet().toArray(SimplePredicate[]::new));
                    identities.put(row, cached);
                }
                for (var rule : cached.getValue()) aisleRules.put(rule, Boolean.TRUE);
                finiteMinimum += (long) cached.getKey() * least;
                finiteMaximum += (long) cached.getKey() * most;
            }
            // Each repeated slice gets a distinct expanded layer. A rule repeated
            // within one slice contributes one counter, not one per position.
            layerPairsMin += (long) aisleRules.size() * least;
            layerPairsMax += (long) aisleRules.size() * most;
        }
        var anchor = ((BlockPatternAccessor) pattern).enhanced$getCenterOffset();
        check(controllers > 0 && grid[anchor[2]][anchor[1]][anchor[0]].isController, "invalid controller anchor");
        var result = new LinkedHashMap<String, Object>();
        result.putAll(Map.of("id", definition.getId().toString(), "width", width, "height", height, "depth", depth,
                "rows", depth * height, "uniqueRows", identities.size(), "controllers", controllers,
                "finiteSiteMin", finiteMinimum, "finiteSiteMax", finiteMaximum, "finiteRulesUpperBound", maxRules));
        result.put("finitePredicateIdentities", groups);
        result.put("finiteRuleIdentities", allFiniteRules.size());
        result.put("finitePredicateRulePairsUpperBound", groupRulePairs);
        result.put("finiteRuleLayerPairsMin", layerPairsMin);
        result.put("finiteRuleLayerPairsMax", layerPairsMax);
        return result;
    }

    private static Map<String, Object> export(MultiblockMachineDefinition definition, BlockPattern pattern,
                                               TraceabilityPredicate[][][] grid, Path output) throws Exception {
        int depth = grid.length, height = depth == 0 ? 0 : grid[0].length;
        int width = height == 0 ? 0 : grid[0][0].length;
        if (width == 0 || height == 0 || depth == 0) throw new IllegalStateException("empty dimensions");
        IdentityHashMap<TraceabilityPredicate, Integer> symbols = new IdentityHashMap<>();
        Map<String, Object> predicates = new LinkedHashMap<>();
        Map<String, Integer> predicateTypes = new HashMap<>();
        StringBuilder payload = new StringBuilder().append(width).append(' ').append(height).append(' ')
                .append(depth).append('\n');
        for (int z = 0; z < depth; z++) {
            if (grid[z].length != height) throw new IllegalStateException("ragged height");
            for (int y = 0; y < height; y++) {
                if (grid[z][y].length != width) throw new IllegalStateException("ragged width");
                for (TraceabilityPredicate predicate : grid[z][y]) {
                    int key = symbols.computeIfAbsent(predicate, ignored -> symbols.size());
                    if (key >= SYMBOLS.length) continue;
                    predicateTypes.merge(predicate == null ? "null" : predicate.getClass().getName(), 1, Integer::sum);
                }
                for (TraceabilityPredicate predicate : grid[z][y]) {
                    int key = symbols.get(predicate);
                    payload.append(key < SYMBOLS.length ? SYMBOLS[key] : '?');
                }
                payload.append('\n');
            }
        }
        for (var entry : symbols.entrySet()) predicates.put(Character.toString(
                entry.getValue() < SYMBOLS.length ? SYMBOLS[entry.getValue()] : '?'), predicateInfo(entry.getKey()));

        var size = new LinkedHashMap<String, Object>();
        size.put("width", width); size.put("height", height); size.put("depth", depth);
        size.put("cells", (long) width * height * depth);
        size.put("predicateKinds", symbols.size());
        size.put("predicateTypeCountsByPosition", predicateTypes);
        size.put("repetitions", pattern.aisleRepetitions);
        size.put("predicates", predicates);
        int removed = NativeStructureHollowing.removedCellsByMachine().getOrDefault(definition.getId(), 0);
        size.put("removedFixedHiddenCells", removed);
        String file = definition.getId().toString().replace(':', '_').replace('/', '_') + ".pattern.gz";
        if (symbols.size() <= SYMBOLS.length) {
            try (var gzip = new GZIPOutputStream(Files.newOutputStream(output.resolve(file)))) {
                gzip.write(payload.toString().getBytes(StandardCharsets.US_ASCII));
            }
            size.put("geometrySnapshot", "structure-patterns/" + file);
        } else {
            size.put("geometrySnapshot", "omitted-more-than-" + SYMBOLS.length + "-predicate-symbols");
        }
        size.put("id", definition.getId().toString());
        return size;
    }

    private static Map<String, Object> predicateInfo(TraceabilityPredicate predicate) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("class", predicate == null ? "null" : predicate.getClass().getName());
        if (predicate == null) return result;
        result.put("controller", predicate.isController);
        result.put("any", predicate.isAny());
        result.put("air", predicate.isAir());
        result.put("common", simplePredicates(predicate.common));
        result.put("limited", simplePredicates(predicate.limited));
        return result;
    }

    private static List<Map<String, Object>> simplePredicates(List<SimplePredicate> values) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (SimplePredicate simple : values) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("class", simple.getClass().getName()); item.put("type", simple.type);
            item.put("minimum", simple.minCount); item.put("maximum", simple.maxCount);
            item.put("minimumPerLayer", simple.minLayerCount); item.put("maximumPerLayer", simple.maxLayerCount);
            item.put("previewCount", simple.previewCount); item.put("io", simple.io == null ? null : simple.io.name());
            item.put("slotName", simple.slotName); item.put("nbtParser", simple.nbtParser);
            List<String> candidates = new ArrayList<>();
            try {
                BlockInfo[] infos = simple.candidates == null ? null : simple.candidates.get();
                if (infos != null) for (BlockInfo info : infos) {
                    if (info == null) { candidates.add("<null>"); continue; }
                    BlockState state = info.getBlockState();
                    var id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
                    candidates.add((id == null ? "<unregistered>" : id.toString()) + state.getValues());
                }
            } catch (Throwable error) { candidates.add("<error:" + error.getClass().getSimpleName() + ">"); }
            item.put("candidates", candidates);
            result.add(item);
        }
        return result;
    }

    private static char[] symbols() {
        String printable = "!#$%&'()*+,-./0123456789:;=?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[]^_`abcdefghijklmnopqrstuvwxyz{}~";
        return printable.toCharArray();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
