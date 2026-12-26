package com.gtl.enhancedcore.compat.wireless;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import com.hepdd.gtmthings.common.cover.WirelessEnergyReceiveCover;
import net.minecraft.server.level.ServerLevel;
import org.gtlcore.gtlcore.common.machine.multiblock.part.NeutronAcceleratorPartMachine;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NeutronWirelessSettlement {
    private NeutronWirelessSettlement(){}
    private static final AtomicBoolean WARNED=new AtomicBoolean();
    public static void tick(WirelessEnergyReceiveCover cover,NeutronAcceleratorPartMachine machine,ServerLevel level,int tier,int amperage) {
        UUID owner=cover.getUuid();
        var side=cover.attachedSide;
        if(owner==null || !level.getServer().isSameThread() || !machine.isWorkingEnabled()
            || side!=machine.getFrontFacing() || machine.getCoverContainer().getCoverAtSide(side)!=cover
            || tier<0 || tier>=GTValues.V.length || tier>machine.getTier() || amperage<1)return;
        IEnergyContainer input=GTCapabilityHelper.getEnergyContainer(level,machine.getPos(),side);
        long packet=GTValues.V[tier];
        if(input==null || !input.inputsEnergy(side) || packet<=0 || input.getInputVoltage()<packet || input.getInputAmperage()<1)return;
        long before=input.getEnergyStored();
        if(input.getEnergyCapacity()-before<packet)return;
        // Original input handles the shared per-tick amp budget: a different physical source
        // may already have used it. Reserve at most the accelerator's native one packet.
        if(!WirelessEnergyManager.addEUToGlobalEnergyMap(owner,-packet,machine))return;
        long amps=-1;
        try { amps=input.acceptEnergyFromNetwork(side,packet,1); }
        finally {
            long delta=input.getEnergyStored()-before;
            long used=Math.max(0,Math.min(delta,packet));
            if((amps!=0 && amps!=1 || amps*packet!=delta) && WARNED.compareAndSet(false,true))
                LoggerFactory.getLogger("GTL-Enhancedcore/WirelessNeutron").warn("Receiver returned {} A with stored delta {} for {} EU packet; settling actual buffer delta",amps,delta,packet);
            long refund=packet-used;
            if(refund!=0 && !WirelessEnergyManager.addEUToGlobalEnergyMap(owner,refund,machine))
                throw new IllegalStateException("Cannot refund an already-reserved neutron receiver packet");
        }
    }
}