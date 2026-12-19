package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.structure.MeridianShell;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

/** Presentation only: one clock for the upstream aggregate recipe status, not one per task. */
public final class MeridianClock extends MachineTrait {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(MeridianClock.class);
    public static final long IDLE = Long.MIN_VALUE;
    @Persisted @DescSynced private long start = IDLE;

    public interface Access { MeridianClock enhanced$meridianClock(); }

    public MeridianClock(MetaMachine machine) { super(machine); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public long start() { return start; }

    public void update(long time) {
        var controller = (WorkableMultiblockMachine) machine;
        var logic = controller.getRecipeLogic();
        if (MeridianShell.enabled() && controller.isFormed() && logic.isWorkingEnabled() && logic.isWorking()) {
            if (start == IDLE) start = time;
        } else start = IDLE;
    }
}
