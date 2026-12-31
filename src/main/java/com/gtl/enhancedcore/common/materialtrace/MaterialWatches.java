package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.common.materialtrace.MaterialTracker.Target;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.tr;

/** Personal cursors over shared counters. Only key and preference values survive a server restart. */
final class MaterialWatches {
    private static final String PREFS = "EnhancedMaterialAlerts";
    private static final Map<UUID,MaterialWatches> users = new HashMap<>();
    private static final ArrayDeque<Watch> work = new ArrayDeque<>();
    private static final ArrayDeque<MaterialWatches> notifications = new ArrayDeque<>();
    private static int retained;
    private static final int MAX_ACTIVE = 4, MAX_SAVED = 8, MAX_RESULTS = 8;
    static final class Watch {
        final UUID viewer;
        final MaterialRoute route;
        final AEKey key;
        Target target;
        final long start, end, after;
        final boolean firstOnly;
        final MaterialTracker.First first;
        final StockTrend.Edge lowEdge = new StockTrend.Edge(), etaEdge = new StockTrend.Edge();
        long low = -1, next, stopped;
        int eta = -1;
        String status;
        List<MaterialHistory.Hit<MaterialSource>> results;
        boolean notified;
        Watch(ServerPlayer p, MaterialRoute route, Target t, int minutes, boolean once) {
            this.viewer = p.getUUID();
            this.route = route;
            target = t;
            key = t.key;
            firstOnly = once;
            start = MaterialTracker.now();
            after = t.history.sequence();
            first = minutes == 0 ? null : t.listen();
            end = minutes == 0 ? Long.MAX_VALUE : start + minutes * 60000L;
            work.addLast(this);
        }
        List<MaterialHistory.Hit<MaterialSource>> hits() {
            if (results != null) return results;
            if (first == null || first.sequence == 0 || first.time >= end) return List.of();
            var initial = new MaterialHistory.Hit<>(first.sequence, first.time, first.amount, first.source);
            if (firstOnly) return List.of(initial);
            var recent = target.history.hits(after, end, 128);
            if (recent.isEmpty() || recent.getFirst().sequence() == first.sequence) return recent;
            var rows = new ArrayList<MaterialHistory.Hit<MaterialSource>>();
            rows.add(initial);
            rows.addAll(recent.subList(Math.max(0, recent.size() - 127), recent.size()));
            return List.copyOf(rows);
        }
        void close(long now, String reason) {
            if (status != null) return;
            status = reason;
            stopped = Math.min(end, now);
            if (first != null) {
                results = hits();
                target.unlisten();
            }
            work.remove(this);
            MaterialTracker.release(target);
            target = null;
        }
    }
    record Saved(AEKey key, long low, int eta, long generation, int slot) {}
    private record Selection(long generation, AEKey key) {}
    private final LinkedHashMap<Selection, Watch> alerts = new LinkedHashMap<>();
    private final ArrayList<Watch> trails = new ArrayList<>();
    final ArrayList<Saved> saved = new ArrayList<>();
    private UUID owner;
    private long notification, notifyAt;
    private record Pending(Watch watch, long stock, long minutes) {}
    private record Notice(Watch watch, long expires) {}
    private final LinkedHashMap<Selection, Pending> pending = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Notice> notices = new LinkedHashMap<>();
    private boolean active(Watch w, ServerPlayer p) {
        return w.status == null && alerts.get(new Selection(w.route.generation, w.key)) == w
                && w.route.valid(p, true);
    }
    static MaterialWatches get(ServerPlayer p) {
        return users.computeIfAbsent(p.getUUID(), id -> {
            var state = new MaterialWatches();
            state.owner = id;
            var list = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getList(PREFS, Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MAX_SAVED, list.size()); i++) {
                var n = list.getCompound(i);
                try {
                    var tag = n.getCompound("key");
                    var key = AEKey.fromTagGeneric(tag);
                    long low = n.getLong("low");
                    int eta = n.getInt("eta");
                    if (low >= -1 && (eta == -1 || eta > 0 && eta <= 1440) && (low >= 0 || eta > 0)
                            && MaterialNetwork.valid(key) && tag.equals(key.toTagGeneric()))
                        state.saved.add(new Saved(key, low, eta, n.getLong("epoch"), n.getInt("slot")));
                } catch (RuntimeException missingKey) { /* A removed item must not prevent login. */ }
            }
            return state;
        });
    }
    private void persist(ServerPlayer p) {
        var list = new ListTag();
        for (var pref : saved) {
            var n = new CompoundTag();
            n.put("key", pref.key.toTagGeneric());
            n.putLong("low", pref.low);
            n.putInt("eta", pref.eta);
            // A random, process-local generation can only reject stale selections, never authorize a read.
            n.putLong("epoch", pref.generation);
            n.putInt("slot", pref.slot);
            list.add(n);
        }
        var root = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        root.put(PREFS, list);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, root);
    }
    Watch trail(Target t) {
        for (var w : trails) if (w.route.generation == t.net.generation && w.key.equals(t.key)) return w;
        return null;
    }
    long alertStart(Target t) {
        var w = alerts.get(new Selection(t.net.generation, t.key));
        return w == null || w.status != null ? t.begin : w.start;
    }
    Saved pref(Target t) {
        for (var s : saved) if (s.generation == t.net.generation && s.key.equals(t.key)) return s;
        return null;
    }
    String start(ServerPlayer p, MaterialRoute route, Target t, int minutes, boolean once) {
        if (minutes != 1 && minutes != 5 && minutes != 10) return "denied";
        var old = trail(t);
        if (old != null && old.status == null) return "tracking";
        if (trails.stream().filter(w -> w.status == null).count() >= MAX_ACTIVE || work.size() >= 512) return "limit";
        if (old != null) { trails.remove(old); retained--; }
        if (trails.size() >= MAX_RESULTS || retained >= 256) {
            var expired = trails.stream().filter(w -> w.status != null).findFirst().orElse(null);
            if (expired == null) return "limit";
            trails.remove(expired);
            retained--;
        }
        var target = MaterialTracker.acquire(route.grid.get(), t.key);
        if (target == null) return "limit";
        trails.add(new Watch(p, route, target, minutes, once));
        retained++;
        return "tracking";
    }
    String stop(Target t) {
        var watch = trail(t);
        if (watch == null) return "empty";
        watch.close(MaterialTracker.now(), "stopped");
        return watch.status;
    }
    String save(ServerPlayer p, MaterialRoute route, AEKey key, long low, int eta) {
        if (low < -1 || eta < -1 || eta > 1440 || eta == 0) return "invalid";
        if (low < 0 && eta < 0) { remove(p, key, route.generation); return "off"; }
        var same = saved.stream().filter(s -> s.key.equals(key) && s.generation == route.generation).findFirst().orElse(null);
        if (same == null && saved.size() >= MAX_SAVED || work.size() >= 512) return "limit";
        var target = MaterialTracker.acquire(route.grid.get(), key);
        if (target == null) return "limit";
        if (same != null) saved.remove(same);
        var selected = new Selection(route.generation, key);
        var prior = alerts.remove(selected);
        if (prior != null) prior.close(MaterialTracker.now(), "off");
        var w = new Watch(p, route, target, 0, false);
        w.low = low;
        w.eta = eta;
        alerts.put(selected, w);
        saved.add(new Saved(key, low, eta, route.generation, route.slot));
        persist(p);
        return "saved";
    }
    void remove(ServerPlayer p, AEKey key, long generation) {
        saved.removeIf(s -> s.key.equals(key) && s.generation == generation);
        var prior = alerts.remove(new Selection(generation, key));
        if (prior != null) prior.close(MaterialTracker.now(), "off");
        persist(p);
    }
    void resume(ServerPlayer p, MaterialRoute route) {
        for (var entry : List.copyOf(saved)) {
            if (entry.generation != route.generation) continue;
            var w = alerts.get(new Selection(entry.generation, entry.key));
            if (w == null || w.status != null) save(p, route, entry.key, entry.low, entry.eta);
        }
    }
    static void login(ServerPlayer p) {
        var data = get(p);
        if (data.saved.isEmpty()) return;
        for (var pref : List.copyOf(data.saved)) {
            var route = MaterialRoute.wireless(p, pref.slot);
            if (route != null && route.generation == pref.generation) data.resume(p, route);
        }
        if (data.alerts.size() < data.saved.size()) p.displayClientMessage(tr("reselect"), true);
    }
    static void logout(UUID id) {
        var user = users.remove(id);
        if (user == null) return;
        for (var w : user.trails) w.close(MaterialTracker.now(), "stopped");
        retained -= user.trails.size();
        notifications.remove(user);
        for (var w : user.alerts.values()) w.close(MaterialTracker.now(), "off");
    }
    static void clear() { users.clear(); work.clear(); notifications.clear(); retained = 0; }
    static int listeners() { return work.size(); }
    static void tick(net.minecraft.server.MinecraftServer server, long now, long until) {
        while (!notifications.isEmpty() && notifications.peekFirst().notifyAt <= now && System.nanoTime() < until) {
            var user = notifications.removeFirst();
            var p = server.getPlayerList().getPlayer(user.owner);
            var candidates = List.copyOf(user.pending.values());
            user.pending.clear();
            if (p == null) continue;
            Pending hit = null;
            int count = 0;
            for (var item : candidates) if (user.active(item.watch, p)) {
                count++;
                if (hit == null) hit = item;
            }
            if (hit == null) continue;
            user.notification = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            if (user.notices.size() >= MAX_SAVED) user.notices.pollFirstEntry();
            user.notices.put(user.notification, new Notice(hit.watch, now + 600000));
            var msg = tr("alert", hit.watch.key.getDisplayName(), count)
                    .append("  ").append(MaterialDetails.amount(hit.watch.key, hit.stock));
            if (hit.minutes >= 0) msg.append("  ").append(tr("eta", hit.minutes));
            p.sendSystemMessage(msg.withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                            "/gtl_material " + user.notification)).withUnderlined(true)));
        }
        if (work.isEmpty()) return;
        for (int i = Math.min(work.size(), 32); i > 0 && System.nanoTime() < until; i--) {
            var w = work.removeFirst();
            work.addLast(w);
            var p = server.getPlayerList().getPlayer(w.viewer);
            if (p == null) { w.close(now, "expired"); continue; }
            if (!w.target.net.valid()) {
                w.close(now, "expired");
                p.displayClientMessage(tr("reselect"), true);
                continue;
            }
            if (w.first != null) {
                if (now < w.next && now < w.end && (w.first.sequence == 0 || w.notified)) continue;
                w.next = now + 1000;
            } else {
                if (now < w.next) continue;
                w.next = now + 10000;
            }
            if (!w.route.valid(p, true)) {
                w.close(now, "denied");
                p.displayClientMessage(tr("reselect"), true);
                continue;
            }
            if (w.first != null) {
                if (!w.notified && w.first.sequence > 0 && w.first.time < w.end) {
                    w.notified = true;
                    p.displayClientMessage(tr("hit", w.target.key.getDisplayName(),
                            MaterialDetails.amount(w.target.key, w.first.amount)), true);
                    if (w.firstOnly) w.close(w.first.time, "first_done");
                }
                if (now >= w.end && w.status == null) {
                    w.close(now, w.notified ? "finished" : "miss");
                    p.displayClientMessage(tr(w.status), true);
                }
            } else if (!w.target.virtual()) {
                long stock = w.target.stock();
                var trend = w.target.trend.estimate(stock, w.start);
                boolean fixed = w.lowEdge.test(now, stock, w.low);
                boolean timed = w.etaEdge.test(now, trend.minutes(), w.eta);
                if (fixed || timed) {
                    var data = users.get(w.viewer);
                    if (data == null) continue;
                    if (data.pending.isEmpty()) {
                        data.notifyAt = now + 1000;
                        notifications.addLast(data);
                    }
                    var selection = new Selection(w.route.generation, w.key);
                    if (data.pending.size() < MAX_SAVED || data.pending.containsKey(selection))
                        data.pending.put(selection, new Pending(w, stock, trend.minutes()));
                }
            }
        }
    }
    static int follow(ServerPlayer p, long ref) {
        var u = users.get(p.getUUID());
        var notice = u == null ? null : u.notices.get(ref);
        if (notice == null || MaterialTracker.now() >= notice.expires || !u.active(notice.watch, p)) return 0;
        return MaterialSessions.alert(p, notice.watch.route, notice.watch.key) ? 1 : 0;
    }
}
