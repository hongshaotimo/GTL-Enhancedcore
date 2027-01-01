// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;

public final class Dt3Views {
    private final Long2ObjectOpenHashMap<Dt3Frame> entries = new Long2ObjectOpenHashMap<>();

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public Iterable<Dt3Frame> values() {
        return this.entries.values();
    }

    public Dt3Frame get(BlockPos p) {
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

    void accept(BlockPos p, long tick, Dt3Frame f) {
        Dt3Frame old = this.get(p);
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
