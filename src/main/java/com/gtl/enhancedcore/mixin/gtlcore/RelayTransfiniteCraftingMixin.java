package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ftbquests.QuestRelayEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingCPU;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = TransfiniteCraftingLogic.class, remap = false)
public abstract class RelayTransfiniteCraftingMixin {
    @Shadow @Final private TransfiniteCraftingCPU cpu;
    @Shadow public abstract long getStored(AEKey key);

    @WrapMethod(method = "insert", remap = false)
    private long enhanced$returned(AEKey key, long amount, Actionable mode, Operation<Long> original) {
        long accepted = original.call(key, amount, mode);
        if (mode == Actionable.MODULATE && accepted > 0)
            QuestRelayEntity.observeReturn(cpu.getGrid(), key, accepted, getStored(key), true);
        return accepted;
    }
}
