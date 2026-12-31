package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.property.PrivacyMode;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Two clients, independent screens, one loopback server. Files only synchronize the test drivers. */
final class MaterialNetChecks {
    static int marker, stageUi, age;
    static AEKey key;
    static String role;
    static Path file(String id) {
        require(NET && RUN.matches("fieldnet[0-9]+") && dir.getParent().getParent().endsWith("_work"),"net name");
        return dir.getParent().resolve(RUN+"."+id);
    }
    static void mark(String id) throws Exception { Files.writeString(file(id),"ok",StandardOpenOption.CREATE_NEW); }
    static boolean has(String id) { return Files.isRegularFile(file(id)); }
    static boolean both(String id) { return has("guest"+id) && has("host"+id); }
    static Object state(String name, String field) throws Exception {
        var f=Class.forName("com.gtl.enhancedcore.common.materialtrace."+name).getDeclaredField(field);
        f.setAccessible(true);return f.get(null);
    }
    static void counts(int wanted, int active, int screens) throws Exception {
        var targets=(Collection<?>)state("MaterialTracker","samples");
        var work=(Collection<?>)state("MaterialWatches","work");
        var queue=(Map<?,?>)state("MaterialSessions","open");
        int users=targets.isEmpty()?0:(int)field(targets.iterator().next(),"users");
        record("targets="+targets.size()+" listeners="+work.size()+" users="+users+" screens="+queue.size());
        require(targets.size()==wanted && work.size()==active && queue.size()==screens && users==active+screens,"shared lifetime");
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        require(ticks<2200,"server timeout "+step);
        var peer=p.server.getPlayerList().getPlayerByName("TraceGuest");
        var g=storage.getGrid();
        if(step==2 && ticks>110) {
            for (var type : List.of("faulthistory.FaultTab", "faulthistory.FaultPanel", "faulthistory.FaultSession",
                    "faulthistory.FaultHistoryAccess", "production.ProductionNetwork", "parallelcheck.ParallelPanel",
                    "parallelcheck.ParallelCheckAccess", "materialtrace.MaterialNetwork", "materialtrace.MaterialTraceAccess",
                    "materialtrace.MaterialSessions", "ordertrace.MaterialOrders", "productiondiag.DiagnosticQuery")) {
                var c=Class.forName("com.gtl.enhancedcore.common."+type,false,MaterialNetChecks.class.getClassLoader());
                record("dedicated "+type+" fields="+c.getDeclaredFields().length+" methods="+c.getDeclaredMethods().length);
            }
            choose(p);
            machines[0].setWorkingEnabled(false);
            key=PatternDetailsHelper.decodePattern(patterns.getFirst(),p.serverLevel()).getInputs()[0].getPossibleInputs()[0].what();
            stock.put(key,10000L);
            marker=ticks;step++;
        } else if(step==3 && ticks-marker>36) {
            for(var viewer:List.of(p,peer))require(MenuOpener.open(MEStorageMenu.TYPE,viewer,MenuLocators.forPart(terminal)),"open ME");
            marker=ticks;step++;
        } else if(step==4 && ticks-marker>20) {
            for(var viewer:List.of(p,peer))require(MaterialTraceAccess.open(viewer,g,key),"open key");
            step++;
        } else if(step==5 && both("armed")) {
            counts(1,2,2);
            submit(p,service,src,0,2048);
            step++;
        } else if(step==6 && plans.getFirst().isDone()) {
            classic=service.getCpus().stream().filter(c->c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            post(service,src,0,classic);
            marker=ticks;step++;
        } else if(step==7 && ticks-marker>20 && both("machine")) {
            var job=IvBuffers.jobs(buffers[0]).getFirst();
            var r=MaterialOrders.receipt(job);
            record("live order "+r.order()+" task="+job.id+" disp="+r.dispatch()+" held="+job.inventory.get(key));
            require(job.inventory.get(key)==4096 && stock.get(key)==5904,"one take for two viewers");
            var data=FTBChunksAPI.api().getManager().getOrCreateData(p);
            data.getTeam().setProperty(FTBChunksProperties.BLOCK_INTERACT_MODE, PrivacyMode.PRIVATE);
            require(data.claim(p.createCommandSourceStack(),new ChunkDimPos(p.serverLevel(),first),false).isSuccess(),"private controller");
            require(!MaterialOrders.visible(peer,machines[0]) && MaterialOrders.visible(p,machines[0]),"revoked");
            mark("claimed");marker=ticks;step++;
        } else if(step==8 && ticks-marker>25 && both("after") && peer==null) {
            counts(1,1,1);
            var e=machines[0].getEnergyContainer();
            e.changeEnergy(e.getEnergyCapacity());
            machines[0].setWorkingEnabled(true);
            marker=ticks;step++;
        } else if (step==9 && ticks-marker>4) {
            var job=IvBuffers.jobs(buffers[0]).getFirst();
            if(!job.active() || job.elapsed==0) {require(ticks-marker<150,"no start "+job.error);return;}
            var snap=com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess.snapshot(machines[0],job.id);
            require(snap!=null && snap.batch()>0 && snap.actual()==job.parallel && job.parallel>0,"server batch");
            record("remaining viewer task="+job.id+" batch="+snap.batch()+" actual="+snap.actual()+" ready="+job.inventory.get(key));
            var e=machines[0].getEnergyContainer();
            e.changeEnergy(-e.getEnergyStored());
            mark("running");marker=ticks;step++;
        } else if (step==10 && has("parallel")) {
            counts(1,1,1);
            long epoch=MaterialTraceAccess.generation(g);
            cable(p.serverLevel(),POS.east(4).south());
            marker=ticks;step++;
            record("connected new network segment, previous generation="+epoch);
            before=epoch;
        } else if(step==11 && ticks-marker>32) {
            long epoch=MaterialTraceAccess.generation(g);
            require(epoch!=before,"changed network membership");
            counts(0,0,0);
            record("PASS two players, one transaction, revocation, disconnect and network change "+epoch);
            mark("success");step++;
        }
    }
    static long before;
    @OnlyIn(Dist.CLIENT)
    static void client(net.minecraft.client.Minecraft mc) throws Exception {
        if(++frames==20) {
            role=dir.endsWith("observer")?"guest":"host";
            mark(role);record("local ready "+role);
        }
        if(frames<20)return;
        if(frames%20==0) {
            var result=dir.getParent().resolve("dedicated").resolve(RUN+".txt");
            if(Files.isRegularFile(result) && Files.readString(result).contains("FAIL"))throw new AssertionError("server failure");
        }
        require(frames<1800,"client timeout "+stageUi+" "+MaterialUiChecks.summary());
        if(++age<12)return;
        var v=MaterialUiChecks.page();
        if(stageUi==0 && MaterialUiChecks.at(Tab.HOLDINGS)) {
            require(v.data().stock()==10000,"initial count");
            MaterialUiChecks.act(mc,"start");
        } else if(stageUi==1 && MaterialUiChecks.at(Tab.TRAIL)) {
            MaterialUiChecks.act(mc,"start");
        } else if(stageUi==2 && MaterialUiChecks.at(Tab.TRAIL) && v.data().active()) {
            mark(role+"armed");
        } else if(stageUi==3 && MaterialUiChecks.at(Tab.TRAIL) && v.data().rows().stream().anyMatch(Row::link)) {
            var hits=v.data().rows();
            require(hits.size()==1 && hits.getFirst().amount().equals("4096"),"one real CPU withdrawal");
            MaterialUiChecks.take(mc,"shared");
            MaterialUiChecks.act(mc,"holdings");
        } else if(stageUi==4 && MaterialUiChecks.at(Tab.HOLDINGS)
                && v.data().rows().stream().anyMatch(r->r.text().getString().contains(tr("ready").getString()))) {
            MaterialUiChecks.take(mc,"before");
            mark(role+"machine");
        } else if(stageUi==5 && has("claimed") && age>42 && MaterialUiChecks.at(Tab.HOLDINGS)) {
            boolean guest="guest".equals(role);
            var rows=v.data().rows();
            boolean found=rows.stream().anyMatch(r->r.text().getString().contains(tr("ready").getString()));
            require(found!=guest,"permission clipping "+MaterialUiChecks.summary());
            if(guest) for(var row:rows)require(!row.detail().getString().contains("gtceu:forge_hammer"),"private recipe");
            MaterialUiChecks.take(mc,"after");
            mark(role+"after");
            if(guest) { record("PASS guest private controller hidden, leaving with active tracking");done=true; }
        } else if(stageUi==6 && has("running") && MaterialUiChecks.at(Tab.HOLDINGS)) {
            var hit=v.data().rows().stream().filter(r->r.link() && r.amount().equals("4096")).findFirst().orElse(null);
            if(hit==null || v.data().rows().stream().noneMatch(r->!r.amount().equals("4096")
                    && r.text().getString().contains(tr("ready").getString()))) return;
            MaterialUiChecks.press(mc,hit.text().getString());
        } else if(stageUi==7 && MaterialUiChecks.at(Tab.ORDER)) {
            require(v.data().scoped(),"default order scope");
            MaterialUiChecks.take(mc,"live-order");
            MaterialUiChecks.act(mc,"ready");
        } else if(stageUi==8 && MaterialUiChecks.at(Tab.TARGET)) {
            MaterialUiChecks.take(mc,"live-task");
            MaterialUiChecks.act(mc,"parallel_short");
        } else if(stageUi==9 && MaterialUiChecks.at(Tab.PARALLEL)) {
            require(!v.data().rows().isEmpty(),"real batch page");
            MaterialUiChecks.take(mc,"live-parallel");mark("parallel");
        } else if(stageUi==10 && has("success") && !com.gtl.enhancedcore.client.materialtrace.MaterialClient.active()) {
            record("PASS owner invalidated by network change");done=true;
        } else return;
        stageUi++;age=0;
    }
}
