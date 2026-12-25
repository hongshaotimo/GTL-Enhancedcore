package com.gtl.enhancedcore.mixin.hlc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hlc.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Hlc1Dispatch;
import com.gtl.enhancedcore.client.renderer.Hlc1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Hlc1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void hlc$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Hlc1Site.ID.equals(id))cir.setReturnValue(Hlc1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void hlc$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Hlc1Site.ID.equals(m.getDefinition().getId())){Hlc1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Hlc1ScenePass mf){mf.hlc1$install(null);}}
}