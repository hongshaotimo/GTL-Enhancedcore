package com.gtl.enhancedcore.common.builder;

import appeng.api.networking.crafting.ICraftingLink;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A standalone AE link has no nexus. markDone() does not set its local done flag.
 * Keep only our link IDs and their terminal state, including when the builder is unloaded.
 */
public final class RestockLinks extends SavedData {
    private final Map<UUID,Boolean> records = new HashMap<>();
    static RestockLinks of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RestockLinks::read,
                RestockLinks::new,"gtl_enhancedcore_builder_receipts");
    }

    private static RestockLinks read(CompoundTag tag) {
        var result=new RestockLinks();
        for (String id:tag.getAllKeys()) {
            try { result.records.put(UUID.fromString(id),tag.getBoolean(id)); }
            catch (IllegalArgumentException ignored) {}
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        records.forEach((key,closed)->tag.putBoolean(key.toString(),closed));
        return tag;
    }

    void track(UUID id) {
        if (id!=null && records.putIfAbsent(id,false)==null) setDirty();
    }
    boolean closed(UUID id) { return id!=null && Boolean.TRUE.equals(records.get(id)); }
    void forget(UUID id) { if (id!=null && records.remove(id)!=null) setDirty(); }

    public static void finished(ICraftingLink link) {
        var server=ServerLifecycleHooks.getCurrentServer();
        if (server==null || !server.isSameThread() || !link.isStandalone()) return;
        var level=server.overworld();
        if (level==null) return;
        var ledger=of(server);
        if (ledger.records.replace(link.getCraftingID(),false,true)) ledger.setDirty();
    }
}
