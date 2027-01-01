// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;

public final class Te1Views {
    private final Long2ObjectOpenHashMap<Te1Frame> entries = new Long2ObjectOpenHashMap<>();

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public Iterable<Te1Frame> values() {
        return this.entries.values();
    }

    public Te1Frame get(BlockPos p) {
        return this.entries.get(p.asLong());
    }

    void forget(BlockPos p) {
        this.entries.remove(p.asLong());
    }

    void prune(long now) {
        if (!this.entries.isEmpty()) {
            this.entries.values().removeIf(f -> now - f.tick > 60L);
        }
    }

    void accept(BlockPos p, long tick, Te1Frame f) {
        Te1Frame old = this.get(p);
        if (old == null || old.tick <= tick) {
            if (f == null) {
                this.forget(p);
            } else {
                if (old != null || this.entries.size() < 1024) {
                    this.entries.put(p.asLong(), f);
                }
            }
        }
    }
}
