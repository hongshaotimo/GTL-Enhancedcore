package com.gtl.enhancedcore.mixin.mlf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mlf.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mlf1Dispatch;
import com.gtl.enhancedcore.client.renderer.Mlf1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mlf1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mlf$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mlf1Site.ID.equals(id)&&Mlf1Site.enabled())cir.setReturnValue(Mlf1Renderer.previewAsset().preparePreview());}
}
