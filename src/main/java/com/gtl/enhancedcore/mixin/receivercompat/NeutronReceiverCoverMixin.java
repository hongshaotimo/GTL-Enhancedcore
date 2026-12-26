package com.gtl.enhancedcore.mixin.receivercompat;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.compat.wireless.NeutronWirelessSettlement;
import com.hepdd.gtmthings.common.cover.WirelessEnergyReceiveCover;
import net.minecraft.server.level.ServerLevel;
import org.gtlcore.gtlcore.common.machine.multiblock.part.NeutronAcceleratorPartMachine;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Pseudo
@Mixin(targets="com.hepdd.gtmthings.common.cover.WirelessEnergyReceiveCover",priority=1100,remap=false)
abstract class NeutronReceiverCoverMixin {
    @Shadow @Final private int tier;
    @Shadow @Final private int amperage;
    @Inject(method="updateEnergy()V",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void enhancedcore$settleNeutronInput(CallbackInfo ci) {
        var cover=(WirelessEnergyReceiveCover)(Object)this;
        if(cover.getUuid()!=null && cover.coverHolder.getLevel() instanceof ServerLevel level
            && MetaMachine.getMachine(level,cover.coverHolder.getPos()) instanceof NeutronAcceleratorPartMachine machine) {
            NeutronWirelessSettlement.tick(cover,machine,level,tier,amperage);
            ci.cancel();
        }
    }
}