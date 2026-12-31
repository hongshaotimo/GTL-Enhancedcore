package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.integration.StorageManagerIntegration;
import java.util.UUID;
import org.gtlcore.gtlcore.integration.ae2.storage.FastInfinityCellInventory;
import org.gtlcore.gtlcore.integration.ae2.storage.InfinityCellDataStorage;
import org.gtlcore.gtlcore.utils.StorageManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Core fix2 owns the exact balance, UUID creation and dirty state. Reads must stay side-effect free. */
@Mixin(value = FastInfinityCellInventory.class, remap = false)
public abstract class FastInfinityCellInventoryMixin {
    @Redirect(method = "getDiskStorage", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/utils/StorageManager;getOrCreateDisk(Ljava/util/UUID;Z)Lorg/gtlcore/gtlcore/integration/ae2/storage/InfinityCellDataStorage;"),
            require = 1, allow = 1)
    private InfinityCellDataStorage enhancedcore$readDisk(StorageManager manager, UUID id, boolean fast) {
        return StorageManagerIntegration.findDisk(manager, id, fast);
    }

    @Redirect(method = "loadCellItems", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/integration/ae2/storage/FastInfinityCellInventory;saveChanges()V"),
            require = 1, allow = 1)
    private void enhancedcore$deferRepairOnRead(FastInfinityCellInventory cell) {
        // A simulation may encounter a malformed record. Only a real mutation may persist a repair.
    }
}
