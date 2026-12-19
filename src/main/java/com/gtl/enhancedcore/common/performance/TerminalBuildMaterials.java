package com.gtl.enhancedcore.common.performance;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

/** One candidate, one live debit after Forge approval. Never reserve slots, storage or fluids over ticks. */
final class TerminalBuildMaterials {
    record Choice(ItemStack stack, Fluid fluid, BooleanSupplier pay) {}

    private final TerminalBuildPatternAccessor pattern;
    private final ServerPlayer player;
    private final AutoBuildSetting setting;
    private final IActionSource actor;

    TerminalBuildMaterials(TerminalBuildPatternAccessor pattern, ServerPlayer player, AutoBuildSetting setting) {
        this.pattern = pattern;
        this.player = player;
        this.setting = setting;
        actor = IActionSource.ofPlayer(player);
    }

    private IGrid grid() {
        if (!setting.isAeMode()) return null;
        var level = player.serverLevel();
        var bound = setting.getBoundAE();
        // Never let the upstream lookup request an unloaded bound chunk; wireless is its usual fallback.
        if (bound != null && bound.dimension().equals(level.dimension()) && !TerminalBuildJob.loaded(level, bound.pos())) bound = null;
        return pattern.enhanced$grid(level, player, bound);
    }

    Choice find(List<ItemStack> options) {
        if (options.isEmpty()) return null;
        IGrid grid = grid();
        for (var option : options) {
            if (option.isEmpty()) continue;
            Fluid fluid = pattern.enhanced$fluid(option);
            if (grid != null) {
                AEKey key = fluid == null ? AEItemKey.of(option) : AEFluidKey.of(fluid);
                int amount = fluid == null ? 1 : 1000;
                if (grid.getStorageService().getInventory().extract(key, amount, Actionable.SIMULATE, actor) == amount) {
                    return new Choice(option, fluid, () -> debitGrid(grid, key, amount));
                }
            }
            if (fluid != null) {
                if (player.isCreative()) return new Choice(option, fluid, player::isCreative);
                if (fluid(fluid, false)) return new Choice(option, fluid, () -> fluid(fluid, true));
                continue;
            }
            // Preserve upstream inventory / nested-container / Curios priority and exact NBT.
            var found = AdvancedBlockPattern.foundItem(player, List.of(option), ignored -> true);
            ItemStack stack = found.getA();
            if (stack == null || stack.isEmpty()) continue;
            if (player.isCreative()) return new Choice(stack, null, player::isCreative);
            if (found.getB() != null && matches(stack, found.getB().extractItem(found.getC(), 1, true))) {
                return new Choice(stack, null, () -> debitItem(stack));
            }
        }
        return null;
    }

    private boolean debitGrid(IGrid expected, AEKey key, int amount) {
        if (grid() != expected) return false;
        var inventory = expected.getStorageService().getInventory();
        if (inventory.extract(key, amount, Actionable.SIMULATE, actor) != amount) return false;
        long paid = inventory.extract(key, amount, Actionable.MODULATE, actor);
        if (paid == amount) return true;
        if (paid > 0 && inventory.insert(key, paid, Actionable.MODULATE, actor) != paid) {
            throw new IllegalStateException("ME provider rejected return of partial terminal payment: " + paid + " " + key);
        }
        return false;
    }

    private static boolean matches(ItemStack wanted, ItemStack payment) {
        return payment.getCount() == 1 && ItemStack.isSameItemSameTags(wanted, payment);
    }

    private boolean debitItem(ItemStack wanted) {
        // A place event can move the original container or swap its contents.
        var found = AdvancedBlockPattern.foundItem(player, List.of(wanted), ignored -> true);
        var handler = found.getB();
        int slot = found.getC();
        if (handler == null || !matches(wanted, handler.extractItem(slot, 1, true))) return false;
        ItemStack taken = handler.extractItem(slot, 1, false);
        if (matches(wanted, taken)) return true;
        giveBack(handler, slot, taken);
        return false;
    }

    private void giveBack(IItemHandler handler, int slot, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack rest = handler.insertItem(slot, stack, false);
        if (!rest.isEmpty() && !player.getInventory().add(rest)) player.drop(rest, false);
    }

    private boolean fluid(Fluid fluid, boolean execute) {
        var request = new FluidStack(fluid, 1000);
        Set<IItemHandler> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (drain(player.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null), request, execute, seen)) return true;
        for (var curio : TerminalBuildPatternAccessor.enhanced$curios(player)) {
            if (drain(curio, request, execute, seen)) return true;
        }
        return false;
    }

    // The native recursive helper eagerly drains before place. Keep its search order but
    // withdraw just one container after approval, then restore the actual returned container.
    private boolean drain(IItemHandler handler, FluidStack request, boolean execute, Set<IItemHandler> seen) {
        if (handler == null || !seen.add(handler)) return false;
        for (int i = 0; i < handler.getSlots(); i++) {
            var stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            var tank = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
            if (tank != null && tank.drain(request, FluidAction.SIMULATE).isFluidStackIdentical(request)
                    && matches(stack, handler.extractItem(i, 1, true))) {
                if (!execute) return true;
                ItemStack expected = stack.copyWithCount(1);
                ItemStack taken = handler.extractItem(i, 1, false);
                if (!matches(expected, taken)) {
                    giveBack(handler, i, taken);
                    return false;
                }
                var source = taken.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
                if (source == null || !source.drain(request, FluidAction.SIMULATE).isFluidStackIdentical(request)) {
                    giveBack(handler, i, taken);
                    return false;
                }
                var paid = source.drain(request, FluidAction.EXECUTE);
                boolean complete = paid.isFluidStackIdentical(request);
                if (!complete && !paid.isEmpty()) source.fill(paid, FluidAction.EXECUTE);
                giveBack(handler, i, source.getContainer());
                return complete;
            }
            if (drain(stack.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null), request, execute, seen)) return true;
        }
        return false;
    }
}
