package com.gtl.enhancedcore.mixin.mc;

import com.gtl.enhancedcore.common.machine.NanoForgeProgression;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class NanoForgeLegacyPlacementMixin {
    @Inject(method="place",at=@At("HEAD"),cancellable=true,require=1)
    private void enhanced$nanoNoFormerControllerPlacement(BlockPlaceContext ctx,CallbackInfoReturnable<InteractionResult> ret) {
        var id=ForgeRegistries.BLOCKS.getKey(((BlockItem)(Object)this).getBlock());
        if (id!=null && NanoForgeProgression.isLegacy(id.toString())) ret.setReturnValue(InteractionResult.FAIL);
    }
}
