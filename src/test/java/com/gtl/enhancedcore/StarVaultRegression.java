package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotLayout;
import com.gtl.enhancedcore.common.world.plot.PlotPresetShare;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.util.Map;
import java.util.stream.Collectors;

/** The manifest, terrain sampler and constructor must agree about clearances. */
final class StarVaultRegression {
    private static int checks;
    private StarVaultRegression() {}

    private static Map<String, Long> schedule(FileCampus campus) {
        return campus.markers().stream().collect(Collectors.groupingBy(m -> m.plot().id(), Collectors.counting()));
    }

    static int run() {
        checks = 0;
        var campus = FileCampus.of("star_vault_v1");
        var settings = PlotSettings.fileCampus(campus.id());
        require(settings.surfaceY() == -12 && settings.bedrockY() == -64);
        require(PlotPresetShare.decode(PlotPresetShare.encode(settings)).equals(settings));
        require(campus.plots().size() == 196 && campus.markers().size() == 436);
        require(schedule(campus).equals(schedule(FileCampus.of("tidal_harbor_v1"))));
        require(campus.minimumDepth() == 52 && campus.maxHeight() == 328);
        // The voltage tier shown in the search UI is independent of structure expansion.
        require(campus.planningTier("gtl_enhancedcore:me_ore_processing_center") == 2);
        require(campus.plots().stream().filter(p -> p.id().equals("gtl_enhancedcore:me_ore_processing_center"))
                .anyMatch(p -> p.contains(0,385) && p.width() == 129 && p.height() == 69 && p.depth() == 133));
        require(settings.withLevels(-61, -9).surfaceY() + campus.maxHeight() == 319);
        checkEarthbore(campus, settings);
        checkEarthbore(campus, settings.withLevels(-61, -9));
        rejectHeight(settings, -64, -13);
        rejectHeight(settings, -63, -12);
        rejectHeight(settings, -64, -8);
        for (var plot : campus.plots()) {
            var entry = campus.forecourt(plot);
            for (int x = entry.x() - 1; x <= entry.x() + 1; x++) {
                for (int z = entry.z() - 1; z <= entry.z() + 1; z++) {
                    var floor = PlotLayout.blockIdAt(settings, x, -12, z);
                    require(!floor.equals("minecraft:air") && !floor.startsWith("minecraft:water"));
                    for (int y = -11; y <= -9; y++) require(PlotLayout.blockIdAt(settings, x, y, z).equals("minecraft:air"));
                }
            }
        }
        // The control face, measured feet and underside of the forge are distinct heights.
        for (int y = -12; y <= 0; y++) {
            String id = PlotLayout.blockIdAt(settings, 0, y, -480);
            require(!id.equals("minecraft:air") && !id.startsWith("minecraft:water"));
        }
        require(PlotLayout.blockIdAt(settings, 0, -11, 8).equals("minecraft:air"));
        require(PlotLayout.blockIdAt(settings, 0, -17, 8).equals("minecraft:air"));
        require(PlotLayout.blockIdAt(settings, 0, -22, 8).equals("minecraft:blue_terracotta"));
        require(PlotLayout.blockIdAt(settings, 1100, -12, 990).equals("minecraft:air"));
        require(PlotLayout.blockIdAt(settings, 1100, -64, 990).equals("minecraft:bedrock"));
        return checks;
    }

    private static void checkEarthbore(FileCampus campus, PlotSettings settings) {
        var marker = campus.markers().stream().filter(m -> m.plot().id().equals("gtladditions:titan_crip_earthbore"))
                .findFirst().orElseThrow();
        var drill = marker.plot();
        // The east-facing pattern contains F two blocks below the controller and off its axis.
        int x = drill.controllerX() - 51, y = settings.surfaceY() + drill.controllerY() - 2, z = drill.controllerZ() + 40;
        require(marker.frontFacing().equals("east") && marker.upwardsFacing().equals("up") && x == -1730 && z == 1336 && drill.contains(x,z));
        require(PlotLayout.blockIdAt(settings, x, y - 1, z).equals("minecraft:blue_terracotta"));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            String required = dx == 0 && dz == 0 ? "minecraft:bedrock" : "minecraft:air";
            require(PlotLayout.blockIdAt(settings, x + dx, y, z + dz).equals(required));
        }
        require(PlotLayout.blockIdAt(settings, x, y + 1, z).equals("minecraft:air"));
    }

    private static void rejectHeight(PlotSettings settings, int bedrock, int surface) {
        try {
            settings.withLevels(bedrock, surface);
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Invalid Star Vault height accepted");
    }

    private static void require(boolean valid) {
        if (!valid) throw new AssertionError("Star Vault check " + (checks + 1));
        checks++;
    }
}
