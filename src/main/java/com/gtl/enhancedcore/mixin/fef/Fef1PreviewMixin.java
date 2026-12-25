package com.gtl.enhancedcore.mixin.fef;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.fef.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Fef1Dispatch;
import com.gtl.enhancedcore.client.renderer.Fef1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Fef1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void fef$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Fef1Site.ID.equals(id)&&Fef1Site.enabled())cir.setReturnValue(Fef1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void fef$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Fef1Site.ID.equals(m.getDefinition().getId()) && Fef1Site.enabled()){Fef1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Fef1ScenePass mf){mf.fef1$install(null);}}
}