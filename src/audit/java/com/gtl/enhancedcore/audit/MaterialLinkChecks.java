package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/** Real paid inputs, a real energy interruption and recovery of a single identified dispatch. */
final class MaterialLinkChecks {
    static final boolean RUNNING=RUN.contains("joint");
    static boolean halt;
    static volatile int phase;
    static int clock, pages;
    static UUID task;
    static long batch, doneBefore, deliveredBefore, paid;
    static DiagnosticQuery make(ServerPlayer p, IvJob j, UUID dispatch, long b) {
        var r=MaterialOrders.receipt(j);
        var g=storage.getGrid();
        return new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,1,1,g,MaterialTraceAccess.generation(g),
                r.order(),r.plan(),dispatch,machines[0],j.id,b,MaterialGameChecks.raw,0,0);
    }
    static void confirm(ServerPlayer p, IvJob j, boolean active) {
        var r=MaterialOrders.receipt(j);
        var q=make(p,j,r.dispatch(),batch);
        var fault=FaultHistoryAccess.summary(q);
        var parallel=ParallelCheckAccess.snapshot(machines[0],j.id);
        var material=MaterialTraceAccess.summary(q);
        var current=ParallelCheckAccess.summary(q);
        record("same batch active="+active+" order="+r.order()+" plan="+r.plan()+" dispatch="+r.dispatch()+
                " task="+task+" batch="+batch+" material="+(material==null?"?":material.reason()+"/"+material.batch())+
                " parallel="+parallel+" fault="+(fault==null?"?":fault.id()+"/"+fault.reason()+"/"+fault.active()+"/"+fault.durationMillis()));
        require(fault!=null && fault.active()==active && "ENERGY".equals(fault.reason()),"fault");
        if(active) {
            require(current!=null && current.batch()==batch && parallel!=null && task.equals(parallel.task()),"same parallel");
            require(material!=null && material.batch()==batch && task.equals(material.task()),"same material batch");
        }
        for(var wrong:new DiagnosticQuery[]{make(p,j,UUID.randomUUID(),batch),make(p,j,r.dispatch(),batch+12345),
                new DiagnosticQuery(p,q.source(),0,q.revision(),q.grid(),q.generation(),q.order(),q.plan(),
                        q.dispatch(),q.machine(),q.task(),batch,q.key(),0,0),
                new DiagnosticQuery(p,q.source(),1,-1,q.grid(),q.generation(),q.order(),q.plan(),
                        q.dispatch(),q.machine(),q.task(),batch,q.key(),0,0),
                new DiagnosticQuery(p,q.source(),1,1,q.grid(),q.generation(),q.order(),q.plan(),
                        q.dispatch(),q.machine(),q.task(),batch,q.key(),200,100)}) {
            require(MaterialTraceAccess.summary(wrong)==null && ParallelCheckAccess.summary(wrong)==null
                    && FaultHistoryAccess.summary(wrong)==null,"foreign join");
        }
    }
    static boolean arm(ServerPlayer p) {
        if(!RUNNING)return true;
        var job=IvBuffers.jobs(buffers[0]).getFirst();
        if(phase==0) {
            machines[0].setWorkingEnabled(true);
            phase=1;
        }
        if(phase==1) {
            require(ticks-MaterialGameChecks.firstTick<160,"start refused "+job.error);
            if(!job.active() || job.elapsed==0)return false;
            var r=MaterialOrders.receipt(job);
            task=job.id;
            batch=ParallelCheckAccess.batch(machines[0],job.id);
            doneBefore=job.completedOperations;deliveredBefore=job.deliveredOperations;
            paid=job.parallel;
            var grid=storage.getGrid();
            var key=MaterialGameChecks.raw;
            var c=MaterialOrders.inspect(p,grid,key,r.order(),r.plan(),Long.MAX_VALUE).cpus().getFirst();
            record("joint CPU held="+c.stored()+" sent="+r.inputs().get(key)+" ready="+job.inventory.get(key)+
                    " cumulative paid="+(r.inputs().get(key)-job.inventory.get(key))+" this batch used="+(2*paid)+
                    " actual="+paid+" elapsed="+job.elapsed+"/"+job.duration+" completed="+doneBefore+" delivered="+deliveredBefore);
            require(c.stored()==0 && batch>0 && r.inputs().get(key)==job.inventory.get(key)+2*(doneBefore+paid),"conservation");
            var e=machines[0].getEnergyContainer();
            e.changeEnergy(-e.getEnergyStored());
            halt=true;clock=ticks;phase=2;
        }
        if(ticks-clock<=24)return false;
        require(job.error.endsWith("power") && job.completedOperations==doneBefore,"cut after paid");
        confirm(p,job,true);phase=3;
        return true;
    }

    static void recover(ServerPlayer p) {
        if(phase==4) { halt=false;phase=5;clock=ticks; }
        if(phase!=5 && phase!=6)return;
        var j=IvBuffers.jobs(buffers[0]).getFirst();
        require(task.equals(j.id) && ticks-clock<150,"recovery transition");
        if(phase==5 && ticks-clock>=5 && !j.error.endsWith("power")) {
            confirm(p,j,false);
            phase=6;
        }
        if(phase==6 && j.deliveredOperations>deliveredBefore) {
            record("recovered batch="+batch+" completed="+(j.completedOperations-doneBefore)+
                    " delivered="+(j.deliveredOperations-deliveredBefore)+" pending="+j.pending);
            require(j.completedOperations-doneBefore==paid && j.deliveredOperations-deliveredBefore==paid,"one actual delivery");
            phase=7;
        }
    }
    static int rankStep;
    static String selectedBatch;
    static boolean drill(Minecraft mc) {
        if (!RUNNING || rankStep>=7) return false;
        if (rankStep==0 && at(Tab.FLOW)) {
            var label=page().data().rows().stream().filter(Row::link).findFirst().orElseThrow().text().getString();
            boolean shown=false;
            for (var c:(java.util.List<?>)field(content(),"cells")) {
                var tips=(java.util.List<?>)field(c,"tip");
                if (field(c,"action")!=null && !tips.isEmpty() &&
                    ((net.minecraft.network.chat.Component)tips.getFirst()).getString().equals(label)) shown=true;
            }
            if (!shown) {
                net.minecraftforge.client.ForgeHooksClient.onScreenKeyPressedPre(mc.screen,org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN,0,0);
                return true;
            }
            take(mc,"rank");press(mc,label);
        } else if (rankStep==1 && at(Tab.RANK)) {
            take(mc,"work");
            var row=page().data().rows().stream().filter(Row::link).findFirst().orElseThrow();
            require(Long.parseLong(row.amount())>=256,"machine produced several batches");
            press(mc,row.text().getString());
        } else if (rankStep==2 && at(Tab.RANK)) {
            take(mc,"batches");
            var rows=page().data().rows();
            require(rows.size()>=2 && rows.stream().allMatch(r->r.link() && r.amount().equals("128")),"actual paid per batch");
            var selected=rows.get(1);
            var number=java.util.regex.Pattern.compile("[0-9]{10,}").matcher(selected.detail().getString());
            require(number.find(),"batch identifier");
            selectedBatch=number.group();
            press(mc,selected.text().getString());
        } else if (rankStep==3 && at(Tab.TARGET)) {
            take(mc,"historical");
            var first=page().data().rows().getFirst();
            require(first.amount().equals("128") && first.text().getString().contains(tr("consumed").getString())
                    && first.detail().getString().contains(selectedBatch),"selected actual consumption in first row");
            escape(mc);
        } else if ((rankStep==4 || rankStep==5) && at(Tab.RANK)) {
            escape(mc);
        } else if (rankStep==6 && at(Tab.FLOW)) {
            record("PASS machine, task total, individual batch, paid material and return");
        } else return true;
        rankStep++;
        MaterialGameChecks.age=0;
        return true;
    }
    static boolean browse(Minecraft mc) {
        if(!RUNNING || pages==6)return false;
        if(pages==0 && at(Tab.TARGET)) {
            take(mc,"joint");act(mc,"parallel_short");pages++;
        } else if(pages==1 && at(Tab.PARALLEL)) {
            take(mc,"parallel");require(!page().data().rows().isEmpty(),"parallel rows");escape(mc);pages++;
        } else if(pages==2 && at(Tab.TARGET)) {
            act(mc,"fault_short");pages++;
        } else if(pages==3 && at(Tab.FAULTS)) {
            take(mc,"fault");
            var row=page().data().rows().stream().filter(Row::link).findFirst().orElseThrow();
            press(mc,row.text().getString());pages++;
        } else if(pages==4 && at(Tab.DETAIL)) {
            take(mc,"cause");require(!page().data().rows().isEmpty(),"fault cause");
            phase=4;escape(mc);pages++;
        } else if(pages==5 && phase==7 && at(Tab.FAULTS)) {
            take(mc,"recovery");escape(mc);pages++;
        } else return true;
        MaterialGameChecks.age=0;
        return true;
    }
}
