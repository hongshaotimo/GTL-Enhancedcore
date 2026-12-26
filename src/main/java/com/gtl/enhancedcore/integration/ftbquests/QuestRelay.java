package com.gtl.enhancedcore.integration.ftbquests;

import appeng.api.config.FuzzyMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.StorageHelper;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import dev.ftb.mods.ftbquests.integration.item_filtering.ItemMatchingSystem;
import dev.ftb.mods.ftbquests.item.MissingItem;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.FluidTask;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingCPU;

import static com.gtl.enhancedcore.integration.ftbquests.QuestRelayOption.*;

/** All settlement runs on the server thread. Observations never authorize a withdrawal. */
public final class QuestRelay {
    public interface History {
        Map<Long, CompoundTag> enhanced$pending();
    }

    private QuestRelay() {}

    static void stop(ServerStoppedEvent event) { QuestRelayEntity.loaded.clear(); }

    static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 0) return;
        var file = ServerQuestFile.INSTANCE;
        if (file == null || !FTBTeamsAPI.api().isManagerLoaded()) return;
        var teams = FTBTeamsAPI.api().getManager();
        Map<IGrid, KeyCounter[]> cpus = new IdentityHashMap<>();
        for (var relay : List.copyOf(QuestRelayEntity.loaded)) {
            if (relay.isRemoved()) continue;
            relay.updateLight();
            IGrid grid = relay.grid();
            if (relay.owner() == null) continue;
            var team = teams.getTeamForPlayerID(relay.owner()).map(file::getOrCreateTeamData).orElse(null);
            if (team != null && !team.isLocked() && (grid != null || !relay.samples.isEmpty())) {
                var items = sources(relay, grid, cpus, STORED_ITEMS, CPU_ITEMS, OVERLIMIT_ITEMS);
                var fluids = sources(relay, grid, cpus, STORED_FLUIDS, CPU_FLUIDS, OVERLIMIT_FLUIDS);
                if (items == null && fluids == null) continue;
                for (Task task : file.getAllTasks()) {
                    var detection = task instanceof FluidTask ? fluids : items;
                    if (detection == null || !supported(task) || task.consumesResources() || team.isCompleted(task)
                            || team.isCompleted(task.getQuest())) continue;
                    long seen = detection.seen(task);
                    if (seen > team.getProgress(task) && (relay.enabled(REMEMBER) || ready(team, task)))
                        remember(team, task, seen);
                }
            }
            relay.samples.clear();
        }
        // Also replay after the relay is broken, a chunk unloads or the server restarts.
        for (var team : List.copyOf(file.getAllTeamData())) {
            if (team.isLocked() || pending(team).isEmpty()) continue;
            var player = team.getOnlineMembers().stream().findFirst().orElse(null);
            if (player != null) file.withPlayerContext(player, () -> replay(file, team));
        }
    }

    private record Detection(KeyCounter inventory, KeyCounter held,
                             QuestRelayEntity.Sample normal, QuestRelayEntity.Sample overlimit) {
        long seen(Task task) {
            boolean craftOnly = task instanceof ItemTask item && item.isOnlyFromCrafting();
            long peak = Math.max(sample(task, normal, craftOnly), sample(task, overlimit, craftOnly));
            if (craftOnly || peak >= task.getMaxProgress()) return peak;
            return Math.max(peak, Math.max(count(task, inventory), count(task, held)));
        }

        private static long sample(Task task, QuestRelayEntity.Sample sample, boolean craftOnly) {
            if (sample == null) return 0;
            long returned = count(task, sample.returned());
            return craftOnly ? returned : Math.max(returned, count(task, sample.heldPeak()));
        }
    }

    private static final int NORMAL = 1, OVERLIMIT = 2;

    private static Detection sources(QuestRelayEntity relay, IGrid grid, Map<IGrid, KeyCounter[]> cpus,
                                     QuestRelayOption storage, QuestRelayOption normal, QuestRelayOption overlimit) {
        var inventory = grid != null && relay.enabled(storage) ? grid.getStorageService().getCachedInventory() : null;
        int mask = (relay.enabled(normal) ? NORMAL : 0) | (relay.enabled(overlimit) ? OVERLIMIT : 0);
        KeyCounter held = null;
        if (grid != null && mask != 0) {
            // Share the snapshot only between relays that include the same CPU families.
            var snapshots = cpus.computeIfAbsent(grid, ignored -> new KeyCounter[4]);
            if (snapshots[mask] == null) snapshots[mask] = snapshot(grid, mask);
            held = snapshots[mask];
        }
        var standard = relay.samples.get(normal);
        var virtual = relay.samples.get(overlimit);
        if ((inventory == null || inventory.isEmpty()) && (held == null || held.isEmpty())
                && standard == null && virtual == null) return null;
        return new Detection(inventory, held, standard, virtual);
    }

    private static KeyCounter snapshot(IGrid grid, int mask) {
        var result = new KeyCounter();
        var keys = new KeyCounter();
        for (var cpu : grid.getCraftingService().getCpus()) {
            if (!cpu.isBusy()) continue;
            // The status screen includes planned and in-flight quantities. Use it only to enumerate keys.
            keys.clear();
            ToLongFunction<AEKey> stored;
            if ((mask & NORMAL) != 0 && cpu instanceof CraftingCPUCluster cluster) {
                cluster.craftingLogic.getAllItems(keys);
                stored = cluster.craftingLogic::getStored;
            } else if ((mask & OVERLIMIT) != 0 && cpu instanceof TransfiniteCraftingCPU virtual) {
                var logic = virtual.getCraftingLogic();
                logic.getAllItems(keys);
                stored = logic::getStored;
            } else continue;
            for (var entry : keys) {
                var key = entry.getKey();
                long held = stored.applyAsLong(key);
                if (held > 0) result.add(key, Math.min(held, Long.MAX_VALUE - result.get(key)));
            }
        }
        return result;
    }

    private static Map<Long, CompoundTag> pending(TeamData team) {
        return ((History) (Object) team).enhanced$pending();
    }

    private static void remember(TeamData team, Task task, long seen) {
        var pending = pending(team);
        var entry = pending.get(task.getId());
        if (entry != null && entry.getLong("Seen") >= seen) return;
        var data = new CompoundTag();
        task.writeData(data);
        entry = new CompoundTag();
        entry.put("Target", data);
        entry.putLong("Seen", seen);
        pending.put(task.getId(), entry);
        team.markDirty();
    }

    private static void replay(ServerQuestFile file, TeamData team) {
        var pending = pending(team);
        for (var id : List.copyOf(pending.keySet())) {
            var task = file.getTask(id);
            if (supported(task) && !task.consumesResources() && !team.isCompleted(task)
                    && !team.isCompleted(task.getQuest())) {
                if (!ready(team, task)) continue;
                var data = new CompoundTag();
                task.writeData(data);
                var entry = pending.get(id);
                if (data.equals(entry.getCompound("Target")) && entry.getLong("Seen") > team.getProgress(task))
                    team.setProgress(task, entry.getLong("Seen"));
            }
            pending.remove(id);
            team.markDirty();
        }
    }

    private static boolean ready(TeamData team, Task task) {
        var quest = task.getQuest();
        if (team.isLocked() || !team.areDependenciesComplete(quest) || !team.canStartTasks(quest)) return false;
        if (!quest.getRequireSequentialTasks()) return true;
        for (Task step : quest.getTasksAsList()) {
            if (step == task) return true;
            if (!team.isCompleted(step)) return false;
        }
        return false;
    }

    private static boolean supported(Task task) {
        if (task instanceof ItemTask item) return !item.isTaskScreenOnly() && !item.getItemStack().isEmpty()
                && !(item.getItemStack().getItem() instanceof MissingItem) && NanoForgeQuestDisplay.stage(item) == 0;
        return task instanceof FluidTask fluid && fluid.getFluid() != Fluids.EMPTY;
    }

    // Restrict normal lookups to one item family, preserving FTB's NBT and filter semantics.
    private static long count(Task task, KeyCounter stock) {
        if (stock == null || stock.isEmpty()) return 0;
        if (task instanceof FluidTask fluid)
            return Math.min(task.getMaxProgress(), stock.get(AEFluidKey.of(fluid.getFluid(), fluid.getFluidNBT())));
        var item = (ItemTask) task;
        long total = 0;
        for (var entry : candidates(item, stock)) {
            if (entry.getLongValue() <= 0 || !(entry.getKey() instanceof AEItemKey key) || !item.test(key.toStack())) continue;
            total += Math.min(task.getMaxProgress() - total, entry.getLongValue());
            if (total >= task.getMaxProgress()) break;
        }
        return total;
    }

    private static Iterable<it.unimi.dsi.fastutil.objects.Object2LongMap.Entry<AEKey>> candidates(ItemTask task, KeyCounter stock) {
        var stack = task.getItemStack();
        if (ItemMatchingSystem.INSTANCE.isItemFilter(stack)) return stock;
        return stock.findFuzzy(AEItemKey.of(stack), FuzzyMode.IGNORE_ALL);
    }

    // Team progress is shared, but only the placing player can spend or receive on a network.
    private static Set<IGrid> grids(ServerPlayer player, QuestRelayOption option) {
        Set<IGrid> result = new LinkedHashSet<>();
        for (var relay : QuestRelayEntity.loaded) {
            if (relay.enabled(option) && player.getUUID().equals(relay.owner())
                    && relay.getLevel().getServer() == player.getServer()) {
                IGrid grid = relay.grid();
                if (grid != null) result.add(grid);
            }
        }
        return result;
    }

    /** Called exclusively by FTB's validated click packet, never on inventory change. */
    public static boolean submit(TeamData team, ServerPlayer player, Task task) {
        if (!supported(task) || !task.consumesResources() || !ready(team, task) || team.isCompleted(task)
                || team.isCompleted(task.getQuest()) || !team.getFile().isPlayerOnTeam(player, team)) return false;
        var source = IActionSource.ofPlayer(player);
        long required = task.getMaxProgress() - team.getProgress(task);
        long paid = 0;
        for (var grid : grids(player, task instanceof FluidTask ? SUBMIT_FLUIDS : SUBMIT_ITEMS)) {
            var service = grid.getStorageService();
            // Inventory callbacks can change the key set during MODULATE.
            List<AEKey> keys = new ArrayList<>();
            if (task instanceof FluidTask fluid) keys.add(AEFluidKey.of(fluid.getFluid(), fluid.getFluidNBT()));
            else if (task instanceof ItemTask item) {
                for (var entry : candidates(item, service.getCachedInventory()))
                    if (entry.getKey() instanceof AEItemKey key && item.test(key.toStack())) keys.add(key);
            }
            for (var key : keys) {
                if (paid >= required) break;
                paid += StorageHelper.poweredExtraction(grid.getEnergyService(), service.getInventory(), key, required - paid, source);
            }
            if (paid >= required) break;
        }
        if (paid > 0) team.addProgress(task, paid);
        return paid >= required;
    }

    public static void deposit(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        var source = IActionSource.ofPlayer(player);
        var key = AEItemKey.of(stack);
        for (var grid : grids(player, DEPOSIT)) {
            long stored = StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    key, stack.getCount(), source);
            stack.shrink((int) stored);
            if (stack.isEmpty()) break;
        }
    }
}
