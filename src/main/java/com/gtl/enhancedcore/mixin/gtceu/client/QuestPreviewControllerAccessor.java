package com.gtl.enhancedcore.mixin.gtceu.client;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Client-side state normally supplied by GT's block entity sync. Used only on private quest replicas. */
@Mixin(value = MultiblockControllerMachine.class, remap = false)
public interface QuestPreviewControllerAccessor {
    @Accessor("isFormed")
    void enhancedcore$setPreviewFormed(boolean formed);

    @Accessor("partPositions")
    void enhancedcore$setPreviewParts(BlockPos[] positions);
}
