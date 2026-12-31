package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.error.SinglePredicateError;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import net.minecraft.world.item.BlockItem;
import com.gtl.enhancedcore.common.world.campus.VirtualMarkerBlockEntity;
import com.gtl.enhancedcore.common.world.plot.FileCampus;
import com.gtl.enhancedcore.common.world.plot.PlotChunkGenerator;
import com.gtl.enhancedcore.common.world.plot.PlotSettings;
import com.gtl.enhancedcore.client.plot.CampusPlanScreen;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

/** Builds a standalone populated world; never installed in the delivered save or development instance. */
@Mod("enhancedcore_audit")
public final class WoodlandSaveBuilder {
    private static final String PRESET = System.getProperty("gtl.enhancedcore.woodlandPreset", "natural_woodland_v13");
    private static final boolean INSPECT = Boolean.getBoolean("gtl.enhancedcore.woodlandInspect");
    private static final String WORLD = "Natural-Woodland-Machines" + (INSPECT && !Boolean.getBoolean("gtl.enhancedcore.woodlandReopen")
            ? "-" + Long.getLong("gtl.enhancedcore.woodlandTake", 0) : "");
    private static final int VIEW_DISTANCE = Integer.getInteger("gtl.enhancedcore.woodlandViewDistance", 16);
    private static final boolean REOPEN = Boolean.getBoolean("gtl.enhancedcore.woodlandReopen");
    private static final boolean SAMPLES = Boolean.getBoolean("gtl.enhancedcore.woodlandSamples");
    private static final boolean CHECK_ALL_MARKERS = Boolean.getBoolean("gtl.enhancedcore.woodlandCheckAllMarkers");
    private static final boolean UPGRADE = SAMPLES && Boolean.getBoolean("gtl.enhancedcore.woodlandUpgrade");
    private final List<Map<String, Object>> tierSpace = new ArrayList<>();
    private static final PlotSettings SETTINGS = PlotSettings.fileCampus(PRESET);
    private record Site(String id, BlockPos at, Direction front, Direction up, boolean module) {}
    private record Result(String id, String at, boolean module, boolean formed, String detail) {}
    private record View(String name, double x, double y, double z, double targetX, double targetY, double targetZ,
                        long time, boolean labels, String atlas) {}
    private record Plant(String id, int x, int y, int z) {}
    private final List<Site> sites = new ArrayList<>();
    private final Map<BlockPos, FileCampus.ControllerMarker> samples = new LinkedHashMap<>();
    private final List<Result> results = new ArrayList<>();
    private final Set<Long> tickets = new HashSet<>();
    private volatile boolean started, done;
    private Path root;
    private View[] views = {};
    private int viewIndex, viewTicks, renderedTicks, atlasTicks;
    private boolean surveyed;
    private volatile boolean viewing;
    private int index, delay;
    private Plant[] plants = {};
    private boolean planted;
    private static final boolean REPAIR = Boolean.getBoolean("gtl.enhancedcore.woodlandRepair");
    private static final boolean PRIORITIZE_HOSTS = Boolean.getBoolean("gtl.enhancedcore.woodlandPrioritizeHosts");
    private static final Set<String> CONFLICTED_HOSTS = Set.of("gtceu:molecular_assembler_matrix",
            "gtceu:suprachronal_assembly_line", "gtladditions:space_elevator_mkii", "gtladditions:taixu_turbid_array");
    private boolean repairAttempted;
    private MultiblockControllerMachine current;

    public WoodlandSaveBuilder() {
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
    }

