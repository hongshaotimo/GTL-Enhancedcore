package com.gtl.enhancedcore.client.preview;

import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtladd.gtladditions.client.gui.StructureTierPreview;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import org.gtlcore.gtlcore.client.preview.PreviewBlockPosHash;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.gtlcore.gtlcore.api.gui.PatternPreviewWidget;
import org.gtlcore.gtlcore.api.machine.multiblock.IModularMachineHost;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;

/** Render-thread preparation. No real-world machine or game callback moves to a worker thread. */
public final class PreviewPreparation {
    public static final long FRAME_BUDGET_NANOS = 3_000_000L;
    private static final int CHECK_INTERVAL = 256;
    private static final Map<LazyMultiblockPreviewWidget, Pages> PAGES = new IdentityHashMap<>();
    private static final Map<Object, Pages> OWNERS = new IdentityHashMap<>();
    private static Pages attachingPage;
    private static PatternPreviewWidget matchingShell;
    private static int layoutRevision;
    private static boolean layoutRefresh;

    private PreviewPreparation() {}

    /** Only the staged widget being attached may publish the prepared array. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Object patterns(Map cache, Object definition, Function nativeFactory, Object widget) {
        if (attachingPage == null || attachingPage.definition != definition)
            return cache.computeIfAbsent(definition, nativeFactory);
        Object[] patterns = attachingPage.patterns;
        // A virtual list is owned by a single JEI wrapper; native tools must keep their normal one-page cache.
        if (attachingPage.y1 == null) cache.put(definition, patterns);
        return patterns;
    }

    /** Native pages may be intentionally pending. Never construct another page just to inspect its modules. */
    public static <T> boolean readyPagesMatch(java.util.stream.Stream<T> pages, java.util.function.Predicate<? super T> predicate) {
        return pages.filter(java.util.Objects::nonNull).anyMatch(predicate);
    }

    public static void begin(LazyMultiblockPreviewWidget wrapper, MultiblockMachineDefinition definition) {
        if (PAGES.containsKey(wrapper)) return;
        Pages pages = new Pages(wrapper, definition);
        PAGES.put(wrapper, pages);
    }

    /** Native fullscreen draws the *delegate*, not its JEI wrapper. Only the currently shown owner may advance. */
    public static void advanceFullscreen(PatternPreviewWidget widget) {
        Pages p = OWNERS.get(widget);
        if (p == null || p.requested < 0 || !ownsFullscreen(p)) return;
        advance(p.wrapper, FRAME_BUDGET_NANOS);
    }

    public static void advanceCompact(LazyMultiblockPreviewWidget wrapper, long budgetNanos) {
        Pages p = PAGES.get(wrapper);
        if (p != null && !ownsFullscreen(p)) advance(wrapper, budgetNanos);
    }

    private static boolean ownsFullscreen(Pages p) {
        return p.widget != null && net.minecraft.client.Minecraft.getInstance().screen instanceof
                org.gtlcore.gtlcore.client.preview.FullscreenPreviewScreen screen && screen.controls().widget() == p.widget;
    }

