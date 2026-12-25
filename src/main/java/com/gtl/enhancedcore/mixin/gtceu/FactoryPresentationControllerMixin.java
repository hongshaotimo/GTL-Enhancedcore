package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorkableMultiblockMachine.class, remap = false)
public abstract class FactoryPresentationControllerMixin implements FactoryPresentation.Access, Spq4Presentation.Access, EicV1Presentation.Access {
    @Unique private FactoryPresentation enhanced$factoryPresentation;
    @Unique private Spq4Presentation enhanced$spq4Presentation;
    @Unique private EicV1Presentation enhanced$eicV1Presentation;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void enhanced$addFactoryPresentation(CallbackInfo ci) {
        var machine = (WorkableMultiblockMachine) (Object) this;
        if (FactoryPresentation.targets(machine.getDefinition().getId()))
            enhanced$factoryPresentation = new FactoryPresentation(machine);
        if (Spq4Presentation.target(machine.getDefinition().getId()) && Spq4Presentation.enabled())
            enhanced$spq4Presentation = new Spq4Presentation(machine);
        if (EicV1Structure.target(machine.getDefinition().getId()) && EicV1Structure.enabled())
            enhanced$eicV1Presentation = new EicV1Presentation(machine);
        // Wire only the visual trait selected for this definition. No inventory or saved data.
        if (enhanced$factoryPresentation == null && enhanced$spq4Presentation == null && enhanced$eicV1Presentation == null) return;
        var root = machine.getHolder().getRootStorage();
        if (root == null) return;
        if (enhanced$factoryPresentation != null) root.attach(enhanced$factoryPresentation.getSyncStorage());
        if (enhanced$spq4Presentation != null) root.attach(enhanced$spq4Presentation.getSyncStorage());
        if (enhanced$eicV1Presentation != null) root.attach(enhanced$eicV1Presentation.getSyncStorage());
    }

    @Inject(method = "onStructureFormed", at = @At("RETURN"))
    private void enhanced$captureAssemblyLength(CallbackInfo ci) {
        var machine = (WorkableMultiblockMachine) (Object) this;
        if (enhanced$factoryPresentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$factoryPresentation.formed(machine);
        if (enhanced$spq4Presentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$spq4Presentation.formed();
        if (enhanced$eicV1Presentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$eicV1Presentation.formed();
    }

    @Inject(method = "onStructureInvalid", at = @At("RETURN"))
    private void enhanced$clearFactoryPresentation(CallbackInfo ci) {
        var machine = (WorkableMultiblockMachine) (Object) this;
        if (enhanced$factoryPresentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$factoryPresentation.invalid();
        if (enhanced$spq4Presentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$spq4Presentation.clear();
        if (enhanced$eicV1Presentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$eicV1Presentation.clear();
    }

    @Inject(method = "onUnload", at = @At("HEAD"))
    private void enhanced$unloadEicPresentation(CallbackInfo ci) {
        var machine = (WorkableMultiblockMachine) (Object) this;
        if (enhanced$eicV1Presentation != null && machine.getLevel() != null && !machine.isRemote())
            enhanced$eicV1Presentation.clear();
    }

    @Override public EicV1Presentation enhanced$eicV1Presentation() { return enhanced$eicV1Presentation; }
    @Override public FactoryPresentation enhanced$factoryPresentation() { return enhanced$factoryPresentation; }
    @Override public Spq4Presentation enhanced$spq4Presentation() { return enhanced$spq4Presentation; }
}
