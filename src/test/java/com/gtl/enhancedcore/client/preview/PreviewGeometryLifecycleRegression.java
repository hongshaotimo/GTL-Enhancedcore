package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.util.List;

/** Exercise the real cache without bootstrapping a world, block registry or a renderer. */
public final class PreviewGeometryLifecycleRegression {
    private PreviewGeometryLifecycleRegression() {}

    public static int run() {
        // A null owner is a local test key only. All cells are empty, so no registry is initialized.
        var small = List.of(new MultiblockShapeInfo(new BlockInfo[2][2][2]));
        var large = List.of(new MultiblockShapeInfo(new BlockInfo[32][32][32]));
        PreviewGeometry.invalidate(null);
        try {
            PreviewGeometry.index(null, small);
            if (PreviewGeometry.lookup(null) != null || PreviewGeometry.weight() != 0)
                throw new AssertionError("Cheap native shapes should bypass the geometry cache");
            PreviewGeometry.index(null, large);
            long bytes = PreviewGeometry.weight();
            var cached = PreviewGeometry.lookup(null);
            if (bytes <= 0 || cached == null || cached.size() != 1)
                throw new AssertionError("A large sparse shape must be indexed");
            var page = cached.getFirst();
            if (page.source() != null || page.visible() != 0 || page.runs().size() != 1
                    || page.runs().get(0) != (32_768L << 32) || page.runs().bytes() != Integer.BYTES)
                throw new AssertionError("One empty run replaces the original array without retaining it");
            PreviewGeometry.index(null, large);
            if (PreviewGeometry.weight() != bytes)
                throw new AssertionError("Replacing the same geometry must not double-count its weight");
            PreviewGeometry.invalidate(null);
            PreviewGeometry.invalidate(null);
            if (PreviewGeometry.lookup(null) != null || PreviewGeometry.weight() != 0)
                throw new AssertionError("Reload and repeated clears must release indexed geometry");
            // 24 bits of position, 8 bits of palette. 255 sets the sign bit; 256 must widen.
            var runs = new PreviewGeometry.Runs(13_000_000);
            runs.add(42, 0);
            runs.add(12_999_999, 255);
            long second = (12_999_999L << 32) | 255;
            if (runs.bytes() != 8 || runs.get(0) != 42L << 32 || runs.get(1) != second)
                throw new AssertionError("Packed preview runs preserve unsigned palette IDs and absolute ends");
            runs.add(13_000_000, 256);
            if (runs.bytes() != 24 || runs.get(0) != 42L << 32 || runs.get(1) != second
                    || runs.get(2) != ((13_000_000L << 32) | 256))
                throw new AssertionError("Wide fallback preserves every packed run as well as the new one");
            return 7;
        } finally {
            PreviewGeometry.invalidate(null);
        }
    }
}
