package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalRecipeLogic;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalUnitLogic;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RecipeLogic.class, remap = false, priority = 1200)
public abstract class IvNativeRecipeLogicMixin implements IvNativeAccess {
    @Shadow protected GTRecipe lastRecipe;
    @Shadow protected GTRecipe lastOriginRecipe;
    @Shadow protected boolean recipeDirty;
    @Shadow protected int progress;
    @Shadow protected int duration;
    @Shadow private boolean isActive;
    @Shadow private Component waitingReason;
    @Shadow protected com.gregtechceu.gtceu.api.machine.TickableSubscription subscription;
    @Shadow public abstract void setStatus(RecipeLogic.Status status);
    @Unique private IvNativeEngine iv$engine;
    @Unique @DescSynced private CompoundTag iv$summary = new CompoundTag();
    @Unique @DescSynced private String iv$message = "";
    @Unique @DescSynced private volatile boolean iv$crossRecipeEnabled;
    @Unique @Persisted private boolean iv$managed;
    @Unique @Persisted @DescSynced private boolean iv$workingEnabled = true;
    @Unique @Persisted @DescSynced private boolean iv$workingStateStored;
    @Unique private boolean iv$workingCallback, iv$callbackReset, iv$coolantWaiting;
    @Override public boolean iv$crossRecipeEnabled() { return iv$crossRecipeEnabled; }
    @Override public void iv$syncMode(boolean isolated) { iv$crossRecipeEnabled = isolated; }
    @Override public RecipeScope iv$recipeContext(GTRecipe recipe, GTRecipe origin, int elapsed, int ticks) {
        var previousRecipe = lastRecipe; var previousOrigin = lastOriginRecipe;
        int previousProgress = progress, previousDuration = duration;
        lastRecipe = java.util.Objects.requireNonNull(recipe); lastOriginRecipe = origin;
        progress = elapsed; duration = ticks;
        return () -> {
            lastRecipe = previousRecipe; lastOriginRecipe = previousOrigin;
            progress = previousProgress; duration = previousDuration;
        };
    }

    @Override public boolean iv$onWorking() {
        if ((Object)this instanceof ExoticChemicalUnitLogic unit) return unit.getUnitMachine().onWorking();
        var machine = (WorkableMultiblockMachine)((RecipeLogic)(Object)this).getMachine();
        var id = machine.getDefinition().getId();
        boolean periodicCoolant = id.getNamespace().equals("gtceu")
                && (id.getPath().equals("cold_ice_freezer") || id.getPath().equals("blaze_blast_furnace"));
        if (periodicCoolant && iv$coolantWaiting && machine.getOffsetTimer() % 20 != 0) return false;
        iv$workingCallback = true; iv$callbackReset = false;
        try {
            boolean working = machine.onWorking();
            if (periodicCoolant) iv$coolantWaiting = iv$callbackReset;
            return working && !iv$callbackReset;
        }
        finally { iv$workingCallback = false; }
    }
    @Inject(method = "setProgress", at = @At("HEAD"))
    private void iv$observeWorkingReset(int value, CallbackInfo ci) {
        // GTLCore's cold freezer and blaze furnace report missing coolant by
        // resetting the native display progress while returning true.
        if (iv$workingCallback && value == 0) iv$callbackReset = true;
    }

