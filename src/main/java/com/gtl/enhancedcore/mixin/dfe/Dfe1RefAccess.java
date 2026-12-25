package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
@Mixin(targets="com.gtl.enhancedcore.common.recipe.iv.IvNativeEngine$Ref",remap=false)
public interface Dfe1RefAccess {@Accessor("job") IvJob dfe1$job();}
