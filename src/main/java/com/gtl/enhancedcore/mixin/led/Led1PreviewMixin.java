package com.gtl.enhancedcore.mixin.led;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.led.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Led1Dispatch;
import com.gtl.enhancedcore.client.renderer.Led1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,priority=1300,remap=false)
public abstract class Led1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void led$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Led1Site.ID.equals(id)&&Led1Site.enabled())cir.setReturnValue(Led1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("HEAD")) private static void led$clear(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){if(s!=null&&s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Led1ScenePass p)p.led1$install(null);}
    @Inject(method="configure",at=@At("RETURN")) private static void led$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Led1Site.ID.equals(m.getDefinition().getId()) && Led1Site.enabled()){Led1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Led1ScenePass mf){mf.led1$install(null);}}
}