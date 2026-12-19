package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.AstrographClock;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ArcanicAstrograph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArcanicAstrograph.class, remap = false)
public abstract class AstrographClockMixin implements AstrographClock.Access {
    @Unique private AstrographClock enhanced$clock;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void enhanced$attachClock(IMachineBlockEntity holder, Object[] args, CallbackInfo ci) {
        enhanced$clock = new AstrographClock((MetaMachine) (Object) this);
        // attachTraits registers lifecycle only; LDLib syncs storages rooted at the block entity.
        var root = holder.getRootStorage();
        if (root != null) root.attach(enhanced$clock.getSyncStorage());
    }

    @Inject(method = "afterWorking", at = @At("HEAD"), require = 1)
    private void enhanced$latchEnd(CallbackInfo ci) {
        enhanced$clock.finish();
    }

    @Override public AstrographClock enhanced$astrographClock() { return enhanced$clock; }
}
