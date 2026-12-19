package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.recipe.SpaceRecipeMaterials;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Only the pack-owned pillar, cap and plate keys change. Other registry requests pass through. */
@Mixin(targets = "org.gtlcore.gtlcore.utils.Registries", remap = false)
public abstract class StructureMaterialsMixin {
    @ModifyVariable(method = {"getBlock", "getItemStack(Ljava/lang/String;I)Lnet/minecraft/world/item/ItemStack;"},
            at = @At("HEAD"), argsOnly = true, index = 0, require = 2)
    private static String enhancedcore$materials(String id) {
        return id != null && id.startsWith("ad_astra:") ? SpaceRecipeMaterials.resolve(id) : id;
    }
}
