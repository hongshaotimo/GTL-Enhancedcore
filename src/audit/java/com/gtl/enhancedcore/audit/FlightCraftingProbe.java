package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.core.definitions.AEBlocks;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.concurrent.Future;

/** Runs only in a marked disposable factory copy, without teleporting between flight waypoints. */
@Mod("enhancedcore_audit")
public final class FlightCraftingProbe {
    private static final BlockPos CPU = new BlockPos(10, -38, -7);
    private static final BlockPos PROVIDER = CPU.north();
    private static final BlockPos BARREL = PROVIDER.north();
    private static final IActionSource SOURCE = IActionSource.empty();
    private static final long ORDER = 1_000_000;
    private static final double X = 26.5, Y = -24.0, Z = -20.5;
    // Cross the factory diagonally in each lap and bring different chunks into view on both axes.
    private static final double[][] PATH = {{132.5, 91.5}, {-94.5, 91.5}, {132.5, -95.5}, {-95.5, -95.5}, {X, Z}};
    private volatile Path root;
    private volatile Throwable failure;
    private volatile int state;
    private volatile int leg = -1;
    private volatile boolean done;
    private volatile boolean complete;
    private final FlightPacingChecks pacing = new FlightPacingChecks();
    private final FlightJeiOwnershipProbe jei = new FlightJeiOwnershipProbe();
    private long begin;
    private long flyAfter;
    private int route;
    private int lap;
    private long returnAfter;
    private int flightTicks;
    private long produced;
    private int startedServerTick;
    private Future<ICraftingPlan> calculation;
    private AEItemKey input, output;
    private OverlimitCraftingStorageMachine storage;

    public FlightCraftingProbe() {
        if (!Boolean.getBoolean("gtl.enhancedcore.flightAudit")) return;
        MinecraftForge.EVENT_BUS.addListener(this::clientTick);
        MinecraftForge.EVENT_BUS.addListener(this::serverTick);
    }

    private void serverTick(TickEvent.ServerTickEvent event) {
        if (root == null || done || failure != null || event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        var player = server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
        if (player == null) return;
        try {
            int tick = server.getTickCount();
            ServerLevel level = server.overworld();
            if (state == 0) {
                startedServerTick = tick;
                player.setGameMode(GameType.CREATIVE);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(level, X, Y, Z, java.util.Set.of(), -45, 28);
                state = 1;
                return;
            }
            if (state == 1) {
                if (tick - startedServerTick < 140 || !level.hasChunkAt(CPU)) return;
                for (BlockPos p : new BlockPos[]{CPU, CPU.west(), PROVIDER, BARREL})
                    if (!level.isEmptyBlock(p)) throw new IllegalStateException("Fixture not in empty air: " + p);
                input = AEItemKey.of(Items.STONE);
                output = AEItemKey.of(Items.DIAMOND);
                level.setBlockAndUpdate(CPU, ForgeRegistries.BLOCKS.getValue(
                        GTLEnhancedcore.id("overlimit_crafting_storage")).defaultBlockState());
                level.setBlockAndUpdate(CPU.west(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                level.setBlockAndUpdate(PROVIDER, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState());
                level.setBlockAndUpdate(BARREL, Blocks.BARREL.defaultBlockState());
                storage = (OverlimitCraftingStorageMachine) MetaMachine.getMachine(level, CPU);
                var provider = (PatternProviderBlockEntity) level.getBlockEntity(PROVIDER);
                provider.getLogic().getPatternInv().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                        new GenericStack[]{new GenericStack(input, 1)}, new GenericStack[]{new GenericStack(output, 1)}));
                provider.getLogic().updatePatterns();
                state = 2;
                return;
            }
            var grid = storage.getGrid();
            if (!storage.isOperational() || grid == null) {
                if (state > 3) throw new IllegalStateException("Flight left active AE grid");
                return;
            }
            var service = grid.getCraftingService();
            var store = grid.getStorageService().getInventory();
            var capacity = storage.getCapacityCpu();
            if (state == 2 && service.getCpus().contains(capacity) && !service.getCraftingFor(output).isEmpty()) {
                grid.getStorageService().addGlobalStorageProvider(mounts -> mounts.mount(new MEStorage() {
                    private long remaining = ORDER * 2;
                    @Override public void getAvailableStacks(KeyCounter counter) { counter.add(input, remaining); }
                    @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource actor) {
                        if (!input.equals(key)) return 0;
                        long taken = Math.min(remaining, amount);
                        if (mode == Actionable.MODULATE) remaining -= taken;
                        return taken;
                    }
                    @Override public Component getDescription() { return Component.literal("Flight test input"); }
                }));
                calculation = service.beginCraftingCalculation(level, () -> SOURCE, output, ORDER,
                        CalculationStrategy.REPORT_MISSING_ITEMS);
                state = 3;
            } else if (state == 3 && calculation.isDone()) {
                var plan = calculation.get();
                if (plan.simulation() || !service.submitJob(plan, null, capacity, true, SOURCE).successful())
                    throw new IllegalStateException("AE order was not accepted");
                flyAfter = System.nanoTime() + 28_000_000_000L;
                mark("AE_STARTED", "order=" + ORDER + "\tloadedChunks=" + level.getChunkSource().getLoadedChunksCount());
                state = 4;
            } else if (state == 4) {
                if (tick % 4 == 0) {
                    // Drive the true provider/CPU by consuming returned inputs periodically. The
                    // barrel itself stands in for the external processing machine, not for AE.
                    var barrel = (BarrelBlockEntity) level.getBlockEntity(BARREL);
                    long count = 0;
                    for (int i = 0; i < barrel.getContainerSize(); i++) {
                        var stack = barrel.getItem(i);
                        if (stack.is(Items.STONE)) count += barrel.removeItem(i, stack.getCount()).getCount();
                    }
                    if (count > 0) {
                        long accepted = store.insert(output, count, Actionable.MODULATE, SOURCE);
                        if (accepted != count) throw new IllegalStateException("AE CPU did not accept expected output: " + accepted + "/" + count);
                        produced += accepted;
                    }
                }
                if (tick % 100 == 0 || complete) mark(complete ? "COMPLETE" : "ACTIVE", "leg=" + leg + "\toutputs=" + produced
                        + "\tjobs=" + storage.getActiveJobCount() + "\ttick=" + tick
                        + "\tloadedChunks=" + level.getChunkSource().getLoadedChunksCount() + "\tx=" + player.getX() + "\tz=" + player.getZ());
                if (complete) {
                    if (storage.getActiveJobCount() != 1 || produced <= 0) throw new IllegalStateException("Flight never overlapped processing");
                    done = true;
                }
            }
        } catch (Throwable error) { failure = error; }
    }

