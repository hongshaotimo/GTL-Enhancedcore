package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.*;
import com.gtl.enhancedcore.common.grid.FaultGrid;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Real restart of the task's own scratch save. The harness refuses all other level names. */
final class FaultHistoryReloadChecks {
    static final boolean RELOAD_TEST=RUN.startsWith("fieldfaultreload");
    static volatile int ui;
    static volatile int pick;
    static int replaced;
    static UUID prior;
    static long closed;

    static DiagnosticQuery query(ServerPlayer p,MetaMachine m) {
        return new DiagnosticQuery(p,DiagnosticQuery.Source.METER,11,1,null,0,null,null,null,m,null,0,null,0,0);
    }
    static void server(ServerPlayer p) {
        require(RELOAD_TEST && ticks<1200,"reload check timeout");
        var level=p.serverLevel();
        var pos=new BlockPos(160,82,17);
        if(replaced!=0) {
            if(ticks-replaced<50)return;
            var old=machines[0];
            var m=MetaMachine.getMachine(level,pos);
            var id=FaultGrid.identity(m);
            require(m!=null && m!=old && id!=null && !id.equals(prior), "replacement identity");
            require(FaultHistoryAccess.summary(query(p,old))==null
                    && FaultHistoryAccess.detail(query(p,m),closed).isEmpty(),"historical target must expire");
            record("PASS old id="+prior+" new id="+id+" stale target inaccessible, no inherited incident");
            done=true;
            return;
        }
        for(int i=0;i<2;i++) {
            var m=MetaMachine.getMachine(level,pos.east(32*i));
            if(m instanceof WorkableElectricMultiblockMachine controller && controller.isFormed()){
                machines[i]=controller;
                charge(i,true);
            }
        }
        if(machines[0]==null || machines[1]==null)return;
        if(ui==0 && ticks>70) {
            prior=FaultGrid.identity(machines[0]);
            for (int i=0; i<2; i++) {
                var q=query(p,machines[i]);
                var rows=FaultHistoryAccess.page(q,0,6).rows();
                var coverage=FaultHistoryAccess.coverage(q);
                record("reload "+i+" coverage="+coverage+" history="+rows.stream().map(r->r.id()+"/"+r.text().getString()).toList());
                require(coverage!=null && coverage.observedMillis()<120000 && coverage.unknownMillis()>3400000,"offline interval");
                var first=rows.stream().filter(r->!r.active() && "ENERGY".equals(r.reason())
                        && r.atMillis()<System.currentTimeMillis()-120000).findFirst().orElseThrow();
                require(first.durationMillis()>2000 && first.durationMillis()<6000,"duration after restart");
                record("restored detail "+FaultHistoryAccess.detail(q,first.id()).stream().map(c->c.getString()).toList());
                if(i==0) {
                    pick=rows.indexOf(first);
                    closed=first.id();
                }
            }
            approach(p);
            since=ticks;
            ui=1;
        } else if(ui==1 && ticks-since>40) {
            use(p,true);ui=2;
        } else if(ui==3 && p.containerMenu==p.inventoryMenu) {
            var state=level.getBlockState(pos);
            require(state.is(machines[0].getDefinition().getBlock()),"only scratch machine");
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos,state);
            if(MetaMachine.getMachine(level,pos) instanceof IMachineLife life) life.onMachinePlaced(p,ItemStack.EMPTY);
            replaced=ticks;
        }
    }
    static void client(Minecraft mc) {
        if(ui!=2 || !(mc.screen instanceof ProductionScreen))return;
        int n=++wait;
        if(n==15)press(mc,182,15);
        if(n==40)capture(mc,"restored-list");
        if(n==44)FaultHistoryUiChecks.select(mc,SELECT,pick);
        if(n==62){
            var frame=capture(mc,"restored-detail");
            require(frame!=null && (frame.getInt("actions")&(ORDER.mask()|PATTERN.mask()|MATERIAL.mask()))==0,
                    "replayable capability");
        }
        if(n==68)FaultHistoryUiChecks.clickOp(mc,ACTIONS);
        if(n==86)capture(mc,"restored-actions");
        if(n==94 || n==110)FaultHistoryUiChecks.clickOp(mc,BACK);
        if(n==130)FaultHistoryUiChecks.clickOp(mc,STATS);
        if(n==150 || n==173 || n==196) {
            int index=n==150?2:n==173?0:1;
            var view=capture(mc,"stats-"+index);
            require(view!=null && view.getString("tab").equals("STATS") && view.getInt("window")==index,
                    "server interval selection");
            if(n!=196)FaultHistoryUiChecks.select(mc,WINDOW,(index+1)%3);
        }
        if(n==202){mc.screen.onClose();ui=3;}
    }
}
