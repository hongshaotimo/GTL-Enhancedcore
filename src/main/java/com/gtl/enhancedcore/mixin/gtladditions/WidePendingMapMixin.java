package com.gtl.enhancedcore.mixin.gtladditions;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.WidePendingOutputs;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the pending output table, never per-pattern input stock. */
@Mixin(value = {MESuperExtendedOutputPartMachine.class, MESuperPatternBufferPartMachine.class}, remap = false)
public abstract class WidePendingMapMixin {
    @Redirect(method = "<init>", at = @At(value = "NEW",
            target = "()Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap;"), require = 1, allow = 1)
    private Object2ObjectOpenHashMap<AEKey, Int128> enhancedcore$pendingOutputs() {
        return new WidePendingOutputs();
    }
}
