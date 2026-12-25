package com.gtl.enhancedcore.mixin.feedback;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.*;import com.gregtechceu.gtceu.api.recipe.logic.*;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeMatchContext;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.At;import org.spongepowered.asm.mixin.injection.Redirect;
/** Only MABS's checked upstream modifier, and only during an isolated order simulation. */
@Mixin(targets="org.gtlcore.gtlcore.common.data.machines.MultiBlockMachineA",remap=false)
public abstract class MabsIvRecipeTypeMixin{
 @Redirect(method="lambda$static$52",at=@At(value="INVOKE",target="Lcom/gregtechceu/gtceu/api/machine/multiblock/CoilWorkableElectricMultiblockMachine;getRecipeType()Lcom/gregtechceu/gtceu/api/recipe/GTRecipeType;"))
 private static GTRecipeType enhanced$mabsOrderType(CoilWorkableElectricMultiblockMachine machine,MetaMachine owner,GTRecipe recipe,OCParams args,OCResult result){
  return IvNativeMatchContext.forMachine(machine)!=null?recipe.recipeType:machine.getRecipeType();
 }
}