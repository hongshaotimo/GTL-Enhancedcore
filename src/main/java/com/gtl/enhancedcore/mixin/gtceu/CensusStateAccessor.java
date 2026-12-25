package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Seed only a private diagnostic state after native update; no change to native world matchers. */
@Mixin(value=MultiblockState.class,remap=false)
public interface CensusStateAccessor {
 @Accessor("blockState") void enhanced$censusBlock(BlockState state);
}
