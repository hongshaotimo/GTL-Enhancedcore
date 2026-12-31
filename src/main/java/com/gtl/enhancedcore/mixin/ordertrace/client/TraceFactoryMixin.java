package com.gtl.enhancedcore.mixin.ordertrace.client;

import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.ordertrace.TraceClient;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MachineUIFactory.class, remap = false)
abstract class TraceFactoryMixin {
    @Inject(method = "readHolderFromSyncData(Lnet/minecraft/network/FriendlyByteBuf;)Lcom/gregtechceu/gtceu/api/machine/MetaMachine;",
            at = @At("RETURN"), require = 1)
    private void trace$source(FriendlyByteBuf buf, CallbackInfoReturnable<MetaMachine> cir) {
        TraceClient.prepareSource(cir.getReturnValue());
    }
}
