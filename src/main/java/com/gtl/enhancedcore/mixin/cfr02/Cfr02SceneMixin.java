package com.gtl.enhancedcore.mixin.cfr02;
import com.gtl.enhancedcore.client.preview.*;import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.client.renderer.CompressedFusionSeriesRenderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=PatternPreviewWidget.class,remap=false)
public abstract class Cfr02SceneMixin {
 @Shadow private SceneWidget sceneWidget;@Shadow private int layer;
 @Inject(method="setupScene",at=@At("RETURN")) private void cfr02$nativeTier(@Coerce Object pattern,CallbackInfo ci){
   var m=((PreviewPatternMemory)pattern).enhanced$previewController();if(!(m instanceof CompressedFusionSeriesMachine))return;
   var shown=AddTierPreviewSelection.shown(this);int tier=shown==null||shown.isEmpty()||shown.getFirst()!=0||PreviewPreparation.isDeferredCut(this)?0:shown.getLast();
   CompressedFusionSeriesRenderer.configurePreview(sceneWidget,m,layer,tier);}
}