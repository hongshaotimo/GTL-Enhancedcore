package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mabs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mabs02Dispatch;
import com.gtl.enhancedcore.client.renderer.Mabs02Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,remap=false)
public abstract class Mabs02PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mabs$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mabs02Site.ID.equals(id)&&Mabs02Site.enabled())cir.setReturnValue(Mabs02Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("RETURN")) private static void mabs$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mabs02Site.ID.equals(m.getDefinition().getId()) && Mabs02Site.enabled()){Mabs02Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mabs02ScenePass mf){mf.mabs02$install(null);}}
}