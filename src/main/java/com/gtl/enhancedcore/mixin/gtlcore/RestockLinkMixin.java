package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.networking.crafting.ICraftingLink;
import appeng.crafting.CraftingLink;
import com.gtl.enhancedcore.common.builder.RestockLinks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=CraftingLink.class,remap=false)
public abstract class RestockLinkMixin {
    @Inject(method={"markDone","cancel"},at=@At("RETURN"),require=2)
    private void desk$finished(CallbackInfo ci) {
        RestockLinks.finished((ICraftingLink)(Object)this);
    }
}
