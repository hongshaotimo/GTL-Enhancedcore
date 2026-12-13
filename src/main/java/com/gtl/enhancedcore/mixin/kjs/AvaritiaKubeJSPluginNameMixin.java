package com.gtl.enhancedcore.mixin.kjs;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.util.KubeJSPlugins", remap = false)
public abstract class AvaritiaKubeJSPluginNameMixin {
    @WrapOperation(
            method = "lambda$loadFromFile$2(ZLjava/lang/String;Ljava/lang/String;)Ljava/util/stream/Stream;",
            at = @At(value = "INVOKE", target = "Ljava/lang/Class;forName(Ljava/lang/String;)Ljava/lang/Class;"),
            require = 0)
    private static Class<?> enhancedcore$correctAvaritiaPluginName(String name, Operation<Class<?>> original,
            boolean client, String source, String line) {
        // Re-Avaritia 1.3.8.3 ships the plugin in compat, but declares it in compact.
        if ("avaritia".equals(source)
                && "committee.nova.mods.avaritia.init.compact.kubejs.KubeJSAvaritiaPlugin".equals(name)) {
            String corrected = "committee.nova.mods.avaritia.init.compat.kubejs.KubeJSAvaritiaPlugin";
            var loader = AvaritiaKubeJSPluginNameMixin.class.getClassLoader();
            if (loader.getResource(name.replace('.', '/') + ".class") == null
                    && loader.getResource(corrected.replace('.', '/') + ".class") != null) {
                name = corrected;
            }
        }
        return original.call(name);
    }
}
