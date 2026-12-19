package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.SectionUpdateBudget;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientboundSectionBlocksUpdatePacket.class)
abstract class SectionUpdateCountMixin {
    @Shadow @Final private short[] positions;

    @Inject(method = "runUpdates", at = @At("HEAD"), require = 1)
    private void enhanced$countBulkBlocks(CallbackInfo ci) {
        SectionUpdateBudget.record(positions.length);
    }
}
