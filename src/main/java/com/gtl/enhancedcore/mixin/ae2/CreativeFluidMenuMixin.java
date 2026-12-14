package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.storage.MEStorage;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.common.MEStorageMenu;
import com.gtl.enhancedcore.common.machine.storage.CreativeFluidAvailability;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MEStorageMenu.class, remap = false)
public abstract class CreativeFluidMenuMixin implements CreativeFluidAvailability {
    @Shadow @Final protected MEStorage storage;
    @Unique @GuiSync(23132) private boolean enhancedcore$creativeFluids;

    @Inject(method = {"broadcastChanges()V", "m_38946_()V"}, at = @At("HEAD"))
    private void enhancedcore$syncCreativeFluids(CallbackInfo ci) {
        if (!((MEStorageMenu) (Object) this).isClientSide()) enhancedcore$creativeFluids = storage instanceof CreativeFluidAvailability supply
                && supply.enhancedcore$hasCreativeFluids();
    }

    @Override
    public boolean enhancedcore$hasCreativeFluids() {
        return enhancedcore$creativeFluids;
    }
}
