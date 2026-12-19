package com.gtl.enhancedcore.mixin.gtladditions.throne;

import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtl.enhancedcore.common.structure.ThroneState;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtladd.gtladditions.api.machine.wireless.GTLAddWirelessWorkableElectricMultipleRecipesMachine;
import com.gtladd.gtladditions.common.machine.multiblock.controller.module.ForgeOfTheAntichristModuleBase;
import net.minecraft.server.level.ServerLevel;

@Mixin(value = ForgeOfTheAntichristModuleBase.class, remap = false)
public abstract class ThroneModuleMixin extends GTLAddWirelessWorkableElectricMultipleRecipesMachine implements ThroneHooks.Access {
    protected ThroneModuleMixin(IMachineBlockEntity h, Object... args) { super(h, args); }
    @Unique private ThroneState enhancedcore$fa1;
    @Override public ThroneState enhancedcore$throne() {
        if (enhancedcore$fa1 == null) enhancedcore$fa1 = new ThroneState();
        return enhancedcore$fa1;
    }
    @Override public boolean onWorking() {
        boolean paid = super.onWorking();
        if (paid && ThroneHooks.enabled()) enhancedcore$throne().pulse(this);
        return paid;
    }
    @Inject(method = "getHostScanPositions", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$fa1Hosts(CallbackInfoReturnable<BlockPos[]> cir) {
        if (ThroneHooks.enabled()) cir.setReturnValue(ThroneHooks.candidates(this, true));
    }
    @Inject(method = "getHostPosition", at = @At("RETURN"), cancellable = true, require = 1)
    private void enhancedcore$fa1Cache(CallbackInfoReturnable<BlockPos> cir) {
        if (cir.getReturnValue() != null && ThroneHooks.enabled() && getLevel() instanceof ServerLevel
                && !ThroneHooks.validHost((ForgeOfTheAntichristModuleBase)(Object)this, cir.getReturnValue()))
            cir.setReturnValue(null);
    }
}
