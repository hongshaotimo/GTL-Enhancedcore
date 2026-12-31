package com.gtl.enhancedcore.mixin.ldlib.client;

import com.gtl.enhancedcore.client.performance.RendererRegistrations;
import com.lowdragmc.lowdraglib.client.forge.ClientProxyImpl;
import com.lowdragmc.lowdraglib.client.renderer.IRenderer;
import java.util.Iterator;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = ClientProxyImpl.class, remap = false)
public abstract class ModelRendererSnapshotMixin {
    @Redirect(method = "registerModels",
            slice = @Slice(from = @At(value = "FIELD", target = RendererRegistrations.REGISTRY)),
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;", ordinal = 0),
            require = 1, allow = 1)
    private Iterator<IRenderer> enhancedcore$additionalRenderers(Set<IRenderer> registered) {
        return RendererRegistrations.snapshot(registered);
    }
}
