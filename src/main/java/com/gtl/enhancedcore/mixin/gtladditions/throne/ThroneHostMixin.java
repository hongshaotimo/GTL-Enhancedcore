package com.gtl.enhancedcore.mixin.gtladditions.throne;

import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtl.enhancedcore.common.structure.ThroneState;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import com.gtladd.gtladditions.common.machine.trait.StarRitualTrait;
import com.gtladd.gtladditions.common.machine.trait.StructureModifyTrait;
import com.gtladd.gtladditions.client.RenderMode;
import java.util.List;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ForgeOfTheAntichrist.class, remap = false)
public abstract class ThroneHostMixin implements ThroneHooks.Access {
    @Unique private ThroneState enhancedcore$fa1;
    @Override public ThroneState enhancedcore$throne() {
        if (enhancedcore$fa1 == null) enhancedcore$fa1 = new ThroneState();
        return enhancedcore$fa1;
    }
    @Inject(method = "getModuleScanPositions", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$fa1Seats(CallbackInfoReturnable<BlockPos[]> cir) {
        if (ThroneHooks.enabled()) cir.setReturnValue(ThroneHooks.candidates((ForgeOfTheAntichrist)(Object)this, false));
    }
    @Inject(method = "getModulesForRendering", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$fa1Preview(CallbackInfoReturnable<List<ModuleRenderInfo>> cir) {
        if (ThroneHooks.enabled()) cir.setReturnValue(ThroneHooks.example());
    }
    @Inject(method = "onWorking", at = @At("RETURN"), require = 1)
    private void enhancedcore$fa1Pulse(CallbackInfoReturnable<Boolean> cir) {
        if (ThroneHooks.enabled() && cir.getReturnValueZ())
            enhancedcore$throne().pulse((ForgeOfTheAntichrist)(Object)this);
    }
    @Redirect(method = "onStructureFormed", at = @At(value = "INVOKE",
            target = "Lcom/gtladd/gtladditions/common/machine/trait/StructureModifyTrait;form()V"), require = 1)
    private void enhancedcore$fa1KeepRings(StructureModifyTrait trait) {
        if (!ThroneHooks.enabled()) trait.form();
    }
    @Redirect(method = "updateRunningSecs", at = @At(value = "INVOKE",
            target = "Lcom/gtladd/gtladditions/common/machine/trait/StarRitualTrait;handleStarRitualLogic()V"), require = 1)
    private void enhancedcore$fa1Collector(StarRitualTrait trait) {
        // Never start the legacy collector in the replacement. An already paid old rite must finish first.
        if (!ThroneHooks.enabled() || trait.getRenderMode() != RenderMode.NORMAL) trait.handleStarRitualLogic();
    }
}
