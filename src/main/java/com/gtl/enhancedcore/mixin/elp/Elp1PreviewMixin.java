package com.gtl.enhancedcore.mixin.elp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.elp.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Elp1Dispatch;
import com.gtl.enhancedcore.client.renderer.Elp1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Elp1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void elp$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Elp1Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Elp1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void elp$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Elp1Site.ID.equals(m.getDefinition().getId())){Elp1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Elp1ScenePass mf){mf.elp1$install(null);}}
}