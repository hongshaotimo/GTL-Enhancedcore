package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.StructureData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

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
                "antientropy_condensation_center 123 108 69 30 gtlcore:antifreeze_heatproof_machine_casing AEC-1",
                "lucid_etchdreamer 213 203 128 108 gtlcore:iridium_casing LED-1",
                "macro_atomic_resonant_fragment_stripper 189 207 88 64 gtlcore:hyper_mechanical_casing MR-3",
                "quantum_syphon_matrix 121 94 109 64 gtceu:high_power_casing QS-1",
                "titan_crip_earthbore 125 131 100 40 gtlcore:echo_casing TE-1",
                "stellar_confinement_fusion_reactor 211 100 125 40 gtlcore:iridium_casing SF-5",
                "advanced_sps_crafting 87 87 99 68 gtceu:fusion_casing_mk2 ASC-1",
                "super_particle_collider 299 180 207 174 gtlcore:lafium_mechanical_casing SPC-2",
                "huge_incubator 109 98 79 52 gtceu:inert_machine_casing HI-1",
                "arcanic_astrograph 321 213 191 288 gtlcore:dimensionally_transcendent_casing AA-1",
                "door_of_create 285 241 145 8 gtceu:opv_machine_casing DC-1",
                "eye_of_harmony 225 225 225 220 gtlcore:dimensionally_transcendent_casing EH-2",
                "fuxi_bagua_heaven_forging_furnace 185 158 108 96 gtlcore:dimension_injection_casing FX-2",
                "space_infinity_integrated_ore_processor 275 64 134 220 gtlcore:space_elevator_mechanical_casing Meridian-2",
                "stellar_vortex_space_station 451 219 219 6 gtlcore:dimensionally_transcendent_casing two-shores-20261212",
                "lanthanide_refining_hub 57 47 71 64 gtceu:computer_casing LH-1"};
        var replacementIds = new java.util.HashSet<String>();
        var addReplacements = new java.util.HashSet<String>();
        var roster = StructureReview.BOOK.getAsJsonObject("manifestIds");
        String loader = Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/structure/GtlMegastructurePatterns.java"));
        int begin = loader.indexOf("for (String name : new String[]{");
        var matcher = java.util.regex.Pattern.compile("\"([a-z0-9_]+[.]json)\"").matcher(loader.substring(begin, loader.indexOf("})", begin)));
        var files = new java.util.HashSet<String>();
        while (matcher.find()) check(files.add(matcher.group(1)), "unique loader manifest");
        check(files.equals(roster.keySet()) && files.size() == 22, "complete active manifest set");
        for (String file : files) {
            var entries = JsonParser.parseString(Files.readString(root.resolve("gtl/" + file))).getAsJsonObject();
            check(entries.keySet().equals(StructureReview.ids(file)), file + " exact host set");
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
                "arcane_cache_vault",
                "biological_simulation_laboratory",
                "draconic_collapse_core",
                "inferno_cleft_smelting_vault",
                "space_elevator_mkii",
                "space_scaling_instrument",
                "taixu_turbid_array",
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
                "subspace_corridor_nexus_industrial_array", "nexus_satellite_factory_mk1",
                "nexus_satellite_factory_mk2", "nexus_satellite_factory_mk3", "nexus_satellite_factory_mk4",
                "weather_control", "research_station"}) {
            String pattern = "gtl/" + name + ".pattern.gz";
            check(!replacementIds.contains(name) && !Files.exists(root.resolve(pattern))
                            && !Files.exists(root.resolve("hollow/" + pattern))
                            && !hollow.has("/data/gtl_enhancedcore/structures/" + pattern),
                    name + " keeps ADD geometry without a replacement or hollow mask");
        }
        String sal = "suprachronal_assembly_line";
        var line = specs.get(sal);
        var salPath = "gtl/" + sal + ".pattern.gz";
        StructureReview.verify(sal, line, root.resolve(salPath));
        check(replacementIds.size() == 76 && replacementIds.contains(sal)
                && StructureReview.ids("upgrades_20261102.json").contains(sal)
                && line.get("namespace").getAsString().equals("gtceu")
                && line.get("sourceRevision").getAsString().equals("SAL-4")
                && line.get("size").toString().equals("[71,71,157]")
                && line.get("controllerPosition").toString().equals("[35,35,156]")
                && line.getAsJsonObject("counts").get("#").getAsInt() == 196
                && line.get("sourceCounts").equals(line.get("counts"))
                && !hollow.has("/data/gtl_enhancedcore/structures/" + salPath)
                && !Files.exists(root.resolve("hollow/" + salPath)), "SAL-4 has a separate GTCEu grid without hollowing");
        checkHistoricalBatch();
        long volume = 0, removed = 0;
        for (String row : rows) {
            String[] columns = row.split(" "); String name = columns[0]; var spec = specs.get(name);
            String revision = columns[6];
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
            Path pattern=root.resolve(resource+".pattern.gz");
            StructureReview.verify(name, spec, pattern);
            var mask = hollow.getAsJsonObject("/data/gtl_enhancedcore/structures/" + resource + ".pattern.gz");
            check(mask == null || (mask.get("removed").getAsInt() == 0
                    && (!mask.has("optimizedResource") || revision.equals("SF-5"))), name + " no secondary deletion");
            if (revision.equals("DC-1") || revision.equals("Meridian-2") || revision.equals("EH-2") || revision.equals("AA-1")) {
                check(!hollow.has("/data/gtl_enhancedcore/structures/" + resource + ".pattern.gz")
                        && spec.get("sourceCounts").equals(spec.get("counts"))
                        && spec.getAsJsonObject("hiddenRemoval").get("removed").getAsInt() == 0, name + " keeps all physical blocks");
            }
            if (revision.equals("SF-5")) checkFusion(root, pattern, spec, hollow);
            int[] histogram = new int[128];
            int[] depth = {0};
            StructureData.read(Files.newInputStream(pattern)).forEachAisle(aisle -> {
                check(aisle.length == Integer.parseInt(columns[2]), name + " live height");
                for (String lineText : aisle) {
                    check(lineText.length() == Integer.parseInt(columns[1]), name + " live width");
                    for (int i=0; i<lineText.length(); i++) histogram[lineText.charAt(i)]++;
                }
                depth[0]++;
            });
            check(depth[0] == Integer.parseInt(columns[3]), name + " live depth");
            var counts = new HashMap<String,Integer>();
            for (int i=0; i<histogram.length; i++) if (histogram[i]>0) counts.put(String.valueOf((char)i),histogram[i]);
            var palette = new java.util.HashSet<>(spec.getAsJsonObject("bindings").keySet());
            if (revision.equals("SF-5")) check(palette.add(" "), "SF-5 wildcard comes from StructurePatterns.start");
            check(counts.keySet().equals(palette) && counts.keySet().equals(spec.getAsJsonObject("counts").keySet()),
                    name + " exact live palette");
            check(counts.get(controller)==1 && counts.get(hatch)==ports,name+" unique controller and all marked ports");
            var hidden=spec.getAsJsonObject("hiddenRemoval");
            var oldCounts=spec.getAsJsonObject("sourceCounts");
            boolean recordedRemoval = !java.util.Set.of("LED-1","MR-3","LH-1").contains(revision);
            check(recordedRemoval == (hidden != null) && (oldCounts != null) == !revision.equals("MR-3"),
                    name + " exact accounting fields");
            int deleted = recordedRemoval ? hidden.get("removed").getAsInt() : 0;
            if (recordedRemoval) check(deleted == 0 && hidden.getAsJsonObject("removedBySymbol").size() == 0,
                    name + " no hidden physical deletions");
            removed += deleted;
            int removedSum=0;
            for (var entry : counts.entrySet()) {
                String symbol = entry.getKey();
                check(spec.getAsJsonObject("counts").get(symbol).getAsInt()==entry.getValue(), name+" final count "+symbol);
                check(StructureReview.evidence(name).getAsJsonObject("materials").has(symbol), name + " decoded source " + symbol);
            }
            // MR-3 has no sourceCounts field. Its entire grid was compared to the decoded schematic.
            if (oldCounts != null) for(var entry:oldCounts.entrySet()) {
                String symbol=entry.getKey(); int before=entry.getValue().getAsInt(), after=counts.getOrDefault(symbol,0);
                if (symbol.equals(".") && revision.equals("SF-5")) {
                    check(before == 2580078 && after == 2427831 && counts.get(" ") == 47372
                            && before - after - counts.get(" ") == 213*103*125 - 211*100*125, "SF-5 air-only crop");
                    continue;
                }
                int difference=symbol.equals(" ")?after-before:before-after;
                check(difference>=0,name+" deletion-only geometry");
                if(symbol.equals(" "))check(difference==deleted,name+" deleted cells become any");
                else {
                    removedSum+=difference;
                    check(difference==0,name+" every physical cell retained, including functional and stateful cells");
                }
            }
            check(removedSum==deleted,name+" removal total");
        }
        // All 16 current imports retain every physical source cell. SF-5 trims only air.
        check(volume == 89_887_780L, "retained geometry volume: " + volume);
        check(removed == 0L, "retained removal total: " + removed);
        check(specs.get("advanced_sps_crafting").get("minimumCasing").getAsInt()==162,"SPS minimum fixed casings retained");
        String preview=Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/structure/StellarVortexStructure.java"));
        check(preview.contains("width-1-x") && preview.contains("depth-1-z") && !preview.contains("new BlockInfo[199]"),"station preview follows actual imported dimensions");
        return checks;
    }
    /** Replay the independently verified archive receipt separately from the current specifications. */
    private static void checkHistoricalBatch() throws Exception {
        var root = StructureReview.ROOT.resolve("fbf21ad");
        var report = Files.readString(root.resolve("historical-replay.json")).replace("\r\n", "\n");
        check(StructureReview.hash(report.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .equals("f90ec2a70916c303d20d16e78d9b171f65df30a2f6ce3219f0863ed7c90e5b6b"), "pinned historical NBT receipt");
        var result = JsonParser.parseString(report).getAsJsonObject();
        var ids = new java.util.HashSet<String>();
        long cells = 0, removed = 0;
        for (var row : result.getAsJsonArray("rows")) {
            var entry = row.getAsJsonObject();
            check(ids.add(entry.get("id").getAsString()), "unique historical batch id");
            cells += entry.get("cells").getAsLong();
            removed += entry.get("removed").getAsLong();
        }
        check(ids.size() == 16 && cells == 76_815_389L && removed == 292_125L, "historical batch totals");
        String name = "lanthanide_refining_hub";
        var hub = result.getAsJsonObject("hub");
        var spec = JsonParser.parseString(Files.readString(root.resolve(name + ".json"))).getAsJsonObject();
        check(spec.get("size").toString().equals("[57,45,71]") && spec.get("sourceRevision").getAsString().equals("user-request-20261102")
                && spec.get("sourceSha256").equals(hub.get("source"))
                && StructureReview.hash(Files.readAllBytes(root.resolve(name + ".schem"))).equals(hub.get("source").getAsString()),
                "historical 45-row hub original");
        byte[] payload;
        try (var input = new java.util.zip.GZIPInputStream(Files.newInputStream(root.resolve(name + ".pattern.gz")))) {
            payload = input.readAllBytes();
        }
        check(StructureReview.hash(payload).equals(hub.get("after").getAsString())
                && hub.get("after").equals(spec.get("sha256")), "historical hub after removal");
        var tally = new HashMap<String,Integer>();
        var mask = new byte[(57 * 45 * 71 + 7) / 8];
        for (var position : hub.getAsJsonArray("XYZsymbol")) {
            var xyz = position.getAsJsonArray();
            int x = xyz.get(0).getAsInt(), y = xyz.get(1).getAsInt(), z = xyz.get(2).getAsInt();
            check(x >= 0 && x < 57 && y >= 0 && y < 45 && z >= 0 && z < 71, "historical hub coordinate");
            int index = (z * 45 + y) * 57 + x;
            int offset = "57 45 71\n".length() + (z * 45 + y) * 58 + x;
            check(payload[offset] == ' ', "unique historical deletion position");
            String symbol = xyz.get(3).getAsString();
            tally.merge(symbol, 1, Integer::sum);
            payload[offset] = (byte)symbol.charAt(0);
            mask[index / 8] |= (byte)(128 >> (index % 8));
        }
        check(tally.equals(java.util.Map.of("D", 19, "F", 74, "G", 32))
                && StructureReview.hash(mask).equals(hub.get("mask").getAsString())
                && StructureReview.hash(payload).equals(hub.get("raw").getAsString())
                && hub.get("raw").equals(spec.get("rawPatternSha256")), "all 125 historical hub removals");
    }

    private static void checkFusion(Path root, Path pattern, JsonObject spec, JsonObject hollow) throws Exception {
        // SF-5 blueprint/handoff.json: the source faces -Z, with two 5 x 4 banks around the controller.
        check(spec.getAsJsonArray("sourceSize").equals(JsonParser.parseString("[213,103,125]"))
                        && spec.getAsJsonArray("trimOffsetXYZ").equals(JsonParser.parseString("[1,0,0]"))
                        && spec.getAsJsonArray("sourceController").equals(JsonParser.parseString("[106,10,0]"))
                        && spec.getAsJsonArray("sourceNormal").equals(JsonParser.parseString("[0,0,-1]"))
                        && spec.getAsJsonArray("controllerPosition").equals(JsonParser.parseString("[105,10,124]")),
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
                        && Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/structure/StructurePatterns.java"))
                            .contains("builder.where(' ', com.gregtechceu.gtceu.api.pattern.Predicates.any())")
                        && Files.readString(Path.of("src/main/java/com/gtl/enhancedcore/common/data/machines/multiblock/GTLStructures.java"))
                            .split("public static BlockPattern stellarConfinementFusionReactor")[1].split("[.]build[(][)]")[0]
                            .contains(".where('.', Predicates.air())"), "SF-5 exact hollow copy, mandatory air and wildcard");
        int[] depth = {0};
        StructureData.read(Files.newInputStream(pattern)).forEachAisle(rows -> {
            check(rows.length == 100, "SF-5 height");
            for (String row : rows) check(row.length() == 211, "SF-5 width");
            if (depth[0]++ != 124) return;
            check(rows[10].charAt(105) == 'C', "SF-5 front controller");
            for (int y = 8; y <= 11; y++) {
                check(rows[y].startsWith("XXXXX", 96) && rows[y].startsWith("XXXXX", 110),
                        "SF-5 symmetric port banks at y=" + y);
            }
        });
        check(depth[0] == 125, "SF-5 depth");
    }

    private static void check(boolean okay,String message) { if(!okay)throw new AssertionError(message);checks++; }
}
