package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.client.builder.BuilderScreen;
import com.gtl.enhancedcore.client.builder.BuilderVfx;
import com.gtl.enhancedcore.client.builder.BuilderWindow;
import com.gtl.enhancedcore.common.builder.BuilderMotion;
import com.gtl.enhancedcore.common.builder.BuilderRegistration;
import org.joml.Vector4f;
import com.gtl.enhancedcore.common.builder.BuilderWire;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.Phase.*;

/** Builds a blast-furnace shell without supplying any hatches; can also exercise the Creative bypass. */
@Mod("enhancedcore_audit")
public final class BuilderShowClientCheck {
    private static final boolean GHOST = Boolean.getBoolean("gtl.builderTest.ghost");
    private static final BlockPos BUILDER = GHOST ? new BlockPos(13, -54, 5) : new BlockPos(0, -60, 5),
            CONTROLLER = new BlockPos(GHOST ? 15 : 8, -54, 10), CHEST = BUILDER.west(2);
    // Look south along x=16, the seam between the two furnace sections. No flight, teleport or mouse motion between shots.
    private static final Vec3 CAMERA = new Vec3(16, -54, 5.5);
    private static final BlockPos PRIMER = new BlockPos(15, -55, 10);
    private volatile boolean dismantled;
    private int observationFrames, noTickFrames;
    private long primerFrameMs, airFrameMs;
    private java.lang.reflect.Method pulseClock, pulseTick;
    private final com.google.gson.JsonObject ghostEvidence = new com.google.gson.JsonObject();
    private static final String WORLD = "builder-show-test";
    private static final String PACK = "BuilderTest-BSL.zip";
    private static final boolean CREATIVE = Boolean.getBoolean("gtl.builderTest.creative");
    private static final boolean STELLAR = Boolean.getBoolean("gtl.builderTest.stellar");
    private static final BlockPos STELLAR_CONTROLLER = new BlockPos(8, 6, 10), STELLAR_BUILDER = new BlockPos(0, 6, 5);
    private static final boolean ROOF = STELLAR && Boolean.getBoolean("gtl.builderTest.roof");
    private Vec3 roof;
    private BlockPos dock;
    private BlockState dockState;
    private int dockOrdinal;
    private volatile boolean dockVerified;
    private final com.google.gson.JsonObject roofEvidence = new com.google.gson.JsonObject();
    private volatile Throwable error;
    private volatile boolean ready, verified;
    private volatile int required;
    private BlockPos handPlaced, muffler;
    private BlockEntity existingBus;
    private Map<BlockPos, BlockState> missing;
    private int casings, coils;
    private long planningStarted;
    private volatile boolean openingChecked;
    private volatile int maxPlaced;
    private volatile long stellarFirstPlace = -1, stellarPlaceTicks;
    private boolean sawRefill;
    private int peakDrawn, arrayFrames;
    private static final boolean FILM = STELLAR && Boolean.getBoolean("gtl.builderTest.film");
    private long filmStart, lastShot;
    private boolean filmDone;
    private java.util.concurrent.CompletableFuture<Void> writer = java.util.concurrent.CompletableFuture.completedFuture(null);
    private final long[] frameIntervals = new long[512];
    private int intervals; private long previousFrame;
    private final Set<String> captures = new LinkedHashSet<>();
    private Path dir;
    private int step, ticks;
    private boolean renderCapture;
    private String capture;

