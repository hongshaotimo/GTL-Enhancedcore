package com.gtl.enhancedcore.common.builder;

import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.common.builddesk.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

import java.util.*;
import java.util.concurrent.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

/** AE simulation futures are polled on the server, with fresh live quotes before each real submission. */
final class RestockPanel implements BuildDesk.Panel {
    private enum Phase { COUNT, LIST, PLAN, REVIEW, RECHECK, HISTORY, START }
    private final BuildDesk s;
    private final BuilderBlockEntity builder;
    private BuilderPlan target;
    private final BuilderSupply source;
    private final String project;
    private final Component label;
    private final boolean creative;
    private final Set<AEItemKey> selected=new LinkedHashSet<>();
    private final Map<AEItemKey,ICraftingPlan> plans=new LinkedHashMap<>();
    private final Map<AEItemKey,String> results=new HashMap<>();
    private final Queue<AEItemKey> queue=new ArrayDeque<>();
    private Future<ICraftingPlan> future;
    private BuilderPlan current;
    private Phase phase=Phase.COUNT;
    private String message;
    private boolean auto, release;
    private int progress;

    private record Line(AEItemKey item,int need,int stock,long pending,long missing,String state) {
        boolean canOrder() { return state.equals("pattern") && missing>0; }
    }

    RestockPanel(BuildDesk s,BuilderBlockEntity builder,BuilderPlan plan) {
        this.s=s; this.builder=builder; this.target=plan;
        source=BuilderSupply.select(builder,s.player);
        project=RestockOrders.project(plan);
        creative=s.player.isCreative();
        auto=builder.auto();
        var line=builder.sourceLine(s.player);
        if (!creative && source.kind()==BuilderSupply.Kind.ME && source instanceof BuilderSupply.Network n) {
            // A controllerless grid has no shared name. Keep the local connection point visible.
            var wired=line.copy();
            n.grid().getActiveMachines(appeng.blockentity.networking.ControllerBlockEntity.class).stream()
                    .filter(c->c.getLevel()==s.level && c.hasCustomName() && DeskAccess.allowed(s.player,c.getBlockPos(),false))
                    .min(Comparator.comparing(c->c.getBlockPos())).ifPresent(c->
                            wired.append("  "+net.minecraft.util.StringUtil.truncateStringIfNecessary(net.minecraft.SharedConstants.filterText(c.getCustomName().getString()),64,true)));
            label=wired.append("  "+builder.getBlockPos().toShortString());
        } else label=line;
        current=new BuilderPlan(s.level,target.controller);
    }

    @Override public boolean valid() {
        return builder.usable(s.player) && s.player.distanceToSqr(builder.getBlockPos().getCenter())<=64
                && builder.selected(target) && target.stillCurrent(s.player) && creative==s.player.isCreative();
    }
    private boolean live() { return RestockWatch.same(source,BuilderSupply.select(builder,s.player)); }
    private Map<AEItemKey,Line> rows() {
        var waiting=builder.orders.reconcile(source,project);
        var result=new LinkedHashMap<AEItemKey,Line>();
        builder.outstanding(current).forEach((item,needed)->{
            int available=creative ? needed:source.extract(item,needed,true);
            var key=item;
            var balance=waiting.getOrDefault(key,new RestockOrders.Balance(0,false));
            long deficit=Math.max(0L,(long)needed-available-balance.waiting());
            String state=creative?"creative":balance.uncertain()?"audit_orders":
                    source instanceof BuilderSupply.Network n ? n.grid().getCraftingService().isCraftable(key)?"pattern":"no_pattern":
                    source.kind()==BuilderSupply.Kind.CONTAINER?"container":"offline";
            result.put(item,new Line(item,needed,available,balance.waiting(),deficit,state));
        });
        return result;
    }

    private void recount(Phase action) {
        current=new BuilderPlan(s.level,target.controller);
        phase=action; progress=0;
    }
    private void simulate() {
        if (!(source instanceof BuilderSupply.Network) || creative || !live()) { message="source_changed";return; }
        plans.clear();results.clear();queue.clear();
        for (var row:rows().values()) if (row.canOrder() && selected.contains(row.item)) queue.add(row.item);
        phase=Phase.PLAN;message=null;
    }

    private void poll(BuilderSupply.Network n) {
        if (queue.isEmpty()) {phase=Phase.REVIEW;s.refresh();return;}
        AEItemKey item=queue.element();
        var key=item;
        try {
            if (future==null) {
                var line=rows().get(item);
                if (line==null || !line.canOrder()) {queue.remove();return;}
                future=n.grid().getCraftingService().beginCraftingCalculation(s.level,new ICraftingSimulationRequester() {
                    @Override public IActionSource getActionSource() { return n.actor(); }
                    @Override public IGridNode getGridNode() { return n.node(); }
                },key,line.missing,CalculationStrategy.REPORT_MISSING_ITEMS);
                return;
            }
            if (!future.isDone()) return;
            var plan=future.get();
            if (plan==null || plan.simulation() || !plan.missingItems().isEmpty()) results.put(item,"ingredients");
            else if (!plan.finalOutput().what().equals(key) || plan.finalOutput().amount()!=rows().get(item).missing)
                results.put(item,"stock_changed");
            else plans.put(item,plan);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();results.put(item,"offline");
        } catch (ExecutionException | RuntimeException e) {
            results.put(item,live()?"planning_failed":"offline");
        }
        future=null;queue.remove();s.refresh();
    }

