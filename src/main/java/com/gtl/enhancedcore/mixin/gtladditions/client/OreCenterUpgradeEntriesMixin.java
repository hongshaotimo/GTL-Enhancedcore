package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.ore.OreWorks;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntries;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeEntry;
import com.gtladd.gtladditions.integration.xei.structureupgrade.StructureUpgradeTheme;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value=StructureUpgradeEntries.class,remap=false)
public abstract class OreCenterUpgradeEntriesMixin {
    @ModifyArg(method="entries()Ljava/util/List;",index=0,require=1,at=@At(value="INVOKE",
            target="Lkotlin/collections/CollectionsKt;build(Ljava/util/List;)Ljava/util/List;",remap=false),remap=false)
    private List<StructureUpgradeEntry> enhanced$appendOreUpgrades(List<StructureUpgradeEntry> entries) {
        var definition=GTLEnhancedcoreMachines.getOreCenter();
        if (definition == null) return entries;
        var spec=OreWorks.SPEC;
        for (int stage=2;stage<=spec.getMaxTier();stage++) {
            int to=stage;
            if (entries.stream().noneMatch(e -> e.getMachine()==definition && e.getToTier()==to))
                entries.add(new StructureUpgradeEntry(definition,to,spec.getMaxTier(),spec.requirement(to),
                        StructureUpgradeTheme.Companion.getDEFAULT()));
        }
        return entries;
    }
}

