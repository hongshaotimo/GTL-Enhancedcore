package com.gtl.enhancedcore.common.recipe;

import com.gtl.enhancedcore.common.machine.PlusFactoryMachine;

public final class PlusFactoryRecipeLogic extends RetryableRecipeLogic {
    @Override public void serverTick() {
        ((PlusFactoryMachine) getMachine()).migrateLegacyMode();
        super.serverTick();
    }

    public PlusFactoryRecipeLogic(PlusFactoryMachine machine) {
        super(machine);
    }
}