    private void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (done) {
            done = false;
            mc.level.disconnect();
            mc.clearLevel();
            mc.stop();
            return;
        }
        if (viewing) {
            photograph(mc);
            return;
        }
        if (started || mc.getOverlay() != null || mc.screen == null || mc.level != null) return;
        root = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(root.resolve("woodland-save.marker"))) return;
        started = true;
        try {
            if (Files.isRegularFile(root.resolve("views.json"))) {
                try (var reader = Files.newBufferedReader(root.resolve("views.json"))) {
                    views = new GsonBuilder().create().fromJson(reader, View[].class);
                }
                Files.createDirectories(root.resolve("screenshots"));
            }
            if (SAMPLES && (!INSPECT || REOPEN)) throw new IllegalStateException("Samples require a fresh inspection world");
            if (!INSPECT) plan();
            else {
                if (SAMPLES) try (var reader = Files.newBufferedReader(root.resolve("woodland-samples.json"))) {
                    var keys = List.of(new GsonBuilder().create().fromJson(reader, String[].class));
                    var requested = new HashSet<>(keys);
                    if (keys.isEmpty() || keys.size() != requested.size()) throw new IllegalArgumentException("Empty or duplicate samples");
                    for (var marker : FileCampus.of(PRESET).markers()) {
                        var p = marker.plot();
                        boolean module = !marker.host().isEmpty();
                        String key = (module ? marker.host() + "/slot-" : p.id() + "#") + (p.slotIndex() + 1);
                        boolean build = requested.remove(key);
                        if (!build && !CHECK_ALL_MARKERS) continue;
                        var pos = new BlockPos(p.controllerX(), SETTINGS.surfaceY() + p.controllerY(), p.controllerZ());
                        if (samples.put(pos, marker) != null) throw new IllegalArgumentException("Overlapping sample " + key);
                        if (!build) continue;
                        sites.add(new Site(p.id(), pos, Direction.byName(marker.frontFacing()),
                                Direction.byName(marker.upwardsFacing()), module));
                    }
                    if (!requested.isEmpty()) throw new IllegalArgumentException("Unknown sample(s) " + requested);
                }
                viewing = sites.isEmpty();
            }
            if (Files.isRegularFile(root.resolve("groundcover.json"))) try (var reader = Files.newBufferedReader(root.resolve("groundcover.json"))) {
                plants = new GsonBuilder().create().fromJson(reader, Plant[].class);
            }
            if (REOPEN) {
                if (!Files.isRegularFile(root.resolve("saves/" + WORLD + "/level.dat"))) throw new IllegalStateException("No populated world to reopen");
                mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
                return;
            }
            if (Files.exists(root.resolve("saves/" + WORLD))) throw new IllegalStateException("World already exists");
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings("自然林湖园区 · 机器展示", GameType.CREATIVE,
                    false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(4122026L, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions().replaceOverworldGenerator(registry,
                                    new PlotChunkGenerator(registry.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS), SETTINGS)));
        } catch (Exception failure) { failure.printStackTrace(); mc.stop(); }
    }

    private void photograph(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.screen != null && !(mc.screen instanceof CampusPlanScreen)
                || mc.getSingleplayerServer() == null) return;
        if (!surveyed && INSPECT && !REOPEN && Boolean.getBoolean("gtl.enhancedcore.woodlandLiveSurvey")) {
            surveyed = true;
            try {
                NaturalWoodlandSurveyProbe.capture(root);
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Cannot capture installed geometry", failure);
            }
        }
        if (viewIndex == views.length) {
            if (INSPECT) try {
                if (!mc.getSingleplayerServer().overworld().isFlat()) throw new IllegalStateException("Campus horizon");
                Files.writeString(root.resolve("woodland-save.json"), new GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("status", results.stream().allMatch(Result::formed) ? "PASS" : "PARTIAL", "sites", results,
                                "views", views, "horizon", mc.level.getLevelData().getHorizonHeight(mc.level),
                                "clearColorScale", mc.level.getLevelData().getClearColorScale())));
            } catch (Exception error) { throw new IllegalStateException(error); }
            if (INSPECT) { viewing = false; done = true; }
            else if (viewTicks++ == 0) mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(player.serverLevel(), 0.5, SETTINGS.surfaceY() + 1.0, 6.5, 180, 0);
                done = true;
            });
            return;
        }
        var view = views[viewIndex];
        if (++viewTicks == 1) {
            mc.options.hideGui = !view.labels && view.atlas == null;
            var server = mc.getSingleplayerServer();
            if (mc.options.renderDistance().get() != VIEW_DISTANCE) mc.options.renderDistance().set(VIEW_DISTANCE);
            mc.options.broadcastOptions();
            server.execute(() -> {
                server.getPlayerList().setViewDistance(VIEW_DISTANCE);
                var player = server.getPlayerList().getPlayers().getFirst();
                player.serverLevel().setDayTime(view.time > 0 ? view.time : 3400);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(player.serverLevel(), view.x, view.y, view.z,
                        (float) Math.toDegrees(Math.atan2(view.x - view.targetX, view.targetZ - view.z)),
                        (float) Math.toDegrees(Math.atan2(view.y - view.targetY, Math.hypot(view.targetX - view.x, view.targetZ - view.z))));
            });
            return;
        }
        if (viewTicks > 1200) throw new IllegalStateException("View timed out: " + view.name);
        if (viewTicks < 140 || Math.abs(mc.player.getX() - view.x) > 1 || Math.abs(mc.player.getZ() - view.z) > 1
                || !mc.level.hasChunk((int) Math.floor(view.targetX) >> 4, (int) Math.floor(view.targetZ) >> 4)) return;
        renderedTicks = mc.levelRenderer.hasRenderedAllChunks() && mc.levelRenderer.countRenderedChunks() > 16 ? renderedTicks + 1 : 0;
        if (renderedTicks < 6 && (viewTicks < 360 || mc.levelRenderer.countRenderedChunks() <= 16)) return;
        if (view.atlas != null && (atlasTicks++ < 60 || !atlasReady(mc))) {
            if (atlasTicks == 1) {
                var screen = new CampusPlanScreen(null, SETTINGS);
                mc.setScreen(screen);
                ((net.minecraft.client.gui.screens.Screen) screen).children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow().setValue(view.atlas);
            }
            return;
        }
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(root.resolve("screenshots/" + view.name + ".png"));
        } catch (Exception error) { throw new IllegalStateException(error); }
        if (view.atlas != null) mc.setScreen(null);
        viewIndex++;
        viewTicks = renderedTicks = atlasTicks = 0;
    }

    private static boolean atlasReady(Minecraft mc) {
        if (!(mc.screen instanceof CampusPlanScreen screen)) return false;
        try {
            var field = CampusPlanScreen.class.getDeclaredField("map");
            field.setAccessible(true);
            return ((com.gtl.enhancedcore.client.plot.PlotPreviewRenderer.AtlasCached) field.get(screen)).ready();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot check the campus map", failure);
        }
    }

    private void plan() throws Exception {
        var campus = FileCampus.of(PRESET);
        var explicitModuleHosts = new HashSet<String>();
        for (var marker : campus.markers()) {
            if (!marker.host().isEmpty()) explicitModuleHosts.add(marker.host());
        }
        try (var reader = Files.newBufferedReader(root.resolve("campus-machines.json"))) {
            var modules = new HashMap<String, com.google.gson.JsonArray>();
            for (var reservation : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("reservations")) {
                var r = reservation.getAsJsonObject();
                if (r.has("modules")) modules.put(r.get("id").getAsString(), r.getAsJsonArray("modules"));
            }
            for (var marker : campus.markers()) {
                var p = marker.plot();
                var at = new BlockPos(p.controllerX(), SETTINGS.surfaceY() + p.controllerY(), p.controllerZ());
                var front = Direction.byName(marker.frontFacing());
                var up = Direction.byName(marker.upwardsFacing());
                sites.add(new Site(p.id(), at, front, up, !marker.host().isEmpty()));
                if (marker.host().isEmpty() && modules.containsKey(p.id())
                        && !explicitModuleHosts.contains(p.id() + "#" + (p.slotIndex() + 1))
                        && !p.id().endsWith(":light_hunter_space_station") && !p.id().endsWith(":suprachronal_assembly_line")) {
                    if (front != Direction.NORTH || up != Direction.UP) throw new IllegalStateException(p.id());
                    for (var entry : modules.get(p.id())) {
                        var m = entry.getAsJsonObject(); var xyz = m.getAsJsonArray("controller");
                        sites.add(new Site(m.get("id").getAsString(), at.offset(xyz.get(0).getAsInt(), xyz.get(1).getAsInt(), xyz.get(2).getAsInt()),
                                Direction.byName(m.get("front").getAsString()), Direction.byName(m.get("up").getAsString()), true));
                    }
                }
            }
        }
        if (sites.stream().filter(s -> !s.module).count() != campus.plots().size()) throw new IllegalStateException("Missing fixed positions");
        if (sites.stream().map(Site::at).distinct().count() != sites.size()) throw new IllegalStateException("Duplicate controller positions");
    }

    // Inspect pending block-entity data before a host build can replace any of its module markers.
    private boolean verifyMarkers(ServerLevel level) throws java.io.IOException {
        var checks = new ArrayList<Map<String, Object>>();
        boolean valid = true;
        for (var entry : samples.entrySet()) {
            var pos = entry.getKey();
            var expected = entry.getValue();
            var plot = expected.plot();
            var row = new LinkedHashMap<String, Object>();
            row.put("id", plot.id());
            row.put("at", pos.toShortString());
            boolean match = false;
            if (level.getBlockEntity(pos) instanceof VirtualMarkerBlockEntity marker) {
                row.put("actual", marker.machineId());
                row.put("slotIndex", marker.slotIndex());
                row.put("size", List.of(marker.width(), marker.height(), marker.depth()));
                row.put("front", marker.frontFacing());
                row.put("up", marker.upwardsFacing());
                match = plot.id().equals(marker.machineId()) && plot.slotIndex() == marker.slotIndex()
                        && expected.frontFacing().equals(marker.frontFacing()) && expected.upwardsFacing().equals(marker.upwardsFacing())
                        && plot.width() == marker.width() && plot.height() == marker.height() && plot.depth() == marker.depth();
            }
            row.put("match", match);
            checks.add(row);
            valid &= match;
        }
        Files.writeString(root.resolve("woodland-markers.json"), new GsonBuilder().setPrettyPrinting().create().toJson(checks));
        return valid;
    }

    // Inspect every authored tier cell in the untouched terrain before a fixture can clear air.
    // Only the generated controller marker itself is allowed to occupy a required cell.
    private void measureTiers(ServerLevel level, Site site) {
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(site.id));
        var entity = def.getBlockEntityType().create(site.at, def.defaultBlockState());
        if (!(entity instanceof IMachineBlockEntity be)
                || !(be.getMetaMachine() instanceof IStructureTierMachine series)) return;
        var layout = series.getStructureTierTrait().getLayout();
        var plot = samples.get(site.at).plot();
        for (int tier = 0; tier <= layout.getMaxTier(); tier++) {
            int cells = 0, blocked = 0;
            BlockPos first = null;
            for (int cell : layout.cells(tier)) {
                cells++;
                var pos = site.at.offset(layout.offset(cell, site.front, site.up, false));
                if (!plot.contains(pos.getX(), pos.getZ()) || level.isOutsideBuildHeight(pos)
                        || !pos.equals(site.at) && !level.isEmptyBlock(pos)) {
                    blocked++;
                    if (first == null) first = pos;
                }
            }
            var row = new LinkedHashMap<String, Object>();
            row.put("id", site.id);
            row.put("tier", tier);
            row.put("requiredCells", cells);
            row.put("blocked", blocked);
            row.put("clear", blocked == 0);
            if (first != null) row.put("first", first.toShortString());
            tierSpace.add(row);
        }
    }

    // Replace the preview's low-voltage hatches only after building each extension.
    // Both reactors retain their original energy checks and activation rules.
    private static boolean changeFusionHatches(ServerLevel level, MultiblockControllerMachine machine, int voltage) {
        var allowed = PartAbility.INPUT_ENERGY.getBlockRange(voltage, voltage);
        var replacement = allowed.stream().min(Comparator.comparingInt((Block item) ->
                blockId(item).equals("gtceu:" + GTValues.VN[voltage].toLowerCase(Locale.ROOT)
                        + "_energy_input_hatch") ? 0 : 1).thenComparing(WoodlandSaveBuilder::blockId)).orElseThrow();
        var old = new HashSet<>(PartAbility.INPUT_ENERGY.getBlockRange(GTValues.LuV, GTValues.MAX));
        old.addAll(PartAbility.INPUT_LASER.getBlockRange(GTValues.LuV, GTValues.MAX));
        var layout = ((IStructureTierMachine) machine).getStructureTierTrait().getLayout();
        int count = 0, found = 0;
        for (int cell : layout.cells(0)) {
            var pos = layout.position(cell, machine, machine.isFlipped());
            var original = level.getBlockState(pos);
            if (!old.contains(original.getBlock())) continue;
            found++;
            if (original.is(replacement)) continue;
            var next = replacement.defaultBlockState();
            if (original.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty from
                    && replacement.getStateDefinition().getProperty("facing") instanceof DirectionProperty to
                    && to.getPossibleValues().contains(original.getValue(from))) {
                next = next.setValue(to, original.getValue(from));
            }
            level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            count++;
        }
        if (found == 0) throw new IllegalStateException("Cannot locate the fusion preview energy sockets");
        if (count > 0) System.out.println("Woodland fusion upgrade " + count + " x " + blockId(replacement));
        return count > 0;
    }

    private void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done || viewing || !started || sites.isEmpty() || !event.getServer().isSingleplayer()) return;
        var server = event.getServer();
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        var level = server.overworld();
        if (!planted) {
            if (SAMPLES) try {
                if (!verifyMarkers(level)) throw new IllegalStateException("Invalid sample markers; see woodland-markers.json");
                if (UPGRADE) {
                    for (Site site : sites) measureTiers(level, site);
                    Files.writeString(root.resolve("woodland-upgrade-space.json"),
                            new GsonBuilder().setPrettyPrinting().create().toJson(tierSpace));
                    if (tierSpace.stream().anyMatch(r -> !Boolean.TRUE.equals(r.get("clear"))))
                        throw new IllegalStateException("Building space obstructed before sample construction");
                }
            } catch (Exception failure) {
                failure.printStackTrace();
                done = true;
                return;
            }
            planted = true;
            for (Plant plant : plants) {
                var pos = new BlockPos(plant.x, plant.y, plant.z);
                if (level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK))
                    level.setBlock(pos, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(new ResourceLocation(plant.id)).defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        if (index >= sites.size()) {
            try {
                if (server.getWorldData() instanceof net.minecraft.world.level.storage.PrimaryLevelData data) data.withConfirmedWarning(true);
                server.saveEverything(false, true, true);
                Files.writeString(root.resolve(INSPECT ? "woodland-samples-result.json" : "woodland-save.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(
                        Map.of("status", results.stream().allMatch(Result::formed) ? "PASS" : "PARTIAL", "sites", results)));
            } catch (Exception failure) { failure.printStackTrace(); }
            if (views.length == 0) done = true;
            else viewing = true;
            return;
        }
        var site = sites.get(index);
        try {
            if (current == null) {
                boolean rebuild = PRIORITIZE_HOSTS && CONFLICTED_HOSTS.contains(site.id);
                current = REOPEN && !rebuild ? load(level, site) : build(level, site);
                delay = 0;
                repairAttempted = false;
            }
            if (++delay <= 2) return;
            // An async pattern check can hold this lock while it waits for a server chunk.
            // Let the server service the chunk request before retrying the same inspection.
            var lock = current.getPatternLock();
            if (!lock.tryLock()) {
                --delay;
                return;
            }
            boolean formed;
            try {
                if (!current.isFormed() || current.getMultiblockState().hasError()) {
                    ((StructureSearchFormationInvoker) current).enhancedcore$updateStructure(level, false, "formation");
                }
                if (SAMPLES && !site.module && !repairAttempted && delay >= 5
                        && (!current.isFormed() || current.getMultiblockState().hasError())) {
                    repairAttempted = true;
                    correctSample(level, site, current);
                    return;
                }
                if (!SAMPLES && REPAIR && !repairAttempted && delay >= 5) {
                    repairAttempted = true;
                    if (site.id.endsWith(":distillation_tower") || site.id.endsWith(":evaporation_plant")
                            || site.id.endsWith(":large_distillery") || site.id.endsWith(":dimension_focus_infinity_crafting_array")) {
                        repair(level, site, current);
                        return;
                    }
                }
                formed = current.isFormed() && !current.getMultiblockState().hasError()
                        && (!REOPEN || current.checkPatternWithLock());
            } finally {
                lock.unlock();
            }
            if (formed) {
                var tier = current instanceof IStructureTierMachine m ? m.getStructureTierTrait() : null;
                if (UPGRADE && tier != null && tier.getStructureTier() < tier.getLayout().getMaxTier()) {
                    var player = server.getPlayerList().getPlayers().getFirst();
                    // These controllers require an actual nearby player even in creative mode.
                    var approach = site.at.relative(site.front, 3);
                    if (player.distanceToSqr(site.at.getCenter()) > 36) {
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                        player.teleportTo(level, approach.getX() + .5, approach.getY(), approach.getZ() + .5,
                                site.front.getOpposite().toYRot(), 0);
                        return;
                    }
                    int previous = tier.getStructureTier();
                    if (tier.getUnlockedTier() <= previous) {
                        var reply = tier.unlock(player);
                        if (tier.getUnlockedTier() <= previous)
                            throw new IllegalStateException("Creative unlock stopped at " + previous + " "
                                    + reply.stream().map(m -> m.getString()).toList());
                    }
                    var settings = new org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting();
                    settings.setNoHatchMode(false);
                    tier.autoBuild(player, settings);
                    if (site.id.equals("gtl_enhancedcore:fusion_reactor_series")
                            || site.id.equals("gtl_enhancedcore:compressed_fusion_reactor_series")) {
                        if ((previous == 2 || previous == 3)
                                && changeFusionHatches(level, current, previous == 2 ? GTValues.UV : GTValues.UEV)) {
                            // The stage 3 and 4 energy ranges of the regular reactor do not intersect.
                            // After the last hatch swap let GT re-form from the whole unlocked structure.
                            delay = -6;
                            return;
                        }
                    }
                    var activated = tier.activate(player.blockPosition());
                    if (tier.getStructureTier() <= previous)
                        throw new IllegalStateException("Creative activation stopped at " + previous
                                + ", missing cells=" + activated.getCells().size() + ", chunks=" + activated.getChunks().size()
                                + ", " + activated.getMessages().stream().map(m -> m.getString()).toList());
                    delay = 0;
                    return;
                }
                record(level, site, true, tier == null ? "native" : "native tier=" + tier.getStructureTier() + "/" + tier.getUnlockedTier());
            } else if (delay >= 18) {
                var state = current.getMultiblockState();
                if (delay < 100 && (state.error == null || state.error == MultiblockState.UNINIT_ERROR || state.error == MultiblockState.UNLOAD_ERROR)) return;
                if (state.error == null || state.error == MultiblockState.UNINIT_ERROR || state.error == MultiblockState.UNLOAD_ERROR) {
                    var probe = new MultiblockState(level, site.at);
                    var matched = current.getPattern().checkPatternAt(probe, site.at, current.getFrontFacing(), current.getUpwardsFacing(), false, false);
                    record(level, site, false, "native async not formed; isolated match=" + matched + " " + describe(probe));
                } else {
                    record(level, site, false, describe(state));
                }
            }
        } catch (Exception failure) {
            failure.printStackTrace();
            record(level, site, false, failure.toString());
        }
    }

    private static String describe(MultiblockState state) {
        var error = state.error;
        if (error == null) return "no pattern error";
        if (error == MultiblockState.UNLOAD_ERROR || error == MultiblockState.UNINIT_ERROR) return error == MultiblockState.UNLOAD_ERROR ? "unloaded" : "uninitialized";
        var pos = error.getPos();
        return error.getClass().getSimpleName() + " " + error.getErrorInfo().getString() + " at " + pos
                + " block=" + state.world.getBlockState(pos) + " candidates=" + error.getCandidates().stream()
                .map(group -> group.stream().limit(5).map(Object::toString).toList().toString()).limit(4).toList();
    }

    private static String blockId(Block block) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    private static Stream<Block> candidates(SimplePredicate predicate) {
        return predicate.getCandidates().stream().map(stack -> stack.getItem())
                .filter(BlockItem.class::isInstance).map(BlockItem.class::cast).map(BlockItem::getBlock);
    }

    private static Block casing(TraceabilityPredicate cell) {
        return Stream.concat(cell.common.stream(), cell.limited.stream())
                .flatMap(WoodlandSaveBuilder::candidates)
                .filter(b -> !(b instanceof IMachineBlock) && !b.defaultBlockState().isAir() && !b.defaultBlockState().hasBlockEntity())
                .min(Comparator.comparingInt(b -> blockId(b).contains("casing") ? 0 : 1)).orElse(null);
    }

    private static int hatchPriority(Block block) {
        var id = blockId(block);
        if (id.startsWith("gtceu:lv_")) return 0;
        if (id.startsWith("gtceu:ulv_")) return 1;
        if (id.startsWith("gtceu:mv_")) return 2;
        if (id.startsWith("gtceu:hv_")) return 3;
        return id.startsWith("gtceu:") ? 4 : 5;
    }

    // A global minimum may point to the last checked cell instead of an eligible port.
    private static BlockPos findCasing(ServerLevel level, Site site, MultiblockControllerMachine machine,
                                       BlockPattern pattern, SimplePredicate required) {
        var access = (BlockPatternAccessor) pattern;
        var grid = access.gtlEnhancedcore$getBlockMatches();
        var center = access.enhanced$getCenterOffset();
        var front = machine.getFrontFacing();
        var up = machine.getUpwardsFacing();
        var anchor = access.enhanced$chamberOffset(center[0], center[1], center[4], front, up, machine.isFlipped());
        for (int z = 0, depth = 0; z < grid.length; z++) {
            for (int repeat = 0; repeat < pattern.aisleRepetitions[z][0]; repeat++, depth++) {
                for (int y = 0; y < grid[z].length; y++) for (int x = 0; x < grid[z][y].length; x++) {
                    var cell = grid[z][y][x];
                    if (!cell.limited.contains(required) && !cell.common.contains(required)) continue;
                    var offset = access.enhanced$chamberOffset(x, y, depth, front, up, machine.isFlipped());
                    var pos = site.at.offset(offset.subtract(anchor));
                    if (!pos.equals(site.at) && level.getBlockState(pos).getBlock() == casing(cell)) return pos;
                }
            }
        }
        return null;
    }

    // Reconcile only the preview's port counts. The next native server update decides formation.
    private static void correctSample(ServerLevel level, Site site, MultiblockControllerMachine machine) {
        var lock = machine.getPatternLock();
        lock.lock();
        try {
            var pattern = machine.getPattern();
            var seen = new HashSet<String>();
            for (int step = 0; step < 96; step++) {
                var probe = new MultiblockState(level, site.at);
                if (pattern.checkPatternAt(probe, site.at, machine.getFrontFacing(), machine.getUpwardsFacing(), false, false)) return;
                if (!(probe.error instanceof SinglePredicateError error)) return;
                var pos = error.getPos().immutable();
                boolean atCell = pos.equals(probe.getPos()) && !pos.equals(site.at) && probe.predicate != null;
                boolean eligible = atCell && (probe.predicate.limited.contains(error.predicate)
                        || probe.predicate.common.contains(error.predicate));
                Block replacement;
                if (error.type == 0 || error.type == 2) { // Global or per-layer maximum.
                    var existing = level.getBlockState(pos).getBlock();
                    if (!atCell || !(existing instanceof IMachineBlock mb)
                            || mb.getDefinition() instanceof MultiblockMachineDefinition) return;
                    // An addon's maintenance hatch can match a nested rule without appearing in its display stacks.
                    // Test the actual block on the disposable probe without incrementing the limit again.
                    boolean maintenance = PartAbility.MAINTENANCE.isApplicable(existing)
                            && error.predicate.predicate.test(probe);
                    if (!maintenance && (!eligible || candidates(error.predicate).noneMatch(b -> b == existing))) return;
                    replacement = casing(probe.predicate);
                } else if (error.type == 1 || error.type == 3) { // Global or per-layer minimum.
                    if (!eligible || level.getBlockState(pos).getBlock() != casing(probe.predicate)) {
                        if (error.type == 3) return; // Never guess a different layer.
                        pos = findCasing(level, site, machine, pattern, error.predicate);
                    }
                    replacement = candidates(error.predicate)
                            .filter(b -> b instanceof IMachineBlock mb && !(mb.getDefinition() instanceof MultiblockMachineDefinition))
                            .min(Comparator.comparingInt(WoodlandSaveBuilder::hatchPriority)
                                    .thenComparing(WoodlandSaveBuilder::blockId)).orElse(null);
                } else return;
                if (pos == null || replacement == null || !seen.add(pos.toShortString() + blockId(replacement))) return;
                var state = replacement.defaultBlockState();
                if (replacement.getStateDefinition().getProperty("facing") instanceof DirectionProperty facing) {
                    var target = pos;
                    var outside = Stream.of(Direction.NORTH, Direction.WEST, Direction.EAST, Direction.SOUTH, Direction.UP, Direction.DOWN)
                            .filter(d -> facing.getPossibleValues().contains(d) && level.isEmptyBlock(target.relative(d)))
                            .findFirst().orElse(state.getValue(facing));
                    state = state.setValue(facing, outside);
                }
                var old = level.getBlockState(pos);
                if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return;
                System.out.println("WOODLAND REPAIR " + site.id + " " + pos + " " + blockId(old.getBlock())
                        + " -> " + blockId(replacement) + " predicate=" + error.type);
            }
        } finally { lock.unlock(); }
    }

    private static void repair(ServerLevel level, Site site, MultiblockControllerMachine machine) {
        var probe = new MultiblockState(level, site.at);
        boolean module = site.id.endsWith(":dimension_focus_infinity_crafting_array");
        for (int i = 0; i < 32; i++) {
            if (machine.getPattern().checkPatternAt(probe, site.at, machine.getFrontFacing(), machine.getUpwardsFacing(), false, false)) return;
            var error = probe.error;
            if (error == null || error == MultiblockState.UNLOAD_ERROR || error == MultiblockState.UNINIT_ERROR) return;
            var pos = error.getPos();
            System.out.println("WOODLAND DETAIL " + site.at + " " + describe(probe));
            // Limit corrections to missing fluid outputs. Module mismatches are diagnosed without touching adjacent shells.
            if (module || !(error instanceof SinglePredicateError) || pos.equals(site.at) || level.getBlockState(pos).hasBlockEntity()) return;
            var hatch = error.getCandidates().stream().flatMap(List::stream).map(stack -> stack.getItem())
                    .filter(BlockItem.class::isInstance).map(BlockItem.class::cast).map(BlockItem::getBlock)
                    .filter(block -> block instanceof IMachineBlock mb && mb.getDefinition().getId().getPath().equals("lv_output_hatch"))
                    .findFirst().orElse(null);
            if (hatch == null) return;
            var state = hatch.defaultBlockState();
            if (state.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty facing) {
                var outside = Arrays.stream(new Direction[]{Direction.NORTH, Direction.WEST, Direction.EAST, Direction.SOUTH})
                        .filter(dir -> level.isEmptyBlock(pos.relative(dir))).findFirst().orElse(Direction.NORTH);
                state = state.setValue(facing, outside);
            }
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private void record(ServerLevel level, Site site, boolean formed, String detail) {
        var result = new Result(site.id, site.at.toShortString(), site.module, formed, detail);
        results.add(result);
        System.out.println("WOODLAND " + (++index) + "/" + sites.size() + " " + result);
        for (long packed : tickets) level.setChunkForced(ChunkPos.getX(packed), ChunkPos.getZ(packed), false);
        tickets.clear();
        current = null;
    }

    // Translate the native north/up preview into the reserved orientation, including vertical modules.
    private static BlockPos rotate(BlockPos vector, Direction front, Direction up) {
        var back = front.getOpposite().getNormal(); var top = up.getNormal();
        var right = top.cross(back);
        return new BlockPos(right.multiply(vector.getX()).offset(top.multiply(vector.getY())).offset(back.multiply(vector.getZ())));
    }
    private static Direction rotate(Direction facing, Direction front, Direction up) {
        var vec = facing.getNormal(); var rotated = rotate(new BlockPos(vec), front, up);
        return Direction.fromDelta(rotated.getX(), rotated.getY(), rotated.getZ());
    }

    private void loadBounds(ServerLevel level, BlockPos a, BlockPos b) {
        for (int cx = Math.min(a.getX(), b.getX()) >> 4; cx <= Math.max(a.getX(), b.getX()) >> 4; cx++)
            for (int cz = Math.min(a.getZ(), b.getZ()) >> 4; cz <= Math.max(a.getZ(), b.getZ()) >> 4; cz++) {
                tickets.add(ChunkPos.asLong(cx, cz));
                level.setChunkForced(cx, cz, true);
            }
    }

    private MultiblockControllerMachine load(ServerLevel level, Site site) {
        level.getChunkAt(site.at);
        if (!(MetaMachine.getMachine(level, site.at) instanceof MultiblockControllerMachine machine)
                || !machine.getDefinition().getId().toString().equals(site.id)) throw new IllegalStateException("Saved controller missing or wrong kind");
        var pattern = machine instanceof IStructureTierMachine tiered ? tiered.getStructureTierTrait().getLayout().getPattern()
                : machine.getPattern();
        var access = (BlockPatternAccessor) pattern;
        var grid = access.gtlEnhancedcore$getBlockMatches();
        var center = access.enhanced$getCenterOffset();
        var front = machine.getFrontFacing(); var up = machine.getUpwardsFacing();
        var anchor = access.enhanced$chamberOffset(center[0], center[1], center[4], front, up, machine.isFlipped());
        var near = access.enhanced$chamberOffset(0, 0, 0, front, up, machine.isFlipped());
        var far = access.enhanced$chamberOffset(grid[0][0].length - 1, grid[0].length - 1,
                Arrays.stream(pattern.aisleRepetitions).mapToInt(r -> r[1]).sum() - 1, front, up, machine.isFlipped());
        var a = site.at.offset(near.subtract(anchor)); var b = site.at.offset(far.subtract(anchor));
        loadBounds(level, a, b);
        return machine;
    }

    private static boolean isOtherController(ServerLevel level, Site site, BlockPos at) {
        return PRIORITIZE_HOSTS && !at.equals(site.at) && level.getBlockState(at).getBlock() instanceof IMachineBlock other
                && other.getDefinition() instanceof MultiblockMachineDefinition;
    }

    private MultiblockControllerMachine build(ServerLevel level, Site site) {
        var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(site.id));
        if (definition == null) throw new IllegalStateException("Unregistered machine");
        var pattern = definition.getPatternFactory().get();
        var initial = definition.defaultBlockState();
        var facingProperty = (DirectionProperty) initial.getBlock().getStateDefinition().getProperty("facing");
        Direction front = site.front;
        if (facingProperty != null && !facingProperty.getPossibleValues().contains(front)) front = initial.getValue(facingProperty);
        Direction up = site.up.getAxis() == front.getAxis() ? Direction.NORTH : site.up;
        Direction machineUp = up == Direction.UP ? Direction.NORTH : up;
        var repetitions = Arrays.stream(pattern.aisleRepetitions).mapToInt(r -> r[0]).toArray();
        // GT's research station fixture has separate energy and computation hatches. A multi-ability
        // preview part can satisfy both counts without exposing the provider checked on formation.
        var preview = SAMPLES && definition == GTResearchMachines.RESEARCH_STATION
                ? definition.getMatchingShapes().getFirst().getBlocks() : pattern.getPreview(repetitions);
        BlockPos anchor = null;
        lookup: for (int x = 0; x < preview.length; x++) for (int y = 0; y < preview[x].length; y++)
            for (int z = 0; z < preview[x][y].length; z++) {
                var info = preview[x][y][z];
                if (info != null && info.getBlockState().is(definition.getBlock())) { anchor = new BlockPos(x, y, z); break lookup; }
            }
        if (anchor == null) throw new IllegalStateException("Native preview has no controller");
        var access = (BlockPatternAccessor) pattern;
        var grid = access.gtlEnhancedcore$getBlockMatches();
        var far = access.enhanced$chamberOffset(grid[0][0].length - 1, grid[0].length - 1,
                Arrays.stream(repetitions).sum() - 1, Direction.NORTH, Direction.UP, false);
        var min = new BlockPos(Math.min(far.getX(), 0), Math.min(far.getY(), 0), Math.min(far.getZ(), 0));
        var a = rotate(anchor.multiply(-1), front, up).offset(site.at);
        var b = rotate(new BlockPos(preview.length - 1, preview[0].length - 1, preview[0][0].length - 1).subtract(anchor),
                front, up).offset(site.at);
        if (Math.min(a.getY(), b.getY()) < level.getMinBuildHeight() || Math.max(a.getY(), b.getY()) >= level.getMaxBuildHeight())
            throw new IllegalStateException("Native structure exceeds build height: " + a + " through " + b);
        loadBounds(level, a, b);
        // Generated markers own pending block-entity NBT; resolve and remove it while the marker block still exists.
        level.getBlockEntity(site.at);
        level.setBlock(site.at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.removeBlockEntity(site.at);
        // Only empty cells required by the pattern are cleared; unrestricted cells keep park scenery.
        for (int z = 0, depth = 0; z < grid.length; z++) for (int repeat = 0; repeat < repetitions[z]; repeat++, depth++)
            for (int y = 0; y < grid[z].length; y++) for (int x = 0; x < grid[z][y].length; x++) if (grid[z][y][x].isAir()) {
                var p = access.enhanced$chamberOffset(x, y, depth, Direction.NORTH, Direction.UP, false).subtract(min).subtract(anchor);
                var at = site.at.offset(rotate(p, front, up));
                if (!level.isEmptyBlock(at) && !isOtherController(level, site, at))
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        for (int x = 0; x < preview.length; x++) for (int y = 0; y < preview[x].length; y++)
            for (int z = 0; z < preview[x][y].length; z++) {
                BlockInfo info = preview[x][y][z];
                if (info == null || info.getBlockState().isAir()) continue;
                var p = new BlockPos(x, y, z);
                var at = site.at.offset(rotate(p.subtract(anchor), front, up));
                if (isOtherController(level, site, at)) continue;
                var state = info.getBlockState();
                if (up == Direction.UP && front.getAxis().isHorizontal()) state = state.rotate(switch (front) {
                    case EAST -> Rotation.CLOCKWISE_90;
                    case SOUTH -> Rotation.CLOCKWISE_180;
                    case WEST -> Rotation.COUNTERCLOCKWISE_90;
                    default -> Rotation.NONE;
                });
                if (p.equals(anchor)) {
                    if (facingProperty != null) state = state.setValue(facingProperty, front);
                    if (state.hasProperty(IMachineBlock.UPWARDS_FACING_PROPERTY))
                        state = state.setValue(IMachineBlock.UPWARDS_FACING_PROPERTY, machineUp);
                } else if (state.hasBlockEntity() && info.getBlockEntity(p) instanceof IMachineBlockEntity template
                        && state.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty partFacing) {
                    var facing = rotate(template.getMetaMachine().getFrontFacing(), front, up);
                    if (partFacing.getPossibleValues().contains(facing)) state = state.setValue(partFacing, facing);
                }
                level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        var machine = (MultiblockControllerMachine) MetaMachine.getMachine(level, site.at);
        if (!UPGRADE && machine instanceof IStructureTierMachine tiered) {
            var tier = tiered.getStructureTierTrait();
            var player = level.getServer().getPlayerList().getPlayers().getFirst();
            while (tier.getUnlockedTier() < tier.getLayout().getMaxTier()) {
                int previous = tier.getUnlockedTier();
                tier.unlock(player);
                if (tier.getUnlockedTier() == previous) break;
            }
        }
        return machine;
    }
}
