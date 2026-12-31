package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.Branch;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.performance.RecipeTreeSearch;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.processreview.BufferSortAccess;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.nbt.CompoundTag;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import com.gtl.enhancedcore.integration.ae2.WidePendingOutputs;
import com.gtl.enhancedcore.mixin.gtlcore.StorageManagerDiskAccessor;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.gtladd.gtladditions.utils.wideBuffer.WideBufferTools;
import com.mojang.datafixers.util.Either;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.math.BigInteger;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.GTLCore;
import org.gtlcore.gtlcore.api.recipe.IRecipeIterator;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.*;
import org.gtlcore.gtlcore.integration.ae2.storage.*;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** Isolated Forge integration check only. Requires the audit flag, marker and a fresh flat world. */
@Mod("enhancedcore_audit")
public final class DualCoreChecks {
    private static final BlockPos POS = new BlockPos(20, 40, 20);
    private static final String[] BLOCKS = {"gtladditions:me_super_extended_export_buffer",
            "gtceu:me_extended_export_buffer", "gtceu:me_final_pattern_buffer", "gtladditions:me_super_pattern_buffer"};
    private static final Map<String, Object> report = new LinkedHashMap<>();
    private static final List<String> errors = new ArrayList<>();
    private static final IActionSource SOURCE = IActionSource.empty();
    private static final BigInteger HUGE = BigInteger.ONE.shiftLeft(80).add(BigInteger.valueOf(17));
    private static Path dir;
    private static volatile boolean start, opened, captured, done, stopped;
    private static volatile boolean tapeReady, tapeCaptured;
    private static final int[][] SIZES = {{960, 600, 2}, {1280, 720, 3}, {960, 720, 3}};
    private static int phase, ticks, frames, sizeIndex, tapeFrames;
    private DualCoreGridChecks normalGrid, superGrid;

    public DualCoreChecks() {
        if (!Boolean.getBoolean("gtl.dualchecks")) return;
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(this::server);
        MinecraftForge.EVENT_BUS.addListener(this::stop);
    }

