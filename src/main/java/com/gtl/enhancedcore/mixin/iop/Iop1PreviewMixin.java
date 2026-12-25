package com.gtl.enhancedcore.mixin.iop;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.iop.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Iop1Dispatch;
import com.gtl.enhancedcore.client.renderer.Iop1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Iop1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void iop$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Iop1Site.ID.equals(id)&&Iop1Site.enabled())cir.setReturnValue(Iop1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void iop$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Iop1Site.ID.equals(m.getDefinition().getId()) && Iop1Site.enabled()){Iop1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Iop1ScenePass mf){mf.iop1$install(null);}}
}