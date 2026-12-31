package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gtl.enhancedcore.common.performance.structure.StructureChunkMembership;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchWatches;
import com.gtl.enhancedcore.common.performance.structure.StructureWorldAccess;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.gtlcore.gtlcore.api.pattern.PatternRetryIndex;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiblockWorldSavedData.class, remap = false, priority = 900)
public abstract class StructureWorldIndexMixin implements StructureWorldAccess {
    @Shadow public Map<BlockPos, MultiblockState> mapping;
    @Shadow public Map<ChunkPos, Set<MultiblockState>> chunkPosMapping;
    @Shadow @Final private CopyOnWriteArrayList<IMultiController> controllers;
    @Shadow @Final private ServerLevel serverLevel;
    @Shadow public abstract void createExecutorService();
    @Shadow public abstract void releaseExecutorService();
    @Unique private final StructureChunkMembership<MultiblockState> enhancedcore$memberships =
            new StructureChunkMembership<>();
    @Unique private final StructureSearchWatches enhancedcore$watches = new StructureSearchWatches();

    @Override public StructureSearchWatches enhancedcore$searchWatches() { return enhancedcore$watches; }

    @Inject(method = "addMapping", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$indexUniqueChunks(MultiblockState state, CallbackInfo ci) {
        // Serialize the forward and reverse index writes. Notifications can iterate a compact
        // snapshot without locking this writer or visiting a hash table for each casing light.
        synchronized (enhancedcore$memberships) {
            MultiblockState previous = mapping.put(state.controllerPos, state);
            if (previous != null && previous != state) enhancedcore$removeChunkMembership(previous);
            enhancedcore$removeChunkMembership(state);
            LongOpenHashSet chunks = enhancedcore$memberships.add(state, state.cache.iterator());
            for (var iterator = chunks.iterator(); iterator.hasNext();) {
                ChunkPos chunk = new ChunkPos(iterator.nextLong());
                chunkPosMapping.computeIfAbsent(chunk, ignored -> new CopyOnWriteArraySet<>()).add(state);
            }
        }
        ci.cancel();
    }

    @Inject(method = "removeMapping", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$removeOnlyIndexedChunks(MultiblockState state, CallbackInfo ci) {
        synchronized (enhancedcore$memberships) {
            mapping.remove(state.controllerPos, state);
            enhancedcore$removeChunkMembership(state);
        }
        ci.cancel();
    }

    @Unique private void enhancedcore$removeChunkMembership(MultiblockState state) {
        LongOpenHashSet chunks = enhancedcore$memberships.remove(state);
        if (chunks == null) return;
        for (var iterator = chunks.iterator(); iterator.hasNext();) {
            ChunkPos chunk = new ChunkPos(iterator.nextLong());
            Set<MultiblockState> members = chunkPosMapping.get(chunk);
            if (members == null) continue;
            members.remove(state);
            if (members.isEmpty()) chunkPosMapping.remove(chunk, members);
        }
    }

    @Inject(method = "addAsyncLogic", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$uniqueSearch(IMultiController controller, CallbackInfo ci) {
        if (controller instanceof StructureSearchAccess access) access.enhancedcore$searchBackoff().wake();
        synchronized (controllers) {
            boolean present = false;
            for (var existing : controllers) if (existing == controller) { present = true; break; }
            if (!present) {
                controllers.add(controller);
                enhancedcore$syncRetryIndex(controller, true);
            }
            createExecutorService();
        }
        ci.cancel();
    }

    // GTLCore treats an active retry listener as proof the controller is scheduled. Nested
    // server.execute calls can be deferred beyond the next block change, losing a repair.
    @Unique private void enhancedcore$syncRetryIndex(IMultiController controller, boolean present) {
        var server = serverLevel.getServer();
        if (!server.isSameThread()) {
            // A queued change can outlive removal or re-addition. Re-read current membership.
            server.execute(() -> enhancedcore$syncRetryIndex(controller, controllers.contains(controller)));
            return;
        }
        var index = PatternRetryIndex.get(serverLevel);
        if (present && !controller.self().isInValid()) index.watch(controller);
        else index.remove(controller);
    }

    @Inject(method = "removeAsyncLogic", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$removeDuplicateSearches(IMultiController controller, CallbackInfo ci) {
        synchronized (controllers) {
            controllers.removeIf(existing -> existing == controller);
            if (controllers.isEmpty()) releaseExecutorService();
            enhancedcore$syncRetryIndex(controller, false);
        }
        if (controller instanceof StructureSearchAccess access) {
            access.enhancedcore$searchBackoff().wake();
            enhancedcore$watches.remove(access.enhancedcore$searchBackoff());
        }
        ci.cancel();
    }
}
