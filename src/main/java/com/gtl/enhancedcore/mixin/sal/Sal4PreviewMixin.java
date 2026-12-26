package com.gtl.enhancedcore.mixin.sal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Sal4Dispatch;
import com.gtl.enhancedcore.client.renderer.Sal4Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Sal4PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void sal$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Sal4Site.ID.equals(id))cir.setReturnValue(!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures() || Sal4Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void sal$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Sal4Site.ID.equals(m.getDefinition().getId())){Sal4Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Sal4ScenePass mf){mf.sal4$install(null);}}
}