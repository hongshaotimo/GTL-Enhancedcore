package com.gtl.enhancedcore.mixin.aec;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aec.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Aec1Dispatch;
import com.gtl.enhancedcore.client.renderer.Aec1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Aec1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void aec$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Aec1Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Aec1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void aec$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Aec1Site.ID.equals(m.getDefinition().getId())){Aec1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Aec1ScenePass mf){mf.aec1$install(null);}}
}