    public BuilderShowClientCheck() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.builderTest") || step == 22) return;
        var mc = Minecraft.getInstance();
        try {
            if (error != null) throw new IllegalStateException(error);
            if (++ticks > 6000) throw new IllegalStateException("Timed out at " + step);
            if (step >= 30) { ghostTick(mc); return; }
            switch (step) {
                case 0 -> {
                    dir = mc.gameDirectory.toPath();
                    check(Files.isRegularFile(dir.resolve("builder-check.marker")), "Only the marked test client can run");
                    if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                    if (!(mc.screen instanceof TitleScreen)) return;
                    if (GHOST) {
                        check(!CREATIVE && !STELLAR, "Ghost requires the survival furnace route");
                        var config = Iris.getIrisConfig(); // No world pipeline exists on some title screens.
                        check(config.areShadersEnabled() && config.getShaderPackName().orElse("").equals("BuilderTest-Photon.zip"), "Photon startup config");
                        var pulse = Class.forName("com.renderpulse.client.FrameBudgetTracker");
                        pulseTick = pulse.getMethod("hadClientTickThisFrame");
                        pulseClock = pulse.getMethod("getFrameNowMs");
                    }
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    if (GHOST) rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    go(1);
                    if (Files.isDirectory(dir.resolve("saves/" + WORLD))) {
                        mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
                        return;
                    }
                    mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE, false,
                            Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1208, false, false),
                            r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                }
                case 1 -> {
                    if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
                    if (mc.screen != null) mc.setScreen(null);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = false;
                    mc.options.guiScale().set(2);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1120, 680);
                    mc.resizeDisplay();
                    if (GHOST) {
                        mc.options.hideGui = true;
                        mc.getWindow().setFramerateLimit(17);
                        String title = System.getProperty("gtl.builderTest.windowTitle");
                        if (title != null) mc.getWindow().setTitle(title);
                    }
                    server(mc, STELLAR ? this::prepareStellar : this::prepare);
                    go(2);
                }
                case 2 -> {
                    if (!ready || !mc.level.getBlockState(builderPos()).is(BuilderRegistration.BLOCK.get())
                            || mc.player.distanceToSqr(Vec3.atCenterOf(builderPos())) > 16) return;
                    open(mc); go(3);
                }
                case 3 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != IDLE) {
                        if (ticks % 20 == 0 && !(mc.screen instanceof BuilderScreen)) open(mc);
                        return;
                    }
                    checkListHitboxes();
                    click(mc, 45, 203); go(4);
                }
                case 4 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != SELECT) return;
                    check(view.totalTargets() == 1, "Loaded controller found");
                    planningStarted = System.nanoTime();
                    click(mc, 80, 105); go(5);
                }
                case 5 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != READY) return;
                    if (STELLAR) {
                        var planned = (net.minecraft.network.chat.contents.TranslatableContents) view.status().getContents();
                        required = Integer.parseInt(String.valueOf(planned.getArgs()[0]));
                        check(required > 1000, "Actual Stellar Vortex pattern creates a megastructure plan: " + required);
                        System.out.println("BUILDER_STELLAR_PLAN " + ((System.nanoTime() - planningStarted) / 1_000_000) + " ms, " + required + " cells");
                        request("stellar-ready");
                        click(mc, 55, 80); click(mc, 50, 56); // Gallery: Eight-point Compass.
                        go(13);
                        return;
                    }
                    check(view.source().getString().contains(CHEST.toShortString()), "The bound chest is the material source");
                    var planned = (net.minecraft.network.chat.contents.TranslatableContents) view.status().getContents();
                    check(planned.getKey().equals("builder.gtl_enhancedcore.planned")
                                    && Integer.toString(required).equals(String.valueOf(planned.getArgs()[0]))
                                    && "1".equals(String.valueOf(planned.getArgs()[1])),
                            "Expected " + required + " planned shell blocks and one manual slot, got " + view.status().getString());
                    if (!GHOST) request("gui");
                    go(6);
                }
                case 6 -> {
                    if (renderCapture) return;
                    click(mc, 117, 204);
                    go(7);
                }
                case 7 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != READY || view.rows().isEmpty() || view.rows().getFirst().button() >= 0) return;
                    // Creative leaves the understocked source in place; the Survival run restocks it.
                    server(mc, player -> {
                        var chest = (ChestBlockEntity) player.serverLevel().getBlockEntity(CHEST);
                        check(chest.getItem(0).getCount() == 1, "Shortage did not take partial materials");
                        if (CREATIVE) player.setGameMode(GameType.CREATIVE);
                        else {
                            chest.setItem(0, new ItemStack(GTBlocks.CASING_INVAR_HEATPROOF.asItem(), casings));
                            chest.setItem(1, new ItemStack(GTBlocks.COIL_CUPRONICKEL.asItem(), coils));
                        }
                    });
                    go(8);
                }
                case 8 -> {
                    if (GHOST) { mc.player.closeContainer(); go(30); return; }
                    if (CREATIVE) {
                        var view = view(mc);
                        if (view == null || !(view.source().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text)
                                || !text.getKey().equals("builder.gtl_enhancedcore.source.creative")) return;
                        check(view.rows().stream().anyMatch(row -> row.button() >= 0), "Switching modes hides the old shortage");
                        request("creative-ready"); go(13);
                    } else if (ticks >= 8) { click(mc, 261, 80); go(9); }
                }
                case 9 -> {
                    var view = view(mc);
                    if (view == null || !view.preview()) return;
                    var preview = com.gtl.enhancedcore.client.builder.BuilderVfx.class.getDeclaredField("ghosts");
                    preview.setAccessible(true);
                    if (!(preview.get(null) instanceof java.util.List<?> ghosts) || ghosts.isEmpty()) return;
                    check(ghosts.size() == required && ghosts.stream().allMatch(g -> missing.containsKey(((BuilderWire.Ghost) g).pos())),
                            "Ghosts preview only shell gaps, never a hatch");
                    mc.player.closeContainer();
                    move(mc, new Vec3(13.5, CONTROLLER.getY() + 1.2, 2.5), Vec3.atCenterOf(CONTROLLER).add(0, 1.4, 1));
                    go(10);
                }
                case 10 -> {
                    if (ticks == 10) request("preview");
                    if (ticks < 18 || renderCapture) return;
                    move(mc, new Vec3(.5, -60, 2.5), Vec3.atCenterOf(BUILDER));
                    go(11);
                }
                case 11 -> { if (ticks > 8) { open(mc); go(12); } }
                case 12 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != READY) return;
                    // Manual rune preset, lengthened to 200% via the same UI inputs as a player.
                    click(mc, 55, 80); click(mc, 50, 56);
                    for (int i = 0; i < 4; i++) click(mc, 200, 77);
                    go(13);
                }
                case 13 -> {
                    var view = view(mc);
                    if (renderCapture || view == null || (STELLAR && view.form() != 1) || (!CREATIVE && (view.tempo() != 200 || view.form() != 1))) return;
                    click(mc, 116, 203); go(14);
                }
                case 14 -> {
                    var view = view(mc);
                    if (view == null || view.phase() != SUMMON) return;
                    if (!CREATIVE) server(mc, player -> {
                        var chest = (ChestBlockEntity) player.serverLevel().getBlockEntity(CHEST);
                        check(chest.isEmpty(), "All materials are extracted before the opening ascent");
                        openingChecked = true;
                    });
                    mc.player.closeContainer();
                    if (STELLAR) {
                        server(mc, player -> {
                            player.getAbilities().flying = true;
                            player.onUpdateAbilities();
                        });
                        if (FILM || ROOF) mc.options.hideGui = true;
                        if (ROOF) move(mc, roofCamera(), roof.add(0, 15, 0));
                        else move(mc, new Vec3(43.5, 93, -154.5), Vec3.atCenterOf(STELLAR_BUILDER).add(0, 31, 0));
                    }
                    else move(mc, new Vec3(-7.5, -58.6, -10.5), new Vec3(2.6, -53.7, 6));
                    go(15);
                }
                case 15 -> {
                    if (ROOF && !renderCapture && !captures.contains("stellar-summon") && currentShow() != null
                            && currentShow().phase() == SUMMON && BuilderVfx.drawnBlocks() > 0 && ticks >= 12) request("stellar-summon");
                    if (!ROOF && ticks == 38) request(STELLAR ? "stellar-summon" : "summon");
                    var show = currentShow();
                    if (ROOF && show != null && show.phase() == SEND)
                        throw new AssertionError("No full BSL array frame before dispatch; peak drawn=" + peakDrawn);
                    if (show == null || show.phase() != ARRAY) return;
                    if (STELLAR) {
                        var w = currentWindow();
                        check(IrisApi.getInstance().isShaderPackInUse(), "BSL is active");
                        check(show.placed() == 0 && show.count() == 100_000 && w.limit() == 100_000,
                                "The complete opening has 100000 distinct real placement entries before any block is placed");
                        if (++arrayFrames < 16 || peakDrawn < 95000) return;
                        if (ROOF && (renderCapture || BuilderVfx.drawnBlocks() != show.count())) return;
                        request("stellar-array"); go(18);
                        return;
                    }
                    var w = currentWindow();
                    check(w.limit() == required && java.util.stream.IntStream.range(0, required).allMatch(i -> {
                        var pos = BlockPos.of(w.packedTarget(i)); return missing.containsKey(pos) && missing.get(pos) == w.state(i);
                    }), "Each actual shell gap enters the array exactly once");
                    server(mc, player -> {
                        var level = player.serverLevel();
                        check(missing.keySet().stream().allMatch(p -> level.getBlockState(p).isAir()), "No placements before the array");
                        if (CREATIVE) {
                            var held = level.getBlockEntity(BUILDER).saveWithoutMetadata().getList("HeldMaterials", net.minecraft.nbt.Tag.TAG_COMPOUND);
                            check(held.isEmpty(), "Creative flights do not reserve recoverable items");
                        }
                    });
                    request("array-no-shaders");
                    go(16);
                }
                case 16 -> {
                    if (renderCapture) return;
                    if (CREATIVE) { go(18); return; }
                    var config = Iris.getIrisConfig();
                    config.setShaderPackName(PACK);
                    config.setShadersEnabled(true);
                    config.save();
                    Iris.reload();
                    go(17);
                }
                case 17 -> {
                    if (ticks < 9) return;
                    check(IrisApi.getInstance().isShaderPackInUse(), "Oculus shader pack is active");
                    request("array-bsl"); go(18);
                }
                case 18 -> { if (showIs(SEND) && ticks >= 10) go(19); }
                case 19 -> {
                    if (STELLAR) {
                        var show = currentShow();
                        var w = currentWindow();
                        check(show != null && show.phase() == SEND && w.limit() - w.first() <= 100_000,
                                "Render window stays bounded during continuous delivery");
                        if (ROOF) {
                            if (dock == null && w.first() < Math.min(w.limit(), show.launched())) {
                                checkFlight(w);
                                request("stellar-dispatch");
                            }
                            if (dock != null && w.first() > dockOrdinal && !dockVerified) server(mc, player -> {
                                var actual = player.serverLevel().getBlockState(dock);
                                check(actual.is(dockState.getBlock()), "Recorded flight landed at " + dock + ": " + actual);
                                dockVerified = true;
                            });
                            if (captures.contains("stellar-dispatch") && !roofEvidence.has("deliveryCamera")) {
                                move(mc, roofCamera(), roof.lerp(Vec3.atCenterOf(dock), .45));
                                roofEvidence.addProperty("deliveryCamera", true);
                            }
                            if (dockVerified && w.placed() >= 512 && !renderCapture && captures.contains("stellar-dispatch")) {
                                if (!captures.contains("stellar-delivery")) request("stellar-delivery");
                                else {
                                    roofEvidence.addProperty("placedAtTarget", true);
                                    roofEvidence.addProperty("placed", w.placed());
                                    Files.writeString(dir.resolve("stellar-geometry.json"), roofEvidence.toString());
                                    Files.writeString(dir.resolve("builder-result.json"), "{\"status\":\"PASS\",\"check\":\"stellar-roof\"}");
                                    mc.level.disconnect(); mc.clearLevel(); mc.stop(); go(22);
                                }
                            }
                            return;
                        }
                        if (ticks % 10 == 0) server(mc, this::checkStellarStream);
                        if (w.limit() > 100_000) {
                            int i = w.limit()-1;
                            sawRefill |= w.appear(i) > show.firstDepart() && w.first() >= w.limit() - 100_000;
                        }
                        if (maxPlaced > 5_000 && !captures.contains("stellar-delivery") && !renderCapture) request("stellar-delivery");
                        if (maxPlaced > 5_000 && sawRefill && captures.contains("stellar-delivery") && !renderCapture && intervals >= (FILM ? 170 : 11)) {
                            var measures = Arrays.copyOf(frameIntervals, Math.min(intervals, frameIntervals.length)); Arrays.sort(measures);
                            Files.writeString(dir.resolve("builder-result.json"), "{\"status\":\"PASS\",\"plan\":" + required
                                    + ",\"placed\":" + maxPlaced + ",\"placementTicks\":" + stellarPlaceTicks + ",\"windowEnd\":" + w.limit()
                                    + ",\"peakDrawn\":" + peakDrawn + ",\"samples\":" + measures.length + ",\"frameMedianMs\":"
                                    + measures[measures.length/2]*1e-6 + ",\"p95Ms\":" + measures[(measures.length-1)*95/100]*1e-6 + "}");
                            mc.level.disconnect(); mc.clearLevel(); mc.stop(); go(22);
                        }
                        return;
                    }
                    if (ticks == 48) request(CREATIVE ? "creative-delivery" : "delivery-bsl");
                    if (ticks < 95 || ticks % 8 != 0 || renderCapture) return;
                    server(mc, player -> {
                        var level = player.serverLevel();
                        if (missing.entrySet().stream().anyMatch(entry -> !level.getBlockState(entry.getKey()).is(entry.getValue().getBlock()))) return;
                        check(level.getBlockEntity(handPlaced) == existingBus, "Player-placed input bus preserved");
                        check(level.getBlockState(muffler).isAir(), "Muffler slot left empty");
                        check(MetaMachine.getMachine(level, CONTROLLER) instanceof MultiblockControllerMachine, "Controller preserved");
                        var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
                        check(chest.getItem(0).getCount() == (CREATIVE ? 1 : 0) && chest.getItem(1).isEmpty(),
                                CREATIVE ? "Creative leaves the source untouched" : "Exactly the shell materials consumed");
                        verified = true;
                    });
                    if (verified) go(20);
                }
                case 20 -> {
                    request(CREATIVE ? "creative-completed" : "completed-bsl"); go(21);
                }
                case 21 -> {
                    if (renderCapture) return;
                    check(CREATIVE || openingChecked, "Survival opening was verified");
                    Files.writeString(dir.resolve("builder-result.json"), "{\"status\":\"PASS\",\"blocks\":" + required + "}");
                    mc.level.disconnect(); mc.clearLevel(); mc.stop(); go(22);
                }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { if (dir != null) Files.writeString(dir.resolve("builder-failure.txt"), "step=" + step + " " + failure); }
            catch (Exception ignored) {}
            mc.stop(); go(22); error = null;
        }
    }

    private static void checkPhoton() {
        check(IrisApi.getInstance().isShaderPackInUse() && "BuilderTest-Photon.zip".equals(Iris.getCurrentPackName()),
                "Expected Photon from startup, active pack: " + Iris.getCurrentPackName());
    }

    private static void checkCamera(Minecraft mc) {
        var camera = mc.gameRenderer.getMainCamera();
        checkPhoton();
        check(mc.screen == null && mc.getOverlay() == null && mc.options.hideGui && mc.options.getCameraType().isFirstPerson() && mc.getWindow().getFramerateLimit() == 17
                        && camera.getPosition().distanceToSqr(CAMERA.add(0, 1.62, 0)) < .001
                        && Math.abs(camera.getXRot()) < .1 && Math.abs(net.minecraft.util.Mth.wrapDegrees(camera.getYRot())) < .1,
                "Camera moved or obstructed: " + camera.getPosition() + " / " + mc.screen);
    }

    private static java.util.List<?> previewCells() throws ReflectiveOperationException {
        var field = BuilderVfx.class.getDeclaredField("ghosts"); field.setAccessible(true);
        return (java.util.List<?>) field.get(null);
    }

    private boolean shellMatches(net.minecraft.world.level.Level level, boolean built) {
        return missing.entrySet().stream().allMatch(e -> built ? level.getBlockState(e.getKey()).is(e.getValue().getBlock())
                : level.getBlockState(e.getKey()).isAir());
    }

    private void ghostTick(Minecraft mc) throws Exception {
        switch (step) {
            case 30 -> {
                if (ticks < 60) return; // let terrain, exposure and startup overlays settle
                check(shellMatches(mc.level, false) && previewCells().isEmpty(), "Baseline is not empty");
                request("ghost-empty"); go(31);
            }
            case 31 -> { if (!renderCapture) { open(mc); go(32); } }
            case 32 -> { var v = view(mc); if (v != null && v.phase() == READY) { click(mc, 261, 80); go(33); } }
            case 33 -> {
                var v = view(mc); if (v == null || !v.preview() || previewCells().isEmpty()) return;
                var positions = new java.util.HashSet<BlockPos>();
                for (var cell : previewCells()) positions.add(((BuilderWire.Ghost)cell).pos());
                check(positions.equals(missing.keySet()), "Preview must match the real shell gaps");
                ghostEvidence.addProperty("previewCells", positions.size());
                mc.player.closeContainer(); go(34);
            }
            case 34 -> { if (ticks >= 20) { checkCamera(mc); check(!previewCells().isEmpty(), "Lost world preview"); open(mc); go(35); } }
            case 35 -> { var v = view(mc); if (v != null && v.preview() && v.phase() == READY) { click(mc, 116, 203); go(36); } }
            case 36 -> {
                if (currentWindow() == null) return;
                mc.player.closeContainer(); go(37);
            }
            case 37 -> {
                if (!shellMatches(mc.level, true) || !previewCells().isEmpty() || currentWindow() != null) return;
                if (!verified) {
                    if (ticks % 5 == 0) server(mc, player -> {
                        var level = player.serverLevel();
                        var be = level.getBlockEntity(BUILDER);
                        try {
                            var phase = be.getClass().getDeclaredField("phase"); phase.setAccessible(true);
                            if (phase.get(be) != DONE) return;
                            var preview = be.getClass().getDeclaredField("preview"); preview.setAccessible(true);
                            var run = be.getClass().getDeclaredField("run"); run.setAccessible(true);
                            check(!preview.getBoolean(be) && run.get(be) == null, "Server show/preview still active");
                        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                        check(shellMatches(level, true) && level.getBlockEntity(handPlaced) == existingBus
                                && level.getBlockState(muffler).isAir() && ((ChestBlockEntity)level.getBlockEntity(CHEST)).isEmpty(), "Server completion");
                        verified = true;
                    });
                    return;
                }
                go(38);
            }
            case 38 -> {
                if (ticks < 40 || renderCapture) return;
                if (!captures.contains("ghost-built")) { request("ghost-built"); return; }
                // A non-emissive, same-section edit BEFORE teardown; never poke blocks after the terminal.
                server(mc, p -> p.serverLevel().setBlockAndUpdate(PRIMER, Blocks.BLUE_CONCRETE.defaultBlockState()));
                go(39);
            }
            case 39 -> { /* render END dispatches the terminal after the primer arrives */ }
            case 40 -> {
                if (airFrameMs == 0 || observationFrames < 32 || renderCapture) return;
                check(shellMatches(mc.level, false) && mc.level.getBlockState(handPlaced).isAir()
                        && MetaMachine.getMachine(mc.level, CONTROLLER) instanceof MultiblockControllerMachine
                        && previewCells().isEmpty() && currentWindow() == null, "Client teardown / preview / show");
                recordMeshes("settledAir");
                request("ghost-removed"); go(41);
            }
            case 41 -> {
                if (renderCapture) return;
                ghostEvidence.addProperty("status", "PASS"); // world state only, not the visual verdict
                ghostEvidence.addProperty("check", "photon-furnace-ghost");
                ghostEvidence.addProperty("shellCells", required);
                ghostEvidence.addProperty("serverAndClientRemoved", dismantled);
                ghostEvidence.addProperty("postRemovalFrames", observationFrames);
                ghostEvidence.addProperty("framesWithoutTick", noTickFrames);
                ghostEvidence.addProperty("observedPrimerToAirFrameMs", airFrameMs - primerFrameMs);
                // The runner evaluates the three real framebuffers, not the builder's draw counter.
                Files.writeString(dir.resolve("ghost-state.json"), ghostEvidence.toString());
                mc.level.disconnect(); mc.clearLevel(); mc.stop(); go(22);
            }
        }
    }

    // Read-only Embeddium observation: lastBuiltFrame is committed after uploadMeshes. These are
    // section-wide timestamps/flags, not proof that any particular face was present in the mesh.
    private void recordMeshes(String stage) {
        var sample = new com.google.gson.JsonObject();
        try {
            var type = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
            var field = type.getDeclaredField("renderSectionManager"); field.setAccessible(true);
            var mgr = field.get(type.getMethod("instance").invoke(null));
            var sectionAt = mgr.getClass().getDeclaredMethod("getRenderSection", int.class, int.class, int.class);
            sectionAt.setAccessible(true);
            for (int x = 0; x <= 1; x++) {
                var section = sectionAt.invoke(mgr, x, -4, 0);
                var data = new com.google.gson.JsonObject(); sample.add(x + ",-4,0", data);
                data.addProperty("uploadedBuildFrame", (int)section.getClass().getMethod("getLastBuiltFrame").invoke(section));
                long key = net.minecraft.core.SectionPos.asLong(x, -4, 0);
                for (var f : mgr.getClass().getDeclaredFields()) {
                    if (f.getName().endsWith("renderpulse$deferred")) {
                        f.setAccessible(true); data.addProperty("deferred", ((it.unimi.dsi.fastutil.longs.LongSet)f.get(mgr)).contains(key));
                    } else if (f.getName().endsWith("renderpulse$lastRebuildMs")) {
                        f.setAccessible(true); var last = ((it.unimi.dsi.fastutil.longs.Long2LongMap)f.get(mgr)).get(key);
                        if (last != 0) data.addProperty("msSinceAcceptedRequest", (long)pulseClock.invoke(null) - last);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) { sample.addProperty("unavailable", ex.toString()); }
        ghostEvidence.add(stage, sample);
    }

    private void ghostFrame(Minecraft mc) throws Exception {
        if (step == 39 && mc.level.getBlockState(PRIMER).is(Blocks.BLUE_CONCRETE)) {
            var pulse = pulseClock.getDeclaringClass();
            check((boolean)pulse.getMethod("isCachedMasterEnabled").invoke(null)
                    && (int)pulse.getMethod("getCachedCoalesceWindowMs").invoke(null) == 80, "Expected RenderPulse master / 80 ms window");
            ghostEvidence.addProperty("effectiveCoalescing", (boolean)pulse.getMethod("isCachedCoalesceEnabled").invoke(null));
            primerFrameMs = (long)pulseClock.invoke(null);
            recordMeshes("beforeTerminal");
            go(40);
            server(mc, player -> {
                var level = player.serverLevel();
                var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new ResourceLocation("gtlcore", "ultimate_terminal"));
                var stack = new ItemStack(java.util.Objects.requireNonNull(item));
                stack.getOrCreateTag().putBoolean("DismantleMode", true);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                player.setShiftKeyDown(true);
                try {
                    var hit = new BlockHitResult(Vec3.atCenterOf(CONTROLLER), Direction.NORTH, CONTROLLER, false);
                    stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                } finally { player.setShiftKeyDown(false); }
                check(shellMatches(level, false) && level.getBlockState(handPlaced).isAir()
                        && MetaMachine.getMachine(level, CONTROLLER) instanceof MultiblockControllerMachine, "Ultimate terminal did not dismantle the furnace");
                dismantled = true;
            });
        } else if (step == 40 && dismantled && shellMatches(mc.level, false)) {
            if (airFrameMs == 0) { airFrameMs = (long)pulseClock.invoke(null); recordMeshes("firstAir"); }
            observationFrames++;
            if (!(boolean)pulseTick.invoke(null)) noTickFrames++;
        }
    }

    private void prepareStellar(ServerPlayer player) {
        var level = player.serverLevel();
        level.setDayTime(6000);
        net.minecraft.world.level.block.Block builder = BuilderRegistration.BLOCK.get();
        level.setBlockAndUpdate(STELLAR_BUILDER.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(STELLAR_BUILDER.north(2).below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(STELLAR_BUILDER, builder.defaultBlockState());
        var id = new ResourceLocation("gtl_enhancedcore", "stellar_vortex_space_station");
        var def = GTRegistries.MACHINES.get(id);
        level.setBlockAndUpdate(STELLAR_CONTROLLER, def.defaultBlockState().setValue(((MetaMachineBlock) def.getBlock()).rotationState.property, Direction.NORTH));
        check(MetaMachine.getMachine(level, STELLAR_CONTROLLER) instanceof MultiblockControllerMachine, "Stellar Vortex controller");
        if (ROOF) {
            var machine = (MultiblockControllerMachine) MetaMachine.getMachine(level, STELLAR_CONTROLLER);
            var pattern = (BlockPatternAccessor) machine.getPattern();
            var raw = pattern.gtlEnhancedcore$getBlockMatches();
            var c = pattern.enhanced$getCenterOffset();
            BlockPos lo = STELLAR_CONTROLLER, hi = lo;
            for (int x : new int[]{0, raw[0][0].length-1}) for (int y : new int[]{0, raw[0].length-1})
                for (int z : new int[]{0, raw.length-1}) {
                    var corner = STELLAR_CONTROLLER.offset(pattern.enhanced$chamberOffset(x-c[0], y-c[1], z-c[4],
                            machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped()));
                    lo = new BlockPos(Math.min(lo.getX(),corner.getX()), Math.min(lo.getY(),corner.getY()), Math.min(lo.getZ(),corner.getZ()));
                    hi = new BlockPos(Math.max(hi.getX(),corner.getX()), Math.max(hi.getY(),corner.getY()), Math.max(hi.getZ(),corner.getZ()));
                }
            roof = new Vec3((lo.getX()+hi.getX()+1)*.5, hi.getY()+1, (lo.getZ()+hi.getZ()+1)*.5);
            check(Math.hypot(roof.x-STELLAR_CONTROLLER.getX()-.5, roof.z-STELLAR_CONTROLLER.getZ()-.5) > 1, "Off-center controller fixture");
            // Four short cyan corner markers just OUTSIDE the blueprint. Their upper faces mark its roof.
            for (int x : new int[]{lo.getX()-1,hi.getX()+1}) for (int z : new int[]{lo.getZ()-1,hi.getZ()+1}) {
                var corner = new BlockPos(x, hi.getY(), z);
                for (int i=0;i<5;i++) {
                    level.setBlockAndUpdate(corner.offset(x<roof.x ? i : -i,0,0), Blocks.CYAN_CONCRETE.defaultBlockState());
                    level.setBlockAndUpdate(corner.offset(0,0,z<roof.z ? i : -i), Blocks.CYAN_CONCRETE.defaultBlockState());
                }
            }
        }
        player.teleportTo(level, .5, 6, 3.5, 0, 0);
        ready = true;
    }

    private Vec3 roofCamera() {
        // Stay on the builder side so the server keeps ticking its chunk.
        return roof.add(48, 36, roof.z > STELLAR_BUILDER.getZ() ? -172 : 172);
    }

    private void checkAnchor(BuilderWire.Show show) {
        var actual = new Vec3(show.arrayX(), show.arrayY(), show.arrayZ());
        check(actual.distanceTo(roof) < 1e-6, "Show center/roof " + actual + " vs full rotated blueprint " + roof);
    }

    private void checkRenderedArray() throws Exception {
        var show = currentShow();
        check(show != null && show.phase() == ARRAY && BuilderVfx.drawnBlocks() == show.count(), "Entire holding formation must be in frame");
        checkAnchor(show);
        check(PACK.equals(Iris.getCurrentPackName()), "Expected active BSL pack, got " + Iris.getCurrentPackName());
        // Read the buffer uploaded for this screenshot, not a second simulation. The shader
        // receives camera-relative centers and an upright side length quantized in the high bits.
        var blocksField = BuilderVfx.class.getDeclaredField("BLOCKS"); blocksField.setAccessible(true);
        var blocks = blocksField.get(null);
        var upload = blocks.getClass().getDeclaredField("upload"); upload.setAccessible(true);
        var data = (java.nio.FloatBuffer) upload.get(blocks);
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        check(data.limit() == 4 * show.count(), "Full instance upload");
        double x0 = Double.POSITIVE_INFINITY, z0 = x0, bottom = x0, x1 = -x0, z1 = -x0;
        for (int j = 0; j < data.limit(); j += 4) {
            double half = ((int)data.get(j+3) >>> 8) / 8192d;
            double x = eye.x + data.get(j), y = eye.y + data.get(j+1), z = eye.z + data.get(j+2);
            x0 = Math.min(x0, x-half); x1 = Math.max(x1, x+half);
            z0 = Math.min(z0, z-half); z1 = Math.max(z1, z+half);
            bottom = Math.min(bottom, y-half);
        }
        double dx = (x0+x1)*.5-roof.x, dz = (z0+z1)*.5-roof.z;
        roofEvidence.addProperty("roofCenterX", roof.x); roofEvidence.addProperty("roofY", roof.y);
        roofEvidence.addProperty("roofCenterZ", roof.z); roofEvidence.addProperty("renderedBottomY", bottom);
        roofEvidence.addProperty("centerErrorX", dx); roofEvidence.addProperty("centerErrorZ", dz);
        Files.writeString(dir.resolve("stellar-geometry.json"), roofEvidence.toString());
        check(bottom > roof.y, "Rendered lower face " + bottom + " must clear roof " + roof.y);
        check(Math.max(Math.abs(dx),Math.abs(dz)) < .25, "Rendered crown is off-center: dx=" + dx + ", dz=" + dz);
    }

    private void checkFlight(BuilderWindow w) {
        var s = w.show(); checkAnchor(s);
        var origin = Vec3.atCenterOf(s.pos());
        var field = new BuilderMotion.Field(s.form(), s.count(), s.arrayX()-origin.x, s.arrayY()-origin.y, s.arrayZ()-origin.z);
        dockOrdinal = w.first();
        dock = BlockPos.of(w.packedTarget(dockOrdinal)); dockState = w.state(dockOrdinal);
        var target = dock.subtract(s.pos());
        int slot = dockOrdinal % s.count();
        var seed = new Vector4f(); var model = new Vector4f(); field.seed(slot, seed);
        double appear = w.appear(dockOrdinal)-s.start(), depart = w.depart(dockOrdinal)-s.start(), land = depart+s.travel();
        java.util.function.DoubleFunction<Vec3> sample = t -> {
            field.frame(t);
            field.sample(slot, seed, appear, depart, land, s.lift(), t, target.getX(), target.getY(), target.getZ(), model);
            return origin.add(model.x, model.y, model.z);
        };
        var emission = sample.apply(appear);
        check(Math.hypot(emission.x-origin.x, emission.z-origin.z) < .01 && Math.abs(emission.y-(origin.y+.5)) < .5,
                "Takeoff must start at the builder top, not the roof: " + emission);
        var before = sample.apply(depart-.001); var released = sample.apply(depart);
        check(released.y > roof.y && before.distanceTo(released) < .05, "Dispatch jumped from " + before + " to " + released);
        var end = Vec3.atCenterOf(dock); var approach = sample.apply(land-.001);
        check(approach.distanceTo(end) < .02 && sample.apply(land).distanceTo(end) < .001, "Delivery shifted: " + approach + " vs " + end);
        roofEvidence.addProperty("ordinal", dockOrdinal); roofEvidence.addProperty("target", dock.toShortString());
        roofEvidence.addProperty("emission", emission.toString()); roofEvidence.addProperty("dispatchJump", before.distanceTo(released));
        roofEvidence.addProperty("approachError", approach.distanceTo(end));
    }

    private void checkStellarStream(ServerPlayer player) {
        var builder = player.serverLevel().getBlockEntity(STELLAR_BUILDER);
        try {
            var field = builder.getClass().getDeclaredField("run");
            field.setAccessible(true);
            var run = field.get(builder);
            if (run == null) return;
            var placed = run.getClass().getDeclaredMethod("placed"); placed.setAccessible(true);
            int total = (Integer) placed.invoke(run);
            long time = player.serverLevel().getGameTime();
            if (total > 0 && stellarFirstPlace < 0) stellarFirstPlace = time;
            if (total > 0) stellarPlaceTicks = time - stellarFirstPlace;
            maxPlaced = total;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static BlockPos builderPos() { return STELLAR ? STELLAR_BUILDER : BUILDER; }

    private void prepare(ServerPlayer player) {
        var level = player.serverLevel();
        level.setDayTime(6000);
        net.minecraft.world.level.block.Block builderBlock = BuilderRegistration.BLOCK.get();
        level.setBlockAndUpdate(BUILDER, builderBlock.defaultBlockState());
        builderBlock.setPlacedBy(level, BUILDER, level.getBlockState(BUILDER), player, BuilderRegistration.BLOCK.asStack());
        level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
        var def = GTRegistries.MACHINES.get(new ResourceLocation("gtceu", "electric_blast_furnace"));
        var patternState = def.defaultBlockState().setValue(((MetaMachineBlock) def.getBlock()).rotationState.property, Direction.NORTH);
        level.setBlockAndUpdate(CONTROLLER, patternState);
        var machine = (MultiblockControllerMachine) MetaMachine.getMachine(level, CONTROLLER);
        var access = (BlockPatternAccessor) machine.getPattern();
        var raw = access.gtlEnhancedcore$getBlockMatches();
        var center = access.enhanced$getCenterOffset();
        var shell = new LinkedHashMap<BlockPos, BlockState>();
        var casing = GTBlocks.CASING_INVAR_HEATPROOF.get().defaultBlockState();
        var coil = GTBlocks.COIL_CUPRONICKEL.get().defaultBlockState();
        for (int z = 0; z < raw.length; z++) for (int y = 0; y < raw[z].length; y++) for (int x = 0; x < raw[z][y].length; x++) {
            var rule = raw[z][y][x];
            if (rule.isController || rule.isAny() || rule.hasAir() || rule.isAir()) continue;
            var pos = CONTROLLER.offset(access.enhanced$chamberOffset(x - center[0], y - center[1], z - center[4],
                    machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped()));
            check(level.getBlockState(pos).isAir(), "Test controller is above the terrain");
            var blocks = Stream.concat(rule.limited.stream(), rule.common.stream()).filter(r -> r.candidates != null)
                    .flatMap(r -> Arrays.stream(r.candidates.get())).map(info -> info.getBlockState().getBlock()).toList();
            if (blocks.contains(casing.getBlock())) shell.put(pos, casing);
            else if (blocks.contains(coil.getBlock())) shell.put(pos, coil);
            else {
                check(muffler == null && blocks.stream().allMatch(PartAbility.MUFFLER::isApplicable), "One dedicated muffler position");
                muffler = pos;
            }
        }
        check(muffler != null, "Blast furnace has a dedicated muffler position");
        handPlaced = shell.entrySet().stream().filter(entry -> entry.getValue() == casing).findFirst().orElseThrow().getKey();
        shell.remove(handPlaced);
        level.setBlockAndUpdate(handPlaced, GTMachines.ITEM_IMPORT_BUS[GTValues.LV].defaultBlockState());
        existingBus = level.getBlockEntity(handPlaced);
        check(existingBus != null, "Player-provided input bus is in place");
        missing = shell;
        required = shell.size();
        casings = (int) shell.values().stream().filter(state -> state == casing).count();
        coils = required - casings;
        check(casings > 1 && coils > 0 && required <= 48, "The shell fits in one wave");
        var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(GTBlocks.CASING_INVAR_HEATPROOF.asItem()));
        try {
            var builder = level.getBlockEntity(BUILDER);
            var bind = builder.getClass().getDeclaredMethod("bind", ServerPlayer.class, BlockPos.class, Direction.class);
            bind.setAccessible(true); bind.invoke(builder, player, CHEST, Direction.UP);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        if (GHOST) {
            // A fixed matte backdrop makes a thin leftover face measurable even with animated Photon skies.
            for (int x = 10; x <= 21; x++) for (int y = -55; y <= -49; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, 14), Blocks.MAGENTA_CONCRETE.defaultBlockState());
            check(!shell.containsKey(PRIMER) && shell.keySet().stream().noneMatch(p -> p.getZ() >= 14), "Backdrop clear of furnace");
            level.setBlockAndUpdate(PRIMER, Blocks.STONE.defaultBlockState());
            for (int x = 15; x <= 16; x++) level.setBlockAndUpdate(new BlockPos(x, -55, 5), Blocks.STONE.defaultBlockState());
            player.teleportTo(level, CAMERA.x, CAMERA.y, CAMERA.z, 0, 0);
        } else player.teleportTo(level, .5, -60, 2.5, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        ready = true;
    }

    /** Pure coordinate checks; the subsequent scan / row selection still use the actual root screen. */
    private static void checkListHitboxes() throws ReflectiveOperationException {
        var row = BuilderScreen.class.getDeclaredMethod("rowAt", int.class, int.class, boolean.class, int.class);
        var step = BuilderScreen.class.getDeclaredMethod("pageStep", int.class, int.class, int.class, int.class);
        row.setAccessible(true);
        step.setAccessible(true);
        for (int[] fixture : new int[][]{{960, 600, 2}, {1280, 720, 3}, {320, 240, 1}}) {
            int width = Math.ceilDiv(fixture[0], fixture[2]), height = Math.ceilDiv(fixture[1], fixture[2]);
            int left = (width - 300) / 2, top = (height - 224) / 2;
            check(left >= 0 && top >= 0 && left + 300 <= width && top + 224 <= height, "Builder scaled frame");
            for (boolean network : new boolean[]{false, true}) {
                int first = network ? 48 : 101, pitch = network ? 28 : 17;
                for (int count : new int[]{0, 1, 5}) {
                    for (int y = first - 1; y <= first + 5 * pitch; y++) {
                        int logicalY = pixelToLocal(y, top, fixture[1], height);
                        for (int x : new int[]{11, 12, 287, 288}) {
                            int logicalX = pixelToLocal(x, left, fixture[0], width);
                            int expected = -1;
                            for (int i = 0; i < count; i++) {
                                int start = first + i * pitch;
                                if (x >= 12 && x < 288 && y >= start && y < start + pitch - 1) expected = i;
                            }
                            int actual = (int) row.invoke(null, logicalX, logicalY, network, count);
                            check(actual == expected, "Builder row/gutter mismatch: network=" + network + " x=" + x + " y=" + y);
                        }
                    }
                }
            }
            for (int page = 0; page < 3; page++) {
                for (int x : new int[]{197, 198, 215, 216, 271, 272, 289, 290}) {
                    for (int y : new int[]{194, 195, 212, 213}) {
                        int expected = y < 195 || y >= 213 ? 0
                                : x >= 198 && x < 216 && page > 0 ? -1
                                : x >= 272 && x < 290 && page < 2 ? 1 : 0;
                        int actual = (int) step.invoke(null, pixelToLocal(x, left, fixture[0], width),
                                pixelToLocal(y, top, fixture[1], height), page, 3);
                        check(actual == expected, "Builder page bounds: page=" + page + " x=" + x + " y=" + y);
                    }
                }
            }
        }
        System.out.println("BUILDER_LIST_HITBOXES_OK simulated_scales=3 target_and_network=true");
    }

    private static int pixelToLocal(int local, int origin, int physical, int logical) {
        int pixel = (int) Math.floor((origin + local + .5) * physical / logical);
        return (int) Math.floor(pixel * (double) logical / physical - origin);
    }

    private static BuilderWire.View view(Minecraft mc) throws Exception {
        if (!(mc.screen instanceof BuilderScreen screen)) return null;
        var f = BuilderScreen.class.getDeclaredField("view"); f.setAccessible(true);
        return (BuilderWire.View) f.get(screen);
    }

    private static boolean showIs(com.gtl.enhancedcore.common.builder.BuilderMotion.Phase phase) throws Exception {
        var show = currentShow();
        return show != null && show.phase() == phase;
    }

    private static BuilderWindow currentWindow() {
        for (var w : BuilderWindow.active()) if (w.show().pos().equals(builderPos())) return w;
        return null;
    }
    private static BuilderWire.Show currentShow() {
        var w = currentWindow(); return w == null ? null : w.show();
    }

    private static void click(Minecraft mc, int x, int y) {
        check(mc.screen.mouseClicked((mc.screen.width - 300) / 2 + x, (mc.screen.height - 224) / 2 + y, 0), "GUI click " + x + "," + y);
    }

    private void open(Minecraft mc) {
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(builderPos()), Direction.NORTH, builderPos(), false));
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> task) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        server.execute(() -> {
            try { task.accept(server.getPlayerList().getPlayer(uuid)); }
            catch (Throwable failure) { error = failure; }
        });
    }

    private void move(Minecraft mc, Vec3 pos, Vec3 target) {
        Vec3 delta = target.subtract(pos.add(0, 1.62, 0));
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z)), pitch = (float)-Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        server(mc, player -> player.teleportTo(player.serverLevel(), pos.x, pos.y, pos.z, yaw, pitch));
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (STELLAR && step >= 15 && step <= 19) {
            int drawn = BuilderVfx.drawnBlocks(); peakDrawn = Math.max(peakDrawn, drawn);
            long ns = System.nanoTime();
            if (FILM && !filmDone && drawn > 0) recordFrame(ns);
            if (drawn > 90000 && !renderCapture && (!FILM || filmDone)) {
                if (previousFrame != 0) frameIntervals[intervals++ % frameIntervals.length] = ns-previousFrame;
                previousFrame = ns;
            } else previousFrame = 0;
        }
        if (GHOST && step >= 37 && step <= 40) {
            try { ghostFrame(Minecraft.getInstance()); } catch (Throwable failure) { error = failure; }
        }
        if (!renderCapture) return;
        try {
            if (GHOST) checkCamera(Minecraft.getInstance());
            try (var image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) { image.writeToFile(dir.resolve(capture + ".png")); }
            if (ROOF && capture.equals("stellar-array")) checkRenderedArray();
            captures.add(capture);
        } catch (Throwable failure) { error = failure; }
        renderCapture = false;
    }

    // Only in the isolated demonstration: a bounded writer, real timestamps, no captured audio.
    private void recordFrame(long ns) {
        if (filmStart == 0) filmStart = ns;
        if (!writer.isDone() || ns - lastShot < 80_000_000L) return;
        try {
            writer.join();
            if (maxPlaced >= 3_500 || ns-filmStart > 60_000_000_000L) { filmDone = true; return; }
            lastShot = ns;
            var path = dir.resolve("film");
            Files.createDirectories(path);
            var file = path.resolve(String.format(java.util.Locale.ROOT,"%09d.png", (ns-filmStart)/1_000_000));
            var frame = new com.mojang.blaze3d.platform.NativeImage(896, 544, false);
            try (var screen = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
                screen.resizeSubRectTo(0, 0, screen.getWidth(), screen.getHeight(), frame);
            }
            writer = java.util.concurrent.CompletableFuture.runAsync(() -> {
                try (frame) { frame.writeToFile(file); }
                catch (java.io.IOException failure) {throw new java.io.UncheckedIOException(failure);}
            });
        } catch (Exception failure) { error = failure; }
    }

    private void request(String name) { capture = name; renderCapture = true; }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private void go(int state) { step = state; ticks = 0; }
}
