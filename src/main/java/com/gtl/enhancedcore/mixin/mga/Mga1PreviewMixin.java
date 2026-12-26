package com.gtl.enhancedcore.mixin.mga;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mga.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Mga1Dispatch;
import com.gtl.enhancedcore.client.renderer.Mga1Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,priority=1300,remap=false)
public abstract class Mga1PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void mga$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Mga1Site.ID.equals(id)&&Mga1Site.enabled())cir.setReturnValue(Mga1Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("HEAD")) private static void mga$clear(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){if(s!=null&&s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mga1ScenePass p)p.mga1$install(null);}
    @Inject(method="configure",at=@At("RETURN")) private static void mga$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Mga1Site.ID.equals(m.getDefinition().getId()) && Mga1Site.enabled()){Mga1Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Mga1ScenePass mf){mf.mga1$install(null);}}
}