package com.gtl.enhancedcore.mixin.jeiguess.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.maixr.suggest.ItemNameIndex", remap = false)
public abstract class ItemNameIndexMixin {
    @Shadow @Final private static Map<String, Item> BY_NAME;

    @WrapOperation(method = "addOne", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ljava/util/List;contains(Ljava/lang/Object;)Z"), require = 1)
    private static boolean enhanced$nameAlreadyIndexed(List<?> names, Object name, Operation<Boolean> original) {
        return BY_NAME.containsKey(name);
    }
}
