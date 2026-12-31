package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.performance.TerminalKit;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** A single sneak-use authorizes this snapshot only. No screen or client-side actions are involved. */
final class AutomaticHatches implements BuildDesk.Panel {
    private final BuildDesk session;
    private final TerminalLoadout favorites;
    private final DeskGeometry geometry;
    private final DeskGeometry.Cursor scan;
    private final HatchPlan plan;
    private final TerminalKit kit;
    private HatchWork work;
    private boolean rechecking, placing;
    private int lastProgress = -1;

    AutomaticHatches(BuildDesk session, IMultiController controller, AutoBuildSetting setting, TerminalLoadout favorites) {
        this.session = session;
        this.favorites = favorites;
        geometry = new DeskGeometry(controller,setting.getRepeatCount(),null,setting.isFlipped());
        scan = geometry.new Cursor();
        plan = new HatchPlan(session.player,geometry,setting);
        kit = new TerminalKit(session.player,geometry.access,setting);
    }

    @Override public DeskPage view() { return null; }

    @Override public boolean valid() {
        return session.player.distanceToSqr(geometry.origin.getCenter()) <= 64
                && DeskAccess.same(session.player,geometry.controller) && (placing || geometry.same());
    }

    @Override public void tick() {
        if (!valid()) { session.fail("stale"); return; }
        if (work == null) {
            if (!scan.step(plan::scan)) return;
            if (plan.obstacle != null) { session.finish(plan.obstacle); return; }
            favorites.fit(plan,kit);
            if (plan.error != null) { session.finish(plan.error); return; }
            if (plan.changeCount() == 0) { session.fail("auto_unchanged"); return; }
            if (!resolveNetwork()) return;
            work = new HatchWork(plan,kit,false);
        }
        if (!placing) {
            if (!work.check()) return;
            if (!work.verified) { session.finish(work.problem); return; }
            if (!rechecking) {
                // Recheck permissions, structure, stock and actual network grants before committing.
                rechecking = true;
                work = new HatchWork(plan,kit,true);
                return;
            }
            placing = true;
        }
        int before = work.paid;
        if (work.tick(true)) {
            if (work.problem != null) session.finish(work.problem);
            else {
                var summary = tr("auto_finished",work.paid-work.ports,work.ports,
                        tr(work.formed && work.matched ? "auto_formed" : "auto_unformed"));
                if (work.adaptive>0) summary.append(tr("auto_net",work.online,work.adaptive,work.effective));
                if (work.warnings>0) summary.append(tr("auto_warning",work.warnings));
                session.finish(summary);
            }
            return;
        }
        if (work.paid > before) session.committed();
        int progress = 10 * work.paid / work.work.size();
        if (progress != lastProgress && progress < 10 && work.work.size() > 512) {
            lastProgress = progress;
            session.player.displayClientMessage(tr("auto_building",progress*10),true);
        }
    }

    private boolean resolveNetwork() {
        var sticks = AdaptivePlacement.sticks(session.player);
        for (var e : plan.wanted.entrySet()) {
            var block = e.getKey();
            int slot = AdaptivePlacement.slot(block);
            if (slot < 0 || e.getValue() <= plan.held.getOrDefault(block,0)) continue;
            var key = AdaptivePlacement.remembered(session.player,slot);
            if (key==null) {
                if (AdaptivePlacement.hasPreference(session.player,slot)) {
                    session.fail("network_changed");
                    return false;
                }
                // No preference yet: preserve the original single-flash automatic behaviour.
                if (sticks.size() != 1) {
                    session.fail(sticks.isEmpty() ? "auto_flash" : "auto_ambiguous",block.getName());
                    return false;
                }
                key=sticks.keySet().iterator().next();
            }
            var grant = AdaptivePlacement.check(session.player,slot,key);
            if (grant == null || !grant.online()) {
                session.finish(grant == null ? tr("network_changed") : grant.label(slot));
                return false;
            }
            plan.bindings.put(block,key);
        }
        return true;
    }
}
