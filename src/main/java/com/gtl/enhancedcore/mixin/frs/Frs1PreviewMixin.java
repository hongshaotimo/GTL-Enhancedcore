package com.gtl.enhancedcore.mixin.frs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.client.renderer.FusionSeriesRenderer;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Frs1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void frs$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cb){
        if("gtl_enhancedcore".equals(id.getNamespace()) && "fusion_reactor_series".equals(id.getPath())) cb.setReturnValue(FusionSeriesRenderer.prepareFrsPreview()); }
}
