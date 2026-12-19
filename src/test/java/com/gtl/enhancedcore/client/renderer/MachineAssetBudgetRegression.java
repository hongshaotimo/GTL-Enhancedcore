package com.gtl.enhancedcore.client.renderer;

/** Headless checks. The numbers are KiB samples, not an assertion of driver ownership. */
public final class MachineAssetBudgetRegression {
    private MachineAssetBudgetRegression() {}

    public static int run() {
        check(8, 0, 0, 768);
        check(1, -1, 4096, 256);
        check(5, 8192, 0, 512);
        check(4, 12288, 9216, 768);
        check(4, 4096, 3584, 512);
        check(8, 8192, 1024, 256);
        check(8, 12288, 32, 128);
        check(8, 2048, 8192, 256);
        check(256, 65536, 65536, 768);
        return 9;
    }

    private static void check(int heapGiB, int cardMiB, int freeMiB, int expectedMiB) {
        long actual = MachineAssetBudget.bytes((long) heapGiB << 30, cardMiB << 10, freeMiB << 10);
        if (actual != (long) expectedMiB << 20) throw new AssertionError("Machine residency: " + actual);
    }
}
