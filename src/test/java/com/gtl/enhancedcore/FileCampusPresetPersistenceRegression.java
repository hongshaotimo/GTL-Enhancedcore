package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.world.campus.CampusPlanAccess;
import com.gtl.enhancedcore.common.world.personalplot.PersonalPlotStore;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import com.gtl.enhancedcore.common.world.plot.PlotPresetShare;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import com.gtl.enhancedcore.common.world.plot.PlotSettingsCodec;
import com.mojang.serialization.JsonOps;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/** File references have a distinct v4 format while every published nineteen-field recipe stays v3. */
final class FileCampusPresetPersistenceRegression {
    private static int checks;

    public static void main(String[] args) throws Exception {
        System.out.println("Campus persistence checks: " + run());
    }

    static int run() throws Exception {
        checks = 0;
        {
            var ordinary = PlotSettings.defaults();
            JsonObject json = JsonParser.parseString(PlotPresetShare.encode(ordinary)).getAsJsonObject();
            check(json.get("version").getAsInt() == 3 && json.getAsJsonObject("settings").size() == 19
                            && !json.getAsJsonObject("settings").has("campus_preset_id") && ordinary.campusPresetId().isEmpty(),
                    "Published and free-plot shares preserve their original exact v3 field set");
            var dimension = PersonalPlotStore.dimensionJson(ordinary).getAsJsonObject("generator").getAsJsonObject("settings");
            check(!dimension.has("campus_preset_id") && !dimension.getAsJsonObject("geometry_extras").has("campus_preset_id"),
                    "Ordinary dimension JSON does not gain an empty preset-reference field");
            check(PlotSettingsCodec.CODEC.parse(JsonOps.INSTANCE, dimension).result().orElseThrow().equals(ordinary),
                    "An ordinary dimension with no file ID still decodes to its original named generation");
        }
        for (var definition : CampusPresetRegistry.definitions()) {
            var settings = PlotSettings.fileCampus(definition.id());
            String text = PlotPresetShare.encode(settings);
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            check(settings.isCampus() && settings.roadStyle() == PlotSettings.RoadStyle.CAMPUS_FILE
                            && settings.campusPresetId().equals(definition.id()), "The requested file identity is explicit");
            check(CampusPlanAccess.of(settings) == CampusPlanAccess.of(PlotPresetShare.decode(text)),
                    "Repeated transported opens of one file preset use its own cached plan");
            check(json.get("version").getAsInt() == 4 && json.getAsJsonObject("settings").size() == 20
                            && json.getAsJsonObject("settings").get("campus_preset_id").getAsString().equals(definition.id()),
                    "File preset export uses v4 with one explicit registry reference");
            check(PlotPresetShare.decode(text).equals(settings) && PlotPresetShare.decodeStored(text).equals(settings)
                            && PlotPresetShare.encode(PlotPresetShare.decode(text)).equals(text),
                    "File preset share, persistent read and canonical export preserve the same complete settings");
            var encoded = PlotSettingsCodec.CODEC.encodeStart(JsonOps.INSTANCE, settings).result().orElseThrow().getAsJsonObject();
            check(!encoded.has("campus_preset_id")
                            && encoded.getAsJsonObject("geometry_extras").get("campus_preset_id").getAsString().equals(definition.id())
                            && PlotSettingsCodec.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow().equals(settings),
                    "Actual world codec keeps the file ID inside geometry_extras");
            check(settings.withMachineFrames(true).withLineStyle(PlotSettings.LineStyle.SOLID)
                            .withGroundBlock("minecraft:cyan_concrete").withPlotEdgeWidth(2).campusPresetId().equals(definition.id()),
                    "Ordinary settings edits preserve the file identity");
            check(settings.withRoadStyle(PlotSettings.RoadStyle.HIGHWAY).campusPresetId().isEmpty(),
                    "Leaving file mode removes its reference instead of attaching it to an unrelated layout");
            rejected(text, root -> root.addProperty("version", 3), "schema");
            rejected(text, root -> root.getAsJsonObject("settings").remove("campus_preset_id"), "schema");
            rejected(text, root -> root.getAsJsonObject("settings").addProperty("road_style", "HIGHWAY"), "settings");
            for (String id : List.of("", "missing_preset", "../natural_woodland_v11", "NATURAL_WOODLAND_V11", "natural_woodland_v11 "))
                rejected(text, root -> root.getAsJsonObject("settings").addProperty("campus_preset_id", id), "settings");
            rejected(text, root -> root.getAsJsonObject("settings").addProperty("campus_preset_id", false), "schema");
            rejected(text, root -> root.getAsJsonObject("settings").add("campus_preset_id", new JsonObject()), "schema");
            rejected(text, root -> root.getAsJsonObject("settings").add("campus_preset_id", com.google.gson.JsonNull.INSTANCE), "schema");
        }
        String ordinary = PlotPresetShare.encode(PlotSettings.defaults());
        rejected(ordinary, root -> root.getAsJsonObject("settings").addProperty("campus_preset_id", ""), "schema");
        rejected(ordinary, root -> root.getAsJsonObject("settings").addProperty("road_style", "CAMPUS_FILE"), "settings");
        rejected(ordinary, root -> root.addProperty("version", 4), "schema");
        rejectConstruction(() -> PlotSettings.defaults().withRoadStyle(PlotSettings.RoadStyle.CAMPUS_FILE));
        rejectConstruction(() -> PlotSettings.fileCampus("missing_preset"));
        storedIsolation();
        return checks;
    }

