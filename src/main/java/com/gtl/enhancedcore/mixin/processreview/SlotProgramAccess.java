package com.gtl.enhancedcore.mixin.processreview;

import org.gtlcore.gtlcore.integration.ae2.handler.SlotCacheManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Obtain the local program before GTL applies the shared circuit fallback. */
@Mixin(targets="org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase$InternalSlot",remap=false)
public interface SlotProgramAccess {
    @Accessor("cacheManager") SlotCacheManager enhancedcore$localProgramCache();
    @Accessor("virtualItemSupply") it.unimi.dsi.fastutil.objects.ObjectSet<appeng.api.stacks.AEItemKey> enhancedcore$inFlightItems();
    @Accessor("virtualFluidSupply") it.unimi.dsi.fastutil.objects.ObjectSet<appeng.api.stacks.AEFluidKey> enhancedcore$inFlightFluids();
    @Accessor("virtualCircuitConfig") int enhancedcore$inFlightProgram();
}
