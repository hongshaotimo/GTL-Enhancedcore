package com.gtl.enhancedcore.mixin.jade;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.integration.jade.provider.RecipeLogicProvider;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Supply only the server payload. GTCEu and GTLCore retain their own Jade formatting and visibility. */
@Mixin(value = RecipeLogicProvider.class, priority = 850, remap = false)
public abstract class OreRecipeLogicProviderMixin {
    @Inject(method = "write(Lnet/minecraft/nbt/CompoundTag;Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;)V",
            at = @At("TAIL"), require = 1, allow = 1)
    private void gtle$oreRecipeLogicProvider(CompoundTag data, RecipeLogic logic, CallbackInfo ci) {
        if (!(logic.getMachine() instanceof OreCenterMachine center)) return;
        long paid=center.lastPaidEU();
        if(paid<=0)return;
        var recipe=new CompoundTag();
        recipe.putLong("EUt",paid);
        recipe.putBoolean("isInput",true);
        data.putBoolean("Working",true);
        data.put("Recipe",recipe);
    }
}
