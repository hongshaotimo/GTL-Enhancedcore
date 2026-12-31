package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MetaMachine.class, remap = false)
public abstract class GridMachineMixin {
    @Inject(method = "saveCustomPersistedData", at = @At("TAIL"))
    private void enhanced$writeGrid(CompoundTag data, boolean drop, CallbackInfo ci) {
        if (this instanceof GridProfile.Host host) host.enhanced$grid().write(data, drop);
    }
    @Inject(method = "loadCustomPersistedData", at = @At("TAIL"))
    private void enhanced$readGrid(CompoundTag data, CallbackInfo ci) {
        if (this instanceof GridProfile.Host host) host.enhanced$grid().read(data);
    }
    @Inject(method = "onLoad", at = @At("TAIL"))
    private void enhanced$gridLoaded(CallbackInfo ci) {
        GridFlow.loaded((MetaMachine)(Object)this);
    }
    @Inject(method = "onUnload", at = @At("HEAD"))
    private void enhanced$gridUnloaded(CallbackInfo ci) {
        GridFlow.unloaded((MetaMachine)(Object)this);
    }
    @WrapMethod(method = "serverTick")
    private void enhanced$consumerScope(Operation<Void> call) {
        if (!(this instanceof GridProfile.Host)) {
            call.call();
            return;
        }
        try (var scope = GridFlow.enter((MetaMachine)(Object)this)) { call.call(); }
    }
}
