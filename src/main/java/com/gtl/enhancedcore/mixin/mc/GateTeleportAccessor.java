package com.gtl.enhancedcore.mixin.mc;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A server teleport breaks the movement segment, even after the client acknowledges it. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface GateTeleportAccessor {
    @Accessor("awaitingTeleport")
    int enhanced$teleportSequence();
}