    /** Called by a visible wrapper, so invisible recipes never consume preparation time. */
    public static void advance(LazyMultiblockPreviewWidget wrapper, long budgetNanos) {
        Pages pages = PAGES.get(wrapper);
        if (pages == null || pages.failed || pages.requested < 0) return;
        long deadline = System.nanoTime() + Math.max(1, budgetNanos);
        try {
            boolean canForm = FormedMachinePreview.prepare(pages.definition.getId());
            if (pages.build == null) {
                long started = System.nanoTime();
                pages.build = new Build(pages, shell(pages));
                pages.phaseNanos.merge("SHELL_AND_SHAPES", System.nanoTime() - started, Long::sum);
                // Shell creation and matching-shape retrieval have their own frame boundary.
                return;
            }
            Build build = pages.build;
            if (build.phase == Phase.MATCH && !canForm) {
                // Native formation installs the mask once. Yield, never sleep or join a decode.
                // Failed assets return true immediately. A stalled provider must not block JEI forever.
                long now = System.nanoTime();
                if (build.maskWait == 0) build.maskWait = now;
                if (now - build.maskWait < 15_000_000_000L) return;
            }
            do {
                Phase phase = build.phase;
                long started = System.nanoTime();
                boolean finished = build.step(deadline);
                long end = System.nanoTime();
                pages.phaseNanos.merge(phase.name(), end - started, Long::sum);
                pages.maxStepNanos.merge(phase.name(), end - started, Math::max);
                if (finished) break;
                // Keep native matches and callbacks on a separate frame, including the retry path.
                if (end >= deadline || build.phase == Phase.MATCH || phase == Phase.MATCH || build.phase == Phase.ATTACH) return;
            } while (true);
            pages.build = null;
            int selected = pages.requested;
            if (build.result == null) {
                if (pages.y1 != null) throw new IllegalStateException("Y1 preview missing controller at page " + selected);
                // Native initializePattern filters controller-less shapes. Discover them only when visited.
                Object[] smaller = pages.patterns;
                if (!pages.shapes.isEmpty()) {
                    pages.shapes.remove(selected);
                    smaller = build.access.enhanced$newPatterns(pages.patterns.length - 1);
                    System.arraycopy(pages.patterns, 0, smaller, 0, selected);
                    System.arraycopy(pages.patterns, selected + 1, smaller, selected, smaller.length - selected);
                }
                pages.patterns = smaller;
                if (pages.widget != null) ((PreviewPageAccess) pages.widget).enhanced$replacePatterns(smaller);
                pages.requested = smaller.length == 0 ? -1 : Math.min(selected, smaller.length - 1);
                if (smaller.length != 0) return;
            } else {
                pages.patterns[selected] = build.result;
                pages.built++;
                pages.requested = -1;
            }
            if (pages.widget == null) {
                long attaching = System.nanoTime();
                // Keep the normal constructor: addon controls are installed at its return after setupScene.
                Pages previous = attachingPage;
                attachingPage = pages;
                try { pages.widget = PatternPreviewWidget.getPatternWidget(pages.definition); }
                finally { attachingPage = previous; }
                OWNERS.put(pages.widget, pages);
                wrapper.installReady(pages.widget);
                pages.phaseNanos.merge("ATTACH_AND_NATIVE_SLOTS", System.nanoTime() - attaching, Long::sum);
            } else if (pages.patterns.length > 0) {
                int pageIndex = Math.min(selected, pages.patterns.length - 1);
                // If a later page was the first module-bearing one, install the identical native button before
                // sceneChanged lays out the currently visible compact/fullscreen widget.
                ((PreviewPageAccess) pages.widget).enhanced$discoverPageModules(pages.patterns[pageIndex]);
                pages.widget.setPage(pageIndex, null);
            }
            if (pages.y1 != null && build.result != null)
                pages.y1.completed(selected, build.world, build.blockMap, pages.patterns);
            markLayoutChanged();
        } catch (RuntimeException failure) {
            pages.failed = true;
            if (pages.build != null) { pages.build.cancel(); pages.build = null; }
            com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.error("Cannot prepare multiblock preview {}",
                    pages.definition.getId(), failure);
        }
    }

    /** True means this page is pending and the native array must not be dereferenced yet. */
    public static boolean requestPage(Object widget, int requested, ClickData click) {
        Pages pages = OWNERS.get(widget);
        if (pages == null) return false;
        if (click != null && click.isShiftClick) requested = 0;
        else if (click != null && click.isCtrlClick) requested = pages.patterns.length - 1;
        if (requested < 0 || requested >= pages.patterns.length) return false;
        if (pages.build != null && requested != pages.requested) {
            pages.build.cancel();
            pages.build = null;
        }
        if (pages.patterns[requested] != null) {
            pages.requested = -1;
            markLayoutChanged();
            return false;
        }
        pages.requested = requested;
        return true;
    }

    public static void cancel(LazyMultiblockPreviewWidget wrapper) {
        Pages pages = PAGES.remove(wrapper);
        if (pages == null) return;
        if (pages.build != null) { pages.build.cancel(); pages.build = null; }
        if (pages.widget != null) OWNERS.remove(pages.widget);
        if (pages.y1 != null) pages.y1.release();
        else pages.shapes.clear();
        // Completed MBPatterns remain in native CACHE until its existing lifecycle cleanup releases them.
    }

