package com.gtl.enhancedcore.common.assembly;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;

/** A dimension-local inventory of known machines, retained while their chunks are unloaded. */
public final class AssemblyManagerIndex extends SavedData {
    public static final ResourceLocation TARGET = new ResourceLocation("gtladditions", "me_super_pattern_buffer");
    // One source of truth. A chunk load only needs that chunk's historical positions.
    private final Long2ObjectOpenHashMap<Map<BlockPos, String>> byChunk = new Long2ObjectOpenHashMap<>();
    private long revision;
    private long snapshotRevision = -1;
    private List<AssemblyManagerNetwork.Target> cachedSnapshot = List.of();

    public static AssemblyManagerIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(AssemblyManagerIndex::load,
                AssemblyManagerIndex::new, "gtl_enhancedcore_assembly_manager");
    }

    public static boolean isTarget(MetaMachine machine) {
        return machine instanceof MEPatternBufferPartMachineBase && TARGET.equals(machine.getDefinition().getId());
    }

    /** Called after load and name changes, independently of multiblock formation. */
    public static void update(MetaMachine machine) {
        if (machine.getLevel() instanceof ServerLevel level && isTarget(machine)) {
            var index = get(level);
            String name = ((MEPatternBufferPartMachineBase) machine).getCustomName();
            name = name == null ? "" : name;
            BlockPos pos = machine.getPos().immutable();
            if (!name.equals(index.put(pos, name))) index.changed();
        }
    }

    public static void remove(MetaMachine machine) {
        if (machine.getLevel() instanceof ServerLevel level && isTarget(machine)) get(level).remove(machine.getPos());
    }

    private String put(BlockPos pos, String name) {
        return byChunk.computeIfAbsent(ChunkPos.asLong(pos), key -> new HashMap<>()).put(pos, name);
    }

    private void remove(BlockPos pos) {
        long key = ChunkPos.asLong(pos);
        var entries = byChunk.get(key);
        if (entries == null || entries.remove(pos) == null) return;
        if (entries.isEmpty()) byChunk.remove(key);
        changed();
    }

    private void changed() { revision++; snapshotRevision = -1; setDirty(); }

    /** Reconcile only an already loaded chunk, including replacement/removal while offline. */
    public void reconcile(ServerLevel level, LevelChunk chunk) {
        var entries = byChunk.get(chunk.getPos().toLong());
        if (entries != null) {
            // Looking up a machine can run load hooks that mutate the index.
            for (BlockPos pos : List.copyOf(entries.keySet())) {
                if (!isTarget(MetaMachine.getMachine(chunk, pos))) remove(pos);
            }
        }
        for (var blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
            var machine = MetaMachine.getMachine(chunk, blockEntity.getBlockPos());
            if (isTarget(machine)) update(machine);
        }
    }

    /** Event-maintained data only: no per-reader machine traversal or chunk loading. */
    public List<AssemblyManagerNetwork.Target> snapshot(ServerLevel level) {
        if (snapshotRevision == revision) return cachedSnapshot;
        List<AssemblyManagerNetwork.Target> result = new ArrayList<>();
        for (var entries : byChunk.values())
            entries.forEach((pos, name) -> result.add(new AssemblyManagerNetwork.Target(pos, name)));
        result.sort(java.util.Comparator.comparingLong(target -> target.pos().asLong()));
        cachedSnapshot = List.copyOf(result);
        snapshotRevision = revision;
        return cachedSnapshot;
    }

    /** Resolve relationships only for indexed positions and loaded, permitted parts. */
    List<AssemblyManagerNetwork.Target> visible(net.minecraft.server.level.ServerPlayer player) {
        var level = player.serverLevel();
        var result = new ArrayList<AssemblyManagerNetwork.Target>();
        for (var target : snapshot(level)) {
            if (!com.gtl.enhancedcore.common.grid.GridAccess.visible(player, level, target.pos())) continue;
            var part = com.gtl.enhancedcore.common.grid.GridAccess.at(level, target.pos());
            if (part != null && !isTarget(part)) continue;
            if (part == null) {
                if (level.getChunkSource().getChunkNow(target.pos().getX() >> 4, target.pos().getZ() >> 4) == null)
                    result.add(target);
                continue;
            }
            if (!appeng.util.Platform.hasPermissions(new appeng.api.util.DimensionalBlockPos(level, target.pos()), player)) continue;
            var owners = AssemblyOwner.of(player, part);
            result.add(new AssemblyManagerNetwork.Target(target.pos(), AssemblyOwner.display(target.name(), owners), owners));
        }
        return List.copyOf(result);
    }

    public boolean contains(BlockPos pos) {
        var entries = byChunk.get(ChunkPos.asLong(pos));
        return entries != null && entries.containsKey(pos);
    }

    private static AssemblyManagerIndex load(CompoundTag tag) {
        var index = new AssemblyManagerIndex();
        var list = tag.getList("targets", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            index.put(BlockPos.of(entry.getLong("pos")), entry.getString("name"));
        }
        return index;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (var entries : byChunk.values()) entries.forEach((pos, name) -> {
            var entry = new CompoundTag();
            entry.putLong("pos", pos.asLong()); entry.putString("name", name); list.add(entry);
        });
        tag.put("targets", list);
        return tag;
    }
}
