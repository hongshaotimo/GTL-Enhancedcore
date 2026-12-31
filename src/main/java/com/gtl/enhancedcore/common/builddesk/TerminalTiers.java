package com.gtl.enhancedcore.common.builddesk;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.common.block.BlockMap;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

import static com.gtl.enhancedcore.common.builddesk.TerminalMenu.Box;

/** GTL's four selector tabs. Row indices always refer to the native block arrays. */
final class TerminalTiers {
    static final String[] TYPES = {"coil","sc","sepm","cal"};
    static final int ROWS = 4;
    static final Box PREV = new Box(131,76,14,13), NEXT = new Box(176,76,14,13);
    static Box tab(int i) { return new Box(10+i%2*92,34+i/2*20,88,18); }
    static Box row(int i) { return new Box(10,93+i*21,180,20); }

    private final BiPredicate<String,Integer> selected;
    private final BiConsumer<String,Integer> choose;
    final int[] current = new int[TYPES.length];
    int type, page;

    TerminalTiers(ItemStack tool, BiPredicate<String,Integer> selected, BiConsumer<String,Integer> choose) {
        this.selected = selected;
        this.choose = choose;
        for (int t=0;t<TYPES.length;t++) {
            current[t] = -1;
            Block[] blocks = blocks(t);
            for (int i=0;i<blocks.length;i++) {
                if (selected.test(TYPES[t],i)) { current[t] = i; break; }
            }
            if (tool.hasTag() && TYPES[t].equals(tool.getTag().getString("blocks"))) open(t);
        }
    }

    Block[] blocks(int t) {
        var entry = BlockMap.tierBlockMap.get(TYPES[t]);
        return entry == null ? new Block[0] : entry.get();
    }

    void open(int t) { type = t; page = Math.max(0,current[t])/ROWS; }
    int pages() { return Math.max(1,(blocks(type).length+ROWS-1)/ROWS); }
    void turn(int delta) { page = Math.floorMod(page+delta,pages()); }

    boolean valid(int t, int i) { return t>=0 && t<TYPES.length && i>=0 && i<blocks(t).length; }

    boolean select(int t, int i) {
        if (!valid(t,i)) return false;
        choose.accept(TYPES[t],i);
        if (!selected.test(TYPES[t],i)) return false;
        current[t] = i;
        return true;
    }
}
