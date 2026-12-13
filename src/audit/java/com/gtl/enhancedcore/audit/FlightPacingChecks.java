package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.common.world.campus.CampusDeviceBlocks;
import com.gtl.enhancedcore.common.world.campus.VirtualMarkerBlockEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Real WorldEdit state resolution and a cold world label, only after the measured flight. */
final class FlightPacingChecks {
    private static final BlockPos MARKER = new BlockPos(67, 160, -1);
    private Future<?> placement;
    private int visibleTicks;
    private String transitions;

    boolean tick(Minecraft mc, Path root) throws Exception {
        if (!Files.isRegularFile(root.resolve("PACING_START.marker"))) return false;
        if (placement == null) {
            transitions = verifyTransitions();
            var server = mc.getSingleplayerServer();
            placement = server.submit(() -> {
                var level = server.overworld();
                var player = server.getPlayerList().getPlayers().getFirst();
                if (!level.isEmptyBlock(MARKER)) throw new IllegalStateException("Audit marker is not in empty sky");
                Block block = CampusDeviceBlocks.VIRTUAL_MARKER.get();
                var state = block.defaultBlockState();
                level.setBlockAndUpdate(MARKER, state);
                BlockEntity marker = level.getBlockEntity(MARKER);
                var tag = new CompoundTag();
                tag.putString("MachineId", "gtceu:bronze_large_boiler");
                tag.putIntArray("Size", new int[]{11, 17, 7});
                marker.load(tag);
                level.sendBlockUpdated(MARKER, state, state, 3);
                player.teleportTo(level, MARKER.getX() + .5, MARKER.getY() - .25, MARKER.getZ() - 5.0, Set.of(), 0, 0);
            });
            return false;
        }
        if (!placement.isDone()) return false;
        placement.get();
        if (!(mc.level.getBlockEntity(MARKER) instanceof VirtualMarkerBlockEntity marker) || marker.width() != 11
                || mc.player.distanceToSqr(MARKER.getX(), MARKER.getY(), MARKER.getZ()) > 64) return false;
        if (++visibleTicks < 15) return false;
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(marker);
        var field = renderer.getClass().getDeclaredField("labels");
        field.setAccessible(true);
        var labels = (Map<?, ?>) field.get(renderer);
        var entry = labels.entrySet().stream().filter(e -> e.getKey().toString().contains("width=11, height=17, depth=7"))
                .findFirst().orElseThrow(() -> new AssertionError("Virtual marker was never rendered"));
        var future = (java.util.concurrent.CompletableFuture<?>) entry.getValue();
        var label = future.getNow(null);
        if (label == null) return false;
        for (String part : List.of("title", "detail")) {
            var lines = (List<?>) value(label, part);
            if (lines.isEmpty()) throw new AssertionError("Missing label line(s): " + part);
            for (var line : lines) {
                var text = (FormattedCharSequence) value(line, "text");
                float left = (float) value(line, "left");
                if (left != -mc.font.width(text) / 2F) throw new AssertionError("World label centering changed");
            }
        }
        try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            screenshot.writeToFile(root.resolve("marker.png"));
        }
        Files.writeString(root.resolve("PACING_COMPLETE.marker"), transitions + "\nMarker lines and centering match the active font.\n");
        return true;
    }

    private static Object value(Object value, String method) throws Exception {
        var getter = value.getClass().getDeclaredMethod(method);
        getter.setAccessible(true);
        return getter.invoke(value);
    }

    private static String verifyTransitions() throws Exception {
        var type = Class.forName("com.sk89q.worldedit.world.block.BlockType");
        var state = Class.forName("com.sk89q.worldedit.world.block.BlockState");
        var property = Class.forName("com.sk89q.worldedit.registry.state.Property");
        var getAll = type.getMethod("getAllStates");
        var canonical = type.getMethod("getState", Map.class);
        var getStates = state.getMethod("getStates");
        var with = state.getMethod("with", property, Object.class);
        var values = property.getMethod("getValues");
        var nativeTable = state.getDeclaredField("states");
        nativeTable.setAccessible(true);
        Object largestType = null;
        List<?> largest = List.of();
        for (Object candidate : (Iterable<?>) type.getField("REGISTRY").get(null)) {
            var all = (List<?>) getAll.invoke(candidate);
            if (all.size() > largest.size()) { largest = all; largestType = candidate; }
        }
        if (largest.size() < 16 || nativeTable.get(largest.getFirst()) != null)
            throw new AssertionError("Expected a packed WorldEdit block type");
        int checks = 0;
        for (int i = 0; i < largest.size(); i += Math.max(1, largest.size() / 1024)) {
            var source = largest.get(i);
            @SuppressWarnings("unchecked") var key = (Map<Object, Object>) getStates.invoke(source);
            var next = new HashMap<>(key);
            for (var entry : key.entrySet()) {
                Object axis = entry.getKey();
                for (var digit : (List<?>) values.invoke(axis)) {
                    next.put(axis, digit);
                    if (with.invoke(source, axis, digit) != canonical.invoke(largestType, next))
                        throw new AssertionError("WorldEdit changed the canonical state for " + source);
                    checks++;
                }
                next.put(axis, entry.getValue());
                if (with.invoke(source, axis, new Object()) != source || with.invoke(source, axis, null) != source)
                    throw new AssertionError("WorldEdit changed the invalid-value fallback");
            }
        }
        return largestType + ": " + largest.size() + " canonical states, " + checks + " identity comparisons.";
    }
}
