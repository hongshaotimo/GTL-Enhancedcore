package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoWrapper;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPreparation;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

/** Render-thread timings in a fresh, isolated JEI client. Production recipe ticking is required. */
@Mod("enhancedcore_audit")
public final class EnhancedPreviewAudit {
    private final List<Object> rows = new ArrayList<>();
    private final List<Long> frames = new ArrayList<>();
    private final List<String> ids = List.of("gtceu:electric_blast_furnace", "gtl_enhancedcore:star_core_stripper",
            "gtl_enhancedcore:dragon_field_proliferation_core", "gtl_enhancedcore:stellar_confinement_fusion_reactor",
            AddHubFixture.ID, "gtl_enhancedcore:dragon_field_proliferation_core");
    private int stage, index, pause, afterReady;
    private long opened, ready, meshReady, last;
    private LazyMultiblockPreviewWidget preview;
    private Path dir;
    private final WorldFrameAudit world = new WorldFrameAudit();

    public EnhancedPreviewAudit() {
        MinecraftForge.EVENT_BUS.addListener(this::frame);
        MinecraftForge.EVENT_BUS.addListener(world::serverTick);
    }

    private void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || stage < 0 || !Boolean.getBoolean("gtl.enhancedcore.previewBenchmark")) return;
        var mc = Minecraft.getInstance();
        try {
            if (stage == 0) {
                if (mc.screen == null || mc.getOverlay() != null) return;
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!dir.startsWith(Path.of(System.getProperty("gtl.enhancedcore.previewNavigationRoot")).toAbsolutePath().normalize())
                        || !Files.isRegularFile(dir.resolve("benchmark.marker")) || mc.level != null
                        || Files.exists(dir.resolve("saves/benchmark")) || !Boolean.getBoolean("gtl.enhancedcore.memoryAuditProductionTicks"))
                    throw new IllegalStateException("Isolated benchmark with production ticks required");
                stage = 1;
                mc.options.pauseOnLostFocus = false;
                mc.createWorldOpenFlows().createFreshLevel("benchmark",
                        new LevelSettings("Preview benchmark", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261104L, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.level == null || mc.player == null || mezz.jei.common.Internal.getOptionalJeiRuntime().isEmpty()) return;
            if (stage == 3) {
                if (world.frame(mc)) finish(null);
                return;
            }
            if (stage == 1) {
                if (++pause < (index == 0 ? 180 : 30)) return;
                if (index == 0) {
                    PreviewLifecycleChecks.checkCoordinates();
                    recordRecipes(mc);
                }
                if (index == ids.size()) {
                    mc.setScreen(null);
                    stage = 3;
                    world.start(mc.getSingleplayerServer());
                    return;
                }
                mc.setScreen(null);
                var runtime = mezz.jei.common.Internal.getJeiRuntime();
                var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(ids.get(index)));
                frames.clear(); ready = meshReady = 0; afterReady = 0;
                opened = last = System.nanoTime();
                var wrapper = new MultiblockInfoWrapper(definition);
                preview = (LazyMultiblockPreviewWidget) ((ModularWrapper<?>) wrapper).getWidget();
                runtime.getRecipesGui().showRecipes(runtime.getRecipeManager().getRecipeCategory(
                        MultiblockInfoCategory.RECIPE_TYPE), List.of(wrapper), List.of());
                stage = 2;
                return;
            }
            long now = System.nanoTime();
            frames.add(now - last); last = now;
            if (PreviewPreparation.failed(preview) || now - opened > 60_000_000_000L)
                throw new IllegalStateException(ids.get(index) + " " + PreviewPreparation.snapshot(preview));
            if (!preview.isReady()) return;
            if (ready == 0) ready = now;
            var scene = preview.readyTransferWidget().getPreviewControls().scene();
            if (scene.getRenderer().isCompiling() || scene.getCore().isEmpty()) { meshReady = 0; afterReady = 0; return; }
            if (meshReady == 0) meshReady = now;
            if (++afterReady < 180) return;
            var server = mc.getSingleplayerServer();
            var entry = new java.util.LinkedHashMap<String,Object>();
            entry.put("id", ids.get(index)); entry.put("readyMs", (ready - opened) / 1e6);
            entry.put("compiledMs", (meshReady - opened) / 1e6);
            entry.put("renderedBlocks", scene.getCore().size());
            entry.put("frameNanos", List.copyOf(frames)); entry.put("preview", PreviewPreparation.snapshot(preview));
            entry.put("heapUsedMiB", (Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory()) >> 20);
            entry.put("serverMspt", server.getAverageTickTime());
            rows.add(entry);
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "structure-" + index + ".png", mc.getMainRenderTarget(), message -> {});
            mc.screen.onClose();
            preview = null; index++; pause = 0; stage = 1;
        } catch (Throwable failure) { failure.printStackTrace(); finish(failure); }
    }

    private void recordRecipes(Minecraft mc) throws Exception {
        var server = mc.getSingleplayerServer();
        var ids = new java.util.TreeSet<String>();
        var routes = new java.util.TreeMap<String, String>();
        var outputs = new java.util.TreeMap<String, String>();
        var hatches = new java.util.TreeMap<String, String>();
        var obsolete = new java.util.TreeSet<String>();
        int cold = 0, vanilla = 0;
        for (var recipe : server.getRecipeManager().getRecipes()) {
            var id = recipe.getId().toString();
            ids.add(id);
            if (recipe instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe gt) {
                var path = gt.recipeType.registryName.getPath();
                boolean space = path.contains("miner_module") || path.contains("drilling_module");
                if (id.contains("hatch") || id.startsWith("lens_module:") || id.startsWith("mold_module:")) {
                    var builder = new com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder(recipe.getId(), gt.recipeType);
                    var result = builder.capabilitiesToJson(gt.outputs).toString();
                    if (id.contains("hatch")) hatches.put(id, result);
                    else outputs.put(id, gt.duration + "t " + result);
                }
                if (space || path.contains("fragment_world") || id.contains("space_elevator")
                        || id.startsWith("mold_module:") || id.startsWith("lens_module:") || id.contains("rocket_engine_fuel_7")) {
                    var builder = new com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder(recipe.getId(), gt.recipeType);
                    var inputs = builder.capabilitiesToJson(gt.inputs).toString();
                    if (space) {
                        if (inputs.contains("kubejs:cryo_fuel")) cold++;
                        if (inputs.contains("ad_astra:cryo_fuel")) vanilla++;
                    } else {
                        routes.put(id, gt.duration + "t " + inputs);
                        if (id.contains("make_world_fragments")) {
                            outputs.put(id, builder.capabilitiesToJson(gt.outputs).toString());
                            if (inputs.contains("minecraft:barrier") || inputs.contains("ad_astra:tier_")
                                    || inputs.contains("ad_astra_rocketed:")) obsolete.add(id);
                        }
                    }
                }
            }
        }
        Files.write(dir.resolve("loaded-recipes.txt"), ids);
        Files.writeString(dir.resolve("enhanced-routes.json"), new GsonBuilder().setPrettyPrinting().create()
                .toJson(Map.of("enhancedFuel", cold, "otherFuel", vanilla, "routes", routes, "outputs", outputs,
                        "hatches", hatches, "obsolete", obsolete)));
        String fragments = outputs.getOrDefault("gtceu:fragment_world_collection/make_world_fragments_10", "");
        for (String planet : List.of("pluto", "enceladus", "titan")) {
            if (!fragments.contains("gtlcore:world_fragments_" + planet)) throw new AssertionError("missing " + planet);
        }
        for (int tier = 1; tier <= 7; tier++) {
            String target = "kubejs:disabled_rocket_tier_" + tier;
            if (routes.entrySet().stream().noneMatch(row -> row.getKey().contains("/make_world_fragments_")
                    && row.getValue().contains(target))) throw new AssertionError("missing " + target);
        }
        if (cold == 0 || vanilla != 0 || !obsolete.isEmpty()) throw new AssertionError("invalid fuel or catalyst " + obsolete);
    }

    private void finish(Throwable failure) {
        stage = -1;
        try {
            Files.writeString(dir.resolve("benchmark.json"), new GsonBuilder().setPrettyPrinting().create().toJson(Map.of(
                    "status", failure == null ? "PASS" : "FAIL", "error", failure == null ? "" : failure.toString(), "checks", rows, "world", world.report())));
        } catch (Exception error) { error.printStackTrace(); }
        Minecraft.getInstance().stop();
    }
}
