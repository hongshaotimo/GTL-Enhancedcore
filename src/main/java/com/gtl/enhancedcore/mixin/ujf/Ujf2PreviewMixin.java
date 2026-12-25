package com.gtl.enhancedcore.mixin.ujf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ujf.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.renderer.Ujf2Dispatch;
import com.gtl.enhancedcore.client.renderer.Ujf2Renderer;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import net.minecraft.resources.ResourceLocation;
@Mixin(value=com.gtl.enhancedcore.client.preview.FormedMachinePreview.class,priority=1300,remap=false)
public abstract class Ujf2PreviewMixin {
    @Inject(method="prepare",at=@At("HEAD"),cancellable=true) private static void ujf$prepare(ResourceLocation id,CallbackInfoReturnable<Boolean> cir){
        if(Ujf2Site.ID.equals(id)&&Ujf2Site.enabled())cir.setReturnValue(Ujf2Renderer.previewAsset().preparePreview());}
    @Inject(method="configure",at=@At("HEAD")) private static void ujf$clear(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){if(s!=null&&s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Ujf2ScenePass p)p.ujf2$install(null);}
    @Inject(method="configure",at=@At("RETURN")) private static void ujf$scene(SceneWidget s,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        if(m!=null && Ujf2Site.ID.equals(m.getDefinition().getId()) && Ujf2Site.enabled()){Ujf2Dispatch.configure(s,m,layer);}
        else if(s!=null && s.getRenderer() instanceof com.gtl.enhancedcore.client.renderer.Ujf2ScenePass mf){mf.ujf2$install(null);}}
}