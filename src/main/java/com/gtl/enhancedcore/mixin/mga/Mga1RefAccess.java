package com.gtl.enhancedcore.mixin.mga;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
@Mixin(targets="com.gtl.enhancedcore.common.recipe.iv.IvNativeEngine$Ref",remap=false)
public interface Mga1RefAccess {@Accessor("job") IvJob mga1$job();}
