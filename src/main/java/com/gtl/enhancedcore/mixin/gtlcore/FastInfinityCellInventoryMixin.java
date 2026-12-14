package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.common.integration.StorageManagerIntegration;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.UUID;
import org.gtlcore.gtlcore.integration.ae2.storage.FastInfinityCellInventory;
import org.gtlcore.gtlcore.integration.ae2.storage.InfinityCellDataStorage;
import org.gtlcore.gtlcore.utils.StorageManager;
import org.gtlcore.gtlcore.utils.datastructure.Int128;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FastInfinityCellInventory.class, remap = false)
public abstract class FastInfinityCellInventoryMixin {
    @Shadow private double storedItemCount;
    @Shadow private boolean isPersisted;
    @Shadow private Object2ObjectOpenHashMap<AEKey, Int128> storedMap;

    @Shadow private InfinityCellDataStorage getDiskStorage() { throw new AssertionError(); }

    @Redirect(method = "getDiskStorage", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/utils/StorageManager;getOrCreateDisk(Ljava/util/UUID;Z)Lorg/gtlcore/gtlcore/integration/ae2/storage/InfinityCellDataStorage;"),
            require = 1, allow = 1)
    private InfinityCellDataStorage enhancedcore$readDisk(StorageManager manager, UUID id, boolean fast) {
        return StorageManagerIntegration.findDisk(manager, id, fast);
    }

    @WrapOperation(method = "insert", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/integration/ae2/storage/FastInfinityCellInventory;hasDiskUUID()Z"),
            require = 1, allow = 1)
    private boolean enhancedcore$skipDiskAllocationOnSimulation(FastInfinityCellInventory cell, Operation<Boolean> original,
            AEKey key, long amount, Actionable mode, IActionSource source) {
        return mode != Actionable.MODULATE || original.call(cell);
    }

    @Inject(method = "loadCellItems", at = @At("HEAD"), require = 1, allow = 1)
    private void enhancedcore$resetLoadedCount(CallbackInfo ci) {
        // initData already read the persisted projection; loading entries rebuilds it.
        storedItemCount = 0;
    }

    @Redirect(method = "loadCellItems", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/integration/ae2/storage/FastInfinityCellInventory;saveChanges(D)V"),
            require = 1, allow = 1)
    private void enhancedcore$deferRepairOnRead(FastInfinityCellInventory cell, double delta) {
        // A lazy read can run inside SIMULATE, including nested-cell validation.
        // Keep the original record until a real mutation makes the cell dirty.
    }

    @ModifyExpressionValue(method = { "getStatus", "persist" }, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lorg/gtlcore/gtlcore/integration/ae2/storage/FastInfinityCellInventory;storedItemCount:D", ordinal = 0),
            require = 2, allow = 2)
    private double enhancedcore$exactEmptyCheck(double projection) {
        // The first read in persist only selects the empty branch. Leave the NBT count write untouched.
        if (storedMap == null) return getDiskStorage().amounts.isEmpty() ? 0 : 1;
        for (var amount : storedMap.values()) {
            if (amount.isPositive()) return 1;
        }
        return 0;
    }

    @Inject(method = "persist", at = @At(value = "RETURN", ordinal = 1), require = 1, allow = 1)
    private void enhancedcore$finishEmptyPersist(CallbackInfo ci) {
        // The original empty branch does not finish the dirty/persisted transition.
        isPersisted = true;
    }
}
