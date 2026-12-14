package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.crafting.CraftingLink;
import appeng.me.service.CraftingService;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.TransfiniteComputationArrayMachine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Includes standalone hosts in GTLCore's existing submit, tick, insert and status paths. */
@Mixin(value = CraftingService.class, priority = 900, remap = false)
public abstract class OverlimitCraftingServiceMixin {
    @Shadow @Final private IGrid grid;
    @Shadow private boolean updateList;
    @Shadow public abstract void addLink(CraftingLink link);

    @Unique
    private Set<TransfiniteComputationArrayMachine> enhancedcore$transfiniteHosts() {
        // Rebound in postApply, after GTLCore has merged the field into CraftingService.
        throw new AssertionError("Missing GTLCore Transfinite host binding");
    }

    @Unique
    private void enhancedcore$addOverlimitHosts() {
        for (var host : grid.getMachines(OverlimitCraftingStorageMachine.class)) {
            if (!enhancedcore$transfiniteHosts().add(host)) continue;
            host.forEachActiveCpu(cpu -> {
                if (cpu.getCraftingLogic().getLastLink() instanceof CraftingLink link) addLink(link);
            });
        }
    }

    @Inject(method = "addNode", at = @At("TAIL"))
    private void enhancedcore$onOverlimitNodeAdded(IGridNode node, CompoundTag saved, CallbackInfo ci) {
        if (node.getOwner() instanceof OverlimitCraftingStorageMachine) updateList = true;
    }

    @Inject(method = "removeNode", at = @At("TAIL"))
    private void enhancedcore$onOverlimitNodeRemoved(IGridNode node, CallbackInfo ci) {
        if (node.getOwner() instanceof OverlimitCraftingStorageMachine host) {
            enhancedcore$transfiniteHosts().remove(host);
            updateList = true;
        }
    }
}
