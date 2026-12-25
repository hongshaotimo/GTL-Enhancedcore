package com.gtl.enhancedcore.mixin.ftbquests;

import com.gtl.enhancedcore.integration.ftbquests.QuestRelay;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ftb.mods.ftbquests.quest.reward.ItemReward;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ItemReward.class, remap = false)
public abstract class RelayRewardMixin {
    @WrapOperation(method = "claim", at = @At(value = "INVOKE",
            target = "Ldev/architectury/hooks/item/ItemStackHooks;giveItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;)V"),
            require = 1, remap = false)
    private void enhanced$deliver(ServerPlayer player, ItemStack reward, Operation<Void> original) {
        QuestRelay.deposit(player, reward);
        if (!reward.isEmpty()) original.call(player, reward);
    }
}
