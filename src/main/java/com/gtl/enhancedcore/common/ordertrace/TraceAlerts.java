package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.*;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.crafting.CraftingCPUMenu;
import appeng.parts.AEBasePart;
import com.gtl.enhancedcore.mixin.ordertrace.ConfirmAccess;
import com.gtl.enhancedcore.mixin.ordertrace.LinkAccess;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.MissingCraftingPlan;

/** Optional, one-shot owner alerts. Only an exact server-side confirmation with a live
 * terminal qualifies. The message carries no source, item, position or menu capability. */
public final class TraceAlerts {
    private TraceAlerts() {}
    private static final ArrayDeque<Watch> WATCHES = new ArrayDeque<>();
    private static final Map<ServerPlayer, Long> LAST = new WeakHashMap<>();
    private static final class Watch {
        final WeakReference<ServerPlayer> player;
        final WeakReference<IGrid> grid;
        final WeakReference<IActionHost> host;
        final WeakReference<ICraftingLink> link;
        final WeakReference<ICraftingCPU> cpu;
        long next;
        boolean warned;
        int blocked, healthy;
        Watch(ServerPlayer p, IGrid grid, IActionHost host, ICraftingLink link, ICraftingCPU cpu) {
            player = new WeakReference<>(p);
            this.grid = new WeakReference<>(grid);
            this.host = new WeakReference<>(host);
            this.link = new WeakReference<>(link);
            this.cpu = new WeakReference<>(cpu);
        }

        boolean sample(long now) {
            var p = player.get();
            var g = grid.get();
            var source = host.get();
            var active = link.get();
            if (p == null || p.isRemoved() || !p.isAlive() || p.isSpectator() || g == null || source == null
                    || active == null || active.isDone() || active.isCanceled()) return false;
            if (!TraceTarget.present(p, TraceTarget.entity(source))) return false;
            if (source instanceof AEBasePart part && (part.getHost() == null
                    || part.getHost().getPart(part.getSide()) != part)) return false;
            var node = source.getActionableNode();
            if (node == null || !node.isActive() || node.getGrid() != g) return false;
            var status = TraceCpu.read(0, cpu.get(), g);
            if (status == null || status.link() != active) return false;
            var order = DispatchBook.order(active);
            if (status.suspended() || order.partial || order.branches.size() > 32
                    || order.plan != null && order.plan.steps.size() > 128) return true;
            var report = new TraceDiagnosis(p, g);
            report.active(status);
            if (report.partial) return true;
            int severity = 0;
            for (var issue : report.items.values()) severity = Math.max(severity, issue.severity());
            if (severity == TraceView.BLOCKED) {
                healthy = 0;
                if (!warned && ++blocked >= 2) {
                    warned = true;
                    if (p.containerMenu instanceof CraftingCPUMenu || p.containerMenu instanceof CraftConfirmMenu
                            || TraceSessions.remote(p) || now < LAST.getOrDefault(p, -200L) + 120) return true;
                    LAST.put(p, now);
                    TraceNetwork.notice(p);
                }
            } else {
                blocked = 0;
                if (severity < TraceView.CHECK && ++healthy >= 2) warned = false;
            }
            return true;
        }
    }

    public static void confirm(IGrid grid, ICraftingLink link, ICraftingPlan plan, IActionSource source,
                               ICraftingRequester requester) {
        try {
            if (requester != null || !(link instanceof LinkAccess access) || !link.isStandalone()
                    || access.trace$cpu() == null || !(source.player().orElse(null) instanceof ServerPlayer p)
                    || !(p.containerMenu instanceof CraftConfirmMenu menu) || !menu.isValidMenu()
                    || !(menu.getTarget() instanceof IActionHost host) || TraceTarget.entity(host) == null
                    || menu.getPlayer() != p) return;
            var shown = ((ConfirmAccess)menu).trace$plan();
            if (shown == null || shown != (plan instanceof MissingCraftingPlan missing ? missing.delegate() : plan)) return;
            if (WATCHES.size() >= 256) WATCHES.removeFirst();
            WATCHES.addLast(new Watch(p, grid, host, link, access.trace$cpu()));
        } catch (RuntimeException ex) { DispatchBook.degraded(ex); }
    }

    static void tick(long now) {
        // No world scan and no background worker. At most two small subscribed orders per tick.
        for (int n = Math.min(2, WATCHES.size()); n > 0; --n) {
            var w = WATCHES.removeFirst();
            try {
                if (now < w.next) { WATCHES.addLast(w); continue; }
                w.next = now + 20;
                if (w.sample(now)) WATCHES.addLast(w);
            } catch (RuntimeException ex) { DispatchBook.degraded(ex); }
        }
    }

    static void logout(ServerPlayer p) {
        WATCHES.removeIf(w -> w.player.get() == null || w.player.get() == p);
        LAST.remove(p);
    }
    static void clear() { WATCHES.clear(); LAST.clear(); }
}
