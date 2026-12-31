package com.gtl.enhancedcore.mixin.machineaudio;

import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitivePumpMachine;
import com.gtl.enhancedcore.common.machine.MachineActivity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PrimitivePumpMachine.class, remap = false)
public abstract class PrimitivePumpAudioMixin implements MachineActivity {
    @Unique @DescSynced private long enhanced$waterUntil;

    @ModifyExpressionValue(method = "produceWater", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/trait/NotifiableFluidTank;handleRecipe(" +
                    "Lcom/gregtechceu/gtceu/api/capability/recipe/IO;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;" +
                    "Ljava/util/List;Ljava/lang/String;Z)Ljava/util/List;"), require = 1, allow = 1)
    private List<?> enhanced$delivered(List<?> remainder) {
        if (remainder == null || remainder.isEmpty())
            enhanced$waterUntil = ((PrimitivePumpMachine) (Object) this).getLevel().getGameTime() + 24;
        return remainder;
    }

    @Override public boolean enhanced$running() {
        return enhanced$waterUntil > ((PrimitivePumpMachine) (Object) this).getLevel().getGameTime();
    }
}
