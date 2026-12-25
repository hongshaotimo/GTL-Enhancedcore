package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.registry.registrate.MachineBuilder;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Register the existing provider even where the upstream renderer only supplied a baked casing. */
@Mixin(value = MachineBuilder.class, remap = false)
public abstract class UhvMachineRegistrationMixin {
    @Inject(method = "register()Lcom/gregtechceu/gtceu/api/machine/MachineDefinition;", at = @At("HEAD"))
    private void enhanced$registerUhvAttachment(CallbackInfoReturnable<MachineDefinition> cir) {
        var builder = (MachineBuilder<?>) (Object) this;
        if (com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allow(builder.id) && UhvMachineRenderer.targets(builder.id))
            builder.hasTESR(true);
    }
}
