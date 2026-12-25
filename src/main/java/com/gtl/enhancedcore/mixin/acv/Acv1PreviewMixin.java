package com.gtl.enhancedcore.mixin.acv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.acv.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Acv1Dispatch;
import com.gtl.enhancedcore.client.renderer.Acv1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Acv1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void acv$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Acv1Site.ID.equals(id)&&Acv1Site.enabled())cir.setReturnValue(Acv1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void acv$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Acv1Site.ID.equals(m.getDefinition().getId()) && Acv1Site.enabled()){Acv1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Acv1ScenePass mf){mf.acv1$install(null);}}
}