    @Override public IvNativeEngine iv$engine() {
        if (iv$engine == null) {
            var logic = (RecipeLogic)(Object)this;
            iv$engine = new IvNativeEngine((WorkableMultiblockMachine)logic.getMachine(), logic, this);
        }
        return iv$engine;
    }
    @Override public CompoundTag iv$summary() {
        return (Object)this instanceof ExoticChemicalRecipeLogic coordinator && !coordinator.getMachine().isRemote()
                ? IvExoticChemical.summary(coordinator) : iv$summary.copy();
    }
    @Override public String iv$message() { return iv$message; }
    @Override public boolean iv$managed() { return iv$managed; }
    @Override public void iv$managed(boolean value) { iv$managed = value; }
    @Override public void iv$publish(CompoundTag summary, String message, GTRecipe display, int elapsed, int ticks, RecipeLogic.Status status) {
        iv$summary = summary; iv$message = message; lastRecipe = display; progress = elapsed; duration = ticks;
        lastOriginRecipe = null; recipeDirty = false;
        ((RecipeLogic)(Object)this).lastFailedMatches = null;
        isActive = display != null && status == RecipeLogic.Status.WORKING; setStatus(status);
        var details = iv$details();
        waitingReason = status == RecipeLogic.Status.WAITING && !details.isEmpty() ? details.getFirst() : null;
    }
    @Unique private boolean iv$isCrossRecipeEnabled() {
        var logic = (RecipeLogic)(Object)this;
        if (logic instanceof ExoticChemicalUnitLogic unit) return IvExoticChemical.enabled(unit);
        // The ADD coordinator only manages unit state; it must never tick the orders itself.
        return !(logic instanceof ExoticChemicalRecipeLogic) && IvMachineScope.crossRecipeEnabled(logic.getMachine());
    }
    @Unique private void iv$restoreWorkingState() {
        if (!iv$workingStateStored) {
            iv$workingEnabled = !((RecipeLogic)(Object)this).isSuspend();
            iv$workingStateStored = true;
        }
    }
    @Inject(method = "isWorkingEnabled", at = @At("HEAD"), cancellable = true)
    private void iv$workingEnabled(CallbackInfoReturnable<Boolean> cir) {
        if (iv$isCrossRecipeEnabled()) cir.setReturnValue(IvNativeRecoveryState.enabled(iv$workingStateStored,
                iv$workingEnabled, ((RecipeLogic)(Object)this).isSuspend()));
    }
    @Inject(method = "setWorkingEnabled", at = @At("HEAD"))
    private void iv$setWorkingEnabled(boolean enabled, CallbackInfo ci) {
        var logic = (RecipeLogic)(Object)this;
        // Unit pause settings also survive a switch back from ordinary hatches to the super buffer.
        if (!(logic instanceof ExoticChemicalUnitLogic) && !iv$isCrossRecipeEnabled()) return;
        iv$workingEnabled = enabled; iv$workingStateStored = true;
        logic.getMachine().markDirty();
    }
    @Inject(method = "getProgressPercent", at = @At("HEAD"), cancellable = true)
    private void iv$orderProgressDisplay(CallbackInfoReturnable<Double> cir) {
        if (iv$isCrossRecipeEnabled()) cir.setReturnValue(duration <= 0 ? 0 : (double)progress / duration);
    }
    @Inject(method = {"onMachineLoad", "resetRecipeLogic"}, at = @At("HEAD"))
    private void iv$beforeLifecycleReset(CallbackInfo ci) {
        if (iv$engine != null) iv$engine.resetIdlePolling();
        if (iv$isCrossRecipeEnabled()) iv$restoreWorkingState();
    }
    @Inject(method = "loadCustomPersistedData", at = @At("HEAD"))
    private void iv$beforePersistedLoad(CompoundTag tag, CallbackInfo ci) {
        if (iv$engine != null) iv$engine.resetIdlePolling();
    }
    @Inject(method = "resetRecipeLogic", at = @At("TAIL"))
    private void iv$afterLifecycleReset(CallbackInfo ci) {
        if (!iv$isCrossRecipeEnabled()) return;
        if (iv$engine != null) iv$engine.invalidateRuntime();
        if (!iv$workingEnabled) setStatus(RecipeLogic.Status.SUSPEND);
    }
    @WrapMethod(method = "serverTick")
    private void iv$tick(Operation<Void> original) {
        var logic = (RecipeLogic)(Object)this;
        if (!iv$isCrossRecipeEnabled()) {
            if (iv$engine != null) iv$engine.resetIdlePolling();
            if (logic instanceof ExoticChemicalUnitLogic && iv$managed) {
                iv$managed = false;
                iv$publish(new CompoundTag(), "", null, 0, 0, iv$workingEnabled
                        ? RecipeLogic.Status.IDLE : RecipeLogic.Status.SUSPEND);
                logic.getMachine().markDirty();
            }
            original.call();
            return;
        }
        iv$restoreWorkingState();
        if (!(logic instanceof ExoticChemicalUnitLogic)) iv$managed = true;
        iv$engine().tick();
    }
    @Inject(method = "updateTickSubscription", at = @At("HEAD"), cancellable = true)
    private void iv$subscription(CallbackInfo ci) {
        var logic = (RecipeLogic)(Object)this;
        if (!iv$isCrossRecipeEnabled()) return;
        var machine = (WorkableMultiblockMachine)logic.getMachine();
        if (machine.isRemote()) return;
        if (logic instanceof ExoticChemicalUnitLogic unit ? unit.isRecipeLogicAvailable() : machine.isFormed())
            subscription = machine.subscribeServerTick(subscription, logic::serverTick);
        else if (subscription != null) { subscription.unsubscribe(); subscription = null; }
        ci.cancel();
    }
    @Inject(method = {"findAndHandleRecipe", "onRecipeFinish", "handleRecipeWorking", "inValid"}, at = @At("HEAD"), cancellable = true)
    private void iv$noSharedExecution(CallbackInfo ci) {
        if (iv$isCrossRecipeEnabled()) ci.cancel();
    }
    @Inject(method = "checkMatchedRecipeAvailable", at = @At("HEAD"), cancellable = true)
    private void iv$noFailedCacheExecution(GTRecipe recipe, CallbackInfoReturnable<Boolean> cir) {
        if (iv$isCrossRecipeEnabled()) cir.setReturnValue(false);
    }
    @Inject(method = "setupRecipe", at = @At("HEAD"), cancellable = true)
    private void iv$noExternalSetup(GTRecipe recipe, CallbackInfo ci) {
        if (iv$isCrossRecipeEnabled()) ci.cancel();
    }
}
