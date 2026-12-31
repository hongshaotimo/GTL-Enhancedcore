package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.utils.TaskHandler;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchBackoff;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchScheduler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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
    private void enhancedcore$loadSearch(CallbackInfo ci) {
        enhancedcore$backoff.load();
        enhancedcore$syncPending = false;
        if (((MultiblockControllerMachine) (Object) this).getLevel() instanceof ServerLevel level) {
            enhancedcore$loadedAt = level.getServer().getTickCount();
        }
    }

    @Inject(method = "onUnload", at = @At("HEAD"), require = 1)
    private void enhancedcore$unloadSearch(CallbackInfo ci) { enhancedcore$backoff.unload(); }

    @Inject(method = "onPartUnload", at = @At("HEAD"), require = 1)
    private void enhancedcore$wakePart(CallbackInfo ci) { enhancedcore$backoff.wake(); }

    @Unique private int enhancedcore$loadedAt = Integer.MIN_VALUE;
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
        int loadedAt = enhancedcore$loadedAt;
        int age = server.getTickCount() - loadedAt;
        boolean initial = age >= 0 && age <= 1 && machine.isFormed();
        enhancedcore$syncPending = true;
        Runnable send = () -> {
            if (enhancedcore$loadedAt != loadedAt) return;
            enhancedcore$syncPending = false;
            var holder = machine.getHolder();
            if (machine.getLevel() == level && !machine.isInValid() && level.isLoaded(machine.getPos())
                    && level.getBlockEntity(machine.getPos()) == holder.getSelf() && holder.getMetaMachine() == machine) {
                // LDLib's async poll and chunk tags can both consume dirty bits before
                // placement reaches the client. Reassert only this controller's formation
                // state, including the part list needed for onPartsUpdated.
                if (initial) {
                    for (var field : holder.getRootStorage().getSyncFields()) {
                        switch (field.getKey().getName()) {
                            case "isFormed", "partPositions", "isFlipped" -> {
                                if (!field.isSyncDirty()) field.markAsDirty();
                            }
                        }
                    }
                }
                holder.defaultServerTick();
            }
        };
        // TaskHandler runs on level tick END. A delay of one leaves a complete chunk
        // broadcast before the first dirty packet. Existing machines do not wait.
        if (initial) TaskHandler.enqueueServerTask(level, send, 1);
        else server.tell(new net.minecraft.server.TickTask(server.getTickCount(), send));
    }

    @Inject(method = "onStructureFormed", at = @At("RETURN"), require = 1)
    private void enhancedcore$formationCompleted(CallbackInfo ci) {
        enhancedcore$backoff.formationCompleted();
        com.gtl.enhancedcore.common.chunk.MachineLand.changed((MultiblockControllerMachine) (Object) this);
    }

    @Inject(method = "onStructureInvalid", at = @At("RETURN"), require = 1)
    private void enhancedcore$releaseInvalid(CallbackInfo ci) {
        com.gtl.enhancedcore.common.chunk.MachineLand.changed((MultiblockControllerMachine) (Object) this);
    }

    @Inject(method = "onRotated", at = @At("HEAD"), require = 1)
    private void enhancedcore$wakeRotation(Direction oldFacing, Direction facing, CallbackInfo ci) {
        if (oldFacing != facing) enhancedcore$backoff.wake();
    }

    /**
     * Both GTCEu 1.4.4 setters discard checkPattern's return value. A placement
     * may already have started an async match against this controller's mutable
     * match context (including ioMap). Never write that context concurrently.
     * Retire the in-flight token and let the normal search retry if busy.
     */
    @WrapOperation(method = {"setFrontFacing", "setUpwardsFacing"}, at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/multiblock/MultiblockControllerMachine;checkPattern()Z"),
            require = 2, allow = 2)
    private boolean enhancedcore$guardFacingCheck(MultiblockControllerMachine controller, Operation<Boolean> original) {
        var lock = controller.getPatternLock();
        if (!lock.tryLock()) {
            enhancedcore$backoff.wake();
            return false;
        }
        try {
            return original.call(controller);
        } finally {
            lock.unlock();
        }
    }
}
