package com.gtl.enhancedcore.mixin.cri;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cri.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Cri1Dispatch;
import com.gtl.enhancedcore.client.renderer.Cri1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Cri1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void cri$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Cri1Site.ID.equals(id)&&Cri1Site.enabled())cir.setReturnValue(Cri1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void cri$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Cri1Site.ID.equals(m.getDefinition().getId()) && Cri1Site.enabled()){Cri1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Cri1ScenePass mf){mf.cri1$install(null);}}
}