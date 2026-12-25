package com.gtl.enhancedcore.mixin.pcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcp.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Pcp1Dispatch;
import com.gtl.enhancedcore.client.renderer.Pcp1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Pcp1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void pcp$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Pcp1Site.ID.equals(id)&&Pcp1Site.enabled())cir.setReturnValue(Pcp1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void pcp$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Pcp1Site.ID.equals(m.getDefinition().getId()) && Pcp1Site.enabled()){Pcp1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Pcp1ScenePass mf){mf.pcp1$install(null);}}
}