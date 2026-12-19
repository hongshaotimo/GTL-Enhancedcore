package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

/** Loads immutable geometry once and creates a fresh predicate builder for every definition. */
public final class StructurePatterns {
    private static final Map<String, StructureData> CACHE = new ConcurrentHashMap<>();

    private StructurePatterns() {}

    public static FactoryBlockPattern start(String resource) {
        FactoryBlockPattern builder = FactoryBlockPattern.start();
        data(resource).forEachAisle(builder::aisle);
        // Removed interior cells accept existing blocks as well as air; built structures remain valid.
        builder.where(' ', com.gregtechceu.gtceu.api.pattern.Predicates.any());
        return builder;
    }

    /** Asymmetric native axes for one reviewed, repeatable resource. */
    static FactoryBlockPattern start(String resource, RelativeDirection x, RelativeDirection y, RelativeDirection z,
                                     int repeatAisle, int minimum, int maximum) {
        var builder = FactoryBlockPattern.start(x, y, z);
        var grid = data(resource);
        if (resource.equals(AssemblyLineK1.RESOURCE) && !grid.dimensions(7, 9, 11))
            throw new IllegalStateException("Unexpected AL-K1 r2 grid");
        int[] aisle = {0};
        java.util.function.Consumer<String[]> appendResourceAisle = builder::aisle;
        grid.forEachAisle(rows -> {
            appendResourceAisle.accept(rows);
            if (aisle[0]++ == repeatAisle) builder.setRepeatable(minimum, maximum);
        });
        return builder;
    }

    /** A visibility invalidation must never parse a blueprint or populate this cache. */
    static String cachedPath(String machine) {
        var root = "/data/gtl_enhancedcore/structures/";
        var name = machine + ".pattern.gz";
        var common = HollowStructureResources.resolve(root + name);
        if (CACHE.containsKey(common)) return common;
        var original = HollowStructureResources.resolve(root + "gtl/" + name);
        return CACHE.containsKey(original) ? original : null;
    }

    // Provenance follows the installed supplier, not an ID list or a previous registration.
    // Never invoke a factory from a tooltip: a single pattern can contain millions of cells.
    private record Replacement(ResourceLocation id, Supplier<BlockPattern> delegate,
                               BooleanSupplier active) implements Supplier<BlockPattern> {
        @Override public BlockPattern get() { return delegate.get(); }
    }

    /** Called only by the two full-blueprint branches of the third-party factory setter. */
    public static Supplier<BlockPattern> markReplacement(ResourceLocation id, Supplier<BlockPattern> factory) {
        return markReplacementWhen(id, factory, () -> true);
    }

    static Supplier<BlockPattern> markReplacementWhen(ResourceLocation id, Supplier<BlockPattern> factory,
                                                       BooleanSupplier active) {
        if ("gtl_enhancedcore".equals(id.getNamespace())) return factory;
        String path = machineResource(id);
        return path != null && StructurePatterns.class.getResource(path) != null
                ? new Replacement(id, factory, active) : factory;
    }

    /** Port-only decorators preserve the supplier's geometry, including native geometry. */
    public static Supplier<BlockPattern> inheritReplacement(Supplier<BlockPattern> source, Supplier<BlockPattern> decorated) {
        return source instanceof Replacement marker ? new Replacement(marker.id(), decorated, marker.active()) : decorated;
    }

    public static boolean usesReplacement(MultiblockMachineDefinition definition) {
        return MachineOverrideConfig.current().replaceOriginalStructures() && definition.getId() != null
                && definition.getPatternFactory() instanceof Replacement marker
                && marker.id().equals(definition.getId()) && marker.active().getAsBoolean();
    }

    static String cachedMachinePath(ResourceLocation id) {
        String path = machineResource(id);
        return path != null && CACHE.containsKey(path) ? path : null;
    }

    // Registration names that do not coincide with their source file stem. This is a
    // resource mapping, not a rendering whitelist. Never resolve a different namespace's file.
    private static String machineResource(ResourceLocation id) {
        if (FourthBatchPatterns.NCF.equals(id)) return FourthBatchPatterns.neutronResource();
        String name = id.getPath();
        String root = "/data/gtl_enhancedcore/structures/";
        if ("gtl_enhancedcore".equals(id.getNamespace())) {
            name = switch (name) {
                case "universal_joint_factory" -> "integrated_universal_factory";
                case "infinity_singularity_compressor" -> "qdys";
                case "dragon_field_proliferation_core" -> "dragonfieldproliferationcorestructure";
                case "stellar_confinement_fusion_reactor" -> "stellarconfinementfusionreactorstructure";
                default -> name;
            };
        } else {
            if (!MachineOverrideConfig.current().replaceOriginalStructures())
                return null;
            if (!"gtceu".equals(id.getNamespace()) && !"gtladditions".equals(id.getNamespace())) return null;
            if (AssemblyLineK1.ID.equals(id)) return HollowStructureResources.resolve(AssemblyLineK1.RESOURCE);
            if (DesulfurizerDs01.ID.equals(id)) return HollowStructureResources.resolve(DesulfurizerDs01.RESOURCE);
            if (LargeCrackerLr01.ID.equals(id)) return HollowStructureResources.resolve(LargeCrackerLr01.RESOURCE);
            if (!("gtceu".equals(id.getNamespace()) && "create_aggregation".equals(name))) root += "gtl/";
        }
        return HollowStructureResources.resolve(root + name + ".pattern.gz");
    }

    static StructureData cached(String path) { return path == null ? null : CACHE.get(path); }

    static boolean required(String path, int x, int y, int z) {
        var data = path == null ? null : CACHE.get(path);
        // If an upstream-only pattern has no packed template, retire the dormant lease
        // conservatively on changes within the actual structure (not the optical sphere).
        return data == null || data.required(x, y, z);
    }

    static StructureData data(String resource) {
        return CACHE.computeIfAbsent(HollowStructureResources.resolve(resource), path -> {
            try {
                return StructureData.read(StructurePatterns.class.getResourceAsStream(path));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load multiblock geometry " + path, e);
            }
        });
    }
}
