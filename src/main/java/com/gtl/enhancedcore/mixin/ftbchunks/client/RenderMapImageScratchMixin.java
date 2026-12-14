package com.gtl.enhancedcore.mixin.ftbchunks.client;

import com.gtl.enhancedcore.client.performance.map.FtbMapRasterScratch;
import dev.ftb.mods.ftbchunks.client.map.RenderMapImageTask;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = RenderMapImageTask.class, remap = false)
public abstract class RenderMapImageScratchMixin {
    @Unique private final FtbMapRasterScratch enhancedcore$paint = new FtbMapRasterScratch();

    // On this task's ten call sites the result goes straight to rgb() or replaces the
    // current pixel. No tint argument, region data or palette stores our scratch colour.
    @Redirect(method = "runMapTask()V", at = @At(value = "INVOKE", target =
            "Ldev/ftb/mods/ftblibrary/icon/Color4I;withTint(Ldev/ftb/mods/ftblibrary/icon/Color4I;)Ldev/ftb/mods/ftblibrary/icon/Color4I;"),
            require = 10, allow = 10)
    private Color4I enhancedcore$reuseTint(Color4I color, Color4I tint) {
        return enhancedcore$paint.tint(color, tint);
    }

    @Redirect(method = "runMapTask()V", at = @At(value = "INVOKE", target =
            "Ldev/ftb/mods/ftbchunks/client/map/color/ColorUtils;addBrightness(Ldev/ftb/mods/ftblibrary/icon/Color4I;F)Ldev/ftb/mods/ftblibrary/icon/Color4I;"),
            require = 1, allow = 1)
    private Color4I enhancedcore$reuseBrightness(Color4I color, float brightness) {
        return enhancedcore$paint.brighten(color, brightness);
    }
}
