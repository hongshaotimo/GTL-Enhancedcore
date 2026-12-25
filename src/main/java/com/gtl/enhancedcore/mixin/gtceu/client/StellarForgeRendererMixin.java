package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.registry.registrate.MachineBuilder;
import com.gtl.enhancedcore.client.renderer.machine.StellarForgeMachineRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MachineBuilder.class, remap = false)
public abstract class StellarForgeRendererMixin {
    @Inject(method = "register()Lcom/gregtechceu/gtceu/api/machine/MachineDefinition;", at = @At("HEAD"))
    private void stellar$renderer(CallbackInfoReturnable<MachineDefinition> cir) {
        var builder = (MachineBuilder<?>)(Object)this;
        var id = builder.id;
        if (!com.gtl.enhancedcore.common.structure.StellarForgeField.ID.equals(id)) return;
        builder.renderer(StellarForgeMachineRenderer::new);
    }
}
