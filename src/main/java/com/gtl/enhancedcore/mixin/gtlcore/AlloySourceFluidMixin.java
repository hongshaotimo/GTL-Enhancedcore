package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.integration.LegacyRecipeInputs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.event.SourceTooltipRegistrationEvent;
import org.gtlcore.gtlcore.common.data.source_tooltip.SourceTooltip;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Core's alloy tooltip guesses fluid names from ingots. Missing guesses would label water instead. */
@Mixin(targets = "org.gtlcore.gtlcore.common.data.source_tooltip.register.SourceTooltipRegister$AlloySmelter", remap = false)
public abstract class AlloySourceFluidMixin {
    @WrapOperation(method = "register", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/event/SourceTooltipRegistrationEvent;register$fluid(Ljava/lang/String;)Lorg/gtlcore/gtlcore/common/data/source_tooltip/SourceTooltip;"),
            require = 0, allow = 1)
    private static SourceTooltip enhancedcore$existingAlloy(SourceTooltipRegistrationEvent event, String id,
                                                            Operation<SourceTooltip> original) {
        if (LegacyRecipeInputs.CORE_1234 && !ForgeRegistries.FLUIDS.containsKey(new ResourceLocation(id))) {
            // The caller already skips null; keep the ingot tooltip and any real mod-added fluid.
            return null;
        }
        return original.call(event, id);
    }
}
