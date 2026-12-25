package com.gtl.enhancedcore.mixin.asl;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.Asl1PreviewRoute;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=FormedMachinePreview.class,priority=1300,remap=false)
public abstract class Asl1PreviewConfigureMixin {
    @Inject(method="configure",at=@At("HEAD"),require=1)
    private static void asl$detach(SceneWidget scene,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){Asl1PreviewRoute.detach(scene);}
    @Inject(method="configure",at=@At("RETURN"),require=1)
    private static void asl$route(SceneWidget scene,MultiblockControllerMachine m,int layer,int tier,CallbackInfo ci){
        Asl1PreviewRoute.configure(scene,m,layer);
    }
}
