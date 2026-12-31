package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.storage.MEStorage;
import appeng.me.cells.BasicCellInventory;
import appeng.me.storage.DriveWatcher;
import appeng.me.storage.NetworkStorage;
import appeng.util.prioritylist.DefaultPriorityList;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.gtlcore.gtlcore.integration.ae2.storage.IndexedStorageCell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve AE2's two insertion passes and both priority orders. Never cache a mount or an amount. */
@Mixin(value = NetworkStorage.class, priority = 1100, remap = false)
public abstract class NetworkCellTypeMixin {
    @Unique
    private static BasicCellInventory enhancedcore$plainCell(MEStorage mount) {
        if (mount == null || mount.getClass() != DriveWatcher.class) return null;
        var policy = (DrivePolicyAccessor) mount;
        if (policy.enhancedcore$voidOverflow() || policy.enhancedcore$driveFilter() != DefaultPriorityList.INSTANCE)
            return null;
        var cell = ((DriveWatcher) mount).getCell();
        return cell != null && cell.getClass() == BasicCellInventory.class ? (BasicCellInventory) cell : null;
    }

    @ModifyExpressionValue(method = "insert", at = @At(value = "INVOKE",
            target = "Lappeng/me/storage/NetworkStorage;isQueuedForRemoval(Lappeng/api/storage/MEStorage;)Z",
            ordinal = 0), require = 1, allow = 1)
    private boolean enhancedcore$skipWrongCell(boolean removed, @Local(argsOnly = true) AEKey what,
                                                @Local(ordinal = 0) MEStorage mount) {
        if (removed) return true;
        var cell = enhancedcore$plainCell(mount);
        if (cell == null) return false;
        // BasicCellInventory rejects these pairs before partition, blacklist and void logic.
        // Check the current delegate on each visit. Custom cells, keys and buses keep their own rules.
        var type = ((BasicCellKeyTypeAccessor) cell).enhancedcore$keyType();
        return what instanceof AEFluidKey && type == AEKeyType.items()
                || what instanceof AEItemKey && type == AEKeyType.fluids();
    }

    @WrapOperation(method = "insert", at = @At(value = "INVOKE", target =
            "Lappeng/api/storage/MEStorage;isPreferredStorageFor(Lappeng/api/stacks/AEKey;Lappeng/api/networking/security/IActionSource;)Z"),
            require = 1, allow = 1)
    private boolean enhancedcore$preferExistingStack(MEStorage mount, AEKey what, IActionSource source,
                                                     Operation<Boolean> original) {
        // Wrap the isolated Core probe. A plain DriveWatcher checks for one existing unit,
        // then BasicCellInventory inherits MEStorage's false default. The loaded-only
        // read cannot run IO or touch the simulation ledger. All other probes must retain
        // Core's isolation, especially storage buses that lead to another network.
        var cell = enhancedcore$plainCell(mount);
        if (cell instanceof IndexedStorageCell indexed && (what instanceof AEItemKey || what instanceof AEFluidKey)) {
            long amount = indexed.gtlcore$loadedAmountOf(what);
            if (amount >= 0) return amount > 0;
        }
        return original.call(mount, what, source);
    }
}
