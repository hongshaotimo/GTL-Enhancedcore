// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.SeriesUpgradeGate;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"com.gtladd.gtladditions.api.machine.gui.StructureTierPage$TierScreenWidget"},
    remap = false
)
public abstract class SeriesTierPageFeedbackMixin {
    @Shadow
    @Final
    private StructureTierTrait tiers;

    @Inject(
        method = {"handleClientAction"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 1
    )
    private void enhanced$explainRejectedAction(int id, FriendlyByteBuf data, CallbackInfo ci) {
        if (id == 3
            && data.isReadable()
            && SeriesUpgradeGate.owns(this.tiers.getMachine())
            && ((Widget)(Object)this).getGui() != null
            && ((Widget)(Object)this).getGui().entityPlayer instanceof ServerPlayer p) {
            int action = data.getUnsignedByte(data.readerIndex());
            if (action == 2 || action == 3) {
                Component issue = SeriesUpgradeGate.actor(p, (MultiblockControllerMachine)this.tiers.getMachine());
                if (issue != null) {
                    p.sendSystemMessage(issue);
                    ci.cancel();
                }
            }
        }
    }
}
