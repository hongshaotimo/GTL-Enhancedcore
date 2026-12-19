package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.performance.bloom.RubberPlanksAlias;
import net.minecraft.client.renderer.texture.atlas.sources.SingleFile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** GTLCore's generated emissive alias uses a SingleFile with distinct input and output IDs. */
@Mixin(SingleFile.class)
public abstract class RubberPlanksAliasMixin {
    @Shadow @Final private ResourceLocation resourceId;

    @ModifyArg(method = "run(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/client/renderer/texture/atlas/SpriteSource$Output;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/atlas/SpriteSource$Output;add(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/server/packs/resources/Resource;)V"),
            index = 1, require = 1, allow = 1)
    private Resource enhancedcore$guardRubberPlanks(ResourceLocation sprite, Resource selected) {
        return RubberPlanksAlias.guard(resourceId, sprite, selected);
    }
}
