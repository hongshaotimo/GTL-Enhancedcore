package com.gtl.enhancedcore.mixin.sbs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sbs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Sbs1Dispatch;
import com.gtl.enhancedcore.client.renderer.Sbs1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Sbs1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void sbs$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Sbs1Site.ID.equals(id)&&Sbs1Site.enabled())cir.setReturnValue(Sbs1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void sbs$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Sbs1Site.ID.equals(m.getDefinition().getId()) && Sbs1Site.enabled()){Sbs1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Sbs1ScenePass mf){mf.sbs1$install(null);}}
}