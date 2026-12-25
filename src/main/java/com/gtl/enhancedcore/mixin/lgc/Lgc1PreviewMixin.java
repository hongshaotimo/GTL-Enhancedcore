package com.gtl.enhancedcore.mixin.lgc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lgc.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Lgc1Dispatch;
import com.gtl.enhancedcore.client.renderer.Lgc1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Lgc1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void lgc$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Lgc1Site.ID.equals(id)&&Lgc1Site.enabled())cir.setReturnValue(Lgc1Renderer.previewAsset().preparePreview());}
}