    public static int layoutRevision() { return layoutRevision; }

    public static boolean consumeLayoutRefresh() {
        boolean refresh = layoutRefresh;
        layoutRefresh = false;
        return refresh;
    }

    public static Map<String, Object> snapshot(LazyMultiblockPreviewWidget wrapper) {
        Pages pages = PAGES.get(wrapper);
        if (pages == null) return Map.of("active", false);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("active", true);
        result.put("pages", pages.patterns == null ? 0 : pages.patterns.length);
        result.put("built", pages.built);
        result.put("requested", pages.requested);
        result.put("phase", pages.build == null ? "IDLE" : pages.build.phase.name());
        result.put("failed", pages.failed);
        // Subset of SHELL_AND_SHAPES, not an additional phase.
        result.put("shapeLookupNanos", pages.shapeLookupNanos);
        result.put("indexedGeometry", pages.indexed);
        result.put("indexBytes", PreviewGeometry.weight());
        result.put("slicedMatches", pages.slicedMatches);
        result.put("phaseNanos", Map.copyOf(pages.phaseNanos));
        result.put("maxStepNanos", Map.copyOf(pages.maxStepNanos));
        return result;
    }

    public static boolean failed(LazyMultiblockPreviewWidget wrapper) {
        Pages pages = PAGES.get(wrapper);
        return pages != null && pages.failed;
    }

    private static void markLayoutChanged() { layoutRevision++; layoutRefresh = true; }

    private static PatternPreviewWidget shell(Pages pages) {
        // Core's JEI factory defers SceneWidget, controls and native slots until ensurePreview().
        // Matching only needs a scratch helper; leave it without a renderer on every variant.
        PatternPreviewWidget shell = PatternPreviewWidget.forJei(pages.definition);
        if (pages.patterns == null) {
            long started = System.nanoTime();
            pages.y1 = NeutronHeightPages.create(pages.definition);
            if (pages.y1 != null) {
                pages.shapes = pages.y1;
                pages.shapeLookupNanos = System.nanoTime() - started;
                pages.patterns = ((PreviewPageAccess) shell).enhanced$newPatterns(pages.shapes.size());
                return shell;
            }
            var indexed = PreviewGeometry.lookup(pages.definition);
            // A deferred tier selection is a single-use view. Never replace or cache it as the full machine.
            boolean tierArt = com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine.ID.equals(pages.definition.getId())
                    || com.gtl.enhancedcore.common.machine.ore.OreWorks.ID.equals(pages.definition.getId());
            var cut = indexed == null && !tierArt ? null : StructureTierPreview.INSTANCE.takeCut(pages.definition);
            pages.deferredCut = cut != null;
            if (indexed != null && cut == null) {
                pages.shapes.addAll(indexed);
                pages.indexed = true;
            } else {
                var shapes = cut != null ? cut : pages.definition.getMatchingShapes();
                for (var shape : shapes) if (shape != null) pages.shapes.add(PreviewGeometry.Page.nativePage(shape));
            }
            pages.shapeLookupNanos = System.nanoTime() - started;
            pages.patterns = ((PreviewPageAccess) shell).enhanced$newPatterns(pages.shapes.size());
        }
        return shell;
    }

    public static boolean preparingWithoutScene(Object widget) {
        return matchingShell == widget;
    }

    public static boolean isDeferredCut(Object widget) {
        var pages=OWNERS.get(widget);
        return pages!=null ? pages.deferredCut : attachingPage!=null && attachingPage.deferredCut;
    }

    private static final class Pages {
        final LazyMultiblockPreviewWidget wrapper;
        final MultiblockMachineDefinition definition;
        List<PreviewGeometry.Page> shapes = new ArrayList<>();
        NeutronHeightPages y1;
        final Map<String, Long> phaseNanos = new LinkedHashMap<>();
        final Map<String, Long> maxStepNanos = new LinkedHashMap<>();
        Object[] patterns;
        PatternPreviewWidget widget;
        Build build;
        int requested = 0;
        int built;
        int slicedMatches;
        long shapeLookupNanos;
        boolean indexed, deferredCut;
        boolean failed;
        Pages(LazyMultiblockPreviewWidget wrapper, MultiblockMachineDefinition definition) {
            this.wrapper = wrapper;
            this.definition = definition;
        }
    }

