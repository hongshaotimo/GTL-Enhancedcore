package com.gtl.enhancedcore.mixin.ae2;

import appeng.api.storage.MEStorage;
import appeng.me.storage.NetworkStorage;
import com.gtl.enhancedcore.common.machine.storage.CreativeFluidAvailability;
import com.gtl.enhancedcore.common.machine.storage.CreativeTankStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;
import java.util.NavigableMap;

@Mixin(value = NetworkStorage.class, remap = false)
public abstract class CreativeFluidNetworkStorageMixin implements CreativeFluidAvailability {
    @Shadow @Final private NavigableMap<Integer, List<MEStorage>> priorityInventory;

    @Override
    public boolean enhancedcore$hasCreativeFluids() {
        var mounts = priorityInventory.get(CreativeTankStorage.PRIORITY);
        if (mounts != null) {
            for (var mount : mounts) if (mount instanceof CreativeTankStorage) return true;
        }
        return false;
    }
}
