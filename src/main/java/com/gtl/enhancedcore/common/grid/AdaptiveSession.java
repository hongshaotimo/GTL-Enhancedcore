package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.xingmot.gtmadvancedhatch.api.adaptivenet.*;
import com.xingmot.gtmadvancedhatch.common.data.MachinesConstants;
import com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyTerminal;
import com.xingmot.gtmadvancedhatch.util.AHUtil;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;

/** Per-open LDLib page. Requests contain row indices only. No client-provided owners, coordinates or inventories. */
final class AdaptiveSession {
    private record Row(AdaptiveDirectory.Site site, WeakReference<AdaptivePort> port, int slot, long revision,
                       List<UUID> controllers, CompoundTag display) {}
    private record Plan(int index, String result) {}
    private final AdaptiveNetEnergyTerminal terminal;
    private NetKey source, destination;
    private WeakReference<AdaptiveNetEnergyTerminal> origin, target;
    private final List<Row> rows = new ArrayList<>();
    private List<Plan> plan = List.of();
    private int expires;
    private long terminalRevision, sourceRevision, targetRevision;
    AdaptiveSession(MetaMachine host) { terminal = (AdaptiveNetEnergyTerminal)host; }

    static boolean isTerminal(MetaMachine machine) { return machine instanceof AdaptiveNetEnergyTerminal; }
    private NetKey key() { return new NetKey(AdaptiveConstants.NET_TYPE_ENERGY, terminal.getFrequency(), terminal.getUUID()); }
    boolean open(ServerPlayer player) {
        return GridAccess.session(player, terminal) && key().equals(source) && terminal.bindingRevision() == terminalRevision
                && (MachinesConstants.UUID_ZERO.equals(source.owner()) || GridAccess.member(player, source.owner()));
    }

    CompoundTag refresh(ServerPlayer player) {
        rows.clear();
        plan = List.of();
        source = key();
        terminalRevision = terminal.bindingRevision();
        var view = new CompoundTag();
        if (!open(player)) return error("denied");
        var master = AdaptiveDirectory.master(source);
        origin = new WeakReference<>(master);
        sourceRevision = master == null ? -1 : master.bindingRevision();
        view.putLong("freq", source.freq());
        view.putString("dim", terminal.getServerLevel().dimension().location().toString());
        view.putLong("pos", terminal.getPos().asLong());
        view.putBoolean("master", master != null);
        view.putBoolean("slave", terminal.isSlave());
        if (MachinesConstants.UUID_ZERO.equals(source.owner())) view.putString("ownerType", "public");
        else {
            var api = FTBTeamsAPI.api();
            var team = api.isManagerLoaded() ? api.getManager().getTeamByID(source.owner()) : Optional.<dev.ftb.mods.ftbteams.api.Team>empty();
            view.putString("ownerType", team.filter(t -> !t.isPlayerTeam()).isPresent() ? "team" : "player");
            view.putString("owner", AHUtil.getTeamName(player.level(), source.owner()).getString());
        }
        var display = new ListTag();
        var entries = AdaptiveDirectory.get(player.server).rows(source, player.server);
        for (var entry : entries) {
            var site = entry.site();
            var level = site.level(player.server);
            if (!GridAccess.visible(player, level, site.pos())) continue;
            var tag = entry.data().copy();
            var port = GridAccess.at(level, site.pos()) instanceof AdaptivePort candidate ? candidate : null;
            var list = tag.getList("controllers", Tag.TAG_COMPOUND);
            list.removeIf(item -> !GridAccess.visible(player, level, BlockPos.of(((CompoundTag)item).getLong("pos"))));
            if (port == null && !"removed".equals(tag.getString("state"))) {
                tag.putString("last", tag.getString("state"));
                tag.putString("state", "unloaded");
            }
            tag.putLong("age", Math.max(0, player.server.overworld().getGameTime() - tag.getLong("seen")) / 20);
            tag.putBoolean("online", port != null);
            var row = new Row(site, new WeakReference<>(port), tag.getInt("slot"),
                    port == null ? -1 : port.bindingRevision(), ids(port), tag);
            tag.putInt("index", rows.size());
            tag.putString("lock", inspect(row, player, false));
            rows.add(row);
            display.add(tag);
        }
        view.put("rows", display);
        expires = GridFlow.tick() + 1200;
        return view;
    }

    private static List<UUID> ids(AdaptivePort port) {
        return port == null ? List.of() : GridAccess.controllers((MetaMachine)port).stream()
                .map(GridProfile::of).filter(Objects::nonNull).map(p -> p.identity).toList();
    }