    // Carry the staged host's exact native material counts and bounds through the one fix1 constructor.
    // Module selections compose a separate MBPattern outside this scope and use the unmodified native path.
    public record PreparedRows(Map<BlockPos, BlockInfo> blocks, Map<?, ?> parts,
            Map<BlockPos, AEItemKey> materials, org.gtlcore.gtlcore.client.preview.PreviewHeight bounds) {}
    private static final ThreadLocal<PreparedRows> PREPARED_ROWS = new ThreadLocal<>();
    public static PreparedRows preparedRows(Map<?, ?> blocks) {
        var rows = PREPARED_ROWS.get();
        return rows != null && rows.blocks == blocks ? rows : null;
    }

    private enum Phase { SCAN, POPULATE, MATCH, PREDICATES, MATERIALS, MODULES, MERGE_MODULES,
        RESTORE_HOST, FINISH, ATTACH }

    private static final class Build {
        final Pages pages;
        final PatternPreviewWidget shell;
        final PreviewPageAccess access;
        final TrackedDummyWorld world;
        final BlockPos region;
        final PreviewGeometry.Page geometry;
        int runIndex, positionIndex;
        PreviewSliceMatcher matcher;
        // Vec3i's polynomial hash has long collision chains on structures wider than 31 blocks.
        // Use the same packed-coordinate strategy as the upstream preview world.
        final Map<BlockPos, BlockInfo> blockMap;
        // Native module initialization only asks whether the current point belongs to the host.
        // Index just the overlap, not a second copy of every block in the preview.
        final Map<BlockPos, BlockInfo> hostOverlaps = new Object2ObjectOpenCustomHashMap<>(PreviewBlockPosHash.INSTANCE);
        final java.util.IdentityHashMap<Object, Object> lastPart = new java.util.IdentityHashMap<>();
        final org.gtlcore.gtlcore.client.preview.PreviewHeight bounds = new org.gtlcore.gtlcore.client.preview.PreviewHeight();
        Map<BlockPos, TraceabilityPredicate> predicates = new Object2ObjectOpenCustomHashMap<>(PreviewBlockPosHash.INSTANCE);
        final Map<Object, Object> parts = new Object2ObjectOpenHashMap<>();
        final Set<BlockPos> modulePositions = new ObjectOpenCustomHashSet<>(PreviewBlockPosHash.INSTANCE);
        Map<BlockPos, AEItemKey> materialKeys;
        final List<Object> modules = new ArrayList<>();
        Iterator<ModuleRenderInfo> moduleLayouts;
        BlockPos hostPosition;
        Direction hostFront = Direction.NORTH;
        Direction hostUp = Direction.UP;
        IMultiController controller;
        BlockPos controllerInShape;
        Iterator<Map.Entry<BlockPos, BlockInfo>> entries;
        Iterator<Map.Entry<BlockPos, TraceabilityPredicate>> predicateEntries;
        int x, y, z, moduleIndex;
        long maskWait;
        Phase phase = Phase.SCAN;
        Object result;

        Build(Pages pages, PatternPreviewWidget shell) {
            this.pages = pages;
            this.shell = shell;
            access = (PreviewPageAccess) shell;
            world = access.enhanced$previewWorld();
            region = access.enhanced$nextRegion();
            geometry = pages.shapes.isEmpty() ? null : pages.shapes.get(pages.requested);
            blockMap = new Object2ObjectOpenCustomHashMap<>(geometry == null ? 0 : geometry.visible(), PreviewBlockPosHash.INSTANCE);
        }

        private void addCell(BlockInfo info, int x, int y, int z) {
            BlockPos position = region.offset(x, y, z);
            var entity = access.enhanced$previewController(info, position);
            if (entity instanceof IMachineBlockEntity holder
                    && holder.getMetaMachine() instanceof IMultiController multi
                    && multi.self().getDefinition() == pages.definition) {
                holder.getSelf().setLevel(world);
                controller = multi;
                controllerInShape = new BlockPos(x, y, z);
            }
            blockMap.put(position, access.enhanced$plainBlock(info.getBlockState()));
            if (!info.getBlockState().isAir()) bounds.include(position.getX(), position.getY(), position.getZ());
        }

