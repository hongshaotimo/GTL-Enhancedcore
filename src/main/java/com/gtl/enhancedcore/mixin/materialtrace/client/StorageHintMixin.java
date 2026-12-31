package com.gtl.enhancedcore.mixin.materialtrace.client;

import appeng.client.gui.me.common.MEStorageScreen;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MEStorageScreen.class, remap = false)
abstract class StorageHintMixin {
    @ModifyExpressionValue(method = "renderGridInventoryEntryTooltip", at = @At(value = "INVOKE",
            target = "Lappeng/api/client/AEKeyRendering;getTooltip(Lappeng/api/stacks/AEKey;)Ljava/util/List;"), require = 1)
    private List<Component> material$hint(List<Component> original) {
        var lines = new ArrayList<>(original);
        lines.add(MaterialClient.hint());
        return lines;
    }
}
