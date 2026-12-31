package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import org.gtlcore.gtlcore.common.item.manipulator.ManipulatorSnapshot;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedAsyncOutputPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachineBase;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MEExtendedOutputPartMachineBase.class, remap = false)
public abstract class AeAsyncOutputBufferMixin {
    @Shadow @Final protected Object2LongOpenHashMap<AEKey> buffer;

    @WrapOperation(method = "<init>", at = @At(value = "NEW",
            target = "()Lit/unimi/dsi/fastutil/objects/Object2LongOpenHashMap;"), require = 1, allow = 1)
    private Object2LongOpenHashMap<AEKey> enhancedcore$newOutputBuffer(Operation<Object2LongOpenHashMap<AEKey>> original) {
        Object machine = this;
        return machine instanceof MEExtendedAsyncOutputPartMachine || machine instanceof MEExtendedOutputPartMachine
                ? new AeExactOutputBuffer() : original.call();
    }

    @Inject(method = "saveCustomPersistedData", at = @At("RETURN"), require = 1)
    private void enhancedcore$saveWide(CompoundTag tag, boolean forDrop, CallbackInfo ci) {
        if (buffer instanceof AeExactOutputBuffer exact) exact.saveWideAmounts(tag);
    }

    @Inject(method = "loadCustomPersistedData", at = @At("RETURN"), require = 1)
    private void enhancedcore$loadWide(CompoundTag tag, CallbackInfo ci) {
        if (buffer instanceof AeExactOutputBuffer exact) exact.loadWideAmounts(tag);
    }

    @Inject(method = "prepareManipulatorSnapshot", at = @At("RETURN"), require = 1)
    private void enhancedcore$rejectNarrowSnapshot(CallbackInfo ci) {
        if (buffer instanceof AeExactOutputBuffer exact && exact.hasWideAmounts()) {
            throw new ManipulatorSnapshot.UnsupportedBlockEntityException("mm.error.unsupported_blocks");
        }
    }

    /** Core's fix2 grid takes signed 128-bit samples. Do not display a saturated long for a wider balance. */
    @Inject(method = "forEachPending", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$sampleWide(BiConsumer<AEKey, Int128> consumer, CallbackInfo ci) {
        if (!(buffer instanceof AeExactOutputBuffer exact) || !exact.hasWideAmounts()) return;
        var scratch = new Int128();
        for (var it = buffer.object2LongEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            if (entry.getLongValue() <= 0) continue;
            var amount = exact.wideAmount(entry.getKey());
            if (amount == null) scratch.set(0, entry.getLongValue());
            else if (amount.bitLength() > 127) scratch.set(Long.MAX_VALUE, -1L);
            else scratch.set(amount.shiftRight(64).longValue(), amount.longValue());
            consumer.accept(entry.getKey(), scratch);
        }
        ci.cancel();
    }
}
