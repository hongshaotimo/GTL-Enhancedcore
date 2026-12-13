package com.gtl.enhancedcore.common.item;

import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

public final class AstralWings {
    private AstralWings() {}

    public static boolean isEquipped(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.CHEST).is(GTLEnhancedcoreItems.ASTRAL_WINGS.get());
    }
}
