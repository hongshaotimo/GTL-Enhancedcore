package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.me.service.CraftingService;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = CraftingService.class, remap = false)
public abstract class RelayCraftingMixin {
    @Shadow @Final private IGrid grid;

    // Wrap the whole method so GTL's early returns from virtual CPUs are included.
    @WrapMethod(method = "submitJob", remap = false)
    private ICraftingSubmitResult enhanced$accepted(ICraftingPlan plan, ICraftingRequester requester, ICraftingCPU cpu,
            boolean prioritizePower, IActionSource source, Operation<ICraftingSubmitResult> original) {
        var result = original.call(plan, requester, cpu, prioritizePower, source);
        if (result.successful() && !plan.simulation() && !grid.getActiveMachines(QuestRelayEntity.class).isEmpty()) {
            var output = plan.finalOutput();
            QuestRelayEntity.observe(grid, output.what(), output.amount(), true);
            for (var input : plan.usedItems())
                QuestRelayEntity.observe(grid, input.getKey(), input.getLongValue(), false);
            plan.patternTimes().forEach((pattern, count) -> {
                for (var stack : pattern.getOutputs()) {
                    if (count <= 0 || stack.amount() <= 0) continue;
                    long amount = count > Long.MAX_VALUE / stack.amount() ? Long.MAX_VALUE : count * stack.amount();
                    QuestRelayEntity.observe(grid, stack.what(), amount, true);
                }
            });
        }
        return result;
    }

    @WrapMethod(method = "insertIntoCpus", remap = false)
    private long enhanced$returned(AEKey key, long amount, Actionable mode, Operation<Long> original) {
        long accepted = original.call(key, amount, mode);
        if (mode == Actionable.MODULATE && accepted > 0) QuestRelayEntity.observe(grid, key, accepted, true);
        return accepted;
    }
}
