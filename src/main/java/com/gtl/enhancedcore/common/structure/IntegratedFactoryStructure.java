package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.common.block.LampBlock;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;
import org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferRegistry;

import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.*;

/** WorldEdit import: 107 x 65 x 40; only the central 11 x 13 front panel accepts hatches. */
public final class IntegratedFactoryStructure {
    public static final int MAX_SUPER_BUFFERS = 30;

    private IntegratedFactoryStructure() {}

    public static BlockPattern create(MultiblockMachineDefinition definition) {
        var abilities = Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1).setPreviewCount(1)
                .or(Predicates.abilities(PartAbility.INPUT_ENERGY).setMinGlobalLimited(1)
                        .setMaxGlobalLimited(2).setPreviewCount(1))
                .or(IvBufferRegistry.materialPorts(MAX_SUPER_BUFFERS));
        var white = requiredBlockBlock("gtceu:white_metal_sheet");
        var steel = requiredBlockBlock("gtceu:solid_machine_casing");
        var multi = requiredBlockBlock("gtlcore:multi_functional_casing");
        // Ordered fallback candidates, keeping the same single shared ability predicate/counters.
        var fill = new TraceabilityPredicate(w -> w.getBlockState().is(white) || w.getBlockState().is(steel) || w.getBlockState().is(multi),
                StableBlockCandidates.mark(() -> new BlockInfo[]{new BlockInfo(white.defaultBlockState()),
                    new BlockInfo(steel.defaultBlockState()), new BlockInfo(multi.defaultBlockState())}));
        var hatches = fill.or(abilities);
        var lamp = requiredBlockBlock("gtceu:white_lamp");
        var lampState = lamp.defaultBlockState().setValue(LampBlock.INVERTED,true)
            .setValue(LampBlock.LIGHT,true).setValue(LampBlock.BLOOM,false);
        var lamps = new TraceabilityPredicate(w -> w.getBlockState().is(lamp),
            StableBlockCandidates.mark(() -> new BlockInfo[]{LampPlacement.info(lampState)}));
        return StructurePatterns.start("/data/gtl_enhancedcore/structures/integrated_universal_factory.pattern.gz")
                .where('C', Predicates.controller(Predicates.blocks(definition.get())))
                .where('X', hatches)
                .where('Q', hatches)
                .where('A', requiredBlock("gtlcore:multi_functional_casing"))
                .where('D', requiredBlock("gtceu:solid_machine_casing"))
                .where('W', requiredBlock("gtceu:white_metal_sheet"))
                .where('B', requiredBlock("gtceu:black_metal_sheet"))
                .where('O', requiredBlock("gtceu:orange_metal_sheet"))
                .where('F', lamps)
                .where('.', Predicates.air())
                .build();
    }
}