        @SuppressWarnings("unchecked")
        boolean step(long deadline) {
            int work = 0;
            switch (phase) {
                case SCAN -> {
                    if (geometry == null) return true;
                    var blocks = geometry.source();
                    if (blocks == null) {
                        while (runIndex < geometry.runs().size()) {
                            long run = geometry.runs().get(runIndex);
                            var info = geometry.palette()[(int) run];
                            int end = (int) (run >>> 32);
                            if (info != null && !EmptyPreviewCells.empty(info)) {
                                while (positionIndex < end) {
                                    int xy = positionIndex / geometry.depth();
                                    addCell(info, xy / geometry.height(), xy % geometry.height(), positionIndex % geometry.depth());
                                    positionIndex++;
                                    if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                                }
                            }
                            positionIndex = end;
                            runIndex++;
                            if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                        }
                    } else while (x < blocks.length) {
                        if (blocks[x] == null || y == blocks[x].length) { x++; y = 0; z = 0; continue; }
                        if (blocks[x][y] == null || z == blocks[x][y].length) { y++; z = 0; continue; }
                        BlockInfo info = blocks[x][y][z];
                        if (info != null && !EmptyPreviewCells.empty(info)) {
                            addCell(info, x, y, z);
                        }
                        z++;
                        if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                    }
                    if (controller == null) return true;
                    entries = blockMap.entrySet().iterator();
                    phase = Phase.POPULATE;
                }
                case POPULATE -> {
                    while (entries.hasNext()) {
                        var entry = entries.next();
                        world.addBlock(entry.getKey(), entry.getValue());
                        if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                    }
                    phase = Phase.MATCH;
                }
                case MATCH -> {
                    if (matcher == null) {
                        world.setInnerBlockEntity(controller.self().holder.getSelf());
                        matcher = PreviewSliceMatcher.begin(controller, blockMap.size());
                    }
                    if (matcher != null && !matcher.advance(deadline)) return false;
                    boolean sliced = matcher != null && matcher.matched();
                    if (sliced) {
                        pages.slicedMatches++;
                        org.gtlcore.gtlcore.api.gui.preview.PreviewBuildTiming.formController(controller);
                    } else {
                        PatternPreviewWidget previous = matchingShell;
                        matchingShell = shell;
                        try { access.enhanced$formPreview(blockMap.keySet(), controller); }
                        finally { matchingShell = previous; }
                    }
                    matcher = null;
                    Map<BlockPos, TraceabilityPredicate> matched = controller.getMultiblockState().getMatchContext().get("predicates");
                    // The staged match owns its map. Only module merging requires a writable copy.
                    if (sliced && matched != null && !(controller instanceof IModularMachineHost<?>)) {
                        predicates = matched;
                        predicateEntries = java.util.Collections.emptyIterator();
                    } else {
                        if (matched != null) predicates = new Object2ObjectOpenCustomHashMap<>(matched.size(), PreviewBlockPosHash.INSTANCE);
                        predicateEntries = matched == null ? java.util.Collections.emptyIterator() : matched.entrySet().iterator();
                    }
                    phase = Phase.PREDICATES;
                }
                case PREDICATES -> {
                    while (predicateEntries.hasNext()) {
                        var entry = predicateEntries.next();
                        predicates.put(entry.getKey(), entry.getValue());
                        if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                    }
                    entries = blockMap.entrySet().iterator();
                    materialKeys = new Object2ObjectOpenCustomHashMap<>(blockMap.size(), PreviewBlockPosHash.INSTANCE);
                    phase = Phase.MATERIALS;
                }
                case MATERIALS -> {
                    while (entries.hasNext()) {
                        access.enhanced$gatherDrop(parts, materialKeys, lastPart, entries.next());
                        if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                    }
                    phase = Phase.MODULES;
                }
                case MODULES -> {
                    if (controller instanceof IModularMachineHost<?> host && !stepModules(host, deadline)) return false;
                    phase = Phase.MERGE_MODULES;
                }
                case MERGE_MODULES -> {
                    if (moduleIndex < modules.size()) {
                        // Selections now own individual module predicate/block maps. Do not merge into the host.
                        modulePositions.add(access.enhanced$moduleController(modules.get(moduleIndex++)).self().getPos());
                        return false;
                    }
                    entries = hostOverlaps.entrySet().iterator();
                    phase = Phase.RESTORE_HOST;
                }
                case RESTORE_HOST -> {
                    // The upstream restoration loop exists only for modular hosts.
                    if (controller instanceof IModularMachineHost<?>) {
                        while (entries.hasNext()) {
                            var entry = entries.next();
                            if (!modulePositions.contains(entry.getKey())) {
                                // fix1 keeps module-only cells at former host-air coordinates.
                                if (!EmptyPreviewCells.empty(entry.getValue()) && world.renderedBlocks.get(entry.getKey()) != entry.getValue())
                                    world.addBlock(entry.getKey(), entry.getValue());
                            }
                            if (++work % CHECK_INTERVAL == 0 && System.nanoTime() >= deadline) return false;
                        }
                    }
                    phase = Phase.FINISH;
                }
                case FINISH -> {
                    PREPARED_ROWS.set(new PreparedRows(blockMap, parts, materialKeys, bounds));
                    try { result = access.enhanced$finishPattern(blockMap, controller, predicates, modules); }
                    finally { PREPARED_ROWS.remove(); }
                    // Sorting and preparing native slots are separate, non-interruptible pieces.
                    phase = Phase.ATTACH;
                }
                case ATTACH -> { return true; }
            }
            return false;
        }

