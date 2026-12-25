package com.gtl.enhancedcore.mixin.vcm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.vcm.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Vcm1Dispatch;
import com.gtl.enhancedcore.client.renderer.Vcm1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Vcm1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void vcm$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Vcm1Site.ID.equals(id)&&Vcm1Site.enabled())cir.setReturnValue(Vcm1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void vcm$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Vcm1Site.ID.equals(m.getDefinition().getId()) && Vcm1Site.enabled()){Vcm1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Vcm1ScenePass mf){mf.vcm1$install(null);}}
}