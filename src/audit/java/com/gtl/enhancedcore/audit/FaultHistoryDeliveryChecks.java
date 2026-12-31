package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.clickOp;
import static com.gtl.enhancedcore.audit.FaultHistoryFluidChecks.mixer;
import static com.gtl.enhancedcore.audit.FaultHistoryFluidChecks.refinery;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.blockentity.networking.EnergyCellBlockEntity;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialView;
import com.gtl.enhancedcore.common.ordertrace.FaultTargets;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import java.math.BigInteger;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Finite-power exercise for the actual AE2 and machine code in a new private world.
 * All cable blocks here are ordinary cells. One receives only the network's idle load,
 * then one limited recharge for the first delivery. Nothing intercepts transfers,
 * edits an accepted job, forces a failure code, or draws extra grid power.
 */
final class FaultHistoryDeliveryChecks {
    static final boolean RUNNING = RUN.startsWith("fieldfaultdelivery");
    static EnergyCellBlockEntity battery;
    static boolean finite, firstOffer, refill;
    static AEKey ice, fuel;
    static long batch, incident;
    static int faultStart, firstProgress, sinceUi;
    static volatile int screen;
    static int frame;
    static void init() {
        if (RUNNING) MinecraftForge.EVENT_BUS.addListener(FaultHistoryDeliveryChecks::supply);
    }
    static void connect(ServerPlayer player) {
        if (!RUNNING) return;
        battery = (EnergyCellBlockEntity) player.serverLevel().getBlockEntity(POS.west());
        require(battery != null && battery.getAECurrentPower() == 0.0, "empty test battery");
        battery.injectAEPower(12_000, Actionable.MODULATE);
    }
    private static void supply(TickEvent.LevelTickEvent e) {
        if (done || e.phase != TickEvent.Phase.END || battery == null || !(e.level instanceof ServerLevel l)
                || l != battery.getLevel() || storage == null || storage.getGrid() == null) return;
        var network = storage.getGrid().getEnergyService();
        double idle = PowerMultiplier.CONFIG.multiply(network.getIdlePowerUsage());
        double target = Math.max(idle * 4, 12_000);
        if (finite && !refill) {
            target = idle;
            if (!firstOffer && mixer != null && mixer.completedOperations > 0 && !mixer.pending.isEmpty()) {
                firstOffer = true;
                target += PowerMultiplier.CONFIG.multiply(48_000d / fuel.getAmountPerOperation());
                record("delivery limited supply cell=" + battery.getAECurrentPower() + " network=" + network.getStoredPower()
                        + " idle=" + idle + " budget=" + (target - idle) + " per=" + fuel.getAmountPerOperation()
                        + " pending=" + mixer.pending + " online=" + network.isNetworkPowered());
            }
        }
        double diff = target - battery.getAECurrentPower();
        if (diff > 0.0) battery.injectAEPower(diff, Actionable.MODULATE);
    }

