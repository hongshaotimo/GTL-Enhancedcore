package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.tr;

/** Call on the server thread with the verified task and full AEKey. No ambient or nearest-grid fallback. */
public final class MaterialTraceAccess {
    private MaterialTraceAccess() {}
    public record Summary(Component text, String reason, long atMillis, UUID task, long batch) {}
    public record Page(List<Component> rows, int next, long revision, boolean partial) {}
    public static long generation(IGrid grid) { return MaterialTracker.generation(grid); }
    public static boolean open(ServerPlayer viewer, IGrid grid, AEKey key) {
        return MaterialSessions.external(viewer, grid, key, null, null);
    }
    public static boolean openOrder(ServerPlayer viewer, IGrid grid, UUID order, UUID plan, AEKey key) {
        return order != null && plan != null && MaterialOrders.live(grid, order, plan)
                && MaterialSessions.external(viewer, grid, key, order, plan);
    }
    private static List<MaterialFacts.Fact> checked(DiagnosticQuery q) {
        if (q == null || q.viewer() == null || !q.viewer().server.isSameThread() || q.key() == null || q.grid() == null
                || !q.viewer().isAlive() || q.viewer().isRemoved() || q.viewer().isSpectator()
                || q.session() <= 0 || q.revision() < 0 || q.batch() < 0 || q.fromMillis() < 0 || q.toMillis() < 0
                || q.toMillis() > 0 && q.fromMillis() > q.toMillis() || q.fromMillis() > MaterialTracker.now()
                || q.source() == null || q.generation() <= 0 || (q.order() == null) != (q.plan() == null)
                || q.order() == null && (q.dispatch() != null || q.source() == DiagnosticQuery.Source.ORDER)
                || q.generation() != generation(q.grid()) || q.machine() == null || q.task() == null) return List.of();
        var entry = MaterialJobs.selected(q.task(), q.dispatch(), q.machine());
        if (entry == null || q.batch() != 0 && q.batch() != entry.batch) return List.of();
        var result = new ArrayList<MaterialFacts.Fact>();
        MaterialFacts.task(q.viewer(), q.grid(), q.key(), entry, q.machine(), q.order(), q.plan(), q.dispatch(), result);
        return result;
    }
    public static Summary summary(DiagnosticQuery q) {
        var list = checked(q);
        if (list.isEmpty()) return null;
        var f = list.getFirst();
        return new Summary(f.title(q.key()), f.role(), MaterialTracker.now(), f.source().task, f.source().batch);
    }
    public static Page page(DiagnosticQuery q, int cursor, int limit) {
        var rows = checked(q);
        if (cursor < 0 || cursor >= rows.size() || limit < 1) return new Page(List.of(), -1, q == null ? 0 : q.revision(), rows.isEmpty());
        int end = Math.min(rows.size(), cursor + Math.min(limit, 16));
        return new Page(rows.subList(cursor, end).stream().map(f -> f.title(q.key())).toList(),
                end < rows.size() ? end : -1, q.revision(), MaterialJobs.incomplete);
    }
}
