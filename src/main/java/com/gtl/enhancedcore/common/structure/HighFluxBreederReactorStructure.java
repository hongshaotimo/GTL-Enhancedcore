package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;

/** HFBR-1: 55 × 58 × 49, controller (27, 2, 48), 112 candidate slots. */
public final class HighFluxBreederReactorStructure {
    private HighFluxBreederReactorStructure() {}

    public static FactoryBlockPattern create() {
        return ReviewedStructurePalette.bind(StructurePatterns.start(
                "/data/gtl_enhancedcore/structures/high_flux_breeder_reactor.pattern.gz"),
                "high_flux_breeder_reactor");
    }
}