    static DiagnosticQuery scope(ServerPlayer p, AEKey key) {
        var a = MaterialOrders.receipt(mixer);
        var g = buffers[0].getGrid();
        return new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,57,3,g,MaterialTraceAccess.generation(g),
                a.order(),a.plan(),a.dispatch(),machines[0],mixer.id,batch,key,0,0);
    }
    static String text(List<net.minecraft.network.chat.Component> rows) {
        return rows.stream().map(t -> t.getString()).toList().toString();
    }
    static void inspect(ServerPlayer p, String phase) {
        var q = scope(p,fuel);
        var f = FaultHistoryAccess.summary(q);
        var s = ParallelCheckAccess.summary(q);
        var key = scope(p,ice);
        var h = MaterialOrders.inspect(p,q.grid(),ice,q.order(),q.plan(),System.nanoTime()+8_000_000);
        var output = MaterialOrders.inspect(p,q.grid(),fuel,q.order(),q.plan(),System.nanoTime()+15_000_000);
        record("delivery CPU same order="+q.order()+" output="+output.cpus().stream()
                .map(v -> v.stored()+"/"+v.waiting()+"/"+v.pending()).toList());
        if (phase.equals("recovered")) {
            require(output.cpus().size()==1 && output.cpus().getFirst().stored()==64000
                    && output.cpus().getFirst().waiting()==192000,"independent same-order CPU acknowledgement");
        }
        var material = MaterialTraceAccess.summary(key);
        record("delivery " + phase + " batch=" + batch + " job=" + mixer.id
                + " cpu=" + h.cpus().stream().map(v -> v.stored()+"/"+v.waiting()+"/"+v.pending()).toList()
                + " ice=" + mixer.inventory.getOrDefault(ice,0L) + " started=" + mixer.parallel
                + " completed=" + mixer.completedOperations + " deliveredOperations=" + mixer.deliveredOperations
                + " returned=" + FaultTargets.returned(mixer,fuel) + " pending=" + mixer.pending
                + " fault=" + (f==null ? null : f.reason()+"/"+f.id()+"/"+f.active()+"/"+f.durationMillis())
                + " parallel=" + (s==null ? null : s.text().getString())
                + " material=" + (material==null?null:material.batch()) + " iceRows="
                + text(MaterialTraceAccess.page(key,0,16).rows()) + " fuelRows="
                + text(MaterialTraceAccess.page(q,0,16).rows()));
        if (f!=null) record("delivery evidence " + text(FaultHistoryAccess.detail(q,f.id())));
        if (!phase.equals("recovered")) {
            require(material!=null && material.batch()==batch && material.task().equals(mixer.id)
                    && s!=null && s.batch()==batch && s.actual()!=null && s.actual()==64,"same batch in 01 and 02");
        }
    }
    static void server(ServerPlayer p,ICraftingService service,IActionSource src) throws Exception {
        if (ticks>6400) throw new AssertionError("delivery timeout step="+step+" ui="+screen);
        if (step<8) {ParallelCheckFuelChecks.server(p,service,src); return;}
        for (int i=0;i<2;i++) charge(i,true);
        if (step==8 && ticks-since>=60) {
            mixer=ParallelCheckFuelChecks.pair.getFirst();
            refinery=IvBuffers.jobs(buffers[1]).getFirst();
            var a=MaterialOrders.receipt(mixer);
            var b=MaterialOrders.receipt(refinery);
            record("delivery two orders " + a + " task=" + mixer.id + " peer=" + b + " task=" + refinery.id);
            require(a!=null && b!=null && !a.order().equals(b.order()) && a.output().equals(b.output())
                    && mixer.totalOperations==256 && refinery.totalOperations==16
                    && IvMachineScope.budget(machines[0])==64,"real 256 mixer x 64, peer x 16");
            ice=IvRecipeInputs.outputs(mixer.recipe.inputs).keySet().stream()
                    .filter(k->k.getId().getPath().equals("ice_shard")).findFirst().orElseThrow();
            fuel=a.output();
            require(mixer.inventory.get(ice)==4096 && !mixer.active() && mixer.completedOperations==0,"ice on site");
            machines[0].setWorkingEnabled(true);
            since=ticks;step++;
        } else if (step==9 && ticks-since==24) {
            var snapshot=ParallelCheckAccess.snapshot(machines[0],mixer.id);
            record("delivery starting snapshot="+snapshot+" t="+mixer.elapsed+"/"+mixer.duration+" EU/t="+mixer.eut
                    +" error="+mixer.error+" cell="+battery.getAECurrentPower()+" idle="
                    +storage.getGrid().getEnergyService().getIdlePowerUsage());
            require(mixer.active() && mixer.parallel==64 && mixer.inventory.get(ice)==3072 &&
                    snapshot!=null && snapshot.batch()>0,"64 real, exactly 1024 consumed");
            batch=snapshot.batch();
            inspect(p,"paid");
            finite=true;
            step++;
        } else if (step==10) {
            if (ticks%400==0) record("delivery progress " + mixer.elapsed + "/" + mixer.duration
                    + " cell=" + battery.getAECurrentPower() + " online=" + buffers[0].getMainNode().isActive()
                    + " pending=" + mixer.pending);
            if (mixer.active() && mixer.duration-mixer.elapsed<=100 && !machines[1].isWorkingEnabled()) {
                machines[1].setWorkingEnabled(true);
                approach(p);
                ParallelCheckFuelChecks.equip(p);
            }
            if (mixer.completedOperations==0) return;
            long pending=mixer.pending.getOrDefault(fuel,0L);
            if (pending==64000) return;
            var event=FaultHistoryAccess.summary(scope(p,fuel));
            record("delivery progress before refusal pending=" + pending + " cell=" + battery.getAECurrentPower()
                    + " actual="+FaultTargets.returned(mixer,fuel)+" summary="+(event==null?"none":event.reason()));
            require(firstOffer && pending==16000 && BigInteger.valueOf(48000).equals(FaultTargets.returned(mixer,fuel))
                    && mixer.completedOperations==64 && mixer.deliveredOperations==0 && event==null, "real progress only");
            inspect(p,"partial");
            since=ticks;step++;
        } else if (step==11) {
            var event=FaultHistoryAccess.summary(scope(p,fuel));
            if (event==null && ticks-since<20) return;
            inspect(p,"blocked");
            require(event!=null && event.reason().equals("ME_POWER") && event.active()
                    && mixer.pending.get(fuel)==16000 && refinery.elapsed>0,"ME energy only");
            require(FaultHistoryAccess.summary(FaultHistoryFluidChecks.query(p,1,1))==null
                    && FaultHistoryAccess.summary(FaultHistoryFluidChecks.query(p,0,1))==null,"peer excluded");
            incident=event.id();
            faultStart=ticks;
            firstProgress=refinery.elapsed;
            use(p,true);
            screen=1;step++;
        } else if (step==12) {
            if (ticks==faultStart+270) {
                var event=FaultHistoryAccess.summary(scope(p,fuel));
                require(event!=null && event.active() && event.id()==incident
                        && FaultHistoryAccess.page(scope(p,fuel),0,16).rows().size()==1
                        && mixer.pending.get(fuel)==16000 && refinery.elapsed>firstProgress,"one outage, peer working");
                inspect(p,"retry");
            }
            if (ticks==faultStart+274) refill=true;
            if (mixer.deliveredOperations==0) return;
            var event=FaultHistoryAccess.summary(scope(p,fuel));
            inspect(p,"recovered");
            require(refill && event!=null && !event.active() && event.id()==incident
                    && event.reason().equals("ME_POWER") && mixer.pending.isEmpty() && mixer.deliveredOperations==64
                    && BigInteger.valueOf(64000).equals(FaultTargets.returned(mixer,fuel)), "exact recovery");
            record("delivery recovered in "+(ticks-faultStart)+" ticks "+event.durationMillis()+" ms, peer "+
                    firstProgress+" to "+refinery.elapsed);
            require(screen==2,"still viewing");
            screen=3;step++;since=ticks;
        } else if (step==13 && screen==4) {
            record("PASS actual 64000 mB delivered, 48000 accepted before first AE power refusal, 16000 recovered, same order");
            done=true;
        }
    }

    static void client(Minecraft mc) {
        if (screen==0 || !(mc.screen instanceof ProductionScreen)) return;
        int n=++frame;
        if (screen==1) {
            if(n==3) {
                mc.options.guiScale().set(2);
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),960,600);
                GLFW.glfwPollEvents();mc.resizeDisplay();
            }
            if (n==16) {mouse(mc,14,8);press(mc,180,15);}
            if (n==39) {capture(mc,"delivery-list");clickOp(mc,SELECT);}
            if (n==68) {
                var view=capture(mc,"delivery-hold");
                require(view!=null && view.getBoolean("active") && view.toString().contains("16000")
                        && view.toString().contains("mB"), "real delivery numbers");
            }
            if (n==72) clickOp(mc,MORE);
            if (n==91) {capture(mc,"delivery-units");clickOp(mc,NEXT);}
            if (n==112) {capture(mc,"delivery-receipt");clickOp(mc,BACK);}
            if (n==138) clickOp(mc,ACTIONS);
            if (n==161) clickOp(mc,PARALLEL);
            if (n==186) {capture(mc,"delivery-batch");clickOp(mc,BACK);}
            if (n==209) {clickOp(mc,BACK);screen=2;}
        } else if (screen==3) {
            int k=++sinceUi;
            if (k==36) {
                var view=capture(mc,"delivery-recovered");
                require(view!=null && !view.getBoolean("active") && "DETAIL".equals(view.getString("tab")),"live restoration");
            }
            if(k==46) clickOp(mc,ORDER);
            if(k==83) {
                require(MaterialClient.active(),"actual terminal");
                MaterialView page;
                try { page=(MaterialView)FaultHistoryScopeChecks.shared(MaterialClient.class,"page"); }
                catch (Exception ex) { throw new IllegalStateException(ex); }
                require(page!=null && page.data().scoped() && page.data().key().equals(fuel),"specific product and order");
                record("delivery order read "+page.data().headline().getString()+" "+page.data().rows().stream()
                        .map(row -> row.text().getString()+" "+row.amount()).toList());
                shot(mc,"delivery-order");
                record("delivery returned to original order");
                escape(mc);
            }
            if(k==103) screen=4;
        }
    }
}
