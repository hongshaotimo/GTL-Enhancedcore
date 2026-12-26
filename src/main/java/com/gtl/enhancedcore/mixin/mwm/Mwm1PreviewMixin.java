package com.gtl.enhancedcore.mixin.mwm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mwm.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mwm1Dispatch;
import com.gtl.enhancedcore.client.renderer.Mwm1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mwm1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mwm$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mwm1Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Mwm1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void mwm$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mwm1Site.ID.equals(m.getDefinition().getId())){Mwm1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mwm1ScenePass mf){mf.mwm1$install(null);}}
}