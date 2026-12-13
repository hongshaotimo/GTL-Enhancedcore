package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.structure.DraconicCaptureServer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class DraconicCaptureMovementMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    // The second serverLevel() is on the main thread, after vanilla's packet validity check.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/server/level/ServerPlayer;serverLevel()Lnet/minecraft/server/level/ServerLevel;"),
            cancellable = true)
    private void enhancedcore$followSingularity(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (DraconicCaptureServer.controlsMovement(player)) {
            clientIsFloating = false;
            ci.cancel();
        }
    }
}
