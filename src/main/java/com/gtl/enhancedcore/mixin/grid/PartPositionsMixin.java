package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gtl.enhancedcore.common.grid.GridAccess;
import java.util.Set;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.grid.GridFlow;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;

@Mixin(value = MultiblockPartMachine.class, remap = false)
public abstract class PartPositionsMixin implements GridAccess.Positions {
    @Shadow @Final protected Set<BlockPos> controllerPositions;
    @Inject(method = {"addedToController", "removedFromController"}, at = @At("RETURN"))
    private void enhanced$relationshipChanged(CallbackInfo ci) {
        GridFlow.partChanged((MultiblockPartMachine)(Object)this);
    }
    @Override public Set<BlockPos> enhanced$controllers() { return Set.copyOf(controllerPositions); }
}
