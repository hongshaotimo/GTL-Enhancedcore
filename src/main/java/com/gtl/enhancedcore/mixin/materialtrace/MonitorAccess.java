package com.gtl.enhancedcore.mixin.materialtrace;

import org.gtlcore.gtlcore.integration.ae2.throughput.ThroughputMonitorTerminalMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = ThroughputMonitorTerminalMenu.class, remap = false)
public interface MonitorAccess {
    @Invoker(value = "hasDataSource", remap = false) boolean material$hasSource();
}
