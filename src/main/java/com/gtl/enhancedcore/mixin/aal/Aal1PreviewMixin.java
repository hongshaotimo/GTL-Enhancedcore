package com.gtl.enhancedcore.mixin.aal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Aal1Dispatch;
import com.gtl.enhancedcore.client.renderer.Aal1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Aal1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void aal$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Aal1Site.ID.equals(id)&&Aal1Site.enabled())cir.setReturnValue(Aal1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void aal$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Aal1Site.ID.equals(m.getDefinition().getId()) && Aal1Site.enabled()){Aal1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Aal1ScenePass mf){mf.aal1$install(null);}}
}