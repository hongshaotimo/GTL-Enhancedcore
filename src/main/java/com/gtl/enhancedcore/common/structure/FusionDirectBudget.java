
package com.gtl.enhancedcore.common.structure;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gtladd.gtladditions.api.machine.feature.TierCost;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraftforge.registries.ForgeRegistries;

/** The original target recipes, with compressed recipes' ordinary computer expanded into its own raw inputs. */
public final class FusionDirectBudget {
    private static final String RESOURCE = "/data/gtl_enhancedcore/fusion/direct_upgrade_costs.json";
    private record Raw(Map<String, Long> items) {}
    private record Both(List<Raw> ordinary, List<Raw> compressed) {}
    private static final class Data { static final Both COSTS = read(); }

    private FusionDirectBudget() {}

    public static List<TierCost> itemCosts(boolean compressed, int stage) {
        var budget = materials(compressed, stage);
        var out = new ArrayList<TierCost>();
        budget.items.forEach((id, amount) -> {
            if (id.startsWith("#"))
                out.add(TierCost.Companion.of(TagKey.create(Registries.ITEM, new ResourceLocation(id.substring(1))), amount));
            else if (id.startsWith("@")) out.add(nativeTag(id.substring(1), amount));
            else out.add(TierCost.Companion.of(id, amount));
        });
        return List.copyOf(out);
    }

    private static TierCost nativeTag(String term, long amount) {
        String[] parts = term.split(":", 2);
        if (parts.length != 2) throw new IllegalArgumentException("Invalid native GT item cost " + term);
        var prefix = switch (parts[0]) {
            case "plate_double" -> TagPrefix.plateDouble;
            case "wire_single" -> TagPrefix.wireGtSingle;
            default -> throw new IllegalArgumentException("Unknown native GT item form " + term);
        };
        var material = switch (parts[1]) {
            case "plutonium_241" -> GTMaterials.Plutonium241;
            case "osmiridium" -> GTMaterials.Osmiridium;
            case "naquadria" -> GTMaterials.Naquadria;
            case "europium" -> GTMaterials.Europium;
            case "americium" -> GTMaterials.Americium;
            case "indium_tin_barium_titanium_cuprate" -> GTMaterials.IndiumTinBariumTitaniumCuprate;
            case "uranium_rhodium_dinaquadide" -> GTMaterials.UraniumRhodiumDinaquadide;
            case "enriched_naquadah_trinium_europium_duranide" -> GTMaterials.EnrichedNaquadahTriniumEuropiumDuranide;
            default -> throw new IllegalArgumentException("Unknown native GT recipe material " + term);
        };
        var tag = ChemicalHelper.getTag(prefix, material);
        if (tag != null) return TierCost.Companion.of(tag, amount);
        var stack = ChemicalHelper.get(prefix, material);
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (stack.isEmpty() || id == null) throw new IllegalStateException("Missing native GT formula material " + term);
        return TierCost.Companion.of(id.toString(), amount);
    }

    private static Raw materials(boolean compressed, int stage) {
        if (stage < 1 || stage > 5) throw new IllegalArgumentException("Invalid fusion stage " + stage);
        var normal = Data.COSTS.ordinary.get(stage - 1);
        if (!compressed) return normal;
        var direct = Data.COSTS.compressed.get(stage - 1);
        // A native precision recipe consumes 1 matching ordinary reactor. Charge its
        // bill directly, without asking the player to craft/submit the old controller or its equivalent.
        return new Raw(sum(normal.items, direct.items));
    }

    private static Map<String, Long> sum(Map<String, Long> a, Map<String, Long> b) {
        var r = new LinkedHashMap<>(a);
        b.forEach((k, v) -> r.merge(k, v, Math::addExact));
        return r;
    }

    private static Map<String, Long> amounts(JsonObject node, String field) {
        var out = new LinkedHashMap<String, Long>();
        for (var element : node.getAsJsonArray(field)) {
            var row = element.getAsJsonArray();
            String name = row.get(0).getAsString();
            long count = row.get(1).getAsLong();
            if (row.size() != 2 || count <= 0 || out.putIfAbsent(name, count) != null)
                throw new IllegalStateException("Bad direct fusion cost " + field + " " + row);
        }
        if (out.isEmpty()) throw new IllegalStateException("Missing " + field + " from direct fusion cost");
        return out;
    }

    private static List<Raw> family(JsonObject root, String name) {
        var out = new ArrayList<Raw>();
        for (var element : root.getAsJsonArray(name)) {
            var node = element.getAsJsonObject();
            if ("compressed".equals(name) && node.get("expandedOrdinaryInput").getAsInt() != 1)
                throw new IllegalStateException("Original compressed assembly loses its ordinary precursor");
            out.add(new Raw(amounts(node, "items")));
        }
        if (out.size() != 5) throw new IllegalStateException("Invalid five-grade " + name + " budget");
        return List.copyOf(out);
    }

    private static Both read() {
        var in = FusionDirectBudget.class.getResourceAsStream(RESOURCE);
        if (in == null) throw new IllegalStateException("Missing direct fusion bills");
        try (var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            var root = JsonParser.parseReader(reader).getAsJsonObject();
            if (root.get("schema").getAsInt() != 1) throw new IllegalStateException("Unknown direct fusion bills");
            return new Both(family(root, "ordinary"), family(root, "compressed"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

}