    private static boolean publicOwner(ServerPlayer player, UUID placer) {
        return player.hasPermissions(2) || placer != null && (player.getUUID().equals(placer)
                || GridAccess.member(player, GridFlow.account(placer)));
    }
    private String inspect(Row row, ServerPlayer player, boolean checkTarget) {
        if (!open(player)) return "denied";
        if (source.freq() == 0 || !AdaptiveConstants.NET_TYPE_ENERGY.equals(source.type())) return "mismatch";
        var level = row.site.level(player.server);
        if (level == null || level.getChunkSource().getChunkNow(row.site.pos().getX() >> 4, row.site.pos().getZ() >> 4) == null)
            return "unloaded";
        var actual = GridAccess.at(level, row.site.pos());
        if (!(actual instanceof AdaptivePort port)) return "removed";
        if (port != row.port.get() || port.bindingRevision() != row.revision
                || port.configurationSlot() != row.slot || !ids(port).equals(row.controllers)
                || port.grantedAmount() != row.display.getInt("amount") || port.grantedTier() != row.display.getInt("tier"))
            return "stale";
        if (!source.equals(port.binding())) return "mismatch";
        if (!GridAccess.visible(player, level, row.site.pos())) return "denied";
        if (MachinesConstants.UUID_ZERO.equals(source.owner()) && !publicOwner(player, port.placedBy())) return "readonly";
        for (var m : GridAccess.controllers(actual))
            if (!GridAccess.visible(player, level, m.getPos())) return "denied";
        var from = AdaptiveDirectory.master(source);
        if (from == null) return "offline";
        if (from != origin.get() || from.bindingRevision() != sourceRevision || port.linkedTerminal() != from) return "stale";
        if (!GridAccess.visible(player, from.getServerLevel(), from.getPos())) return "denied";
        if (checkTarget) {
            if (destination == null || destination.freq() == 0 || destination.equals(source)
                    || !source.owner().equals(destination.owner()) || !source.type().equals(destination.type())) return "badTarget";
            var to = AdaptiveDirectory.master(destination);
            if (to == null || to != target.get() || to.bindingRevision() != targetRevision) return "badTarget";
            if (!GridAccess.visible(player, to.getServerLevel(), to.getPos())) return "denied";
        }
        return "";
    }

    CompoundTag preview(ServerPlayer player, long frequency, int[] indices) {
        if (source == null || !open(player) || GridFlow.tick() > expires) return error("stale");
        destination = new NetKey(source.type(), frequency, source.owner());
        var master = AdaptiveDirectory.master(destination);
        target = new WeakReference<>(master);
        targetRevision = master == null ? -1 : master.bindingRevision();
        var scratch = new ArrayList<Plan>();
        var selected = new LinkedHashSet<Integer>();
        for (int index : indices) if (index >= 0 && index < rows.size()) selected.add(index);
        for (int index : selected) scratch.add(new Plan(index, inspect(rows.get(index), player, true)));
        plan = List.copyOf(scratch);
        expires = GridFlow.tick() + 400;
        return result(player, plan, false);
    }

    CompoundTag commit(ServerPlayer player) {
        var requests = plan;
        plan = List.of();
        if (requests.isEmpty() || !open(player) || GridFlow.tick() > expires) return error("stale");
        var done = new ArrayList<Plan>();
        for (var item : requests) {
            var row = rows.get(item.index);
            var state = item.result.isEmpty() ? inspect(row, player, true) : item.result;
            if (state.isEmpty()) state = move(row);
            done.add(new Plan(item.index, state));
        }
        expires = 0;
        return result(player, done, true);
    }

    private String move(Row row) {
        var port = row.port.get();
        if (port == null) return "stale";
        try {
            // Never call a terminal setter. The port clears its cached master before handshaking.
            port.changeFrequency(destination.freq());
            if (port.binding().equals(destination) && port.linkedTerminal() == target.get()
                    && port.linkedTerminal() != null && port.linkedTerminal() == AdaptiveDirectory.master(destination)
                    && ids(port).equals(row.controllers)) {
                AdaptiveDirectory.record(port);
                return "moved";
            }
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger("GTLE/Grid").warn("Rebinding failed at {}", row.site, failure);
        }
        port.changeFrequency(source.freq());
        AdaptiveDirectory.record(port);
        return source.equals(port.binding()) ? "failed" : "rollback";
    }

    private CompoundTag result(ServerPlayer player, List<Plan> items, boolean done) {
        var result = new CompoundTag();
        result.putLong("freq", source.freq());
        result.putLong("to", destination.freq());
        result.putString("phase", done ? "done" : "preview");
        var changes = new ListTag();
        var machines = new HashSet<UUID>();
        int count = 0;
        for (var item : items) {
            var row = rows.get(item.index);
            if (!GridAccess.visible(player, row.site.level(player.server), row.site.pos())) continue;
            var tag = row.display.copy();
            if (done && "moved".equals(item.result)) {
                var port = row.port.get();
                if (port != null) {
                    tag.putInt("tier", port.grantedTier());
                    tag.putInt("amount", port.grantedAmount());
                    tag.putLong("age", 0);
                }
            }
            tag.getList("controllers", Tag.TAG_COMPOUND).removeIf(t -> !GridAccess.visible(player,
                    row.site.level(player.server), BlockPos.of(((CompoundTag)t).getLong("pos"))));
            tag.putString("action", item.result.isEmpty() ? "move" : item.result);
            if (item.result.isEmpty() || "moved".equals(item.result)) {
                count++;
                machines.addAll(row.controllers);
                if (done) tag.putLong("freq", destination.freq());
            }
            changes.add(tag);
        }
        result.putInt("machines", machines.size());
        result.putInt("count", count);
        result.putInt("skip", items.size() - count);
        result.put("rows", changes);
        return result;
    }
    private static CompoundTag error(String key) {
        var tag = new CompoundTag();
        tag.putString("error", key);
        return tag;
    }
}
