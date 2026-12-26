package com.gtl.enhancedcore.mixin.tta;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.tta.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Tta2Dispatch;
import com.gtl.enhancedcore.client.renderer.Tta2Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Tta2PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void tta$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Tta2Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Tta2Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void tta$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Tta2Site.ID.equals(m.getDefinition().getId())){Tta2Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Tta2ScenePass mf){mf.tta2$install(null);}}
}