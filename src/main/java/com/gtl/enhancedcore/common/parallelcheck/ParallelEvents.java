package com.gtl.enhancedcore.common.parallelcheck;

import appeng.api.stacks.AEKey;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.faulthistory.FaultSignals;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvOutputTransfer;
import net.minecraft.network.chat.Component;

/** Cross-module observers must never escape into a paid recipe or ME insertion transaction. */
public final class ParallelEvents {
    private ParallelEvents() {}
    public static void waiting(MetaMachine machine, IvJob job, String reason, Component detail, MEPatternBufferPartMachine source) {
        try { FaultSignals.waiting(machine, job, reason, detail, source); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void started(MetaMachine machine, IvJob job) {
        try { FaultSignals.started(machine, job); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void advanced(MetaMachine machine, IvJob job) {
        try { FaultSignals.advanced(machine, job); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void retired(MetaMachine machine, IvJob job) {
        try { FaultSignals.retired(machine, job); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void transfer(MetaMachine machine, IvJob job, AEKey key, IvOutputTransfer.Result transfer, MEPatternBufferPartMachine source) {
        try { FaultSignals.transfer(machine, job, key, transfer, source); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
    public static void cycle(MetaMachine machine, int count, boolean enabled) {
        try { FaultSignals.cycle(machine, count, enabled); }
        catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
}
