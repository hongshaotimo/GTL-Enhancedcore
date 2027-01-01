// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.machine.AddThreadMutableMachine.AddThreadRecipeLogic;

public final class AdvancedNeutronActivatorMutableMachine extends AddThreadMutableMachine {
    public AdvancedNeutronActivatorMutableMachine(IMachineBlockEntity holder, Object... args) {
        super(holder, "advanced_neutron_activator", args);
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new AdvancedNeutronActivatorMutableMachine.NeutronRecipeLogic(this);
    }

    static final class NeutronRecipeLogic extends AddThreadRecipeLogic {
        NeutronRecipeLogic(AdvancedNeutronActivatorMutableMachine owner) {
            super(owner);
        }

        @Override
        protected long getRecipeEut(GTRecipe recipe) {
            return recipe.data.contains("evt", 99) ? Math.max(0L, (long)recipe.data.getInt("evt")) * 2000L : super.getRecipeEut(recipe);
        }
    }
}
