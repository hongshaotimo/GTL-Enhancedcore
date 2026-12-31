package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.stacks.*;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.util.function.Consumer;
import org.gtlcore.gtlcore.integration.ae2.crafting.*;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingCPU;

/** A serial is meaningful only inside the originating AE menu. */
record TraceCpu(int serial, ICraftingCPU cpu, ICraftingLink link, GenericStack output, boolean suspended,
                TraceFigures figures) {
    static TraceCpu read(int serial, ICraftingCPU cpu, IGrid grid) {
        return read(serial, cpu, grid, false, null);
    }
    /** A material query may inspect even a legacy CPU that no longer has a dispatch record. */
    static TraceCpu inspect(ICraftingCPU cpu, IGrid grid) {
        return read(-1, cpu, grid, true, null);
    }
    static TraceCpu find(ICraftingCPU cpu, IGrid grid, java.util.UUID order) {
        return read(-1, cpu, grid, true, order);
    }
    private static TraceCpu read(int serial, ICraftingCPU cpu, IGrid grid, boolean observe, java.util.UUID wanted) {
        if (cpu == null || !cpu.isBusy()) return null;
        ICraftingLink link;
        GenericStack output;
        boolean paused;
        if (cpu instanceof CraftingCPUCluster classic && classic.getGrid() == grid) {
            var logic = classic.craftingLogic;
            link = logic.getLastLink();
            output = logic.getFinalJobOutput();
            paused = ((ICraftingJobSuspension)(Object)logic).gtlcore$isJobSuspended();
        } else if (cpu instanceof TransfiniteCraftingCPU extended && extended.getGrid() == grid) {
            var logic = extended.getCraftingLogic();
            link = logic.getLastLink();
            output = logic.getFinalJobOutput();
            paused = logic.gtlcore$isJobSuspended();
        } else return null;
        if (link == null || link.isDone() || link.isCanceled() || output == null) return null;
        if (observe) {
            if (wanted != null && !wanted.equals(link.getCraftingID())) return null;
            var known = DispatchBook.recorded(link.getCraftingID());
            var figures = known == null || known.link.get() != link ? null : known.figures;
            return new TraceCpu(serial, cpu, link, output, paused,
                    figures != null && figures.tick == DispatchBook.now() ? figures : new TraceFigures(link));
        }
        var order = DispatchBook.order(link);
        if (order.figures == null || order.figures.tick != DispatchBook.now()) order.figures = new TraceFigures(link);
        return new TraceCpu(serial, cpu, link, output, paused, order.figures);
    }

    static void listen(ICraftingCPU cpu, Consumer<AEKey> listener, boolean enabled) {
        // GTLCore only publishes LEGACY dispatch masks while there is a listener.
        if (cpu instanceof CraftingCPUCluster classic) {
            if (enabled) classic.craftingLogic.addListener(listener);
            else classic.craftingLogic.removeListener(listener);
        } else if (cpu instanceof TransfiniteCraftingCPU extended) {
            if (enabled) extended.getCraftingLogic().addListener(listener);
            else extended.getCraftingLogic().removeListener(listener);
        }
    }
    boolean active() { return cpu instanceof CraftingCPUCluster c ? c.isActive() : ((TransfiniteCraftingCPU)cpu).isActive(); }
    long remaining() { return figures.remaining(output.amount()); }
    int reason(AEKey key) { return figures.reasons.computeIfAbsent(key, this::readMask); }
    long stored(AEKey key) { return figures.holding.computeIfAbsent(key, this::readStored); }
    long waiting(AEKey key) { return figures.returning.computeIfAbsent(key, this::readWaiting); }
    long pending(AEKey key) { return figures.pending(key, this::readPending); }
    long materialPending(AEKey key) {
        return figures.canReadMaterialPending() ? pending(key) : -1;
    }
    private int readMask(AEKey key) {
        if (cpu instanceof CraftingCPUCluster c)
            return ((ICraftingDispatchReasonProvider)(Object)c.craftingLogic).gtlcore$getDispatchReasonMask(key);
        return ((TransfiniteCraftingCPU)cpu).getCraftingLogic().gtlcore$getDispatchReasonMask(key);
    }
    private long readStored(AEKey key) {
        return cpu instanceof CraftingCPUCluster c ? c.craftingLogic.getStored(key)
                : ((TransfiniteCraftingCPU)cpu).getCraftingLogic().getStored(key);
    }
    private long readWaiting(AEKey key) {
        return cpu instanceof CraftingCPUCluster c ? c.craftingLogic.getWaitingFor(key)
                : ((TransfiniteCraftingCPU)cpu).getCraftingLogic().getWaitingFor(key);
    }
    private long readPending(AEKey key) {
        return cpu instanceof CraftingCPUCluster c ? c.craftingLogic.getPendingOutputs(key)
                : ((TransfiniteCraftingCPU)cpu).getCraftingLogic().getPendingOutputs(key);
    }
}
