package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferTransfer;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.gtlcore.gtlcore.common.item.patternpacker.PatternTapeItem;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tape has no exception handler for an unsupported IV snapshot. Reject it after normal permission checks. */
@Mixin(value = PatternTapeItem.class, remap = false)
public abstract class PatternTapeGuardMixin {
    @Inject(method = {"useOn", "m_6225_"}, at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/common/item/manipulator/ManipulatorSnapshot;capturePatternBuffer("
            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerPlayer;)"
            + "Lorg/gtlcore/gtlcore/common/item/manipulator/ManipulatorSnapshot;"),
            cancellable = true, require = 1, allow = 1)
    private void enhancedcore$guardPackedBuffer(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir,
            @Local MetaMachine machine) {
        if (!(machine instanceof MEPatternBufferPartMachine buffer)) return;
        String reason = IvBufferTransfer.cutBlocker(buffer);
        if (reason == null) return;
        if (context.getPlayer() instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable(reason), true);
        }
        cir.setReturnValue(InteractionResult.FAIL);
    }
}
