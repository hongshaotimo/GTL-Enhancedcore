package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.recipe.RecipeChanceCacheScope;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import org.gtlcore.gtlcore.api.recipe.RecipeResult;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.gtlcore.gtlcore.common.machine.trait.MultipleRecipesLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hooks only the original Core batching loop; ADD's wireless replacement does not enter it. */
@Mixin(value = MultipleRecipesLogic.class, remap = false)
public abstract class NativeBatchSettlementMixin extends RecipeLogic {
    @Unique private static final String ENHANCEDCORE_PAID = "gtl_enhancedcore_native_batch";
    @Unique private static final String ENHANCEDCORE_WAITING = "gtl_enhancedcore_output_remaining";
    @Unique private long enhancedcore$retryOutputAt;

    protected NativeBatchSettlementMixin(IRecipeLogicMachine machine) { super(machine); }

    @WrapOperation(method = "getRecipe", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/recipe/IParallelLogic;getRecipeOutputChance(Lcom/gregtechceu/gtceu/api/capability/recipe/IRecipeCapabilityHolder;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"))
    private GTRecipe enhancedcore$rollCandidate(IRecipeCapabilityHolder holder, GTRecipe candidate,
            Operation<GTRecipe> original, @Share("candidateChances") LocalRef<RecipeChanceCacheScope> chances) {
        var scope = new RecipeChanceCacheScope(this, candidate);
        try {
            GTRecipe rolled = original.call(holder, candidate);
            chances.set(scope);
            return rolled;
        } catch (RuntimeException | Error failure) {
            scope.close();
            throw failure;
        }
    }

    @WrapOperation(method = "getRecipe", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper;handleRecipeInput(Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z"))
    private boolean enhancedcore$admitCandidate(IRecipeLogicMachine holder, GTRecipe candidate,
            Operation<Boolean> original, @Local(index = 4) GTRecipe batch,
            @Share("candidateChances") LocalRef<RecipeChanceCacheScope> chances) {
        try (var scope = chances.get()) {
            if (!enhancedcore$fitsBatch(holder, batch, candidate) || !original.call(holder, candidate)) return false;
            scope.commit();
            batch.data.putBoolean(ENHANCEDCORE_PAID, true);
            return true;
        } finally {
            chances.set(null);
        }
    }

    @Unique
    private static boolean enhancedcore$fitsBatch(IRecipeLogicMachine holder, GTRecipe batch, GTRecipe candidate) {
        var items = batch.outputs.get(ItemRecipeCapability.CAP);
        var fluids = batch.outputs.get(FluidRecipeCapability.CAP);
        int itemCount = items.size(), fluidCount = fluids.size();
        boolean voidItems = holder.canVoidRecipeOutputs(ItemRecipeCapability.CAP);
        boolean voidFluids = holder.canVoidRecipeOutputs(FluidRecipeCapability.CAP);
        try {
            if (voidItems) batch.outputs.remove(ItemRecipeCapability.CAP);
            else items.addAll(candidate.getOutputContents(ItemRecipeCapability.CAP));
            if (voidFluids) batch.outputs.remove(FluidRecipeCapability.CAP);
            else fluids.addAll(candidate.getOutputContents(FluidRecipeCapability.CAP));
            return RecipeRunnerHelper.matchRecipeOutput(holder, batch);
        } finally {
            if (voidItems) batch.outputs.put(ItemRecipeCapability.CAP, items);
            else items.subList(itemCount, items.size()).clear();
            if (voidFluids) batch.outputs.put(FluidRecipeCapability.CAP, fluids);
            else fluids.subList(fluidCount, fluids.size()).clear();
        }
    }

    // A paid chance-only batch with zero drops must still run and pay its tick costs.
    @ModifyExpressionValue(method = "getRecipe", at = @At(value = "INVOKE", target = "Ljava/util/List;isEmpty()Z", ordinal = 0))
    private boolean enhancedcore$notEmptyIfPaid(boolean empty, @Local(index = 4) GTRecipe batch) {
        return empty && !batch.data.getBoolean(ENHANCEDCORE_PAID);
    }

    @WrapOperation(method = {"findAndHandleRecipe", "onRecipeFinish"}, at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper;matchRecipeOutput(Lcom/gregtechceu/gtceu/api/capability/recipe/IRecipeCapabilityHolder;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z"), require = 2)
    private boolean enhancedcore$doNotDiscardPaidBatch(IRecipeCapabilityHolder holder, GTRecipe batch, Operation<Boolean> original) {
        return batch.data.getBoolean(ENHANCEDCORE_PAID) || original.call(holder, batch);
    }

    @Inject(method = "onRecipeFinish", at = @At("HEAD"), cancellable = true)
    private void enhancedcore$paceOutputRetry(CallbackInfo ci) {
        if (lastRecipe != null && lastRecipe.data.getBoolean(ENHANCEDCORE_WAITING)
                && getMachine().getOffsetTimer() < enhancedcore$retryOutputAt) ci.cancel();
    }

    @WrapOperation(method = "onRecipeFinish", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;afterWorking()V"))
    private void enhancedcore$afterWorkingOnce(IRecipeLogicMachine holder, Operation<Void> original) {
        if (lastRecipe == null || !lastRecipe.data.getBoolean(ENHANCEDCORE_WAITING)) original.call(holder);
    }

    @WrapOperation(method = "onRecipeFinish", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper;handleRecipeOutput(Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z"))
    private boolean enhancedcore$deliverOutput(IRecipeLogicMachine holder, GTRecipe batch, Operation<Boolean> original) {
        if (!batch.data.getBoolean(ENHANCEDCORE_PAID)) return original.call(holder, batch);
        var capabilityMachine = (IRecipeCapabilityMachine) holder;
        // Chance has already been settled. Read the contents as-is, then preserve Core's ME-before-normal routing.
        var remaining = NativeBatchOutputAccessor.enhancedcore$outputContents(batch.outputs, batch, holder, Map.of(), true);
        if (!remaining.isEmpty() && !capabilityMachine.emptyHandlePart()) {
            remaining = NativeBatchOutputAccessor.enhancedcore$deliverToMe(capabilityMachine.getMEOutputRecipeHandleParts(), remaining, false);
            if (!remaining.isEmpty()) remaining = NativeBatchOutputAccessor.enhancedcore$deliverToHatches(
                    capabilityMachine.getNormalRecipeHandlePart(IO.OUT), batch, remaining, false);
        }
        remaining.entrySet().removeIf(entry -> entry.getValue().isEmpty() || holder.canVoidRecipeOutputs(entry.getKey()));
        batch.outputs.clear();
        if (remaining.isEmpty()) {
            batch.data.remove(ENHANCEDCORE_WAITING);
            RecipeResult.ofWorking(holder, null);
        } else {
            remaining.forEach((capability, left) -> {
                List<Content> contents = new ArrayList<>(left.size());
                for (var value : left) contents.add(new Content(value, 10000, 10000, 0, null, null));
                batch.outputs.put(capability, contents);
            });
            batch.data.putBoolean(ENHANCEDCORE_WAITING, true);
            enhancedcore$retryOutputAt = getMachine().getOffsetTimer() + 10;
            RecipeResult.ofWorking(holder, RecipeResult.FAIL_OUTPUT);
            if (!isWaiting()) setWaiting(RecipeResult.FAIL_OUTPUT.reason());
        }
        // GTCEu persists lastRecipe together with progress; save the reduced list, never the original bill.
        getMachine().markDirty();
        com.gtl.enhancedcore.common.faulthistory.FaultSignals.output(holder, batch, remaining.isEmpty());
        return remaining.isEmpty();
    }

    @Inject(method = "onRecipeFinish", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/recipe/RecipeRunnerHelper;handleRecipeOutput(Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z",
            shift = At.Shift.AFTER), cancellable = true)
    private void enhancedcore$holdCompletedBatch(CallbackInfo ci) {
        if (lastRecipe.data.getBoolean(ENHANCEDCORE_WAITING)) ci.cancel();
    }
}
