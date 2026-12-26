package com.gtl.enhancedcore.integration.ftbquests;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Stable bit positions. A missing tag enables every feature, including on existing relays. */
public enum QuestRelayOption {
    STORED_ITEMS(0), STORED_FLUIDS(1),
    CPU_ITEMS(2), CPU_FLUIDS(3),
    OVERLIMIT_ITEMS(4), OVERLIMIT_FLUIDS(5),
    SUBMIT_ITEMS(6), SUBMIT_FLUIDS(7),
    REMEMBER(8), DEPOSIT(9);

    private static final String TAG = "GTLEQuestRelayDisabled";
    static final int MASK = (1 << 10) - 1;
    public final int id;
    final int bit;

    QuestRelayOption(int id) {
        this.id = id;
        this.bit = 1 << id;
    }

    public boolean enabled(int disabled) { return (disabled & bit) == 0; }

    static int read(CompoundTag tag) { return tag == null ? 0 : tag.getInt(TAG) & MASK; }

    static void write(CompoundTag tag, int disabled) {
        if (disabled == 0) tag.remove(TAG);
        else tag.putInt(TAG, disabled & MASK);
    }

    static void write(ItemStack stack, int disabled) {
        if (disabled == 0) stack.removeTagKey(TAG);
        else write(stack.getOrCreateTag(), disabled);
    }
}
