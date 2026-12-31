package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.world.plot.CampusPresetRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Checks translations reached through preset IDs, including pages beyond the layout tab. */
final class CampusPresetTranslationsRegression {
    private static int checks;

    static int run() throws Exception {
        checks = 0;
        String screen = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/client/plot/CreateWorldPlotScreen.java"));
        var calls = Pattern.compile("presetHint\\([^\\n]*?,\\s*\"([^\"]+)\"\\)").matcher(screen);
        Set<String> suffixes = new HashSet<>();
        while (calls.find()) suffixes.add(calls.group(1));
        check(suffixes.containsAll(Set.of("ae_hint", "districts_hint", "controller_hint", "authored", "materials")),
                "Preset translation coverage includes layout, roads and materials page calls");

        for (String locale : List.of("zh_cn", "en_us")) {
            JsonObject language = JsonParser.parseString(Files.readString(Path.of(
                    "src/main/resources/assets/gtl_enhancedcore/lang/" + locale + ".json"))).getAsJsonObject();
            for (String key : List.of("planned_map", "planned_and_live", "pending"))
                translated(language, "gtl_enhancedcore.campus.teleport." + key, locale);
            String prefix = "gtl_enhancedcore.create_world_plot.";
            for (String key : List.of("campus_selected_status", "gallery_build_note", "gallery_overview",
                    "gallery_overview_size", "gallery_overview_hint", "gallery_map_tip", "gallery_empty", "gallery_built",
                    "gallery_empty_detail", "gallery_built_detail", "gallery_controls", "gallery_zoom",
                    "gallery_return", "gallery_previous", "gallery_next")) translated(language, prefix + key, locale);
            for (var definition : CampusPresetRegistry.definitions()) {
                translated(language, definition.nameKey(), locale);
                translated(language, definition.descriptionKey(), locale);
                String preset = prefix + definition.id() + "_";
                translated(language, preset + "verse", locale);
                translated(language, preset + "courts", locale);
                album(definition, language, locale, preset);
                for (String suffix : suffixes)
                    translated(language, "gtl_enhancedcore.create_world_plot." + definition.id() + "_" + suffix, locale);
            }
        }
        return checks;
    }

    private static void album(CampusPresetRegistry.Definition definition, JsonObject language,
                              String locale, String prefix) throws Exception {
        Path assets = Path.of("src/main/resources/assets/gtl_enhancedcore/campus", definition.id());
        var album = JsonParser.parseString(Files.readString(assets.resolve("album.json"))).getAsJsonArray();
        var bounds = JsonParser.parseString(Files.readString(Path.of("src/main/resources" + definition.layoutResource())))
                .getAsJsonObject().getAsJsonArray("bounds");
        Set<String> keys = new HashSet<>();
        int built = 0;
        for (var item : album) {
            var photo = item.getAsJsonObject();
            String key = photo.get("key").getAsString();
            check(key.matches("[a-z0-9_]+") && keys.add(key), "Unique photo key for " + definition.id());
            translated(language, prefix + "photo_" + key, locale);
            int x = photo.get("x").getAsInt(), z = photo.get("z").getAsInt();
            check(x >= bounds.get(0).getAsInt() && x <= bounds.get(2).getAsInt()
                    && z >= bounds.get(1).getAsInt() && z <= bounds.get(3).getAsInt(), "Map marker for " + key);
            if (photo.get("built").getAsBoolean()) built++;
            if (locale.equals("zh_cn")) {
                var image = javax.imageio.ImageIO.read(assets.resolve(key + ".jpg").toFile());
                check(image != null && image.getWidth() == 1920 && image.getHeight() == 1080,
                        "Full HD screenshot for " + definition.id() + "/" + key);
            }
        }
        check(built == 5 && album.size() == 10 && !album.get(0).getAsJsonObject().get("built").getAsBoolean(),
                "Five arrival views, five examples, arrival view first for " + definition.id());
    }

    private static void translated(JsonObject language, String key, String locale) {
        check(language.has(key) && language.get(key).isJsonPrimitive()
                        && language.get(key).getAsJsonPrimitive().isString()
                        && !language.get(key).getAsString().isBlank()
                        && !language.get(key).getAsString().equals(key),
                locale + " resolves preset translation " + key);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
