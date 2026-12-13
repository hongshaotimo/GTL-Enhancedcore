package com.gtl.enhancedcore.common.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class AstralWingsItem extends Item implements Equipable {
    public AstralWingsItem(Properties properties) {
        super(properties.stacksTo(1).fireResistant().rarity(Rarity.EPIC));
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.CHEST;
    }

    @Override
    public EquipmentSlot getEquipmentSlot(ItemStack stack) {
        return getEquipmentSlot();
    }

    @Override
    public SoundEvent getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_ELYTRA;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.gtl_enhancedcore.astral_wings").withStyle(ChatFormatting.GOLD);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_motto")
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_wings_flight")
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_wings_vision")
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_speed_increase",
                Component.keybind("key.gtl_enhancedcore.astral_speed")).withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_speed_reset",
                Component.keybind("key.gtl_enhancedcore.astral_speed_reset")).withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("tooltip.gtl_enhancedcore.astral_vision_toggle",
                Component.keybind("key.gtl_enhancedcore.astral_vision")).withStyle(ChatFormatting.WHITE));
    }
}
