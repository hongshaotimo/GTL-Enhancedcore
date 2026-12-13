package com.gtl.enhancedcore.mixin.worldedit;

import com.google.common.collect.ImmutableCollection;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Table;
import com.gtl.enhancedcore.integration.worldedit.PackedBlockStateTransitions;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.sk89q.worldedit.world.block.BlockState", remap = false)
public abstract class BlockStateTransitionsMixin implements PackedBlockStateTransitions.IndexedState {
    @Unique private PackedBlockStateTransitions.Layout enhancedcore$layout;
    @Unique private int enhancedcore$stateIndex;

    @Override
    public void enhancedcore$setTransitionIndex(PackedBlockStateTransitions.Layout layout, int index) {
        enhancedcore$layout = layout;
        enhancedcore$stateIndex = index;
    }

    @WrapOperation(method = "generateStateMap", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/ImmutableMap;values()Lcom/google/common/collect/ImmutableCollection;"),
            require = 1)
    private static ImmutableCollection<?> enhancedcore$packTransitions(ImmutableMap<Map<?, ?>, ?> states,
                                                                         Operation<ImmutableCollection<?>> original) {
        // This iteration is only for populate(). Keep the original canonical map and the watchdog tick.
        return PackedBlockStateTransitions.install(states) ? ImmutableList.of() : original.call(states);
    }

    @WrapOperation(method = "with(Lcom/sk89q/worldedit/registry/state/Property;Ljava/lang/Object;)Lcom/sk89q/worldedit/world/block/BlockState;",
            at = @At(value = "INVOKE", target = "Lcom/google/common/collect/Table;get(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
            require = 1)
    private Object enhancedcore$lookupTransition(Table<?, ?, ?> states, Object property, Object value,
                                                 Operation<Object> original) {
        return enhancedcore$layout == null ? original.call(states, property, value)
                : enhancedcore$layout.transition(enhancedcore$stateIndex, property, value);
    }
}
