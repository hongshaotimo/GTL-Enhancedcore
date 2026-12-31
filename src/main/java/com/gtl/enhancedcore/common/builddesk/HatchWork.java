package com.gtl.enhancedcore.common.builddesk;

import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;
import net.minecraft.world.item.BlockItem;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.performance.TerminalKit;
import com.gtl.enhancedcore.common.util.BlockReplacementTransaction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.api.pattern.PatternRetryController;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** Check the complete proposal twice, once for the quotation and again at confirmation.
 * Paid entries never re-enter the work queue, including the committed-with-warning case. */
final class HatchWork {
    final HatchPlan plan;
    final DeskGeometry geo;
    final TerminalKit kit;
    final List<HatchPlan.Change> work;
    final Map<Block,int[]> connections=new LinkedHashMap<>();
    final Map<AEItemKey,Integer> missing=new LinkedHashMap<>();
    private final DeskGeometry.Cursor cursor;
    private final DeskGeometry.Probe probe;
    private final boolean confirmed;
    int paid, ports, warnings, online, effective, adaptive;
    Component problem;
    boolean verified;
    int countdown=-1;
    boolean formed, matched;

    HatchWork(HatchPlan plan,TerminalKit kit,boolean confirm) {
        this.plan=plan; this.geo=plan.geo; this.kit=kit; this.confirmed=confirm;
        cursor=geo.new Cursor();
        probe=geo.new Probe(at->{
            var change=plan.changeAt(at);
            return change==null?null:change.after();
        });
        work=plan.work();
        if (plan.error!=null) problem=plan.error;
        else if (!kit.current()) problem=tr("source_changed");
        else if (DeskAccess.busy(plan.player,geo.controller)) problem=tr("busy");
        else if (!geo.same() || !DeskAccess.allowed(plan.player,geo.origin,true)) problem=tr("stale");
        if (problem!=null) return;
        for (var e:plan.cost.entrySet()) {
            var key=e.getKey();
            Block b=((BlockItem)key.getItem()).getBlock();
            int n=e.getValue();
            int lack=n-kit.count(key.toStack(),n);
            if (lack>0) missing.put(key,lack);
            if (problem!=null) continue;
            int slot=AdaptivePlacement.slot(b);
            if (slot<0) continue;
            var grant=AdaptivePlacement.check(plan.player,slot,plan.bindings.get(b));
            if (grant==null) {
                if (confirm) { problem=tr("network_changed"); continue; }
                var sticks=AdaptivePlacement.sticks(plan.player);
                problem=tr(sticks.isEmpty()?"no_flash":sticks.size()>1?"many_flash":"choose_flash",b.getName()); continue;
            }
            if (!grant.permitted()) { problem=grant.label(slot); continue; }
            if (confirm && !grant.unchanged(plan.checked.get(b))) { problem=tr("network_changed"); continue; }
            if (!confirm) plan.checked.put(b,grant);
        }
        if (problem==null && !missing.isEmpty()) {
            var first=missing.entrySet().iterator().next();
            problem=tr("short",first.getKey().getDisplayName(),first.getValue());
        }
    }

    private boolean verify(int slice,BlockPos local,BlockPos pos,TraceabilityPredicate predicate) {
        var change=plan.changeAt(pos);
        if (!DeskAccess.ready(geo.level,pos)) problem=tr("unloaded",pos.toShortString());
        else if (!pos.equals(geo.origin) && !plan.unchanged(pos,geo.level.getBlockState(pos))) problem=tr("changed",pos.toShortString());
        else if (change!=null && (geo.shared(pos) || !DeskAccess.allowed(plan.player,pos,true))) problem=tr("protected",pos.toShortString());
        else if (change!=null && !geo.level.isUnobstructed(change.after(),pos,
                net.minecraft.world.phys.shapes.CollisionContext.empty())) problem=tr("collision",pos.toShortString());
        else if (!probe.match(slice,pos,predicate,change==null?null:change.after())) problem=tr("rule",pos.toShortString());
        return problem==null;
    }

    int progress() { return cursor.progress(); }
    boolean check() {
        if (problem!=null) return true;
        if (!cursor.step(this::verify)) return false;
        if (problem==null && probe.finish()!=null) problem=tr(probe.problem,probe.first.toShortString());
        var absent=geo.firstUnloaded();
        if (absent!=null) problem=tr("unloaded",absent.toShortString());
        verified=problem==null;
        return true;
    }

    boolean tick() { return tick(false); }

