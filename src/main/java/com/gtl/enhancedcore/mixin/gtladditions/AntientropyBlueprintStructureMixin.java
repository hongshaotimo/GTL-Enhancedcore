package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtladd.gtladditions.api.pattern.RemainingStructurePattern;
import com.gtladd.gtladditions.common.data.StructureRenderType;
import com.gtladd.gtladditions.common.machine.trait.StructureModifyTrait;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The ADD removal coordinates describe the native core, not the restored blueprint. */
@Mixin(value = StructureModifyTrait.class, remap = false)
public abstract class AntientropyBlueprintStructureMixin {
    @Shadow public abstract StructureRenderType getRenderType();

    private static boolean enhancedcore$usesFullBlueprint(StructureRenderType type) {
        return type == StructureRenderType.ANTIENTROPY_CONDENSATION || type == StructureRenderType.SPACE_ORE_PROCESSOR;
    }

    @Inject(method = "form", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$keepBlueprintBlocks(CallbackInfo ci) {
        if (enhancedcore$usesFullBlueprint(getRenderType())) ci.cancel();
    }

    @WrapOperation(method = "prepareRemainingPattern", at = @At(value = "INVOKE", target =
            "Lcom/gtladd/gtladditions/api/pattern/RemainingStructurePattern;create(Lcom/gregtechceu/gtceu/api/pattern/BlockPattern;Lcom/gtladd/gtladditions/common/data/StructureRenderType;)Lcom/gregtechceu/gtceu/api/pattern/BlockPattern;"), require = 1)
    private BlockPattern enhancedcore$validateFullBlueprint(RemainingStructurePattern rules, BlockPattern full,
            StructureRenderType type, Operation<BlockPattern> original) {
        return enhancedcore$usesFullBlueprint(type) ? full : original.call(rules, full, type);
    }
}
