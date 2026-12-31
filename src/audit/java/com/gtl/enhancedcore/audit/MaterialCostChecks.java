package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Only run by the instrumented, muted test client. The counters do not ship in the game. */
final class MaterialCostChecks {
    static final int MODE=RUN.contains("perf0")?0:RUN.contains("perf1")?1:2;
    static final int WARM=640, N=1240;
    static final AEKey[] other=new AEKey[64], materials=new AEKey[2];
    static final long[] milestones={4864,6016}, expected=new long[2], charged=new long[2];
    static final IvJob[] stopped=new IvJob[2];
    static final long[] snap=new long[17], high=new long[17], energy=new long[2];
    static volatile int segment, ready;
    static volatile AEKey raw;
    static int marker, seq, action, age;
    static boolean registered;
    static Method read, renew, end;
    static long lastFrame, began, lastTick, firstRequest, firstRequestByte, firstPkt, firstByte, finalPkt, finalByte;
    static final Series cold=new Series(), hot=new Series(), direct=new Series(), deferred=new Series(),
            spacing=new Series(), sweep=new Series(), scroll=new Series(), still=new Series(), idle=new Series();
    static final class Series {
        final long[] data=new long[8192];
        int used;
        void add(long ns) { if(used<data.length) data[used++]=ns; }
        void print(String what) {
            long[] copy=Arrays.copyOf(data,used);
            if(used==0) throw new AssertionError(what+" has no samples");
            Arrays.sort(copy);
            record(what+" ns N="+used+" avg="+(Arrays.stream(copy).sum()/used)+" p95="+copy[(95*used+99)/100-1]+" max="+copy[used-1]);
        }
    }
    static void init(ServerPlayer player) throws Exception {
        var probe=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialProbe");
        read=probe.getMethod("read",long[].class,IGrid.class,AEKey.class);
        renew=probe.getMethod("renew",IGrid.class,AEKey.class,int.class);
        end=probe.getMethod("end");
        choose(player);
        set(0,SLOT+1,ItemStack.EMPTY);
        set(1,6,patterns.get(1).copy());
        raw=PatternDetailsHelper.decodePattern(patterns.getFirst(),player.serverLevel()).getInputs()[0].getPossibleInputs()[0].what();
        for(int i=0;i<64;i++) {
            var item=new ItemStack(Items.BRICK);
            item.getOrCreateTag().putInt("audit",i);
            other[i]=AEItemKey.of(item);
            stock.put(other[i],100000L);
        }
        record("perf mode="+MODE+" warm="+WARM+" measure="+N+" target="+raw+" +64 non-targets");
    }
    static void replenish() {
        for(int i=0;i<machines.length;i++) {
            var e=machines[i].getEnergyContainer();
            if(e.getEnergyStored()<e.getEnergyCapacity()/2) {
                long before=e.getEnergyStored();
                e.changeEnergy(e.getEnergyCapacity());
                energy[i]+=e.getEnergyStored()-before;
            }
        }
    }
    static void state(String mark) {
        record(mark+" stock="+stock.get(raw)+" product="+stock.get(outputs.get(0))+","+stock.get(outputs.get(1)));
        for(int i=0;i<2;i++) {
            var e=machines[i].getEnergyContainer();
            record("machine "+i+" EU="+(energy[i]-e.getEnergyStored())+" jobs="+IvBuffers.jobs(buffers[i]).size());
            for(var j:IvBuffers.jobs(buffers[i])) record("total="+j.totalOperations+" remaining="+j.remaining+" running="+j.parallel+
                    " done="+j.completedOperations+" delivered="+j.deliveredOperations+" inventory="+j.inventory+" pending="+j.pending+" refund="+j.refunds);
        }
    }
    // Align the comparison on the same committed operation, independent of the asynchronous plan completion tick.
    static void finish(int i) {
        if(stopped[i]!=null)return;
        var j=IvBuffers.jobs(buffers[i]).getFirst();
        if(j.completedOperations<milestones[i])return;
        require(j.completedOperations==milestones[i] && j.parallel==0,"landmark "+i+" "+j.completedOperations+"/"+j.parallel);
        long before=stock.get(materials[i]);
        long unused=j.inventory.getOrDefault(materials[i],0L);
        require(unused==(16000-milestones[i])*(i==0?2:1),"unspent");
        expected[i]=before+unused;
        charged[i]=energy[i]-machines[i].getEnergyContainer().getEnergyStored();
        record("landmark="+i+" completed="+j.completedOperations+" delivered="+j.deliveredOperations+" pending="+j.pending+
                " inputs="+j.inventory+" EU="+charged[i]);
        stopped[i]=j;
        IvCancellation.cancel(buffers[i],j.slot);
    }
    static void load(IActionSource src, int index) {
        var inv=storage.getGrid().getStorageService().getInventory();
        var mode=Actionable.MODULATE;
        long start=System.nanoTime(), sum=0;
        for(int i=0;i<512;i++) {
            var k=other[i&63];
            sum+=inv.extract(k,1,mode,src);
            sum+=inv.insert(k,1,mode,src);
        }
        long split=System.nanoTime();
        for(int i=0;i<64;i++) {
            sum+=inv.extract(raw,1,mode,src);
            sum+=inv.insert(raw,1,mode,src);
        }
        long stop=System.nanoTime();
        require(sum==1152,"committed 1152");
        if(index>=WARM) { cold.add(split-start); hot.add(stop-split); }
    }

    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        if(step>2)replenish();
        if(step>=7)for(int i=0;i<2;i++)finish(i);
        if(step==2 && ticks>105) {
            for(int i=0;i<2;i++) {
                var m=machines[i];
                require(m.isFormed() && buffers[i].getMainNode().isActive(),"formed");
                energy[i]=m.getEnergyContainer().getEnergyStored();
            }
            init(p);
            marker=ticks;step++;
        } else if(step==3 && ticks-marker>30) {
            require(MenuOpener.open(MEStorageMenu.TYPE,p,MenuLocators.forPart(terminal)),"ME");
            marker=ticks;step++;
        } else if(step==4 && ready==1) {
            submit(p,service,src,0,16000);
            submit(p,service,src,1,16000);
            step++;
        } else if(step==5 && plans.get(0).isDone() && plans.get(1).isDone() && ticks>=250 && ticks%20==10) {
            classic=service.getCpus().stream().filter(c->c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            post(service,src,0,classic);post(service,src,1,null);
            marker=ticks;step++;
        } else if(step==6) {
            int i=ticks-marker-1;
            if(i==60) {
                state("dispatch");
                for(int k=0;k<2;k++) materials[k]=IvBuffers.jobs(buffers[k]).getFirst().inventory.keySet().iterator().next();
                require(!IvBuffers.jobs(buffers[0]).isEmpty() && !IvBuffers.jobs(buffers[1]).isEmpty(),"two real jobs");
            }
            if(i==WARM/2 && MODE==2)renew.invoke(null,storage.getGrid(),raw,8);
            long now=System.nanoTime();
            if(i==WARM) {
                began=now;
                firstPkt=snap[3];firstByte=snap[4];firstRequest=snap[11];firstRequestByte=snap[12];
            }
            segment=i<WARM ? 0 : i<WARM+400 ? 1 : i<WARM+800 ? 2 : 3;
            load(src,i);
            read.invoke(null,snap,storage.getGrid(),raw);
            if(MODE==2 && i>=WARM/2 && snap[8]<9) throw new AssertionError("lost session tick "+i+" "+Arrays.toString(snap));
            if(i>=WARM) {
                for(int k=0;k<high.length;k++)high[k]=Math.max(high[k],snap[k]);
                spacing.add(now-lastTick); direct.add(snap[0]); deferred.add(snap[1]);
            }
            lastTick=now;
            if(i==WARM+N-1) {
                segment=4;
                finalPkt=snap[3];finalByte=snap[4];
                record("elapsed_ns="+(System.nanoTime()-began)+" packets="+(finalPkt-firstPkt)+" bytes="+(finalByte-firstByte)+" requests="+(snap[11]-firstRequest)+" request_bytes="+(snap[12]-firstRequestByte)+" high="+Arrays.toString(high));
                cold.print("1024 non-target");hot.print("128 target");direct.print("job callbacks");deferred.print("service");spacing.print("tick spacing");
                state("end");
                require(high[5]==(MODE==2?1:0),"shared one target");
                require(high[10]<=16384 && high[13]<=4096 && (MODE==2?high[8]==10 && finalPkt-firstPkt>=60 && snap[6]==0 && snap[11]-firstRequest>=9:finalPkt==0 && snap[11]==0),"packet/clients");
                if(MODE==2)end.invoke(null);
                marker=ticks;step++;
            }
        } else if(step==7 && ready==2) {
            p.closeContainer();marker=ticks;step++;
        } else if(step==8) {
            read.invoke(null,snap,storage.getGrid(),raw);
            require(ticks-marker<180,"landmark timeout");
            if(ticks-marker>40 && stopped[0]!=null && stopped[1]!=null) {
                for(int k=0;k<2;k++) {
                    var j=stopped[k];
                    record("settled="+k+" completed="+j.completedOperations+" delivered="+j.deliveredOperations+
                            " refund="+stock.get(materials[k])+" EU="+charged[k]+" remainder="+j.refunds+" pending="+j.pending);
                    require(j.deliveredOperations==milestones[k] && j.refunds.isEmpty() && j.pending.isEmpty() && stock.get(materials[k])==expected[k],"return once "+k);
                }
                record("released="+Arrays.toString(snap));
                require(snap[5]==0 && snap[6]==0 && snap[14]==0 && snap[16]<=128 && snap[3]-finalPkt<=1,"release");
                record("PASS performance mode="+MODE);
                done=true;
            }
        }
    }

