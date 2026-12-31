package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.field;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;

import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.*;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.lwjgl.glfw.GLFW;

/**
 * One off/on/reading comparison, independent flat saves, same recipes, CPU placement and inventory.
 * All counters live in the temporary instrumented build. CSV output occurs only after measurement.
 */
final class FaultHistoryPerfChecks {
    static final int MODE = RUN.contains("perf0") ? 0 : RUN.contains("perf1") ? 1 : 2;
    static final int WARM = 760, SAMPLE = 1600;
    static final boolean READING = MODE == 2;
    static volatile int now;
    static volatile boolean pushed, switched;
    static volatile long clicked;
    static long waitingPage;
    static volatile long firstReplyNs, firstReplyFrameNs;
    static Method read;
    static final long[][] ticksData = new long[3600][];
    static final long[][] frameData = new long[16000][3];
    static volatile int framesSeen;
    static int initial;
    static long startNanos, totalTick, lastFrame, start;
    static final Set<IvJob> jobs = Collections.newSetFromMap(new IdentityHashMap<>());
    static final Set<IvJob> cancelling = Collections.newSetFromMap(new IdentityHashMap<>());
    static final long[] eu = new long[2];
    static final boolean[] powered = new boolean[2];
    static final Viewer[] viewers = new Viewer[4];
    static long refund, expectedRefund, returned, aborted, scrolls;
    static boolean realLevel, full, requested;
    static volatile int expired = -1;

