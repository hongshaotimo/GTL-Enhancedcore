package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gtl.enhancedcore.common.performance.TerminalKit;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvNativeHatches;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.gregtechceu.gtceu.api.machine.multiblock.PartAbility.*;

/** Ghost entries belong to the terminal. Only registry IDs, desired totals and layout are portable. */
final class TerminalLoadout {
    static final int PAGE = 18, SIZE = 8 * PAGE, LIMIT = 1024;
    private static final String KEY = "EnhancedTerminalPorts";
    record Entry(Block block, int count) {}
    final Entry[] slots = new Entry[SIZE];
    boolean paused, singleInput;

    static Block part(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        var block = item.getBlock();
        return block.asItem() == item && valid(block) ? block : null;
    }

    // Do not restrict this list to a controller, voltage tier or a fixed set of known abilities.
    private static boolean valid(Block block) {
        return block instanceof IMachineBlock machine
                && !(machine.getDefinition() instanceof MultiblockMachineDefinition)
                && block.asItem() instanceof BlockItem && !HatchCatalog.retired(block);
    }

    TerminalLoadout(ItemStack tool) {
        var tag = tool.getTagElement(KEY);
        if (tag == null) return;
        paused = tag.getBoolean("Paused");
        singleInput = tag.getBoolean("SingleInput");
        var list = tag.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(SIZE, list.size()); i++) {
            var row = list.getCompound(i);
            var id = ResourceLocation.tryParse(row.getString("Block"));
            if (id != null) edit(row.getInt("Slot"), ForgeRegistries.BLOCKS.getValue(id), row.getInt("Count"));
        }
    }

    void save(ItemStack tool) {
        var tag = new CompoundTag();
        var entries = new ListTag();
        for (int i = 0; i < SIZE; i++) {
            var entry = slots[i];
            if (entry == null) continue;
            var row = new CompoundTag();
            row.putInt("Slot", i);
            row.putString("Block", HatchCatalog.id(entry.block));
            row.putInt("Count", entry.count);
            entries.add(row);
        }
        tag.put("Slots", entries);
        tag.putBoolean("Paused", paused);
        tag.putBoolean("SingleInput", singleInput);
        tool.getOrCreateTag().put(KEY, tag);
    }

    int total() {
        int total = 0;
        for (var e : slots) if (e != null) total += e.count;
        return total;
    }

    int find(Block block) {
        for (int i = 0; i < SIZE; i++) if (slots[i] != null && slots[i].block == block) return i;
        return -1;
    }

    boolean edit(int index, Block block, int change) {
        if (index < 0 || index >= SIZE || !valid(block) || change == 0 || change < -LIMIT || change > LIMIT)
            return false;
        int old = find(block);
        if (old >= 0) index = old;
        else if (change < 0 || slots[index] != null) return false;
        int count = Math.min(LIMIT, (old < 0 ? 0 : slots[index].count) + change);
        slots[index] = count <= 0 ? null : new Entry(block, count);
        return true;
    }

    private static boolean input(Block b) {
        return INPUT_ENERGY.isApplicable(b) || SUBSTATION_INPUT_ENERGY.isApplicable(b)
                || INPUT_LASER.isApplicable(b);
    }

    // A network hatch has no fixed voltage until its actual grant is known. Never infer one from its name.
    private static int fixedTier(Block b) {
        return AdaptivePlacement.slot(b)<0 && b instanceof IMachineBlock machine ? machine.getDefinition().getTier() : -1;
    }

    /** Reconcile this terminal's favorites against one actual controller. Never change the stored list. */
    Map<Block,Integer> fit(HatchPlan plan, TerminalKit kit) {
        plan.clear(true);
        var skipped = new LinkedHashMap<Block,Integer>();
        boolean exclusive = IvBuffers.targetController(plan.geo.controller);
        boolean installedIO = plan.held.keySet().stream().anyMatch(b ->
                !HatchCatalog.isolated(b) && IvNativeHatches.materials(b));
        boolean isolated = exclusive && !installedIO && (plan.held.keySet().stream().anyMatch(HatchCatalog::isolated)
                || plan.catalog.types.keySet().stream().anyMatch(b ->
                HatchCatalog.isolated(b) && find(b) >= 0 && plan.offers(b)));
        boolean thread = plan.held.keySet().stream().anyMatch(HatchCatalog::thread);
        int installedPower = 0, highest = -1;
        for (var e : plan.held.entrySet()) if (input(e.getKey())) {
            installedPower += e.getValue();
            highest = Math.max(highest,fixedTier(e.getKey()));
        }
        Entry power = null;
        int rank = -1;
        for (var e : slots) {
            if (e == null) continue;
            Block b = e.block;
            int held = plan.held.getOrDefault(b,0);
            if (!plan.offers(b) || exclusive && (HatchCatalog.isolated(b) ? installedIO
                    : isolated && IvNativeHatches.materials(b))) {
                if (e.count > held) skipped.put(b,e.count-held);
                continue;
            }
            if (input(b) && !singleInput) {
                // Match the highest fitted tier first. Within a tie use the player's slot order.
                int tier = fixedTier(b);
                boolean same = highest>=0 && highest==tier;
                int priority = (same ? 4 : 0) + (held>0 ? 2 : 0);
                if (priority+1 > rank && kit.count(new ItemStack(b),1)>0) priority++;
                if (priority>rank) {
                    if (power!=null) {
                        int rest=power.count-plan.held.getOrDefault(power.block,0);
                        if (rest>0) skipped.put(power.block,rest);
                    }
                    power = e;
                    rank = priority;
                } else if (e.count > held) skipped.put(b,e.count-held);
                continue;
            }
            int target = e.count;
            if (HatchCatalog.thread(b)) {
                target = thread ? held : 1;
                thread = true;
                if (e.count > target) skipped.put(b,e.count-target);
            }
            if (target > held) plan.wanted.put(b,target);
        }
        if (power != null) {
            Block b = power.block;
            int held = plan.held.getOrDefault(b,0);
            int add = Math.max(0,power.count-installedPower);
            int tier = fixedTier(b);
            if (installedPower==0 || highest>=0 && tier>highest) add = Math.max(add,2);
            else if (installedPower==1 && (tier<0 || highest<0 || tier==highest)) add = Math.max(add,1);
            // If the optional second unit is unavailable, keep a legal single-input build possible.
            if (add>0 && power.count==1) {
                int stock = kit.count(new ItemStack(b),add);
                if (stock>0 || installedPower>0) add = stock;
            }
            if (add > 0) plan.wanted.put(b,held+add);
        }
        plan.fit(skipped);
        return skipped;
    }
}
