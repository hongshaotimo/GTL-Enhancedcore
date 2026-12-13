package com.gtl.enhancedcore.mixin.gtlcore;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.util.UUID;
import org.gtlcore.gtlcore.integration.ae2.storage.InfinityCellDataStorage;
import org.gtlcore.gtlcore.utils.StorageManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = StorageManager.class, remap = false)
public interface StorageManagerDiskAccessor {
    @Accessor("disks")
    Object2ObjectMap<UUID, InfinityCellDataStorage> enhancedcore$getDisks();
}