    static void init() {
        try { read = Class.forName("com.gtl.enhancedcore.common.faulthistory.FaultTiming").getMethod("read"); }
        catch (ReflectiveOperationException ex) { throw new IllegalStateException("requires audit counters", ex); }
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, FaultHistoryPerfChecks::tickBegin);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, FaultHistoryPerfChecks::tickEnd);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, FaultHistoryPerfChecks::frame);
    }

    private static void tickBegin(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) startNanos = System.nanoTime();
    }
    private static void tickEnd(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !realLevel || done || now < 0 || now >= ticksData.length) return;
        try {
            long end = System.nanoTime();
            long[] values = Arrays.copyOf((long[])read.invoke(null), 36);
            values[32] = end - startNanos;
            values[33] = totalTick == 0 ? 0 : end - totalTick;
            values[34] = jobs.stream().filter(IvJob::active).count();
            values[35] = jobs.stream().mapToLong(v -> v.deliveredOperations).sum();
            ticksData[now] = values;
            totalTick = end;
        } catch (Throwable ex) { fail(ex); }
    }
    private static void frame(TickEvent.RenderTickEvent event) {
        if (!realLevel || event.phase != TickEvent.Phase.END || now < 0 || now >= WARM + SAMPLE || done) return;
        long t=System.nanoTime();
        if (lastFrame > 0 && framesSeen < frameData.length) {
            var data = frameData[framesSeen];
            data[0]=now;
            data[1]=t-lastFrame;
            long c=clicked;
            if(c>0) {data[2]=t-c;clicked=0;}
            if (waitingPage > 0 && Minecraft.getInstance().screen instanceof ProductionScreen meter) {
                var view = field(meter, "faults");
                if (view != null && field(view, "data") instanceof CompoundTag tag && tag.contains("tab")) {
                    firstReplyFrameNs = t-lastFrame;
                    firstReplyNs = t-waitingPage;
                    waitingPage = 0;
                }
            }
            framesSeen++;
        }
        lastFrame=t;
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        if (!realLevel) {
            approach(p);
            initial = ticks;
            realLevel = true;
            record("perf mode=" + MODE + " WARM=" + WARM + " SAMPLE=" + SAMPLE);
        }
        now = ticks - initial;
        int n = now - WARM;
        boolean blackout = n >= 310 && n < 460 || n >= 685 && n < 715;
        for (int i = 0; i < 2; i++) {
            var power = machines[i].getEnergyContainer();
            if (n > 0 && n <= SAMPLE && powered[i]) eu[i] += power.getEnergyCapacity() - power.getEnergyStored();
            charge(i, !blackout);
            powered[i] = !blackout;
            if (n >= 0 && n <= SAMPLE) jobs.addAll(IvBuffers.jobs(buffers[i]));
        }
        if (now == 75) use(p, true);
        if (n == 0) {
            require(IvBuffers.jobs(buffers[0]).isEmpty() && IvBuffers.jobs(buffers[1]).isEmpty(), "warm-up incomplete");
            require(!READING || pushed, "detail did not render before sample");
            if (READING) {
                require(firstReplyNs > 0, "no first page frame");
                record("first page clickToVisibleNs=" + firstReplyNs + " frameNs=" + firstReplyFrameNs);
            }
            start = System.nanoTime();
        }
        if (n == 65 || n == SAMPLE + 50) {
            plans.clear();
            long count = n == 65 ? 2560L : 512L;
            submit(p,service,src,0,count);
            submit(p,service,src,1,count);
            requested = true;
        }
        if (requested && plans.stream().allMatch(Future::isDone)) {
            post(service,src,0,classic);
            post(service,src,1,null);
            requested = false;
        }
        if (READING && n >= 1240 && n < 1550 && n % 20 == 0) {
            for (int i=0; i<viewers.length; i++) {
                if (viewers[i]==null) viewers[i]=new Viewer(p,i);
                require(FaultQueue.offer(viewers[i]), "subscriber queue");
            }
        }
        if (n == 1560 && READING) {
            for (var viewer : viewers) {
                require(viewer.seen, "rank subscription");
                viewer.session.close();
            }
        }
        if (n == SAMPLE) {
            long total = jobs.stream().mapToLong(v -> v.totalOperations).sum();
            long made = jobs.stream().mapToLong(v -> v.completedOperations).sum();
            long sent = jobs.stream().mapToLong(v -> v.deliveredOperations).sum();
            record("steady elapsedMs=" + (System.nanoTime()-start)/1_000_000L + " jobs=" + jobs.size() + " total=" + total
                    + " completed=" + made + " delivered=" + sent + " EU=" + Arrays.toString(eu)
                    + " stock=" + stock + " scrolls=" + scrolls);
            require(total == 5120 && total == made && made == sent && jobs.stream().allMatch(IvJob::done), "operations");
            require(!READING || scrolls >= 40, "scroll count");
            writeSamples();
        }

        if (n > SAMPLE + 51 && n < SAMPLE + 150 && !full) {
            for (var b : buffers) cancelling.addAll(IvBuffers.jobs(b));
            if (cancelling.size() == 2 && cancelling.stream().allMatch(v -> v.active() && v.elapsed > 0)) {
                if (READING) checkReusedCpu(p);
                for (var j : cancelling) {
                    require(j.parallel == 64 && j.completedOperations == 0,"cancel fixture");
                    expectedRefund += j.inventory.values().stream().mapToLong(Long::longValue).sum();
                    aborted += j.parallel;
                }
                var was = new HashMap<>(stock);
                for(int i=0; i<2; i++) IvCancellation.cancel(buffers[i], -1);
                for (var entry : stock.entrySet()) {
                    long old=was.getOrDefault(entry.getKey(),0L);
                    if (entry.getValue()>old) returned += entry.getValue()-old;
                }
                refund = cancelling.stream().mapToLong(v -> v.cancelledOperations).sum();
                record("cancel operations=" + refund + " abortedInFlight=" + aborted + " expectedStock=" + expectedRefund
                        + " returnedStock=" + returned + " remaining=" + cancelling.stream().map(v -> v.refunds).toList());
                require(returned == expectedRefund && expectedRefund > 0 && refund == 1024
                        && cancelling.stream().allMatch(v -> v.cancelled && v.done()),"refund conservation");
                full = true;
            }
        }
        if (n == SAMPLE + 150) {
            require(full,"no cancellation");
            long[] last = ticksData[now-1];
            record("after close queue=" + last[28] + " ranks=" + last[29] + " sessions=" + last[30] + " caughtFailures=" + last[31]);
            require(last[28]+last[29]+last[30]+last[31]==0,"listener release");
            if (READING) use(p,true);
            else {record("PASS performance sample");done=true;}
        }
        if (READING && n > SAMPLE + 250 && n < SAMPLE + 900) {
            long[] last=ticksData[now-1];
            if (last[30]==0 && expired<0) {
                expired=n;
                record("expired " + n + " queue=" + last[28] + " rank=" + last[29] + " sessions=0");
                require(switched && n >= SAMPLE + 785 && last[28]+last[29]+last[31]==0, "expiry");
                writeSamples();
                record("PASS performance sample scrolls=" + scrolls);
                done=true;
            }
        }
        if (n > SAMPLE+900) throw new AssertionError("expiry not reached");
    }
    static void checkReusedCpu(ServerPlayer p) {
        var job=IvBuffers.jobs(buffers[0]).getFirst();
        var current=MaterialOrders.receipt(job);
        var old=jobs.stream().filter(t->t.recipe.id.equals(job.recipe.id)).findFirst().orElseThrow();
        var prior=MaterialOrders.receipt(old);
        var grid=buffers[0].getGrid();
        var link=((appeng.me.cluster.implementations.CraftingCPUCluster)classic).craftingLogic.getLastLink();
        require(!current.order().equals(prior.order()) && current.order().equals(link.getCraftingID())
                && MaterialOrders.live(grid,current.order(),current.plan())
                && !MaterialOrders.live(grid,prior.order(),prior.plan()), "CPU reuse");
        var q=new DiagnosticQuery(p,DiagnosticQuery.Source.METER,33,2,null,0,null,null,null,machines[0],null,0,null,0,0);
        var first=FaultHistoryAccess.latest(q,false);
        var proof=FaultHistoryAccess.detail(q,first.id());
        record("reuse previous="+prior.order()+" actual="+current.order()+" oldTask="+old.id
                +" saved="+proof.stream().map(c->c.getString()).toList());
        require(proof.stream().anyMatch(c->c.getString().contains(old.id.toString())) && proof.stream().anyMatch(c->
                c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t &&
                        t.getKey().equals("gtl_enhancedcore.fault_history.finished")), "real terminal state");
        var session=new FaultSession(true);
        try {
            var menu=session.request(p,machines[0],new Intent(0,0,125,1,Action.OPEN,0),()->true);
            var selected=session.request(p,machines[0],new Intent(menu.getLong("session"),menu.getLong("revision"),
                    125,2,Action.SELECT,0),()->true);
            if (selected.getString("tab").equals("GROUP"))
                selected=session.request(p,machines[0],new Intent(menu.getLong("session"),selected.getLong("revision"),
                        125,3,Action.SELECT,0),()->true);
            require(selected.getString("tab").equals("DETAIL") && (selected.getInt("actions")
                    &(Action.ORDER.mask()|Action.PATTERN.mask()|Action.MATERIAL.mask()|Action.PARALLEL.mask()))==0,
                    "no jumps to reused CPU");
        } finally {session.close();}
        record("PASS old order ended, same classic CPU reused without stale actions");
    }
    static int actionAt;
    static int meterFrames;
    static int latestScroll = -1000;

    static void client(Minecraft mc) {
        if (!(mc.screen instanceof ProductionScreen)) return;
        int n = now - WARM;
        int count = ++meterFrames;
        if (count == 2) {
            mc.options.guiScale().set(2);
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),960,600);
            GLFW.glfwPollEvents();mc.resizeDisplay();
        }
        if (count==5) mouse(mc,10,10);
        if (count==26) {
            clicked=System.nanoTime();
            if (READING) {waitingPage=clicked;press(mc,180,16);}
            else press(mc,40,16);
        }
        if (READING && n < 0) {
            if (count==52) FaultHistoryUiChecks.clickOp(mc,Action.SELECT);
            if (count==75) FaultHistoryUiChecks.clickOp(mc,Action.MORE);
            if (count==103) {
                var page = capture(mc,"warm-evidence");
                require(page!=null && page.getString("tab").equals("EVIDENCE"),"warm detail");
                pushed=true;
            }
        }
        if (n >= 620 && n < 1240 && n-latestScroll >= 10) {
            latestScroll=n;
            int x=(mc.screen.width-310)/2+85;
            int y=(mc.screen.height-228)/2+95;
            mc.screen.mouseScrolled(x,y,scrolls%2==0?-1.0:1.0);
            scrolls++;
        }
        if (n > SAMPLE + 5 && n < SAMPLE + 110) mc.screen.onClose();
        if (READING && n >= SAMPLE+150 && n < SAMPLE+275) {
            int i=++actionAt;
            if (i==10) press(mc,180,16);
            if (i==30) FaultHistoryUiChecks.clickOp(mc,Action.RANK);
            if (i==60) {
                var page=capture(mc,"expire-rank");
                require(page!=null && page.getString("tab").equals("RANK"),"rank expiry setup");
                System.setProperty("gtl.fault.silentClient","true");
                switched=true;
            }
        }
    }
    static final class Viewer implements FaultQueue.Source {
        final FaultSession session = new FaultSession(true);
        final ServerPlayer p;
        final int id;
        long token, revision;
        int sent;
        boolean seen;
        Viewer(ServerPlayer player, int num) {p=player;id=300+num;}
        @Override public void sync(MinecraftServer server) {
            var action = sent==0 ? Action.OPEN : sent==1 ? Action.RANK : Action.POLL;
            var reply = session.request(p,machines[0],new Intent(token,revision,id,++sent,action,0),
                    () -> p.distanceToSqr(machines[0].getPos().getCenter()) <= 64 && p.containerMenu==p.inventoryMenu);
            if (reply!=null) {
                token=reply.getLong("session");
                revision=reply.getLong("revision");
                if (reply.getString("tab").equals("RANK") && reply.getList("rows",10).size()==2) seen=true;
            }
        }
    }
    static void writeSamples() throws Exception {
        var content=new StringBuilder("n,advance,failures,network,queue,runtime,nAdvance,nFault,nNetwork,queueSteps,nRuntime,hReq,hReply,origReq,origReply,hReqB,hReplyB,origReqB,origReplyB,hReqMax,hReplyMax,origReqMax,origReplyMax,devices,active,archived,spans,cost,recent,waiting,ranking,productionSessions,exceptions,serverTick,elapsed,activeJobs,delivered\n");
        for(int i=0;i<ticksData.length;i++) {
            if(ticksData[i]==null)continue;
            content.append(i-WARM);
            for(long v : ticksData[i])content.append(',').append(v);
            content.append('\n');
        }
        Files.writeString(dir.resolve(RUN+"-ticks.csv"),content);
        var framesText=new StringBuilder("n,frame,afterClick\n");
        for (int i=0;i<framesSeen;i++) {
            var f=frameData[i];
            framesText.append(f[0]-WARM).append(',').append(f[1]).append(',').append(f[2]).append('\n');
        }
        Files.writeString(dir.resolve(RUN+"-frames.csv"),framesText);
    }
}
