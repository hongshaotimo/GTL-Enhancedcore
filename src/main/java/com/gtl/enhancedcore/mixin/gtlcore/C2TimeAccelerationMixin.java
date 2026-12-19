package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gtl.enhancedcore.common.item.WirelessTimeAcceleration;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.util.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.gtlcore.gtlcore.integration.kjs.events.C2Tools", remap = false)
public abstract class C2TimeAccelerationMixin {
    @Inject(method = "twist(Lnet/minecraft/server/level/ServerPlayer;Ldev/latvian/mods/kubejs/item/ItemClickedEventJS;Z)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$twist(ServerPlayer player, @Coerce Object event, boolean wireless, CallbackInfo ci) {
        if (!wireless && !player.isCreative()) return;
        ci.cancel();
        if (player instanceof FakePlayer || !player.isSteppingCarefully()) return;
        var hit = player.pick(5.0, 1.0F, false);
        var logic = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? GTCapabilityHelper.getRecipeLogic(player.level(), block.getBlockPos(), null) : null;
        if (wireless) {
            // A miss also stops a previously locked target. The toggle owns the first charge.
            WirelessTimeAcceleration.toggle(player, logic);
        } else if (logic != null && logic.isWorking()) {
            logic.setProgress(Math.max(logic.getProgress(), logic.getDuration() - 20));
        }
    }
}
