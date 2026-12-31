package com.gtl.enhancedcore.common.performance;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.nbt.CompoundTag;

/** Mutable two-field NBT envelopes. Each instance owns its map and may grow like any other compound. */
public final class SmallCompoundTag extends CompoundTag {
    public SmallCompoundTag() { super(new Object2ObjectArrayMap<>(2)); }
}
