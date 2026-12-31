package com.gtl.enhancedcore.common.performance;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import java.util.*;

/** Keep the ordinary terminal's lookup and last-moment debit, plus a read-only inventory quotation. */
public final class TerminalKit {
    private final TerminalBuildMaterials materials;
    private final ServerPlayer player;
    private final boolean creative;
    private final IGrid grid;

    public TerminalKit(ServerPlayer player, TerminalBuildPatternAccessor pattern, AutoBuildSetting setting) {
        this.player = player;
        creative = player.isCreative();
        materials = new TerminalBuildMaterials(pattern,player,setting);
        grid = creative ? null : materials.grid();
    }
    public boolean current() { return player.isCreative()==creative && (creative || grid==materials.grid()); }
    public String source() { return creative?"creative":grid==null?"inventory":"me_first"; }

    public int count(ItemStack stack,int limit) {
        if (creative) return limit;
        int total=grid==null?0:(int)grid.getStorageService().getInventory().extract(AEItemKey.of(stack),limit,
                Actionable.SIMULATE,IActionSource.ofPlayer(player));
        if (total>=limit) return limit;
        Set<IItemHandler> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        total+=count(player.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null),stack,limit-total,seen);
        if (total<limit) for (var handler: TerminalBuildPatternAccessor.enhanced$curios(player))
            total+=count(handler,stack,limit-total,seen);
        return total;
    }
    private int count(IItemHandler handler,ItemStack wanted,int limit,Set<IItemHandler> seen) {
        if (handler==null || limit<=0 || seen.size()>=128 || !seen.add(handler)) return 0;
        int total=0;
        for (int i=0;i<handler.getSlots() && total<limit;i++) {
            var item=handler.getStackInSlot(i);
            if (item.isEmpty()) continue;
            if (ItemStack.isSameItemSameTags(wanted,item)) {
                var found=handler.extractItem(i,limit-total,true);
                if (ItemStack.isSameItemSameTags(found,wanted)) total+=Math.min(found.getCount(),limit-total);
            } else total+=count(item.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null),wanted,limit-total,seen);
        }
        return total;
    }
    public boolean pay(ItemStack stack) {
        if (!current()) return false;
        if (creative) return true;
        var choice=materials.find(List.of(stack));
        return choice!=null && choice.fluid()==null && ItemStack.isSameItemSameTags(stack,choice.stack())
                && choice.pay().getAsBoolean();
    }
    public void giveBack(ItemStack item) {
        if (creative || item.isEmpty()) return;
        if (grid!=null && current()) {
            long accepted=grid.getStorageService().getInventory().insert(AEItemKey.of(item),item.getCount(),
                    Actionable.MODULATE,IActionSource.ofPlayer(player));
            item.shrink((int)accepted);
        }
        if (!item.isEmpty() && !player.getInventory().add(item)) player.drop(item,false);
    }
}
