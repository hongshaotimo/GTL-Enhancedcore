package com.gtl.enhancedcore.mixin.ordertrace;

import appeng.api.networking.IManagedGridNode;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = PatternProviderLogic.class, remap = false)
public interface ProviderAccess {
    @Accessor("host") PatternProviderLogicHost trace$host();
    @Accessor("mainNode") IManagedGridNode trace$node();
}
