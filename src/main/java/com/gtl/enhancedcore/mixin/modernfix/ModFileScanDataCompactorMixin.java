package com.gtl.enhancedcore.mixin.modernfix;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.ArrayList;
import java.util.Map;
import net.minecraftforge.fml.loading.moddiscovery.ModAnnotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "org.embeddedt.modernfix.forge.load.ModFileScanDataCompactor", remap = false)
public abstract class ModFileScanDataCompactorMixin {
    @WrapWithCondition(
            method = "lambda$compact$1(Ljava/util/Map$Entry;)Ljava/lang/Object;",
            at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;trimToSize()V", remap = false),
            remap = false, require = 0, allow = 1)
    private static boolean gtl$canTrimAnnotationList(ArrayList<?> list, Map.Entry<?, ?> entry) {
        // Forge reads explicit @EventBusSubscriber sides in parallel with ModernFix 5.27.92.
        // Even a no-op trim invalidates that stream. Annotation arrays have one component type.
        return !"value".equals(entry.getKey()) || list.isEmpty()
                || !(list.get(0) instanceof ModAnnotation.EnumHolder side)
                || !"Lnet/minecraftforge/api/distmarker/Dist;".equals(side.getDesc());
    }
}
