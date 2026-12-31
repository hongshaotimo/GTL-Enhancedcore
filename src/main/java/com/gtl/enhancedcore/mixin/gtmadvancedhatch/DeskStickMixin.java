package com.gtl.enhancedcore.mixin.gtmadvancedhatch;

import com.gtl.enhancedcore.common.builddesk.AdaptivePlacement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A deliberate null suppresses the native offhand-first fallback for an unbound placement. */
@Pseudo
@Mixin(targets="com.xingmot.gtmadvancedhatch.api.NetDataStickHelper",remap=false)
public abstract class DeskStickMixin {
    @Inject(method="findBound", at=@At("HEAD"), cancellable=true, require=1)
    private static void desk$stick(Player p, CallbackInfoReturnable<ItemStack> ci) {
        AdaptivePlacement.choose(p,ci::setReturnValue);
    }
}
