package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import appeng.api.networking.crafting.ICraftingService;
import com.gtl.enhancedcore.common.parallelcheck.*;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import appeng.api.networking.security.IActionSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

/** Companion to the audit-only OrderTraceChecks fixture. Never packaged with the mod. */
final class ParallelCheckClientChecks {
    private static boolean deniedActions;
    /** Exercise the actual, open server widget with read-only tab requests. No world targets. */
    private static void invalidActions(ServerPlayer p) {
        if (deniedActions || !(p.containerMenu instanceof ModularUIContainer ui)) return;
        var panel = find(ui.getModularUI().mainGroup,ParallelPanel.class);
        if (panel==null || panel.frame()==null || (int)field(panel,"pending")!=0) return;
        long id=(long)field(panel,"session");
        int rev=(int)field(panel,"revision"), seq=(int)field(panel,"sequence");
        var original=panel.frame();
        require(id>0 && rev>0 && original.accepts(ParallelPanel.THREADS),"active read-only session");
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            for(int i=0;i<8;i++) {
                buf.clear();
                buf.writeLong(i==0?id+1:id).writeInt(i==1?rev-1:rev)
                        .writeInt(i==2?seq:i==3?seq+129:i==4?-1:seq+1);
                if(i!=5) buf.writeByte(i==6?255:ParallelPanel.THREADS);
                if(i==7) buf.writeByte(0);
                panel.handleClientAction(88,buf);
                require(panel.frame()==original && seq==(int)field(panel,"sequence") && rev==(int)field(panel,"revision")
                        && (int)field(panel,"pending")==0,"invalid client action "+i);
            }
        } finally {buf.release();}
        deniedActions=true;
        record("server rejected 8 invalid actions with unchanged session, revision, sequence and page");
    }
    static void init() { ParallelCheckPerfChecks.init(); }
    static void open(ServerPlayer p, boolean approach) {
        var h = machines[0];
        var pos = h.getPos();
        var dir = h.getFrontFacing();
        var stand = pos.relative(dir, 3);
        p.getAbilities().flying = true; p.onUpdateAbilities();
        if (approach) {
            p.teleportTo(p.serverLevel(), stand.getX()+.5, stand.getY()-.5, stand.getZ()+.5, dir.getOpposite().toYRot(), 0);
            return;
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var use = p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), dir, pos, false));
        record("controller use=" + use + " menu=" + p.containerMenu);
        if (!(p.containerMenu instanceof ModularUIContainer)) {
            com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory.INSTANCE.openUI(h, p);
            record("factory menu=" + p.containerMenu);
        }
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        if (ParallelCheckFuelChecks.RUNNING) { ParallelCheckFuelChecks.server(p,service,src); return; }
        if (ParallelCheckOrdinaryChecks.switchMachine) { ParallelCheckOrdinaryChecks.server(p); return; }
        if (step==7 && ParallelCheckOrdinaryChecks.RUNNING) invalidActions(p);
        var m = machines[0];
        if (m.isFormed()) {
            var energy = m.getEnergyContainer();
            energy.changeEnergy(energy.getEnergyCapacity() - energy.getEnergyStored());
        }
        if (step >= 6 && ParallelCheckPerfChecks.RUNNING) { ParallelCheckPerfChecks.profile(p); return; }
        if (step == 2 && ticks > 100) {
            if (ParallelCheckPerfChecks.RUNNING) ParallelCheckPerfChecks.configure();
            require(m.isFormed() && IvBuffers.controller(buffers[0]) == m, "assembly");
            classic = service.getCpus().stream().filter(c -> c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            record("budget=" + IvMachineScope.budget(m) + " slots=" + IvMachineScope.activeThreads(m));
            for (var type : List.of(GTRecipeTypes.MIXER_RECIPES, org.gtlcore.gtlcore.common.data.GTLRecipeTypes.FUEL_REFINING_RECIPES)) {
                for (var r : IvBuffers.recipes(p.serverLevel(), type)) if (r.id.toString().contains("cryo_fuel"))
                    record("verified " + r.id + " inputs=" + r.inputs + " outputs=" + IvRecipeInputs.outputs(r.outputs));
            }
            m.setWorkingEnabled(false);
            choose(p);
            since = ticks; step++;
        } else if (step == 3 && ticks - since > 35) {
            submit(p, service, src, 0, 16000);
            submit(p, service, src, 1, 16000);
            step++;
        } else if (step == 4 && plans.stream().allMatch(Future::isDone)) {
            post(service, src, 0, classic);
            post(service, src, 1, null);
            since = ticks; step++;
        } else if (step == 5 && ticks - since > 40) {
            var list = IvBuffers.jobs(buffers[0]);
            record("jobs=" + list.size() + " " + list.stream().limit(6).map(j -> j.id+" "+j.totalOperations+" "+j.slot+" trace="+(j.trace != null)).toList());
            require(list.size() >= 2 && list.stream().allMatch(j -> j.trace != null), "dispatch");
            m.setWorkingEnabled(true);
            since = ticks; step++;
        } else if (step == 6 && ticks - since > 10) {
            var list = IvBuffers.jobs(buffers[0]);
            record("running=" + list.stream().limit(6).map(j -> j.id+" p="+j.parallel+" progress="+j.elapsed+"/"+j.duration+" error="+j.error).toList());
            for (var j : list) {
                var snap = ParallelCheckAccess.snapshot(m,j.id);
                require(snap != null && snap.equals(ParallelCheckAccess.snapshotForJob(m,j))
                                && snap.batch()==ParallelCheckAccess.batch(m,j),
                        "same object and ID have identical batch evidence");
                var srcbuf = buffers[0];
                var info = MaterialOrders.receipt(j);
                var grid = srcbuf.getGrid();
                long gen = MaterialTraceAccess.generation(grid);
                record("observed " + snap + " receipt=" + info + " generation=" + gen);
                require(snap!=null && snap.batch()>0 && Objects.equals(snap.want(),320L) && Objects.equals(snap.grant(),160L)
                        && Objects.equals(snap.actual(),160L) && Objects.equals(snap.reserved(),160L)
                        && "SHARE_ORDERS".equals(snap.reason()),"actual two order split");
                if (snap != null) {
                    var q = new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER, 1, 1, grid, gen,
                            info.order(), info.plan(), info.dispatch(),m,j.id,snap.batch(),info.output(),0,0);
                    var summary = ParallelCheckAccess.summary(q);
                    require(summary!=null && snap.batch()==summary.batch() && j.id.equals(summary.task()),"authorized batch");
                    record("authorized " + (summary == null ? "no access" : summary.text().getString()));
                    var wrong = new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER, 1, 1, grid, gen,
                            info.order(), info.plan(), UUID.randomUUID(),m,j.id,snap.batch(),info.output(),0,0);
                    require(ParallelCheckAccess.summary(wrong)==null, "unrelated dispatch");
                    var wrongTask = new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER, 1, 1, grid, gen,
                            info.order(), info.plan(), info.dispatch(),m,list.get(j==list.getFirst()?1:0).id,0,info.output(),0,0);
                    require(ParallelCheckAccess.summary(wrongTask)==null, "unrelated task");
                    for(int bad=0;bad<4;bad++) {
                        var rejected=new DiagnosticQuery(p,q.source(),bad==0?0:q.session(),bad==1?-1:q.revision(),
                                grid,gen,info.order(),info.plan(),info.dispatch(),m,j.id,bad==2?-1:q.batch(),q.key(),
                                bad==3?200:0,bad==3?100:0);
                        require(ParallelCheckAccess.summary(rejected)==null
                                && ParallelCheckAccess.page(rejected,0,12).rows().isEmpty(),"invalid query "+bad);
                    }
                }
            }
            open(p, true); step++; since = ticks;
        } else if (step == 7 && ticks - since == 55) {
            open(p, false);
        } else if (step == 7 && ticks - since == 85) {
            record("server menu=" + p.containerMenu);
        } else if (step == 7 && ticks - since > 1200) throw new AssertionError("no page");
    }
    static <T> T find(Widget widget, Class<T> type) {
        if (type.isInstance(widget)) return type.cast(widget);
        if (widget instanceof WidgetGroup group) for (var child : group.widgets) {
            var value = find(child,type); if (value!=null) return value;
        }
        return null;
    }
    static ParallelPanel panel02(Minecraft mc) {
        if (!(mc.player.containerMenu instanceof ModularUIContainer ui)) return null;
        return find(ui.getModularUI().mainGroup,ParallelPanel.class);
    }
    static void side(Minecraft mc) {
        var ui = (ModularUIContainer)mc.player.containerMenu;
        var root = find(ui.getModularUI().mainGroup, FancyMachineUIWidget.class);
        var tabs = root.getSideTabsWidget();
        record("tabs " + tabs.getSubTabs().stream().map(e -> e.getClass().getSimpleName()).toList());
        for (int x=tabs.getPositionX()-20;x<tabs.getPositionX()+tabs.getSizeWidth()+26;x+=2)
            for (int y=tabs.getPositionY()-15;y<tabs.getPositionY()+tabs.getSizeHeight()+36;y+=2) {
                if (tabs.getHoveredTab(x,y) instanceof ParallelTab && tabs.isMouseOverElement(x,y)) {
                    click(mc,x+4,y+4);return;
                }
            }
        throw new AssertionError("no parallel tab");
    }
    static void press(Minecraft mc, int x, int y) {
        var page = panel02(mc);
        click(mc, page.getPositionX()+x,page.getPositionY()+y);
    }
    static void capture(Minecraft mc,String name) {
        shot(mc,name);
        var page = panel02(mc);
        if (page==null) { record("no panel at "+name); return; }
        var data = page.frame();
        record(name + " " + page.getPositionX()+","+page.getPositionY()+" " + (data==null?"NO FRAME":
                data.mode()+"/"+data.page()+" "+data.buttons()+" "+data.rows().stream().map(row ->
                row.text().getString()+(row.right()==null?"":" "+row.right().getString())).toList()));
    }
    /** Recreate a periodic page arriving between mouse-down and the next paint. The server is untouched. */
    private static void tabRace(Minecraft mc) {
        var panel=panel02(mc);
        var page=panel.frame();
        var view=field(panel,"view");
        int before=(int)field(panel,"sequence");
        int revision=(int)field(panel,"revision");
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            var write=ParallelPanel.class.getDeclaredMethod("writeFrame",net.minecraft.network.FriendlyByteBuf.class,ParallelPanel.Frame.class);
            write.setAccessible(true);
            buf.writeLong((long)field(panel,"session")).writeInt(revision);
            write.invoke(null,buf,page);
            var paint=view.getClass().getDeclaredField("previous");
            var rev=ParallelPanel.class.getDeclaredField("revision");
            paint.setAccessible(true);rev.setAccessible(true);
            // Keep the rendered cells. They are no longer the current snapshot.
            paint.set(view,null);
            press(mc,76,40);
            require((int)field(panel,"sequence")==before,"changing target must not survive repaint");
            rev.setInt(panel,revision-1);
            press(mc,118,12);
            require((int)field(panel,"sequence")==before+1,"tab hit between paints");
            panel.readUpdateInfo(87,buf);
            require((int)field(panel,"revision")==revision && (int)field(panel,"sequence")==before+2
                    && (int)field(panel,"desiredTab")==0,"one new tab request");
            buf.readerIndex(0);
            panel.readUpdateInfo(87,buf);
            require((int)field(panel,"sequence")==before+2,"duplicate update ignored");
            record("tab race stale row blocked, fixed tab sent, refreshed once, duplicate ignored");
        } catch(ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        finally { buf.release(); }
    }
    static void client(Minecraft mc) {
        if (ParallelCheckOrdinaryChecks.switchMachine) { ParallelCheckOrdinaryChecks.client(mc); return; }
        if (ParallelCheckPerfChecks.RUNNING) { ParallelCheckPerfChecks.client(mc); return; }
        if (ParallelCheckFuelChecks.RUNNING) { ParallelCheckFuelChecks.client(mc); return; }
        if (!(mc.player.containerMenu instanceof ModularUIContainer)) {
            if (step == 7 && ticks - since == 90) shot(mc, "no-menu");
            return;
        }
        int n=++frames;
        if(n==10) mouse(mc,35,25);
        if(n==24) shot(mc,"controller");
        if(n==27) mouse(mc,181,80);
        if(n==35) shot(mc,"hover");
        if(n==38) { click(mc,181,80); mouse(mc,35,25); }
        if(n==52) {
            record("number entered="+(panel02(mc)!=null));
            if(panel02(mc)==null) side(mc);
        }
        if(n==78) capture(mc,"batch");
        if(n==81) tabRace(mc);
        if(n==96) capture(mc,"threads");
        if(n==99) press(mc,120,92);
        if(n==114) capture(mc,"evidence");
        if(n==117) press(mc,230,166);
        if(n==131) capture(mc,"allocation");
        if(n==134) press(mc,230,166);
        if(n==148) capture(mc,"power");
        if(n==151) press(mc,202,14);
        if(n==174) capture(mc,"recent");
        if(n==177) press(mc,120,12);
        if(n==192) {
            capture(mc,"back");
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 680, 500);
        }
        if(n==217) capture(mc,"narrow");
        if(n==224) press(mc,117,73);
        if(n==240) capture(mc,"narrow-detail");
        if(n==245) {
            mc.screen.onClose();
            if (ParallelCheckOrdinaryChecks.RUNNING) ParallelCheckOrdinaryChecks.switchMachine=true;
            else done=true;
        }
    }
}
