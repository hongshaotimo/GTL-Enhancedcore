package com.gtl.enhancedcore.mixin.oculus;

import com.gtl.enhancedcore.client.sky.CivilSky;
import com.gtl.enhancedcore.client.sky.SkyComposite;
import net.irisshaders.iris.gl.program.ProgramBuilder;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercept the linked fragment's input, after the pack preprocessor and before compilation.
 * ProgramBuilder allocates the sampler itself, including pack-specific reserved units.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.gl.program.ProgramBuilder", remap = false)
abstract class CivilProgramMixin {
    @ModifyVariable(method = "begin", at = @At("HEAD"), argsOnly = true, index = 3, require = 0)
    private static String gtl$composeCelestialObjects(String fragment, String name) {
        return SkyComposite.adapt(name, fragment);
    }
    // Let Oculus allocate its mandatory default sampler on unit zero first.
    @Inject(method = "build", at = @At("HEAD"), require = 0)
    private void gtl$bindCelestialObjects(CallbackInfoReturnable<Program> result) {
        var builder = (ProgramBuilder) (Object) this;
        if (builder.hasSampler(SkyComposite.SAMPLER)) {
            builder.addDynamicSampler(CivilSky::sample, SkyComposite.SAMPLER);
            builder.uniform4f(UniformUpdateFrequency.PER_FRAME, SkyComposite.FLUX, CivilSky::packFlux);
            builder.uniform4f(UniformUpdateFrequency.PER_FRAME, SkyComposite.AXIS, CivilSky::packAxis);
        }
    }
}
