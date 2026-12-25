package com.gtl.enhancedcore.mixin.mcn;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mcn.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mcn1Dispatch;
import com.gtl.enhancedcore.client.renderer.Mcn1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mcn1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mcn$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mcn1Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Mcn1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void mcn$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mcn1Site.ID.equals(m.getDefinition().getId())){Mcn1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mcn1ScenePass mf){mf.mcn1$install(null);}}
}