    private void stop(ServerStoppedEvent event) { stopped = true; }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void save() {
        try {
            var results = Map.of("passed", stopped && captured && errors.isEmpty(), "results", report, "errors", errors);
            Files.writeString(dir.resolve("dualchecks.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results));
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    private static void record(String key, Object result) {
        System.out.println("[DualCheck] " + key + " " + result);
        report.put(key, result);
        save();
    }

    private static void failure(Throwable ex) {
        StringWriter out = new StringWriter();
        ex.printStackTrace(new PrintWriter(out));
        errors.add(out.toString());
        ex.printStackTrace();
        save();
    }

    private void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (phase == 0) {
                dir = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                check(dir.getParent().getParent().endsWith("_work") && Files.isRegularFile(dir.resolve("dualchecks.marker")), "isolation");
                if (mc.screen instanceof com.gtl.enhancedcore.client.gui.ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                var world = "dual-" + System.currentTimeMillis();
                check(mc.getConnection() == null && !Files.exists(dir.resolve("saves/" + world)), "fresh world");
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                phase = 1;
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings("Dual check", GameType.CREATIVE,
                        false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261231L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            } else if (phase == 1 && mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                mc.setScreen(null);
                phase = 2;
                start = true;
            } else if (phase == 2 && done) {
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
                phase = 3;
            } else if (phase == 2 && tapeReady && !tapeCaptured && mc.screen == null && ++tapeFrames == 10) {
                Screenshot.grab(mc.gameDirectory, "iv-tape.png", mc.getMainRenderTarget(), text -> {});
                tapeCaptured = true;
            } else if (phase == 2 && opened && !captured && mc.screen != null && ++frames >= 22) {
                check(mc.screen.getClass().getName().contains("ModularUI"), "wrong menu " + mc.screen.getClass());
                var window = mc.getWindow();
                int[] size = SIZES[sizeIndex];
                check(window.getWidth() == size[0] && window.getHeight() == size[1]
                        && window.getGuiScale() == size[2], "output grid viewport");
                String shot = "super-output-" + size[0] + "x" + size[1] + "-gui" + size[2] + ".png";
                Screenshot.grab(mc.gameDirectory, shot, mc.getMainRenderTarget(), text -> {});
                if (++sizeIndex == SIZES.length) captured = true;
                else {
                    int[] next = SIZES[sizeIndex];
                    mc.options.guiScale().set(next[2]);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(window.getWindow(), next[0], next[1]);
                    org.lwjgl.glfw.GLFW.glfwPollEvents();
                    mc.resizeDisplay();
                    frames = 0;
                }
            } else if (phase == 3 && stopped) {
                save();
                phase = 4;
                mc.stop();
            }
        } catch (Throwable t) {
            failure(t);
            phase = 4;
            mc.stop();
        }
    }

    private void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !start || done || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        var player = event.getServer().getPlayerList().getPlayers().getFirst();
        var level = player.serverLevel();
        try {
            if (++ticks == 10) {
                player.teleportTo(20.5, 40, 22.5);
                for (int dx = -1; dx < 6; dx++) for (int dz = -1; dz < 5; dz++)
                    level.setBlockAndUpdate(POS.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                for (int i = 0; i < BLOCKS.length; i++) {
                    var def = GTRegistries.MACHINES.get(new ResourceLocation(BLOCKS[i]));
                    check(def != null, BLOCKS[i]);
                    level.setBlockAndUpdate(POS.east(i), def.defaultBlockState());
                }
                normalGrid = new DualCoreGridChecks(player, POS.south(6), BLOCKS[2]);
                superGrid = new DualCoreGridChecks(player, POS.south(6).east(5), BLOCKS[3]);
            } else if (ticks == 42) {
                var output = (MESuperExtendedOutputPartMachine) MetaMachine.getMachine(level, POS);
                var ordinary = (MEExtendedOutputPartMachine) MetaMachine.getMachine(level, POS.east());
                var normal = (MEPatternBufferPartMachine) MetaMachine.getMachine(level, POS.east(2));
                var wide = (MESuperPatternBufferPartMachine) MetaMachine.getMachine(level, POS.east(3));
                verify("cells", DualCoreChecks::cells);
                verify("lookup", () -> lookup(level));
                verify("fluids", () -> {
                    DualCoreFluidChecks.check(normal, wide, ordinary, output);
                    record("fluidIdentity", "A/B/plain water, restored cache, simulated vs paid inputs, 4 outputs");
                });
                verify("refunds", () -> {
                    DualCoreRefundChecks.check(normal, wide, player);
                    record("refunds", "offline 23 and 2^80+23, IV cancellation, blocked tape and cut");
                });
                verify("core", () -> patterns(normal, "Core", player));
                verify("add", () -> patterns(wide, "ADD", player));
                verify("pending", () -> pending(output, ordinary, wide));
                tapeReady = true;
            } else if (ticks == 68) {
                verify("normalGrid", normalGrid::begin);
                verify("superGrid", superGrid::begin);
            } else if (ticks == 82) {
                verify("addCell", normalGrid::unblock);
            } else if (tapeCaptured && !opened) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                        new BlockHitResult(POS.getCenter(), Direction.SOUTH, POS, false));
                opened = true;
            } else if (ticks > 142 && captured) {
                verify("refundDelivery", () -> record("gridReceipts", Map.of(
                        "CoreAfterCell", normalGrid.delivered(), "ADDAfterWake", superGrid.delivered())));
                record("menu", player.containerMenu.getClass().getName());
                record("viewports", SIZES);
                player.closeContainer();
                done = true;
            } else if (ticks > 300) throw new AssertionError("menu timeout");
        } catch (Throwable t) { failure(t); done = true; }
    }

    private interface Attempt { void run() throws Throwable; }
    private static void verify(String key, Attempt action) {
        try { action.run(); } catch (Throwable t) { failure(new AssertionError(key, t)); }
    }

    private static void cells() {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var disks = ((StorageManagerDiskAccessor) GTLCore.STORAGE_INSTANCE).enhancedcore$getDisks();
        for (boolean fast : new boolean[]{false, true}) {
            var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(
                    "gtlcore", fast ? "fast_infinity_cell" : "item_infinity_cell")));
            check(!stack.isEmpty(), "cell item");
            Function<ItemStack, MEStorage> factory = item -> fast ? new FastInfinityCellInventory(item, null)
                    : new InfinityCellInventory(AEKeyType.items(), item, null);
            var cell = factory.apply(stack);
            var before = stack.copy();
            int count = disks.size();
            check(cell.insert(iron, 33, Actionable.SIMULATE, SOURCE) == 33 && ItemStack.matches(before, stack), "SIMULATE");
            var unbound = stack.copy();
            unbound.getOrCreateTag().putUUID("diskuuid", UUID.randomUUID());
            check(factory.apply(unbound).extract(iron, 1, Actionable.SIMULATE, SOURCE) == 0 && count == disks.size(), "read created disk");
            for (int i = 0; i < 2; i++) check(cell.insert(iron, Long.MAX_VALUE, Actionable.MODULATE, SOURCE) == Long.MAX_VALUE, "deposit");
            cell = factory.apply(stack.copy());
            check(((PreciseStorageAmount) cell).getExactStoredAmount(iron).equals(BigInteger.valueOf(Long.MAX_VALUE).shiftLeft(1)), "wide reload");
            for (int i = 0; i < 2; i++) check(cell.extract(iron, Long.MAX_VALUE, Actionable.MODULATE, SOURCE) == Long.MAX_VALUE, "withdraw");
            check(count == disks.size() && cell.extract(iron, 1, Actionable.SIMULATE, SOURCE) == 0, "empty disk");
        }
        record("infinityCells", "standard + fast, no simulation writes, 2 * Long.MAX_VALUE reload and drain");
    }

