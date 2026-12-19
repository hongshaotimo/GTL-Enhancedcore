package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchBackoff;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchScheduler;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies after GTLCore's concrete asyncCheckPattern merge. */
@Mixin(value = MultiblockControllerMachine.class, remap = false, priority = 900)
public abstract class StructureSearchControllerMixin implements StructureSearchAccess {
    @Unique private final StructureSearchBackoff enhancedcore$backoff = new StructureSearchBackoff();

    @Override public StructureSearchBackoff enhancedcore$searchBackoff() { return enhancedcore$backoff; }

    @Inject(method = "asyncCheckPattern", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$backoffSearch(long period, CallbackInfo ci) {
        StructureSearchScheduler.search((IMultiController) this, period);
        ci.cancel();
    }

    @Inject(method = "onLoad", at = @At("HEAD"), require = 1)
    private void enhancedcore$loadSearch(CallbackInfo ci) { enhancedcore$backoff.load(); }

    @Inject(method = "onUnload", at = @At("HEAD"), require = 1)
    private void enhancedcore$unloadSearch(CallbackInfo ci) { enhancedcore$backoff.unload(); }

    @Inject(method = "onPartUnload", at = @At("HEAD"), require = 1)
    private void enhancedcore$wakePart(CallbackInfo ci) { enhancedcore$backoff.wake(); }

    @Unique private boolean enhancedcore$previouslyFormed;
    @Unique private boolean enhancedcore$syncPending;

    @Inject(method = {"onStructureFormed", "onStructureInvalid"}, at = @At("HEAD"), require = 2)
    private void enhancedcore$beforeTransition(CallbackInfo ci) {
        enhancedcore$previouslyFormed = ((IMultiController) this).isFormed();
    }

    // Let the most-derived machine finish updating its visual fields first. Use LDLib's normal
    // dirty-field packet once per transition burst, not a full sync or a faster idle poll.
    @Inject(method = {"onStructureFormed", "onStructureInvalid"}, at = @At("RETURN"), require = 2)
    private void enhancedcore$syncTransition(CallbackInfo ci) {
        var machine = (MultiblockControllerMachine) (Object) this;
        if (enhancedcore$syncPending || machine.isFormed() == enhancedcore$previouslyFormed
                || !(machine.getLevel() instanceof ServerLevel level)) return;
        var server = level.getServer();
        if (!server.isSameThread()) return;
        enhancedcore$syncPending = true;
        server.tell(new net.minecraft.server.TickTask(server.getTickCount(), () -> {
            enhancedcore$syncPending = false;
            var holder = machine.getHolder();
            if (machine.getLevel() == level && !machine.isInValid() && level.isLoaded(machine.getPos())
                    && level.getBlockEntity(machine.getPos()) == holder.getSelf() && holder.getMetaMachine() == machine) {
                holder.defaultServerTick();
            }
        }));
    }

    @Inject(method = "onStructureFormed", at = @At("RETURN"), require = 1)
    private void enhancedcore$formationCompleted(CallbackInfo ci) { enhancedcore$backoff.formationCompleted(); }

    @Inject(method = "onRotated", at = @At("HEAD"), require = 1)
    private void enhancedcore$wakeRotation(Direction oldFacing, Direction facing, CallbackInfo ci) {
        if (oldFacing != facing) enhancedcore$backoff.wake();
    }
}
