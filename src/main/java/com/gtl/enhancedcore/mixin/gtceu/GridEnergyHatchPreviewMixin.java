package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = MultiblockShapeInfo.ShapeInfoBuilder.class, remap = false)
public abstract class GridEnergyHatchPreviewMixin {
    @ModifyVariable(method = "where(CLnet/minecraft/world/level/block/state/BlockState;)Lcom/gregtechceu/gtceu/api/pattern/MultiblockShapeInfo$ShapeInfoBuilder;",
            at = @At("HEAD"), argsOnly = true, require = 1)
    private BlockState enhancedcore$gridPreview(BlockState state) {
        if (!(state.getBlock() instanceof IMachineBlock machine)) return state;
        var replacement = GridEnergyHatches.replacement(machine.getDefinition().getId().toString());
        if (replacement == null || !GridEnergyHatches.enabled()) return state;
        var grid = GTRegistries.MACHINES.get(replacement);
        var target = grid.defaultBlockState();
        for (var property : state.getProperties()) target = copyProperty(state, target, property);
        return target;
    }

    private static <T extends Comparable<T>> BlockState copyProperty(BlockState source, BlockState target,
            net.minecraft.world.level.block.state.properties.Property<T> property) {
        return target.hasProperty(property) ? target.setValue(property, source.getValue(property)) : target;
    }
}
