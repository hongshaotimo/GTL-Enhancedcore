package com.gtl.enhancedcore.mixin.dh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dh.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Dh2Dispatch;
import com.gtl.enhancedcore.client.renderer.Dh2Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Dh2PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void dh$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Dh2Site.ID.equals(id)&&Dh2Site.enabled())cir.setReturnValue(Dh2Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void dh$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Dh2Site.ID.equals(m.getDefinition().getId()) && Dh2Site.enabled()){Dh2Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Dh2ScenePass mf){mf.dh2$install(null);}}
}