package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.common.structure.DesulfurizerDs01;
import com.gtl.enhancedcore.common.structure.FourthBatchPatterns;
import com.gtl.enhancedcore.common.structure.FactoryFittings;
import com.gtl.enhancedcore.common.structure.LargeCrackerLr01;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.resources.ResourceLocation;

/** A description-only clock/length, with no persistence, capabilities, or recipe control. */
public final class FactoryPresentation extends MachineTrait {
    public static final ResourceLocation SMELTER = new ResourceLocation("gtceu", "alloy_blast_smelter");
    public static final ResourceLocation GAS = new ResourceLocation("gtceu", "large_gas_collector");
    public static final ResourceLocation SAMPLER = new ResourceLocation("gtceu", "large_fragment_world_collection_machine");
    public static final ResourceLocation WOOD = new ResourceLocation("gtceu", "wood_distillation");
    public static final ResourceLocation CHEMICAL = new ResourceLocation("gtceu", "chemical_plant");
    public static final long NO_PULSE = Long.MIN_VALUE;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(FactoryPresentation.class);
    @DescSynced private long lastWorkTick = NO_PULSE;
    @DescSynced private double phase;
    @DescSynced private float drive;

    public FactoryFittings.Travel travel(FactoryFittings rig, long tick, float partial) {
        return rig.sample(phase, drive, lastWorkTick, tick, partial);
    }

    private void park() {
        phase = drive = 0;
        lastWorkTick = NO_PULSE;
    }
    @DescSynced private int assemblyInputs;
    @DescSynced private int fourthBatchFormation;

    public interface Access { FactoryPresentation enhanced$factoryPresentation(); }

    public static boolean targets(ResourceLocation id) {
        if (!com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allow(id)) return false;
        return SMELTER.equals(id) || AssemblyLineK1.ID.equals(id) || GAS.equals(id)
                || DesulfurizerDs01.ID.equals(id) || SAMPLER.equals(id)
                || WOOD.equals(id) || LargeCrackerLr01.ID.equals(id) || CHEMICAL.equals(id)
                || FourthBatchPatterns.targets(id);
    }
    public static FactoryPresentation of(WorkableMultiblockMachine machine) {
        return machine instanceof Access access ? access.enhanced$factoryPresentation() : null;
    }

    public FactoryPresentation(WorkableMultiblockMachine controller) { super(controller); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    public long lastWorkTick() { return lastWorkTick; }
    public int assemblyInputs() { return assemblyInputs; }
    public int fourthBatchFormation() { return fourthBatchFormation; }

    public void formed(WorkableMultiblockMachine controller) {
        var id = controller.getDefinition().getId();
        if (FourthBatchPatterns.targets(id)) {
            park();
            fourthBatchFormation++;
            return;
        }
        if (!AssemblyLineK1.ID.equals(id)) return;
        int matched = AssemblyLineK1.matchedInputs(controller);
        if (assemblyInputs != matched) {
            park();
            assemblyInputs = matched;
        }
    }

    public void invalid() {
        park();
        assemblyInputs = 0;
    }

    /** Explicit stops clear these new visual pulses. An ordinary completed recipe enters IDLE
     * without calling this, so a paid one-tick job can still show its short tail. */
    public static void stopFourthBatch(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine controller) || controller.getLevel() == null
                || controller.isRemote() || !FourthBatchPatterns.targets(controller.getDefinition().getId())) return;
        var presentation = of(controller);
        if (presentation != null && presentation.lastWorkTick != NO_PULSE) {
            var rig = FactoryFittings.of(machine.getDefinition().getId());
            if (rig != null) presentation.phase = presentation.travel(rig, machine.getLevel().getGameTime(), 0).phase();
            presentation.drive = 0;
            presentation.lastWorkTick = NO_PULSE;
        }
    }

    public static boolean fourthBatchWorking(WorkableMultiblockMachine machine, long tick, int hold) {
        var presentation = of(machine);
        var logic = machine.getRecipeLogic();
        if (presentation == null || !machine.isFormed() || logic == null || !logic.isWorkingEnabled()
                || logic.isWaiting() || !FourthBatchPatterns.selected(machine)) return false;
        long pulse = presentation.lastWorkTick;
        return pulse != NO_PULSE && pulse <= tick + 6 && pulse > tick - hold;
    }

    /** Called after a paid recipe tick actually advanced, including the separate Galaxy engine. */
    public static void worked(MetaMachine machine) {
        if (machine instanceof NanoForgeSeriesMachine) {
            NanoForgeSeriesMachine.paidAdvance(machine);
            return;
        }
        if (machine != null && Spq4Presentation.target(machine.getDefinition().getId())) {
            Spq4Presentation.paidAdvance(machine);
            return;
        }
        if (!(machine instanceof WorkableMultiblockMachine controller)
                || !(controller instanceof Access access)) return;
        var presentation = access.enhanced$factoryPresentation();
        if (presentation == null || !controller.isFormed() || controller.getLevel() == null
                || controller.isRemote() || !com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allowMachine(machine)) return;
        var id = controller.getDefinition().getId();
        if (AssemblyLineK1.ID.equals(id) ? presentation.assemblyInputs < 4
                : FourthBatchPatterns.NCF.equals(id) ? !FourthBatchPatterns.neutronSelected()
                : !StructurePatterns.usesReplacement(controller.getDefinition())) return;
        long now = controller.getLevel().getGameTime();
        long last = presentation.lastWorkTick;
        // Several short jobs may advance in one tick. Bound network churn without dropping
        // the start of a distinct visible cycle or changing any recipe result.
        if (last == NO_PULSE || now < last || now - last >= 4) {
            var rig = FactoryFittings.of(id);
            if (rig != null) {
                var position = presentation.travel(rig, now, 0);
                presentation.phase = position.phase();
                presentation.drive = position.gain();
            }
            presentation.lastWorkTick = now;
        }
    }
}
