package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.gui.TitledMultiblockUIWidget;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.world.entity.player.Player;

/** A server-derived clock for the presentation of the existing recipe logic. */
public final class InfinitySingularityCompressorMachine extends WorkableElectricMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(
            InfinitySingularityCompressorMachine.class, WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    public static final long IDLE = Long.MIN_VALUE;
    @DescSynced private long pressStart = IDLE;

    public InfinitySingularityCompressorMachine(IMachineBlockEntity holder) { super(holder); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public long pressStart() { return pressStart; }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        if (getLevel() instanceof TrackedDummyWorld && ImpulseShell.enabled() && ImpulseShell.clientReady()) {
            ImpulseShell.installPreviewMask(this);
        }
    }

    public void updatePressClock(long gameTime) {
        var logic = getRecipeLogic();
        int progress = logic.getProgress();
        pressStart = isFormed() && logic.isWorking() && logic.isWorkingEnabled()
                && progress >= 0 && progress < logic.getDuration() ? gameTime - progress : IDLE;
    }

    @Override
    public ModularUI createUI(Player player) {
        return TitledMultiblockUIWidget.create(this, player);
    }
}
