package com.gtl.enhancedcore.mixin.ldlib.client;

import com.bawnorton.mixinsquared.TargetHandler;
import com.gtl.enhancedcore.client.performance.RendererRegistrations;
import com.lowdragmc.lowdraglib.client.renderer.IRenderer;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = SpriteResourceLoader.class, priority = 1100, remap = false)
public abstract class AtlasRendererSnapshotMixin {
    @TargetHandler(mixin = "com.lowdragmc.lowdraglib.core.mixins.SpriteResourceLoaderMixin", name = "injectLoad")
    @Redirect(method = "@MixinSquared:Handler",
            slice = @Slice(from = @At(value = "FIELD", target = RendererRegistrations.REGISTRY)),
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;", ordinal = 0),
            require = 1, allow = 1)
    private static Iterator<IRenderer> enhancedcore$atlasRenderers(Set<IRenderer> registered) {
        return RendererRegistrations.snapshot(registered);
    }
}
