package com.gtl.enhancedcore.mixin.ldlib.client;

import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldSceneRenderer.class, remap = false)
public abstract class FormedPreviewModelMixin implements FormedMachinePreview.SceneAccess {
    @Unique private Runnable enhanced$formedModel;

    @Override public void enhanced$setFormedModel(Runnable model) {
        enhanced$formedModel = model;
    }

    @Inject(method = "drawWorld", at = @At("TAIL"), require = 1)
    private void enhanced$drawFormedModel(CallbackInfo ci) {
        // The cached or immediate blocks have drawn; the scene camera and depth are still active.
        if (enhanced$formedModel != null) enhanced$formedModel.run();
    }
}
