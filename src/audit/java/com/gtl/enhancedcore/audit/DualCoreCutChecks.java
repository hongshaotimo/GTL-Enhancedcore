package com.gtl.enhancedcore.audit;

import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.common.patterncut.PatternCutPaste;
import com.gtl.enhancedcore.common.patterncut.PatternCutService;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Called only in the isolated fresh world, after filling all 72 enabled slots and before adding inputs. */
final class DualCoreCutChecks {
    private DualCoreCutChecks() {}

    static void check(MEPatternBufferPartMachine normal, ServerPlayer player) throws Exception {
        var inventory = normal.getPatternInventory();
        int usable = PatternBufferAccess.usableSlots(normal);
        require(usable == 72 && inventory.getSlots() > usable, "expected spare hidden slots");
        var original = new ItemStack[usable];
        for (int i = 0; i < usable; i++) {
            original[i] = inventory.getStackInSlot(i);
            require(!original[i].isEmpty(), "visible slot empty " + i);
        }
        var hidden = inventory.getStackInSlot(usable);
        require(hidden.isEmpty() && !PatternBufferAccess.hasPendingOutputs(normal), "unexpected stock");
        var routes = normal.getAvailablePatterns();
        var records = PatternCutService.store(player).list();
        var hand = InteractionHand.MAIN_HAND;
        var previous = player.getItemInHand(hand);
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var entry = new CompoundTag();
        entry.put("pattern", original[usable - 1].save(new CompoundTag()));
        var list = new ListTag();
        list.add(entry);
        var payload = new CompoundTag();
        payload.put("patterns", list);
        var snapshot = payload.copy();
        try {
            noCapacity(PatternCutPaste.prepare(normal, payload));
            require(inventory.getStackInSlot(usable).isEmpty(), "paste leaked into hidden slot");
            player.setItemInHand(hand, new ItemStack(ForgeRegistries.ITEMS.getValue(
                    new ResourceLocation("gtlcore", "me_pattern_buffer_cut"))));
            normal.getBuffer().put(iron, 1L);
            var busy = PatternCutService.cut(player, hand, normal);
            require(PatternCutService.text("busy").equals(busy.message())
                    && normal.getBuffer().getLong(iron) == 1L, "cut ignored pending output");
            normal.getBuffer().removeLong(iron);

            // Use silent storage setters to model a capacity reduction without publishing temporary routes.
            inventory.setStackInSlot(usable - 1, ItemStack.EMPTY);
            require(PatternCutPaste.prepare(normal, payload).ready(), "last enabled slot inaccessible");
            noCapacity(PatternCutPaste.prepare(normal, List.of(payload, payload.copy())));
            require(inventory.getStackInSlot(usable - 1).isEmpty() && payload.equals(snapshot),
                    "failed group changed the source or target");
            inventory.setStackInSlot(usable, original[usable - 1]);
            for (int i = 0; i < usable - 1; i++) inventory.setStackInSlot(i, ItemStack.EMPTY);
            var empty = PatternCutService.cut(player, hand, normal);
            require(PatternCutService.text("no_data").equals(empty.message()), "hidden-only cut accepted");
            require(ItemStack.matches(inventory.getStackInSlot(usable), original[usable - 1])
                    && records.equals(PatternCutService.store(player).list()), "hidden pattern or index changed");
        } finally {
            player.setItemInHand(hand, previous);
            normal.getBuffer().removeLong(iron);
            inventory.setStackInSlot(usable, hidden);
            for (int i = 0; i < usable; i++) inventory.setStackInSlot(i, original[i]);
        }
        require(routes.equals(normal.getAvailablePatterns()), "cut checks changed published routes");
    }

    private static void noCapacity(PatternCutPaste.Plan plan) {
        require(!plan.ready() && "gtl_enhancedcore.pattern_cut.no_capacity".equals(plan.reason()),
                "reserved slots accepted as paste capacity");
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
