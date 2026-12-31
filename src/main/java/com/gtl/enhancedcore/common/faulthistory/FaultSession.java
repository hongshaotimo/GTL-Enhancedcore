package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultText.*;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.FaultTargets;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** One existing host menu, one short-lived set of visible references. Never store a DiagnosticQuery. */
public final class FaultSession {
    record Choice(UUID device, List<Long> incidents) {}
    private final long token = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    private long view, revision;
    private int serial, refreshed = -100, acted = -100;
    private CompoundTag previous;
    private List<Choice> shown = List.of();
    private int offered;
    private String notice = "";
    private int noticeUntil;
    final boolean meter;
    final FaultEvidence evidence = new FaultEvidence();
    final List<Choice> choices = new ArrayList<>(ROWS);
    Tab tab = Tab.LIST, parent = Tab.LIST;
    int list, rank, group, extra, stats, duration = 2;
    boolean openOnly, rankedOnly;
    private int homeList;
    private boolean homeOpenOnly;
    UUID selected;
    long incident;
    List<Long> folded = List.of();
    FaultScope scope;
    FaultRanking query;
    FaultRanking.Sort order = FaultRanking.Sort.DOWN;

    public FaultSession(boolean meter) { this.meter = meter; }
    long token() { return token; }
    long revision() { return revision; }
    long window() { return duration == 0 ? 60_000L : duration == 1 ? 600_000L : FaultClock.HOUR; }
    void resetRank() {
        if (query != null) query.close();
        query = null;
    }
    public void close() {
        resetRank();
        evidence.clear();
        choices.clear();
        shown = List.of();
        previous = null;
        offered = 0;
        view = 0;
    }
    private void message(String text, int now) {
        notice = text;
        noticeUntil = now + 60;
    }
    void page(int offset) {
        switch (tab) {
            case LIST -> list = offset;
            case GROUP -> group = offset;
            case RANK -> rank = offset;
            case STATS -> stats = offset;
            default -> extra = offset;
        }
    }
    int page() {
        return switch (tab) {
            case LIST -> list;
            case GROUP -> group;
            case RANK -> rank;
            case STATS -> stats;
            default -> extra;
        };
    }
    private void restoreHome() {
        if (selected == null) return;
        selected = null;
        list = homeList;
        openOnly = homeOpenOnly;
    }
    private void back() {
        extra = 0;
        switch (tab) {
            case DETAIL -> { incident = 0; tab = folded.isEmpty() ? Tab.LIST : Tab.GROUP; }
            case GROUP -> { folded = List.of(); tab = Tab.LIST; }
            case PARALLEL -> tab = parent;
            case ACTIONS, EVIDENCE -> tab = Tab.DETAIL;
            case LIST -> {
                if (selected != null) { restoreHome(); tab = Tab.RANK; }
            }
            case RANK -> { resetRank(); tab = Tab.LIST; }
            default -> tab = Tab.LIST;
        }
    }
    private void select(int index) {
        if (index < 0 || index >= shown.size()) return;
        var choice = shown.get(index);
        if (tab == Tab.RANK && choice.device != null) {
            homeList = list;
            homeOpenOnly = openOnly;
            selected = choice.device;
            list = 0;
            openOnly = rankedOnly;
            folded = List.of();
            tab = Tab.LIST;
        } else if ((tab == Tab.LIST || tab == Tab.GROUP) && !choice.incidents.isEmpty()) {
            if (choice.incidents.size() == 1) {
                incident = choice.incidents.getFirst();
                tab = Tab.DETAIL;
            } else {
                folded = choice.incidents;
                group = 0;
                tab = Tab.GROUP;
            }
        }
    }
    private MetaMachine machine(ServerPlayer p, MetaMachine home) {
        if (selected == null) return home;
        if (book == null || scope == null || !scope.valid(p, home)) return null;
        var m = FaultScope.attached(book.devices.get(selected));
        return scope.allows(p, m) ? m : null;
    }