    boolean tick(boolean automatic) {
        if (!confirmed || !verified || problem!=null) return true;
        var absent=geo.firstUnloaded();
        if (absent!=null) { problem=tr("unloaded",absent.toShortString()); return true; }
        if (countdown>=0) {
            if (--countdown>0) return false;
            inspect();
            return true;
        }
        if (!kit.current() || !geo.same() || !DeskAccess.allowed(plan.player,geo.origin,true)) problem=tr("stale");
        else if (DeskAccess.busy(plan.player,geo.controller)) problem=tr("busy");
        if (problem!=null) return true;
        long stop=System.nanoTime()+3_000_000;
        // Keep the same time budget. Only empty body sites on very large creative builds can use the extra batch.
        boolean bulk = automatic && plan.player.isCreative() && work.size()>32768;
        for (int n=0;n<(bulk?128:32) && paid<work.size();n++) {
            var change=work.get(paid);
            if (n>=32 && (change.port() || !change.before().isAir())) break;
            if (!commit(change)) {
                if (problem==null) problem=tr("stopped",change.pos().toShortString(),paid);
                inspect();
                return true;
            }
            if (System.nanoTime()>stop) break;
        }
        if (paid==work.size()) {
            if (geo.controller instanceof PatternRetryController retry) retry.gtlcore$onStructureBlockChanged(false);
            countdown=30;
        }
        return false;
    }

    private boolean commit(HatchPlan.Change move) {
        var pos=move.pos();
        var level=geo.level;
        var p=plan.player;
        if (!DeskAccess.ready(level,pos) || level.getBlockState(pos)!=move.before() || geo.shared(pos)
                || !DeskAccess.breakable(p,pos) || level.getBlockState(pos)!=move.before()) return false;
        var next=move.after();
        var b=next.getBlock();
        var item=LampPlacement.returnedStack(next);
        int slot=AdaptivePlacement.slot(b);
        var grant=plan.checked.get(b);
        var res=BlockReplacementTransaction.place(level,p,pos,next,()->{
            if (!next.canSurvive(level,pos) || !level.isUnobstructed(next,pos,net.minecraft.world.phys.shapes.CollisionContext.empty())
                    || !level.setBlock(pos,next,3)) return false;
            if (!AdaptivePlacement.place(p,slot,grant,()->b.setPlacedBy(level,pos,next,p,item.copy()))) {
                problem=tr("network_changed"); return false;
            }
            if (move.port()) {
                var machine=MetaMachine.getMachine(level,pos);
                if (!(machine instanceof IMultiPart)) return false;
                if (machine.hasFrontFacing()) {
                    if (machine.getFrontFacing()!=move.facing()) {
                        if (!machine.isFacingValid(move.facing())) { problem=tr("face",pos.toShortString()); return false; }
                        machine.setFrontFacing(move.facing());
                    }
                    if (machine.getFrontFacing()!=move.facing()) return false;
                }
                if (!AdaptivePlacement.bound(machine,slot,grant,false)) {
                    problem=tr("binding_failed",pos.toShortString()); return false;
                }
            }
            return true;
        },at->pos.equals(at) && DeskAccess.allowed(p,at,true),
                ()->DeskAccess.same(p,geo.controller) && DeskAccess.allowed(p,geo.origin,true) && !geo.shared(pos)
                        && (slot<0 || grant.unchanged(AdaptivePlacement.check(p,slot,grant.key()))
                        && AdaptivePlacement.bound(MetaMachine.getMachine(level,pos),slot,grant,false)) && kit.pay(item),
                (reason,at)->{
                    if (problem==null) problem=tr("place_failed",at.toShortString(),paid,
                            tr("place_"+reason.name().toLowerCase(Locale.ROOT)));
                });
        if (res!=BlockReplacementTransaction.Result.PLACED && res!=BlockReplacementTransaction.Result.PLACED_WITH_WARNING) return false;
        paid++;
        if (move.port()) ports++;
        if (res==BlockReplacementTransaction.Result.PLACED_WITH_WARNING) warnings++;
        if (!move.before().isAir()) kit.giveBack(LampPlacement.returnedStack(move.before()));
        return level.getBlockState(pos).is(b);
    }

    private void inspect() {
        if (geo.firstUnloaded()!=null || !DeskAccess.same(plan.player,geo.controller)) return;
        matched=geo.controller.checkPatternWithTryLock();
        formed=geo.controller.isFormed();
        for (var change:work.subList(0,paid)) {
            Block b=change.after().getBlock();
            int slot=AdaptivePlacement.slot(b);
            if (slot<0) continue;
            adaptive++;
            var tally=connections.computeIfAbsent(b,k->new int[3]);
            tally[0]++;
            if (!DeskAccess.loaded(geo.level,change.pos())) continue;
            var machine=MetaMachine.getMachine(geo.level,change.pos());
            var grant=plan.checked.get(b);
            if (!grant.online() || !grant.unchanged(AdaptivePlacement.check(plan.player,slot,grant.key()))
                    || !AdaptivePlacement.connected(machine,slot,grant)) continue;
            online++;tally[1]++;
            if (formed && matched && machine instanceof IMultiPart part && part.hasController(geo.origin)
                    && AdaptivePlacement.bound(machine,slot,grant,true)) {effective++;tally[2]++;}
        }
    }
}
