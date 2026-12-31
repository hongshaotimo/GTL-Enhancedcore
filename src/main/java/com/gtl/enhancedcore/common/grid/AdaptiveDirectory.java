package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.xingmot.gtmadvancedhatch.api.adaptivenet.*;
import com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyTerminal;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** A world-local directory of observed bindings, independent of the loaded-endpoint counter. */
final class AdaptiveDirectory extends SavedData {
    record Site(ResourceLocation dimension, BlockPos pos) {
        static Site of(AdaptivePort port) {
            return new Site(port.getServerLevel().dimension().location(), port.getBlockPos().immutable());
        }
        ServerLevel level(MinecraftServer server) {
            return server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        }
    }
    record Entry(Site site, NetKey key, CompoundTag data) {}
    private final Map<Site, Entry> sites = new HashMap<>();
    private final Map<NetKey, Set<Site>> byKey = new HashMap<>();

    static AdaptiveDirectory get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(AdaptiveDirectory::load,
                AdaptiveDirectory::new, "gtle_adaptive_ports");
    }

    static void record(AdaptivePort port) {
        var level = port.getServerLevel();
        if (level == null || !GridFlow.serverThread() || port.isEndpointRemoved()) return;
        var dir = get(level.getServer());
        var site = Site.of(port);
        var key = port.binding();
        if (key.freq() == 0 || key.owner() == null) {
            dir.remove(site);
            return;
        }
        var machine = (MetaMachine)port;
        var data = new CompoundTag();
        data.putString("dim", site.dimension.toString());
        data.putLong("pos", site.pos.asLong());
        data.putLong("freq", key.freq());
        data.putString("type", machine.getDefinition().getDescriptionId());
        data.putInt("slot", port.configurationSlot());
        data.putInt("tier", port.grantedTier());
        data.putInt("amount", port.grantedAmount());
        data.putLong("seen", level.getServer().overworld().getGameTime());
        var controllers = new ListTag();
        for (var c : GridAccess.controllers(machine)) {
            var ref = new CompoundTag();
            ref.putLong("pos", c.getPos().asLong());
            ref.putString("type", c.getDefinition().getDescriptionId());
            ref.putString("name", GridInsights.customName(c));
            controllers.add(ref);
        }
        data.put("controllers", controllers);
        var terminal = master(key);
        String state;
        if (terminal == null) state = "offline";
        else if (port.linkedTerminal() != terminal) state = "mismatch";
        else if (port.configurationSlot() == 5 && terminal.getNetThreadInventory().storage.getStackInSlot(0).getCount() != 64)
            state = "short";
        else if (port.grantedAmount() <= 0) state = "unset";
        else if (controllers.isEmpty()) state = "unformed";
        else state = "effective";
        data.putString("state", state);
        dir.put(new Entry(site, key, data));
    }

    static void unload(AdaptivePort port) {
        var level = port.getServerLevel();
        if (level == null || !GridFlow.serverThread()) return;
        var dir = get(level.getServer());
        var entry = dir.sites.get(Site.of(port));
        if (entry != null && entry.key.equals(port.binding())) {
            entry.data.putLong("seen", level.getServer().overworld().getGameTime());
            dir.setDirty();
        }
    }

    static AdaptiveNetEnergyTerminal master(NetKey key) {
        var end = NetMasterRegistry.get(key.type(), key.freq(), key.owner());
        return end instanceof AdaptiveNetEnergyTerminal t && !t.isSlave() && t.isRegisteredMaster()
                && t.getUUID().equals(key.owner()) && t.getFrequency() == key.freq()
                && GridAccess.at(t.getServerLevel(), t.getPos()) == t ? t : null;
    }

    List<Entry> rows(NetKey key, MinecraftServer server) {
        var result = new ArrayList<Entry>();
        for (var site : List.copyOf(byKey.getOrDefault(key, Set.of()))) {
            var level = site.level(server);
            var entry = sites.get(site);
            var chunk = level == null ? null : level.getChunkSource().getChunkNow(site.pos.getX() >> 4, site.pos.getZ() >> 4);
            if (chunk == null) {
                result.add(entry);
                continue;
            }
            var actual = GridAccess.at(level, site.pos);
            if (actual instanceof AdaptivePort port) {
                record(port);
                if (key.equals(port.binding())) result.add(sites.get(site));
            } else {
                // Only a loaded and revalidated location can become a removal. Never restore a historical key.
                var removed = entry.data.copy();
                removed.putString("state", "removed");
                result.add(new Entry(site, key, removed));
                remove(site);
            }
        }
        result.sort(Comparator.comparing((Entry e) -> e.site.dimension.toString()).thenComparing(e -> e.site.pos));
        return result;
    }

    private void remove(Site site) {
        var old = sites.remove(site);
        if (old == null) return;
        var bucket = byKey.get(old.key);
        bucket.remove(site);
        if (bucket.isEmpty()) byKey.remove(old.key);
        setDirty();
    }
    private void put(Entry entry) {
        var old = sites.get(entry.site);
        if (old != null && !old.key.equals(entry.key)) remove(entry.site);
        sites.put(entry.site, entry);
        byKey.computeIfAbsent(entry.key, ignored -> new HashSet<>()).add(entry.site);
        setDirty();
    }
    private static AdaptiveDirectory load(CompoundTag data) {
        var result = new AdaptiveDirectory();
        for (var value : data.getList("ports", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)value;
            var site = new Site(new ResourceLocation(row.getString("dim")), BlockPos.of(row.getLong("pos")));
            var key = new NetKey(row.getString("net"), row.getLong("freq"), row.getUUID("owner"));
            row.remove("net");
            row.remove("owner");
            result.put(new Entry(site, key, row));
        }
        result.setDirty(false);
        return result;
    }
    @Override public CompoundTag save(CompoundTag data) {
        var list = new ListTag();
        for (var entry : sites.values()) {
            var row = entry.data.copy();
            row.putString("net", entry.key.type());
            row.putUUID("owner", entry.key.owner());
            list.add(row);
        }
        data.put("ports", list);
        return data;
    }
}
