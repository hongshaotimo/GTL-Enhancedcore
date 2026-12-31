package com.gtl.enhancedcore.mixin.grid;

import com.gtl.enhancedcore.common.grid.GridGuard;
import java.util.UUID;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.HarmonyMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = HarmonyMachine.class, remap = false)
public abstract class HarmonyOwnerMixin implements GridGuard.DirectOwner {
    @Shadow private UUID userid;
    @Override public UUID enhanced$debitedOwner() { return userid; }
}
