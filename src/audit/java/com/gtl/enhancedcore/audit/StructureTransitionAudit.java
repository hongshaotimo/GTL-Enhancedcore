package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoWrapper;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPreparation;
import com.gtl.enhancedcore.client.preview.PreviewMaterialAccess;
import com.gtl.enhancedcore.client.preview.PreviewPatternMemory;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtladd.gtladditions.api.client.scene.PartKey;
import com.gtladd.gtladditions.api.client.scene.SceneRendering;
import com.gtladd.gtladditions.client.render.scene.SceneFrameState;
import com.gtladd.gtladditions.common.machine.multiblock.controller.HeartOfTheCosmos;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

/** Isolated world: natural renderer dispatch, synthetic ADD animation state; real press break/repair. */
@Mod("enhancedcore_audit")
public final class StructureTransitionAudit {
    private static final BlockPos POS = new BlockPos(0, 70, 0), PRESS = new BlockPos(0, 64, -83);
    private static final String[] ADD = {"heart_of_the_cosmos", "arcanic_astrograph"};
    private static final String[] PAGES = {"gtl_enhancedcore:dragon_field_proliferation_core",
            "gtl_enhancedcore:dragon_field_proliferation_core", "gtl_enhancedcore:stellar_confinement_fusion_reactor",
            AddHubFixture.ID};
    private static final int[] VIEWS = {46, 92, 24, 46, 22, 92, 22};
    private final List<Object> views = new ArrayList<>(), repairs = new ArrayList<>(), pages = new ArrayList<>();
    private final List<Long> intervals = new ArrayList<>();
    private long showNanos, initialLayout;
    private volatile long frameStart;
    private volatile boolean sampling;
    private final Map<String, Integer> samples = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile long built;
    private Map<String, Object> cold = Map.of();
    private int stage, view, ticks, cycles, index, settled, missed;
    private long start, last, ready, complete, limit;
    private volatile long changed, setCost, serverSeen;
    private volatile boolean observe, expected;
    private Path dir;
    private CompletableFuture<Void> work;
    private BlockPos remove;
    private BlockState restore;
    private LazyMultiblockPreviewWidget preview;
    private List<PartKey> keys = List.of();
    private WorkableMultiblockMachine active;
    private int valid, submitted;

    public StructureTransitionAudit() {
        MinecraftForge.EVENT_BUS.addListener(this::frame);
        MinecraftForge.EVENT_BUS.addListener(this::capture);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ServerTickEvent e) {
        if (observe && e.phase == TickEvent.Phase.END && serverSeen == 0 && changed != 0
                && MetaMachine.getMachine(e.getServer().overworld(), PRESS) instanceof MultiblockControllerMachine m
                && m.isFormed() == expected) serverSeen = System.nanoTime();
    }

