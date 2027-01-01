package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/** Palette changes affect solid structural blocks, never controller rendering or hatch abilities. */
final class StructureCasingRegression {
    private static int checks;

    static int run() throws Exception {
        return runReviewed() + RequestedStructuresRegression.run();
    }

    static int runReviewed() throws Exception {
        checks = 0;
        var root = Path.of("src/main/resources/data/gtl_enhancedcore/structures/gtl");
        var expected = Map.ofEntries(
                Map.entry("crystalline_infinity", "gtlcore:extreme_strength_tritanium_casing"),
                Map.entry("mega_distillery", "gtceu:clean_machine_casing"),
                Map.entry("mega_fluid_heater", "gtlcore:iridium_casing"),
                Map.entry("star_ultimate_material_forge_factory", "gtlcore:molecular_casing"),
                Map.entry("nano_core", "gtlcore:hyper_mechanical_casing"),
                Map.entry("advanced_neutron_activator", "gtlcore:sps_casing"),
                Map.entry("advanced_integrated_ore_processor", "gtceu:robust_machine_casing"),
                Map.entry("atomic_energy_excitation_plant", "gtlcore:dimensionally_transcendent_casing"),
                Map.entry("mage_assembler", "gtlcore:iridium_casing"),
                Map.entry("superconducting_electromagnetism", "gtlcore:lafium_mechanical_casing"));
        audit(StructureReview.LEGACY, expected, true);
        audit(root, expected, false);
        return checks;
    }

