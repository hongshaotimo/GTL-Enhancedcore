package com.gtl.enhancedcore.mixin.mdi;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mdi.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mdi2Dispatch;
import com.gtl.enhancedcore.client.renderer.Mdi2Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mdi2PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mdi$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mdi2Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Mdi2Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void mdi$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mdi2Site.ID.equals(m.getDefinition().getId())){Mdi2Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mdi2ScenePass mf){mf.mdi2$install(null);}}
}