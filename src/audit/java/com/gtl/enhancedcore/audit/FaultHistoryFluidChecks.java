package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.clickOp;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;
import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEFluidKey;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvCancellation;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;

/** Reuse 02's two genuine cryo routes. Throttle only the mounted storage in this scratch world. */
final class FaultHistoryFluidChecks {
    static final boolean RUNNING = RUN.startsWith("fieldfaultfluid");
    static AEKey fluid;
    static long accepted, room, before, held, event;
    static int uiTick;
    static volatile int ui;
    static IvJob mixer, refinery;

    static void build(ServerPlayer p) {
        if (!RUNNING && !FaultHistoryDeliveryChecks.RUNNING) return;
        try {
            ParallelCheckFuelChecks.buildNative(p);
            ParallelCheckFuelChecks.wireless(p);
            FaultHistoryDeliveryChecks.connect(p);
        } catch (Exception e) {throw new IllegalStateException(e);}
    }
    // Called by the local MEStorage implementation, not by the history observer.
    static long limit(AEKey key, long offered, Actionable mode) {
        if (fluid==null || !key.equals(fluid)) return offered;
        long actual=Math.min(room,offered);
        if (mode==Actionable.MODULATE) {
            room-=actual;
            accepted+=actual;
        }
        return actual;
    }
    static DiagnosticQuery local(ServerPlayer p) {
        return new DiagnosticQuery(p,DiagnosticQuery.Source.METER,53,2,null,0,null,null,null,machines[0],null,0,null,0,0);
    }
    static DiagnosticQuery query(ServerPlayer p,int endpoint,int origin) {
        var binding=MaterialOrders.receipt(origin==0?mixer:refinery);
        var grid=buffers[endpoint].getGrid();
        return new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,53,2,grid,MaterialTraceAccess.generation(grid),
                binding.order(),binding.plan(),binding.dispatch(),machines[endpoint],(endpoint==0?mixer:refinery).id,
                0,binding.output(),0,0);
    }
    static void server(ServerPlayer p,ICraftingService service,IActionSource src) throws Exception {
        if (ticks>1350) throw new AssertionError("fluid timeout "+step+" ui="+ui);
        if (step<8) { ParallelCheckFuelChecks.server(p,service,src); return; }
        for (int i=0;i<2;i++) charge(i,true);
        if (step==8 && ticks-since>=60) {
            mixer=ParallelCheckFuelChecks.pair.getFirst();
            refinery=IvBuffers.jobs(buffers[1]).getFirst();
            var a=MaterialOrders.receipt(mixer);
            var b=MaterialOrders.receipt(refinery);
            require(a!=null && b!=null && !a.order().equals(b.order()) && a.output().equals(b.output())
                    && mixer.recipe.id.equals(ParallelCheckFuelChecks.recipes[0].id)
                    && refinery.recipe.id.equals(ParallelCheckFuelChecks.recipes[1].id), "dual cryo");
            record("fluid dual mixer="+a+" task="+mixer.id+" refinery="+b+" task="+refinery.id);
            require(!mixer.active() && !refinery.active(),"not yet paid");
            fluid=mixer.inventory.keySet().stream().filter(k->k instanceof AEFluidKey &&
                    k.getId().getPath().equals("explosivehydrazine")).findFirst().orElseThrow();
            held=mixer.inventory.get(fluid);
            before=stock.getOrDefault(fluid,0L);
            room=48_000;
            require(held==256_000 && mixer.totalOperations==256, "real mixer dispatch");
            machines[1].setWorkingEnabled(true);
            IvCancellation.cancel(buffers[0],mixer.slot);
            record("fluid progress held="+held+" accepted="+accepted+" refunds="+mixer.refunds);
            require(mixer.cancelled && accepted==48_000 && mixer.refunds.get(fluid)==held-accepted
                    && FaultHistoryAccess.latest(local(p),true)==null,"partial receipt alone");
            approach(p);
            ParallelCheckFuelChecks.equip(p);
            since=ticks; step++;
        } else if(step==9 && ticks-since>=48) {
            var q=local(p);
            var evidence=FaultHistoryAccess.latest(q,true);
            require(evidence!=null && evidence.reason().equals("REFUND"),"zero acceptance confirmed");
            event=evidence.id();
            var branch=FaultHistoryAccess.summary(query(p,0,0));
            var peer=FaultHistoryAccess.summary(query(p,1,1));
            record("fluid stopped key="+fluid+" held="+held+" actual="+accepted+" waiting="+mixer.refunds
                    +" scoped="+(branch==null?"unknown":branch.reason())+" peer="+(peer==null?"none":peer.reason())
                    +" evidence="+FaultHistoryAccess.detail(q,event).stream().map(t->t.getString()).toList());
            require(mixer.refunds.size()==1 && mixer.refunds.get(fluid)==208_000 && accepted==48_000
                    && stock.getOrDefault(fluid,0L)-before==accepted && (refinery.elapsed>0 || refinery.completedOperations>0),
                    "actual remaining, other advanced");
            require(branch!=null && branch.id()==event && (peer==null || !peer.reason().equals("REFUND"))
                    && FaultHistoryAccess.summary(query(p,0,1))==null && FaultHistoryAccess.summary(query(p,1,0))==null,
                    "same output, independent orders");
            use(p,true);
            step++; since=ticks; ui=1;
        } else if (step==10 && ui==2) {
            room=held-accepted;
            IvCancellation.returnStock(buffers[0]);
            since=ticks;step++;
        } else if (step==11 && ticks-since>=30 && ui==3) {
            var q=local(p);
            var prior=FaultHistoryAccess.latest(q,false);
            record("fluid resolution accepted="+accepted+" returned="+(stock.getOrDefault(fluid,0L)-before)
                    +" other="+refinery.id+" progress="+refinery.elapsed+" "+FaultHistoryAccess.detail(q,event)
                    .stream().map(t->t.getString()).toList());
            require(accepted==held && stock.getOrDefault(fluid,0L)-before==held && room==0 && mixer.done()
                    && mixer.refunds.isEmpty() && prior!=null && prior.id()==event && FaultHistoryAccess.latest(q,true)==null
                    && (refinery.elapsed>0 || refinery.completedOperations>0),"exact fluid refund");
            record("PASS real 256000 mB refund, 48000 mB progress and 208000 mB hold, peer advanced, no duplicate acceptance");
            done=true;
        }
    }
    static void client(Minecraft mc) {
        if (ui<1 || !(mc.screen instanceof ProductionScreen)) return;
        int n=++uiTick;
        if(n==3) {
            mc.options.guiScale().set(2);
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),960,600);
            GLFW.glfwPollEvents();mc.resizeDisplay();
        }
        if (n==15) {mouse(mc,14,8);press(mc,180,15);}
        if (n==36) {capture(mc,"fluid-list");clickOp(mc,RANK);}
        if (n==74) clickOp(mc,FILTER);
        if (n==113) {
            var page = capture(mc,"fluid-rank");
            require(page!=null && page.getBoolean("filter") && page.getList("rows",10).size()==1
                    && page.toString().contains("fault_history.task_only")
                    && page.toString().contains("fault_history.reason.refund"),"one task, no whole-machine incident");
            record("PASS task-only refused refund visible while paused and excluded from downtime");
            clickOp(mc,SELECT);
        }
        if (n==134) clickOp(mc,SELECT);
        if (n==158) {
            var view=capture(mc,"fluid-active");
            require(view!=null && view.getBoolean("active") && view.toString().contains("208000")
                    && view.toString().contains("mB"),"real numeric fluid page");
        }
        if (n==162) clickOp(mc,MORE);
        if (n==182) capture(mc,"fluid-history");
        if (n==186) clickOp(mc,BACK);
        if (n==208) ui=2;
        if (n==258) {
            var view=capture(mc,"fluid-restored");
            require(view!=null && !view.getBoolean("active") && view.getString("tab").equals("DETAIL"),"live refresh");
            ui=3;
        }
    }
}
