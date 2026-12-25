package com.gtl.enhancedcore.mixin.cal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Cal1Dispatch;
import com.gtl.enhancedcore.client.renderer.Cal1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Cal1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void cal$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Cal1Site.ID.equals(id)&&Cal1Site.enabled())cir.setReturnValue(Cal1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void cal$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Cal1Site.ID.equals(m.getDefinition().getId()) && Cal1Site.enabled()){Cal1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Cal1ScenePass mf){mf.cal1$install(null);}}
}