package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.StellarConfinementFusionReactorMachine;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.common.recipe.MachineDiagnostics;
import com.gtl.enhancedcore.common.recipe.SingleRecipeParallel;
import com.gtl.enhancedcore.integration.jade.SingleRecipeParallelProvider;
import com.gtladd.gtladditions.api.recipe.WirelessGTRecipe;
import com.gtladd.gtladditions.common.machine.multiblock.part.ThreadPartMachine;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.mojang.authlib.GameProfile;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.machine.trait.IBatchMachine;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import snownee.jade.impl.BlockAccessorImpl;

/** Test-only: unmodified production geometry, real hatches, native modifiers and server recipe ticks. */
public final class GiantRecipeChecks {
    private static Fixture fixture;
    private static final int LEGACY_STRUCTURE_TICKS = 100;
    private static final int MAX_STRUCTURE_TICKS = 600;
    private static final long MAX_STRUCTURE_MS = 30_000;
    private static int structureTicks, checks, caseTicks, lifecycleStage;
    private static long structureStarted;
    private static BigInteger expectedResumeBalance;
    private static boolean restart, initialized, prepared, displayChecked;
    private static Fixture running;
    private static int scenario;
    private static long expected;
    private static final String BOOT_ID = UUID.randomUUID().toString();
    private static final UUID FUSION_OWNER = UUID.fromString("85c2f477-ec84-4eb4-a4e4-202610010016");
    private static final UUID OTHER_OWNER = UUID.fromString("85c2f477-ec84-4eb4-a4e4-202610010017");
    private static final BigInteger NETWORK_SUPPLY = new BigInteger("1000000000000000000");
    private static final BigInteger OTHER_SUPPLY = BigInteger.valueOf(123456789L);
    private static final long CYCLE_INPUT = 71;
    private static long highestParallel;
    private static int restartStage, pendingTicks, pendingPhase, outageTicks, outageProgress, recoveryTicks;
    private static int fusionBatchStartTick, fusionFinishedBatches;
    private static long observedFusionOutput;
    private static GTRecipe observedFusionRecipe;
    private static BigInteger fusionBatchEUt;
    private static long fusionBatchParallel;
    private static BigInteger fusionBatchWealth;
    private record Fixture(StellarConfinementFusionReactorMachine machine, NotifiableFluidTank input,
                           NotifiableFluidTank output, BlockPos port) {}
    private GiantRecipeChecks() {}

    public static void setup(MinecraftServer server, boolean saved) {
        restart = saved;
        place(server.overworld(), GTLEnhancedcoreMachines.getStellarConfinementFusionReactor(), saved);
    }

    private static Block block(String id) {
        var key = new ResourceLocation(id);
        check(ForgeRegistries.BLOCKS.containsKey(key), "Unknown fixture block " + id);
        return ForgeRegistries.BLOCKS.getValue(key);
    }

    private static void place(ServerLevel world, MultiblockMachineDefinition definition, boolean saved) {
        var shape = definition.getMatchingShapes().getFirst().getBlocks();
        int solids = 0;
        int ports = 0;
        var fixtureParts = List.of((Block) GTMachines.FLUID_IMPORT_HATCH[GTValues.UV].get(),
                (Block) GTMachines.FLUID_EXPORT_HATCH[GTValues.UV].get(),
                (Block) GTMachines.ITEM_IMPORT_BUS[GTValues.IV].get(),
                (Block) GTMachines.ITEM_EXPORT_BUS[GTValues.IV].get());
        BlockPos core = null;
        BlockPos firstPort = null;
        for (int x = 0; x < shape.length; x++) for (int z = 0; z < shape[x][0].length; z++) {
            if ((x & 15) == 0 && (z & 15) == 0) world.setChunkForced(x >> 4, z >> 4, true);
            for (int y = 0; y < shape[x].length; y++) {
                var info = shape[x][y][z];
                if (info == null || info.getBlockState().isAir()) continue;
                var state = info.getBlockState();
                String id = ForgeRegistries.BLOCKS.getKey(state.getBlock()).toString();
                var pos = new BlockPos(x, 80 + y, z);
                if (state.getBlock() instanceof MetaMachineBlock && !id.equals(definition.getId().toString())) {
                    state = (ports < fixtureParts.size() ? fixtureParts.get(ports) : block("gtlcore:iridium_casing")).defaultBlockState();
                    if (firstPort == null) firstPort = pos;
                    ports++;
                }
                if (id.equals(definition.getId().toString())) {
                    core = pos;
                    continue;
                }
                if (!saved) world.setBlock(pos, state, 2 | 16);
                solids++;
            }
        }
        check(core != null, "Missing preview controller");
        check(ports >= fixtureParts.size(), "Insufficient preview hatch positions");
        if (!saved) world.setBlock(core, ((Block) definition.get()).defaultBlockState(), 3);
        var controller = (StellarConfinementFusionReactorMachine) MetaMachine.getMachine(world, core);
        check(controller != null, "Missing placed controller");
        controller.setWorkingEnabled(false);
        if (!saved) {
            var owner = FakePlayerFactory.get(world, new GameProfile(FUSION_OWNER, "fusion_grid_audit"));
            controller.onMachinePlaced(owner, new ItemStack((Block) definition.get()));
            WirelessEnergyManager.setUserEU(OTHER_OWNER, OTHER_SUPPLY);
        }
        check(FUSION_OWNER.equals(controller.getUuid()), "Fusion wireless owner was not bound/persisted");
        // Parts are collected after the native asynchronous structure check.
        fixture = new Fixture(controller, null, null, firstPort);
        beginStructureProbe();
        log("placed " + definition.getId() + " size=" + shape.length + "x" + shape[0].length
                + "x" + shape[0][0].length + " solids=" + solids + " restart=" + saved);
    }

