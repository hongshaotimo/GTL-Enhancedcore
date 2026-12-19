package com.gtl.enhancedcore.common.structure;

import java.util.SplittableRandom;

/** Headless regressions for the actual client range and server watched-chunk overlap math. */
public final class ShellViewRegression {
    private static int tests;
    private ShellViewRegression() {}
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        tests++;
    }

    public static int run() {
        tests = 0;
        var random = new SplittableRandom(67003);
        for (int chunks : new int[]{2, 8, 16, 26, 32, 64}) {
            double edge = MachineViewRange.reach(chunks);
            check(MachineViewRange.intersects(chunks, 0, 0, edge, edge, edge + 1, edge + 1),
                    "diagonal view skirt disappeared");
            check(!MachineViewRange.intersects(chunks, 0, 0, edge + 1, -10, edge + 30, 10),
                    "outside horizontal view");
            int radius = MachineViewRange.controllerDistance(chunks, 384, 256);
            check((double)radius * radius > 2 * (edge + 256) * (edge + 256) + 384 * 384,
                    "BER clipped a high or offset controller");
        }
        check(MachineViewRange.intersects(26, 144.5, 400, -160.5, -97.5, 161.5, 98.5),
                "AA at the measured reverse-edge camera");
        check(MachineViewRange.intersects(26, 144.5, 400, 175, -112, 400, 113),
                "EH at the measured reverse-edge camera");
        check(MachineViewRange.intersects(12, 0, 0, 170, -61, 292, 61),
                "visible collapse-rim with center beyond 192");
        check(MachineViewRange.intersects(26, 0, 0, 310, -47, 404, 47),
                "forge optical rim with center beyond 320");
        check(ShellWatchGrid.first(-16) == -1 && ShellWatchGrid.last(0) == -1
                && ShellWatchGrid.last(-16) == -2 && ShellWatchGrid.last(16) == 0,
                "negative/zero half-open boundaries");
        for (int test = 0; test < 30000; test++) {
            int cx = random.nextInt(-1800000, 1800001), cz = random.nextInt(-1800000, 1800001);
            int x0 = cx + random.nextInt(-37, 5), z0 = cz + random.nextInt(-37, 5);
            int x1 = x0 + random.nextInt(1, 40), z1 = z0 + random.nextInt(1, 40);
            var coverage = ShellWatchGrid.Footprint.of(x0 * 16., z0 * 16., x1 * 16., z1 * 16.);
            long key = ShellWatchGrid.key(cx, cz);
            long mask = coverage.mask(key);
            long expected = 0;
            for (int z = cz & ~7; z < (cz & ~7) + 8; z++) for (int x = cx & ~7; x < (cx & ~7) + 8; x++)
                if (x >= x0 && x < x1 && z >= z0 && z < z1) expected |= ShellWatchGrid.bit(x, z);
            check(mask == expected, "watched mask mismatch at " + cx + "," + cz);
            long irregularWatch = random.nextLong();
            check((mask & irregularWatch) == (expected & irregularWatch), "partial chunk visibility");
        }
        return tests;
    }

    public static void main(String[] args) { System.out.println("ShellViewRegression PASS " + run()); }
}
