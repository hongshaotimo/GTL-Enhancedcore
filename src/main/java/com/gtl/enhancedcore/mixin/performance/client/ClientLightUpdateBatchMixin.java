package com.gtl.enhancedcore.mixin.performance.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientLightUpdateBatchMixin {
    @Shadow @Final private LevelRenderer levelRenderer;
    @Shadow @Final private Deque<Runnable> lightUpdateQueue;
    @Unique private static final int enhanced$LIGHT_TASK_LIMIT = 64;
    @Unique private static final long enhanced$LIGHT_TASK_BUDGET = 2_000_000L;
    @Unique private Long2LongOpenHashMap enhanced$litColumns;
    @Unique private Long2LongOpenHashMap enhanced$dirtyColumns;
    @Unique private boolean enhanced$collectLightDirties;
    @Unique private int enhanced$firstDirtyY;
    @Unique private boolean enhanced$sliceLightTasks;
    @Unique private long enhanced$lightDeadline;
    @Unique private int enhanced$lightRemaining;

    @Inject(method = "pollLightUpdates", at = @At("HEAD"), require = 1)
    private void enhanced$beginLightBatch(CallbackInfo ci) {
        int pending = lightUpdateQueue.size();
        if (pending == 0) return;
        var level = (ClientLevel) (Object) this;
        // Packet light includes one section above and below the build height; dirty propagation adds one more.
        enhanced$collectLightDirties = level.getSectionsCount() <= Long.SIZE - 4;
        if (enhanced$collectLightDirties) {
            enhanced$firstDirtyY = level.getMinSection() - 2;
            if (enhanced$litColumns == null) {
                enhanced$litColumns = new Long2LongOpenHashMap();
                enhanced$dirtyColumns = new Long2LongOpenHashMap();
            }
        }
        if (pending > enhanced$LIGHT_TASK_LIMIT) {
            var client = Minecraft.getInstance();
            // Preserve full-speed processing behind the loading screen. Don't reorder the lighting FIFO.
            enhanced$sliceLightTasks = client.screen == null && client.getOverlay() == null;
            if (enhanced$sliceLightTasks) {
                enhanced$lightRemaining = enhanced$LIGHT_TASK_LIMIT;
                enhanced$lightDeadline = System.nanoTime() + enhanced$LIGHT_TASK_BUDGET;
            }
        }
    }

    @Inject(method = "pollLightUpdates", at = @At("RETURN"), require = 1)
    private void enhanced$endLightBatch(CallbackInfo ci) {
        enhanced$sliceLightTasks = false;
        if (enhanced$collectLightDirties) {
            enhanced$collectLightDirties = false;
            enhanced$flushLightDirties();
        }
    }

    @WrapOperation(method = "pollLightUpdates", at = @At(value = "INVOKE", target = "Ljava/util/Deque;poll()Ljava/lang/Object;"), require = 1)
    private Object enhanced$pollLightTask(Deque<?> queue, Operation<Object> original) {
        if (enhanced$sliceLightTasks) {
            if (enhanced$lightRemaining == 0 || (enhanced$lightRemaining < enhanced$LIGHT_TASK_LIMIT
                    && System.nanoTime() - enhanced$lightDeadline >= 0)) return null;
            enhanced$lightRemaining--;
        }
        return original.call(queue);
    }

    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhanced$collectLightDirty(int x, int y, int z, CallbackInfo ci) {
        if (!enhanced$collectLightDirties) return;
        int bit = y - enhanced$firstDirtyY;
        if (bit <= 0 || bit >= Long.SIZE - 1) return;
        long key = ChunkPos.asLong(x, z);
        enhanced$litColumns.put(key, enhanced$litColumns.get(key) | (1L << bit));
        ci.cancel();
    }

    @Unique
    private void enhanced$flushLightDirties() {
        var source = enhanced$litColumns.long2LongEntrySet().fastIterator();
        while (source.hasNext()) {
            var entry = source.next();
            int x = ChunkPos.getX(entry.getLongKey());
            int z = ChunkPos.getZ(entry.getLongKey());
            long bits = entry.getLongValue();
            long expanded = bits | bits << 1 | bits >>> 1;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    long key = ChunkPos.asLong(x + dx, z + dz);
                    enhanced$dirtyColumns.put(key, enhanced$dirtyColumns.get(key) | expanded);
                }
            }
        }
        enhanced$litColumns.clear();
        // Both vanilla and Embeddium send this through their usual section dirty path, including Bloom.
        var dirty = enhanced$dirtyColumns.long2LongEntrySet().fastIterator();
        while (dirty.hasNext()) {
            var entry = dirty.next();
            int x = ChunkPos.getX(entry.getLongKey());
            int z = ChunkPos.getZ(entry.getLongKey());
            for (long bits = entry.getLongValue(); bits != 0; bits &= bits - 1) {
                levelRenderer.setSectionDirty(x, enhanced$firstDirtyY + Long.numberOfTrailingZeros(bits), z);
            }
        }
        enhanced$dirtyColumns.clear();
    }
}
