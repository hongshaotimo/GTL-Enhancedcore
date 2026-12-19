package com.gtl.enhancedcore.mixin.performance;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.common.performance.TerminalBuildTasks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UltimateTerminalBehavior.class, priority = 1500, remap = false)
public abstract class UltimateTerminalBuildMixin {
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$alreadyBuilding(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (TerminalBuildTasks.rejectRepeat(context)) cir.setReturnValue(InteractionResult.CONSUME);
    }

    // Only the ordinary unformed branch. The second call is a replacement followed by onPartUnload.
    // ADD's tiered-machine HEAD callback, small patterns and direct callers stay synchronous.
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lorg/gtlcore/gtlcore/api/pattern/AdvancedBlockPattern;autoBuild(Lnet/minecraft/world/entity/player/Player;Lcom/gregtechceu/gtceu/api/pattern/MultiblockState;Lorg/gtlcore/gtlcore/common/item/UltimateTerminalBehavior$AutoBuildSetting;)V"),
            require = 1, allow = 1)
    private void enhanced$buildInBatches(AdvancedBlockPattern pattern, Player player, MultiblockState state,
            AutoBuildSetting setting, Operation<Void> original, @Local(argsOnly = true) UseOnContext context) {
        if (!TerminalBuildTasks.trySubmit(pattern, player, state, setting, context)) {
            original.call(pattern, player, state, setting);
        }
    }
}
