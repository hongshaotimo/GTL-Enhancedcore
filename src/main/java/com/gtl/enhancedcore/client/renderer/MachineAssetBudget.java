package com.gtl.enhancedcore.client.renderer;

/** Cold GL resource budget only. Never use CPU heap as a claim about physical GPU memory. */
final class MachineAssetBudget {
    private MachineAssetBudget() {}

    static long bytes(long maxHeap, int dedicatedKiB, int availableKiB) {
        if (dedicatedKiB <= 0 || availableKiB <= 0)
            return Math.clamp(maxHeap / 10, 256L << 20, 768L << 20);
        long card = (long) dedicatedKiB << 10;
        long spare = (long) availableKiB << 10;
        // Reserve headroom for the world, mod textures, other applications and resource reloads.
        return Math.clamp(Math.min(card / 8, spare / 4), 128L << 20, 768L << 20);
    }
}
