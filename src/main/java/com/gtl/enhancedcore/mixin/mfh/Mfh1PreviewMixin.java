package com.gtl.enhancedcore.mixin.mfh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mfh.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mfh1Dispatch;
import com.gtl.enhancedcore.client.renderer.Mfh1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mfh1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mfh$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mfh1Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Mfh1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void mfh$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mfh1Site.ID.equals(m.getDefinition().getId())){Mfh1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mfh1ScenePass mf){mf.mfh1$install(null);}}
}