// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.registry.registrate.MachineBuilder;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {MachineBuilder.class},
    remap = false
)
public abstract class StellarForgeRendererMixin {
    @Inject(
        method = {"register()Lcom/gregtechceu/gtceu/api/machine/MachineDefinition;"},
        at = {@At("HEAD")}
    )
    private void stellar$renderer(CallbackInfoReturnable<MachineDefinition> cir) {
        MachineBuilder<?> builder = (MachineBuilder<?>)(Object)this;
        ResourceLocation id = builder.id;
        if (id.getNamespace().equals("gtceu") && id.getPath().equals("star_ultimate_material_forge_factory")) {
            builder.renderer(
                    () -> new WorkableCasingMachineRenderer(
                        new ResourceLocation("gtlcore", "block/molecular_casing"), new ResourceLocation("gtceu", "block/multiblock/fusion_reactor")
                    )
                )
                .hasTESR(false);
        }
    }
}
