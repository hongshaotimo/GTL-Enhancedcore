package com.gtl.enhancedcore.mixin.ae2.client;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.core.localization.ButtonToolTips;
import com.gtl.enhancedcore.common.machine.storage.CreativeFluidAvailability;
import com.gtl.enhancedcore.common.machine.storage.CreativeTankStorage;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MEStorageScreen.class, remap = false)
public abstract class CreativeFluidScreenMixin {
    @WrapOperation(method = {"renderSlot", "m_280092_"}, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEKey;formatAmount(JLappeng/api/stacks/AmountFormat;)Ljava/lang/String;"))
    private String enhancedcore$renderInfiniteAmount(AEKey key, long amount, AmountFormat format,
                                                       Operation<String> original) {
        return enhancedcore$infinite(key) ? "∞" : original.call(key, amount, format);
    }

    @WrapOperation(method = "renderGridInventoryEntryTooltip", at = @At(value = "INVOKE",
            target = "Lappeng/core/localization/Tooltips;getAmountTooltip(Lappeng/core/localization/ButtonToolTips;Lappeng/api/stacks/AEKey;J)Lnet/minecraft/network/chat/Component;"))
    private Component enhancedcore$infiniteTooltip(ButtonToolTips label, AEKey key, long amount,
                                                      Operation<Component> original) {
        return enhancedcore$infinite(key) ? label.text("∞") : original.call(label, key, amount);
    }

    @Unique
    private boolean enhancedcore$infinite(AEKey key) {
        return CreativeTankStorage.supplies(key)
                && ((CreativeFluidAvailability) ((MEStorageScreen<?>) (Object) this).getMenu()).enhancedcore$hasCreativeFluids();
    }
}
