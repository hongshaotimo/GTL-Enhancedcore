package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.StructureData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** User-selected blueprints, deletion accounting and protected functional cells. */
final class RequestedStructureBatchRegression {
    private static int checks;
    static int run() throws Exception {
        checks = 0;
        Path root = Path.of("src/main/resources/data/gtl_enhancedcore/structures");
        var specs = new HashMap<String,JsonObject>();
        for (String file : new String[]{"upgrades.json", "lucid_etchdreamer.json", "super_particle_collider.json", "upgrades_20261102.json"}) {
            var entries = JsonParser.parseString(Files.readString(root.resolve("gtl/" + file))).getAsJsonObject();
            for (var entry : entries.entrySet()) specs.put(entry.getKey(), entry.getValue().getAsJsonObject());
        }
        String[] own = {"stellar_confinement_fusion_reactor", "stellar_vortex_space_station", "lanthanide_refining_hub"};
        for (String name : own) specs.put(name, JsonParser.parseString(Files.readString(root.resolve(name + ".json"))).getAsJsonObject());
        String[] rows = {
                "antientropy_condensation_center 121 87 97 30 gtlcore:antifreeze_heatproof_machine_casing",
                "lucid_etchdreamer 175 175 175 108 gtlcore:iridium_casing",
                "macro_atomic_resonant_fragment_stripper 101 101 59 184 gtlcore:hyper_mechanical_casing",
                "quantum_syphon_matrix 73 69 73 194 gtceu:high_power_casing",
                "titan_crip_earthbore 109 157 109 116 gtlcore:echo_casing",
                "stellar_confinement_fusion_reactor 213 103 125 40 gtlcore:iridium_casing",
                "advanced_sps_crafting 73 77 73 68 gtceu:fusion_casing_mk2",
                "super_particle_collider 131 55 139 174 gtlcore:lafium_mechanical_casing",
                "huge_incubator 59 68 59 394 gtceu:inert_machine_casing",
                "arcanic_astrograph 321 213 191 288 gtlcore:dimensionally_transcendent_casing",
                "door_of_create 285 241 145 8 gtceu:opv_machine_casing",
                "eye_of_harmony 225 225 225 220 gtlcore:dimensionally_transcendent_casing",
                "fuxi_bagua_heaven_forging_furnace 157 182 162 186 gtlcore:dimension_injection_casing",
                "space_infinity_integrated_ore_processor 275 64 134 220 gtlcore:space_elevator_mechanical_casing",
                "stellar_vortex_space_station 451 219 219 6 gtlcore:dimensionally_transcendent_casing",
                "lanthanide_refining_hub 57 45 71 64 gtceu:computer_casing"};
        var replacementIds = new java.util.HashSet<String>();
        var addReplacements = new java.util.HashSet<String>();
        for (String file : new String[]{"manifest.json", "upgrades.json", "upgrades_20260927.json",
                "lucid_etchdreamer.json", "super_particle_collider.json", "upgrades_20261013.json", "upgrades_20261102.json"}) {
            var entries = JsonParser.parseString(Files.readString(root.resolve("gtl/" + file))).getAsJsonObject();
            for (var entry : entries.entrySet()) {
                var spec = entry.getValue().getAsJsonObject();
                String id = (spec.has("namespace") ? spec.get("namespace").getAsString() : "gtceu") + ":" + entry.getKey();
                String controller = spec.has("controller") ? spec.get("controller").getAsString() : "@";
                for (var bindingEntry : spec.getAsJsonObject("bindings").entrySet()) {
                    if (bindingEntry.getKey().equals(controller)) continue;
                    var binding = bindingEntry.getValue().getAsJsonObject();
                    for (String candidate : new String[]{"block", "fallback", "preview"})
                        check(!binding.has(candidate) || !binding.get(candidate).getAsString().equals(id),
                                id + " non-controller cell cannot use its own controller: " + bindingEntry.getKey());
                }
                check(replacementIds.add(entry.getKey()) && (id.startsWith("gtceu:") || id.startsWith("gtladditions:")),
                        id + " is a unique supported replacement");
                check(Files.isRegularFile(root.resolve("gtl/" + entry.getKey() + ".pattern.gz")), id + " has a packaged blueprint");
                if (id.startsWith("gtladditions:")) addReplacements.add(entry.getKey());
            }
        }
        check(addReplacements.equals(java.util.Set.of(
                "arcanic_astrograph",
                "forge_of_the_antichrist",
                "helioflare_power_forge",
                "heliofluix_melting_core",
                "heliofusion_exoticizer",
                "heliothermal_plasma_fabricator",
                "heliophase_leyline_crystallizer",
                "antientropy_condensation_center",
                "lucid_etchdreamer",
                "macro_atomic_resonant_fragment_stripper",
                "quantum_syphon_matrix",
                "skeleton_shift_rift_engine",
                "titan_crip_earthbore",
                "fuxi_bagua_heaven_forging_furnace",
                "space_infinity_integrated_ore_processor")), "Every supported ADD blueprint is retained");
        var hollow = JsonParser.parseString(Files.readString(root.resolve("hollow/manifest.json")))
                .getAsJsonObject().getAsJsonObject("resources");
        for (String name : new String[]{
                "dimensionally_transcendent_chemical_plant", "exotic_chemical_complex",
                "heart_of_the_universe", "heart_of_the_cosmos", "apocalyptic_torsion_quantum_matrix", "apocalyptic_quantum_warp_matrix",
                "suprachronal_assembly_line", "subspace_corridor_nexus_industrial_array", "nexus_satellite_factory_mk1",
                "nexus_satellite_factory_mk2", "nexus_satellite_factory_mk3", "nexus_satellite_factory_mk4",
                "weather_control", "research_station"}) {
            String pattern = "gtl/" + name + ".pattern.gz";
            check(!replacementIds.contains(name) && !Files.exists(root.resolve(pattern))
                            && !Files.exists(root.resolve("hollow/" + pattern))
                            && !hollow.has("/data/gtl_enhancedcore/structures/" + pattern),
                    name + " keeps ADD geometry without a replacement or hollow mask");
        }
        long volume = 0, removed = 0;
        for (String row : rows) {
            String[] columns = row.split(" "); String name = columns[0]; var spec = specs.get(name);
            String revision = switch (name) {
                case "arcanic_astrograph" -> "AA-1";
                case "door_of_create" -> "DC-1";
                case "eye_of_harmony" -> "EH-2";
                case "space_infinity_integrated_ore_processor" -> "Meridian-2";
                case "stellar_confinement_fusion_reactor" -> "SF-5";
                case "stellar_vortex_space_station" -> "two-shores-20261212";
                default -> "user-request-20261102";
            };
            check(spec != null && spec.get("sourceRevision").getAsString().equals(revision), name + " current source revision");
            long cells = 1;
            for (int i=0;i<3;i++) { int size=Integer.parseInt(columns[i+1]); cells*=size; check(spec.getAsJsonArray("size").get(i).getAsInt()==size,name+" source dimensions"); }
            volume += cells;
            String casing = columns[5], controller = spec.get("controller").getAsString(), hatch = spec.getAsJsonArray("hatches").get(0).getAsString();
            int ports = Integer.parseInt(columns[4]);
            check(spec.get("diamondOreMarkers").getAsInt()==ports && spec.get("hatchFallback").getAsString().equals(casing),name+" requested hatch fallback");
            String resource = switch(name) {
                case "stellar_confinement_fusion_reactor" -> "stellarconfinementfusionreactorstructure";
                case "stellar_vortex_space_station", "lanthanide_refining_hub" -> name;
                default -> "gtl/"+name;
            };
            Path pattern=root.resolve(resource+".pattern.gz"); byte[] payload;
            try(var input=new GZIPInputStream(Files.newInputStream(pattern))) { payload=input.readAllBytes(); }
            check(hash(payload).equals(spec.get("sha256").getAsString()),name+" final resource digest");
            check(hash(Files.readAllBytes(Path.of(spec.get("sourceSchematic").getAsString()))).equals(spec.get("sourceSha256").getAsString()),name+" original schematic retained");
            if (revision.equals("DC-1") || revision.equals("Meridian-2") || revision.equals("EH-2") || revision.equals("AA-1")) {
                check(!hollow.has("/data/gtl_enhancedcore/structures/" + resource + ".pattern.gz")
                        && spec.get("sourceCounts").equals(spec.get("counts"))
                        && spec.getAsJsonObject("hiddenRemoval").get("removed").getAsInt() == 0, name + " keeps all physical blocks");
            }
            if (revision.equals("SF-5")) checkFusion(root, pattern, spec, hollow);
            var counts=new HashMap<String,Integer>();
            StructureData.read(Files.newInputStream(pattern)).forEachAisle(aisle->{for(String line:aisle)for(char symbol:line.toCharArray())counts.merge(String.valueOf(symbol),1,Integer::sum);});
            check(counts.keySet().equals(spec.getAsJsonObject("bindings").keySet()),name+" exact live palette");
            check(counts.get(controller)==1 && counts.get(hatch)==ports,name+" unique controller and all marked ports");
            var hidden=spec.getAsJsonObject("hiddenRemoval"); var oldCounts=spec.getAsJsonObject("sourceCounts"); int deleted=hidden.get("removed").getAsInt(); removed+=deleted;
            int removedSum=0;
            for(var entry:counts.entrySet())check(spec.getAsJsonObject("counts").get(entry.getKey()).getAsInt()==entry.getValue(),name+" final count "+entry.getKey());
            for(var entry:oldCounts.entrySet()) {
                String symbol=entry.getKey(); int before=entry.getValue().getAsInt(), after=counts.getOrDefault(symbol,0);
                int difference=symbol.equals(" ")?after-before:before-after;
                check(difference>=0,name+" deletion-only geometry");
                if(symbol.equals(" "))check(difference==deleted,name+" deleted cells become any");
                else {
                    removedSum+=difference;
                    int recorded=hidden.getAsJsonObject("removedBySymbol").has(symbol)?hidden.getAsJsonObject("removedBySymbol").get(symbol).getAsInt():0;
                    check(difference==recorded,name+" audited removal count");
                    var binding=spec.getAsJsonObject("bindings").getAsJsonObject(symbol);
                    if(binding!=null && (!binding.get("mode").getAsString().equals("literal")
                            || binding.get("block").getAsString().contains("coil") || binding.getAsJsonObject("properties").size()>0))
                        check(before==after,name+" functional/stateful cells retained");
                }
            }
            check(removedSum==deleted,name+" removal total");
        }
        // 16 retained imports. DC-1, AA-1, EH-2, Meridian-2 and SF-5 keep every physical cell.
        check(volume == 76_815_389L, "retained geometry volume: " + volume);
        check(removed == 292_125L, "retained removal total: " + removed);
        check(specs.get("advanced_sps_crafting").get("minimumCasing").getAsInt()==162,"SPS minimum fixed casings retained");
        String preview=Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/structure/StellarVortexStructure.java"));
        check(preview.contains("width-1-x") && preview.contains("depth-1-z") && !preview.contains("new BlockInfo[199]"),"station preview follows actual imported dimensions");
        return checks;
    }
    private static void checkFusion(Path root, Path pattern, JsonObject spec, JsonObject hollow) throws Exception {
        // SF-5 blueprint/handoff.json: the source faces -Z, with two 5 x 4 banks around the controller.
        check(spec.getAsJsonArray("sourceController").equals(JsonParser.parseString("[106,10,0]"))
                        && spec.getAsJsonArray("sourceNormal").equals(JsonParser.parseString("[0,0,-1]"))
                        && spec.getAsJsonArray("controllerPosition").equals(JsonParser.parseString("[106,10,124]")),
                "SF-5 controller transform");
        var bindings = spec.getAsJsonObject("bindings");
        check(bindings.getAsJsonObject("C").get("mode").getAsString().equals("controller")
                        && bindings.getAsJsonObject("X").get("mode").getAsString().equals("hatch")
                        && bindings.getAsJsonObject("X").get("fallback").equals(spec.get("hatchFallback"))
                        && bindings.getAsJsonObject(".").get("mode").getAsString().equals("air")
                        && !bindings.has(" "), "SF-5 controller, iridium ports and required air");
        var entry = hollow.getAsJsonObject("/data/gtl_enhancedcore/structures/" + pattern.getFileName());
        check(Files.mismatch(pattern, root.resolve("hollow").resolve(pattern.getFileName())) == -1
                        && entry.get("sourceSha256").equals(spec.get("sha256"))
                        && entry.get("optimizedSha256").equals(spec.get("sha256"))
                        && entry.get("removed").getAsInt() == 0
                        && spec.get("sourceCounts").equals(spec.get("counts")), "SF-5 exact hollow copy");
        int[] depth = {0};
        StructureData.read(Files.newInputStream(pattern)).forEachAisle(rows -> {
            check(rows.length == 103, "SF-5 height");
            for (String row : rows) check(row.length() == 213, "SF-5 width");
            if (depth[0]++ != 124) return;
            check(rows[10].charAt(106) == 'C', "SF-5 front controller");
            for (int y = 8; y <= 11; y++) {
                check(rows[y].startsWith("XXXXX", 97) && rows[y].startsWith("XXXXX", 111),
                        "SF-5 symmetric port banks at y=" + y);
            }
        });
        check(depth[0] == 125, "SF-5 depth");
    }

    private static String hash(byte[] bytes) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
    private static void check(boolean okay,String message) { if(!okay)throw new AssertionError(message);checks++; }
}
