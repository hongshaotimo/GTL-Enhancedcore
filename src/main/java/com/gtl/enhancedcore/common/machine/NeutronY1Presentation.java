package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import org.gtlcore.gtlcore.common.machine.multiblock.noenergy.NeutronActivatorMachine;

/** A server-confirmed visual signal for the ordinary game machine, not a recipe or energy controller. */
public final class NeutronY1Presentation extends MachineTrait {
    public static final long NONE = Long.MIN_VALUE;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(NeutronY1Presentation.class);
    @DescSynced private int height;
    @DescSynced private int formation;
    @DescSynced private long work = NONE;
    @DescSynced private double travel;
    public float shuttle(long now, float partial) {
        return (float)FittingMotion.shuttle(now, partial, work, height, travel);
    }
    @DescSynced private long charge = NONE;
    @DescSynced private long interrupted = NONE;
    private long paidCandidate = NONE;

    public interface Access { NeutronY1Presentation enhanced$ordinaryNeutronPresentation(); }
    public static NeutronY1Presentation of(MetaMachine machine) {
        return machine instanceof Access access ? access.enhanced$ordinaryNeutronPresentation() : null;
    }
    public NeutronY1Presentation(NeutronActivatorMachine controller) { super(controller); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public int height() { return height; }
    public int formation() { return formation; }
    public long work() { return work; }
    public long charge() { return charge; }
    public long interrupted() { return interrupted; }

    public void formed(NeutronActivatorMachine machine) {
        reset();
        height = NeutronActivatorY1.matchedHeight(machine);
        if (height == 0 && NeutronActivatorY1.enabled(machine))
            GTLEnhancedcore.LOGGER.warn("NVA-Y1.1: could not confirm the actual matched height at {}", machine.getPos());
    }
    public void reset() {
        height = 0;
        travel = 0;
        formation++;
        work = charge = interrupted = paidCandidate = NONE;
    }
    public void beginTick() { paidCandidate = NONE; }
    public void paid(long tick) { if (height > 0) paidCandidate = tick; }
    public void charged(long tick) {
        if (height > 0 && (charge == NONE || tick < charge || tick - charge >= 3)) charge = tick;
    }
    public void cancel(long tick, boolean clearCharging) {
        paidCandidate = NONE;
        if (height == 0) return;
        if (work != NONE || interrupted == NONE) interrupted = tick;
        travel = shuttle(tick, 0);
        work = NONE;
        if (clearCharging) charge = NONE;
    }
    public static void advanced(MetaMachine machine) {
        var state = of(machine);
        if (state == null || machine.getLevel() == null || machine.isRemote()
                || !(machine instanceof NeutronActivatorMachine controller) || !controller.isFormed()) return;
        long tick = machine.getLevel().getGameTime();
        if (state.height == 0 || state.paidCandidate != tick) return;
        state.paidCandidate = NONE;
        if (state.work == NONE || tick < state.work || tick - state.work >= 3) {
            state.travel = FittingMotion.shuttle(tick, 0, state.work, state.height, state.travel);
            state.work = tick;
        }
    }
    public static void interrupt(MetaMachine machine, boolean clearCharging) {
        var s = of(machine);
        if (s != null && machine.getLevel() != null && !machine.isRemote())
            s.cancel(machine.getLevel().getGameTime(), clearCharging);
    }
}
