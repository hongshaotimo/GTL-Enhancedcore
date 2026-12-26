package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

/** The earthbore checks existing bedrock as a site requirement. It is never a dismantling target. */
public final class EarthboreSiteCondition {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "titan_crip_earthbore");
    private static final Predicate<MultiblockState> BEDROCK = state -> state.getBlockState().is(Blocks.BEDROCK);

    private EarthboreSiteCondition() {}

    static TraceabilityPredicate create() {
        return new TraceabilityPredicate(BEDROCK, null);
    }

    public static boolean isSite(TraceabilityPredicate predicate) {
        return predicate.common.size() == 1 && predicate.limited.isEmpty()
                && predicate.common.getFirst().predicate == BEDROCK;
    }
}
