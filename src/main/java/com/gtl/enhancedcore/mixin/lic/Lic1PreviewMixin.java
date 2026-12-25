package com.gtl.enhancedcore.mixin.lic;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lic.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Lic1Dispatch;
import com.gtl.enhancedcore.client.renderer.Lic1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Lic1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void lic$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Lic1Site.ID.equals(id)&&Lic1Site.enabled())cir.setReturnValue(Lic1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void lic$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Lic1Site.ID.equals(m.getDefinition().getId()) && Lic1Site.enabled()){Lic1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Lic1ScenePass mf){mf.lic1$install(null);}}
}