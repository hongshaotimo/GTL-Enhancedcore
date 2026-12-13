package com.gtl.enhancedcore.common.builder;

import appeng.api.networking.IGridNode;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeNetworkRuntime;
import org.gtlcore.gtlcore.integration.ae2.wireless.WirelessAeSavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

import static com.gtl.enhancedcore.common.builder.BuilderMenu.text;

/** Use the binding tool's frequencies and access rules, without linking the builder's local cable to a remote grid. */
final class BuilderWireless {
    private BuilderWireless() {}

    static boolean accessible(ServerPlayer player, UUID id) { return WirelessAeNetworkRuntime.canAccessNetwork(player, id); }

    // Call only after the frequency has been checked for this player. Never load either end of the bridge.
    static IGridNode bridge(ServerPlayer player, UUID id) {
        var core = WirelessAeNetworkRuntime.getLoadedCore(player.serverLevel().getServer(), id);
        if (core == null || !core.getLevel().hasChunkAt(core.getBlockPos().relative(core.getConnectionSide()))) return null;
        var node = WirelessAeNetworkRuntime.findBridgeNode(core);
        return node != null && node.isActive() && node.isOnline() ? node : null;
    }

    static String name(ServerPlayer player, UUID id) {
        String name = WirelessAeSavedData.get(player.serverLevel().getServer()).getNetworkName(id);
        return label(id, name);
    }

    private static String label(UUID id, String name) {
        return name == null || name.isBlank() ? WirelessAeNetworkRuntime.shortFrequency(id) : name;
    }

    // Enumerate on opening, paging, or refreshing the picker only, not during menu ticks.
    static BuilderWire.Networks page(ServerPlayer player, int menu, int requested, UUID bound) {
        var list = new ArrayList<>(WirelessAeNetworkRuntime.getAccessibleNetworkInfo(player));
        list.sort(Comparator.comparing((WirelessAeSavedData.NetworkInfo n) -> label(n.frequency(), n.name()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WirelessAeSavedData.NetworkInfo::frequency));
        int pages = Math.max(1, Math.ceilDiv(list.size(), BuilderMenu.ROWS));
        int page = Math.clamp(requested, 0, pages - 1), first = page * BuilderMenu.ROWS;
        var entries = new ArrayList<BuilderWire.NetworkChoice>();
        for (int i = first; i < Math.min(list.size(), first + BuilderMenu.ROWS); i++) {
            var info = list.get(i);
            var id = info.frequency(); var pos = info.core();
            String location = pos == null ? "" : pos.dimension().location() + "  " + pos.pos().toShortString();
            entries.add(new BuilderWire.NetworkChoice(id, label(id, info.name()), location, bridge(player, id) != null));
        }
        Component selection = bound == null ? text("me.none") : accessible(player, bound)
                ? Component.literal(name(player, bound)) : text("me.unavailable");
        return new BuilderWire.Networks(menu, page, pages, bound, selection, entries);
    }
}
