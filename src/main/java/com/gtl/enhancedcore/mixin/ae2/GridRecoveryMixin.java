package com.gtl.enhancedcore.mixin.ae2;

import appeng.me.Grid;
import com.gtl.enhancedcore.integration.ae2.GridRecovery;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep a simultaneous disk remount from issuing tens of thousands of powered inserts in one tick. */
@Mixin(value = Grid.class, remap = false)
public abstract class GridRecoveryMixin implements GridRecovery {
    // Measure once per recovering writer, never per key. Normal inserts have no clock read.
    @Unique private static final int enhancedcore$replayTarget = 10240;
    @Unique private static final long enhancedcore$burstNanos = 15_000_000L;
    @Unique private int enhancedcore$replayed;
    @Unique private long enhancedcore$firstDelivery;

    @Inject(method = "onServerStartTick", at = @At("HEAD"), require = 1)
    private void enhancedcore$startReplayWindow(CallbackInfo ci) {
        enhancedcore$replayed = 0;
    }

    @Override
    public int enhancedcore$replayAllowance(int requested) {
        // Leave a lone writer at its own speed. Even after a burst, every other writer can
        // progress on the regular cursor and on a newly arrived key of the opposite kind.
        if (enhancedcore$replayed == 0) return requested;
        int available = enhancedcore$replayTarget - enhancedcore$replayed;
        if (available <= 4 || System.nanoTime() - enhancedcore$firstDelivery >= enhancedcore$burstNanos)
            return Math.min(4, requested);
        return Math.min(available, requested);
    }

    @Override
    public void enhancedcore$recordReplay(int successfulOffers) {
        if (enhancedcore$replayed == 0) enhancedcore$firstDelivery = System.nanoTime();
        enhancedcore$replayed = Math.min(enhancedcore$replayTarget, enhancedcore$replayed + successfulOffers);
    }
}
