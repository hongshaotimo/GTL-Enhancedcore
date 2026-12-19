
package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

/** Server-issued description state only: no persistence, capabilities, energy, or item operations. */
public final class EicV1Presentation extends MachineTrait {
    public static final long NONE = Long.MIN_VALUE;
    public static final int PERIOD = 74, RENEW = 9;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(EicV1Presentation.class);
    @DescSynced private long start = NONE, paid = NONE;
    @DescSynced private int formation;
    private long advanced = NONE;

    public interface Access { EicV1Presentation enhanced$eicV1Presentation(); }

    public EicV1Presentation(WorkableMultiblockMachine machine) { super(machine); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public static EicV1Presentation of(WorkableMultiblockMachine machine) {
        return machine instanceof Access access ? access.enhanced$eicV1Presentation() : null;
    }

    public long start() { return start; }
    public long paid() { return paid; }
    public int formation() { return formation; }

    public void formed() { clear(); formation++; }
    public void clear() { start = paid = advanced = NONE; }

    // WAITING, SUSPEND or explicit interruption cut the cycle. Ordinary IDLE at a legitimate
    // one-tick completion is intentionally different and lets that cycle finish.
    public static void stop(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !EicV1Structure.target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote()) return;
        var state = of(m);
        if (state != null && state.paid != NONE) state.start = state.paid = NONE;
    }

    /** The existing RecipeLogic injection fires after successful work IO and progress. */
    public static void advanced(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !EicV1Structure.target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote() || !m.isFormed() || !EicV1Structure.selected(m)) return;
        var state = of(m);
        if (state == null) return;
        long now = m.getLevel().getGameTime();
        long previous = state.advanced;
        if (now == previous) return;
        long oldStart = state.start;
        if (oldStart == NONE || now < previous) {
            state.start = now;
        } else if (now - oldStart >= PERIOD) {
            long boundary = oldStart + PERIOD;
            state.start = now - boundary <= RENEW && previous >= boundary - RENEW ? boundary : now;
        }
        state.advanced = now;
        // The first accepted tick and changed cycle stamp sync immediately; continuous work
        // updates the short renewal window no more than once per four server ticks.
        if (state.start != oldStart || state.paid == NONE || now < state.paid || now - state.paid >= 4)
            state.paid = now;
    }
}