    private static void audit(Path root, Map<String, String> expected, boolean historical) throws Exception {
        var retained = Set.of("nano_core", "atomic_energy_excitation_plant", "superconducting_electromagnetism");
        var prior = new java.util.HashMap<String, String>();
        Set<String> explicit = new java.util.HashSet<>();
        Set<String> changed = new java.util.HashSet<>();
        int machines = 0;
        for (String file : new String[]{"manifest.json", "upgrades.json", "upgrades_20260927.json"}) {
            var manifest = JsonParser.parseString(Files.readString(root.resolve(file))).getAsJsonObject();
            if (!historical) check(manifest.keySet().equals(StructureReview.ids(file)), file + " exact roster");
            var oldManifest = JsonParser.parseString(Files.readString(StructureReview.LEGACY.resolve(file))).getAsJsonObject();
            for (var entry : oldManifest.entrySet()) {
                var replacements = entry.getValue().getAsJsonObject().getAsJsonObject("casingReplacements");
                if (replacements != null) prior.put(entry.getKey(), replacements.keySet().iterator().next());
            }
            for (var entry : manifest.entrySet()) {
                String name = entry.getKey();
                var spec = entry.getValue().getAsJsonObject();
                var bindings = spec.getAsJsonObject("bindings");
                if (!historical) StructureReview.verify(name, spec, root.resolve(name + ".pattern.gz"));
                String controller = spec.get("controller").getAsString();
                String port = spec.getAsJsonArray("hatches").get(0).getAsString();
                var hatch = bindings.getAsJsonObject(port);
                check(controller.equals(historical ? "@" : port.equals("X") ? "C" : "@")
                        && port.equals(controller.equals("C") ? "X" : "#"), name + " controller and panel symbols");
                check(!spec.has("appearance"), name + ": native appearance retained");
                check(bindings.getAsJsonObject(controller).size() == 2
                        && bindings.getAsJsonObject(controller).get("mode").getAsString().equals("original")
                        && bindings.getAsJsonObject(controller).getAsJsonArray("sample").size() == 3, name + ": controller binding unchanged");
                if (name.equals("large_incubator")) {
                    check(hatch.get("mode").getAsString().equals("original") && !hatch.has("fallback")
                            && hatch.get("block").equals(spec.get("hatchFallback"))
                            && hatch.get("block").getAsString().equals("gtceu:plascrete")
                            && bindings.getAsJsonObject("A").get("sample").equals(hatch.get("sample"))
                            && bindings.getAsJsonObject("A").get("mode").getAsString().equals("casing")
                            && spec.getAsJsonObject("counts").get("A").getAsInt() == 240, "LIC-1 preserves the original minimum");
                } else {
                    check(hatch.get("mode").getAsString().equals("hatch")
                            && hatch.get("fallback").equals(spec.get("hatchFallback")), name + ": hatch casing metadata");
                }
                if (name.equals("petrochemical_plant")) {
                    var muffler = bindings.getAsJsonObject("H");
                    check(muffler.get("mode").getAsString().equals("original") && !muffler.has("fallback")
                            && spec.getAsJsonObject("counts").get("H").getAsInt() == 3, "PCP-1 separate exhaust slots");
                }
                if (name.equals("antientropy_condensation_center")) {
                    String casing = "gtlcore:antifreeze_heatproof_machine_casing";
                    check(spec.get("namespace").getAsString().equals("gtladditions")
                            && spec.get("sourceRevision").getAsString().equals(historical ? "user-request-20261102" : "AEC-1"),
                            name + ": reviewed ADD replacement");
                    check(hatch.get("fallback").getAsString().equals(casing)
                            && bindings.getAsJsonObject("A").get("block").getAsString().equals(casing),
                            name + ": solid body matches empty ports");
                }
                if (name.equals("mega_extractor")
                        || name.equals("advanced_sps_crafting")) {
                    String casing = name.equals("mega_extractor") ? "gtlcore:hyper_mechanical_casing"
                            : "gtceu:fusion_casing_mk2";
                    check(hatch.get("fallback").getAsString().equals(casing), name + ": requested empty port casing");
                    check(spec.get("sourceRevision").getAsString().equals(name.equals("mega_extractor")
                            ? (historical ? "user-request-20261027" : "MEX-3")
                            : (historical ? "user-request-20261102" : "ASC-1")),
                            name + ": new palette follows reviewed source rather than old recoloring");
                }
                for (var value : bindings.entrySet())
                    check(!value.getValue().getAsJsonObject().has("override"), name + ": no previous overrides");
                if (expected.containsKey(name)) {
                    String target = expected.get(name);
                    check(hatch.get("fallback").getAsString().equals(target), name + ": panel matches native renderer");
                    var replacements = spec.getAsJsonObject("casingReplacements");
                    String old = prior.get(name);
                    check(old != null && !old.equals(target), name + ": historical source palette");
                    if (historical || retained.contains(name)) {
                        check(replacements != null && replacements.size() == 1 && replacements.has(old)
                                && replacements.get(old).getAsString().equals(target), name + ": exact solid replacement");
                        explicit.add(name);
                    } else {
                        check(replacements == null && spec.has("sourceRevision"), name + ": target already in authored palette");
                    }
                    int solids = 0;
                    for (var bindingEntry : bindings.entrySet()) {
                        var binding = bindingEntry.getValue().getAsJsonObject();
                        if (!binding.has("block") || bindingEntry.getKey().equals("#")) continue;
                        if (!historical && name.equals("advanced_neutron_activator") && bindingEntry.getKey().equals("T")) {
                            check(binding.get("mode").getAsString().equals("literal") && binding.get("block").getAsString().equals(old)
                                    && spec.getAsJsonObject("counts").get("T").getAsInt() == 5762
                                    && spec.getAsJsonObject("counts").get("M").getAsInt() == 6398
                                    && StructureReview.evidence(name).getAsJsonObject("materials").getAsJsonArray("T")
                                            .get(0).getAsString().equals(old), "ANA-2 authored inert inlay is separate from the SPS body");
                        } else check(!binding.get("block").getAsString().equals(old), name + ": old body casing removed");
                        if (binding.get("block").getAsString().equals(target)) {
                            check(!binding.get("mode").getAsString().equals("hatch"), name + ": no new body ports");
                            if (!historical && !retained.contains(name)) {
                                var materials = StructureReview.evidence(name).getAsJsonObject("materials").getAsJsonArray(bindingEntry.getKey());
                                check(materials.size() == 1 && materials.get(0).getAsString().equals(target),
                                        name + ": independently decoded body material");
                            }
                            solids += spec.getAsJsonObject("counts").get(bindingEntry.getKey()).getAsInt();
                        }
                    }
                    check(solids > 100, name + ": whole body palette, not only a cosmetic patch");
                    changed.add(name);
                } else {
                    check(!spec.has("casingReplacements"), name + ": compatible palette unchanged");
                }
                machines++;
            }
        }
        check(machines == (historical ? 25 : 28) && changed.equals(expected.keySet())
                && prior.keySet().equals(expected.keySet()) && explicit.equals(historical ? expected.keySet() : retained),
                "all ten body palettes and exact explicit recoloring scope");
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
    }
}
