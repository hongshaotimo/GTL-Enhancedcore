package com.gtl.enhancedcore.mixin.hfbr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hfbr.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Hfbr1Dispatch;
import com.gtl.enhancedcore.client.renderer.Hfbr1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Hfbr1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void hfbr$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Hfbr1Site.ID.equals(id)&&Hfbr1Site.enabled())cir.setReturnValue(Hfbr1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void hfbr$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Hfbr1Site.ID.equals(m.getDefinition().getId()) && Hfbr1Site.enabled()){Hfbr1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Hfbr1ScenePass mf){mf.hfbr1$install(null);}}
}