package com.gtl.enhancedcore.mixin;

import com.gtl.enhancedcore.common.item.AstralFlightController;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class AstralFlightMovementMixin {
    @Shadow public ServerPlayer player;
    @Shadow private int receivedMovePacketCount;
    @Shadow private int knownMovePacketCount;
    @Shadow private double lastGoodX;
    @Shadow private double lastGoodY;
    @Shadow private double lastGoodZ;

    @ModifyConstant(method = "handleMovePlayer(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V",
            constant = @Constant(floatValue = 100F))
    private float gtl_enhancedcore$flightSpeedLimit(float vanillaLimit, ServerboundMovePlayerPacket packet) {
        float singleStepLimit = AstralFlightController.movementLimit(player, vanillaLimit);
        if (singleStepLimit == vanillaLimit) return vanillaLimit;

        int packets = receivedMovePacketCount - knownMovePacketCount;
        if (packets <= 1) return singleStepLimit;

        double dx = packet.getX(player.getX()) - lastGoodX;
        double dy = packet.getY(player.getY()) - lastGoodY;
        double dz = packet.getZ(player.getZ()) - lastGoodZ;
        if (dx * dx + dy * dy + dz * dz > singleStepLimit) return vanillaLimit;

        // Vanilla compares cumulative distance squared and multiplies the limit by its own packet count.
        int budget = Math.min(packets, 8);
        int vanillaCount = packets <= 5 ? packets : 1;
        return singleStepLimit * budget * budget / vanillaCount;
    }
}