    private static final class Key extends AbstractMapIngredient {
        final int code;
        final boolean special;
        Key(int code, boolean special) { this.code = code; this.special = special; }
        @Override public boolean isSpecialIngredient() { return special; }
        @Override protected int hash() { return code; }
        @Override public boolean equals(Object other) { return this == other; }
    }

    private static void lookup(ServerLevel level) throws Exception {
        var recipes = level.getRecipeManager().getRecipes().stream().filter(GTRecipe.class::isInstance)
                .map(GTRecipe.class::cast).limit(4).toList();
        check(recipes.size() == 4, "GT recipes");
        var tree = new Branch();
        var keys = new ArrayList<AbstractMapIngredient>();
        for (int i = 0; i < 12; i++) keys.add(new Key(i, i % 3 == 0));
        for (int i = 0; i < recipes.size(); i++) {
            var child = new Branch();
            IRecipeIterator.determineRootNodes(keys.get(i), tree).put(keys.get(i), Either.right(child));
            IRecipeIterator.determineRootNodes(keys.get(i + 5), child).put(keys.get(i + 5), Either.left(recipes.get(i)));
        }
        for (String owner : List.of("GTRecipeLookup", "RecipeIterator")) {
            var type = Class.forName("com.gregtechceu.gtceu.api.recipe.lookup." + owner);
            String name = owner.equals("RecipeIterator") ? "enhancedcore$collect" : "enhancedcore$first";
            check(Arrays.stream(type.getDeclaredMethods()).anyMatch(m -> m.getName().contains(name)), "missing redirect " + owner);
        }
        var repeated = new ArrayList<>(keys);
        repeated.add(keys.getFirst());
        var collision = new ArrayList<>(keys);
        collision.addFirst(new Key(0, true));
        var larger = new ArrayList<>(keys);
        for (int i = 12; i < 70; i++) larger.add(new Key(i, true));
        check(RecipeTreeSearch.direct(keys) && !RecipeTreeSearch.direct(collision)
                && !RecipeTreeSearch.direct(repeated) && RecipeTreeSearch.direct(larger), "hash guard");
        int comparisons = 0;
        for (var test : List.of(keys, repeated, collision, larger, keys.subList(0, 0), keys.subList(4, 12))) {
            for (var accepted : List.of(recipes, recipes.subList(2, 3), recipes.subList(0, 0))) {
                var visits = new ArrayList<GTRecipe>();
                Predicate<GTRecipe> allow = r -> { visits.add(r); return accepted.contains(r); };
                var expected = new LinkedHashSet<GTRecipe>();
                var actual = new LinkedHashSet<GTRecipe>();
                IRecipeIterator.diveIngredientTreeFindRecipeCollection(test, tree, allow, expected);
                var order = List.copyOf(visits);
                visits.clear();
                check(RecipeTreeSearch.collect(test, tree, allow, actual) == null
                        && List.copyOf(expected).equals(List.copyOf(actual)) && visits.equals(order), "complete traversal");
                visits.clear();
                var original = IRecipeIterator.diveIngredientTreeFindRecipe(test, tree, allow);
                order = List.copyOf(visits);
                visits.clear();
                check(original == RecipeTreeSearch.first(test, tree, allow)
                        && order.equals(visits), "first traversal");
                comparisons += 2;
            }
        }
        record("treeCases", comparisons);
        Predicate<GTRecipe> accept = r -> true;
        var set = new HashSet<GTRecipe>();
        Runnable original = () -> { set.clear(); IRecipeIterator.diveIngredientTreeFindRecipeCollection(keys, tree, accept, set); };
        Runnable enhanced = () -> { set.clear(); RecipeTreeSearch.collect(keys, tree, accept, set); };
        for (int i = 0; i < 12000; i++) { original.run(); enhanced.run(); }
        var oldStats = median(original, enhanced, 10000);
        record("treeOriginal", oldStats.get(0));
        record("treeEnhanced", oldStats.get(1));
        check(oldStats.get(1).get("bytesPerOperation") < oldStats.get(0).get("bytesPerOperation"), "tree allocation");
        check(set.size() == 4, "tree benchmark");
    }

