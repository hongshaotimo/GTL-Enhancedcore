package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntries;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntry;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeTheme;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Append before Kotlin freezes the native list, so another series' RETURN injector can still run. */
@Mixin(value = StructureUpgradeEntries.class, remap = false)
public abstract class CompressedFusionSeriesUpgradeEntriesMixin {
    @ModifyArg(method = "entries()Ljava/util/List;", index = 0, require = 1,
            at = @At(value = "INVOKE", target = "Lkotlin/collections/CollectionsKt;build(Ljava/util/List;)Ljava/util/List;",
                    remap = false), remap = false)
    private List<StructureUpgradeEntry> enhanced$appendCompressedUpgrades(List<StructureUpgradeEntry> entries) {
        var definition = GTLEnhancedcoreMachines.getCompressedFusionReactorSeries();
        if (definition == null) return entries;
        var spec = CompressedFusionSeriesMachine.SPEC;
        for (int next = spec.getMinTier() + 1; next <= spec.getMaxTier(); next++) {
            int target = next;
            if (entries.stream().anyMatch(entry -> entry.getMachine() == definition && entry.getToTier() == target)) continue;
            entries.add(new StructureUpgradeEntry(definition, target, spec.getMaxTier(), spec.requirement(target),
                    StructureUpgradeTheme.Companion.getDEFAULT()));
        }
        return entries;
    }
}
