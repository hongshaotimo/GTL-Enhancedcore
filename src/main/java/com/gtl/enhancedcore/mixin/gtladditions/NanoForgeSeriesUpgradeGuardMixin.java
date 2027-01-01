// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtladditions;

import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait.Activation;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {StructureTierTrait.class},
    remap = false
)
public abstract class NanoForgeSeriesUpgradeGuardMixin {
    @Inject(
        method = {"activate"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void enhanced$nanoCheckBeforeActivation(BlockPos origin, CallbackInfoReturnable<Activation> result) {
        if (((StructureTierTrait)(Object)this).getMachine() instanceof NanoForgeSeriesMachine n) {
            Component reason = n.activationBlocker();
            if (reason != null) {
                result.setReturnValue(new Activation(List.of(reason), List.of(), List.of()));
            }
        }
    }

    @ModifyVariable(
        method = {"scan"},
        at = @At("HEAD"),
        index = 2,
        argsOnly = true,
        require = 1
    )
    private int enhanced$nanoSafeUpperBound(int requested) {
        return ((StructureTierTrait)(Object)this).getMachine() instanceof NanoForgeSeriesMachine n && requested >= 4 ? n.capNativeScan(requested) : requested;
    }
}
