package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.helpers.patternprovider.PatternContainer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Scans run on demand. Only the saved switch endpoints are monitored, without chunk tickets. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class ReviewScanner {
    private static final Map<UUID, ReviewScanner> ACTIVE = new LinkedHashMap<>();
    private static ReviewIndex recipes;
    static ReviewIndex index(net.minecraft.server.MinecraftServer server) {
        if (recipes==null) recipes=new ReviewIndex(server.getRecipeManager());
        return recipes;
    }
    private static RouteBook routes;
    private static int retryIndex;
    private static long nextSession;
    private static int turn;

    private static final class Group {
        final int id;
        int count;
        Group(int id) { this.id = id; }
    }

    record Entry(ReviewAccess.Source source, int slot, AEItemKey pattern, AEKey primary, IconKey product, long amount,
                         ReviewIndex.Finding finding, Group group) {
        Row row(int index) {
            return new Row(index, product, amount, source.name(), source.level().dimension().location().toString(),
                    source.pos(), source.side(), slot, finding.state(), group.count, group.id, finding.size(),
                    finding.connected(), finding.catalysts());
        }
    }

    final ServerPlayer player;
    final InteractionHand hand;
    private final ItemStack held;
    private final ReviewAccess.Anchor anchor;
    final long id = ++nextSession;
    final List<ReviewAccess.Source> sources = new ArrayList<>();
    final List<Entry> entries = new ArrayList<>();
    private final Map<ResourceLocation, String> machines = new LinkedHashMap<>();
    private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<PatternRead.Signature, Group> groups = new HashMap<>();
    private final Map<AEKey, ReviewIndex.Options> products = new HashMap<>();
    private final int started;
    private int lastSeen, lastReport, lastDetail = -1, sourceIndex, slot, sent, skipped, checked;
    private Phase phase;
    IGrid grid;
    private IGridNode anchorNode;
    private Iterator<IGridNode> nodes;
    private MetaMachine target;
    private FillSession fill;
    private CatalystSession catalyst;
    private RetireSession retiring;
    private int lastFill = -1;
    private Map<ResourceLocation, String> filter = Map.of();

    private ReviewScanner(ServerPlayer player, InteractionHand hand) {
        this.player = player;
        this.hand = hand;
        held = player.getItemInHand(hand);
        anchor = ReviewAccess.anchor(held);
        started = lastSeen = lastReport = player.server.getTickCount();
    }

    static void open(ServerPlayer player, InteractionHand hand, BlockPos clicked) {
        if (!(player.getItemInHand(hand).getItem() instanceof ProcessTerminalItem)) return;
        var prior = ACTIVE.get(player.getUUID());
        if (prior != null && player.server.getTickCount() - prior.started < 4) return;
        var scan = new ReviewScanner(player, hand);
        if (clicked != null && player.distanceToSqr(clicked.getCenter()) <= 64
                && ReviewAccess.mayRead(player, hand, player.serverLevel(), clicked)) {
            var machine = ReviewAccess.machine(player.serverLevel(), clicked);
            if (machine instanceof WorkableMultiblockMachine multi && !multi.isFormed()) {
                player.displayClientMessage(tr("target.unformed"), true);
                return;
            }
            if (machine != null && !ReviewAccess.types(machine).isEmpty()) scan.target = machine;
        }
        scan.start(true);
    }

    private void start(boolean open) {
        ACTIVE.put(player.getUUID(), this);
        if (anchor == null) phase = Phase.UNBOUND;
        else if (!anchor.dimension().equals(player.serverLevel().dimension().location().toString())) phase = Phase.OFFLINE;
        else if (!ReviewAccess.mayRead(player, hand, player.serverLevel(), anchor.pos())) phase = Phase.DENIED;
        else {
            anchorNode = ReviewAccess.node(player.serverLevel(), anchor.pos(), anchor.face());
            if (anchorNode == null || !anchorNode.isActive()) phase = Phase.OFFLINE;
            else {
                if (target != null) filter = ReviewAccess.types(target);
                grid = anchorNode.getGrid();
                if (recipes == null) recipes = new ReviewIndex(player.server.getRecipeManager());
                phase = Phase.INDEX;
            }
        }
        report(open, List.of());
    }

    private boolean held() {
        return player.isAlive() && !player.isRemoved() && player.getItemInHand(hand) == held
                && Objects.equals(ReviewAccess.anchor(held), anchor);
    }

    boolean valid() {
        var level = player.serverLevel();
        return held() && anchor != null && grid != null && anchorNode != null
                && anchor.dimension().equals(level.dimension().location().toString())
                && ReviewAccess.mayRead(player, hand, level, anchor.pos())
                && ReviewAccess.node(level, anchor.pos(), anchor.face()) == anchorNode
                && anchorNode.isActive() && anchorNode.getGrid() == grid
                && (target == null || target.getLevel() == level && ReviewAccess.mayRead(player, hand, level, target.getPos())
                    && ReviewAccess.machine(level, target.getPos()) == target
                    && (!(target instanceof WorkableMultiblockMachine multi) || multi.isFormed()));
    }

    private void report(boolean open, List<Row> rows) {
        int progress = switch (phase) {
            case INDEX -> recipes.visited;
            case PROVIDERS -> seen.size();
            case SCAN -> sourceIndex;
            case SEND, READY -> sent;
            default -> 0;
        };
        ReviewNetwork.send(player, new Report(id, open, phase, target == null ? "" : target.getDefinition().getId().toString(),
                anchor == null ? null : anchor.pos(), sources.size(), skipped, entries.size(), progress, rows));
        lastReport = player.server.getTickCount();
    }

    private void invalidate(Phase error) {
        fill = null;
        catalyst = null;
        retiring = null;
        grid = null; anchorNode = null; nodes = null; target = null; filter = Map.of();
        sources.clear(); entries.clear(); machines.clear(); groups.clear(); seen.clear(); products.clear();
        phase = error;
        report(false, List.of());
    }

    private void step(long until) {
        if (grid == null) return;
        if (!valid()) { invalidate(Phase.CHANGED); return; }
        if (phase == Phase.READY || phase == Phase.EMPTY) {
            if (!sources.isEmpty() && !sources.get(checked++ % sources.size()).readable(player, hand, grid))
                invalidate(Phase.CHANGED);
            return;
        }
        if (phase == Phase.SEND) {
            List<Row> batch = new ArrayList<>(ReviewNetwork.BATCH);
            ReviewAccess.Source last = null;
            while (sent < entries.size() && batch.size() < ReviewNetwork.BATCH) {
                var entry = entries.get(sent);
                if (entry.source != last && !entry.source.readable(player, hand, grid)) { invalidate(Phase.CHANGED); return; }
                last = entry.source;
                if (!entry.pattern.matches(entry.source.inventory().getStackInSlot(entry.slot))) {
                    invalidate(Phase.CHANGED); return;
                }
                batch.add(entry.row(sent++));
            }
            if (sent == entries.size()) phase = Phase.READY;
            report(false, List.copyOf(batch));
            return;
        }
        int steps = 0;
        do {
            if (phase == Phase.INDEX) {
                if (!recipes.ready()) recipes.advance();
                else {
                    nodes = grid.getNodes().iterator();
                    phase = Phase.PROVIDERS;
                    skipped = recipes.skipped;
                }
            } else if (phase == Phase.PROVIDERS) {
                if (nodes.hasNext()) {
                    IGridNode member = nodes.next();
                    if (member.getOwner() instanceof PatternContainer && seen.add(member.getOwner())) {
                        var provider = ReviewAccess.inspect(player, hand, member);
                        if (provider != null && seen.add(provider.inventory())) {
                            sources.add(provider);
                            machines.putAll(provider.machines());
                        } else skipped++;
                    }
                } else {
                    nodes = null;
                    seen.clear();
                    sources.sort(Comparator.comparing((ReviewAccess.Source s) -> s.level().dimension().location())
                            .thenComparing(ReviewAccess.Source::pos).thenComparingInt(ReviewAccess.Source::side));
                    phase = Phase.SCAN;
                }
            } else if (phase == Phase.SCAN) {
                if (sourceIndex == sources.size()) {
                    groups.clear();
                    products.clear();
                    phase = entries.isEmpty() ? Phase.EMPTY : Phase.SEND;
                    report(false, List.of());
                    return;
                }
                var source = sources.get(sourceIndex);
                if (steps == 0 || slot == 0) {
                    if (!source.readable(player, hand, grid)) { invalidate(Phase.CHANGED); return; }
                }
                if (slot >= source.inventory().size()) { sourceIndex++; slot = 0; continue; }
                var stack = source.inventory().getStackInSlot(slot);
                if (!stack.isEmpty()) inspect(source, stack, slot);
                slot++;
            }
        } while (++steps < 2048 && System.nanoTime() < until);
        if (player.server.getTickCount() - lastReport >= 5) report(false, List.of());
    }

    private void inspect(ReviewAccess.Source source, ItemStack stack, int slot) {
        PatternRead read;
        try { read = PatternRead.read(source, slot, stack); }
        catch (RuntimeException malformed) {
            GTLEnhancedcore.LOGGER.debug("Undecodable terminal slot {} / {}", source.pos(), slot, malformed);
            read = PatternRead.broken(stack);
        }
        var options = read.processing ? products.computeIfAbsent(read.primary,
                key -> recipes.options(key, machines, filter)) : ReviewIndex.Options.EMPTY;
        var finding = recipes.analyze(read, source, options);
        Group group = groups.computeIfAbsent(read.signature(), k -> new Group(entries.size()));
        group.count++;
        entries.add(new Entry(source, slot, AEItemKey.of(stack.copy()), read.primary, PatternRead.icon(read.primary), read.amount(), finding, group));
    }

    boolean canFill() {
        return target instanceof WorkableMultiblockMachine host && canService(host);
    }

    boolean canService(WorkableMultiblockMachine host) {
        return phase==Phase.READY && (target==null || target==host) && valid()
                && host.getLevel()==player.serverLevel() && player.distanceToSqr(host.getPos().getCenter())<=64
                && ReviewAccess.mayRead(player,hand,player.serverLevel(),host.getPos())
                && ReviewAccess.machine(player.serverLevel(),host.getPos())==host && host.isFormed();
    }

    static void catalysts(ServerPlayer player,CatalystData.Command command) {
        var scan=ACTIVE.get(player.getUUID());
        if (scan==null || scan.player!=player || scan.id!=command.session() || scan.retiring!=null || scan.supplying() ||
                scan.fill!=null && scan.fill.active() || scan.phase!=Phase.READY && scan.phase!=Phase.EMPTY) return;
        if (!scan.valid()) { scan.invalidate(Phase.CHANGED);return; }
        scan.lastSeen=player.server.getTickCount();
        try {
            if (command.op()==CatalystData.Op.COMMIT || command.op()==CatalystData.Op.RETURN) {
                var plan=scan.catalyst;
                if (plan==null || !plan.accepts(command)) return;
                plan.commit();
                if (!plan.running()) scan.catalyst=null;
            } else {
                if (scan.lastCatalyst==scan.lastSeen) return;
                scan.lastCatalyst=scan.lastSeen;
                scan.catalyst=new CatalystSession(scan,recipes,scan.fill,command);
                scan.catalyst.preview();
            }
        } catch (RuntimeException error) {
            GTLEnhancedcore.LOGGER.warn("Interrupted catalyst operation",error);
            scan.catalyst=null;
            CatalystSession.failure(scan);
        }
    }
    private int lastCatalyst=-1;
    private boolean supplying() { return catalyst!=null && catalyst.running(); }
    static boolean writing(Object buffer) {
        for (var scan:ACTIVE.values()) {
            if (scan.fill!=null && scan.fill.reserves(buffer)) return true;
            if (scan.supplying() && scan.catalyst.reserves(buffer)) return true;
            if (scan.retiring!=null && scan.retiring.active()
                    && scan.entries.stream().anyMatch(e->e.source.owner()==buffer)) return true;
        }
        return false;
    }

    boolean unchanged(Entry entry) {
        if (!entry.source.readable(player, hand, grid)) return false;
        var stack = entry.source.inventory().getStackInSlot(entry.slot);
        if (!entry.pattern.matches(stack) || stack.getCount() != 1) return false;
        var now = recipes.analyze(PatternRead.read(entry.source, entry.slot, stack), entry.source, entry.finding.options());
        return now.state() == State.MATCH && now.current() == entry.finding.current();
    }

    static void fill(ServerPlayer player, FillData.Command command) {
        var scan = ACTIVE.get(player.getUUID());
        if (scan == null || scan.player != player || scan.id != command.session() || scan.phase != Phase.READY || scan.supplying()) return;
        int tick = player.server.getTickCount();
        scan.lastSeen = tick;
        scan.catalyst=null;
        if (command.op() == FillData.Op.CANCEL) {
            if (scan.fill != null && scan.fill.dismiss(command)) scan.fill = null;
            return;
        }
        if (!scan.held() || !scan.valid()) { scan.invalidate(Phase.CHANGED); return; }
        if (command.op() == FillData.Op.OPEN) {
            if (scan.fill != null && scan.fill.writing()) return;
            if (scan.lastFill == tick) return;
            scan.lastFill = tick;
            scan.retiring = null;
            scan.fill = new FillSession(scan, recipes, scan.target, command.target());
        } else if (scan.fill != null) scan.fill.command(command);
    }

    static void retire(ServerPlayer player, RetireData.Command command) {
        var scan=ACTIVE.get(player.getUUID());
        if (scan==null || scan.player!=player || scan.id!=command.session() || scan.phase!=Phase.READY || scan.supplying()
                || scan.fill!=null && scan.fill.writing()) return;
        if (!scan.valid()) { scan.invalidate(Phase.CHANGED);return; }
        int tick=player.server.getTickCount();
        scan.lastSeen=tick;
        scan.catalyst=null;
        if (command.op()==RetireData.Op.OPEN || command.op()==RetireData.Op.HISTORY) {
            if (scan.lastFill==tick) return;
            scan.lastFill=tick;
            scan.fill=null;
            var host=scan.target instanceof WorkableMultiblockMachine m ? m : null;
            scan.retiring=new RetireSession(scan,recipes,host,command.op()==RetireData.Op.HISTORY);
        } else if (scan.retiring!=null && scan.retiring.known(command)) {
            if (command.op()==RetireData.Op.CLOSE) scan.retiring=null;
            else scan.retiring.command(command);
        }
    }

    static void request(ServerPlayer player, Request request) {
        ReviewScanner scan = ACTIVE.get(player.getUUID());
        if (scan == null || scan.id != request.session() || scan.player != player) return;
        if (request.action() == Action.CLOSE) { ACTIVE.remove(player.getUUID()); return; }
        if (!scan.held()) { scan.invalidate(Phase.CHANGED); ACTIVE.remove(player.getUUID()); return; }
        int tick = player.server.getTickCount();
        scan.lastSeen = tick;
        if (request.action() == Action.PING) return;
        if (scan.supplying()) return;
        if (scan.fill != null && scan.fill.writing()) return;
        if (request.action() == Action.REFRESH || request.action() == Action.ALL) {
            if (tick - scan.started < 5) return;
            var next = new ReviewScanner(player, scan.hand);
            if (request.action() == Action.REFRESH && scan.target != null && scan.valid()) next.target = scan.target;
            next.start(false);
        } else if ((request.action() == Action.DETAIL || request.action()==Action.ROUTE_DETAIL) && scan.phase == Phase.READY
                && request.index() >= 0 && request.index() < scan.entries.size()) {
            if (tick == scan.lastDetail) { scan.pendingDetail = request; return; }
            scan.lastDetail = tick;
            scan.pendingDetail = null;
            try {
                if (request.action()==Action.ROUTE_DETAIL) scan.routeDetail(request.index(),request.choice());
                else scan.detail(request.index(), request.choice());
            }
            catch (RuntimeException failure) {
                GTLEnhancedcore.LOGGER.warn("Process terminal could not read comparison", failure);
                scan.invalidate(Phase.FAILED);
            }
        }
    }

    private Request pendingDetail;

    private void routeDetail(int index,int choice) {
        if (retiring==null) return;
        if (!valid()) { invalidate(Phase.CHANGED);return; }
        int target=retiring.targetFor(index,choice);
        if (target<0) return;
        var before=installed(entries.get(index));
        var after=installed(entries.get(target));
        if (before==null || after==null) { invalidate(Phase.CHANGED);return; }
        ReviewNetwork.send(player,new Detail(id,index,choice,before,after));
    }

    /** Compare both installed slots, including their actual fixed supplies. No candidate substitution. */
    private Route installed(Entry entry) {
        var source=entry.source;
        if (!source.readable(player,hand,grid)) return null;
        var stack=source.inventory().getStackInSlot(entry.slot);
        if (stack.getCount()!=1 || !entry.pattern.matches(stack)) return null;
        var p=PatternRead.read(source,entry.slot,stack);
        var finding=recipes.analyze(p,source,entry.finding.options());
        if (finding.current()==null) return RecipeReview.unrecognized(p);
        var recipe=finding.current();
        return recipes.parse(recipe).describe(p.primary,p,source.machines().getOrDefault(recipe.recipeType.registryName,""));
    }

    private void detail(int index, int choice) {
        var entry = entries.get(index);
        var finding = entry.finding;
        var source = entry.source;
        if (choice < 0 || choice >= Math.max(1, finding.size())) return;
        if (!valid() || !source.readable(player, hand, grid)) { invalidate(Phase.CHANGED); return; }
        ItemStack stack = source.inventory().getStackInSlot(entry.slot);
        if (!entry.pattern.matches(stack)) { invalidate(Phase.CHANGED); return; }
        if (finding.state() == State.BROKEN) {
            ReviewNetwork.send(player, new Detail(id, index, 0, null, null));
            return;
        }
        var p = PatternRead.read(source, entry.slot, stack);
        // A shared tank or catalyst slot can change without changing the encoded pattern.
        var latest = recipes.analyze(p, source, finding.options());
        if (latest.state() != finding.state() || latest.current() != finding.current()) {
            invalidate(Phase.CHANGED);
            return;
        }
        Route current;
        if (finding.current()==null) current = RecipeReview.unrecognized(p);
        else if (finding.state()==State.COMMON) current = recipes.parse(finding.current()).commonMaterials(p);
        else current = recipes.parse(finding.current()).describe(p.primary, p,
                    source.machines().getOrDefault(finding.current().recipeType.registryName, ""));
        Route candidate = null;
        if (finding.size() > 0) {
            var r = finding.choice(choice);
            var supplies = fill == null ? null : fill.supplies(index, choice);
            candidate = recipes.parse(r).describe(p.primary, supplies, machines.getOrDefault(r.recipeType.registryName, ""));
        }
        ReviewNetwork.send(player, new Detail(id, index, choice, current, candidate));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long end = System.nanoTime() + 2_000_000L;
        if (routes==null) routes=RouteBook.get(event.getServer());
        // Sorting an unmarked pattern can be the only consumer. Finish its lazy index even with no open terminal.
        if ((routes.needsChecks() || recipes!=null && !recipes.ready())
                && (retryIndex==0 || event.getServer().getTickCount()-retryIndex>=0)) {
            try {
                if (recipes==null) recipes=new ReviewIndex(event.getServer().getRecipeManager());
                long until=end-1_000_000L;
                while (!recipes.ready() && System.nanoTime()<until) recipes.advance();
                if (recipes.ready() && routes.needsChecks()) routes.tick(event.getServer(),recipes,until);
                retryIndex=0;
            } catch (RuntimeException problem) {
                // A changing recipe registry must not disable crafting or stop the server tick.
                GTLEnhancedcore.LOGGER.warn("Restoring normal process planning until the recipe index is available",problem);
                recipes=null;
                routes.invalidate();
                ACTIVE.values().forEach(scan->scan.invalidate(Phase.CHANGED));
                retryIndex=event.getServer().getTickCount()+100;
            }
        }
        PatternLookup.tick(event.getServer());
        BufferSorting.tick(event.getServer());
        if (ACTIVE.isEmpty()) return;
        int tick = event.getServer().getTickCount();
        var scans = List.copyOf(ACTIVE.values());
        for (int i = 0; i < scans.size(); i++) {
            var scan = scans.get(Math.floorMod(turn++, scans.size()));
            try {
                if (!scan.held() || tick - scan.lastSeen > 400) {
                    ACTIVE.remove(scan.player.getUUID());
                    if (!scan.player.isRemoved()) scan.invalidate(Phase.EXPIRED);
                } else if (scan.supplying())
                    scan.catalyst.tick(end);
                else if (scan.fill != null && scan.fill.active())
                    scan.fill.tick(end);
                else if (scan.retiring!=null && scan.retiring.active())
                    scan.retiring.tick(end);
                else if (scan.pendingDetail != null && scan.phase == Phase.READY && tick != scan.lastDetail)
                    request(scan.player, scan.pendingDetail);
                else if (scan.phase != Phase.READY && scan.phase != Phase.EMPTY || tick % 10 == 0)
                    scan.step(end);
            } catch (ConcurrentModificationException changed) {
                scan.invalidate(Phase.CHANGED);
            } catch (RuntimeException failure) {
                GTLEnhancedcore.LOGGER.warn("Stopped process review", failure);
                scan.invalidate(Phase.FAILED);
            }
            if (System.nanoTime() >= end) break;
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var id=event.getEntity().getUUID();
        ACTIVE.remove(id);
        PatternLookup.forget(id);
    }
    @SubscribeEvent public static void reload(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) return;
        retryIndex=0;
        recipes = null;
        PatternLookup.clear();
        if (routes!=null) routes.invalidate();
        ACTIVE.values().forEach(scan -> scan.invalidate(Phase.CHANGED));
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        BufferSorting.stop();
        ACTIVE.clear(); recipes=null; routes=null; retryIndex=0; RoutePlans.publish(List.of());
        PatternLookup.clear();
    }
}