    private static void beginStructureProbe() {
        structureTicks = 0;
        structureStarted = System.nanoTime();
    }

    private static void replacePort(Block next) {
        var level = fixture.machine().getLevel();
        var pos = fixture.port();
        var search = ((StructureSearchAccess) fixture.machine()).enhancedcore$searchBackoff();
        int previous = search.failures();
        check(level.setBlock(pos, next.defaultBlockState(), 3) && level.getBlockState(pos).getBlock() == next,
                "Fixture did not install " + next + " at " + pos);
        // An observed 0 -> positive transition, never just a stale count from the prior port.
        // The existing block-change observer wakes the search and retires its old token.
        int reset = search.failures();
        check(reset == 0, "No failure-counter reset after installing " + next + ": " + previous + " -> " + reset);
        log("structure_port stage=" + lifecycleStage + " previousFailures=" + previous + " failures=" + reset
                + " block=" + ForgeRegistries.BLOCKS.getKey(next));
        beginStructureProbe();
    }

    // The async matcher clears error before the server commits the structure. Conversely, a
    // saved isFormed flag alone does not prove that live IO has been rebound after loading.
    // Poll only: no synchronous match, formation callback, wake, lock or recipe subscription.
    private static boolean awaitStructure(String phase, int expectedParts) {
        var machine = fixture.machine();
        var search = ((StructureSearchAccess) machine).enhancedcore$searchBackoff();
        int age = ++structureTicks;
        long ms = (System.nanoTime() - structureStarted) / 1_000_000;
        boolean formed = machine.isFormed();
        boolean needsCommit = search.requiresFormation();
        int failures = search.failures();
        int parts = formed ? machine.getParts().size() : 0;
        // Give invalid ports the entire former observation window. A new failed native search
        // after the change is required; an already unformed machine is not evidence of rejection.
        boolean reject = expectedParts < 0;
        boolean ready = reject ? !formed && failures > 0 && age >= LEGACY_STRUCTURE_TICKS
                : formed && !needsCommit && parts == expectedParts;
        boolean expired = age > MAX_STRUCTURE_TICKS || ms >= MAX_STRUCTURE_MS
                || (age == MAX_STRUCTURE_TICKS && !ready);
        boolean acceptedInvalid = reject && formed && !needsCommit && age >= LEGACY_STRUCTURE_TICKS;
        if (!ready && age != LEGACY_STRUCTURE_TICKS && !expired && !acceptedInvalid) return false;
        var error = machine.getMultiblockState().error;
        String detail = "phase=" + phase + " ticks=" + age + " ms=" + ms + " formed=" + formed
                + " requiresFormation=" + needsCommit + " failures=" + failures + " parts=" + parts
                + " expectedParts=" + expectedParts + " controller=" + machine.getPos()
                + " port=" + fixture.port() + " state=" + machine.getLevel().getBlockState(fixture.port())
                + " error=" + (error == null ? "null" : error.getClass().getSimpleName());
        if (age == LEGACY_STRUCTURE_TICKS && !ready) log("structure_100t_missed " + detail);
        check(!acceptedInvalid, "Wireless fusion accepted a forbidden hatch: " + detail);
        check(!expired, "Native structure observation timed out: " + detail);
        if (!ready) return false;
        check(!machine.isInValid() && MetaMachine.getMachine(machine.getLevel(), machine.getPos()) == machine,
                "Stale controller: " + detail);
        log("native_structure_" + (reject ? "rejected " : "ready ") + detail);
        return true;
    }

