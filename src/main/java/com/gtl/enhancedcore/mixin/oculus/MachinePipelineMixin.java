package com.gtl.enhancedcore.mixin.oculus;

import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.client.renderer.OculusMachineLayer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Per dimension and per pack. Do not keep a framebuffer when Iris replaces its pipeline. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class MachinePipelineMixin implements MachineShaders.Pipeline {
    @Shadow @Final private RenderTargets renderTargets;
    @Unique private OculusMachineLayer enhanced$machines;

    @Override
    public RenderLevelStageEvent enhanced$beginMachines(RenderLevelStageEvent event) {
        if (enhanced$machines == null) {
            enhanced$machines = new OculusMachineLayer((IrisRenderingPipeline) (Object) this, renderTargets);
        }
        return enhanced$machines.begin(event);
    }

    @Override
    public void enhanced$endMachines(boolean hasGeometry) {
        enhanced$machines.submitMaterials(hasGeometry);
    }

    // The pack has now lit opaque terrain. Glass, water, fog, TAA and the final grade are still ahead.
    @Inject(method = "beginTranslucents()V", at = @At("RETURN"))
    private void enhanced$lightMachines(CallbackInfo ci) {
        if (enhanced$machines != null) enhanced$machines.submitLight();
    }

    @Inject(method = "destroy()V", at = @At("HEAD"))
    private void enhanced$releaseMachines(CallbackInfo ci) {
        if (enhanced$machines != null) {
            enhanced$machines.close();
            enhanced$machines = null;
        }
    }
}
