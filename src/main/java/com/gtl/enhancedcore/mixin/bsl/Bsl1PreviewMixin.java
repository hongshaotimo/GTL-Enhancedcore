package com.gtl.enhancedcore.mixin.bsl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.bsl.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Bsl1Dispatch;
import com.gtl.enhancedcore.client.renderer.Bsl1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Bsl1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void bsl$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Bsl1Site.ID.equals(id)&&Bsl1Site.enabled())cir.setReturnValue(Bsl1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void bsl$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Bsl1Site.ID.equals(m.getDefinition().getId()) && Bsl1Site.enabled()){Bsl1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Bsl1ScenePass mf){mf.bsl1$install(null);}}
}