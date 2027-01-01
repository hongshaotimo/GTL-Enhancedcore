package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.PreviewPreparation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.gtl.enhancedcore.client.preview.PreviewPatternMemory;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gtl.enhancedcore.client.preview.EmptyPreviewCells;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PatternPreviewWidget.class, remap = false)
public abstract class FormedPreviewSceneMixin {
    @Shadow private SceneWidget sceneWidget;
    @Shadow private int layer;

    // Reserve the compact view's title, two machine-info lines and material row. The full-screen
    // controls capture this geometry on construction and restore it after leaving full-screen.
    @Inject(method = "ensurePreview", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget;setPage(ILcom/lowdragmc/lowdraglib/gui/util/ClickData;)V"), require = 1)
    private void enhanced$fitCompactViewport(CallbackInfo ci) {
        int top = 37;
        int bottom = sceneWidget.getSelfPositionY() + sceneWidget.getSizeHeight() - 22;
        sceneWidget.setSelfPosition(sceneWidget.getSelfPositionX(), top);
        sceneWidget.setSize(sceneWidget.getSizeWidth(), Math.max(1, bottom - top));
    }

    // Core 1.2.3.4: this final branch only copies/masks positions into the scene. The real
    // setupScene does that again after modules are merged. Keep matching and formController intact.
    @ModifyExpressionValue(method = "loadControllerFormed", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController;isFormed()Z"), require = 1, allow = 1)
    private boolean enhanced$drawOnlyAttachedScene(boolean formed) {
        return formed && !PreviewPreparation.preparingWithoutScene(this);
    }

    @Redirect(method = "loadControllerFormed", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController;getPattern()Lcom/gregtechceu/gtceu/api/pattern/BlockPattern;"), require = 1)
    private BlockPattern enhanced$previewPattern(IMultiController controller) {
        return EmptyPreviewCells.forWidget(controller);
    }

    @Redirect(method = "loadModuleFormed", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/machine/feature/multiblock/IMultiController;getPattern()Lcom/gregtechceu/gtceu/api/pattern/BlockPattern;"), require = 1)
    private static BlockPattern enhanced$modulePattern(IMultiController controller) {
        return EmptyPreviewCells.forWidget(controller);
    }

    @Inject(method = "setupScene(Lorg/gtlcore/gtlcore/api/gui/PatternPreviewWidget$MBPattern;Z)V", at = @At(value = "INVOKE", target = "Lcom/lowdragmc/lowdraglib/gui/widget/SceneWidget;setRenderedCore(Ljava/util/Collection;Lcom/lowdragmc/lowdraglib/client/scene/ISceneBlockRenderHook;)Lcom/lowdragmc/lowdraglib/gui/widget/SceneWidget;", shift = At.Shift.AFTER), require = 1)
    private void enhanced$configureFormedModel(@Coerce Object pattern, boolean preserveView, CallbackInfo ci) {
        var controller=((PreviewPatternMemory)pattern).enhanced$previewController();
        int cumulativeTier=0;
        if ((controller instanceof NanoForgeSeriesMachine || controller instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine) && !PreviewPreparation.isDeferredCut(this)) {
            var shown=com.gtl.enhancedcore.client.preview.AddTierPreviewSelection.shown(this);
            if (shown!=null && shown.getFirst()==0 && !shown.isEmpty()) cumulativeTier=shown.getLast();
        }
        FormedMachinePreview.configure(sceneWidget,controller,layer,cumulativeTier);
    }
}
