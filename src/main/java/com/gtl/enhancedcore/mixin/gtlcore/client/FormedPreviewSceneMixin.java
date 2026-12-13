package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.PreviewPatternMemory;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PatternPreviewWidget.class, remap = false)
public abstract class FormedPreviewSceneMixin {
    @Shadow @Final private SceneWidget sceneWidget;
    @Shadow private int layer;

    @Inject(method = "setupScene", at = @At("TAIL"), require = 1)
    private void enhanced$configureFormedModel(@Coerce Object pattern, CallbackInfo ci) {
        FormedMachinePreview.configure(sceneWidget, ((PreviewPatternMemory) pattern).enhanced$previewController(), layer);
    }
}
