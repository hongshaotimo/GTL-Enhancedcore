package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.ParallelCheckClientChecks.*;
import com.gtl.enhancedcore.common.parallelcheck.*;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Dedicated scratch profile. The optional sampler exists in a separate instrumented test build only. */
final class ParallelCheckPerfChecks {
    static final boolean RUNNING = RUN.startsWith("fieldparallelperf");
    static final int MODE = RUNNING ? RUN.charAt("fieldparallelperf".length())-'0' : -1;
    static final int FIRST = 620, LAST = 1840;
    static volatile int turn;
    private static final long[] totals = new long[25], peaks = new long[25];
    private static final long[][] sample = new long[10][LAST-FIRST];
    private static final long[] render = new long[16000], scroll = new long[8000], stationary = new long[8000];
    private static Method read;
    private static int opens, renders, scrolling, staying, score;
    private static long clock, begin, last, first, firstFrame, requestTime, openTime;
    private static int controllers, settled;
    private static boolean opened, closed, photographed, retryPosted;
    private static IvJob cancelled;
    private static int cancelledAt, stress;
    private static appeng.api.stacks.AEKey cancelKey;
    private static long original, refundable;
    private static volatile int view;
    private static int prev=-1, lastAttempt=-100, followAttempt=-100, scrollSuccess, lastPage = -1;
    private static final ArrayList<IvJob> pinned = new ArrayList<>();
    static void init() {
        if (!RUNNING) return;
        MinecraftForge.EVENT_BUS.addListener(ParallelCheckPerfChecks::draw);
        MinecraftForge.EVENT_BUS.addListener(ParallelCheckPerfChecks::startTick);
    }
    static void configure() throws Exception {
        var timing=Class.forName("com.gtl.enhancedcore.common.parallelcheck.ParallelTiming");
        timing.getMethod("mode",boolean.class).invoke(null,MODE!=0);
        read=timing.getMethod("read",Object.class);
        record("perf mode="+MODE+" warm ticks="+FIRST+" stable="+(LAST-FIRST));
    }
    static void startTick(TickEvent.ServerTickEvent event) {
        if (event.phase==TickEvent.Phase.START) clock=System.nanoTime();
    }
    static void draw(TickEvent.RenderTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || turn<=0) return;
        long now=System.nanoTime(), dt=now-last;
        if (last!=0 && turn>=FIRST && turn<LAST) {
            if(renders<render.length) render[renders++]=dt;
            if(turn<FIRST+400 && scrolling<scroll.length) scroll[scrolling++]=dt;
            if(turn>=FIRST+400 && staying<stationary.length) stationary[staying++]=dt;
        }
        if (firstFrame==0 && view==4) {
            firstFrame=dt;
            openTime=now-requestTime;
        }
        last=now;
    }
    static void profile(ServerPlayer p) throws Exception {
        long end=System.nanoTime(), elapsed=end-clock;
        int t=turn=ticks-since;
        var m=machines[0];
        var values=(long[])read.invoke(null,stress>0?machines[1]:m);
        if (stress>0) {pressure(t-stress,values,elapsed);return;}
        if (t==1) {
            pinned.addAll(IvBuffers.jobs(buffers[0]));
            require(pinned.size()==2,"two");
            open(p,true);
        }
        for(int i=0;i<values.length;i++) peaks[i]=Math.max(peaks[i],values[i]);
        for(int i=7;i<=13;i++) totals[i]+=values[i];
        if(t==75 && MODE==2) open(p,false);
        if(t==FIRST)begin=end;
        if(t>=FIRST && t<LAST) {
            int index=t-FIRST;
            for(int i=0;i<=3;i++) sample[i][index]=values[i];
            sample[4][index]=elapsed;
            for(int i=0;i<5;i++)sample[5+i][index]=values[20+i];
            for(int i=4;i<=5;i++) totals[i]+=values[i];
            if(view==4)score++;
            if(view!=0)controllers++;
        }
        if(t==LAST) {
            double seconds=(end-begin)/1e9;
            record("seconds="+seconds+" samples="+(LAST-FIRST)+" inDetail="+score+" pages="+controllers+
                    " messages="+totals[4]+" payloadBytes="+totals[5]+" maxPayload="+peaks[6]+" messages/s="+totals[4]/seconds+" bytes/s="+totals[5]/seconds);
            for(int i=0;i<5;i++) describe(List.of("direct","deferred","engine","pages","tick").get(i),sample[i],sample[i].length);
            var actualPages=Arrays.stream(sample[3]).filter(v->v>0).toArray();
            describe("active-pages",actualPages,actualPages.length);
            long over=Arrays.stream(sample[1]).filter(v->v>300000L).count();
            record("deferred above 0.30 ms ticks="+over);
            if(MODE==2)for(int i=0;i<5;i++){
                var measured=Arrays.stream(sample[5+i]).filter(v->v>0).toArray();
                describe(List.of("sheet","serialize","links","valid","text").get(i),measured,measured.length);
            }
            describe("frames",render,renders); describe("scroll",scroll,scrolling); describe("still",stationary,staying);
            record("first detail frame (ns)="+firstFrame+" from click (ns)="+openTime+" detail clicks="+opens);
            record("scroll transitions="+scrollSuccess+" followAttempt="+followAttempt);
            if (MODE==2) require(score>1200 && totals[4]>1 && peaks[6]<16384 && scrollSuccess>10,"detail load");
            else require(controllers==0 && totals[4]==0,"unattended");
        }
        if(t==LAST+50) {
            record("after close watches="+values[15]+" hosts="+values[14]+" active="+values[16]+" ended="+values[17]);
            require(values[15]==0,"subscription expiry");
        }
        if(t==LAST+55 && MODE==2) {
            var q = new DiagnosticQuery(p,DiagnosticQuery.Source.METER,11,7,null,0,null,null,null,m,null,0,null,0,0);
            var summary=ParallelCheckAccess.summary(q);
            record("meter matched at close "+(summary==null?"none":summary.recent()));
        }
        if (MODE==2 && t>=LAST+60 && t<LAST+120) {
            long mark=System.nanoTime();
            for(int i=0;i<8;i++) ParallelCheckAccess.observe(m);
            first+=System.nanoTime()-mark;
            if(t==LAST+119)record("simulated 8 renewals (same machine, not eight clients) mean ns/t="+first/60+" observers="+values[15]);
        }
        if (t>3500 && settled==0) throw new AssertionError("orders did not settle in time");
        if (settled == 0 && t >= 2075 && pinned.stream().allMatch(IvJob::done) && values[16]==0) {
            settled=t;
            record("peak hosts="+peaks[14]+" watches="+peaks[15]+" jobs="+peaks[16]+" history="+peaks[17]+" samples="+peaks[19]+" errors="+peaks[18]);
            record("completion active="+values[16]+" watches="+values[15]+" history="+values[17]+" starts="+totals[7]+" spent="+totals[8]+
                    " completedBatches="+totals[9]+" produced="+totals[10]+" workParallelTicks="+totals[11]+" energy="+totals[12]+" delivered="+totals[13]);
            for(var j:pinned)record("actual slot="+(j.slot+1)+" completed="+j.completedOperations+" delivered="+j.deliveredOperations+
                    " balance="+j.inventory+" cancelled="+j.cancelledOperations+" refunds="+j.refunds+" pending="+j.pending);
            require(pinned.stream().allMatch(j->j.completedOperations==16000 && j.deliveredOperations==16000 && j.done()),"settled");
            require(peaks[18]==0 && totals[8]==48000 && totals[10]==32000 && totals[13]==32000,"same IO");
            require(values[15]==0 && values[16]==0,"released");
            var sequence=(String)read.getDeclaringClass().getMethod("commits").invoke(null);
            record("chance calls and commit order "+sequence);
            require(sequence.startsWith("400 ") && sequence.substring(4).split(",").length==200,"rolls and commits");
        }
        if(settled > 0 && t>=settled+5 && t<settled+225) {
            int index=t-settled-5;
            sample[0][index]=values[0]; sample[1][index]=values[2]; sample[2][index]=elapsed;
        }
        if(settled > 0 && t==settled+225) {
            describe("idle-direct",sample[0],220); describe("idle-engine",sample[1],220); describe("idle-tick",sample[2],220);
            // Independent, post-sample cancellation. Production counters above cover only the first 200 commits.
            plans.clear();
            cancelKey = IvRecipeInputs.outputs(pinned.getFirst().recipe.inputs).keySet().iterator().next();
            int index = pinned.getFirst().slot - SLOT;
            original = IvRecipeInputs.outputs(pinned.getFirst().recipe.inputs).get(cancelKey) * 640;
            stock.put(cancelKey,original);
            stock.put(outputs.get(index),0L);
        }
        if (settled>0 && t>=settled+250) {
            var service = storage.getGrid().getCraftingService();
            var source = appeng.api.networking.security.IActionSource.ofPlayer(p);
            if (plans.isEmpty()) submit(p,service,source,pinned.getFirst().slot-SLOT,640);
            else if (!retryPosted && plans.getFirst().isDone()) {
                post(service,source,0,null);
                retryPosted = true;
            } else if (retryPosted && cancelled == null) {
                var jobs = IvBuffers.jobs(buffers[0]);
                if (!jobs.isEmpty() && jobs.getFirst().active()) {
                    cancelled=jobs.getFirst(); cancelledAt=t;
                    refundable=cancelled.inventory.getOrDefault(cancelKey,0L);
                    record("before cancel slot="+(cancelled.slot+1)+" total="+cancelled.totalOperations+
                            " actual="+cancelled.parallel+" unused="+refundable+" beforeStock="+stock.get(cancelKey));
                    require(cancelled.totalOperations==640&&cancelled.parallel==320&&refundable==original/2,"nontrivial refund");
                    IvCancellation.cancel(buffers[0],cancelled.slot);
                }
            }
            if (cancelled != null && t>=cancelledAt+25) {
                record("after cancel unusedReturned="+stock.get(cancelKey)+" cancelledOps="+cancelled.cancelledOperations+
                        " delivered="+cancelled.deliveredOperations+" refunds="+cancelled.refunds+" completed="+cancelled.completion);
                require(cancelled.cancelledOperations==640 && cancelled.refunds.isEmpty() && cancelled.completion.isEmpty()
                        && stock.get(cancelKey)==refundable && cancelled.deliveredOperations==0,"return unused inputs exactly once");
                stress=t;
                set(1,SLOT,patterns.get(pinned.getFirst().slot-SLOT).copy());
            }
            if (t>settled+550) throw new AssertionError("refund did not settle");
        }
    }
    // Post-sample pressure on the second machine. Supply only the explicit dispatch counters. No CPU id is invented.
    private static void pressure(int t, long[] values, long elapsed) {
        var h=machines[1];
        var b=buffers[1];
        if(t>=30 && t<46) {
            var pattern=((IvBufferMethods)(Object)b).iv$realPattern(SLOT,b.getPatternInventory().getStackInSlot(SLOT));
            require(pattern!=null,"pressure pattern");
            for(int i=0;i<8;i++) {
                var input=new appeng.api.stacks.KeyCounter();
                input.add(cancelKey, (original/640)*(1L<<32));
                require(b.pushPattern(pattern,new appeng.api.stacks.KeyCounter[]{input}),"bulk push "+IvBuffers.state(b).message);
            }
        }
        if (t==50) {
            record("stress staged jobs="+IvBuffers.jobs(b).size()+" physical energy="+h.getEnergyContainer().getEnergyStored());
            require(IvBuffers.jobs(b).size()==128,"128 queued");
        }
        if (t>=90 && t<330) {
            int i=t-90;
            sample[0][i]=values[0];sample[1][i]=values[2];sample[2][i]=elapsed;
        }
        if (t==330) {
            var jobs=IvBuffers.jobs(b);
            describe("stress-direct",sample[0],240);describe("stress-engine",sample[1],240);describe("stress-tick",sample[2],240);
            record("stress 128 accepted, operations/job="+jobs.getFirst().totalOperations+
                    " active="+jobs.stream().filter(IvJob::active).count()+" sumParallel="+jobs.stream().mapToLong(j->j.parallel).sum()+
                    " reasons="+jobs.stream().collect(java.util.stream.Collectors.groupingBy(j->j.error,java.util.stream.Collectors.counting()))+
                    " retained="+values[16]+" errors="+values[18]);
            require(values[18]==0 && values[16]<=64 && jobs.size()==128
                    && jobs.stream().allMatch(j->j.totalOperations==(1L<<32)&&!j.error.isEmpty()), "stalled candidates");
            if (MODE!=0) {
                try { read.getDeclaringClass().getMethod("demand",Object.class,int.class).invoke(null,h,31); }
                catch(Exception e){throw new AssertionError(e);}
            }
        }
        if (t==335 && MODE!=0) {
            try {
                var ids=(UUID[])read.getDeclaringClass().getMethod("demand",Object.class,int.class).invoke(null,h,31);
                require(ids.length==4&&new HashSet<>(List.of(ids)).size()==4,"last page");
                for(var id:ids) require(ParallelCheckAccess.snapshot(h,id)!=null,"page snapshot");
                record("page 32 observed="+ids.length+" live="+values[16]);
            }catch(Exception e){throw new AssertionError(e);}
        }
        if(t==385) {
            record("released sparse page, retained="+values[16]);
            require(values[16]<=64,"drop on expiry");
            chanceCheck();
            record("PERF PASS mode="+MODE);
            done=true;
        }
    }
    // Last action of a disposable, single-purpose audit process. No live task, network pattern,
    // registry recipe or server workload is edited. Seeding is confined to this exit-only test.
    private static void chanceCheck() {
        if (!RUNNING || !Boolean.getBoolean("gtl.parallel.disposableChance")) return;
        var originalRecipe=pinned.getFirst().recipe;
        var trial=originalRecipe.copy();
        var key=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        var source=trial.outputs.get(key).getFirst();
        require(trial.outputs!=originalRecipe.outputs && source.maxChance>1,"isolated recipe clone");
        var lottery=new com.gregtechceu.gtceu.api.recipe.content.Content(source.content,source.maxChance/2,source.maxChance,
                0,source.slotName,source.uiName);
        trial.outputs.put(key,new ArrayList<>(List.of(lottery)));
        var inputs=IvRecipeInputs.outputs(trial.inputs);
        var before=Map.copyOf(inputs);
        var proof=new LongAllocation.Proof<appeng.api.stacks.AEKey>();
        var results=new String[2];
        for (int with=0;with<2;with++) {
            var outcomes=new StringBuilder(128);
            com.gregtechceu.gtceu.api.GTValues.RNG.setSeed(2026123102L);
            for(int n=0;n<128;n++) {
                proof.clear();
                long fit=IvRecipeInputs.maxParallel(trial.inputs,inputs,Map.of(),4,with==0?null:proof);
                require(fit==1 && inputs.equals(before),"unchanged admission");
                var rolled=org.gtlcore.gtlcore.api.recipe.IParallelLogic.getRecipeOutputChance(machines[0],trial);
                outcomes.append(IvRecipeInputs.outputs(rolled.outputs).isEmpty()?'0':'1');
            }
            results[with]=outcomes.toString();
        }
        record("exit lottery seed=2026123102 without="+results[0]+" with="+results[1]);
        require(results[0].equals(results[1]) && results[0].contains("0") && results[0].contains("1"),"seeded GT roll order");
    }
    private static void describe(String what,long[] measured,int count) {
        if(count==0){record(what+" no samples");return;}
        var sort=Arrays.copyOf(measured,count);Arrays.sort(sort);
        long sum=0; for(long v:sort) sum+=v;
        record(what+" ns n="+count+" avg="+sum/count+" P95="+sort[(int)Math.ceil(count*.95)-1]+" max="+sort[count-1]);
    }
    static void client(Minecraft mc) {
        if(MODE!=2 || turn<80 || closed)return;
        var page=panel02(mc);
        if(turn>=LAST) {
            if(mc.screen!=null) mc.screen.onClose();
            view=0;closed=true;return;
        }
        if(page==null) {
            if(!opened && turn>=100 && mc.player.containerMenu instanceof com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer) {
                mouse(mc,30,20); side(mc);opened=true;
            }
            return;
        }
        var data=page.frame();
        if(data==null)return;
        view=data.mode();
        if (turn>130 && data.mode()==1 && turn-lastAttempt>=12 && turn<FIRST) {
            lastAttempt=turn;requestTime=System.nanoTime();opens++;press(mc,85,38);
        } else if (turn>150 && data.mode()==4 && data.accepts(ParallelPanel.LIVE) && turn-followAttempt>=12 && turn<FIRST) {
            followAttempt=turn; ParallelCheckFuelChecks.button(mc,ParallelPanel.LIVE);
        }
        if(turn>=FIRST && turn<FIRST+400 && data.page()!=lastPage) {lastPage=data.page();scrollSuccess++;}
        if(turn!=prev && turn>=FIRST && turn<FIRST+400 && (turn-FIRST)%4==0 && data.mode()==4) {
            prev=turn;
            double delta=data.page()==0 ? -1 : 1;
            int x=page.getPositionX()+97,y=page.getPositionY()+100;
            mouse(mc,x,y);
            mc.screen.mouseScrolled(x,y,delta);
        }
        if(turn>FIRST+401 && turn<FIRST+410) mouse(mc,20,20);
        if(!photographed && turn>=500 && turn<FIRST) {photographed=true;capture(mc,"detail-perf");}
    }
}
