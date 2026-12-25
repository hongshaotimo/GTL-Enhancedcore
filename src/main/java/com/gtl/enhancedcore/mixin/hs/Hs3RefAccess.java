package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
@Mixin(targets="com.gtl.enhancedcore.common.recipe.iv.IvNativeEngine$Ref",remap=false)
public interface Hs3RefAccess {@Accessor("job") IvJob hs3$job();}
