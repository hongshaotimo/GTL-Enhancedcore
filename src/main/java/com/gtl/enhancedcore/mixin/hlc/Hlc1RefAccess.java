package com.gtl.enhancedcore.mixin.hlc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
@Mixin(targets="com.gtl.enhancedcore.common.recipe.iv.IvRecipeLogic$Ref",remap=false)
public interface Hlc1RefAccess {@Accessor("job") IvJob hlc1$job();}
