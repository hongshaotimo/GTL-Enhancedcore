package com.gtl.enhancedcore.mixin.processreview;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.*;

@Mixin(value=MEPatternBufferPartMachine.class,remap=false)
public interface BufferSortAccess {
    @Accessor("maxPatternCount") int enhancedcore$usableSlots();
    @Accessor("cacheRecipe") boolean[] enhancedcore$recipeCached();
    @Accessor("recipeMultipleCacheMap") Int2ReferenceMap<ObjectSet<GTRecipe>> enhancedcore$recipeCache();
    @Invoker("reCalculateCatalystItemMap") void enhancedcore$itemsChanged(int slot);
    @Invoker("reCalculateCatalystFluidMap") void enhancedcore$fluidsChanged(int slot);
}
