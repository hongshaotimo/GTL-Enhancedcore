package com.gtl.enhancedcore.mixin.performance.client;

import com.google.common.collect.Maps;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Map;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Private animation and placement data must not be deserialized a second time as BlockModel.
 * Filter only the block bakery's discovery result. Direct reads and pack priorities are unchanged. */
@Mixin(value = ModelManager.class, remap = false)
public abstract class ModelMetadataMixin {
    @ModifyReturnValue(method = {
            "lambda$loadBlockModels$7(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;",
            "m_246360_(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;"
    }, at = @At("RETURN"), require = 1, remap = false)
    private static Map<ResourceLocation, Resource> enhancedcore$skipAnimationData(Map<ResourceLocation, Resource> files) {
        return Maps.filterKeys(files, id -> {
            if (!"gtl_enhancedcore".equals(id.getNamespace())) return true;
            String path = id.getPath();
            if (!path.startsWith("models/formed/")) return true;
            return !(path.endsWith(".timeline.json") || path.endsWith(".fit.json") ||
                    path.endsWith(".index.json") || path.endsWith(".segments.json") ||
                    path.endsWith(".clearance.json") || path.endsWith(".finishes.json") || path.endsWith(".far.json"));
        });
    }
}