    static boolean opening;
    static void render(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof MEStorageScreen<?> host))return;
        final long now=System.nanoTime(),dt=now-lastFrame;
        lastFrame=now;
        if(opening && (MODE!=2 || at(Tab.HOLDINGS))) {
            record("first fully drawn page frame ns="+dt);opening=false;
        }
        if(ready!=1 || dt==now)return;
        int n=segment;
        int width=host.width,height=host.height;
        if(n==1) {
            sweep.add(dt);
            int begin=host.getGuiLeft()+host.getXSize()+4;
            mouse(mc,begin+(seq*17%Math.max(1,width-begin-6)),22+(seq*31)%(height-45));
        } else if(n==2) {
            scroll.add(dt);
            int x=host.getGuiLeft()+66,y=host.getGuiTop()+86;
            mouse(mc,x,y);
            int amount=(seq/6&1)==0?1:-1;
            if(!MinecraftForge.EVENT_BUS.post(new ScreenEvent.MouseScrolled.Pre(host,x,y,amount)))
                host.mouseScrolled(x,y,amount);
        } else if(n==3) {
            mouse(mc,1,1);still.add(dt);
        } else if(n==0) idle.add(dt);
        seq++;
    }
    static void advance() { action++;age=0; }
    static void client(Minecraft mc) {
        if(!registered) {MinecraftForge.EVENT_BUS.addListener(MaterialCostChecks::render);registered=true;}
        if(step<4 || !(mc.screen instanceof MEStorageScreen<?>))return;
        if(ready==1 && segment==4) {
            idle.print("warmup frames");sweep.print("JEI frames");scroll.print("scroll frames");still.print("stay frames");
            if(MODE==2){require(page()!=null && page().data().tab()==Tab.FLOW,"flow stayed open");take(mc,"after");}
            ready=2;return;
        }
        if(ready!=0 || ++age<9)return;
        if(age>160)throw new AssertionError("action="+action+" "+summary());
        if(action==0) {
            root(mc);shot(mc,"normal");
            logKeys(mc);filter(raw);advance();
        } else if(action==1 && age>22) {
            require(hover(mc,raw),"JEI");advance();
        } else if(action==2) {
            opening=true;
            if(MODE==2)trigger(mc);else mouse(mc,1,1);
            advance();
        } else if(action==3 && (MODE!=2 || at(Tab.HOLDINGS))) {
            if(MODE==2)act(mc,"start");advance();
        } else if(action==4 && (MODE!=2 || at(Tab.TRAIL))) {
            if(MODE==2)press(mc,tr("window",1).getString());advance();
        } else if(action==5 && (MODE!=2 || at(Tab.TRAIL))) {
            if(MODE==2)act(mc,"start");advance();
        } else if(action==6 && (MODE!=2 || at(Tab.TRAIL) && page().data().active())) {
            if(MODE==2)act(mc,"flow");advance();
        } else if(action==7 && (MODE!=2 || at(Tab.FLOW))) {
            shot(mc,"measured");ready=1;advance();
        }
    }
}