    private void navigate(ServerPlayer p, MetaMachine home, Action action, int arg) {
        switch (action) {
            case LIST -> { tab = Tab.LIST; incident = 0; folded = List.of(); }
            case STATS -> { tab = Tab.STATS; stats = 0; }
            case RANK -> {
                if (!meter) return;
                if (scope == null || !scope.valid(p, home)) { scope = new FaultScope(p, home); resetRank(); }
                tab = Tab.RANK;
                restoreHome();
                folded = List.of();
                incident = 0;
            }
            case SORT -> {
                if (arg < 0 || arg >= FaultRanking.Sort.values().length) return;
                order = FaultRanking.Sort.values()[arg]; resetRank(); rank = 0;
            }
            case WINDOW -> {
                if (arg < 0 || arg > 2) return;
                duration = arg; stats = rank = 0; resetRank();
            }
            case FILTER -> {
                if (tab == Tab.RANK) { rankedOnly = !rankedOnly; rank = 0; resetRank(); }
                else { openOnly = !openOnly; list = 0; }
            }
            case PREV -> page(Math.max(0, page() - ROWS));
            case NEXT -> page(Math.min(256, page() + ROWS));
            case BACK -> back();
            case SELECT -> select(arg);
            case MORE -> { tab = Tab.EVIDENCE; extra = 0; }
            case ACTIONS -> tab = Tab.ACTIONS;
            case PARALLEL -> { parent = tab; tab = Tab.PARALLEL; extra = 0; }
            default -> {}
        }
    }
    Event event(Device d) {
        return d == null ? null : d.incident(incident);
    }
    private String act(ServerPlayer p, MetaMachine home, MetaMachine m, Action op, BooleanSupplier valid) {
        if (!p.containerMenu.getCarried().isEmpty()) return "cursor";
        var d = get(m, false);
        var e = event(d);
        if (incident > 0 && e == null) return "stale";
        if (op == Action.CONTROL) return meter && FaultTargets.control(p, m) ? "" : "near";
        if (op == Action.TRAVEL) return FaultTargets.travel(p, m,
                () -> valid.getAsBoolean() && machine(p, home) == m && FaultScope.see(p, m) && get(m, false) == d);
        if (e == null) return "stale";
        var b = FaultHistoryAccess.branch(p, m, e);
        if (b == null) return "historical";
        if (b.ended()) return "finished";
        var link = b.link();
        var key = FaultHistoryAccess.key(e);
        if (op == Action.PATTERN) return b.job() != null && FaultTargets.pattern(p, m, b.source(), b.job(), b.grid(), e.scene.slot()) ? "" : "near";
        if (op == Action.ORDER && link != null) {
            if (!MaterialOrders.live(b.grid(), link.order(), link.plan())) return "historical";
            var selectedKey = b.job() != null && com.gtl.enhancedcore.common.ordertrace.ParallelTrace.relates(b.job(), key)
                    ? key : null;
            return MaterialOrders.open(p, b.grid(), link.order(), link.plan(), selectedKey) ? "" : "terminal";
        }
        if (op == Action.MATERIAL && key != null) {
            if (link == null) return MaterialTraceAccess.open(p, b.grid(), key) ? "" : "terminal";
            if (!MaterialOrders.live(b.grid(), link.order(), link.plan())) return "historical";
            return MaterialTraceAccess.openOrder(p, b.grid(), link.order(), link.plan(), key) ? "" : "terminal";
        }
        return "unavailable";
    }

    /** Called by the server GT widget; the meter instead sends a bounded heartbeat on its existing channel. */
    public CompoundTag poll(ServerPlayer p, MetaMachine home) {
        if (meter) return null;
        if (view == 0) view = token;
        return request(p, home, null, () -> FaultScope.menu(p, home));
    }
    public CompoundTag request(ServerPlayer p, MetaMachine home, Intent intent, BooleanSupplier valid) {
        if (p == null || !p.server.isSameThread()) return null;
        try {
            int now = p.server.getTickCount();
            Action action = intent == null ? Action.POLL : intent.action();
            if (action == null) return null;
            if (intent != null) {
                if (intent.serial() <= serial || intent.view() <= 0) return null;
                if (action == Action.OPEN) {
                    if (!meter || intent.session() != 0 || intent.revision() != 0) return null;
                    view = intent.view();
                    previous = null;
                } else if (intent.session() != token || view != intent.view()) return null;
                serial = intent.serial();
            }
            if (action == Action.LEAVE) { close(); return null; }
            boolean pulse = action == Action.POLL;
            if (pulse && previous != null && now - refreshed < 10) return null;
            if (!valid.getAsBoolean() || !FaultScope.see(p, home) || meter && p.containerMenu != p.inventoryMenu)
                return denied("unavailable");
            if (scope != null && !scope.valid(p, home)) {
                resetRank();
                restoreHome();
                scope = null;
                incident = 0;
                tab = Tab.LIST;
                list = rank = 0;
                folded = List.of();
                offered = 0;
                message("stale", now);
            }
            MetaMachine current = machine(p, home);
            if (current == null) {
                restoreHome();
                tab = Tab.RANK;
                folded = List.of();
                incident = 0;
                resetRank();
                offered = 0;
                message("unavailable", now);
                current = home;
            }
            if (!pulse && action != Action.OPEN) {
                if (intent.revision() != revision || (offered & action.mask()) == 0) message("stale", now);
                else {
                    notice = "";
                    switch (action) {
                        case PATTERN, ORDER, MATERIAL, TRAVEL, CONTROL -> {
                            if (now - acted < 4) message("cooldown", now);
                            else {
                                acted = now;
                                var outcome = act(p, home, current, action, valid);
                                if (outcome.isEmpty()) return null;
                                message(outcome, now);
                            }
                        }
                        default -> navigate(p, home, action, intent.row());
                    }
                }
            }
            current = machine(p, home);
            if (current == null) return denied("unavailable");
            if (tab != Tab.EVIDENCE) evidence.clear();
            choices.clear();
            var frame = FaultPages.render(this, p, home, current);
            if (!notice.isEmpty() && now < noticeUntil) frame.label("notice", tr(notice));
            refreshed = now;
            return send(frame.finish(), pulse);
        } catch (RuntimeException unavailable) {
            failures++;
            return denied("unavailable");
        }
    }
    private CompoundTag denied(String why) {
        resetRank();
        evidence.clear();
        choices.clear();
        var f = new Frame(Tab.LIST);
        f.label("note", tr(why));
        return send(f.finish(), true);
    }
    private CompoundTag send(CompoundTag data, boolean pulse) {
        boolean changed = !data.equals(previous) || !choices.equals(shown);
        if (!changed && pulse) return null;
        previous = data;
        shown = List.copyOf(choices);
        offered = data.getInt("actions");
        var out = data.copy();
        out.putLong("session", token);
        out.putLong("view", view);
        out.putLong("revision", ++revision);
        out.putInt("serial", serial);
        return out;
    }
}
