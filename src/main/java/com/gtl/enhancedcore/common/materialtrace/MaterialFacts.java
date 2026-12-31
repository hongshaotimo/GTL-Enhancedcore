package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.grid.GridInsights;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.production.ProductionRoutes;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.tr;

final class MaterialFacts {
    record Fact(String role, Component label, BigInteger count, MaterialSource source, Component proof) {
        Component title(AEKey key) { return tr("category", tr(role), MaterialDetails.amount(key, count)); }
    }
    record Inventory(List<Fact> rows, boolean partial, long next) {}
    static Component name(MetaMachine m) {
        var custom = GridInsights.customName(m);
        return custom == null || custom.isBlank() ? Component.translatable(m.getDefinition().getDescriptionId())
                : Component.literal(custom.substring(0, Math.min(80, custom.length())));
    }
    static boolean visible(ServerPlayer p, IGrid grid, MaterialSource s) {
        if (s == null) return false;
        if (s.type == MaterialSource.Type.CPU || s == MaterialSource.OTHER || s == MaterialSource.PLAYER) return true;
        if (s.owner() == null || !MaterialOrders.visible(p, s.owner())) return false;
        if (s.task != null) {
            var b = s.buffer();
            if (b == null || !MaterialOrders.visible(p, b) || !b.isVisibleInTerminal() || b.getGrid() != grid) return false;
            if (s.owner() != b && IvBuffers.controller(b) != s.owner()) return false;
        }
        return true;
    }
    static Component origin(ServerPlayer p, IGrid grid, MaterialSource s) {
        if (!visible(p, grid, s)) return tr("other");
        if (s.owner() instanceof MetaMachine m) return tr("actor", tr(s.type.name().toLowerCase(Locale.ROOT)), name(m));
        return tr(s.type.name().toLowerCase(Locale.ROOT));
    }
    static IvJob job(MaterialSource source) {
        if (source == null || source.task == null) return null;
        var entry = MaterialJobs.source(source);
        if (entry == null || source.buffer() == null || entry.buffer.get() != source.buffer()) return null;
        var j = entry.job.get();
        if (j == null || !j.id.equals(source.task) || j.slot != source.slot || !j.recipe.id.equals(source.recipe)
                || !Objects.equals(j.producer, source.producer) || !Objects.equals(j.rule, source.rule)) return null;
        var receipt = MaterialOrders.receipt(j);
        if (receipt == null) return source.dispatch == null && source.order == null ? j : null;
        return receipt.buffer().equals(entry.identity) && receipt.order().equals(source.order)
                && receipt.plan().equals(source.plan) && receipt.dispatch().equals(source.dispatch) ? j : null;
    }
    static boolean task(ServerPlayer p, IGrid grid, AEKey key, MaterialJobs.Entry entry, MetaMachine filter,
                        UUID order, UUID plan, UUID dispatch, List<Fact> rows) {
        var j = entry.job.get();
        var b = entry.buffer.get();
        if (j == null || b == null || j.done() || entry.grid(j) != grid) return false;
        var receipt = MaterialOrders.receipt(j);
        if (order != null && (receipt == null || !order.equals(receipt.order()) || !Objects.equals(plan, receipt.plan()))
                || dispatch != null && (receipt == null || !dispatch.equals(receipt.dispatch()))) return true;
        if (!MaterialOrders.visible(p, b) || !b.isVisibleInTerminal()) return false;
        var m = IvBuffers.controller(b);
        if (filter != null && m != filter) return false;
        if (m == null || !ParallelTrace.valid(p, m, b, j, grid)) {
            if (!j.cancelled || !IvBuffers.jobs(b).contains(j) || order != null) return false;
            // A broken controller may still return the buffer's stock. Do not invent a machine.
            var source = entry.evidence(b, j);
            add(rows, "refund_due", tr("provider"), j.refunds.getOrDefault(key, 0L), source, tr("confirmed"));
            pending(j, key, rows, tr("provider"), source, tr("confirmed"));
            return false;
        }
        var source = entry.evidence(m, j);
        var label = name(m);
        var proof = tr("task_proof", j.recipe.id.toString(), j.id.toString(), j.slot + 1);
        int initial = rows.size();
        long held = j.inventory.getOrDefault(key, 0L);
        if (held > 0) {
            boolean fixed = entry.fixed.computeIfAbsent(key, k -> ProductionRoutes.fixedOnly(j.recipe, k));
            add(rows, fixed ? "fixed" : "ready", label, held, source, proof);
        }
        add(rows, "condition", label, j.virtual.getOrDefault(key, 0L), source, proof);
        add(rows, "refund_due", label, j.refunds.getOrDefault(key, 0L), source, proof);
        pending(j, key, rows, label, source, proof);
        if (initial == rows.size()) {
            long paid = entry.paid.getOrDefault(key, 0L);
            if (paid > 0) add(rows, "paid", label, paid, source, proof);
            else if (receipt != null && key.equals(receipt.output())) rows.add(new Fact("task", label, null, source, proof));
        }
        if (filter != null) {
            // Expose separate flow facts on the explicitly expanded API page only.
            if (rows.stream().noneMatch(f -> f.role.equals("paid")))
                add(rows, "paid", label, entry.paid.getOrDefault(key, 0L), source, proof);
            if (entry.batch > 0) add(rows, "last_paid", label, entry.lastPaid.getOrDefault(key, 0L), source, proof);
            add(rows, "accepted", label, entry.accepted.getOrDefault(key, 0L), source, tr("input_hint"));
        }
        return true;
    }
    private static void pending(IvJob j, AEKey key, List<Fact> rows, Component label, MaterialSource source, Component proof) {
        long product = j.pendingProduct(key);
        add(rows, "product_due", label, product, source, proof);
        add(rows, "leftover_due", label, j.pending.getOrDefault(key, 0L) - product, source, proof);
    }
    private static void add(List<Fact> rows, String kind, Component name, long n, MaterialSource source, Component proof) {
        if (n > 0) rows.add(new Fact(kind, name, BigInteger.valueOf(n), source, proof));
    }
    static Inventory collect(ServerPlayer p, IGrid grid, AEKey key, UUID order, UUID plan, UUID dispatch, UUID task,
                             long after, long until) {
        var rows = new ArrayList<Fact>();
        var cpu = after == 0 ? MaterialOrders.inspect(p, grid, key, order, plan, until)
                : new MaterialOrders.Snapshot(List.of(), List.of(), true);
        boolean partial = cpu.partial() || MaterialJobs.incomplete;
        for (var c : cpu.cpus()) {
            var proof = tr("cpu_proof", c.product().getDisplayName(), c.source().order.toString());
            add(rows, "held", c.name(), c.stored(), c.source(), proof);
            add(rows, "waiting", c.name(), c.waiting(), c.source(), proof);
            add(rows, "planned", c.name(), c.pending(), c.source(), proof);
            if (c.stored() == 0 && c.waiting() == 0 && c.pending() <= 0 && c.product().equals(key))
                rows.add(new Fact("order", c.name(), null, c.source(), proof));
        }
        int visited = 0;
        long last = after, next = 0;
        var direct = task == null ? null : MaterialJobs.selected(task, dispatch, null);
        var candidates = task == null ? MaterialJobs.forKey(key, after)
                : direct != null && direct.keys.contains(key) ? List.of(direct) : List.<MaterialJobs.Entry>of();
        if (task != null && direct == null) partial = true;
        for (var entry : candidates) {
            if (visited >= 96 || visited > 0 && (rows.size() >= 80 || (visited & 7) == 0 && System.nanoTime() >= until)) {
                partial = true;
                next = last;
                break;
            }
            visited++;
            last = entry.index;
            var buffer = entry.buffer.get();
            if (buffer != null && buffer.getGrid() != grid) continue;
            if (!task(p, grid, key, entry, null, order, plan, dispatch, rows)) partial = true;
        }
        for (var push : cpu.providers()) {
            if (task != null || dispatch != null && !dispatch.equals(push.source().dispatch)) continue;
            rows.add(new Fact(push.uncertain() ? "transit" : "provider", push.name(),
                    push.uncertain() || push.amount().signum() == 0 ? null : push.amount(), push.source(), tr("provider_hint")));
        }
        return new Inventory(List.copyOf(rows), partial, next);
    }
}
