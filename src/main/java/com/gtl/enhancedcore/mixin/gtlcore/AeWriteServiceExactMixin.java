package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gtl.enhancedcore.integration.ae2.AeExactAccumulator;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.world.item.crafting.Ingredient;
import org.gtlcore.gtlcore.integration.ae2.async.AEAccumulator;
import org.gtlcore.gtlcore.integration.ae2.async.AEWriteService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.function.Function;

@Mixin(value = AEWriteService.class, remap = false)
public abstract class AeWriteServiceExactMixin {
    @Shadow private static GenericStack itemOutput(Ingredient ingredient) { throw new AssertionError(); }
    @Shadow private static GenericStack fluidOutput(FluidIngredient ingredient) { throw new AssertionError(); }

    @Inject(method = "submitIngredientLeft", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$submitItems(WeakReference<AEAccumulator> owner, List<Ingredient> outputs, CallbackInfo ci) {
        if (outputs != null && outputs.size() > 1) {
            enhancedcore$submit(owner, outputs, AeWriteServiceExactMixin::itemOutput, "items");
            ci.cancel();
        }
    }

    @Inject(method = "submitFluidIngredientLeft", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$submitFluids(WeakReference<AEAccumulator> owner, List<FluidIngredient> outputs, CallbackInfo ci) {
        if (outputs != null && outputs.size() > 1) {
            enhancedcore$submit(owner, outputs, AeWriteServiceExactMixin::fluidOutput, "fluids");
            ci.cancel();
        }
    }

    @Unique
    private static <T> void enhancedcore$submit(WeakReference<AEAccumulator> owner, List<T> outputs,
                                                Function<T, GenericStack> convert, String type) {
        AEAccumulator accumulator = owner.get();
        if (accumulator == null) throw new IllegalStateException("Output owner disappeared before accepting " + type);
        var batch = new AeExactOutputBuffer();
        for (T output : outputs) {
            GenericStack stack = convert.apply(output);
            if (stack != null) batch.addAmount(stack.what(), stack.amount());
        }
        AeExactAccumulator.submit(accumulator, batch);
    }

    @WrapOperation(method = "drainNow", at = @At(value = "NEW",
            target = "()Lit/unimi/dsi/fastutil/objects/Object2LongOpenHashMap;"), require = 1, allow = 1)
    private Object2LongOpenHashMap<AEKey> enhancedcore$newDrainBatch(Operation<Object2LongOpenHashMap<AEKey>> original) {
        return new AeExactOutputBuffer();
    }
}
