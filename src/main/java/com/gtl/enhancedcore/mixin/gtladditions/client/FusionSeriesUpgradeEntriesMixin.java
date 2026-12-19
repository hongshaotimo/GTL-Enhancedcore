package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntries;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntry;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeTheme;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The native XEI catalog is hard-coded, not an IStructureTierMachine registry scan. */
@Mixin(value = StructureUpgradeEntries.class, remap = false)
public abstract class FusionSeriesUpgradeEntriesMixin {
    @Inject(method = "entries", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhanced$seriesUpgrades(CallbackInfoReturnable<List<StructureUpgradeEntry>> result) {
        var definition = GTLEnhancedcoreMachines.getFusionReactorSeries();
        if (definition == null) return;
        var entries = new ArrayList<>(result.getReturnValue());
        var spec = FusionSeriesMachine.SPEC;
        for (int next = spec.getMinTier() + 1; next <= spec.getMaxTier(); next++) {
            int target = next;
            if (entries.stream().anyMatch(e -> e.getMachine() == definition && e.getToTier() == target)) continue;
            entries.add(new StructureUpgradeEntry(definition, target, spec.getMaxTier(), spec.requirement(target),
                    StructureUpgradeTheme.Companion.getDEFAULT()));
        }
        result.setReturnValue(List.copyOf(entries));
    }
}
