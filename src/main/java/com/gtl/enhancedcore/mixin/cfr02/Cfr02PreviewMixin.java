package com.gtl.enhancedcore.mixin.cfr02;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.renderer.CompressedFusionSeriesRenderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=FormedMachinePreview.class,remap=false)
public abstract class Cfr02PreviewMixin{
 private static final ResourceLocation CFR02=new ResourceLocation("gtl_enhancedcore","compressed_fusion_reactor_series");
 @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void cfr02$asset(ResourceLocation id,CallbackInfoReturnable<Boolean> ci){if(CFR02.equals(id))ci.setReturnValue(CompressedFusionSeriesRenderer.preparePreview());}
}