package com.gtl.enhancedcore.mixin.gtlcore.client;

import org.gtlcore.gtlcore.common.recipe.RecipeModify;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

/** Rename only the startup-energy suffix rendered on the native fusion recipe card. */
@Mixin(value = RecipeModify.class, remap = false)
abstract class FusionStartupLevelLabelMixin {
    @WrapOperation(method = "lambda$init$2(Lnet/minecraft/nbt/CompoundTag;)Ljava/lang/String;",
            at = @At(value = "INVOKE", target = "Lcom/lowdragmc/lowdraglib/utils/LocalizationUtils;"
                    + "format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;", remap = false),
            require = 0, expect = 1, remap = false)
    private static String enhanced$renameStartupLevel(String key, Object[] original, Operation<String> format) {
        if (!"gtceu.recipe.eu_to_starts".equals(key) || original == null || original.length != 2
                || !(original[1] instanceof String mark)) return format.call(key, original);
        // RecipeModify has already formatted the MEU and chosen the mark from startup heat, not voltage.
        int level = switch (mark) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            case "V" -> 5;
            default -> 0;
        };
        if (level == 0) return format.call(key, original);
        return format.call("gtl_enhancedcore.recipe.fusion.startup_level", new Object[] {original[0], level});
    }
}
