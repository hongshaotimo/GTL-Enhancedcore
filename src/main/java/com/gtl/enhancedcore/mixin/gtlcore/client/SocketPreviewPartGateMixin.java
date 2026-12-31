package com.gtl.enhancedcore.mixin.gtlcore.client;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.client.socketpreview.PartItems;
import org.gtlcore.gtlcore.client.socketpreview.SocketPreview;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
/** GTLCore's native reflective list contains only GT and GTLCore abilities, not addon-defined parts. */
@Mixin(value = SocketPreview.class, remap = false)
public abstract class SocketPreviewPartGateMixin {
    @Unique private static final Map<MachineDefinition, Boolean> enhanced$externalParts = new IdentityHashMap<>();
    @Redirect(method = "tickUnsafe", at = @At(value = "INVOKE",
        target = "Lorg/gtlcore/gtlcore/client/socketpreview/PartItems;partMachine(Lnet/minecraft/world/item/ItemStack;)Lcom/gregtechceu/gtceu/api/item/MetaMachineItem;"), require = 2, allow = 2)
    private static MetaMachineItem enhanced$registeredPart(ItemStack stack) {
        var item = PartItems.partMachine(stack);
        if (item == null) return null;
        if (PartItems.isRegisteredPart(stack)) return item;
        return enhanced$externalParts.computeIfAbsent(item.getDefinition(), definition -> {
            var holder = definition.getBlockEntityType().create(BlockPos.ZERO, definition.defaultBlockState());
            return holder instanceof IMachineBlockEntity gt && gt.getMetaMachine() instanceof MultiblockPartMachine;
        }) ? item : null;
    }
}