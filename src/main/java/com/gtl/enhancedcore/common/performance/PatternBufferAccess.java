package com.gtl.enhancedcore.common.performance;

import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Core-compatible pattern storage shared by Core and ADD. */
public interface PatternBufferAccess {
    int[] enhancedcore$activeSlots(boolean uncached);

    void enhancedcore$editPatterns(Runnable edits);

    /** Core can allocate more backing slots than its current capacity setting exposes. */
    static int usableSlots(MEPatternBufferPartMachine provider) {
        return Math.min(provider.getPatternInventory().getSlots(), provider.getTerminalPatternInventory().size());
    }

    /** ADD stores refunds and outputs outside the inherited long map. */
    static boolean hasPendingOutputs(MEPatternBufferPartMachine provider) {
        return !provider.getBuffer().isEmpty()
                || provider instanceof MESuperPatternBufferPartMachine wide && !wide.widePending().isEmpty();
    }

    static void run(Object provider, Runnable edits) {
        if (provider instanceof PatternBufferAccess batch) batch.enhancedcore$editPatterns(edits);
        else edits.run();
    }
}
