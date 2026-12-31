package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** One receiver packet reserves EU before acceptance, then refunds the unaccepted part, including on failure. */
@Mixin(targets = "com.gtl.enhancedcore.compat.wireless.NeutronWirelessSettlement", remap = false)
public abstract class NeutronRefundMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/hepdd/gtmthings/api/misc/WirelessEnergyManager;addEUToGlobalEnergyMap(Ljava/util/UUID;JLcom/gregtechceu/gtceu/api/machine/MetaMachine;)Z"),
            require = 3, allow = 3)
    private static boolean enhanced$receipt(UUID owner, long signed, MetaMachine port, Operation<Boolean> transfer,
            @Share("gridReceipt") LocalRef<GridFlow.Receipt> ticket) {
        if (signed < 0) {
            var receipt = new GridFlow.Receipt();
            ticket.set(receipt);
            return receipt.pay(() -> transfer.call(owner, signed, port));
        }
        if (ticket.get() == null || signed == 0) return transfer.call(owner, signed, port);
        return ticket.get().refund(() -> transfer.call(owner, signed, port));
    }
}
