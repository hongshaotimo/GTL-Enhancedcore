package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.implementations.menuobjects.ItemMenuHost;
import appeng.api.networking.*;
import appeng.api.networking.security.IActionHost;
import appeng.api.util.DimensionalBlockPos;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.*;
import appeng.parts.AEBasePart;
import appeng.util.Platform;
import com.gtl.enhancedcore.common.grid.GridAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.integration.ae2.throughput.ThroughputMonitorTerminalMenu;

/** A menu grants access only while it is current. Background watches recheck the physical endpoint. */
final class MaterialRoute {
    final int slot;
    final long generation;
    final WeakReference<IGrid> grid;
    private final WeakReference<IGridNode> node;
    private final WeakReference<Object> terminal;
    private MaterialRoute(int slot, IGridNode node, Object host) {
        this.slot = slot;
        this.node = new WeakReference<>(node);
        terminal = new WeakReference<>(host);
        grid = new WeakReference<>(node.getGrid());
        generation = MaterialTracker.generation(node.getGrid());
    }
    private static boolean player(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && p.connection != null;
    }
    static boolean menuType(ServerPlayer p) {
        return p.containerMenu instanceof MEStorageMenu || p.containerMenu instanceof ThroughputMonitorTerminalMenu
                || p.containerMenu instanceof CraftingCPUMenu || p.containerMenu instanceof CraftConfirmMenu;
    }
    private static boolean usable(ServerPlayer p, IGridNode n) {
        return n != null && n.isActive() && n.getGrid() != null && !n.getGrid().isEmpty()
                && MaterialOrders.allowed(p, n.getOwner());
    }
    static MaterialRoute menu(ServerPlayer p) {
        if (!player(p) || !menuType(p) || !(p.containerMenu instanceof AEBaseMenu ae) || ae.getPlayer() != p
                || !ae.isValidMenu() || !ae.stillValid(p) || ae instanceof MEStorageMenu me && !me.isPowered()) return null;
        if (ae instanceof ThroughputMonitorTerminalMenu monitor
                && !((com.gtl.enhancedcore.mixin.materialtrace.MonitorAccess)(Object)monitor).material$hasSource()) return null;
        var host = ae.getTarget();
        var n = host instanceof IActionHost action ? action.getActionableNode()
                : ae instanceof MEStorageMenu storage ? storage.getNetworkNode() : null;
        if (!usable(p, n)) return null;
        if (ae instanceof MEStorageMenu storage) {
            // AE initializes networkNode only for stationary terminals. Portable terminals power themselves.
            if (host instanceof WirelessTerminalMenuHost wireless) {
                if (wireless.getInventory() != n.getGrid().getStorageService().getInventory()) return null;
            } else if (storage.getNetworkNode() != n) return null;
        }
        if (host instanceof AEBasePart part && (part.getHost() == null || part.getHost().getPart(part.getSide()) != part)) return null;
        int slot = host instanceof ItemMenuHost item && item.getSlot() != null ? item.getSlot() : -1;
        if (!(host instanceof ItemMenuHost) && !MaterialOrders.allowed(p, host)) return null;
        return new MaterialRoute(slot, n, host);
    }
    static MaterialRoute wireless(ServerPlayer p, int slot) {
        if (!player(p) || slot < 0 || slot >= p.getInventory().getContainerSize()) return null;
        var stack = p.getInventory().getItem(slot);
        if (!(stack.getItem() instanceof WirelessTerminalItem terminal)) return null;
        // Some wireless extensions initialize terminal tags in their getters. Never write to the player's item.
        stack = stack.copy();
        var at = terminal.getLinkedPosition(stack);
        if (at == null) return null;
        var level = p.server.getLevel(at.dimension());
        var pos = at.pos();
        if (level == null || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || !GridAccess.visible(p, level, pos) || !Platform.hasPermissions(new DimensionalBlockPos(level, pos), p)
                || !terminal.hasPower(p, .5, stack)) return null;
        var grid = terminal.getLinkedGrid(stack, p.serverLevel(), p);
        if (grid == null) return null;
        if (!(terminal.getMenuHost(p, slot, stack, null) instanceof WirelessTerminalMenuHost host)) return null;
        var n = host.getActionableNode();
        return usable(p, n) && n.getGrid() == grid ? new MaterialRoute(slot, n, terminal) : null;
    }
    static List<MaterialRoute> options(ServerPlayer p) {
        var routes = new ArrayList<MaterialRoute>();
        if (menuType(p)) {
            var menu = menu(p);
            if (menu != null) routes.add(menu);
        } else {
            var seen = Collections.newSetFromMap(new IdentityHashMap<IGrid,Boolean>());
            for (int i = 0; i < p.getInventory().getContainerSize() && routes.size() < 12; i++) {
                var route = wireless(p, i);
                if (route != null && seen.add(route.grid.get())) routes.add(route);
            }
        }
        return routes;
    }
    boolean same(MaterialRoute route) {
        return route != null && generation != 0 && generation == route.generation && grid.get() != null && grid.get() == route.grid.get();
    }
    boolean valid(ServerPlayer p, boolean background) {
        if (!player(p) || generation != MaterialTracker.generation(grid.get())) return false;
        if (!background && menuType(p)) return same(menu(p));
        if (slot >= 0) return same(wireless(p, slot));
        if (!background) return false;
        var n = node.get();
        var host = terminal.get();
        if (!(host instanceof IActionHost h) || !usable(p, n) || h.getActionableNode() != n || n.getGrid() != grid.get()
                || !MaterialOrders.visible(p, host)) return false;
        if (host instanceof AEBasePart part) {
            if (part.getHost() == null || part.getHost().getPart(part.getSide()) != part) return false;
            return p.distanceToSqr(part.getBlockEntity().getBlockPos().getCenter()) <= 64;
        }
        return host instanceof net.minecraft.world.level.block.entity.BlockEntity be
                && p.distanceToSqr(be.getBlockPos().getCenter()) <= 64;
    }
}
