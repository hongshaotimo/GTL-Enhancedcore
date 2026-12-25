package com.gtl.enhancedcore.mixin.coal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.coal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Coal1Dispatch;
import com.gtl.enhancedcore.client.renderer.Coal1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,priority=1300,remap=false)
public abstract class Coal1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void coal$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Coal1Site.ID.equals(id)&&Coal1Site.enabled())cir.setReturnValue(Coal1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("HEAD")) private static void coal$clear(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){if(s!=null&&s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Coal1ScenePass p)p.coal1$install(null);}
    @Inject(method="configure",at=@At("RETURN")) private static void coal$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Coal1Site.ID.equals(m.getDefinition().getId()) && Coal1Site.enabled()){Coal1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Coal1ScenePass mf){mf.coal1$install(null);}}
}