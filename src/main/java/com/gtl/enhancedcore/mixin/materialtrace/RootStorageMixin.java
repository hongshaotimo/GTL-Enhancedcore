package com.gtl.enhancedcore.mixin.materialtrace;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.NetworkStorage;
import com.gtl.enhancedcore.common.materialtrace.MaterialEvents;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The exact storage returned by StorageService.getInventory, never its mounts or rate listeners. */
@Mixin(value = NetworkStorage.class, remap = false, priority = 700)
abstract class RootStorageMixin {
    @ModifyReturnValue(method = "extract", at = @At("RETURN"), require = 1)
    private long material$out(long n, AEKey key, long requested, Actionable mode, IActionSource source) {
        MaterialEvents.transferred((MEStorage)(Object)this, key, mode, source, n, false);
        return n;
    }
    @ModifyReturnValue(method = "insert", at = @At("RETURN"), require = 1)
    private long material$in(long n, AEKey key, long requested, Actionable mode, IActionSource source) {
        MaterialEvents.transferred((MEStorage)(Object)this, key, mode, source, n, true);
        return n;
    }
}
