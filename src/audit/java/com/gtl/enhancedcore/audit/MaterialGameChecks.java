package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.client.ordertrace.TraceClient;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Isolated extension of the real OrderTraceChecks fixture. No menu or machine is mocked. */
final class MaterialGameChecks {
    static volatile AEKey raw;
    static volatile int signal;
    static int action, age, last;
    static UUID order1, order2;
    static int firstTick;
    static final boolean BEFORE = RUN.contains("before");
    private static void open(ServerPlayer p) {
        require(MenuOpener.open(MEStorageMenu.TYPE, p, MenuLocators.forPart(terminal)), "ME terminal");
        record("ME opened id="+p.containerMenu.containerId);
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        if (RUN.contains("passive")) { MaterialPassiveChecks.server(p, service, src); return; }
        if (RUN.contains("perf")) { MaterialCostChecks.server(p, service, src); return; }
        if (RUN.contains("variants")) { MaterialTerminalChecks.server(p,src); return; }
        if (step==12 && MaterialLinkChecks.RUNNING) MaterialLinkChecks.recover(p);
        if (step>2) for(var m:machines) {
            if (m==machines[0] && MaterialLinkChecks.halt) continue;
            var energy=m.getEnergyContainer();
            if(energy.getEnergyStored()<energy.getEnergyCapacity()/2)energy.changeEnergy(energy.getEnergyCapacity());
        }
        if(step==2 && ticks>100) {
            for(int i=0;i<2;i++) {
                var m=machines[i];
                require(m.isFormed() && IvBuffers.controller(buffers[i])==m && buffers[i].getGrid()==storage.getGrid()
                        && buffers[i].getMainNode().isActive(),"formed "+i);
                m.getEnergyContainer().changeEnergy(m.getEnergyContainer().getEnergyCapacity());
            }
            if (!BEFORE) MaterialFixtureChecks.check(p);
            classic=service.getCpus().stream().filter(c->c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            machines[0].setWorkingEnabled(false);
            choose(p);
            var decoded=PatternDetailsHelper.decodePattern(patterns.getFirst(),p.serverLevel());
            raw=decoded.getInputs()[0].getPossibleInputs()[0].what();
            stock.put(raw,0L);stock.put(WATER,84000000L);stock.put(INPUT,16000000L);
            record("zero stock key "+raw+" root "+storage.getGrid().getStorageService().getInventory().getClass());
            firstTick=ticks; step++;
        } else if(step==3 && ticks>firstTick+30) {
            open(p);step++;
        } else if(step==4 && signal==1 && p.containerMenu==p.inventoryMenu) {
            var root=storage.getGrid().getStorageService().getInventory();
            var sim=Actionable.SIMULATE;var mod=Actionable.MODULATE;
            require(root.insert(raw,100000,mod,src)==100000,"stock insert");
            require(root.extract(raw,4096,sim,src)==4096 && stock.get(raw)==100000,"simulate");
            require(root.extract(raw,0,mod,src)==0,"empty");
            try (var rollback=MaterialEvents.cpu(storage.getGrid())) {
                require(root.extract(raw,512,mod,src)==512 && root.insert(raw,512,mod,src)==512,"rollback fixture");
            }
            require(stock.get(raw)==100000,"rolled back");
            record("closed session before simulation, empty, rollback and actual CPU submit");
            firstTick=ticks;step++;
        } else if(step==5 && ticks>firstTick+15) {
            submit(p,service,src,0,16000);
            step++;
        } else if(step==6 && plans.getFirst().isDone()) {
            post(service,src,0,classic);
            var initial=MaterialOrders.inspect(p,storage.getGrid(),raw,null,null,Long.MAX_VALUE);
            long held=initial.cpus().stream().mapToLong(MaterialOrders.Cpu::stored).sum();
            record("initial CPU held="+held+" ME="+stock.get(raw)+" waiting="+initial.cpus().stream().mapToLong(MaterialOrders.Cpu::waiting).sum());
            require(held==32000 && stock.get(raw)==68000,"CPU withdrawal was not double counted");
            firstTick=ticks; step++;
        } else if(step==7 && ticks>firstTick+25) {
            var jobs=IvBuffers.jobs(buffers[0]);
            require(!jobs.isEmpty(),"first CPU dispatch");
            var j=jobs.getFirst();
            var receipt=MaterialOrders.receipt(j);
            require(receipt!=null && receipt.inputs().containsKey(raw),"receipt");
            order1=receipt.order();
            record("first "+order1+" task="+j.id+" dispatch="+receipt.dispatch()+" input="+receipt.inputs()+" actual="+j.inventory+" pending="+j.pending);
            set(0,SLOT, ItemStack.EMPTY);
            set(1,6,patterns.getFirst().copy());
            firstTick=ticks;step++;
        } else if(step==8 && ticks>firstTick+22) {
            submit(p,service,src,0,8000);step++;
        } else if(step==9 && plans.get(1).isDone()) {
            post(service,src,1,null);
            firstTick=ticks; step++;
        } else if(step==10 && ticks>firstTick+18) {
            var j=IvBuffers.jobs(buffers[1]).getFirst();
            var receipt=MaterialOrders.receipt(j);
            require(receipt!=null && !receipt.order().equals(order1),"second CPU independent");
            order2=receipt.order();
            record("second "+receipt.order()+" task="+j.id+" dispatch="+receipt.dispatch()+" actual="+j.inventory);
            set(0,SLOT,patterns.getFirst().copy());
            firstTick=ticks;step++;
        } else if(step==11 && ticks>firstTick+18) {
            if(!MaterialLinkChecks.arm(p))return;
            open(p);
            step++;signal=2;
        } else if(step==12 && signal==3) {
            require(p.containerMenu instanceof CraftingStatusMenu,"real selected order menu");
            var receipt=MaterialOrders.receipt(IvBuffers.jobs(buffers[0]).getFirst());
            require(MaterialOrders.selectedCpu(p,storage.getGrid(),order1,receipt.plan()),"selected first order");
            record("server confirmed CPU "+order1);signal=4;
        } else if(step==12 && signal==5) {
            require(p.containerMenu instanceof ModularUIContainer ui && ui.getModularUI().holder==machines[0],"exact linked controller");
            record("remote target matches live controller "+machines[0].getPos()+" lease="+
                    ((Map<?,?>)read(com.gtl.enhancedcore.common.ordertrace.TraceSessions.class,"REMOTE")).containsKey(p));signal=6;
        } else if(step==12 && signal==6 && last!=p.containerMenu.containerId) {
            last=p.containerMenu.containerId;
            record("return host="+p.containerMenu+" id="+last+" lease="+
                    ((Map<?,?>)read(com.gtl.enhancedcore.common.ordertrace.TraceSessions.class,"REMOTE")).containsKey(p));
        } else if(step==12 && signal==7) {
            require(p.containerMenu instanceof MEStorageMenu,"original ME");
            require(MaterialTraceAccess.open(p,storage.getGrid(),WATER),"water");
            firstTick=ticks;step++;
        } else if(step==13 && ticks>=firstTick+12) {
            var root=storage.getGrid().getStorageService().getInventory();
            var mode=Actionable.MODULATE;
            require(root.extract(WATER,84000000,mode,src)==84000000,"drain");
            require(root.extract(WATER,10,mode,src)==0,"refused");
            require(root.insert(WATER,10000,mode,src)==10000,"water insert");
            for (int i=0;i<2;i++)require(root.extract(WATER,4096,mode,src)==4096,"equal take");
            require(root.extract(WATER,10000,mode,IActionSource.empty())==1808,"partial");
            require(stock.get(WATER)==0,"actual storage");
            record("fluid actual same tick 4096+4096+1808, refused 0");step++;signal=8;
        } else if(step==14 && signal==9) {
            if (RUN.contains("alert")) { MaterialAlertChecks.server(p); return; }
            if (MaterialLinkChecks.RUNNING) { MaterialOrderEntryChecks.server(p); return; }
            p.closeContainer();step++;firstTick=ticks;
        } else if(step==15 && ticks>firstTick+18) {
            record("PASS material end-to-end");
            done=true;
        }
    }
    private static void advance() { action++;age=0; }
    static void client(Minecraft mc) {
        if (RUN.contains("passive")) { MaterialPassiveChecks.client(mc); return; }
        if (RUN.contains("perf")) { MaterialCostChecks.client(mc); return; }
        if (RUN.contains("variants")) { MaterialTerminalChecks.client(mc); return; }
        if (step<4) return;
        if (action>=29 && RUN.contains("alert")) { MaterialAlertChecks.client(mc); return; }
        if (action>=29 && MaterialLinkChecks.RUNNING) { MaterialOrderEntryChecks.client(mc); return; }
        if (++age>250) {
            shot(mc,"timeout-"+action);
            throw new AssertionError("client step="+action+" server="+step+" signal="+signal+" host="+mc.screen+" "+summary());
        }
        if(age<10) return;
        if(action==0 && mc.screen instanceof MEStorageScreen<?>) {
            root(mc);shot(mc,"normal");
            if (BEFORE) { done=true;return; }
            logKeys(mc);filter(raw);advance();
        } else if(action==1 && age>20 && mc.screen instanceof MEStorageScreen<?>) {
            require(hover(mc,raw),"JEI focus");advance();
        } else if(action==2) {
            shot(mc,"jei");trigger(mc);advance();
        } else if(action==3 && at(Tab.HOLDINGS)) {
            take(mc,"zero");
            require(page().data().key().equals(raw) && page().data().stock()==0,"zero key");
            act(mc,"start");advance();
        } else if(action==4 && at(Tab.TRAIL)) {
            take(mc,"watch");act(mc,"start");advance();
        } else if(action==5 && at(Tab.TRAIL) && page().data().active()) {
            take(mc,"watching");escape(mc);advance();
        } else if(action==6 && !MaterialClient.active()) {
            escape(mc);signal=1;advance();
        } else if(action==7 && signal==2 && mc.screen instanceof MEStorageScreen<?>) {
            filter(raw);advance();
        } else if(action==8 && age>18) {
            require(hover(mc,raw),"JEI refocus");trigger(mc);advance();
        } else if(action==9 && at(Tab.HOLDINGS)) {
            take(mc,"held");act(mc,"start");advance();
        } else if(action==10 && at(Tab.TRAIL)) {
            take(mc,"hits");
            var hits=page().data().rows();
            require(hits.size()==2 && hits.stream().allMatch(Row::link),"only two confirmed CPU takes "+summary());
            press(mc,hits.getFirst().text().getString());advance();
        } else if(action==11 && at(Tab.ORDER)) {
            take(mc,"order");require(page().data().scoped(),"scoped");signal=3;advance();
        } else if(action==12 && signal==4 && at(Tab.ORDER)) {
            var row=page().data().rows().stream().filter(r->r.link() && (r.text().getString().contains(tr("ready").getString())
                    || r.text().getString().contains(tr("paid").getString()))).findFirst().orElseThrow();
            press(mc,row.text().getString());advance();
        } else if(action==13 && MaterialLinkChecks.browse(mc)) {
            return;
        } else if(action==13 && at(Tab.TARGET)) {
            take(mc,"branch");act(mc,"control");advance();
        } else if(action==14 && mc.player.containerMenu instanceof ModularUIContainer && age>18) {
            mouse(mc,1,1);
            record("client controller open="+read(TraceClient.class,"opening")+" remote="+read(TraceClient.class,"remote")+
                    " actual="+mc.player.containerMenu+" returning="+(read(MaterialClient.class,"returning")!=null)+" "+summary());
            shot(mc,"controller");signal=5;advance();
        } else if(action==15 && signal==6) {
            record("before Esc "+mc.screen+" remote="+read(TraceClient.class,"remote")+" open="+read(TraceClient.class,"opening"));
            escape(mc);
            record("after Esc "+mc.screen+" returning="+read(TraceClient.class,"returning"));
            advance();
        } else if(action==16 && at(Tab.TARGET)) {
            take(mc,"restored");escape(mc);advance();
        } else if(action==17 && at(Tab.ORDER)) {
            escape(mc);advance();
        } else if(action==18 && at(Tab.TRAIL)) {
            root(mc);take(mc,"back");act(mc,"stop");advance();
        } else if(action==19 && at(Tab.TRAIL) && !page().data().active()) {
            act(mc,"flow");advance();
        } else if(action==20 && MaterialLinkChecks.drill(mc)) {
            return;
        } else if(action==20 && at(Tab.FLOW)) {
            take(mc,"flow");press(mc,tr("window",10).getString());advance();
        } else if(action==21 && at(Tab.FLOW) && page().data().window()==10) {
            press(mc,tr("window",60).getString());advance();
        } else if(action==22 && at(Tab.FLOW) && page().data().window()==60) {
            take(mc,"hour");act(mc,"alerts");advance();
        } else if(action==23 && at(Tab.ALERTS)) {
            take(mc,"alerts");act(mc,"alert_hint");advance();
        } else if(action==24 && at(Tab.ALERTS) && page().data().eta()==10) {
            act(mc,"disable");advance();
        } else if(action==25 && at(Tab.ALERTS) && page().data().eta()<0) {
            signal=7;advance();
        } else if(action==26 && at(Tab.HOLDINGS) && page().data().key().equals(WATER)) {
            take(mc,"fluid");act(mc,"flow");advance();
        } else if(action==27 && signal==8 && age>35 && at(Tab.FLOW)) {
            take(mc,"fluid-flow");
            var rows=page().data().rows();
            require(rows.stream().anyMatch(r->r.amount().equals("84010000")) && rows.stream().anyMatch(r->r.amount().equals("10000")),"fluid root totals "+summary());
            escape(mc);advance();
        } else if(action==28 && !MaterialClient.active()) { signal=9;advance(); }
    }
}
