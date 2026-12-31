package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.sun.management.ThreadMXBean;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** A repeatable, isolated late-game load. Never joins an existing server or opens an existing save. */
@Mod("enhancedcore_audit")
public final class LateGameLoad {
    static final boolean LARGE = Boolean.getBoolean("gtl.lategame.large");
    private static final int HOSTS = LARGE ? 144 : 96, WARM = LARGE ? 400 : 200;
    private static final int STEADY = LARGE ? 800 : 280, STALLED = LARGE ? 800 : 320;
    private static final int RECOVERY = LARGE ? 800 : 320, LATE = LARGE ? 800 : 200;
    private static final int INSERT = WARM + STEADY, RESTORE = INSERT + STALLED, FINAL = RESTORE + RECOVERY, END = FINAL + LATE;
    private static final String[] METRICS = {"wallNs", "threadNs", "allocBytes", "lookupsNs", "lookupBytes",
            "driverNs", "intervalNs", "restNs", "restBytes"};
    private final ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();
    private final long[][] series = new long[METRICS.length][END];
    private final List<Map<String, Object>> marks = new ArrayList<>();
    private volatile boolean start, done, stopped;
    private Path dir;
    private int stage, age, loadTick, built, readyTicks, installed, drainedLiquids;
    private long startNs, alloc, cpu, last, id, interval;
    private boolean measured;
    private LateGameGrid rig;
    private LateGameFactory factory;
    private Recording recording;
    private ServerPlayer operator;

