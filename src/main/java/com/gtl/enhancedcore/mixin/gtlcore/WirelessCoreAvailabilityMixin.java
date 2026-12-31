package com.gtl.enhancedcore.mixin.gtlcore;

import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeSavedData;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessNetworkBindingToolItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import java.util.UUID;

/** The tool's failed lookup covers both unloaded chunks and permanently missing networks. */
@Mixin(value = WirelessNetworkBindingToolItem.class, remap = false)
public abstract class WirelessCoreAvailabilityMixin {
    @ModifyConstant(method = "bindTo",
            constant = @Constant(stringValue = "message.gtlcore.wireless_target.missing_core"), require = 1)
    private static String enhancedcore$unloadedCore(String missing, ServerPlayer player,
            WirelessAeSavedData.MemberKey target, UUID frequency, boolean replace) {
        var server = player.server;
        var core = WirelessAeSavedData.get(server).getCore(frequency);
        if (core == null) return missing;
        var level = server.getLevel(core.dimension());
        return level == null || !level.isLoaded(core.pos())
                ? "message.gtl_enhancedcore.wireless_target.core_unloaded" : missing;
    }
}