    private static List<Map<String, Long>> median(Runnable original, Runnable enhanced, int repeats) {
        List<Map<String, Long>> old = new ArrayList<>(), updated = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            if ((i & 1) == 0) old.add(measure(original, repeats));
            updated.add(measure(enhanced, repeats));
            if ((i & 1) != 0) old.add(measure(original, repeats));
        }
        var byTime = Comparator.<Map<String, Long>>comparingLong(row -> row.get("nsPerOperation"));
        old.sort(byTime);
        updated.sort(byTime);
        return List.of(old.get(2), updated.get(2));
    }

    private static Map<String, Long> measure(Runnable work, int repeats) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().threadId();
        long bytes = bean.getThreadAllocatedBytes(id);
        long nanos = System.nanoTime();
        for (int i = 0; i < repeats; i++) work.run();
        nanos = System.nanoTime() - nanos;
        bytes = bean.getThreadAllocatedBytes(id) - bytes;
        return Map.of("iterations", (long) repeats, "bytesPerOperation", bytes / repeats, "nsPerOperation", nanos / repeats);
    }

    private static ItemStack pattern(int i) {
        return PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_INGOT), i + 1L)},
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_NUGGET), (i + 1L) * 9)});
    }

    private static void patterns(MEPatternBufferPartMachine provider, String name, ServerPlayer player) throws Exception {
        check(provider instanceof PatternBufferAccess, "route hook");
        var slots = provider.getTerminalPatternInventory();
        int count = Math.min(128, slots.size());
        var patterns = new ItemStack[count];
        for (int i = 0; i < count; i++) patterns[i] = pattern(i);
        Runnable install = () -> { for (int i = 0; i < count; i++) slots.setItemDirect(i, patterns[i].copy()); };
        install.run();
        var expected = List.copyOf(provider.getAvailablePatterns());
        check(expected.size() == count, "publication count " + expected.size());
        Runnable bulk = () -> PatternBufferAccess.run(provider, install);
        bulk.run();
        var stats = median(install, bulk, 3);
        record(name + "Unbatched" + count, stats.get(0));
        record(name + "Batched" + count, stats.get(1));
        check(provider.getAvailablePatterns().equals(expected), "batch order");
        try {
            PatternBufferAccess.run(provider, () -> {
                slots.setItemDirect(0, patterns[1].copy());
                check(provider.getAvailablePatterns().size() == count - 1, "read within batch");
                PatternBufferAccess.run(provider, () -> slots.setItemDirect(0, patterns[0].copy()));
                throw new IllegalArgumentException("audit interruption");
            });
            throw new AssertionError("exception swallowed");
        } catch (IllegalArgumentException expectedFailure) {
            check("audit interruption".equals(expectedFailure.getMessage()), "wrong exception");
        }
        check(provider.getAvailablePatterns().equals(expected), "finally failed");
        // The first slot has already changed when the proxy is notified. Exercise a failure
        // before Core reaches its normal reCalculatePatternSlotMap call, not just after it.
        Field listener = MEPatternBufferPartMachine.class.getDeclaredField("removeSlotFromMap");
        listener.setAccessible(true);
        Object saved = listener.get(provider);
        try {
            for (boolean read : new boolean[]{false, true}) {
                it.unimi.dsi.fastutil.ints.IntConsumer fail = slot -> {
                    if (read) check(provider.getAvailablePatterns().size() == count - 1, "stale route in callback");
                    throw new IllegalStateException("proxy interrupted");
                };
                listener.set(provider, fail);
                try {
                    PatternBufferAccess.run(provider, () -> slots.setItemDirect(0, patterns[1].copy()));
                    throw new AssertionError("missing notification");
                } catch (IllegalStateException e) {
                    if (!"proxy interrupted".equals(e.getMessage())) throw e;
                } finally {
                    listener.set(provider, saved);
                }
                check(provider.getAvailablePatterns().size() == count - 1, "aborted route");
                slots.setItemDirect(0, patterns[0].copy());
                check(provider.getAvailablePatterns().equals(expected), "proxy recovery");
            }
        } finally {
            listener.set(provider, saved);
        }
        record(name + "InterruptedRoutes", 2);
        var edit = MEPatternBufferPartMachine.class.getDeclaredMethod("editPatternCircuits", UnaryOperator.class);
        edit.setAccessible(true);
        edit.invoke(provider, (UnaryOperator<ItemStack>) stack -> patterns[0].copy());
        check(provider.getAvailablePatterns().size() == 1, "duplicate resolution");
        bulk.run();
        check(provider.getAvailablePatterns().equals(expected), "restore order");
        if (provider instanceof MESuperPatternBufferPartMachine) {
            PatternBufferAccess.run(provider, () -> {
                for (int i = count; i < slots.size(); i++) slots.setItemDirect(i, pattern(i));
            });
        } else {
            DualCoreCutChecks.check(provider, player);
            record("cutCapacity", Map.of("visible", slots.size(), "backing", provider.getPatternInventory().getSlots()));
        }
        check(provider.getAvailablePatterns().size() == slots.size(), "all visible slots published");
        record(name + "Routes", slots.size());
        activeSlots(provider, slots.size(), name);
    }

    private static void activeSlots(MEPatternBufferPartMachine provider, int count, String name) throws Exception {
        Object[] slots = provider.getInternalInventory();
        var slotType = slots.getClass().getComponentType();
        var add = slotType.getMethod("add", AEKey.class, long.class);
        var all = MEPatternBufferPartMachineBase.class.getDeclaredMethod("getActiveSlots");
        var missing = MEPatternBufferPartMachineBase.class.getDeclaredMethod("getActiveAndUnCachedSlots");
        all.setAccessible(true);
        missing.setAccessible(true);
        check(((int[]) all.invoke(provider)).length == 0, "pattern without stock");
        int last = count - 1;
        add.invoke(slots[last], AEItemKey.of(Items.IRON_INGOT), 1L);
        check(Arrays.equals((int[]) all.invoke(provider), new int[]{last}), "single active");
        var waterTag = new CompoundTag();
        waterTag.putString("batch", "dualcheck");
        var water = AEFluidKey.of(Fluids.WATER, waterTag);
        add.invoke(slots[2], water, 72000L);
        add.invoke(slots[0], AEItemKey.of(Items.GOLD_INGOT), 4L);
        var cached = ((BufferSortAccess) provider).enhancedcore$recipeCached();
        cached[2] = true;
        check(Arrays.equals((int[]) all.invoke(provider), new int[]{0, 2, last})
                && Arrays.equals((int[]) missing.invoke(provider), new int[]{0, last}), "cache/order");
        cached[2] = false;
        if (slots[2] instanceof IWidePatternSlot wide) {
            wide.wideInputs().put(water, Int128.fromBigInteger(HUGE));
            var gold = AEItemKey.of(Items.GOLD_INGOT);
            wide.wideInputs().put(gold, Int128.fromBigInteger(HUGE));
            var itemMap = (Object2LongMap<?>) slotType.getMethod("getItemInventory").invoke(slots[2]);
            var fluidMap = (Object2LongMap<?>) slotType.getMethod("getFluidInventory").invoke(slots[2]);
            check(itemMap.getLong(gold) == Long.MAX_VALUE && fluidMap.getLong(water) == Long.MAX_VALUE, "bounded views");
            var stacks = (Object2LongMap<?>) slotType.getMethod("getItemStackInputMap").invoke(slots[2]);
            var fluids = (Object2LongMap<?>) slotType.getMethod("getFluidStackInputMap").invoke(slots[2]);
            var sample = (FluidStack) fluids.keySet().iterator().next();
            check(((ItemStack) stacks.keySet().iterator().next()).getCount() == Integer.MAX_VALUE
                    && waterTag.equals(sample.getTag()) && sample.getAmount() == Long.MAX_VALUE, "stack identity");
            var limit = (List<?>) slotType.getMethod("getLimitFluidStackInput").invoke(slots[2]);
            check(waterTag.equals(((FluidStack) limit.getFirst()).getTag()), "lookup dropped fluid NBT");
            itemMap.clear();
            fluidMap.clear();
            check(wide.wideInputs().get(water).toBigInteger().equals(HUGE)
                    && wide.wideInputs().get(gold).toBigInteger().equals(HUGE), "projection mutated inputs");
            var state = IvBuffers.state(provider);
            String owner = state.owner;
            try {
                state.owner = "audit";
                check(((int[]) all.invoke(provider)).length == 0 && ((int[]) missing.invoke(provider)).length == 0,
                        "IV private inputs leaked");
            } finally { state.owner = owner; }
        }
        for (int i = 0; i < count; i++) add.invoke(slots[i], AEItemKey.of(Items.IRON_INGOT), 1L);
        check(Arrays.equals((int[]) missing.invoke(provider), java.util.stream.IntStream.range(0, count).toArray()), "dense slots");
        record(name + "ActiveSlots", count);
    }

    private static <T> T mock(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (self, method, args) -> handler.apply(method.getName(), args)));
    }

    private static void pending(MESuperExtendedOutputPartMachine output, MEExtendedOutputPartMachine ordinary,
                                MESuperPatternBufferPartMachine patterns) {
        check(output.widePending() instanceof WidePendingOutputs && patterns.widePending() instanceof WidePendingOutputs,
                "pending map injection");
        var pending = output.widePending();
        for (var item : List.of(Items.IRON_INGOT, Items.BRICK, Items.GOLD_INGOT, Items.DIAMOND,
                Items.STONE, Items.DIRT, Items.APPLE, Items.EMERALD)) pending.put(AEItemKey.of(item), new Int128(23));
        var order = List.copyOf(pending.keySet());
        var allowed = new HashSet<>(order.subList(5, order.size()));
        Map<AEKey, Long> receipts = new HashMap<>();
        int[] attempts = {0};
        var storage = mock(MEStorage.class, (method, args) -> {
            if (!method.equals("insert")) throw new AssertionError(method);
            AEKey key = (AEKey) args[0];
            if (args[2] == Actionable.SIMULATE) attempts[0]++;
            if (!allowed.contains(key)) return 0L;
            long n = Math.min(7L, (Long) args[1]);
            if (args[2] == Actionable.MODULATE) receipts.merge(key, n, Long::sum);
            return n;
        });
        var service = mock(IStorageService.class, (method, args) -> storage);
        var energy = mock(IEnergyService.class, (method, args) -> args[0]);
        var grid = mock(IGrid.class, (method, args) -> switch (method) {
            case "getStorageService" -> service;
            case "getEnergyService" -> energy;
            default -> throw new AssertionError(method);
        });
        var tool = WideBufferTools.INSTANCE;
        check(!tool.flushToNetwork(pending, grid, SOURCE, 64) && output.isOutputBlocked()
                && attempts[0] == 5 && receipts.isEmpty(), "failure budget " + attempts[0]);
        check(!tool.flushToNetwork(pending, null, SOURCE, 64), "offline");
        attempts[0] = 0;
        check(tool.flushToNetwork(pending, grid, SOURCE, 1) && attempts[0] == 1
                && !output.isOutputBlocked() && receipts.get(order.get(5)) == 7, "resume after five blocked items");
        for (int i = 0; i < 40; i++) tool.flushToNetwork(pending, grid, SOURCE, 2);
        check(receipts.size() == 3 && pending.size() == 5 && receipts.values().stream().allMatch(n -> n == 23), "wrong receipts");
        allowed.addAll(order);
        for (int i = 0; i < 25; i++) tool.flushToNetwork(pending, grid, SOURCE, 1);
        check(receipts.size() == 8 && pending.isEmpty() && receipts.values().stream().allMatch(n -> n == 23), "unblock");
        var iron = AEItemKey.of(Items.IRON_INGOT);
        pending.put(iron, Int128.fromBigInteger(HUGE));
        check(tool.flushToNetwork(pending, grid, SOURCE, 1) && pending.get(iron).toBigInteger().equals(HUGE.subtract(BigInteger.valueOf(7))),
                "128-bit partial transfer");
        pending.put(AEFluidKey.of(Fluids.WATER), new Int128(16000000));
        pending.put(AEItemKey.of(Items.GOLD_INGOT), new Int128(42000));
        ((AeExactOutputBuffer) ordinary.getBuffer()).addAmount(iron, HUGE);
        for (var hatch : List.of(ordinary, output)) {
            Map<AEKey, BigInteger> samples = new HashMap<>();
            hatch.forEachPending((k, v) -> samples.put(k, v.toBigInteger()));
            check(samples.get(iron).equals(hatch == output ? HUGE.subtract(BigInteger.valueOf(7)) : HUGE), "narrowed display");
        }
        record("output", Map.of("firstBlocked", 5, "resumed", 3, "delivered", 184, "remaining", pending.get(iron).toString()));
    }
}