    public LateGameLoad() {
        if (!Boolean.getBoolean("gtl.lategame")) return;
        if (FMLEnvironment.dist.isClient()) MinecraftForge.EVENT_BUS.addListener(new Client()::tick);
        else MinecraftForge.EVENT_BUS.addListener(this::dedicated);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::before);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::after);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent event) {
        stopped = true;
        if (operator != null) save();
    }

    private void dedicated(ServerStartedEvent event) {
        var server = event.getServer();
        var root = Path.of("").toAbsolutePath().normalize();
        var world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var name = System.getProperty("gtl.lategame.world", "");
        if (!root.getParent().getParent().endsWith("_work") || !root.endsWith("dedicated")
                || !Files.isRegularFile(root.resolve("lategame.marker")) || !name.matches("load-[0-9]{10,19}")
                || !world.equals(root.resolve(name)) || Files.exists(world.resolve("level.dat_old"))
                || !server.isDedicatedServer() || !server.getLocalIp().equals("127.0.0.1"))
            throw new IllegalStateException("Dedicated audit requires a fresh, isolated local world");
        dir = root;
        try {
            var level = server.overworld();
            var rules = level.getGameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            for (int x = -3; x <= 2; x++) for (int z = -4; z <= 3; z++) level.setChunkForced(x, z, true);
            operator = FakePlayerFactory.get(level, new GameProfile(
                    UUID.fromString("06e65291-f3aa-4231-a48a-32bc32a5b629"), "LateLoad"));
            operator.getAbilities().instabuild = true;
            operator.setPos(0.5, 317, 0.5);
            record("version", ModList.get().getModContainerById("gtl_enhancedcore").orElseThrow().getModInfo().getVersion().toString());
            record("dedicated", Map.of("forcedChunks", 48, "fakePlayer", true));
            start = true;
        } catch (Throwable error) {
            fail(error);
            server.halt(false);
        }
    }

    private void save() {
        if (dir == null) return;
        try {
            boolean passed = stopped && errors.isEmpty() && report.containsKey("repair");
            var data = Map.of("passed", passed, "status", passed ? "PASS" : done && !errors.isEmpty() ? "FAIL" : "RUNNING",
                    "results", report, "errors", errors, "marks", marks);
            Files.writeString(dir.resolve("late-results.json"), new GsonBuilder().setPrettyPrinting().create().toJson(data));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void record(String key, Object value) {
        System.out.println("[LateLoad] " + key + " " + value);
        report.put(key, value);
        marks.add(Map.of("name", key, "ms", System.currentTimeMillis(), "loadTick", loadTick));
        save();
    }

    private void diagnostic(String part, Throwable error) {
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        errors.add(text.toString());
        record(part + "Failure", error.toString());
    }

    private void fail(Throwable error) {
        error.printStackTrace();
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        errors.add(text.toString());
        System.out.println("[LateLoad] failure at " + age + " load " + loadTick + " " + error);
        done = true;
        save();
    }

    // Keep all client screen types outside the class verified on a dedicated server.
    private final class Client {
        private void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var mc = Minecraft.getInstance();
            if (mc.getOverlay() != null) return;
            try {
                if (stage == 0) {
                    var path = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                    if (!path.getParent().getParent().endsWith("_work") || !Files.isRegularFile(path.resolve("lategame.marker")))
                        throw new IllegalStateException("Missing isolated marker");
                    dir = path;
                    if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                    if (!(mc.screen instanceof TitleScreen)) return;
                    String name = "load-" + System.currentTimeMillis();
                    LateGameGrid.require(mc.getConnection() == null && !Files.exists(dir.resolve("saves/" + name)), "fresh world");
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    stage = 1;
                    record("version", ModList.get().getModContainerById("gtl_enhancedcore").orElseThrow().getModInfo().getVersion().toString());
                    try { record("rendererIteration", LateGameContracts.rendererIteration()); }
                    catch (Throwable error) { diagnostic("rendererIteration", error); }
                    mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings("Late load", GameType.CREATIVE,
                            false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(20261231L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                } else if (stage == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                    mc.setScreen(null);
                    start = true;
                    stage = 2;
                } else if (stage == 2 && done) {
                    mc.level.disconnect();
                    mc.clearLevel();
                    mc.setScreen(new TitleScreen());
                    stage = 3;
                } else if (stage == 3 && stopped) {
                    save();
                    stage = 4;
                    mc.stop();
                }
            } catch (Throwable error) {
                fail(error);
                stage = 4;
                mc.stop();
            }
        }
    }

    private void before(TickEvent.ServerTickEvent event) {
        if (!measured || done || event.phase != TickEvent.Phase.START) return;
        long now = System.nanoTime();
        interval = now - last;
        last = startNs = now;
        cpu = bean.getCurrentThreadCpuTime();
        alloc = bean.getThreadAllocatedBytes(id);
    }

    private void after(TickEvent.ServerTickEvent event) {
        if (!start || done || event.phase != TickEvent.Phase.END) return;
        if (operator == null && event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        try {
            var player = operator != null ? operator : event.getServer().getPlayerList().getPlayers().getFirst();
            age++;
            if (age < 15) return;
            if (age == 15) {
                if (operator == null) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(0.5, LARGE ? 317.0 : 256.0, 0.5);
                }
                rig = new LateGameGrid(player);
                factory = new LateGameFactory(player, HOSTS);
                record("owner", "isolated, fresh 20261231 flat world");
                return;
            }
            if (age < 35) return;
            if (age == 35) {
                try { record("refund", LateGameRefundCheck.run()); }
                catch (Throwable error) { diagnostic("refund", error); }
                return;
            }
            if (age == 36) {
                try { record("lookup", rig.standalone()); }
                catch (Throwable error) { diagnostic("lookup", error); }
                return;
            }
            if (age < 37 + LateGameGrid.ROWS) {
                rig.build(age - 37);
                return;
            }
            if (built < HOSTS) {
                factory.build(built++);
                if (built % 16 == 0) record("built" + built, factory.formed());
                return;
            }
            if (!measured && loadTick == 0) {
                var anchor = rig.anchor();
                if (anchor == null) throw new AssertionError("AE2 power node unavailable");
                if (readyTicks % 20 == 0) factory.connect(anchor);
                var grid = anchor.getGrid();
                int formed = factory.formed(), online = factory.online(grid), ports = rig.online(grid);
                if (++readyTicks % 60 == 0) record("connecting" + readyTicks, List.of(formed, online, ports, grid.size()));
                if (readyTicks > 900) throw new AssertionError("formation or network failed " + formed + " " + online + " " + ports);
                if (readyTicks < 60 || formed != HOSTS || online != HOSTS || ports != rig.expectedOnline()) return;
                if (installed < LateGameGrid.SOURCES) {
                    rig.install(installed++);
                    return;
                }
                if (installed++ == LateGameGrid.SOURCES) {
                    factory.prime(grid);
                    rig.seed(grid);
                    record("network", Map.of("large", LARGE, "refusedTypesPerPort", LateGameGrid.LIQUIDS, "lookupsPerTick", LateGameGrid.QUERIES, "nodes", grid.size(), "productionHosts", formed, "productionPorts", online,
                            "loopbackPorts", LateGameGrid.PORTS, "lookupPorts", LateGameGrid.SOURCES,
                            "preloadedTypes", LateGameGrid.TYPES + LateGameGrid.PORTS, "drives", 8));
                    return;
                }
                if (installed < LateGameGrid.SOURCES + 42) return;
                id = Thread.currentThread().threadId();
                LateGameGrid.require(bean.isThreadAllocatedMemoryEnabled() && bean.isThreadCpuTimeEnabled(), "JVM counters unavailable");
                if (FlightRecorder.isAvailable()) {
                    recording = new Recording();
                    recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(4)).withStackTrace();
                    recording.enable("jdk.ObjectAllocationSample").with("throttle", "100/s").withStackTrace();
                    recording.enable("jdk.GarbageCollection");
                    recording.enable("jdk.GCPhasePause").withThreshold(Duration.ZERO);
                    recording.setMaxSize(80L << 20);
                    recording.start();
                }
                record("warmup", WARM);
                last = System.nanoTime();
                measured = true;
                return;
            }
            var grid = rig.anchor().getGrid();
            int t = loadTick++;
            if (report.containsKey("drained")) {
                var result = factory.repairTick(grid);
                if (result != null) {
                    record("repair", result);
                    done = true;
                }
                return;
            }
            if (t < END) {
                long driveStarted = System.nanoTime();
                if (t >= INSERT && t < INSERT + LateGameGrid.OBSTRUCTION_BATCHES) rig.obstruct(t - INSERT);
                if (t == RESTORE) rig.restore();
                if (t > RESTORE && drainedLiquids == 0 && rig.pendingLiquids() == 0) drainedLiquids = t - RESTORE;
                rig.supply(t);
                factory.tick(grid, true);
                long a = bean.getThreadAllocatedBytes(id), lookup = System.nanoTime();
                rig.lookup(t);
                long finish = System.nanoTime();
                long after = bean.getThreadAllocatedBytes(id);
                series[0][t] = finish - startNs;
                series[1][t] = bean.getCurrentThreadCpuTime() - cpu;
                series[2][t] = after - alloc;
                series[3][t] = finish - lookup;
                series[4][t] = after - a;
                series[5][t] = lookup - driveStarted;
                series[6][t] = interval;
                series[7][t] = driveStarted - startNs;
                series[8][t] = a - alloc;
                if (t + 1 == WARM) record("ready", grid.size());
                if (t + 1 == INSERT) sample("steady", WARM, INSERT);
                if (t + 1 == RESTORE) {
                    sample("refusing", INSERT, RESTORE);
                    record("backlog", rig.account(grid, true));
                }
                if (t + 1 == FINAL) {
                    sample("restoring", RESTORE, FINAL);
                    record("afterRestore", rig.waiting());
                    record("fluidDrainTicks", drainedLiquids);
                    LateGameGrid.require(drainedLiquids > 0, "Fluid queue not empty in recovery window");
                }
                if (t + 1 == END) {
                    measured = false;
                    sample("resumed", FINAL, END);
                    sample("total", WARM, END);
                    var data = Map.of("names", METRICS, "values", series, "bounds", new int[]{WARM, INSERT, RESTORE, FINAL, END});
                    Files.writeString(dir.resolve("late-series.json"), new GsonBuilder().create().toJson(data));
                    if (recording != null) {
                        recording.stop();
                        recording.dump(dir.resolve("late-profile.jfr"));
                        recording.close();
                    }
                }
                if (loadTick % 80 == 0) {
                    LateGameGrid.require(factory.formed() == HOSTS && factory.online(grid) == HOSTS
                            && rig.online(grid) == rig.expectedOnline(), "disconnected ports " + t);
                    System.out.println("[LateLoad] tick " + loadTick + " nodes " + grid.size() + " waiting " + rig.waiting());
                }
            } else {
                factory.tick(grid, false);
                if (t - END >= 80 && factory.pending() == 0 && rig.waiting() == 0) {
                    record("factory", factory.finish(grid));
                    record("receipts", rig.account(grid, false));
                    record("drained", t - END);
                    factory.beginRepair();
                } else if (t - END > 600) {
                    throw new AssertionError("not drained " + factory.pending() + " orders " + rig.waiting() + " buffered");
                }
            }
        } catch (Throwable failure) {
            fail(failure);
        } finally {
            if (done && operator != null) event.getServer().halt(false);
        }
    }

    private void sample(String key, int from, int to) {
        var result = new LinkedHashMap<String, Object>();
        for (int i = 0; i < METRICS.length; i++) {
            long[] window = Arrays.copyOfRange(series[i], from, to);
            Arrays.sort(window);
            result.put(METRICS[i], Map.of("mean", Arrays.stream(window).sum() / window.length, "p50", window[(window.length - 1) / 2],
                    "p95", window[(95 * window.length - 1) / 100], "p99", window[(99 * window.length - 1) / 100],
                    "max", window[window.length - 1]));
        }
        result.put("over50ms", Arrays.stream(series[0], from, to).filter(n -> n > 50_000_000L).count());
        result.put("ticks", to - from);
        record(key, result);
    }
}
