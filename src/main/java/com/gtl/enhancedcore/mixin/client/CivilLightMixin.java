package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.sky.CivilSky;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Colour the existing sky contribution before Forge dimension adjustments, night vision
 * and gamma. The Forge call is optional so an alternative light mapper can take precedence. */
@Mixin(LightTexture.class)
abstract class CivilLightMixin {
    @ModifyArg(method = {"updateLightTexture(F)V", "m_109881_(F)V"}, remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;adjustLightmapColors(Lnet/minecraft/client/multiplayer/ClientLevel;FFFFIILorg/joml/Vector3f;)V"),
            index = 7)
    private Vector3f gtl$skyColour(ClientLevel level, float partial, float darken, float flicker,
            float outdoor, int block, int sky, Vector3f rgb) {
        CivilSky.lightColour(level, block, sky, rgb);
        return rgb;
    }
}
