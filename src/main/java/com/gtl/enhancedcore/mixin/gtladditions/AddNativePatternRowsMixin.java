package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.structure.ResourcePatternBuilder;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Opt in only the audited native ADD matrices; keep the original reader and predicate bindings. */
@Mixin(targets = "com.gtladd.gtladditions.common.machine.multiblock.structure.StructureResourceLoader", remap = false)
public abstract class AddNativePatternRowsMixin {
    @Inject(method = "loadFactoryPattern(Ljava/lang/String;Ljava/lang/String;Ljava/util/List;"
            + "[Lcom/gregtechceu/gtceu/api/pattern/util/RelativeDirection;)Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;",
            at = @At("RETURN"), require = 1)
    private void enhancedcore$shareNativeRows(String resourcePath, String expectedId, List<?> repeatableAisles,
            RelativeDirection[] directions, CallbackInfoReturnable<FactoryBlockPattern> cir) {
        switch (resourcePath) {
            case "multiblock/heart_of_the_cosmos.bin", "multiblock/apocalyptic_quantum_warp_matrix.bin",
                    "multiblock/annihilate_generator.bin" ->
                    ((ResourcePatternBuilder) cir.getReturnValue()).enhanced$shareResourceRows();
        }
    }
}
