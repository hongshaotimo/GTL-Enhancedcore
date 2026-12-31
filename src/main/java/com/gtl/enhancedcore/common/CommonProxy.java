package com.gtl.enhancedcore.common;

import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.network.GTLEnhancedcoreNetworkHandler;
import com.gtl.enhancedcore.integration.avaritia.FlightStateConcurrency;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Common-side lifecycle wiring, without client classes or unused AE grid indexes.
 */
public final class CommonProxy {

    private CommonProxy() {}

    public static void register(IEventBus bus) {
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            GTLEnhancedcoreNetworkHandler.init();
            com.gtl.enhancedcore.common.builder.BuilderWire.register();
            com.gtl.enhancedcore.network.RemoteProviderPackets.register();
            com.gtl.enhancedcore.common.world.plotinfo.PlotWorldInfoNetwork.register();
            com.gtl.enhancedcore.common.structure.GateNet.register();
            com.gtl.enhancedcore.common.structure.ThroneNet.register();
            com.gtl.enhancedcore.common.structure.ShellBridge.register();
            com.gtl.enhancedcore.common.world.personalplot.PersonalPlotNetwork.register();
            com.gtl.enhancedcore.common.world.campus.CampusTeleportNetwork.register();
            com.gtl.enhancedcore.common.assembly.AssemblyManagerNetwork.register();
            com.gtl.enhancedcore.common.assembly.AssemblyMirrorNetwork.register();
            com.gtl.enhancedcore.common.patterncut.PatternCutNetwork.register();
            com.gtl.enhancedcore.common.processreview.ReviewNetwork.register();
            AstralFlightNetwork.register();
            FlightStateConcurrency.install();
        }));
    }
}
