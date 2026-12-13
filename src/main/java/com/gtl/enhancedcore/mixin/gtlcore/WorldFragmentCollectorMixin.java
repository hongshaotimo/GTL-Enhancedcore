package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gtl.enhancedcore.common.machine.WorldFragmentCollectorMachine;
import it.unimi.dsi.fastutil.ints.Int2LongFunction;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GTLMachines.class, remap = false)
public abstract class WorldFragmentCollectorMixin {
    @Redirect(method = "lambda$static$12", at = @At(value = "NEW", target =
            "(Lcom/gregtechceu/gtceu/api/machine/IMachineBlockEntity;ILit/unimi/dsi/fastutil/ints/Int2LongFunction;[Ljava/lang/Object;)Lcom/gregtechceu/gtceu/api/machine/SimpleTieredMachine;"), require = 1)
    private static SimpleTieredMachine enhancedcore$expandOutput(IMachineBlockEntity holder, int tier,
            Int2LongFunction tankScaling, Object[] args) {
        return new WorldFragmentCollectorMachine(holder, tier, tankScaling);
    }
}
