package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.renderer.OrbitalRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=OrbitalRenderer.class,remap=false)
public abstract class Wfc2InventoryMixin {
    @Shadow @Final @Mutable private static int[][][] SAMPLER_PROBES;
    @ModifyConstant(method="<clinit>",constant=@Constant(intValue=3),slice=@Slice(
        from=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;SAMPLER:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0),
        to=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;GREENHOUSE:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0)),require=1)
    private static int wfc2$meshes(int previous){return 20;}
    @ModifyConstant(method="<clinit>",constant=@Constant(intValue=2),slice=@Slice(
        from=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;SAMPLER:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0),
        to=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;GREENHOUSE:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0)),require=1)
    private static int wfc2$tracks(int previous){return 19;}
    @ModifyConstant(method="<clinit>",constant=@Constant(intValue=5484),slice=@Slice(
        from=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;SAMPLER:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0),
        to=@At(value="FIELD",target="Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;GREENHOUSE:Lcom/gtl/enhancedcore/common/structure/OrbitalMachineShell$Spec;",ordinal=0)),require=1)
    private static int wfc2$triangles(int previous){return 17160;}
    @Inject(method="<clinit>",at=@At("RETURN"),require=1)
    private static void wfc2$lights(CallbackInfo ci) {
        // The upper beam is below an opaque casing at (0,10,4). Sample air at
        // its two front edges and underside in the controller's local frame.
        SAMPLER_PROBES=new int[][][]{
                {{0,3,4}}, {{0,8,6}}, {{-4,4,3},{4,4,3}}, {{-3,8,1},{3,8,1},{0,9,4}}
        };
    }
}
