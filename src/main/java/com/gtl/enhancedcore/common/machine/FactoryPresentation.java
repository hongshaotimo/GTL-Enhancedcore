// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.config.ForeignStructureBoundary;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.common.structure.DesulfurizerDs01;
import com.gtl.enhancedcore.common.structure.FourthBatchPatterns;
import com.gtl.enhancedcore.common.structure.LargeCrackerLr01;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.resources.ResourceLocation;

public final class FactoryPresentation extends MachineTrait {
    public static final ResourceLocation SMELTER = new ResourceLocation("gtceu", "alloy_blast_smelter");
    public static final ResourceLocation GAS = new ResourceLocation("gtceu", "large_gas_collector");
    public static final ResourceLocation SAMPLER = new ResourceLocation("gtceu", "large_fragment_world_collection_machine");
    public static final ResourceLocation WOOD = new ResourceLocation("gtceu", "wood_distillation");
    public static final ResourceLocation CHEMICAL = new ResourceLocation("gtceu", "chemical_plant");
    public static final long NO_PULSE = Long.MIN_VALUE;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(FactoryPresentation.class);
    @DescSynced
    private long lastWorkTick = Long.MIN_VALUE;
    @DescSynced
    private int assemblyInputs;
    @DescSynced
    private int fourthBatchFormation;

    public static boolean targets(ResourceLocation id) {
        return !ForeignStructureBoundary.allow(id)
            ? false
            : SMELTER.equals(id)
                || AssemblyLineK1.ID.equals(id)
                || GAS.equals(id)
                || DesulfurizerDs01.ID.equals(id)
                || SAMPLER.equals(id)
                || WOOD.equals(id)
                || LargeCrackerLr01.ID.equals(id)
                || CHEMICAL.equals(id)
                || FourthBatchPatterns.targets(id);
    }

    public static FactoryPresentation of(WorkableMultiblockMachine machine) {
        return machine instanceof FactoryPresentation.Access access ? access.enhanced$factoryPresentation() : null;
    }

    public FactoryPresentation(WorkableMultiblockMachine controller) {
        super(controller);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    public long lastWorkTick() {
        return this.lastWorkTick;
    }

    public int assemblyInputs() {
        return this.assemblyInputs;
    }

    public int fourthBatchFormation() {
        return this.fourthBatchFormation;
    }

    public void formed(WorkableMultiblockMachine controller) {
        ResourceLocation id = controller.getDefinition().getId();
        if (FourthBatchPatterns.targets(id)) {
            this.lastWorkTick = Long.MIN_VALUE;
            this.fourthBatchFormation++;
        } else if (AssemblyLineK1.ID.equals(id)) {
            int matched = AssemblyLineK1.matchedInputs(controller);
            if (this.assemblyInputs != matched) {
                this.lastWorkTick = Long.MIN_VALUE;
                this.assemblyInputs = matched;
            }
        }
    }

    public void invalid() {
        this.lastWorkTick = Long.MIN_VALUE;
        this.assemblyInputs = 0;
    }

    public static void stopFourthBatch(MetaMachine machine) {
        if (machine instanceof WorkableMultiblockMachine controller
            && controller.getLevel() != null
            && !controller.isRemote()
            && FourthBatchPatterns.targets(controller.getDefinition().getId())) {
            FactoryPresentation presentation = of(controller);
            if (presentation != null && presentation.lastWorkTick != Long.MIN_VALUE) {
                presentation.lastWorkTick = Long.MIN_VALUE;
            }
        }
    }

    public static boolean fourthBatchWorking(WorkableMultiblockMachine machine, long tick, int hold) {
        FactoryPresentation presentation = of(machine);
        RecipeLogic logic = machine.getRecipeLogic();
        if (presentation != null
            && machine.isFormed()
            && logic != null
            && logic.isWorkingEnabled()
            && !logic.isWaiting()
            && FourthBatchPatterns.selected(machine)) {
            long pulse = presentation.lastWorkTick;
            return pulse != Long.MIN_VALUE && pulse <= tick + 6L && pulse > tick - hold;
        } else {
            return false;
        }
    }

    public static void worked(MetaMachine machine) {
        if (machine instanceof NanoForgeSeriesMachine) {
            NanoForgeSeriesMachine.paidAdvance(machine);
        } else if (machine != null && Spq4Presentation.target(machine.getDefinition().getId())) {
            Spq4Presentation.paidAdvance(machine);
        } else if (machine instanceof WorkableMultiblockMachine controller && controller instanceof FactoryPresentation.Access access) {
            FactoryPresentation presentation = access.enhanced$factoryPresentation();
            if (presentation != null
                && controller.isFormed()
                && controller.getLevel() != null
                && !controller.isRemote()
                && ForeignStructureBoundary.allowMachine(machine)) {
                ResourceLocation id = controller.getDefinition().getId();
                if (AssemblyLineK1.ID.equals(id)
                    ? presentation.assemblyInputs >= 4
                    : (
                        FourthBatchPatterns.NCF.equals(id)
                            ? FourthBatchPatterns.neutronSelected()
                            : StructurePatterns.usesReplacement(controller.getDefinition())
                    )) {
                    long now = controller.getLevel().getGameTime();
                    long last = presentation.lastWorkTick;
                    if (last == Long.MIN_VALUE || now < last || now - last >= 4L) {
                        presentation.lastWorkTick = now;
                    }
                }
            }
        }
    }

    public interface Access {
        FactoryPresentation enhanced$factoryPresentation();
    }
}
