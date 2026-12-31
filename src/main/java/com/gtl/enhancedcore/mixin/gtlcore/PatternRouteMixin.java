package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.ints.IntArrays;
import java.util.BitSet;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MEPatternBufferPartMachine.class, remap = false)
public abstract class PatternRouteMixin extends MEPatternBufferPartMachineBase implements PatternBufferAccess {
    protected PatternRouteMixin(IMachineBlockEntity holder, IO io) { super(holder, io); }

    /** Read each live slot once. No capacity-sized int array on every item and fluid search. */
    @Override
    public int[] enhancedcore$activeSlots(boolean uncached) {
        int count = getInternalSlotCount();
        int first = -1, size = 0;
        BitSet scattered = null;
        for (int index = 0; index < count; index++) {
            if (!getInternalSlot(index).isActive() || (uncached && hasRecipeCacheInSlot(index))) continue;
            if (first < 0) first = index;
            // Allocate a bitmap only on the first gap. A full hatch needs just its result array.
            if (index != first + size) {
                if (scattered == null) {
                    scattered = new BitSet(count);
                    scattered.set(first, first + size);
                }
                scattered.set(index);
            }
            size++;
        }
        if (size == 0) return IntArrays.EMPTY_ARRAY;
        int[] slots = new int[size];
        if (scattered == null) {
            for (int i = 0; i < size; i++) slots[i] = first + i;
        } else {
            int next = 0;
            for (int i = first; i >= 0; i = scattered.nextSetBit(i + 1)) slots[next++] = i;
        }
        return slots;
    }

    @Shadow protected abstract void reCalculatePatternSlotMap();
    @Unique private int enhancedcore$editDepth;
    @Unique private boolean enhancedcore$routesDirty;

    @Override
    public void enhancedcore$editPatterns(Runnable edits) {
        enhancedcore$batch(() -> { edits.run(); return null; });
    }

    @Unique
    private <T> T enhancedcore$batch(Supplier<T> edits) {
        enhancedcore$editDepth++;
        try {
            return edits.get();
        } finally {
            if (--enhancedcore$editDepth == 0) enhancedcore$flushRoutes();
        }
    }

    @WrapMethod(method = "editPatternCircuits")
    private void enhancedcore$editCircuits(UnaryOperator<ItemStack> edit, Operation<Void> original) {
        enhancedcore$batch(() -> original.call(edit));
    }

    @WrapMethod(method = "copyFromTag")
    private void enhancedcore$copy(CompoundTag tag, ServerPlayer player, Operation<Void> original) {
        enhancedcore$batch(() -> original.call(tag, player));
    }

    @WrapMethod(method = "cutToTag")
    private CompoundTag enhancedcore$cut(CompoundTag tag, Operation<CompoundTag> original) {
        return enhancedcore$batch(() -> original.call(tag));
    }

    @WrapMethod(method = "pasteFromTag")
    private boolean enhancedcore$paste(CompoundTag tag, Operation<Boolean> original) {
        return enhancedcore$batch(() -> original.call(tag));
    }

    // Both providers change the slot map before invalidating the cached recipe. A proxy
    // can read the new contents or abort the batch before the usual rebuild is reached.
    @Inject(method = "removeSlotFromGTRecipeCache", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/ints/IntConsumer;accept(I)V"), require = 1, allow = 1)
    private void enhancedcore$beforeNotification(int slot, CallbackInfo ci) {
        if (enhancedcore$editDepth > 0) {
            enhancedcore$routesDirty = true;
            needPatternSync = true;
        }
    }

    // Both Core and ADD keep decoding, invalidating recipes, refunding and notifying per slot.
    // Always let Core resolve duplicate patterns and cached-slot priority itself.
    @Inject(method = "reCalculatePatternSlotMap", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$deferRebuild(CallbackInfo ci) {
        if (enhancedcore$editDepth > 0) {
            enhancedcore$routesDirty = true;
            ci.cancel();
        }
    }

    // An AE callback can synchronously read the provider in the middle of a batch.
    @Inject(method = {"getSlotIndexForPattern", "getAvailablePatterns", "copyToTag"},
            at = @At(value = "FIELD", target = "Lorg/gtlcore/gtlcore/common/machine/multiblock/part/ae/"
                    + "MEPatternBufferPartMachine;patternSlotMap:Lcom/google/common/collect/BiMap;"),
            require = 3, allow = 3)
    private void enhancedcore$readCurrentRoutes(CallbackInfoReturnable<?> cir) {
        enhancedcore$flushRoutes();
    }

    @Unique
    private void enhancedcore$flushRoutes() {
        if (!enhancedcore$routesDirty) return;
        int depth = enhancedcore$editDepth;
        enhancedcore$editDepth = 0;
        try {
            reCalculatePatternSlotMap();
            enhancedcore$routesDirty = false;
        } finally {
            enhancedcore$editDepth = depth;
        }
    }
}