        private boolean stepModules(IModularMachineHost<?> host, long deadline) {
            if (moduleLayouts == null) {
                // One immutable snapshot per preparation, including across frame boundaries.
                // Dynamic hosts are queried again on the next preview, never cached by controller class.
                var layouts = List.copyOf(host.getModulesForRendering());
                if (layouts.isEmpty()) return true;
                hostPosition = region.offset(controllerInShape);
                if (world.getBlockEntity(hostPosition) instanceof IMachineBlockEntity holder
                        && holder.getMetaMachine() instanceof MultiblockControllerMachine machine) {
                    hostFront = machine.getFrontFacing();
                    hostUp = machine.getUpwardsFacing();
                }
                moduleLayouts = layouts.iterator();
            }
            // Each native module still builds and forms atomically; yield only between modules.
            while (moduleLayouts.hasNext()) {
                if (System.nanoTime() >= deadline) return false;
                ModuleRenderInfo layout = moduleLayouts.next();
                try {
                    var definition = layout.moduleDefinition();
                    var shapes = definition.getMatchingShapes();
                    if (shapes.isEmpty()) continue;
                    var origin = hostPosition.offset(layout.calculateModuleOffset(hostFront, hostUp));
                    var front = layout.calculateModuleFront(hostFront, hostUp);
                    var up = layout.calculateModuleUp(hostFront, hostUp);
                    var shape = EmptyPreviewCells.module(definition, shapes.get(0), origin, front, up,
                            layout.flipped(), world, geometry, region, blockMap, hostOverlaps);
                    var module = access.enhanced$initializeModule(definition, shape, origin, front, up, layout.flipped());
                    if (module != null) modules.add(module);
                } catch (Exception failure) {
                    com.gregtechceu.gtceu.GTCEu.LOGGER.warn("Failed to render module in pattern preview", failure);
                }
            }
            moduleLayouts = null;
            return true;
        }

        void cancel() {
            // Every position belongs to this newly allocated preview region; completed pages keep their own regions.
            for (BlockPos position : blockMap.keySet()) world.removeBlock(position);
            for (BlockPos position : hostOverlaps.keySet()) world.removeBlock(position);
            for (Object module : modules) {
                for (BlockPos position : access.enhanced$moduleBlocks(module)) world.removeBlock(position);
                PreviewPatternMemory.releaseState(access.enhanced$moduleController(module).getMultiblockState());
            }
            if (controller != null) PreviewPatternMemory.releaseState(controller.getMultiblockState());
            blockMap.clear(); hostOverlaps.clear(); predicates.clear(); parts.clear(); lastPart.clear(); modules.clear();
            if (materialKeys != null) materialKeys.clear();
        }
    }
}
