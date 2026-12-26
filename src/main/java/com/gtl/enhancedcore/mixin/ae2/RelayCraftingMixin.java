package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEKey;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = CraftingCpuLogic.class, remap = false)
public abstract class RelayCraftingMixin {
    @Shadow @Final private CraftingCPUCluster cluster;
    @Shadow public abstract long getStored(AEKey key);

    // Wrap the entire insert, including GTL's early return for Graph jobs.
    @WrapMethod(method = "insert", remap = false)
    private long enhanced$returned(AEKey key, long amount, Actionable mode, Operation<Long> original) {
        long accepted = original.call(key, amount, mode);
        if (mode == Actionable.MODULATE && accepted > 0)
            QuestRelayEntity.observeReturn(cluster.getGrid(), key, accepted, getStored(key), false);
        return accepted;
    }
}
