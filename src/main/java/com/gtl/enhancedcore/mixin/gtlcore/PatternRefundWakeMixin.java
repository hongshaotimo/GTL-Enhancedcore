package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** User refunds bypass MEIORecipeHandlePart, which normally wakes the sleeping AE ticker. */
@Mixin(value = {MEPatternBufferPartMachineBase.class, MEPatternBufferPartMachine.class,
        MESuperPatternBufferPartMachine.class}, remap = false)
public abstract class PatternRefundWakeMixin {
    // Core splits these methods between the base and its subclass. ADD overrides both.
    @Inject(method = {"onPatternChange(I)V", "refundAll(Lcom/lowdragmc/lowdraglib/gui/util/ClickData;)V"},
            at = {
                    @At(value = "INVOKE", shift = At.Shift.AFTER, target =
                            "Lorg/gtlcore/gtlcore/integration/ae2/AEUtils;reFunds("
                            + "Lit/unimi/dsi/fastutil/objects/Object2LongMap;Lappeng/api/networking/IGrid;"
                            + "Lappeng/api/networking/security/IActionSource;)Z"),
                    @At(value = "INVOKE", shift = At.Shift.AFTER, target =
                            "Lcom/gtladd/gtladditions/utils/wideBuffer/WideBufferTools;flushToNetwork("
                            + "Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap;Lappeng/api/networking/IGrid;"
                            + "Lappeng/api/networking/security/IActionSource;I)Z")
            }, require = 1, allow = 2)
    private void enhancedcore$afterManualRefund(CallbackInfo ci) {
        if (!((Object) this instanceof MEPatternBufferPartMachine buffer)) return;
        buffer.markDirty();
        var trait = buffer.getMETrait();
        if (trait.getIO() == IO.BOTH && PatternBufferAccess.hasPendingOutputs(buffer)) trait.notifySelfIO();
    }
}