    public static boolean step(MinecraftServer server) throws Exception {
        if (!initialized) {
            if (!awaitStructure(restart ? "reload" : "initial", 4)) return false;
            var machine = fixture.machine();
            fixture = collectHatches(fixture);
            if (restart) checkSavedBatch(fixture);
            else directChecks(fixture);
            check(machine.getParts().stream().noneMatch(
                    p -> p.self().getDefinition().getId().getPath().contains("energy")
                            || p.self().getDefinition().getId().getPath().contains("laser")),
                    "Wireless fusion formed with an energy/laser hatch");
            initialized = true;
            return false;
        }
        if (restart && restartStage < 2) return resumePending(server);
        if (scenario >= 3) {
            var reactor = fixture.machine();
            switch (lifecycleStage) {
                case 0 -> {
                    reactor.setWorkingEnabled(false);
                    replacePort(block("gtlcore:iridium_casing"));
                }
                case 1 -> {
                    if (!awaitStructure("optional_removed", 3)) return false;
                    check(reactor.getAdditionalThread() == 0, "Wireless fusion retained external threads");
                    check(reactor.getMaxParallel() == Integer.MAX_VALUE, "Wireless fusion lost the unbounded parallel cap");
                    check(reactor.getRecipeLogic().getMultipleThreads() == Integer.MAX_VALUE,
                            "Wireless fusion lost its infinite cross-recipe threads");
                    check(reactor.getLimitedDuration() == 20, "Wireless fusion lost the fixed 20-tick batch");
                    check(reactor.getWirelessNetworkEnergyHandler() != null, "Wireless fusion lost its grid energy handler");
                    replacePort(block("gtceu:max_parallel_hatch"));
                }
                case 2 -> {
                    if (!awaitStructure("parallel", -1)) return false;
                    replacePort((Block) GTMachines.AUTO_MAINTENANCE_HATCH.get());
                }
                case 3 -> {
                    if (!awaitStructure("maintenance", -1)) return false;
                    replacePort(block("gtladditions:thread_modifier_hatch"));
                }
                case 4 -> {
                    if (!awaitStructure("omega", -1)) return false;
                    replacePort((Block) GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].get());
                }
                case 5 -> {
                    if (!awaitStructure("wired", -1)) return false;
                    replacePort(PartAbility.INPUT_LASER.getAllBlocks().stream().findFirst().orElseThrow());
                }
                case 6 -> {
                    if (!awaitStructure("laser", -1)) return false;
                    replacePort((Block) GTMachines.FLUID_IMPORT_HATCH[GTValues.UV].get());
                    log("fusion_io_only_hatches_rejected=OK");
                }
                case 7 -> {
                    if (!awaitStructure("restored", 4)) return false;
                    check(reactor.getMaxParallel() == Integer.MAX_VALUE,
                            "Wireless fusion lost the unbounded parallel cap after reformation");
                    check(SingleRecipeParallel.current(reactor) == 0, "Idle machine reports an active batch");
                    fixture = collectHatches(fixture); // The original input block entity was replaced.
                }
                default -> {
                    check(reactor.isFormed(), "Restored hatch lost formation");
                    if (!restart) return savePending(server);
                }
            }
            if (lifecycleStage < 8) {
                lifecycleStage++;
                return false;
            }
            check(WirelessEnergyManager.getUserEU(OTHER_OWNER).equals(OTHER_SUPPLY), "Fusion charged another player's grid");
            log("COMPLETE checks=" + checks + " full_giants=1 native_cycles=3 restart=" + restart
                    + " wireless_owner_and_paid_inflight_restart=OK");
            return true;
        }
        running = fixture;
        if (!prepared) {
            prepareCycle(running, scenario % 3);
            prepared = true;
            caseTicks = 0;
            return false;
        }
        caseTicks++;
        int mode = scenario % 3;
        if (mode == 1 && caseTicks == 25) {
            check(running.input().getFluidInTank(0).getAmount() == CYCLE_INPUT, "Blocked output consumed inputs");
            clear(running.output());
            observedFusionOutput = 0;
            log("cleared full output");
        }
        if (mode == 2 && caseTicks == 25) {
            check(running.input().getFluidInTank(0).getAmount() == CYCLE_INPUT, "Unpowered cycle consumed input");
            check(MachineDiagnostics.current(running.machine()) != null, "No power diagnostic");
            seedNetwork();
            log("power restored");
        }
        // A power-only transition must wake the original order. No UI toggle, input rewrite,
        // direct findAndHandleRecipe or subscription kick is allowed to rescue this test.
        if (mode == 2 && caseTicks >= 100) {
            check(running.input().getFluidInTank(0).getAmount() != CYCLE_INPUT,
                    "Idle wireless machine did not discover restored power within 75 ticks");
        }
        if (mode != 1 || caseTicks >= 25) observeFusionBatch(running);
        if ((mode != 1 || caseTicks >= 25) && mode != 2
                && running.machine().getRecipeLogic().isIdle()
                && running.input().getFluidInTank(0).getAmount() > 0) {
            startCycle(running);
        }
        if (!running.machine().getRecipeLogic().isIdle()) {
            // A merged WirelessGTRecipe does not encode its component recipe parallel count.
            long count = CYCLE_INPUT - running.input().getFluidInTank(0).getAmount();
            check(count > 0 && count <= CYCLE_INPUT, "Active count exceeds material supply: " + count);
            highestParallel = Math.max(highestParallel, count);
            check(running.machine().getRecipeLogic().getDuration() == 20, "Fusion not fixed20");
            if (!displayChecked) {
                displayChecks(running);
                displayChecked = true;
            }
        }
        if (running.output().getFluidInTank(0).getAmount() == expected) {
            check(displayChecked, "No active tick checked GUI/Jade");
            check(running.input().getFluidInTank(0).isEmpty(), "Produced output without consuming exactly the supplied input");
            check(running.output().getFluidInTank(0).getFluid() == Fluids.LAVA, "Wrong output fluid");
            running.machine().setWorkingEnabled(false);
            check(fusionFinishedBatches == 1, "Material-bound fusion must deliver exactly one batch");
            if (mode == 2) log("idle_grid_restore_auto_retry=PASS full_delivery_after_ticks=" + (caseTicks - 25));
            check(highestParallel == CYCLE_INPUT, "Fusion did not apply the full material-bound batch: " + highestParallel);
            check(WirelessEnergyManager.getUserEU(FUSION_OWNER).compareTo(NETWORK_SUPPLY) < 0,
                    "Fusion processed without charging its owner's grid");
            check(WirelessEnergyManager.getUserEU(OTHER_OWNER).equals(OTHER_SUPPLY), "Fusion charged a different grid");
            log("native cycle OK " + running.machine().getDefinition().getId() + " mode=" + mode
                    + " output=" + expected + " ticks=" + caseTicks);
            scenario++;
            prepared = false;
        }
        check(caseTicks < 320, "Cycle stalled " + running.machine().getDefinition().getId()
                + " status=" + running.machine().getRecipeLogic().getStatus()
                + " input=" + running.input().getFluidInTank(0).getAmount()
                + " output=" + running.output().getFluidInTank(0).getAmount()
                + " diagnostic=" + MachineDiagnostics.current(running.machine()));
        return false;
    }

    private static Fixture collectHatches(Fixture old) {
        var machine = old.machine();
        NotifiableFluidTank input = null, output = null;
        for (var part : machine.getParts()) {
            check(!(part instanceof ParallelHatchPartMachine) && !(part instanceof ThreadPartMachine),
                    "Wireless fusion formed with a parallel/thread hatch");
            for (var trait : part.getRecipeHandlers()) if (trait instanceof NotifiableFluidTank tank) {
                if (tank.getHandlerIO() == IO.IN) input = tank;
                if (tank.getHandlerIO() == IO.OUT) output = tank;
            }
        }
        check(input != null && output != null, "Missing IO hatches: input=" + input + " output=" + output);
        return new Fixture(machine, input, output, old.port());
    }

    private static boolean savePending(MinecraftServer server) throws Exception {
        var f = fixture;
        pendingTicks++;
        if (pendingTicks == 1) {
            prepareCycle(f, 0);
            return false;
        }
        var logic = f.machine().getRecipeLogic();
        if (pendingPhase == 0 && logic.isIdle()) startCycle(f);
        if (pendingPhase == 2) {
            check(++recoveryTicks <= 75, "Paid batch failed to advance three ticks within 75 ticks after grid restore");
        }
        if (pendingPhase != 0) {
            check(logic.getLastRecipe() != null && logic.getProgress() >= outageProgress,
                    "Paid batch lost its recipe or progress during grid recovery");
        }
        if (logic.getLastRecipe() == null || logic.getProgress() < 5) {
            check(pendingTicks < 100, "Could not create a paid in-flight fusion save");
            return false;
        }
        check(logic.getDuration() == 20 && f.input().getFluidInTank(0).isEmpty(),
                "Saved in-flight fusion is not one material-bound batch at 20 tick");
        if (pendingPhase == 0) {
            outageProgress = logic.getProgress();
            check(NETWORK_SUPPLY.subtract(fixtureDebit(outageProgress)).equals(WirelessEnergyManager.getUserEU(FUSION_OWNER)),
                    "Wrong owner charge before in-flight power cut");
            WirelessEnergyManager.setUserEU(FUSION_OWNER, BigInteger.ZERO);
            pendingPhase = 1;
            return false;
        }
        if (pendingPhase == 1) {
            outageTicks++;
            check(logic.getProgress() == outageProgress, "Loss of grid power advanced or damped a paid fusion batch");
            check(f.input().getFluidInTank(0).isEmpty() && f.output().getFluidInTank(0).isEmpty(),
                    "Grid outage paid inputs again or produced free output");
            if (outageTicks < 25) return false;
            seedNetwork();
            pendingPhase = 2;
            log("paid_inflight_grid_outage_and_progress_preservation=OK progress=" + outageProgress);
            return false;
        }
        int resumed = logic.getProgress() - outageProgress;
        check(NETWORK_SUPPLY.subtract(fixtureDebit(resumed)).equals(WirelessEnergyManager.getUserEU(FUSION_OWNER)),
                "Restored grid debit disagrees with paid progress");
        if (resumed < 3) return false;
        log("paid_inflight_grid_resume=OK elapsed=" + recoveryTicks + " paid_ticks=" + resumed
                + " paid=" + fixtureDebit(resumed));
        check(f.input().getFluidInTank(0).isEmpty() && f.output().getFluidInTank(0).isEmpty(),
                "Saved in-flight fusion payment/output incorrect");
        f.machine().setWorkingEnabled(false);
        var data = new CompoundTag();
        data.putString("bootId", BOOT_ID);
        data.putInt("progress", logic.getProgress());
        data.putString("balance", WirelessEnergyManager.getUserEU(FUSION_OWNER).toString());
        f.machine().getHolder().self().getPersistentData().put("fusionWirelessAudit", data);
        f.machine().markDirty();
        check(server.saveEverything(true, true, true), "Could not save the real paid fusion fixture");
        log("paid_inflight_save progress=" + logic.getProgress() + " parallel=" + CYCLE_INPUT + " owner=" + FUSION_OWNER
                + " balance=" + data.getString("balance"));
        log("COMPLETE checks=" + checks + " full_giants=1 native_cycles=3 restart=false paid_inflight_saved=true");
        return true;
    }

    private static boolean resumePending(MinecraftServer server) throws Exception {
        var f = fixture;
        var logic = f.machine().getRecipeLogic();
        pendingTicks++;
        if (restartStage == 0) {
            f.machine().setWorkingEnabled(true);
            restartStage = 1;
            log("paid_inflight_restored progress=" + logic.getProgress());
        }
        check(f.input().getFluidInTank(0).isEmpty(), "Restarted paid fusion batch refunded inputs");
        var delivered = f.output().getFluidInTank(0);
        if (!delivered.isEmpty()) {
            check(delivered.getFluid() == Fluids.LAVA && delivered.getAmount() == CYCLE_INPUT * 7,
                    "Restarted paid fusion batch did not deliver exactly one batch of lava");
            var balance = WirelessEnergyManager.getUserEU(FUSION_OWNER);
            check(expectedResumeBalance.equals(balance), "Unexpected remaining payment after reload: expected="
                    + expectedResumeBalance + " actual=" + balance);
            f.machine().setWorkingEnabled(false);
            check(WirelessEnergyManager.getUserEU(OTHER_OWNER).equals(OTHER_SUPPLY), "Restarted fusion used another grid");
            log("paid_inflight_restart_delivery=OK output=497 no_double_input=true balance=" + balance);
            directChecks(f);
            restartStage = 2;
            return false;
        }
        check(pendingTicks < 160, "Saved paid fusion did not resume and deliver exactly once");
        return false;
    }

    private static void checkSavedBatch(Fixture f) {
        var saved = f.machine().getHolder().self().getPersistentData().getCompound("fusionWirelessAudit");
        check(!saved.isEmpty(), "Missing paid fusion restart snapshot");
        check(!BOOT_ID.equals(saved.getString("bootId")), "Fusion restart audit reused the same JVM");
        var logic = f.machine().getRecipeLogic();
        check(FUSION_OWNER.equals(f.machine().getUuid()),
                "Grid owner lost on restart");
        check(!logic.isWorkingEnabled() && logic.getLastRecipe() != null, "Paused paid fusion batch lost on restart");
        check(logic.getProgress() == saved.getInt("progress") && logic.getDuration() == 20,
                "Paid fusion progress/duration changed on restart");
        check(f.input().getFluidInTank(0).isEmpty() && f.output().getFluidInTank(0).isEmpty(),
                "Restart refunded inputs or duplicated pending fusion output");
        var savedBalance = new BigInteger(saved.getString("balance"));
        check(WirelessEnergyManager.getUserEU(FUSION_OWNER).equals(savedBalance),
                "Paid fusion grid balance changed while paused/restarting");
        int remaining = logic.getDuration() - logic.getProgress();
        check(remaining > 0 && remaining < 20, "Missing in-flight progress at reload");
        expectedResumeBalance = savedBalance.subtract(fixtureDebit(remaining));
        check(WirelessEnergyManager.getUserEU(OTHER_OWNER).equals(OTHER_SUPPLY), "Other grid balance changed on restart");
    }

    private static void directChecks(Fixture f) {
        var machine = f.machine();
        machine.getRecipeLogic().resetRecipeLogic();
        machine.setWorkingEnabled(false);
        ((IBatchMachine) machine).setBatchEnabled(false);
        clear(f.output());
        fusionWirelessChecks(f);
    }

    /**
     * 恒星堆对齐 {@code gtladditions:forge_of_the_antichrist} 的电与并行模型（用户 2026-10-05 指定）：
     * 电网抽电、无限并行（GTLCore {@code Integer.MAX_VALUE}）、无限线程（重写为 {@code Integer.MAX_VALUE}）。
     * 其批量由多配方逻辑内部生成，不走 {@code fullModifyRecipe}，因此这里直接核对契约字段。
     */
    private static void fusionWirelessChecks(Fixture f) {
        var machine = f.machine();
        check(FUSION_OWNER.equals(machine.getUuid()), "Wireless fusion owner binding was lost");
        // 3.6.10+ advertises VEX[tier] for a bound wireless owner, even on an empty grid.
        // Measure the actual wired containers rather than mistaking that value for hatch voltage.
        var wired = machine.getEnergyContainer();
        check(wired.getInputVoltage() == 0L && wired.getHighestInputVoltage() == 0L
                        && wired.getOutputVoltage() == 0L && wired.getInputAmperage() == 0L
                        && wired.getOutputAmperage() == 0L && wired.getNumHighestInputContainers() == 0
                        && wired.getEnergyCapacity() == 0L && wired.getEnergyStored() == 0L,
                "Wireless fusion must not depend on wired energy voltage");
        var balance = WirelessEnergyManager.getUserEU(FUSION_OWNER);
        check(balance.equals(restart ? expectedResumeBalance : BigInteger.ZERO),
                "Unexpected balance when checking wireless tier: " + balance);
        // 0 EU and this fixture's just-under-10^18 EU map to 0 and 28 respectively.
        int virtualTier = restart ? 28 : 0;
        long advertised = restart ? 576460752303423488L : 8L;
        check(machine.getTier() == virtualTier && GTValues.VEX[virtualTier] == advertised
                        && machine.getMaxVoltage() == advertised,
                "Unexpected wireless tier/voltage: tier=" + machine.getTier()
                        + " voltage=" + machine.getMaxVoltage() + " grid=" + balance);
        log("wireless_voltage tier=" + machine.getTier() + " advertised=" + machine.getMaxVoltage()
                + " wiredIn=" + wired.getInputVoltage() + " wiredOut=" + wired.getOutputVoltage()
                + " wiredCapacity=" + wired.getEnergyCapacity() + " grid=" + balance);
        check(machine.getMaxParallel() == Integer.MAX_VALUE, "Wireless fusion parallel cap is not unbounded");
        check(machine.getRecipeLogic().getMultipleThreads() == Integer.MAX_VALUE,
                "Wireless fusion thread cap is not unbounded: " + machine.getRecipeLogic().getMultipleThreads());
        check(machine.getLimitedDuration() == 20, "Wireless fusion batch duration is not fixed at 20 ticks");
        var handler = machine.getWirelessNetworkEnergyHandler();
        check(handler != null, "Wireless fusion lost its grid energy handler");
        WirelessEnergyManager.setUserEU(FUSION_OWNER, BigInteger.ZERO);
        check(!handler.isOnline(), "Empty grid still reports wireless power");
        seedNetwork();
        check(handler.isOnline(), "Seeded grid is not reported as online");
        check(handler.getMaxAvailableEnergy().equals(NETWORK_SUPPLY),
                "Wireless handler did not expose the grid balance: " + handler.getMaxAvailableEnergy());
        check(WirelessEnergyManager.getUserEU(OTHER_OWNER).equals(OTHER_SUPPLY),
                "Seeding one grid charged another owner");
        ((IBatchMachine) machine).setBatchEnabled(true);
        check(!((IBatchMachine) machine).isBatchEnabled() && !((IBatchMachine) machine).supportsBatchProcessing(),
                "Fixed20 reactor enabled time-window batch");
        log("wireless fusion OK maxParallel=" + machine.getMaxParallel()
                + " threads=" + machine.getRecipeLogic().getMultipleThreads()
                + " duration=" + machine.getLimitedDuration() + " maxVoltage=" + machine.getMaxVoltage()
                + " grid=" + handler.getMaxAvailableEnergy());
    }

    private static void displayChecks(Fixture f) {
        var machine = f.machine();
        var lines = new ArrayList<Component>();
        machine.addDisplayText(lines);
        check(lines.stream().anyMatch(line -> line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                && translated.getKey().equals("tooltip.gtl_enhancedcore.stellar_confinement_fusion_reactor.parallel")),
                "GUI is missing the wireless fusion parallel/threads line");
        var world = (ServerLevel) machine.getLevel();
        var player = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "giant_audit"));
        var pos = machine.getPos();
        var data = new CompoundTag();
        var accessor = new BlockAccessorImpl.Builder().level(world).player(player).serverData(data)
                .serverConnected(true).showDetails(true).blockState(world.getBlockState(pos))
                .blockEntity(() -> world.getBlockEntity(pos))
                .hit(new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false)).build();
        new SingleRecipeParallelProvider().appendServerData(data, accessor);
        check(data.getCompound("enhancedSingleRecipeParallel").isEmpty(),
                "Wireless fusion must not expose the same-recipe lane component");
        machine.createUI(player);
    }

    private static boolean startCycle(Fixture f) {
        // Fusion's own multi-recipe logic assembles and pays for each batch.
        f.machine().setWorkingEnabled(true);
        ((IRecipeCapabilityMachine) f.machine()).upDate();
        return !f.machine().getRecipeLogic().isIdle();
    }

    private static void prepareCycle(Fixture f, int mode) throws Exception {
        displayChecked = false;
        caseTicks = 0;
        fusionFinishedBatches = 0;
        observedFusionOutput = 0;
        observedFusionRecipe = null;
        f.machine().getRecipeLogic().resetRecipeLogic();
        clear(f.input());
        clear(f.output());
        f.input().setFluidInTank(0, FluidStack.create(Fluids.WATER, CYCLE_INPUT));
        expected = CYCLE_INPUT * 7;
        highestParallel = 0;
        WirelessEnergyManager.setUserEU(FUSION_OWNER, mode == 2 ? BigInteger.ZERO : NETWORK_SUPPLY);
        if (mode == 1) f.output().setFluidInTank(0, FluidStack.create(Fluids.LAVA, f.output().getTankCapacity(0)));
        boolean started = startCycle(f);
        log("cycle setup " + f.machine().getDefinition().getId() + " mode=" + mode + " started=" + started);
    }
    private static long fixtureEUt(long parallel) {
        // Isolated KJS duration 20 becomes 4 at GTLCore's global durationMultiplier=0.2.
        // ADD sums input EU/t * parallel * source ticks, then integer-divides by the
        // fixed 20-tick batch. No SF-specific EU reduction, no per-parallel rounding.
        return 32768L * parallel * 4 / 20;
    }

    private static BigInteger fixtureDebit(int paidTicks) {
        return BigInteger.valueOf(fixtureEUt(CYCLE_INPUT)).multiply(BigInteger.valueOf(paidTicks));
    }

    private static void beginFusionBatch(Fixture f) throws Exception {
        var logic = f.machine().getRecipeLogic();
        observedFusionRecipe = logic.getLastRecipe();
        fusionBatchStartTick = caseTicks;
        check(logic.getDuration() == 20, "Fusion batch does not use the fixed 20-tick duration: " + logic.getDuration());
        fusionBatchParallel = CYCLE_INPUT - f.input().getFluidInTank(0).getAmount();
        check(fusionBatchParallel > 0, "Fusion batch has no consumed input");
        check(observedFusionRecipe instanceof WirelessGTRecipe,
                "Expected native merged wireless recipe, got " + observedFusionRecipe.id);
        fusionBatchEUt = ((WirelessGTRecipe) observedFusionRecipe).getWirelessEuTickInputs().abs();
        check(fusionBatchEUt.signum() > 0, "Merged recipe does not charge EU");
        if (Boolean.getBoolean("gtl.orbital.fusionProduction")) {
            long expectedEUt = fixtureEUt(fusionBatchParallel);
            check(fusionBatchEUt.equals(BigInteger.valueOf(expectedEUt)),
                    "Unexpected fixture EU/t: " + fusionBatchEUt + " expected=" + expectedEUt);
        }
        fusionBatchWealth = WirelessEnergyManager.getUserEU(FUSION_OWNER);
        if (scenario % 3 == 2) log("idle_grid_native_start after_ticks=" + (caseTicks - 25)
                + " input_remaining=" + f.input().getFluidInTank(0).getAmount());
    }
    private static void observeFusionBatch(Fixture f) throws Exception {
        var logic = f.machine().getRecipeLogic();
        long output = f.output().getFluidInTank(0).getAmount();
        if (observedFusionRecipe == null && !logic.isIdle() && logic.getLastRecipe() != null
                && output == observedFusionOutput) {
            // 多配方逻辑自行开工，这里只负责在批次首次可见时记账。
            beginFusionBatch(f);
        }
        if (output > observedFusionOutput) {
            check(observedFusionRecipe != null, "Fusion delivered without a recorded paid batch");
            BigInteger paid = fusionBatchWealth.subtract(WirelessEnergyManager.getUserEU(FUSION_OWNER));
            BigInteger required = fusionBatchEUt.multiply(BigInteger.valueOf(20));
            check(paid.equals(required),
                    "Fusion wireless payment differed from 20 x EUt: paid=" + paid + " required=" + required);
            check(output - observedFusionOutput == fusionBatchParallel * 7,
                    "Fusion batch output did not match its material-bound parallel: " + fusionBatchParallel);
            log("BATCH index=" + fusionFinishedBatches + " mode=" + (scenario % 3)
                    + " case_ticks=" + (caseTicks - fusionBatchStartTick) + " recipe=" + observedFusionRecipe.id
                    + " parallel=" + fusionBatchParallel
                    + " EUt=" + fusionBatchEUt + " paid=" + paid + " output=" + (output - observedFusionOutput));
            fusionFinishedBatches++;
            observedFusionOutput = output;
            observedFusionRecipe = null;
        } else if (observedFusionRecipe != null) {
            check(logic.getLastRecipe() == observedFusionRecipe, "Active fusion recipe changed before output delivery");
        }
    }

    private static void seedNetwork() {
        WirelessEnergyManager.setUserEU(FUSION_OWNER, NETWORK_SUPPLY);
    }
    private static void clear(NotifiableFluidTank tank) {
        for (int i = 0; i < tank.getTanks(); i++) tank.setFluidInTank(i, FluidStack.empty());
    }
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new IllegalStateException(message);
    }
    private static void log(String message) { GTLEnhancedcore.LOGGER.info("[GIANT_RECIPE] {}", message); }
}