    private void submit() {
        if (!(source instanceof BuilderSupply.Network n) || creative || !live()) {s.fail("offline");return;}
        for (var e:plans.entrySet()) {
            if (!live() || !valid()) {s.fail("offline");return;}
            var line=rows().get(e.getKey());
            var job=e.getValue();
            if (line==null || !line.canOrder() || line.missing!=job.finalOutput().amount()) results.put(e.getKey(),"stock_changed");
            else results.put(e.getKey(),builder.orders.submit(n,job,project,label));
        }
        plans.clear();selected.clear();
        builder.watch(s.player,auto);
        phase=Phase.LIST;message="review_orders";
    }

    @Override public void tick() {
        if (builder.runningRestocked()) { s.finish(tr("auto_started")); return; }
        if (!valid()) { s.fail("stale");return; }
        if (!live()) { builder.disarm(true);s.fail("offline");return; }
        if (auto && !builder.auto()) { auto=false; message="plan_review"; }
        if (phase==Phase.PLAN) {poll((BuilderSupply.Network)source);return;}
        if (phase==Phase.LIST) {
            if (s.level.getGameTime()%60==0) s.refresh();
            return;
        }
        if (phase!=Phase.COUNT && phase!=Phase.RECHECK && phase!=Phase.START) return;
        if (!current.tick()) {
            if (progress/10!=current.progress()/10) {progress=current.progress();s.refresh();}
            return;
        }
        if (!current.equivalent(target)) {
            builder.refreshPlan(current,s.player);
            target=current;
            phase=Phase.LIST; message="plan_review"; auto=false;
            plans.clear(); results.clear(); selected.clear();
        } else if (phase==Phase.COUNT) {
            phase=Phase.LIST;
            if (!creative && source.kind()!=BuilderSupply.Kind.NONE && !auto &&
                    !BuilderRun.missing(source,builder.outstanding(current)).isEmpty()) builder.watch(s.player,false);
        } else if (phase==Phase.START) {
            if (!creative && !BuilderRun.missing(source,builder.outstanding(current)).isEmpty()) {message="stock_changed";phase=Phase.LIST;}
            else { builder.ready(current,s.player); s.finish(tr("continue"));return; }
        } else submit();
        s.refresh();
    }

    @Override public void closed() { if (future!=null) future.cancel(false); }

    @Override public DeskPage view() {
        var v=new DeskPage("restock",label.copy().append("  ·  ").append(RestockOrders.projectLabel(project)));
        if (source instanceof BuilderSupply.Network && !creative) v.me();
        if (phase==Phase.HISTORY) {
            builder.orders.rows(v,release);
            v.note(release?"release_warn":"no_cancel");
            v.button("back",()->{release=false;phase=Phase.LIST;});
            v.button("audit",()->release=!release);
            return v;
        }
        if (phase!=Phase.LIST && phase!=Phase.REVIEW) {
            v.text("note",phase==Phase.PLAN?tr("planning",queue.size()):tr("checking",progress));
            return v;
        }
        var lines=rows();
        boolean ready=true, any=false;
        for (var line:lines.values()) {
            AEItemKey item=line.item;
            if (line.stock<line.need) ready=false;
            if (line.canOrder()) any=true;
            var reason=line.state.equals("audit_orders")?line.state:results.getOrDefault(item,line.state);
            if (reason.equals("submitted") && line.pending==0) reason=line.state;
            var row=v.row(item.getItem() instanceof BlockItem b?b.getBlock():null,
                    new BuilderWire.Need(item,line.need).label().copy().append("  ").append(tr(reason)),
                    tr("gap",line.need,line.stock,line.pending,line.missing),selected.contains(item),
                    phase!=Phase.LIST || !line.canOrder()?null:()->{if(!selected.add(item))selected.remove(item);});
            if (phase==Phase.REVIEW && plans.containsKey(item)) {
                var job=plans.get(item);
                row.putString("detail",Component.Serializer.toJson(
                        tr("quote",job.finalOutput().amount(),job.bytes()).append("  ")
                            .append(tr("gap",line.need,line.stock,line.pending,line.missing))));
            }
        }
        if (phase==Phase.REVIEW) {
            if (plans.isEmpty()) v.note("order_empty");
            else v.note("order_hint",label,plans.size());
            v.button("back",()->{plans.clear();phase=Phase.LIST;});
            v.primary("order",plans.isEmpty()?null:()->recount(Phase.RECHECK));
            return v;
        }
        v.note(creative?"creative":ready && !auto?"ready_now":message!=null?message:auto?"auto_hint":"manual_hint");
        boolean same=current.size()>0 && current.equivalent(target);
        v.button("select_all",!any || !same?null:()->{
            selected.clear();
            for (var line:lines.values()) if (line.canOrder()) selected.add(line.item);
        });
        v.button("history",!builder.orders.any()?null:()->phase=Phase.HISTORY);
        v.button(auto?"auto_on":"auto_off",creative || !same || source.kind()==BuilderSupply.Kind.NONE?null:()->{
            auto=!auto;builder.watch(s.player,auto);message=null;
        });
        if (ready) v.primary("continue",!same?null:()->recount(Phase.START));
        else v.primary("plan",selected.isEmpty() || !same?null:this::simulate);
        v.button("stop_watch",()->{builder.disarm(true);auto=false;message="no_cancel";});
        return v;
    }
}