    private static void storedIsolation() throws Exception {
        var root = Files.createTempDirectory("gtl-file-campus-persistence-");
        UUID previousOwner = UUID.fromString("00fac700-0000-4000-8000-000000000010");
        Map<UUID, byte[]> snapshots = new LinkedHashMap<>();
        try {
            PersonalPlotStore.write(root, PersonalPlotStore.read(root).create(previousOwner, PlotSettings.defaults()));
            snapshots.put(previousOwner, Files.readAllBytes(PersonalPlotStore.packPath(root, previousOwner)));
            int index = 0;
            for (var definition : CampusPresetRegistry.definitions()) {
                var file = PlotSettings.fileCampus(definition.id());
                PersonalPlotStore.write(root, PersonalPlotStore.read(root).withTemplate(file));
                UUID owner = new UUID(0x00fac70000004000L, 0x8000000000000020L + index++);
                var selected = PersonalPlotStore.read(root);
                check(selected.template().equals(file), "The actual server template file retains its file-preset ID across restart");
                PersonalPlotStore.write(root, selected.create(owner, selected.template()));
                var reopened = PersonalPlotStore.read(root);
                check(reopened.worlds().get(owner).equals(file) && reopened.worlds().get(previousOwner).equals(PlotSettings.defaults()),
                        "New file worlds and ordinary worlds remain distinct after restart");
                try (var zip = new ZipFile(PersonalPlotStore.packPath(root, owner).toFile(), StandardCharsets.UTF_8)) {
                    String path = "data/gtl_enhancedcore/dimension/" + PersonalPlotStore.dimensionPath(owner) + ".json";
                    try (var input = zip.getInputStream(zip.getEntry(path))) {
                        var dimension = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                        var values = dimension.getAsJsonObject("generator").getAsJsonObject("settings");
                        check(!values.has("campus_preset_id")
                                        && values.getAsJsonObject("geometry_extras").get("campus_preset_id").getAsString().equals(definition.id()),
                                "The real owner ZIP stores the reference at the actual startup codec path");
                        check(PlotSettingsCodec.CODEC.parse(JsonOps.INSTANCE, values).result().orElseThrow().equals(file),
                                "The startup codec can read the actual newly published file-preset dimension ZIP");
                    }
                }
                for (var old : snapshots.entrySet()) check(Arrays.equals(old.getValue(), Files.readAllBytes(PersonalPlotStore.packPath(root, old.getKey()))),
                        "Selecting and creating another file preset leaves every earlier owner ZIP byte-for-byte unchanged");
                snapshots.put(owner, Files.readAllBytes(PersonalPlotStore.packPath(root, owner)));
            }
            PersonalPlotStore.write(root, PersonalPlotStore.read(root).withTemplate(PlotSettings.defaults()));
            var restarted = PersonalPlotStore.read(root);
            check(restarted.worlds().size() == snapshots.size(), "Returning to an ordinary template preserves every existing dimension");
            for (var old : snapshots.entrySet()) check(Arrays.equals(old.getValue(), Files.readAllBytes(PersonalPlotStore.packPath(root, old.getKey()))),
                    "A later ordinary template does not rewrite any published file-based dimension");
        } finally {
            try (var files = Files.walk(root)) { for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file); }
        }
    }
    private static void rejected(String text, Consumer<JsonObject> mutation, String expected) {
        var json = JsonParser.parseString(text).getAsJsonObject(); mutation.accept(json);
        for (boolean stored : List.of(false, true)) {
            try {
                if (stored) PlotPresetShare.decodeStored(json.toString()); else PlotPresetShare.decode(json.toString());
                throw new AssertionError("A malformed, unknown or cross-version file reference was accepted");
            } catch (PlotPresetShare.ShareException invalid) {
                check(expected.equals(invalid.errorKey()), "The invalid file reference is rejected at the correct schema/settings boundary");
            }
        }
    }
    private static void rejectConstruction(Runnable action) {
        try { action.run(); throw new AssertionError("Missing or unknown file ID was accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); checks++; }
}
