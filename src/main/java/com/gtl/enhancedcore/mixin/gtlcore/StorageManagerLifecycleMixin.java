package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.integration.StorageManagerIntegration;
import net.minecraft.server.MinecraftServer;
import org.gtlcore.gtlcore.GTLCore;
import org.gtlcore.gtlcore.utils.StorageManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GTLCore.class, remap = false)
public abstract class StorageManagerLifecycleMixin {
    @Redirect(method = "worldTick", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/utils/StorageManager;getInstance(Lnet/minecraft/server/MinecraftServer;)Lorg/gtlcore/gtlcore/utils/StorageManager;"),
            require = 1, allow = 1)
    private static StorageManager enhancedcore$bindDiskManager(MinecraftServer server) {
        return StorageManagerIntegration.forServerTick(server);
    }
}
