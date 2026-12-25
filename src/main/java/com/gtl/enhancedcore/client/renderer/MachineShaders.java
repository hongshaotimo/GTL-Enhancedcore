package com.gtl.enhancedcore.client.renderer;

import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.fml.ModList;

/** Never use the shadow camera's coordinates for a visible field. Oculus is optional. */
public final class MachineShaders {
    private static final boolean OCULUS = ModList.get().isLoaded("oculus");

    private MachineShaders() {}

    // No Oculus types in the interface. A client without Oculus never resolves the optional bridge.
    public interface Pipeline {
        RenderLevelStageEvent enhanced$beginMachines(RenderLevelStageEvent event);
        void enhanced$endMachines(boolean hasGeometry);
    }

    static Pipeline pipeline() {
        return net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable() instanceof Pipeline pipe ? pipe : null;
    }

    public static boolean shaderPack() { return OCULUS && IrisApi.getInstance().isShaderPackInUse(); }

    public static boolean shadow() { return OCULUS && IrisApi.getInstance().isRenderingShadowPass(); }
}
