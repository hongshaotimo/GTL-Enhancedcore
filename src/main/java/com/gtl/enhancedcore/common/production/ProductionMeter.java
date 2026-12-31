package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.recipe.MachineDiagnostics;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.math.BigInteger;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** One complete server tick per sample, regardless of the number of successful orders in that tick. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class ProductionMeter {
    static final int WINDOW=1200;
    private static final Map<UUID,Sample> active=new HashMap<>();
    private static final Map<UUID,Report> last=new HashMap<>();
    private static final Map<MetaMachine,List<Sample>> watched=new IdentityHashMap<>();
    private ProductionMeter(){}
    public static boolean watching(){return !watched.isEmpty();}
    public static boolean watching(Object machine){return watching()&&watched.containsKey(machine);}
    static final class Count {
        BigInteger used=BigInteger.ZERO,done=BigInteger.ZERO,out=BigInteger.ZERO,me=BigInteger.ZERO,prior=BigInteger.ZERO;
    }
    static final class Report {
        final String address;
        final Map<AEKey,Count> amounts=new LinkedHashMap<>();
        final Map<String,Integer> states=new LinkedHashMap<>();
        int ticks,batches,crossing,unfinished;
        boolean unknownME,unknownEU,unknownInput,unknownOutput,unknownCapacity;
        BigInteger energy=BigInteger.ZERO,parallel=BigInteger.ZERO,threads=BigInteger.ZERO,
                maxParallel=BigInteger.ZERO,maxThreads=BigInteger.ZERO;
        String state="recording";
        long elapsed;
        Report(WorkableMultiblockMachine m){
            address=m.getLevel().dimension().location()+" "+m.getPos().toShortString();
            unknownME=!(m instanceof OreCenterMachine)&&(!m.isFormed()||!ProductionChecks.isolated(m));
        }
        Count of(AEKey key){return amounts.computeIfAbsent(key,k->new Count());}
    }
    private static final class Sample {
        final UUID player;
        final WorkableMultiblockMachine machine;
        final Report report;
        final Set<Object> paid=new HashSet<>();
        final Map<Object,Map<AEKey,Long>> undelivered=new HashMap<>();
        final Map<Object,long[]> workers=new HashMap<>();
        BigInteger local=BigInteger.ZERO,grid=BigInteger.ZERO;
        boolean hasGridReceipt,touched,unverifiedEnergy;
        long begin;
        Sample(UUID player,WorkableMultiblockMachine machine){
            this.machine=machine;this.player=player;this.report=new Report(machine);
        }
        void consume(Object id,Map<? extends AEKey,Long> stock){
            paid.add(id);stock.forEach((key,n)->{
                var count=report.of(key);count.used=count.used.add(BigInteger.valueOf(n));
            });
        }
        void complete(Object id,Map<? extends AEKey,Long> stock,boolean direct) {
            if(!paid.remove(id))report.crossing++;
            report.batches++;
            if(direct)report.unknownME=true;
            stock.forEach((key,n)->{
                var count=report.of(key);var got=BigInteger.valueOf(n);
                count.done=count.done.add(got);
                if(direct)count.out=count.out.add(got);
                else undelivered.computeIfAbsent(id,k->new HashMap<>()).put(key,n);
            });
        }
        void deliver(Object id,AEKey key,long n){
            var count=report.of(key);
            var held=undelivered.get(id);
            long left=held==null?0:held.getOrDefault(key,0L);
            long sent=Math.min(left,n);
            if(sent>0){
                count.out=count.out.add(BigInteger.valueOf(sent));
                count.me=count.me.add(BigInteger.valueOf(sent));
                if(left==sent)held.remove(key);else held.put(key,left-sent);
                if(held.isEmpty())undelivered.remove(id);
            }
            count.prior=count.prior.add(BigInteger.valueOf(n-sent));
        }
        void end(boolean loaded){
            report.ticks++;report.elapsed=System.nanoTime()-begin;
            report.unfinished=paid.size();
            report.energy=report.energy.add(hasGridReceipt?grid:local);
            report.unknownEU|=unverifiedEnergy&&!hasGridReceipt;
            for(var row:workers.values()){
                report.parallel=report.parallel.add(BigInteger.valueOf(row[0]));
                report.threads=report.threads.add(BigInteger.valueOf(row[1]));
            }
            var capacity=loaded?ProductionChecks.capacity(machine):new long[]{0,0};
            if(!loaded)report.unknownCapacity=true;
            report.maxParallel=report.maxParallel.add(BigInteger.valueOf(capacity[0]));
            report.maxThreads=report.maxThreads.add(BigInteger.valueOf(capacity[1]));
            String state=workers.isEmpty()?(loaded?idle(machine):"conditions"):"working";
            report.states.merge(state,1,Integer::sum);
            if(loaded)com.gtl.enhancedcore.common.faulthistory.FaultSignals.meter(machine,state);
            workers.clear();local=grid=BigInteger.ZERO;hasGridReceipt=touched=unverifiedEnergy=false;
        }
    }
    private static String idle(WorkableMultiblockMachine machine){
        if(!machine.isFormed()||!machine.isRecipeLogicAvailable())return "conditions";
        if(!machine.getRecipeLogic().isWorkingEnabled())return "paused";
        if(GridBridge.blocked(machine))return "power";
        if(machine instanceof OreCenterMachine ore)return switch(ore.productionState()){
            case "idle","satisfied","waiting","hold"->"idle";
            default->classify(ore.productionState());
        };
        for(var buffer:IvBuffers.collect(machine))for(var job:IvBuffers.jobs(buffer)){
            if(!job.pending.isEmpty())return "output";
            if(!job.error.isEmpty())return classify(job.error);
        }
        for(var part:machine.getParts())if(part instanceof PassiveHatch h)
            for(var r:h.rules)if(r.enabled&&r.active&&!switch(r.status){
                case "reserved","working","waiting","output","idle"->true;default->false;
            })return classify(r.status);
        for(var reason:MachineDiagnostics.currentDetails(machine))
            if(reason.getContents() instanceof TranslatableContents t)return classify(t.getKey());
        return "idle";
    }
    private static String classify(String key) {
        if(key.contains("paused"))return "paused";
        if(key.contains("no_recipe")||key.contains("idle"))return "idle";
        if(key.contains("output")||key.contains("blocked"))return "output";
        if(key.contains("material")||key.contains("fluid")||key.contains("catalyst")||key.contains("input")
                ||key.contains("fuel")||key.contains("stock"))return "material";
        if(key.contains("power")||key.contains("energy")||key.contains("grid_"))return "power";
        return "conditions";
    }
    private static void each(Object machine,Consumer<Sample> event){
        var list=watched.get(machine);
        if(list!=null)for(var sample:list){sample.touched=true;event.accept(sample);}
    }
    /** Multiple buffers may contain equal task UUIDs. Keep the object only for the synchronous
     * material callback. The existing production meter continues to use its original UUID key. */
    public static void consumed(Object machine,com.gtl.enhancedcore.common.recipe.iv.IvJob job,Map<? extends AEKey,Long> amounts){
        if(job==null){consumed(machine,(Object)null,amounts);return;}
        com.gtl.enhancedcore.common.materialtrace.MaterialEvents.consumed(machine,job,amounts);
        if(watching())each(machine,s->s.consume(job.id,amounts));
    }
    public static void consumed(Object machine,Object id,Map<? extends AEKey,Long> amounts){
        com.gtl.enhancedcore.common.materialtrace.MaterialEvents.consumed(machine, id, amounts);
        if(watching())each(machine,s->s.consume(id,amounts));
    }
    public static void completed(Object machine,Object id,Map<? extends AEKey,Long> amounts){
        if(watching())each(machine,s->s.complete(id,amounts,false));
    }
    public static void delivered(Object machine,Object id,AEKey key,long amount){
        if(watching()&&amount>0)each(machine,s->s.deliver(id,key,amount));
    }
    public static void advanced(Object machine,Object id,long parallel,int threads,BigInteger eu){
        if(!watching())return;
        each(machine,s->{
            s.workers.put(id,new long[]{Math.max(0,parallel),Math.max(0,threads)});
            s.local=s.local.add(eu);
            if(parallel<0||threads<0)s.report.unknownCapacity=true;
        });
    }
    public static void debit(Object machine,BigInteger amount){
        if(watching())each(machine,s->s.local=s.local.add(amount));
    }
    static void receipt(MetaMachine machine,BigInteger net){
        if(watching())each(machine,s->{s.hasGridReceipt=true;s.grid=s.grid.add(net);});
    }
    static void ordinary(Object machine,boolean input,Map<AEKey,Long> stock,boolean unknown){
        each(machine,s->{
            if(input){s.consume(machine,stock);s.report.unknownInput|=unknown;}
            else{s.complete(machine,stock,true);s.report.unknownOutput|=unknown;}
        });
    }
    static void unverifiedEnergy(Object machine){
        each(machine,s->s.unverifiedEnergy=true);
    }
    static Report current(ServerPlayer player,WorkableMultiblockMachine machine) {
        var sample=active.get(player.getUUID());
        return sample!=null&&sample.machine==machine?sample.report:null;
    }
    static Report previous(ServerPlayer player){return last.get(player.getUUID());}
    static boolean start(ServerPlayer player,WorkableMultiblockMachine m,boolean reset){
        UUID id=player.getUUID();
        var old=active.get(id);
        if(old!=null){
            if(!reset||old.machine!=m)return false;
            finish(old,"stopped");
        }
        GridBridge.blocked(m);
        active.put(id,new Sample(id,m));return true;
    }
    static void stop(ServerPlayer p,WorkableMultiblockMachine m){
        var sample=active.get(p.getUUID());
        if(sample!=null&&sample.machine==m)finish(sample,"stopped");
    }
    private static void finish(Sample s,String reason) {
        active.remove(s.player);var sessions=watched.get(s.machine);
        if(sessions!=null){sessions.remove(s);if(sessions.isEmpty())watched.remove(s.machine);}
        // A stop packet can arrive between machine work and ServerTick.END. Close that tick once.
        if(s.touched)s.end(!reason.equals("interrupted"));
        s.report.state=reason;last.put(s.player,s.report);
    }
    private static boolean valid(Sample s,ServerPlayer p){
        var m=s.machine;
        if(p==null||p.serverLevel()!=m.getLevel()||!p.isAlive())return false;
        var pos=m.getPos();var chunk=p.serverLevel().getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null&&MetaMachine.getMachine(chunk,pos)==m;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        if(active.isEmpty())return;
        for(var sample:List.copyOf(active.values())){
            if(!valid(sample,e.getServer().getPlayerList().getPlayer(sample.player))){finish(sample,"interrupted");continue;}
            if(e.phase==TickEvent.Phase.START){
                if(sample.begin==0)sample.begin=System.nanoTime();
                watched.computeIfAbsent(sample.machine,k->new ArrayList<>()).add(sample);
            }else if(sample.begin!=0){
                sample.end(true);
                if(sample.report.ticks>=WINDOW)finish(sample,"finished");
            }
        }
        if(e.phase==TickEvent.Phase.END)watched.clear();
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var s=active.get(event.getEntity().getUUID());if(s!=null)finish(s,"interrupted");
    }
    @SubscribeEvent public static void shutdown(ServerStoppedEvent e){watched.clear();active.clear();last.clear();}
}
