package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.client.preview.PreviewPageAccess;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.gtl.enhancedcore.common.structure.StructureData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Disposable-world verification of the reobfuscated Impulse-2 runtime. */
@Mod("enhancedcore_audit")
public final class ImpulseClientChecks {
    private static final BlockPos CONTROLLER = new BlockPos(0, 64, -83);
    private static final BlockPos CENTER = CONTROLLER.offset(0, 16, 83);
    private static final String WORLD = "impulse-fixture";
    private final Field clock;
    private final ModelReadiness model = new ModelReadiness("infinity_singularity_compressor");
    private int stage, age;
    private volatile int fixedProgress = -1;
    private volatile boolean northBuilt;
    private CompletableFuture<Void> operation;
    private String camera;
    private LazyMultiblockPreviewWidget lazyPreview;
    private PatternPreviewWidget preview;
    private final long[] frameTimes = new long[240];
    private int frameCount;
    private long previousFrame;

    public ImpulseClientChecks() throws ReflectiveOperationException {
        clock = InfinitySingularityCompressorMachine.class.getDeclaredField("pressStart");
        clock.setAccessible(true);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || stage < 0 || !Boolean.getBoolean("gtl.impulse.audit")) return;
        var mc = Minecraft.getInstance();
        Path target = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            require(target.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/impulse2-20261213"))
                    && Files.isRegularFile(target.resolve("impulse.marker")), "Isolated instance only");
            if (stage == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                require(!Files.exists(target.resolve("saves").resolve(WORLD)), "Fresh fixture only");
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1213L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                stage++;
                return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            if (stage == 1) {
                model.prefetch(GTLEnhancedcoreMachines.getInfinitySingularityCompressor().getId());
                if (!model.uploaded()) return;
                require(ImpulseShell.clientReady(), "Impulse GLSL/SHM1 did not load");
                mc.setScreen(null);
                mc.options.hideGui = true;
                server(mc, this::build);
                stage++;
            }
            if (operation != null) {
                if (!operation.isDone()) return;
                operation.join();
                operation = null;
            }
            if (stage == 2 && !model.submitted()) return;
            if (++age > 1200) throw new AssertionError("Timed out at stage " + stage);
            var machine = MetaMachine.getMachine(mc.level, CONTROLLER);
            var volumes = DraconicVolumes.of(mc.level);
            boolean ready = machine instanceof InfinitySingularityCompressorMachine press && press.isFormed()
                    && volumes.presses().length == 1 && volumes.presses()[0].layout() != null;
            switch (stage) {
                case 2 -> {
                    if (!northBuilt || !ready || age < 100) return;
                    require(volumes.presses()[0].layout().placement().origin().equals(CENTER), "Client center alignment");
                    shot(mc, target, "01-standby-overview");
                    server(mc, player -> player.connection.teleport(.5, 84, -54, 0, 0));
                    step();
                }
                case 3 -> {
                    if (age < 40) return;
                    fixedProgress = 75; // frame 90 at partial 0
                    step();
                }
                case 4 -> {
                    if (age < 18) return;
                    shot(mc, target, "02-first-press");
                    fixedProgress = 207;
                    step();
                }
                case 5 -> {
                    if (age < 18) return;
                    shot(mc, target, "03-final-press");
                    fixedProgress = 210;
                    step();
                }
                case 6 -> {
                    if (age < 18) return;
                    shot(mc, target, "04-counterweight");
                    fixedProgress = 233;
                    server(mc, player -> player.connection.teleport(.5, 116, -292, 0, 7));
                    step();
                }
                case 7 -> {
                    if (age < 65) return;
                    shot(mc, target, "05-wing-wave-far");
                    System.out.println("IMPULSE gameplay frame intervals median/p95=" + frameSummary());
                    fixedProgress = -1;
                    server(mc, player -> player.serverLevel().removeBlock(CONTROLLER, false));
                    step();
                }
                case 8 -> {
                    if (volumes.presses().length != 0 || age < 70) return;
                    shot(mc, target, "06-native-restored");
                    mc.options.hideGui = false;
                    openJei();
                    step();
                }
                case 9 -> {
                    if (preview == null && lazyPreview != null) preview = lazyPreview.readyTransferWidget();
                    if (preview == null || age < 160 || preview.getPreviewControls().scene().getRenderer().isCompiling()) return;
                    var scene = preview.getPreviewControls().scene();
                    var world = ((PreviewPageAccess) preview).enhanced$previewWorld();
                    var retained = scene.getCore();
                    require(retained.stream().anyMatch(pos -> MetaMachine.getMachine(world, pos) instanceof InfinitySingularityCompressorMachine),
                            "JEI controller missing after masking");
                    var base = retained.stream().map(pos -> MetaMachine.getMachine(world, pos))
                            .filter(InfinitySingularityCompressorMachine.class::isInstance).map(InfinitySingularityCompressorMachine.class::cast)
                            .findFirst().orElseThrow();
                    var placement = ImpulseShell.placement(base);
                    require(retained.stream().noneMatch(pos -> ImpulseShell.hidesPreview(placement, pos, world.getBlockState(pos))),
                            "JEI retained an IQM1 replacement cell");
                    var maskedPos = BlockPos.of(placement.pos(0, 0, 0));
                    System.out.println("IMPULSE JEI actual scene ready, retained render positions=" + retained.size() + " center=" + maskedPos);
                    shot(mc, target, "07-jei");
                    Files.writeString(target.resolve("impulse.json"), "{\"status\":\"PASS\",\"scope\":\"north auto-build, four-facing mirror basis, collision, pinned frames, vanilla restoration, actual JEI\"}");
                    stage = -1;
                    mc.stop();
                }
                default -> { }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            stage = -1;
            mc.stop();
        }
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (stage == 1 && event.phase == TickEvent.Phase.START && Minecraft.getInstance().level != null
                && Boolean.getBoolean("gtl.impulse.audit")) model.prefetch(GTLEnhancedcoreMachines.getInfinitySingularityCompressor().getId());
        if (stage < 2 || !Boolean.getBoolean("gtl.impulse.audit")) return;
        if (event.phase == TickEvent.Phase.END) {
            if (stage == 7 && age > 20 && frameCount < frameTimes.length) {
                long now = System.nanoTime();
                if (previousFrame != 0) frameTimes[frameCount++] = now - previousFrame;
                previousFrame = now;
            }
            return;
        }
        var level = Minecraft.getInstance().level;
        if (level == null || !(MetaMachine.getMachine(level, CONTROLLER) instanceof InfinitySingularityCompressorMachine machine)) return;
        try {
            if (fixedProgress >= 0) clock.setLong(machine, level.getGameTime() - fixedProgress);
            else if (stage >= 3) clock.setLong(machine, InfinitySingularityCompressorMachine.IDLE);
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }

    private void build(ServerPlayer player) {
        var world = player.serverLevel();
        world.setDayTime(4000);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, world.getServer());
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.connection.teleport(.5, 116, -292, 0, 7);
        var def = GTLEnhancedcoreMachines.getInfinitySingularityCompressor();
        world.setBlockAndUpdate(CONTROLLER, def.defaultBlockState());
        var machine = (InfinitySingularityCompressorMachine) MetaMachine.getMachine(world, CONTROLLER);
        machine.setFrontFacing(Direction.NORTH);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) world.setChunkForced(x, z, true);
        var shape = def.getMatchingShapes().getFirst().getBlocks();
        require(shape.length == 283 && shape[0].length == 116 && shape[0][0].length == 283, "JEI source dimensions");
        AdvancedBlockPattern.getAdvancedBlockPattern(machine.getPattern()).autoBuild(player, machine.getMultiblockState(),
                new UltimateTerminalBehavior.AutoBuildSetting());
        System.out.println("IMPULSE auto-build returned");
        var lock = machine.getPatternLock();
        lock.lock();
        try {
            require(machine.checkPattern(), "North structure predicate: " + machine.getMultiblockState().error);
            if (!machine.isFormed()) machine.onStructureFormed();
        } finally { lock.unlock(); }
        var volumes = DraconicVolumes.of(world);
        volumes.update();
        require(ImpulseShell.placement(machine).origin().equals(CENTER), "Server center alignment");
        int[] counts = new int[3], slice = {282};
        try (var resource = StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/hollow/qdys.pattern.gz")) {
            StructureData.read(resource).forEachAisle(rows -> {
                for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                    char cell = rows[y].charAt(x);
                    if (cell == ' ') continue;
                    var pos = CENTER.offset(141 - x, y - 30, slice[0] - 141);
                    var state = world.getBlockState(pos);
                    require(!state.isAir(), "Auto-build missing cell " + pos);
                    if (volumes.hidden(pos.asLong(), state)) {
                        counts[0]++;
                        var collision = volumes.collision(pos, state);
                        require(collision != null, "Masked cell has native collision");
                        if (!collision.isEmpty()) counts[1]++;
                    }
                    if (cell == 'X') counts[2]++;
                }
                slice[0]--;
            });
        } catch (Exception e) { throw new IllegalStateException(e); }
        require(counts[0] == 25712 && counts[1] == 6970 && counts[2] == 8, java.util.Arrays.toString(counts));
        require(world.noCollision(new AABB(CENTER).inflate(1)), "Dynamic center should remain empty");
        for (var turn : Rotation.values()) for (boolean flip : new boolean[]{false, true}) {
            Direction facing = turn.rotate(Direction.NORTH);
            machine.setFrontFacing(facing);
            machine.setFlipped(flip);
            var placement = ImpulseShell.placement(machine);
            var expectedCenter = CONTROLLER.above(16).relative(facing.getOpposite(), 83);
            require(placement.origin().equals(expectedCenter), "Work center " + facing + " mirror=" + flip);
            var expectedX = new BlockPos(flip ? -1 : 1, 0, 0).rotate(turn);
            require(placement.x().equals(expectedX) && placement.y().equals(new BlockPos(0, 1, 0))
                    && placement.z().equals(new BlockPos(0, 0, 1).rotate(turn)), "Basis " + facing + " mirror=" + flip);
        }
        machine.setFrontFacing(Direction.NORTH);
        machine.setFlipped(false);
        System.out.println("IMPULSE all four front facings and both mirror bases verified");
        System.out.println("IMPULSE formed and validated mask, replacement shell and eight ports " + java.util.Arrays.toString(counts));
        northBuilt = true;
    }

    private void openJei() {
        var runtime = PreviewJeiAudit.runtime;
        var manager = runtime.getRecipeManager();
        var def = GTLEnhancedcoreMachines.getInfinitySingularityCompressor();
        var wrapper = manager.createRecipeLookup(MultiblockInfoCategory.RECIPE_TYPE).get()
                .filter(recipe -> recipe.definition == def).findFirst().orElseThrow();
        var widget = ((ModularWrapper<?>) wrapper).getWidget();
        if (widget instanceof LazyMultiblockPreviewWidget lazy) lazyPreview = lazy;
        else preview = (PatternPreviewWidget) widget;
        runtime.getRecipesGui().showRecipes(manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE),
                java.util.List.of(wrapper), java.util.List.of());
    }

    private String frameSummary() {
        var intervals = java.util.Arrays.copyOf(frameTimes, frameCount);
        java.util.Arrays.sort(intervals);
        if (intervals.length == 0) return "no samples";
        return String.format(java.util.Locale.ROOT, "%.2f/%.2f ms, n=%d", intervals[frameCount / 2] / 1e6,
                intervals[(int) ((frameCount - 1) * .95)] / 1e6, frameCount);
    }

    private void server(Minecraft mc, java.util.function.Consumer<ServerPlayer> work) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        operation = CompletableFuture.runAsync(() -> work.accept(server.getPlayerList().getPlayer(id)), server);
    }

    private void shot(Minecraft mc, Path target, String name) throws java.io.IOException {
        camera = mc.gameRenderer.getMainCamera().getPosition().toString();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(target.resolve(name + ".png")); }
        System.out.println("IMPULSE " + name + " eye=" + camera + " progress=" + fixedProgress);
    }

    private void step() { stage++; age = 0; }
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
