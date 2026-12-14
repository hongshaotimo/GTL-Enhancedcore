package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import java.lang.reflect.Field;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.client.preview.PreviewMesh;
import org.gtlcore.gtlcore.client.preview.PreviewSceneState;

/** Opens a genuine JEI layout only after the isolated frame and heap measurements. */
@Mod.EventBusSubscriber(modid = "enhancedcore_audit", value = Dist.CLIENT)
public final class RetainedPreviewClientCheck {
    private static final boolean ENABLED = Boolean.getBoolean("gtl.enhancedcore.retainedPreviewCheck");
    private static LazyMultiblockPreviewWidget widget;
    private static boolean done;
    private static Field sceneField;
    private static Field stateField;
    private static Field meshField;
    private static int ticks;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || done || widget != null || event.phase != TickEvent.Phase.END || ++ticks % 10 != 0) return;
        var client = Minecraft.getInstance();
        if (client.level == null || PreviewJeiAudit.runtime == null || !LateGameMemoryChecks.performanceComplete()
                || !Files.exists(Path.of("preview-check.marker"))) return;
        if (Boolean.getBoolean("gtl.enhancedcore.lightUpdateBatchCheck")) verifyLighting(client.level);
        if (Boolean.getBoolean("gtl.enhancedcore.deferredSectionStatsCheck")) verifySectionPacket(client);
        verifyRenderQueue(client.level);
        var manager = PreviewJeiAudit.runtime.getRecipeManager();
        var id = new ResourceLocation(System.getProperty("gtl.enhancedcore.retainedPreviewMachine", "gtladditions:lucid_etchdreamer"));
        var definition = GTRegistries.MACHINES.get(id);
        var category = manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE);
        var recipe = manager.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get()
                .filter(wrapper -> wrapper.definition == definition).findFirst().orElseThrow();
        widget = (LazyMultiblockPreviewWidget) ((ModularWrapper<?>) recipe).getWidget();
        PreviewJeiAudit.runtime.getRecipesGui().showRecipes(category, List.of(recipe), List.of());
    }

    private static void verifySectionPacket(Minecraft client) {
        var biomes = client.level.registryAccess().registryOrThrow(Registries.BIOME);
        LevelChunkSection source = new LevelChunkSection(biomes);
        LevelChunkSection destination = new LevelChunkSection(biomes);
        source.setBlockState(0, 0, 0, Blocks.STONE.defaultBlockState());
        var packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            source.write(packet);
            destination.read(packet);
            var count = LevelChunkSection.class.getDeclaredField("vre$nonAirCount");
            count.setAccessible(true);
            var read = LevelChunkSection.class.getMethod("vre$accurateNonAirCount");
            if (count.getInt(destination) != -1 || (int) read.invoke(destination) != 1) {
                throw new AssertionError("Packet statistics were not deferred or the exact count changed");
            }
            destination.setBlockState(1, 0, 0, Blocks.STONE.defaultBlockState());
            if ((int) read.invoke(destination) != 2) throw new AssertionError("Incremental section count changed");
            Files.writeString(Path.of("section-stats.txt"), "Deferred on packet read; exact count 1 then 2 after update.\n");
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new IllegalStateException("Cannot verify VoxelRegion section statistics", e);
        } finally {
            packet.release();
        }
    }

    private static void verifyLighting(ClientLevel level) {
        try {
            var queue = (Deque<?>) ObfuscationReflectionHelper.findField(ClientLevel.class, "f_194122_").get(level);
            if (!queue.isEmpty()) throw new AssertionError("Light queue did not settle after the route");
            var camera = Minecraft.getInstance().getCameraEntity().chunkPosition();
            var columns = field(ClientLevel.class, "enhanced$litColumns");
            int[] next = {0};
            for (int i = 0; i < 1024; i++) {
                int index = i;
                level.queueLightUpdate(() -> {
                    if (next[0]++ != index) throw new AssertionError("Light queue left FIFO order");
                    level.setSectionDirtyWithNeighbors(camera.x, level.getMinSection(), camera.z);
                });
            }
            level.pollLightUpdates();
            if (next[0] == 0 || next[0] > 64 || queue.size() != 1024 - next[0]
                    || !((java.util.Map<?, ?>) columns.get(level)).isEmpty()) {
                throw new AssertionError("Light batch did not preserve pending tasks or flush its dirty set");
            }
            queue.clear(); // Only the synthetic, render-only tasks above remain.
            Files.writeString(Path.of("light-queue.txt"), "Real route drained; first synthetic pass ran "
                    + next[0] + " tasks in order and flushed the dirty set.\n");
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new IllegalStateException("Cannot verify lighting queue", e);
        }
    }

    private static void verifyRenderQueue(ClientLevel level) {
        try {
            var holder = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.map.ChunkTrackerHolder");
            Object tracker = holder.getMethod("get", ClientLevel.class).invoke(null, level);
            var pending = field(tracker.getClass(), "loadQueue");
            if (!((java.util.Set<?>) pending.get(tracker)).isEmpty()) throw new AssertionError("Embeddium render load queue did not settle");
            Files.writeString(Path.of("render-queue.txt"), "Embeddium pending loads empty after route.\n");
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new IllegalStateException("Cannot verify renderer queue", e);
        }
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) throws ReflectiveOperationException {
        if (done || event.phase != TickEvent.Phase.END || widget == null || !widget.isReady()) return;
        if (sceneField == null) sceneField = field(PatternPreviewWidget.class, "sceneWidget");
        var scene = (SceneWidget) sceneField.get(widget.readyTransferWidget());
        var renderer = scene.getRenderer();
        if (stateField == null) stateField = field(com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer.class, "gTLCore$previewScene");
        if (meshField == null) meshField = field(PreviewSceneState.class, "mesh");
        var state = stateField.get(renderer);
        if (state == null || !(meshField.get(state) instanceof PreviewMesh mesh) || !mesh.complete()) return;
        done = true;
        var client = Minecraft.getInstance();
        Screenshot.grab(client.gameDirectory, "megastructure-preview.png", client.getMainRenderTarget(), message -> {});
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
