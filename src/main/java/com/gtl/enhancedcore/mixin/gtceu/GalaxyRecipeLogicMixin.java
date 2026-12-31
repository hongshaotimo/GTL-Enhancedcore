package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.GalaxyRecipeBatch;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.common.recipe.GalaxyIndependentRecipeEngine;
import com.gtl.enhancedcore.common.recipe.RecipeChanceCacheScope;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RecipeLogic.class, remap = false, priority = 1350)
public abstract class GalaxyRecipeLogicMixin implements com.gtl.enhancedcore.common.recipe.GalaxyIndependentRecipeAccess {
    @Shadow protected GTRecipe lastRecipe;
    @Shadow protected GTRecipe lastOriginRecipe;
    @Shadow protected boolean recipeDirty;
    @Shadow protected com.gregtechceu.gtceu.api.machine.TickableSubscription subscription;
    @Unique private int galaxy$rotation;
    @Unique private long galaxy$nextLocalProbe;
    @Unique private GalaxyIndependentRecipeEngine galaxy$independent;
    @Unique private boolean galaxy$nativeFallback;
    @Override public boolean galaxy$hasIndependentJobs() {
        return galaxy$independent != null && galaxy$independent.hasJobs()
                && !IvMachineScope.addConcurrent((RecipeLogic)(Object)this);
    }
    @Override public boolean galaxy$blockNativeSearch() {
        // A mode/structure change must not hand an owned display recipe to native search.
        if (galaxy$hasIndependentJobs()) return true;
        var logic = (RecipeLogic)(Object)this;
        if (galaxy$nativeFallback || !GalaxyIndependentRecipeEngine.supports(logic)
                || !GalaxyLinks.crossRecipeEnabledByConnection((WorkableElectricMultiblockMachine)logic.getMachine()))
            return false;
        if (!galaxy$hasIndependentJobs()) {
            lastOriginRecipe = null;
            lastRecipe = null;
            logic.setStatus(RecipeLogic.Status.IDLE);
        }
        return true;
    }
    @Unique private boolean galaxy$independentMode() {
        var logic = (RecipeLogic)(Object)this;
        if (IvMachineScope.addConcurrent(logic)) return false;
        if (galaxy$independent != null && galaxy$independent.hasJobs()) return true;
        if (!GalaxyIndependentRecipeEngine.supports(logic)) return false;
        // An already-paid native batch finishes on its original execution path.
        if (logic.getLastRecipe() != null && logic.getDuration() > 0 && !logic.isIdle()) return false;
        return GalaxyLinks.crossRecipeEnabledByConnection((WorkableElectricMultiblockMachine)logic.getMachine());
    }
    @Unique private GalaxyIndependentRecipeEngine galaxy$engine() {
        if (galaxy$independent == null) galaxy$independent = new GalaxyIndependentRecipeEngine((RecipeLogic)(Object)this);
        return galaxy$independent;
    }
    @WrapMethod(method = "serverTick")
    private void galaxy$independentTick(Operation<Void> original) {
        if (!galaxy$independentMode()) {
            original.call();
            // Finishing a paid native batch can enter independent mode and then
            // unsubscribe in the same tick. Recheck after native completion.
            if (galaxy$independentMode()) ((RecipeLogic)(Object)this).updateTickSubscription();
            return;
        }
        var engine = galaxy$engine();
        engine.tick();
        // Independent admission deliberately skips specialized work such as total CWU.
        // With no owned work, let the original search/setup path consider those recipes.
        if (!engine.hasJobs() && ((RecipeLogic)(Object)this).isWorkingEnabled()) {
            galaxy$nativeFallback = true;
            try { original.call(); }
            finally { galaxy$nativeFallback = false; }
            // GTCEu's idle serverTick unsubscribes directly, bypassing our
            // updateTickSubscription hook. Keep polling for later AE deliveries
            // while the connection remains active, even after an empty search.
            ((RecipeLogic)(Object)this).updateTickSubscription();
        }
    }
    @Inject(method = "updateTickSubscription", at = @At("HEAD"), cancellable = true)
    private void galaxy$independentSubscription(CallbackInfo ci) {
        var logic = (RecipeLogic)(Object)this;
        if (!galaxy$independentMode()) return;
        var machine = (WorkableElectricMultiblockMachine)logic.getMachine();
        if (machine.isRemote()) return;
        if (machine.isFormed()) subscription = machine.subscribeServerTick(subscription, logic::serverTick);
        else if (subscription != null) { subscription.unsubscribe(); subscription = null; }
        ci.cancel();
    }
    @Inject(method = "saveCustomPersistedData", at = @At("TAIL"))
    private void galaxy$saveIndependent(CompoundTag tag, boolean forDrop, CallbackInfo ci) {
        if (galaxy$independent != null) tag.put("gtleIndependentRecipes", galaxy$independent.save());
    }
    @Inject(method = "loadCustomPersistedData", at = @At("TAIL"))
    private void galaxy$loadIndependent(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains("gtleIndependentRecipes")) galaxy$engine().load(tag.getCompound("gtleIndependentRecipes"));
    }
    @Inject(method = {"inValid", "resetRecipeLogic", "handleRecipeWorking", "onRecipeFinish"},
            at = @At("HEAD"), cancellable = true)
    private void galaxy$preserveIndependent(CallbackInfo ci) {
        if (galaxy$hasIndependentJobs()) ci.cancel();
    }
    @Inject(method = "findAndHandleRecipe", at = @At("HEAD"), cancellable = true, require = 1)
    private void galaxy$batch(CallbackInfo ci) {
        var logic = (RecipeLogic)(Object)this;
        if (galaxy$blockNativeSearch()) {
            ci.cancel();
            return;
        }
        if (!GalaxyRecipeBatch.applicable(logic)) return;
        try (var chances = new RecipeChanceCacheScope(logic)) {
            GTRecipe batch = GalaxyRecipeBatch.find((WorkableElectricMultiblockMachine)logic.getMachine(), logic, galaxy$rotation);
            if (batch == null) return; // Keep custom generated recipes and specialized work ledgers available.
            galaxy$rotation++;
            lastOriginRecipe = null;
            lastRecipe = null;
            logic.setupRecipe(batch);
            // Machine-specific beforeWorking or IO handlers may reject a combined candidate.
            // In that case let GTCEu continue its native single-recipe search this tick.
            if (lastRecipe != batch || !logic.isActive()) return;
            chances.commit();
            logic.lastFailedMatches = null;
            ci.cancel();
        }
    }
    @WrapMethod(method = "setupRecipe")
    private void galaxy$customCandidate(GTRecipe recipe, Operation<Void> original) {
        var logic = (RecipeLogic)(Object)this;
        if (!GalaxyRecipeBatch.applicable(logic)) {
            original.call(recipe);
            return;
        }
        try (var chances = new RecipeChanceCacheScope(logic, recipe)) {
            GTRecipe expanded = GalaxyRecipeBatch.expand(logic, recipe);
            original.call(expanded);
            if (lastRecipe == expanded && logic.isActive()) chances.commit();
        }
    }
    @ModifyExpressionValue(method = "onRecipeFinish", at = @At(value = "FIELD", target =
            "Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;recipeDirty:Z"), require = 1)
    private boolean galaxy$finishBeforeIndependent(boolean dirty) {
        var logic = (RecipeLogic)(Object)this;
        // This read follows native output delivery and controls immediate recipe reuse.
        if (dirty) return true;
        if (logic.getMachine() instanceof WorkableElectricMultiblockMachine m
                && com.gtl.enhancedcore.common.machine.hatch.ThreadHatches.localBatch(m)
                && GalaxyRecipeBatch.applicable(logic)
                && !((org.gtlcore.gtlcore.api.machine.trait.ILockRecipe)(Object)logic).isLock()) {
            if (GalaxyRecipeBatch.localFragment(m)) return true; // retains its immediate reprobe
            // Do not repeat only the paid origin forever when a second input arrived mid-batch.
            // Throttle the additional lookup to once per second, and only at an output boundary.
            long now = m.getLevel().getGameTime();
            if (now >= galaxy$nextLocalProbe) {
                galaxy$nextLocalProbe = now + 20;
                return true;
            }
        }
        return !galaxy$nativeFallback && GalaxyIndependentRecipeEngine.supports(logic)
                && GalaxyLinks.crossRecipeEnabledByConnection((WorkableElectricMultiblockMachine)logic.getMachine());
    }
    @Inject(method = "onRecipeFinish", at = @At("HEAD"), cancellable = true, require = 1)
    private void galaxy$rebuildNextBatch(CallbackInfo ci) {
        // Never repeat an already scaled recipe, including after source loss or reload.
        if (lastRecipe != null && lastRecipe.data.getBoolean(GalaxyRecipeBatch.MARKER)) {
            recipeDirty = true;
            if (!org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper.matchRecipeOutput(((RecipeLogic)(Object)this).machine, lastRecipe)) {
                ((RecipeLogic)(Object)this).setWaiting(null);
                ci.cancel();
            }
        }
    }
}
