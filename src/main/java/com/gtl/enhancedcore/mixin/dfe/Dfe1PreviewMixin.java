package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dfe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Dfe1Dispatch;
import com.gtl.enhancedcore.client.renderer.Dfe1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Dfe1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void dfe$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Dfe1Site.ID.equals(id)&&Dfe1Site.enabled())cir.setReturnValue(Dfe1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void dfe$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Dfe1Site.ID.equals(m.getDefinition().getId()) && Dfe1Site.enabled()){Dfe1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Dfe1ScenePass mf){mf.dfe1$install(null);}}
}