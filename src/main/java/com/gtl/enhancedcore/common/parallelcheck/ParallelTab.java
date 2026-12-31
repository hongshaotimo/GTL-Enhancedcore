package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelText.*;
import com.gregtechceu.gtceu.api.gui.fancy.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.lowdragmc.lowdraglib.gui.texture.*;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import java.util.List;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Items;

/** Native GT page. The marker on an existing value has no server command attached. */
public record ParallelTab(MetaMachine machine) implements IFancyUIProvider {
    public static final String MARKER = "gtl_enhancedcore:parallel_check";
    @Override public Widget createMainPage(FancyMachineUIWidget root) { return new ParallelPanel(machine); }
    @Override public boolean hasPlayerInventory() { return false; }
    @Override public IGuiTexture getTabIcon() { return new ItemStackTexture(Items.COMPARATOR.getDefaultInstance()); }
    @Override public Component getTitle() { return tr("title"); }

    public static void attach(TabsWidget tabs, IFancyUIProvider provider) {
        if (provider instanceof MetaMachine m && m instanceof IRecipeLogicMachine)
            tabs.attachSubTab(new ParallelTab(m));
    }

    public static void decorate(MetaMachine m, List<Component> rows) {
        try {
            for (int i = 0; i < rows.size(); i++) {
                var line = rows.get(i);
                if (!(line.getContents() instanceof TranslatableContents t)
                        || !t.getKey().equals("gtceu.multiblock.parallel")
                        && !t.getKey().equals("gtl_enhancedcore.parallel.current")) continue;
                var s = ParallelSignals.find(m);
                if (s != null && s.mode == ParallelDecision.Mode.ORDINARY && m.getLevel() instanceof net.minecraft.server.level.ServerLevel l)
                    OrdinaryParallel.sample(s, l.getServer().getTickCount());
                Component info = s == null || s.actual < 0 ? tr("enter") : s.paused ? tr("paused_hint") :
                        s.count == 0 ? tr("idle_hint") : s.running == 0 ? tr("waiting_hint") : tr("actual_hint", number(s.wideActual, s.actual));
                var style = line.getStyle();
                var old = style.getHoverEvent();
                var extra = old == null ? null : old.getValue(HoverEvent.Action.SHOW_TEXT);
                var help = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        extra == null ? info : extra.copy().append("\n").append(info));
                if (style.getClickEvent() != null || style.getInsertion() != null || old != null && extra == null) {
                    rows.set(i, line.copy().append(Component.literal("  ≡").withStyle(a -> a.withInsertion(MARKER)
                            .withHoverEvent(help).withColor(net.minecraft.ChatFormatting.AQUA))));
                } else {
                    rows.set(i, line.copy().setStyle(style.withInsertion(MARKER).withHoverEvent(help)));
                }
                return;
            }
        } catch (RuntimeException ex) { ParallelSignals.errors++; }
    }
}
