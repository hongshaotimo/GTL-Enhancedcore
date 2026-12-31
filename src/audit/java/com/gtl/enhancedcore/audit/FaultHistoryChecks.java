package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;

import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gtl.enhancedcore.common.faulthistory.*;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import net.minecraft.nbt.CompoundTag;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.production.Production;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.glfw.GLFW;

/** Scratch-world extension to the shared OrderTraceChecks fixture. Two actual machines, two actual CPUs. */
final class FaultHistoryChecks {
    static final boolean BEFORE = RUN.contains("before");
    static final boolean PERF = RUN.startsWith("fieldfaultperf");
    static final boolean LINK = RUN.contains("linked");
    static volatile int action;
    static int wait;
    static final UUID[] originalTasks = new UUID[2];
    static final long[] originalBatches = new long[2];
    static void init() {
        if (PERF) FaultHistoryPerfChecks.init();
        FaultHistoryDeliveryChecks.init();
    }

    static void approach(ServerPlayer p) {
        var m = machines[0];
        var front = m.getFrontFacing();
        var at = m.getPos().relative(front, 3);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() - .5, at.getZ() + .5, front.getOpposite().toYRot(), 0);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }
    static void use(ServerPlayer p, boolean meter) {
        var m = machines[0];
        var front = m.getFrontFacing();
        p.setItemInHand(InteractionHand.MAIN_HAND, meter ? Production.meter.asStack() : ItemStack.EMPTY);
        var hit = new BlockHitResult(m.getPos().getCenter(), front, m.getPos(), false);
        require(p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction(), "real use " + meter);
        record("clicked " + meter + " screen " + p.containerMenu.getClass().getSimpleName());
        require(meter || p.containerMenu instanceof ModularUIContainer, "controller menu");
    }
    static void charge(int i, boolean full) {
        var energy = machines[i].getEnergyContainer();
        energy.changeEnergy((full ? energy.getEnergyCapacity() : 0) - energy.getEnergyStored());
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        if (NET && step >= 7) { FaultHistoryNetChecks.server(p); return; }
        if (!NET && !PERF && !BEFORE && ticks>90) FaultHistoryWireChecks.run();
        if (FaultHistoryGridChecks.RUNNING) { FaultHistoryGridChecks.server(p,service,src); return; }
        if (FaultHistoryDeliveryChecks.RUNNING) { FaultHistoryDeliveryChecks.server(p,service,src); return; }
        if (FaultHistoryFluidChecks.RUNNING) { FaultHistoryFluidChecks.server(p,service,src); return; }
        if (REJECT || FIXED) { FaultHistoryOutputChecks.server(p,service,src); return; }
        if (PERF && step >= 7) { FaultHistoryPerfChecks.server(p,service,src); return; }
        if (LINK) FaultHistoryUiChecks.before(p);
        if (step == 2 && ticks > 110) {
            for (int i = 0; i < 2; i++) {
                require(machines[i].isFormed() && IvBuffers.controller(buffers[i]) == machines[i] &&
                        buffers[i].getMainNode().isActive() && buffers[i].getGrid() == storage.getGrid(), "formation " + i);
                charge(i, true);
            }
            classic = service.getCpus().stream().filter(c -> c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            if (!NET) FaultHistoryTransferChecks.run(p);
            choose(p);
            set(0, SLOT + 1, ItemStack.EMPTY);
            set(1, SLOT + 1, patterns.get(1).copy());
            since = ticks;
            step++;
        } else if (step == 3 && ticks - since > 35) {
            submit(p, service, src, 0, PERF ? 1024 : 16000);
            submit(p, service, src, 1, PERF ? 1024 : 16000);
            step++;
        } else if (step == 4 && plans.stream().allMatch(Future::isDone)) {
            post(service, src, 0, classic);
            post(service, src, 1, null);
            since = ticks;
            step++;
        } else if (step == 5 && ticks - since > 6) {
            if (ticks - since > 140) throw new AssertionError("No paid batch " + IvBuffers.jobs(buffers[0]).size()
                    + " / " + IvBuffers.jobs(buffers[1]).size());
            for (var b : buffers) if (IvBuffers.jobs(b).stream().noneMatch(j -> j.active() && j.elapsed > 0)) return;
            for (int i = 0; i < 2; i++) {
                var job = IvBuffers.jobs(buffers[i]).stream().filter(j -> j.active() && j.elapsed > 0).findFirst().orElseThrow();
                var receipt = job.save().getCompound("orderTrace");
                originalTasks[i] = job.id;
                if (!BEFORE) originalBatches[i] = ParallelCheckAccess.batch(machines[i], job.id);
                record("cut " + i + " task=" + job.id + " order=" + receipt.getUUID("order") + " dispatch=" + receipt.getUUID("dispatch")
                        + " actual=" + job.parallel + " EU=" + job.eut + " progress=" + job.elapsed + "/" + job.duration);
                charge(i, false);
            }
            since = ticks;
            step++;
        } else if (step == 6) {
            if (ticks - since == 30) for (var b : buffers) {
                var job = IvBuffers.jobs(b).getFirst();
                record("unattended hold " + job.error + " " + job.waitingDetail + " elapsed=" + job.elapsed);
                require(job.error.endsWith("power"), "real energy refusal");
                if (!BEFORE && !PERF) branch(p, job, true);
            }
            if (ticks - since == 40 && LINK) FaultHistoryScopeChecks.save(p);
            if (ticks - since >= 56) charge(0, true);
            if (ticks - since >= 88) charge(1, true);
            if (ticks - since == 110) {
                for (int i = 0; i < 2; i++) {
                    var job = IvBuffers.jobs(buffers[i]).getFirst();
                    record("after " + i + " " + job.error + " " + job.elapsed + " energy=" + machines[i].getEnergyContainer().getEnergyStored());
                    require(!job.error.endsWith("power"), "power restored");
                    if (!BEFORE && !PERF) branch(p, job, false);
                }
                if (LINK) FaultHistoryUiChecks.arm(p);
                approach(p);
                if (LINK) FaultHistoryScopeChecks.permissions(p);
                action = -1;
                step++;
                since = ticks;
            }
        } else if (step >= 7) {
            charge(0, true);
            charge(1, true);
            if (action == -2) { action = 0; use(p, false); }
            if (ticks - since > 1450 && action <= 20) throw new AssertionError("client timeout " + action + " " + p.containerMenu);
            if (action == 1 && p.containerMenu == p.inventoryMenu) {
                action = 2;
                use(p, true);
            }
            if (LINK) FaultHistoryUiChecks.after(p);
        }
    }
    static void branch(ServerPlayer p, IvJob job, boolean active) {
        int i = job.id.equals(originalTasks[0]) ? 0 : 1;
        var g = buffers[i].getGrid();
        var r = MaterialOrders.receipt(job);
        long batch = originalBatches[i];
        var q = new DiagnosticQuery(p, DiagnosticQuery.Source.ORDER, 1L, 1L, g,
                MaterialTraceAccess.generation(g), r.order(), r.plan(), r.dispatch(), machines[i],
                job.id, batch, r.output(), 0L, 0L);
        var h = FaultHistoryAccess.summary(q);
        var multiple = FaultHistoryAccess.page(q, 0, 6);
        record("branch " + i + " task=" + job.id + " batch=" + batch + " stage=" + active
                + " event=" + (h == null ? "MISSING" : h.id() + " " + h.reason() + " " + h.active() + " " + h.durationMillis())
                + " rows=" + multiple.rows().size());
        if (h != null && !active) record("scene " + FaultHistoryAccess.detail(q,h.id()).stream().map(c->c.getString()).toList());
        var other = new DiagnosticQuery(p,q.source(),1L,1L,g,q.generation(),r.order(),r.plan(),r.dispatch(),
                machines[i], originalTasks[1-i],batch,r.output(),0L,0L);
        require(FaultHistoryAccess.summary(other) == null, "another task");
        var old = new DiagnosticQuery(p,q.source(),1L,1L,g,q.generation()+1,r.order(),r.plan(),r.dispatch(),
                machines[i], job.id,batch,r.output(),0L,0L);
        var otherDispatch = new DiagnosticQuery(p,q.source(),1L,1L,g,q.generation(),r.order(),r.plan(),UUID.randomUUID(),
                machines[i], job.id,batch,r.output(),0L,0L);
        var otherBatch = new DiagnosticQuery(p,q.source(),1L,1L,g,q.generation(),r.order(),r.plan(),r.dispatch(),
                machines[i], job.id,batch+1,r.output(),0L,0L);
        require(FaultHistoryAccess.summary(old) == null && FaultHistoryAccess.summary(otherDispatch) == null
                && FaultHistoryAccess.summary(otherBatch) == null, "stale or foreign branch");
        if (!RUN.contains("probe")) {
            require(h != null && h.active() == active && h.reason().equals("ENERGY") && multiple.rows().size()==1 && batch>0,
                    "branch match " + i);
        }
    }
    static <T> T part(Minecraft mc, Class<T> type) {
        var ui = (ModularUIContainer)mc.player.containerMenu;
        for (var w : ui.getModularUI().getFlatVisibleWidgetCollection()) if (type.isInstance(w)) return type.cast(w);
        throw new AssertionError("missing " + type);
    }
    static void openHistory(Minecraft mc) {
        var tabs = part(mc, FancyMachineUIWidget.class).getSideTabsWidget();
        record("tabs " + tabs.getSubTabs().stream().map(e -> e.getClass().getSimpleName()).toList());
        for (int x=tabs.getPositionX()-16; x<tabs.getPositionX()+tabs.getSizeWidth()+24; x+=2)
            for (int y=tabs.getPositionY()-10; y<tabs.getPositionY()+tabs.getSizeHeight()+32; y+=2)
                if (tabs.getHoveredTab(x,y) instanceof FaultTab tab && tabs.isMouseOverElement(x,y)) {
                    record("sidebar at " + x + "/" + y + " mark=" + tab.mark());
                    click(mc,x+5,y+5);
                    return;
                }
        throw new AssertionError("No history tab");
    }
    static Object field(Object o, String key) {
        try {
            var f = o.getClass().getDeclaredField(key);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    static CompoundTag capture(Minecraft mc, String name) {
        shot(mc,name);
        boolean meter = mc.screen instanceof ProductionScreen;
        var ui = meter ? mc.screen : part(mc, FaultPanel.class);
        var view = field(ui, meter ? "faults" : "view");
        var data = view == null ? null : (CompoundTag) field(view,"data");
        if (data == null) { record(name + " NO DATA"); return null; }
        var rows = data.getList("rows",10);
        var lines = new ArrayList<String>();
        for (int i=0; i<rows.size(); i++) for (int j=0; j<4; j++) {
            String json = rows.getCompound(i).getString("c"+j);
            if (!json.isBlank()) lines.add(net.minecraft.network.chat.Component.Serializer.fromJson(json).getString());
        }
        record(name+" "+data.getString("tab")+" actions="+data.getInt("actions")+" partial="+data.getBoolean("clipped")
                + " address="+data.getString("address")+" notice="+data.getString("notice")+" "+lines);
        return data;
    }
    static void press(Minecraft mc, int x, int y) {
        if (mc.screen instanceof ProductionScreen) {
            click(mc,(mc.screen.width-310)/2+x,(mc.screen.height-228)/2+y);
        } else {
            var pane=part(mc, FaultPanel.class);
            click(mc,pane.getPositionX()+x,pane.getPositionY()+y);
        }
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.options.guiScale().set(scale);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), w, h);
        GLFW.glfwPollEvents();
        mc.resizeDisplay();
    }
    static void client(Minecraft mc) {
        if (FaultHistoryGridChecks.RUNNING) { FaultHistoryGridChecks.client(mc); return; }
        if (FaultHistoryDeliveryChecks.RUNNING) { FaultHistoryDeliveryChecks.client(mc); return; }
        if (FaultHistoryFluidChecks.RUNNING) { FaultHistoryFluidChecks.client(mc); return; }
        if (FaultHistoryReloadChecks.RELOAD_TEST) { FaultHistoryReloadChecks.client(mc); return; }
        if (REJECT || FIXED) { FaultHistoryOutputChecks.client(mc); return; }
        if (step < 7) return;
        if (PERF) { FaultHistoryPerfChecks.client(mc); return; }
        if (action == -1 && mc.level.getBlockEntity(machines[0].getPos()) != null && ++wait >= 25) {
            record("machine chunk received");
            wait = 0;
            action = -2;
        }
        if (LINK && action >= 0) { FaultHistoryUiChecks.client(mc); return; }
        if (mc.screen == null) return;
        if (action == 0 && mc.player.containerMenu instanceof ModularUIContainer) {
            int frame = ++wait;
            if (frame == 4) size(mc, 960, 600, 2);
            if (frame == 12) mouse(mc,35,21);
            if (frame == 29) shot(mc, "controller");
            if (BEFORE && frame == 36 || !BEFORE && frame == 139) { mc.screen.onClose(); action = 1; wait = 0; return; }
            if (BEFORE) return;
            if (frame == 36) openHistory(mc);
            if (frame == 55) capture(mc, "list");
            if (frame == 58) press(mc,84,51);
            if (frame == 72) capture(mc, "detail");
            if (frame == 75) press(mc,123,169);
            if (frame == 90) capture(mc,"evidence");
            if (frame == 92 || frame==105) press(mc,25,12);
            if (frame == 116) press(mc,116,12);
            if (frame == 131) capture(mc,"stats");
        } else if (action == 2 && mc.screen instanceof ProductionScreen) {
            if (++wait == 20) shot(mc, "meter");
            if (!BEFORE) {
                if (wait == 25) press(mc,185,17);
                if (wait == 42) capture(mc,"meter-list");
                if (wait == 46) press(mc,181,44);
                if (wait == 83) capture(mc,"rank");
                if (wait == 87) press(mc,115,82);
                if (wait == 102) capture(mc,"second");
                if (wait == 106) press(mc,115,82);
                if (wait == 120) capture(mc,"second-detail");
                if (wait == 121) press(mc,244,205);
                if (wait == 137) capture(mc,"actions");
            }
            if (wait == (BEFORE?32:150)) { record("PASS actual hold and recovery before opening either screen"); done = true; }
        }
    }
}
