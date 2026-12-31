package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=ParallelHatchPartMachine.class,remap=false)
public interface DeskParallelAccessor {
    @Accessor("maxParallel") int desk$maxParallel();
}
