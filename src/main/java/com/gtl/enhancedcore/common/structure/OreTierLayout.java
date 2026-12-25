package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import java.util.function.IntUnaryOperator;

public final class OreTierLayout {
    private OreTierLayout() {}
    public static StructureTierLayout create(String resource, IntUnaryOperator tier) {
        StructureData data = StructurePatterns.data(resource);
        return new StructureTierLayout(1, 5, () -> GTLEnhancedcoreMachines.getOreCenter().getPatternFactory().get(),
                (z, y, x) -> tier.applyAsInt(data.symbol(x, y, z)));
    }
}
