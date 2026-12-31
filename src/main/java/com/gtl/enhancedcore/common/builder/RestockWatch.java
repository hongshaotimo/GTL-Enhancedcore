package com.gtl.enhancedcore.common.builder;

import com.gtl.enhancedcore.common.builddesk.DeskAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** One in-memory consent, tied to the actual builder, actor, project, grid and plan. Never auto-submit orders. */
final class RestockWatch {
    private final BuilderBlockEntity builder;
    private final ServerPlayer player;
    private final BuilderPlan authorized;
    private final BuilderSupply supply;
    final boolean auto;
    private BuilderPlan check;
    private int position;

    RestockWatch(BuilderBlockEntity builder,ServerPlayer player,BuilderPlan plan,boolean auto) {
        this.builder=builder; this.player=player; this.authorized=plan; this.auto=auto;
        supply=BuilderSupply.select(builder,player);
    }

    static boolean same(BuilderSupply a,BuilderSupply b) {
        if (a.kind()!=b.kind()) return false;
        if (a instanceof BuilderSupply.Network n) return b instanceof BuilderSupply.Network next
                && n.grid()==next.grid() && n.node()==next.node() && n.identity().equals(next.identity());
        if (a instanceof BuilderSupply.Container c) return b instanceof BuilderSupply.Container next && next.inventory()==c.inventory();
        return true;
    }

    private void stop(String key) { builder.disarm("source_changed".equals(key)); builder.reminder(tr(key)); }

    void tick() {
        if (check==null && (player.serverLevel().getGameTime()+builder.getBlockPos().asLong())%20!=0) return;
        if (builder.ownerOnline()!=player || !builder.usable(player) || player.isCreative() || !builder.selected(authorized)
                || !authorized.stillCurrent(player) || !same(supply,BuilderSupply.select(builder,player))) { stop("source_changed");return; }
        if (check==null) {
            var pending=builder.orders.reconcile(supply,RestockOrders.project(authorized));
            if (pending.values().stream().anyMatch(RestockOrders.Balance::uncertain)) { stop("audit_orders");return; }
            if (!BuilderRun.missing(supply,builder.outstanding(authorized)).isEmpty()) return;
            check=new BuilderPlan(player.serverLevel(),authorized.controller);
        }
        if (position==0) {
            if (!check.tick()) return;
            if (!check.cleanTarget() || !authorized.equivalent(check)) {stop("plan_changed"); return;}
        }
        for (int n=0;n<2048 && position<check.size();n++,position++) {
            var at=BlockPos.of(check.packedTarget(position));
            if (!DeskAccess.allowed(player,at,true) || !player.level().isEmptyBlock(at)) {stop("plan_changed");return;}
        }
        if (position<check.size()) return;
        if (!BuilderRun.missing(supply,builder.outstanding(check)).isEmpty()) {stop("stock_changed");return;}
        if (!auto) {stop("arrived");return;}
        builder.ready(check,player);
    }
}
