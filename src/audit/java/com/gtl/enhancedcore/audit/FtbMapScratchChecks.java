package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.performance.map.FtbMapRasterScratch;
import dev.ftb.mods.ftbchunks.client.map.ColorsFromRegion;
import dev.ftb.mods.ftbchunks.client.map.color.ColorUtils;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import java.util.Random;

/** Pure pixel/halo check against the installed FTB methods; does not start Minecraft. */
public final class FtbMapScratchChecks {
    public static void main(String[] args) {
        var random = new Random(10);
        var scratch = new FtbMapRasterScratch();
        Color4I[] specials = {Color4I.empty(), Color4I.WHITE, Color4I.BLACK, Color4I.RED.withAlpha(170)};
        for (int i = 0; i < 10_000; i++) {
            var base = i % 5 == 0 ? specials[i % 4] : Color4I.rgba(random.nextInt());
            var light = i % 3 == 0 ? specials[i % 4] : Color4I.rgba(random.nextInt());
            var claim = i % 7 == 0 ? specials[i % 4] : Color4I.rgba(random.nextInt());
            float brightness = (random.nextFloat() - .4f) * 2f;
            var reference = base.withTint(light);
            var actual = scratch.tint(base, light);
            equal(reference, actual);
            reference = ColorUtils.addBrightness(reference, brightness);
            actual = scratch.brighten(actual, brightness);
            equal(reference, actual);
            equal(reference.withTint(claim), scratch.tint(actual, claim));
        }
        var leaves = FtbMapRasterScratch.biomePlane(518, 518, ColorsFromRegion.FOLIAGE);
        var grass = FtbMapRasterScratch.biomePlane(518, 518, ColorsFromRegion.GRASS);
        var water = FtbMapRasterScratch.biomePlane(518, 518, ColorsFromRegion.WATER);
        if (leaves == grass || leaves == water || grass == water) throw new AssertionError("Aliased planes");
        for (var row : leaves) java.util.Arrays.fill(row, 1);
        var reused = FtbMapRasterScratch.biomePlane(518, 518, ColorsFromRegion.FOLIAGE);
        if (reused != leaves) throw new AssertionError("Biome plane was not reused");
        for (int x = 0; x < 518; x++) for (int y = 0; y < 518; y++) {
            int expected = x >= 3 && x < 515 && y >= 3 && y < 515 ? 1 : 0;
            if (reused[x][y] != expected) throw new AssertionError("Stale halo or cleared interior");
        }
        System.out.println("FTB color output and biome padding match");
    }

    private static void equal(Color4I expected, Color4I actual) {
        if (expected.rgba() != actual.rgba() || expected.isEmpty() != actual.isEmpty())
            throw new AssertionError("FTB color differs: " + expected + " vs " + actual);
    }
}
