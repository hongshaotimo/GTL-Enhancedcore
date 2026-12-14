package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.Arrays;
import java.util.LinkedHashSet;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = Predicates.class, remap = false)
public abstract class GridEnergyHatchPatternMixin {
    // Explicit block predicates and ability-derived predicates share this entry point.
    @ModifyVariable(method = "blocks([Lnet/minecraft/world/level/block/Block;)Lcom/gregtechceu/gtceu/api/pattern/TraceabilityPredicate;",
            at = @At("HEAD"), argsOnly = true, require = 1)
    private static Block[] enhancedcore$allowGridBlocks(Block[] original) {
        if (!GridEnergyHatches.enabled()) return original;
        LinkedHashSet<Block> blocks = null;
        for (Block block : original) {
            var replacement = GridEnergyHatches.replacementBlock(block);
            if (replacement == block) continue;
            if (blocks == null) blocks = new LinkedHashSet<>(Arrays.asList(original));
            blocks.add(replacement);
        }
        return blocks == null ? original : blocks.toArray(Block[]::new);
    }
}