    private void clientTick(TickEvent.ClientTickEvent event) {
        var mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.END) {
            if (mc.getSingleplayerServer() == null || mc.level == null || mc.player == null) return;
            if (root == null) {
                var candidate = mc.gameDirectory.toPath();
                if (!Files.isRegularFile(candidate.resolve("memory-audit.marker"))) return;
                begin = System.nanoTime();
                mc.options.pauseOnLostFocus = false;
                root = candidate;
            }
            if (done && Boolean.getBoolean("gtl.enhancedcore.flightPacingChecks")) {
                try {
                    if (!pacing.tick(mc, root)) return;
                } catch (Exception | AssertionError e) {
                    GTLEnhancedcore.LOGGER.error("[FLIGHT] Pacing checks did not complete", e);
                }
            }
            if (done && Boolean.getBoolean("gtl.enhancedcore.flightJeiAudit")) {
                try {
                    if (!jei.tick(mc, root)) return;
                } catch (Exception e) {
                    GTLEnhancedcore.LOGGER.error("[FLIGHT] JEI did not complete", e);
                }
            }
            if (failure != null || done || System.nanoTime() - begin > 240_000_000_000L) {
                mc.options.keyUp.setDown(false);
                mc.options.keySprint.setDown(false);
                if (!done) GTLEnhancedcore.LOGGER.error("[FLIGHT] Did not complete at state " + state + " leg " + leg, failure);
                mc.stop();
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (state != 4 || player == null || done || failure != null || complete || System.nanoTime() < flyAfter) return;
        try {
            if (leg < 0) { leg = 0; mark("FLY_START", "x=" + player.getX() + "\tz=" + player.getZ()); }
            if (returnAfter != 0) {
                if (System.nanoTime() >= returnAfter) complete = true;
                return;
            }
            double[] next = PATH[route];
            double dx = next[0] - player.getX(), dz = next[1] - player.getZ();
            if (dx*dx + dz*dz < 9) {
                mark("LEG_END", "leg=" + leg + "\tflightTicks=" + flightTicks + "\tx=" + player.getX() + "\tz=" + player.getZ());
                if (++route == PATH.length) {
                    route = 0;
                    if (++lap >= 2) {
                        mc.options.keyUp.setDown(false);
                        mc.options.keySprint.setDown(false);
                        mark("FLY_END", "laps=" + lap);
                        returnAfter = System.nanoTime() + 10_000_000_000L;
                        return;
                    }
                }
                leg++;
                next = PATH[route];
                dx = next[0] - player.getX(); dz = next[1] - player.getZ();
            }
            player.setYRot((float)Math.toDegrees(Math.atan2(-dx, dz)));
            player.setXRot(28);
            mc.options.keyUp.setDown(true);
            mc.options.keySprint.setDown(true);
            flightTicks++;
        } catch (Exception error) { failure = error; }
    }

    private synchronized void mark(String event, String fields) throws Exception {
        Files.writeString(root.resolve("flight.tsv"), Instant.now() + "\t" + event + "\t" + fields + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
