package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.common.machine.NanoForgeProgression;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First original production route creates the sole series controller, with Carbon research unchanged.
 * Retired high-tier builders do not publish either an independent controller or its obsolete research entry. */
@Mixin(targets="org.gtlcore.gtlcore.integration.kjs.recipes.C2MachineRecipe",remap=false)
public abstract class NanoForgeNativeAssemblerMixin {
    @Unique private int enhanced$nanoLegacyTier;
    @Inject(method="<init>(Lcom/gregtechceu/gtceu/api/recipe/GTRecipeType;Ljava/lang/String;I)V",at=@At("RETURN"),require=1)
    private void enhanced$nanoRecipeIdentity(GTRecipeType type,String id,int duration,CallbackInfo ci) {
        enhanced$nanoLegacyTier=NanoForgeProgression.legacyTier(id);
    }
    @ModifyVariable(method="item(Ljava/lang/String;I)Lcom/gregtechceu/gtceu/api/recipe/content/Content;",
            at=@At("HEAD"),index=0,argsOnly=true,require=1)
    private static String enhanced$nanoFirstOutput(String id) {
        return NanoForgeProgression.legacyTier(id)==1 ? NanoForgeSeriesMachine.ID.toString() : id;
    }
    @Inject(method="save(Ljava/util/function/Consumer;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void enhanced$nanoDisableFormerUpperRecipes(Consumer<GTRecipeBuilder> callback,CallbackInfo ci) {
        if (enhanced$nanoLegacyTier>=2) ci.cancel();
    }
}
