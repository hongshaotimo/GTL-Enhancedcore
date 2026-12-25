package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Hs3Dispatch;
import com.gtl.enhancedcore.client.renderer.Hs3Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Hs3PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void hs$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Hs3Site.ID.equals(id)&&Hs3Site.enabled())cir.setReturnValue(Hs3Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void hs$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Hs3Site.ID.equals(m.getDefinition().getId()) && Hs3Site.enabled()){Hs3Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Hs3ScenePass mf){mf.hs3$install(null);}}
}