package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotLayout;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import java.util.stream.Collectors;

/** TE-1 tests an existing bedrock block. Generic shape previews omit this cell. */
final class CopperCanyonRegression {
    private CopperCanyonRegression() {}

    static int run() {
        var city = FileCampus.of("copper_canyon_v1");
        var settings = PlotSettings.fileCampus(city.id());
        var schedule = Collectors.groupingBy((FileCampus.ControllerMarker m) -> m.plot().id(), Collectors.counting());
        if (city.plots().size() != 196 || city.markers().size() != 436
                || !city.markers().stream().collect(schedule)
                        .equals(FileCampus.of("danfeng_terraces_v1").markers().stream().collect(schedule)))
            throw new AssertionError("Copper Canyon controller and module quantities");
        var marker = city.markers().stream()
                .filter(m -> m.plot().id().equals("gtladditions:titan_crip_earthbore")).findFirst().orElseThrow();
        if (!marker.host().isEmpty() || !marker.frontFacing().equals("east") || !marker.upwardsFacing().equals("up"))
            throw new AssertionError("TE-1 controller orientation");
        var drill = marker.plot();
        int x = drill.controllerX() - 51, z = drill.controllerZ() + 40;
        if (!drill.contains(x, z)) throw new AssertionError("TE-1 drill outside the reserved plot");
        int checked = 3;
        for (var level : new PlotSettings[]{settings, settings.withLevels(-64, -46)}) {
            int y = level.surfaceY() + drill.controllerY() - 2;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                String expected = dx == 0 && dz == 0 ? "minecraft:bedrock" : "minecraft:air";
                if (!expected.equals(PlotLayout.blockIdAt(level, x + dx, y, z + dz)))
                    throw new AssertionError("TE-1 drill contact or clearance at surface " + level.surfaceY());
                checked++;
            }
            if (PlotLayout.blockIdAt(level, x, y - 1, z).equals("minecraft:air")
                    || !PlotLayout.blockIdAt(level, x, y + 1, z).equals("minecraft:air"))
                throw new AssertionError("TE-1 footing or drill head clearance");
            checked++;
        }
        return checked;
    }
}
