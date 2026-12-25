package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.machine.NeutronY1Presentation;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import org.gtlcore.gtlcore.common.machine.multiblock.noenergy.NeutronActivatorMachine;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = NeutronActivatorMachine.class, remap = false)
public abstract class NeutronY1EnergyMixin implements NeutronY1Presentation.Access {
    @Unique private NeutronY1Presentation enhanced$view;

    @Unique private NeutronActivatorMachine enhanced$self() { return (NeutronActivatorMachine) (Object) this; }
    @Unique private boolean enhanced$server() {
        return enhanced$view != null && enhanced$self().getLevel() != null && !enhanced$self().isRemote();
    }
    @Unique private long enhanced$tick() { return enhanced$self().getLevel().getGameTime(); }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void enhanced$attachVisual(CallbackInfo ci) {
        if (!NeutronActivatorY1.ID.equals(enhanced$self().getDefinition().getId())) return;
        enhanced$view = new NeutronY1Presentation(enhanced$self());
        // MachineTrait registers lifecycle callbacks, but LDLib sends only rooted fields.
        var root = enhanced$self().getHolder().getRootStorage();
        if (root != null) root.attach(enhanced$view.getSyncStorage());
    }
    @Inject(method = "onStructureFormed", at = @At("RETURN"))
    private void enhanced$readMatchedHeight(CallbackInfo ci) {
        if (enhanced$server()) enhanced$view.formed(enhanced$self());
    }
    @Inject(method = "onStructureInvalid", at = @At("RETURN"))
    private void enhanced$invalidateHeight(CallbackInfo ci) {
        if (enhanced$server()) enhanced$view.reset();
    }
    @Inject(method = "onWorking", at = @At("HEAD"))
    private void enhanced$beginObservation(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
        if (enhanced$server()) enhanced$view.beginTick();
    }
    @Inject(method = "onWorking", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lorg/gtlcore/gtlcore/common/machine/multiblock/noenergy/NeutronActivatorMachine;eV:I",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$budgetPaid(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
        if (enhanced$server()) enhanced$view.paid(enhanced$tick());
    }
    @Inject(method = "onWorking", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;setProgress(I)V",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$insufficient(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
        if (enhanced$server()) enhanced$view.cancel(enhanced$tick(), false);
    }
    @Inject(method = "neutronEnergyUpdate", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0,
            target = "Lorg/gtlcore/gtlcore/common/machine/multiblock/noenergy/NeutronActivatorMachine;eV:I",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$deposited(CallbackInfo ci) {
        if (enhanced$server()) enhanced$view.charged(enhanced$tick());
    }
    @Inject(method = "neutronEnergyUpdate", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
            target = "Lorg/gtlcore/gtlcore/common/machine/multiblock/noenergy/NeutronActivatorMachine;eV:I",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$clearAfterNativeDischarge(CallbackInfo ci) {
        if (enhanced$server()) enhanced$view.cancel(enhanced$tick(), true);
    }

    @Override public NeutronY1Presentation enhanced$ordinaryNeutronPresentation() { return enhanced$view; }
}
