package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingStatusMenu;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.*;

/** Real AE processing patterns and chest pushes. Only the downstream processor is a fixture. */
final class OrderTraceSeedChecks {
    private static final AEItemKey BLOCK = AEItemKey.of(Items.DIAMOND_BLOCK);
    private static final AEItemKey GEM = AEItemKey.of(Items.DIAMOND);
    static volatile int stage;
    static int due, opened, blockCount, gemCount;
    static UUID preview, scheduled, order;

    static void server(ServerPlayer p) {
        if (ticks < 65 || ticks < due) return;
        var grid = storage.getGrid();
        var inventory = grid.getStorageService().getInventory();
        var actor = IActionSource.ofPlayer(p);
        switch (stage) {
            case 0 -> {
                require(MenuOpener.open(CraftConfirmMenu.TYPE, p, MenuLocators.forPart(terminal)), "confirmation");
                require(((CraftConfirmMenu)p.containerMenu).planJob(GEM, 8, CalculationStrategy.REPORT_MISSING_ITEMS), "first plan");
                stage = 1;
            }
            case 2 -> {
                require(inventory.insert(BLOCK, 1, Actionable.MODULATE, actor) == 1, "seed insert");
                record("supplied one block through ME inventory");
                stage = 3;
                due = ticks + 30;
            }
            case 3 -> {
                require(((CraftConfirmMenu)p.containerMenu).planJob(GEM, 8, CalculationStrategy.REPORT_MISSING_ITEMS), "replan");
                stage = 4;
            }
            case 5 -> {
                if (grid.getCraftingService().getCpus().stream().noneMatch(c -> c.isBusy())) return;
                require(MenuOpener.open(CraftingStatusMenu.TYPE, p, MenuLocators.forPart(terminal)), "watch live order");
                stage = 6;
                due = ticks + 35;
            }
            case 6 -> {
                var chest = (Container)p.serverLevel().getBlockEntity(POS.north(2));
                for (int i = 0; i < chest.getContainerSize(); i++) {
                    var stack = chest.getItem(i);
                    if (stack.isEmpty()) continue;
                    int n = stack.getCount();
                    var key = AEItemKey.of(stack);
                    require(key.equals(GEM) || key.equals(BLOCK), "actual pattern input");
                    chest.removeItemNoUpdate(i);
                    boolean split = key.equals(BLOCK);
                    int amount = split ? n * 2 : n;
                    var output = split ? GEM : BLOCK;
                    require(inventory.insert(output, amount, Actionable.MODULATE, actor) == amount, "return");
                    if (split) blockCount += n;
                    else gemCount += n;
                    record("chest received " + key + " x" + n + " fixture returned " + output + " x" + amount);
                }
                if (grid.getCraftingService().getCpus().stream().noneMatch(c -> c.isBusy())) {
                    record("complete injected blocks=1 processed blocks=" + blockCount + " gems=" + gemCount +
                            " stored gems=" + stock.get(GEM) + " blocks=" + stock.get(BLOCK));
                    require(gemCount > 0 && blockCount > 0 && stock.getOrDefault(GEM, 0L) >= 8, "round trip");
                    stage = 7;
                }
                due = ticks + 6;
            }
        }
        if (ticks % 80 == 0) record("seed stage=" + stage + " menu=" + p.containerMenu.getClass().getSimpleName());
    }

    @OnlyIn(Dist.CLIENT)
    static void client(Minecraft mc) {
        if (!(mc.screen instanceof com.gtl.enhancedcore.client.ordertrace.TracePanel.Host) || view(mc) == null) return;
        var v = view(mc);
        if (stage == 1 && GEM.equals(v.product()) && v.severity() == BLOCKED && ++frames >= 8) {
            inspect(mc);
            require(v.issues().getFirst().reason().getString().equals(text("seed").getString()), "seed missing");
            if (frames == 8) { preview = v.order(); entry(mc); }
            if (frames == 14) {
                shot(mc, "missing");
                escape(mc);
                frames = 0; stage = 2;
            }
        } else if (stage == 4 && GEM.equals(v.product()) && !v.order().equals(preview)
                && v.severity() == RING && ++frames >= 8) {
            if (frames == 8) {
                inspect(mc);
                require(v.count() == 0, "runnable is not a fault");
                scheduled = v.order();
                entry(mc);
            }
            if (frames == 14) {
                shot(mc, "ready");
                escape(mc);
                ((CraftConfirmMenu)mc.player.containerMenu).startJob();
                frames = 0; stage = 5;
            }
        } else if (stage == 6 && mc.player.containerMenu instanceof CraftingStatusMenu && GEM.equals(v.product())) {
            if (order == null) {
                inspect(mc);
                require(!preview.equals(v.order()) && !v.order().equals(scheduled), "order is not plan ID");
                order = v.order();
            }
            require(v.order().equals(order) && v.severity() == RING && v.count() == 0, "no false blocking");
            if (++opened == 10) shot(mc, "running");
        } else if (stage == 7 && !v.cpus().values().stream().anyMatch(s -> s.order().equals(order)) && ++frames == 12) {
            require(opened >= 10 && order != null, "observed running");
            record("PASS same patterns: missing -> restocked -> runnable -> submitted -> delivered; observed ticks=" + opened);
            done = true;
        }
    }
}
