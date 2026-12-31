package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.mojang.brigadier.arguments.LongArgumentType;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class MaterialSessions {
    private MaterialSessions() {}
    private static final Map<ServerPlayer,Session> open = new IdentityHashMap<>();
    private static final ArrayDeque<Session> queue = new ArrayDeque<>();
    private static final Map<UUID,Long> lastAction = new HashMap<>();
    private static final long BUDGET = 400_000;
    // 256 sessions at an estimated 128 KiB each, including one decoded page and the bounded back stack.
    private static final int MAX_SESSIONS = (32 * 1024 * 1024) / (128 * 1024);
    private record Place(Tab tab, int offset, boolean scoped, UUID order, UUID plan, UUID dispatch, UUID task,
                         MaterialSource source, long number, int window, int pageSize) {}
    static final class Session {
        final ServerPlayer player;
        final long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        AbstractContainerMenu menu;
        AEBaseMenu returnTo;
        int returnDepth;
        AEKey key;
        MaterialRoute route;
        List<MaterialRoute> options = List.of();
        List<MaterialDetails.Link> links = List.of();
        final ArrayDeque<Place> stack = new ArrayDeque<>();
        MaterialTracker.Target target;
        long sequence, revision, trace, traceRevision, next, expires, number, feedbackUntil;
        Tab tab = Tab.HOLDINGS;
        boolean scoped, preview, background, dirty = true;
        UUID order, plan, dispatch, task, pinnedOrder, pinnedPlan;
        MaterialSource source;
        Data sent;
        int offset, window = 1, pageSize = PAGE;
        String feedback;
        Session(ServerPlayer player, AEKey key, long sequence) {
            this.player = player;
            this.menu = player.containerMenu;
            this.key = key;
            this.sequence = sequence;
            expires = MaterialTracker.now() + 15000;
        }
        boolean attach(MaterialRoute selected) {
            if (selected == null || selected.grid.get() == null || !selected.valid(player, background)) return false;
            var next = MaterialTracker.acquire(selected.grid.get(), key);
            if (next == null) return false;
            MaterialTracker.release(target);
            target = next;
            route = selected;
            options = List.of();
            tab = scoped ? Tab.ORDER : Tab.HOLDINGS;
            MaterialWatches.get(player).resume(player, route);
            return true;
        }
        boolean valid() {
            if (player.containerMenu != menu || !player.isAlive() || player.isRemoved() || player.isSpectator()) return false;
            if (target == null) return tab == Tab.CHOOSE;
            if (!route.valid(player, background)) return false;
            if (trace != 0 && MaterialOrders.selected(player, route.grid.get(), trace, traceRevision, 0) == null) return false;
            if (pinnedOrder != null && !MaterialOrders.selectedCpu(player, route.grid.get(), pinnedOrder, pinnedPlan)) return false;
            return true;
        }
        void render(long now, long until) {
            if (feedback != null && feedbackUntil <= now) feedback = null;
            var oldLinks = links;
            var view = new MaterialDetails(this, now, until).build();
            if (dirty || !view.equals(sent) || !links.equals(oldLinks)) {
                try {
                    MaterialNetwork.send(player, new MaterialView(menu.containerId, id, sequence, revision + 1, now, view));
                    revision++;
                } catch (IndexOutOfBoundsException tooBig) {
                    // Never truncate a component, a key, or a number into another identity.
                    links = List.of();
                    if (pageSize > 1 && view.rows().size() > 1) {
                        pageSize /= 2;
                        dirty = true;
                        next = player.server.getTickCount() + 1;
                    } else fail(this, "large");
                    return;
                }
                sent = view;
                dirty = false;
            }
            next = player.server.getTickCount() + 16;
        }
        void message(String key) {
            feedback = key;
            feedbackUntil = MaterialTracker.now() + 3500;
        }
        /** The existing ranking page has three drill-down levels. A null-source ranking is the
         * overflow list of machines. Only a task selected inside a machine opens its batches. */
        boolean batchList() {
            var prior = stack.peekLast();
            return tab == Tab.RANK && source != null && prior != null
                    && prior.tab == Tab.RANK && prior.source != null;
        }
        MaterialHistory.Kind selectedFlow() {
            var prior = stack.peekLast();
            if (tab != Tab.TARGET || prior == null || prior.tab != Tab.RANK) return null;
            return prior.number == MaterialHistory.Kind.PRODUCED.ordinal()
                    ? MaterialHistory.Kind.PRODUCED : MaterialHistory.Kind.CONSUMED;
        }
        void enter(Tab to, MaterialSource selected, long parameter) {
            if (stack.size() >= 12) { message("limit"); return; }
            stack.addLast(new Place(tab, offset, scoped, order, plan, dispatch, task, source, number, window, pageSize));
            tab = to; source = selected; number = parameter; offset = 0; pageSize = PAGE;
        }
        void back() {
            if (stack.isEmpty()) { fail(this, "closed"); return; }
            if (returnTo != null && stack.size() == returnDepth) {
                var origin = returnTo;
                if (!player.containerMenu.getCarried().isEmpty() || origin.getLocator() == null
                        || !MenuOpener.open(origin.getType(), player, origin.getLocator())
                        || !route.same(MaterialRoute.menu(player))) { fail(this, "expired"); return; }
                returnTo = null;
                pinnedOrder = pinnedPlan = null;
                menu = player.containerMenu;
                route = MaterialRoute.menu(player);
            }
            var prior = stack.getLast();
            if (menu instanceof CraftingStatusMenu && pinnedOrder != null && prior.order != null
                    && (!prior.order.equals(pinnedOrder) || !Objects.equals(prior.plan, pinnedPlan))) {
                if (!MaterialOrders.selectOrder(player, route.grid.get(), prior.order, prior.plan)) {
                    fail(this, "expired");
                    return;
                }
                pinnedOrder = prior.order; pinnedPlan = prior.plan;
            }
            stack.removeLast();
            tab = prior.tab; offset = prior.offset; scoped = prior.scoped; order = prior.order;
            plan = prior.plan; dispatch = prior.dispatch; task = prior.task; source = prior.source;
            number = prior.number; window = prior.window; pageSize = prior.pageSize;
        }
        void choose(MaterialDetails.Link link) {
            var src = link.source();
            var grid = route == null ? null : route.grid.get();
            long argument = link.number();
            switch (link.to()) {
                case SOURCES -> {
                    if (tab == Tab.ORDER || tab == Tab.HOLDINGS) {
                        number = argument;
                        offset = 0;
                    }
                }
                case CHOOSE -> {
                    var selected = options.get((int)argument);
                    if (!selected.same(MaterialRoute.wireless(player, selected.slot)) || !attach(selected)) fail(this, "denied");
                }
                case ORDER -> {
                    if (stack.size() >= 12) { message("limit"); return; }
                    if (src == null || !MaterialOrders.live(grid, src.order, src.plan)) {
                        message(src != null && MaterialOrders.ended(src.order, src.plan) ? "ended" : "order_unknown");
                        return;
                    }
                    if (!MaterialFacts.visible(player, grid, src) || !menu.getCarried().isEmpty()) { message("denied"); return; }
                    if (menu instanceof MEStorageMenu me && me.getLocator() != null) {
                        if (!MaterialOrders.showOrder(player, grid, src.order, src.plan)) { message("expired"); return; }
                        if (!route.same(MaterialRoute.menu(player))) { fail(this, "expired"); return; }
                        returnTo = me;
                        pinnedOrder = src.order; pinnedPlan = src.plan;
                        returnDepth = stack.size() + 1;
                        menu = player.containerMenu;
                        route = MaterialRoute.menu(player);
                    } else if (menu instanceof CraftingStatusMenu) {
                        if (!MaterialOrders.selectOrder(player, grid, src.order, src.plan)) { message("expired"); return; }
                        // The old TraceView lease belongs to the original CPU. Pin the verified pair
                        // only for this deliberate jump. An independent CPU change still expires us.
                        trace = traceRevision = 0;
                        pinnedOrder = src.order; pinnedPlan = src.plan;
                    }
                    enter(Tab.ORDER, src, 0);
                    order = src.order; plan = src.plan; dispatch = src.dispatch; task = src.task; scoped = true;
                }
                case CONTROL, PATTERN, TRAVEL -> {
                    if (src == null || !MaterialFacts.visible(player, grid, src) || !menu.getCarried().isEmpty()) { message("denied"); return; }
                    long tick = player.server.getTickCount();
                    if (tick - lastAction.getOrDefault(player.getUUID(), -100L) < 4) return;
                    lastAction.put(player.getUUID(), tick);
                    int action = link.to() == MaterialDetails.To.CONTROL ? TraceView.CONTROL
                            : link.to() == MaterialDetails.To.PATTERN ? TraceView.PATTERN : TraceView.TRAVEL;
                    if (!MaterialOrders.act(player, grid, src, MaterialFacts.job(src), action)) message("expired");
                    else close(player);
                }
                case PREF, REMOVE -> {
                    var user = MaterialWatches.get(player);
                    var pref = user.saved.get((int)argument);
                    if (link.to() == MaterialDetails.To.REMOVE) {
                        user.remove(player, pref.key(), pref.generation());
                        message("off");
                    } else {
                        if (pref.generation() != route.generation) { message("reselect"); return; }
                        var old = key;
                        key = pref.key();
                        if (!attach(route)) { key = old; message("limit"); return; }
                        stack.clear(); tab = Tab.ALERTS; offset = 0;
                    }
                }
                default -> enter(Tab.valueOf(link.to().name()), src, argument);
            }
        }
        void apply(Request req) {
            long n = req.value();
            if (req.op() == Op.ROW && n >= 0 && n < links.size()) {
                var link = links.get((int)n);
                if (link != null) choose(link);
                return;
            }
            if (req.op() == Op.BACK) { back(); return; }
            if (target == null) return;
            var user = MaterialWatches.get(player);
            boolean regular = tab == Tab.HOLDINGS || tab == Tab.ORDER || tab == Tab.FLOW || tab == Tab.TRAIL;
            switch (req.op()) {
                case TAB -> {
                    if (n < 0 || n > Tab.ALERTS.ordinal()) return;
                    Tab to = Tab.values()[(int)n];
                    if (to == Tab.ALERTS) enter(to, null, 0);
                    else if (regular) { tab = to; offset = 0; number = 0; source = null; pageSize = PAGE; }
                }
                case WINDOW -> {
                    if ((tab == Tab.FLOW || tab == Tab.RANK) && (n == 1 || n == 10 || n == 60)) {
                        window = (int)n; offset = 0;
                    }
                }
                case PAGE -> {
                    if (n == 1 && sent != null && sent.next() && offset <= 4080) offset += pageSize;
                    else if (n == -1) offset = Math.max(0, offset - pageSize);
                }
                case SCOPE -> {
                    if (regular && order != null && !preview) { scoped = !scoped; offset = 0; number = 0; }
                }
                case START -> {
                    if (tab == Tab.TRAIL && !scoped && (n == 1 || n == 5 || n == 10)) message(user.start(player, route, target, (int)n, req.option() == 1));
                }
                case STOP -> { if (tab == Tab.TRAIL) message(user.stop(target)); }
                case SAVE -> { if (tab == Tab.ALERTS) message(user.save(player, route, key, n, req.option())); }
                default -> {}
            }
        }
    }
    /** Called only by the original order lease after its own successful, validated return.
     * Do not retain the old target, its timeline, actions or session references. */
    public static Runnable bookmark(ServerPlayer p) {
        var original = open.get(p);
        if (original == null || original.menu != p.containerMenu || original.target == null) return null;
        var saved = new Place(original.tab, original.offset, original.scoped, original.order, original.plan,
                original.dispatch, original.task, original.source, original.number, original.window, original.pageSize);
        var stack = List.copyOf(original.stack);
        var route = original.route;
        var key = original.key;
        var origin = original.returnTo;
        int depth = original.returnDepth;
        boolean status = original.menu instanceof CraftingStatusMenu;
        return () -> {
            var current = MaterialRoute.menu(p);
            if (!route.same(current) || open.containsKey(p)) return;
            var s = new Session(p, key, 0);
            s.returnTo = origin; s.returnDepth = depth;
            if (status) { s.pinnedOrder = saved.order; s.pinnedPlan = saved.plan; }
            if (!s.attach(current)) return;
            s.stack.addAll(stack);
            s.tab = saved.tab; s.offset = saved.offset; s.scoped = saved.scoped;
            s.order = saved.order; s.plan = saved.plan; s.dispatch = saved.dispatch; s.task = saved.task;
            s.source = saved.source; s.number = saved.number; s.window = saved.window; s.pageSize = saved.pageSize;
            if (!s.valid()) { MaterialTracker.release(s.target); return; }
            install(s);
        };
    }

    static void request(ServerPlayer player, Request r) {
        if (player.containerMenu.containerId != r.menu()) return;
        if (r.op() == Op.OPEN) {
            if (r.session() != 0 || r.revision() != 0 || !player.isAlive() || player.isSpectator()) return;
            var routes = MaterialRoute.options(player);
            if (routes.isEmpty()) { MaterialNetwork.error(player, 0, r.sequence(), "select_hint"); return; }
            var s = new Session(player, r.key(), r.sequence());
            if (player.containerMenu instanceof CraftingCPUMenu || player.containerMenu instanceof CraftConfirmMenu) {
                var focus = MaterialOrders.selected(player, routes.getFirst().grid.get(), r.trace(), r.traceRevision(), r.ref());
                if (focus == null) { MaterialNetwork.error(player, 0, r.sequence(), "expired"); return; }
                s.trace = r.trace();
                s.traceRevision = r.traceRevision();
                s.preview = focus.preview();
                if (!s.preview) {
                    s.scoped = true;
                    s.order = focus.order(); s.plan = focus.plan(); s.dispatch = focus.dispatch(); s.task = focus.task();
                }
            } else if (r.trace() != 0 || r.ref() != 0) return;
            if (routes.size() > 1) { s.tab = Tab.CHOOSE; s.options = routes; }
            else if (!s.attach(routes.getFirst())) { MaterialNetwork.error(player, 0, r.sequence(), "limit"); return; }
            install(s);
            return;
        }
        var s = open.get(player);
        if (s == null || s.id != r.session() || s.menu != player.containerMenu || r.sequence() <= s.sequence) return;
        if (r.op() == Op.CLOSE) { close(player); return; }
        if (!s.valid()) { fail(s, "expired"); return; }
        s.expires = MaterialTracker.now() + 15000;
        if (r.op() == Op.KEEP) return;
        // One authorized action consumes one rendered mapping, even if two requests
        // arrive before the next service slice. In particular list indices cannot move.
        boolean stale = s.dirty || r.revision() != s.revision;
        s.sequence = r.sequence();
        s.dirty = true;
        s.next = 0;
        s.feedback = null;
        if (stale) { s.message("changed"); return; }
        s.apply(r);
    }
    private static boolean install(Session s) {
        if (!open.containsKey(s.player) && open.size() >= MAX_SESSIONS) {
            MaterialTracker.release(s.target);
            if (s.sequence > 0) MaterialNetwork.error(s.player, 0, s.sequence, "limit");
            else s.player.displayClientMessage(tr("limit"), true);
            return false;
        }
        close(s.player);
        open.put(s.player, s);
        queue.addLast(s);
        return true;
    }
    static boolean external(ServerPlayer p, IGrid grid, AEKey key, UUID order, UUID plan) {
        if (p == null || !p.server.isSameThread() || grid == null || !MaterialNetwork.valid(key)) return false;
        for (var route : MaterialRoute.options(p)) if (route.grid.get() == grid) {
            var s = new Session(p, key, 0);
            s.order = order;
            s.plan = plan;
            s.scoped = order != null;
            if (!s.attach(route)) return false;
            if (s.scoped && s.menu instanceof CraftingStatusMenu) {
                if (!MaterialOrders.selectOrder(p, grid, order, plan)) {
                    MaterialTracker.release(s.target);
                    return false;
                }
                s.pinnedOrder = order;
                s.pinnedPlan = plan;
            }
            return install(s);
        }
        p.displayClientMessage(tr("select_hint"), true);
        return false;
    }
    static boolean alert(ServerPlayer p, MaterialRoute route, AEKey key) {
        var s = new Session(p, key, 0);
        s.background = !MaterialRoute.menuType(p);
        if (!s.attach(route)) return false;
        return install(s);
    }
    static void failed(ServerPlayer p) {
        var s = open.get(p);
        if (s != null) fail(s, "expired");
    }
    private static void fail(Session s, String reason) {
        close(s.player);
        if (s.menu == s.player.containerMenu) MaterialNetwork.error(s.player, s.id, s.sequence, reason);
    }
    private static void close(ServerPlayer player) {
        var prior = open.remove(player);
        if (prior != null) { queue.remove(prior); MaterialTracker.release(prior.target); }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || queue.isEmpty() && !MaterialTracker.listening()) return;
        long start = System.nanoTime(), now = MaterialTracker.now();
        try {
            MaterialTracker.sample(now, start + BUDGET / 4);
            MaterialWatches.tick(event.getServer(), now, start + BUDGET / 2);
        } catch (RuntimeException unavailable) { MaterialJobs.incomplete = true; }
        int tick = event.getServer().getTickCount();
        for (int i = Math.min(16, queue.size()); i > 0 && System.nanoTime() < start + BUDGET; i--) {
            var s = queue.removeFirst();
            queue.addLast(s);
            try {
                if (s.menu != s.player.containerMenu) { close(s.player); continue; }
                if (tick < s.next) continue;
                if (now >= s.expires || !s.valid()) { fail(s, "expired"); continue; }
                s.render(now, start + BUDGET);
            } catch (RuntimeException unavailable) {
                fail(s, "expired");
            }
        }
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gtl_material")
                .then(Commands.argument("id", LongArgumentType.longArg(1))
                        .executes(c -> MaterialWatches.follow(c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "id")))));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) MaterialWatches.login(p);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            close(p);
            MaterialWatches.logout(p.getUUID());
            lastAction.remove(p.getUUID());
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        open.clear(); queue.clear(); lastAction.clear();
        MaterialWatches.clear(); MaterialTracker.clear(); MaterialNetwork.clear();
    }
}