    private void capture(RenderLevelStageEvent event) {
        if (stage != 2 || active == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        if (!(SceneRendering.frame() instanceof SceneFrameState frame)) return;
        keys = frame.getParts().keySet().stream().filter(k -> k.getInstance() == POS.asLong()).toList();
        if (ticks >= 28) { valid++; if (!keys.isEmpty()) submitted++; }
    }

    private void frame(TickEvent.RenderTickEvent event) {
        if (stage < 0 || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.transitionAudit")) return;
        var mc = Minecraft.getInstance();
        try {
            if (stage == 0) {
                if (mc.screen == null || mc.getOverlay() != null) return;
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!dir.getParent().equals(Path.of(System.getProperty("gtl.enhancedcore.previewNavigationRoot")).toAbsolutePath().normalize())
                        || !Files.isRegularFile(dir.resolve("transitions.marker")) || Files.exists(dir.resolve("saves/transitions"))
                        || mc.level != null || !Boolean.getBoolean("gtl.enhancedcore.memoryAuditProductionTicks"))
                    throw new IllegalStateException("Isolated transition audit required");
                mc.options.pauseOnLostFocus = false;
                stage = 1;
                mc.createWorldOpenFlows().createFreshLevel("transitions", new LevelSettings("Transitions", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261215L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.level == null || mc.player == null || mc.getOverlay() != null || mezz.jei.common.Internal.getOptionalJeiRuntime().isEmpty()) return;
            long now = System.nanoTime();
            frameStart = now;
            if (last != 0) { intervals.add(now - last); last = now; }
            if (work != null) { if (!work.isDone()) return; work.join(); work = null; }
            if (limit != 0 && now > limit) throw new AssertionError("Timed out stage="+stage+" view="+view+" cycle="+cycles);
            switch (stage) {
                case 1 -> {
                    if (++ticks < 140) return;
                    mc.setScreen(null); mc.options.hideGui = true; nextView(mc);
                }
                case 2 -> view(mc);
                case 3 -> {
                    if (!pressReady(mc, true)) return;
                    if (initialLayout == 0) initialLayout = now;
                    if (++ticks < 150) return;
                    cold = Map.of("fromBuildEndToLayoutMs", (initialLayout - built) / 1e6,
                            "maxFrameMs", maxFrame(), "frames", intervals.size());
                    last = 0;
                    sampling = false;
                    shot(mc, "press-formed"); transition(mc);
                }
                case 4 -> {
                    if (serverSeen == 0 || !pressReady(mc, expected)) return;
                    if (ready == 0) ready = now;
                    if (now - ready < 900_000_000L) return;
                    observe = false; last = 0;
                    var record = Map.of("formed", expected, "setBlockMs", setCost / 1e6,
                            "serverMs", (serverSeen - changed) / 1e6, "modelReadyMs", (ready - changed) / 1e6,
                            "maxFrameMs", maxFrame(), "frameCount", intervals.size());
                    repairs.add(record); log(record);
                    if (cycles < 2) shot(mc, expected ? "press-repaired" : "press-broken");
                    if (++cycles < 6) transition(mc);
                    else { stage = 5; limit = 0; mc.options.hideGui = false; ticks = 0; }
                }
                case 5 -> {
                    if (++ticks < 50) return;
                    mc.setScreen(null);
                    var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(PAGES[index]));
                    intervals.clear(); start = last = System.nanoTime(); ready = complete = 0; settled = 0;
                    var wrapper = new MultiblockInfoWrapper(def);
                    preview = (LazyMultiblockPreviewWidget) ((ModularWrapper<?>) wrapper).getWidget();
                    var runtime = mezz.jei.common.Internal.getJeiRuntime();
                    runtime.getRecipesGui().showRecipes(runtime.getRecipeManager().getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE), List.of(wrapper), List.of());
                    showNanos = System.nanoTime() - start;
                    stage = 6; limit = start + 60_000_000_000L;
                }
                case 6 -> {
                    if (PreviewPreparation.failed(preview)) throw new AssertionError(PreviewPreparation.snapshot(preview));
                    if (!preview.isReady()) return;
                    if (ready == 0) ready = now;
                    var scene = preview.readyTransferWidget().getPreviewControls().scene();
                    if (scene.getRenderer().isCompiling() || scene.getCore().isEmpty()) { complete = 0; settled = 0; return; }
                    if (complete == 0) complete = now;
                    if (++settled < 90) return;
                    var record = Map.of("id", PAGES[index], "readyMs", (ready-start)/1e6, "meshMs", (complete-start)/1e6,
                            "maxFrameMs", maxFrame(), "blocks", scene.getCore().size(), "phases", PreviewPreparation.snapshot(preview),
                            "frames", intervals.size(), "showMs", showNanos / 1e6, "frameNanos", List.copyOf(intervals));
                    last = 0;
                    var measured = new LinkedHashMap<String, Object>(record);
                    measured.put("content", content(scene.getCore()));
                    pages.add(measured); log(measured.get("content"));
                    shot(mc,"preview-"+index); mc.screen.onClose(); preview = null; ticks = 0; stage = 5; limit = 0;
                    if (++index == PAGES.length) finish(null);
                }
            }
        } catch (Throwable ex) { finish(ex); }
    }

    // Compare independent clients without relying on map order, world offsets or identity hashes.
    private Map<String, Object> content(Collection<BlockPos> shown) throws Exception {
        var widget = preview.readyTransferWidget();
        var patterns = org.gtlcore.gtlcore.api.gui.PatternPreviewWidget.class.getDeclaredField("patterns");
        patterns.setAccessible(true);
        var page = (PreviewMaterialAccess) ((Object[]) patterns.get(widget))[0];
        var machine = ((PreviewPatternMemory) page).enhanced$previewController();
        var origin = page.enhanced$controllerPosition();
        long sceneHash = 0, materialHash = 0, predicateHash = 0;
        for (var pos : shown) sceneHash += mix(pos.subtract(origin).asLong());
        var amounts = new TreeMap<String, Integer>();
        try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(
                Files.newOutputStream(dir.resolve("items-" + index + ".dat.gz")), 65536))) {
            for (var entry : page.enhanced$materials().entrySet()) {
                var key = entry.getValue();
                var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(key.getItem());
                amounts.merge(id.toString(), 1, Integer::sum);
                var rel = entry.getKey().subtract(origin);
                materialHash += mix(rel.asLong() ^ mix(id.hashCode()));
                out.writeInt(rel.getX()); out.writeInt(rel.getY()); out.writeInt(rel.getZ()); out.writeUTF(id.toString());
            }
        }
        for (var pos : page.enhanced$predicates().keySet()) predicateHash += mix(pos.subtract(origin).asLong());
        return Map.of("formed", machine.isFormed(), "positions", sceneHash, "amounts", amounts,
                "materials", page.enhanced$materials().size(), "materialHash", materialHash,
                "predicates", page.enhanced$predicates().size(), "predicatePositions", predicateHash);
    }

    private static long mix(long value) {
        return it.unimi.dsi.fastutil.HashCommon.mix(value);
    }

    private void nextView(Minecraft mc) {
        active = null; keys = List.of(); valid = submitted = ticks = 0; stage = 2;
        limit = System.nanoTime() + 45_000_000_000L;
        server(mc, p -> {
            var level = p.serverLevel(); level.setDayTime(6000);
            p.getAbilities().flying = true; p.onUpdateAbilities();
            if (view == 0 || view == 4) {
                var def = GTRegistries.MACHINES.get(new ResourceLocation("gtladditions", ADD[view < 4 ? 0 : 1]));
                level.setBlockAndUpdate(POS, def.defaultBlockState().setValue(((MetaMachineBlock) def.getBlock()).rotationState.property, Direction.SOUTH));
                level.setBlockAndUpdate(POS.below(), Blocks.IRON_BLOCK.defaultBlockState());
            }
            int d = VIEWS[view]; float pitch = view >= 4 ? 0 : (float) -Math.toDegrees(Math.atan2(115, 105 + d));
            p.connection.teleport(.5, view == 2 ? 98 : 69, d + .5, 180, pitch);
        });
    }

    private void view(Minecraft mc) throws Exception {
        if (!(MetaMachine.getMachine(mc.level, POS) instanceof WorkableMultiblockMachine m)
                || !m.getDefinition().getId().getPath().equals(ADD[view < 4 ? 0 : 1])) return;
        // No direct render call: the registered BE must survive chunk/dispatcher/LOD decisions itself.
        active = m;
        set(MultiblockControllerMachine.class, m,"isFormed",true);
        var logic = m.getRecipeLogic();
        set(RecipeLogic.class, logic, "isActive", true); set(RecipeLogic.class, logic, "status", RecipeLogic.Status.WORKING);
        if (m instanceof HeartOfTheCosmos heart) {
            var trait = heart.getStructureTierTrait(); set(trait.getClass(), trait, "structureTier", trait.getLayout().getMaxTier());
        }
        if (++ticks < 100) return;
        var camera = mc.gameRenderer.getMainCamera(); var be = mc.level.getBlockEntity(POS);
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        var pulse = Class.forName("com.renderpulse.client.BerCullingHelper");
        var eval = Arrays.stream(pulse.getDeclaredMethods()).filter(f -> f.getName().equals("evaluate")).findFirst().orElseThrow();
        var row = new LinkedHashMap<String,Object>(); row.put("view", view); row.put("id", m.getDefinition().getId().toString());
        row.put("distance", camera.getPosition().distanceTo(Vec3.atCenterOf(POS))); row.put("global", renderer.shouldRenderOffScreen(be));
        row.put("native", renderer.shouldRender(be,camera.getPosition())); row.put("pulse", eval.invoke(null,be,renderer,camera).toString());
        row.put("valid", valid); row.put("submitted", submitted);
        var outcomes = keys.stream().map(k -> k.getProvider().getId()+":"+k.getPart()+"="+SceneRendering.lastOutcome(k)).toList();
        row.put("outcomes",outcomes); views.add(row); log(row); shot(mc, "effect-"+view);
        if (valid == 0 || submitted < valid || outcomes.stream().noneMatch(v -> v.contains("=DRAWN"))) missed++;
        if (++view < VIEWS.length) { nextView(mc); return; }
        active = null; stage = 3; ticks = 0; limit = System.nanoTime() + 100_000_000_000L;
        intervals.clear(); last = System.nanoTime();
        if (Boolean.getBoolean("gtl.enhancedcore.profileTransitions")) sampleLongFrames();
        server(mc, p -> {
            var level = p.serverLevel(); level.removeBlock(POS, false); level.removeBlock(POS.below(), false);
            p.connection.teleport(.5, 104, -145, 0, 6);
            for(int x=-9;x<=9;x++) for(int z=-9;z<=9;z++) level.setChunkForced(x,z,true);
            level.setBlockAndUpdate(PRESS, GTLEnhancedcoreMachines.getInfinitySingularityCompressor().defaultBlockState());
            var machine = (MultiblockControllerMachine) MetaMachine.getMachine(level, PRESS);
            machine.setFrontFacing(Direction.NORTH);
            AdvancedBlockPattern.getAdvancedBlockPattern(machine.getPattern()).autoBuild(p, machine.getMultiblockState(), new UltimateTerminalBehavior.AutoBuildSetting());
            built = System.nanoTime(); log("press built");
        });
    }

    // Explicit opt-in, disposable test instance only. Never sample another process or an unrelated thread.
    private void sampleLongFrames() {
        Thread render = Thread.currentThread();
        sampling = true;
        var sampler = new Thread(() -> {
            while (sampling) {
                java.util.concurrent.locks.LockSupport.parkNanos(7_000_000L);
                if (!sampling || System.nanoTime() - frameStart < 30_000_000L) continue;
                var trace = Arrays.stream(render.getStackTrace()).limit(15)
                        .map(f -> f.getClassName() + "." + f.getMethodName()).collect(java.util.stream.Collectors.joining(" > "));
                samples.merge((built == 0 ? "build: " : "formed: ") + trace, 1, Integer::sum);
            }
        }, "Isolated transition audit sampler");
        sampler.setDaemon(true);
        sampler.start();
    }

    private void transition(Minecraft mc) {
        expected = cycles % 2 != 0; ready = serverSeen = changed = 0; observe = true;
        stage = 4; intervals.clear(); last = System.nanoTime(); limit = last + 35_000_000_000L;
        server(mc, p -> {
            var world = p.serverLevel();
            if (remove == null) {
                var machine = (MultiblockControllerMachine) MetaMachine.getMachine(world, PRESS);
                double best = Double.POSITIVE_INFINITY;
                var it = machine.getMultiblockState().cache.iterator();
                while (it.hasNext()) {
                    var pos = BlockPos.of(it.nextLong()); var state = world.getBlockState(pos);
                    if (state.isAir() || state.hasBlockEntity() || pos.distSqr(PRESS) >= best) continue;
                    best = pos.distSqr(PRESS); remove = pos; restore = state;
                }
                if (remove == null) throw new AssertionError("no solid shell block"); log("toggle " + remove + " " + restore);
            }
            changed = System.nanoTime();
            if (!world.setBlockAndUpdate(remove, expected ? restore : Blocks.AIR.defaultBlockState())) throw new AssertionError("block unchanged");
            setCost = System.nanoTime()-changed;
        });
    }

    private boolean pressReady(Minecraft mc, boolean formed) {
        return MetaMachine.getMachine(mc.level, PRESS) instanceof MultiblockControllerMachine m && m.isFormed() == formed
                && Arrays.stream(DraconicVolumes.of(mc.level).presses()).anyMatch(s -> s.machine == m && (s.layout()!=null)==formed);
    }
    private void server(Minecraft mc, Consumer<ServerPlayer> callback) {
        var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        work = CompletableFuture.runAsync(() -> callback.accept(server.getPlayerList().getPlayer(id)), server);
    }
    private static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
        var field = owner.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private double maxFrame() { return intervals.stream().mapToLong(Long::longValue).max().orElseThrow()/1e6; }
    private void shot(Minecraft mc, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve(name+".png")); }
    }
    private static void log(Object value) { System.out.println("[TRANSITIONS] " + value); }
    private void finish(Throwable ex) {
        stage = -1; sampling = false;
        if (ex != null) ex.printStackTrace();
        try {
            var result = Map.of("status", ex == null && missed == 0 ? "PASS" : "FAIL", "missedViews", missed,
                    "error", ex == null ? "" : ex.toString(), "views",views, "repairs",repairs,"pages",pages,"initial",cold);
            if (!samples.isEmpty()) Files.writeString(dir.resolve("long-frames.json"), new GsonBuilder().create().toJson(samples));
            Files.writeString(dir.resolve("transitions.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (Exception e) { e.printStackTrace(); }
        Minecraft.getInstance().stop();
    }
}
