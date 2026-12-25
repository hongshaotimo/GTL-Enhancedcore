package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.GateShell;
import com.gtladd.gtladditions.common.machine.multiblock.controller.mutable.DoorOfCreate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.gtladd.gtladditions.common.modify.MultiBlockModify", remap = false)
public abstract class DoorOfCreatePassageMixin {
    @Shadow @Final private static ResourceKey<Level> createDimension;

    // ADD's progress-5 pit remains the item converter, including its normal particle burst.
    @ModifyArg(method = "doorOfCreateOnWorking$lambda$2", index = 0, require = 1, allow = 1,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/server/level/ServerLevel;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private static Class<?> enhanced$pitContents(Class<?> original) {
        return GateShell.enabled() ? ItemEntity.class : original;
    }

    // GT calls onWorking after consuming this tick's inputs. A visual hold alone grants no passage.
    @Inject(method = "doorOfCreateOnWorking$lambda$2", at = @At("RETURN"), require = 1)
    private static void enhanced$enterGate(IRecipeLogicMachine machine, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() || !(machine instanceof DoorOfCreate door)
                || !(door.getLevel() instanceof ServerLevel level) || !GateShell.enabled()) return;
        for (var gate : DraconicVolumes.of(level).gates()) {
            if (gate.machine == door) {
                gate.onWorking(level, createDimension);
                return;
            }
        }
    }
}
