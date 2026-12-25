package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeLogic;
import com.gtl.enhancedcore.common.ujf.Ujf2Site;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=IvRecipeLogic.class,remap=false)
public abstract class Ujf2IvPaidMixin{
 @Shadow private boolean advancedThisTick;
 @Inject(method="serverTick",at=@At("RETURN"))private void ujf2$nativeAdvance(CallbackInfo ci){if(advancedThisTick)Ujf2Site.paid(((IvRecipeLogic)(Object)this).getMachine());}
}