package com.gtl.enhancedcore.client.performance;

import net.minecraft.client.Minecraft;

/** Normal section updates come in small batches. Bulk builders can submit an entire structure
 * between two frames, followed by a single equally large skylight and block light propagation.
 * Yield at existing FIFO task boundaries; no packet is retained, reordered, or partly applied. */
public final class SectionUpdateBudget {
    // Amortize light propagation without stretching normal edits across multiple frames.
    private static final int SECTION = 16 * 16 * 16;
    private static final long SOFT_LIMIT_NS = 10_000_000L;
    private static Thread owner;
    private static int changes;

    private SectionUpdateBudget() {}

    public static void record(int positions) {
        if (Thread.currentThread() == owner) changes += positions;
    }

    public static void drain(Minecraft client) {
        var level = client.level;
        owner = Thread.currentThread();
        changes = 0;
        long start = System.nanoTime();
        try {
            // Same pollTask loop as runAllTasks; only the normal in-world render drain is
            // budgeted. Nested managed waits and startup/teardown pumps run unchanged.
            while (client.pollTask()) {
                if (changes < 2 * SECTION) continue;
                if (client.level != level || client.getOverlay() != null || client.screen != null) {
                    while (client.pollTask()) { /* finish transitions without budgeting */ }
                    break;
                }
                if (changes >= 4 * SECTION || System.nanoTime() - start >= SOFT_LIMIT_NS) break;
            }
        } finally {
            owner = null;
        }
    }
}
