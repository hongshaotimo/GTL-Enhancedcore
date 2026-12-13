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
import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.ae2.graph.AeGraphPlan;

@Mod("enhancedcore_audit")
public final class OverlimitCraftingClientChecks {
    private static final long HUGE = 9_200_000_000_000_000_000L;
    private static final BlockPos STORAGE = new BlockPos(8, 4, 8);
    private static final BlockPos PROVIDER = STORAGE.north();
    private Path root;
    private int step;
    private OverlimitCraftingStorageMachine storage;
    private Future<ICraftingPlan> large;
    private Future<ICraftingPlan> small;
    private volatile boolean ready;
    private volatile Throwable failure;
    private int frames;
    private int checkTicks;
    private boolean done;

    public OverlimitCraftingClientChecks() {
        if (Boolean.getBoolean("gtl.overlimitCrafting.audit")) {
            MinecraftForge.EVENT_BUS.addListener(this::serverTick);
            MinecraftForge.EVENT_BUS.addListener(this::clientTick);
        }
    }

    private void serverTick(TickEvent.ServerTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || ready || failure != null) return;
        try { checkCrafting(tick.getServer()); }
        catch (Throwable error) { failure = error; }
    }

    private void checkCrafting(MinecraftServer server) throws Exception {
        var level = server.overworld();
        var player = server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
        if (player == null) return;
        require(++checkTicks < 650, "Crafting fixture did not progress beyond step " + step
                + (storage == null ? "" : " (AE online: " + storage.isOperational() + ")"));
        var input = AEItemKey.of(Items.STONE);
        var output = AEItemKey.of(Items.DIAMOND);
        if (step == 0) {
            level.setDayTime(6000);
            require(server.getRecipeManager().byKey(GTLEnhancedcore.id("equipment/overlimit_crafting_storage")).isPresent(),
                    "Missing survival recipe");
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            level.setBlockAndUpdate(STORAGE, ForgeRegistries.BLOCKS.getValue(
                    GTLEnhancedcore.id("overlimit_crafting_storage")).defaultBlockState());
            level.setBlockAndUpdate(STORAGE.west(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
            level.setBlockAndUpdate(PROVIDER, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState());
            storage = (OverlimitCraftingStorageMachine) MetaMachine.getMachine(level, STORAGE);
            var provider = (PatternProviderBlockEntity) level.getBlockEntity(PROVIDER);
            provider.getLogic().getPatternInv().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    new GenericStack[]{new GenericStack(input, 1)}, new GenericStack[]{new GenericStack(output, 1)}));
            provider.getLogic().updatePatterns();
            player.teleportTo(level, 10.4, 4.1, 11.8, java.util.Set.of(), 150, 17);
            step++;
            return;
        }
        var grid = storage.getGrid();
        if (!storage.isOperational() || grid == null) return;
        var service = grid.getCraftingService();
        var capacity = storage.getCapacityCpu();
        var source = IActionSource.ofPlayer(player);
        if (step == 1) {
            if (!service.getCpus().contains(capacity) || service.getCraftingFor(output).isEmpty()) {
                if (checkTicks == 160) {
                    var provider = (PatternProviderBlockEntity) level.getBlockEntity(PROVIDER);
                    var providerNode = provider.getMainNode();
                    throw new IllegalStateException("Crafting fixture: capacity=" + service.getCpus().contains(capacity)
                            + ", crafts=" + service.getCraftingFor(output).size()
                            + ", hosts=" + grid.getMachines(OverlimitCraftingStorageMachine.class).size()
                            + ", provider on grid=" + (providerNode.getGrid() == grid)
                            + ", provider active=" + providerNode.isActive()
                            + ", provider has pattern=" + !provider.getLogic().getPatternInv().getStackInSlot(0).isEmpty());
                }
                return;
            }
            require(capacity.getCoProcessors() == 64, "Expected 64 parallel");
            grid.getStorageService().addGlobalStorageProvider(mounts -> mounts.mount(new MEStorage() {
                private long remaining = Long.MAX_VALUE;
                @Override public void getAvailableStacks(KeyCounter counter) { counter.add(input, remaining); }
                @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource actor) {
                    if (!input.equals(key)) return 0;
                    long taken = Math.min(remaining, amount);
                    if (mode == Actionable.MODULATE) remaining -= taken;
                    return taken;
                }
                @Override public Component getDescription() { return Component.literal("Crafting fixture"); }
            }));
            step++;
            return;
        }
        if (step == 2) {
            large = service.beginCraftingCalculation(level, () -> source, output, HUGE, CalculationStrategy.REPORT_MISSING_ITEMS);
            small = service.beginCraftingCalculation(level, () -> source, output, 2, CalculationStrategy.REPORT_MISSING_ITEMS);
            step++;
            return;
        }
        if (step == 3 && large.isDone() && small.isDone()) {
            var plan = large.get();
            require(plan instanceof AeGraphPlan graph && plan.finalOutput().amount() == HUGE
                    && !plan.simulation() && !graph.fitsStorage(Long.MAX_VALUE, false), "Expected a real oversized graph plan");
            var result = service.submitJob(plan, null, capacity, true, source);
            require(result.successful(), "Large order: " + result.errorCode());
            var additional = service.submitJob(small.get(), null, null, true, source);
            require(additional.successful(), "Automatic selection for second order: " + additional.errorCode());
            require(storage.getActiveJobCount() == 2, "Expected two separate processes");
            require(service.getCpus().stream().filter(cpu -> cpu != capacity && cpu.isBusy()
                    && cpu.getCoProcessors() == 64).count() == 2, "Expected two 64-parallel CPUs");
            ready = true;
        }
    }

    private void clientTick(TickEvent.ClientTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (root == null) {
                if (mc.getOverlay() != null) return;
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                root = mc.gameDirectory.toPath();
                require(Files.isRegularFile(root.resolve("overlimit.marker")), "Isolated fixture");
                mc.createWorldOpenFlows().createFreshLevel("overlimit", new LevelSettings("Overlimit", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (failure != null) {
                throw new IllegalStateException("Crafting check failed", failure);
            } else if (ready && mc.level != null && MetaMachine.getMachine(mc.level, STORAGE)
                    instanceof OverlimitCraftingStorageMachine machine && machine.isCrafting() && ++frames == 18) {
                done = true;
                Screenshot.grab(root.toFile(), "overlimit-active.png", mc.getMainRenderTarget(), message -> {
                    try {
                        Files.writeString(root.resolve("overlimit.json"), "{\"status\":\"PASS\",\"craftingAmount\":\"" + HUGE + "\"}");
                        mc.execute(mc::stop);
                    } catch (Exception ex) { throw new IllegalStateException(ex); }
                });
            }
        } catch (Exception ex) {
            done = true;
            ex.printStackTrace();
            mc.stop();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
