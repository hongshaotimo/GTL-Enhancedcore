package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.MeridianClock;
import com.gtladd.gtladditions.common.machine.multiblock.controller.SpaceInfinityIntegratedOreProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SpaceInfinityIntegratedOreProcessor.class, remap = false)
public abstract class MeridianClockMixin implements MeridianClock.Access {
    @Unique private MeridianClock enhanced$clock;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void enhanced$attachClock(IMachineBlockEntity holder, Object[] args, CallbackInfo ci) {
        enhanced$clock = new MeridianClock((MetaMachine) (Object) this);
        // attachTraits registers lifecycle only; LDLib syncs storages rooted at the block entity.
        var root = holder.getRootStorage();
        if (root != null) root.attach(enhanced$clock.getSyncStorage());
    }

    @Override public MeridianClock enhanced$meridianClock() { return enhanced$clock; }
}
