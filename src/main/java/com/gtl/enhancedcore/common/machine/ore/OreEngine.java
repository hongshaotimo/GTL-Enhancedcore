package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import com.gtl.enhancedcore.common.machine.ore.OreCatalog.Route;
import com.gtl.enhancedcore.common.machine.ore.OreLink.Connection;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.registries.ForgeRegistries;

/** Single-threaded server scheduler. Only complete batches cross the output boundary. */
final class OreEngine {
    private final OreCenterMachine machine;
    private final OreBook book;
    private static final int PRIMARY_BUDGET=64, INTAKE_BUDGET=64, OUTPUT_BUDGET=64;
    private static final long INTAKE_NANOS=1_000_000L;
    private int scan,next,emit,primary;
    private OreCatalog intakeCatalog;
    private appeng.api.storage.MEStorage intakeStorage;
    private Set<AEKey> endless=Set.of();
    private final LinkedHashSet<AEItemKey> toCollect=new LinkedHashSet<>();
    private static final long MAX_IO=Long.MAX_VALUE/1024;
    private static final BigInteger LONG=BigInteger.valueOf(Long.MAX_VALUE);
    OreEngine(OreCenterMachine m) {machine=m;book=m.book;}
    void wake() {
        scan=next=emit=primary=0;
        intakeCatalog=null;intakeStorage=null;toCollect.clear();
    }
    private void collect(Connection conn,OreCatalog catalog) {
        if(intakeCatalog!=catalog||intakeStorage!=conn.storage()){
            intakeCatalog=catalog;intakeStorage=conn.storage();primary=scan=0;toCollect.clear();
        }
        if(scan--<=0){
            scan=9;
            var updated=conn.infinite();
            for(var key:endless){
                if(!updated.contains(key)&&key instanceof AEItemKey item){
                    var slot=book.stock.get(item);
                    if(slot!=null)slot.infinite=false;
                }
            }
            endless=updated;
        }
        long deadline=System.nanoTime()+INTAKE_NANOS;
        int count=Math.min(PRIMARY_BUDGET,catalog.orePrimaries.size());
        for(int i=0;i<count&&toCollect.size()<INTAKE_BUDGET;i++){
            if(i>0&&System.nanoTime()-deadline>=0)break;
            var candidate=catalog.orePrimaries.get(primary);
            if(++primary==catalog.orePrimaries.size())primary=0;
            // Block the same item-primary used by the original scan, including all NBT variants.
            if(book.filter.blocks(candidate))continue;
            for(var entry:conn.cache().findFuzzy(candidate,appeng.api.config.FuzzyMode.IGNORE_ALL)){
                if(entry.getLongValue()<=0||!(entry.getKey() instanceof AEItemKey key)||key.getItem()!=candidate.getItem())continue;
                if(book.filter.blocks(key))continue;
                if(endless.contains(key))book.slot(key).infinite=true;
                else toCollect.add(key);
            }
        }
        for(int i=0;i<INTAKE_BUDGET&&!toCollect.isEmpty();i++){
            var k=toCollect.removeFirst();
            if(book.filter.blocks(k)||!catalog.accepts(k)||endless.contains(k))continue;
            var s=book.slot(k);
            long n=Math.min(Math.max(0,conn.cache().get(k)),Math.min(MAX_IO,Long.MAX_VALUE-s.amount));
            if(n==0)continue;
            long got=conn.take(k,n,false);
            if(got>0){book.receive(s,got);machine.markDirty();next=0;}
        }
    }
    private boolean flush(Connection conn) {
        if(book.delivery.isEmpty())return true;
        if(emit-->0)return false;
        int pending=book.delivery.size();
        for(int i=0;i<Math.min(OUTPUT_BUDGET,pending)&&!book.delivery.isEmpty();i++){
            var key=book.delivery.firstKey();
            long amount=book.delivery.getLong(key),sent=conn.put(key,amount);
            if(sent>=amount)book.delivery.removeLong(key);
            else book.delivery.putAndMoveToLast(key,amount-sent);
            if(sent>0){
                book.metrics.received(key,sent);
                ProductionMeter.delivered(machine,book,key,sent);
                machine.markDirty();
            }
        }
        if(!book.delivery.isEmpty()&&pending<=OUTPUT_BUDGET)emit=9;
        return book.delivery.isEmpty();
    }
    boolean wireless(){return machine.liveStage()>=3&&book.wireless&&machine.owner!=null;}
    BigInteger balance(){
        return wireless()?WirelessEnergyManager.getUserEU(machine.owner).max(BigInteger.ZERO):
                BigInteger.valueOf(Math.max(0,machine.getEnergyContainer().getEnergyStored()));
    }
    private boolean advance(){
        var due=book.debt.add(BigInteger.valueOf(book.remaining-1)).divide(BigInteger.valueOf(book.remaining));
        BigInteger amount=balance().min(due);
        if(amount.signum()>0) {
            if(wireless()) {
                if(!WirelessEnergyManager.addEUToGlobalEnergyMap(machine.owner,amount.negate(),machine))amount=BigInteger.ZERO;
            }else{
                long delta=machine.getEnergyContainer().changeEnergy(-amount.longValueExact());
                amount=BigInteger.valueOf(delta).abs().min(amount);
            }
        }
        book.lastEU=amount.min(LONG).longValue();
        book.debt=book.debt.subtract(amount);
        ProductionMeter.debit(machine,amount);
        if(amount.signum()>0)machine.markDirty();
        if(amount.compareTo(due)<0){book.status="power";return false;}
        book.remaining--;book.status="working";
        ProductionMeter.advanced(machine,book,book.parallel,book.running,BigInteger.ZERO);
        if(book.remaining==0)ProductionMeter.completed(machine,book,book.delivery);
        machine.markDirty();
        return true;
    }
    boolean tick(ServerLevel level) {
        if(level.getGameTime()%20==0)book.sample();
        book.lastEU=0;
        Connection conn=machine.link.resolve(level);
        if(conn==null){book.status="offline";wake();return false;}
        var catalog=OreCatalog.get(level);
        if(book.collecting)collect(conn,catalog);
        if(book.remaining==0&&!flush(conn)){book.status="blocked";return false;}
        // The process switch drains the current batch so a survival upgrade can start safely.
        if(!machine.getRecipeLogic().isWorkingEnabled()||(!book.process&&book.remaining==0)){book.status="paused";return false;}
        if(book.remaining==0){
            if(next-->0)return false;
            if(!start(conn,catalog)){next=9;return false;}
        }
        boolean advanced=advance();
        if(book.remaining==0&&!flush(conn))book.status="blocked";
        return advanced;
    }
    @SuppressWarnings("unchecked")
    private long drain(GTRecipe recipe,AEFluidKey key,long amount,boolean simulate){
        var handlers=machine.getCapabilitiesProxy().get(IO.IN,FluidRecipeCapability.CAP);
        if(handlers==null||amount<=0)return 0;
        long left=amount;
        for(var handler:handlers) {
            if(left==0)break;
            var fluid=FluidIngredient.of(java.util.stream.Stream.of(key.getFluid()),left,key.getTag());
            var need=new ArrayList<>(List.of(fluid));
            var input=(IRecipeHandler<FluidIngredient>)handler;
            // A pattern buffer selects its internal slot by recipe id, even on a dry run.
            var result=input.handleRecipe(IO.IN,recipe,need,null,simulate);
            left=result==null||result.isEmpty()?0:Math.clamp(result.getFirst().getAmount(),0L,left);
        }
        return amount-left;
    }
    private long fluid(Connection conn,GTRecipe recipe,AEFluidKey key,long wanted,boolean simulate) {
        long available=book.credit.getOrDefault(key,0L);
        if(available>=wanted)return available;
        if(machine.liveStage()>=2)available+=conn.take(key,wanted-available,simulate);
        if(available<wanted)available+=drain(recipe,key,wanted-available,simulate);
        if(!simulate&&available>0){book.credit.put(key,available);machine.markDirty();}
        return available;
    }
    static long scale(long count,int percent) {
        return Math.addExact(Math.multiplyExact(count/100,percent),(count%100*percent+99)/100);
    }
    private static long limit(long n,long per){return Math.min(n,MAX_IO/Math.max(1,per));}
    private record Task(AEItemKey key,OreBook.Stock slot,Route route,double score) {}
    private long goal(Route route,Map<AEKey,Long> need,int yield,int voltage) {
        long cap=0;
        for(var p:route.outputs()){
            long left=need.getOrDefault(p.key(),0L);
            if(left>0&&p.probability(voltage,route.recipe())>0)
                cap=Math.max(cap,(long)Math.ceil(left/(p.amount()*yield*.01)));
        }
        return cap;
    }
    // Even simulating a pattern handler can change its selected slot. Inspect known tanks only.
    private String previewFluid(Connection conn,AEFluidKey key,long need,String missing){
        long left=need-Math.min(need,book.credit.getOrDefault(key,0L));
        if(left>0&&machine.liveStage()>=2)left-=conn.take(key,left,true);
        if(left<=0)return "";
        var handlers=machine.getCapabilitiesProxy().get(IO.IN,FluidRecipeCapability.CAP);
        boolean unknown=false;
        if(handlers!=null)for(var handler:handlers) {
            if(!(handler instanceof com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank tank)){
                unknown=true;continue;
            }
            for(int i=0;i<tank.getTanks();i++){
                var stack=tank.getFluidInTank(i);
                if(!stack.isEmpty()&&key.equals(AEFluidKey.of(stack.getFluid(),stack.getTag())))
                    left-=Math.min(left,stack.getAmount());
                if(left<=0)return "";
            }
        }
        return unknown?"verify":missing;
    }
    // Read only. Never enter the scheduling/roll path or update a target latch for a preview.
    String unavailable(Connection conn,AEItemKey key,OreBook.Stock s,Route r) {
        int stage=machine.liveStage();
        if(stage==0)return "structure";
        if(r.voltage()>machine.effectiveTier())return "voltage";
        if(s!=null&&s.policy==OreBook.HOLD)return "hold";
        boolean custom=stage>=2&&s!=null&&s.policy>=0;
        if((stage<3||(custom?s.policy:book.policy)==0)&&(custom?s.circuit:book.circuit)!=r.circuit())return "circuit";
        boolean unlimited=stage==5&&s!=null&&s.infinite&&book.collecting&&book.demand&&!book.filter.blocks(key);
        if(!unlimited&&(s==null||s.available()<r.consume()))return s!=null&&s.amount>=r.consume()?"reserve":"stock";
        if(!machine.getRecipeLogic().isWorkingEnabled()||!book.process)return "paused";
        if(conn==null)return "offline";
        if(book.remaining==0&&!book.delivery.isEmpty())return "blocked";
        var limits=machine.limits();
        if(com.gtl.enhancedcore.common.production.GridBridge.blocked(machine)
                ||balance().compareTo(BigInteger.valueOf(wireless()?scale(r.energy(),limits.power()):1))<0)return "power";
        if(stage>=4&&book.demand&&r.outputs().stream().noneMatch(out->{
            var t=book.targets.get(out.key());long now=conn.cache().get(out.key());
            return t!=null&&now<t.high&&(now<t.low||t.active)&&out.probability(machine.effectiveTier(),r.recipe())>0;
        }))return "waiting";
        if(stage==5&&book.boost) {
            if(!machine.tuned())return "tuning";
            var fuel=ForgeRegistries.FLUIDS.getValue(new ResourceLocation("gtceu","stellar_energy_rocket_fuel"));
            if(fuel==null||fuel==net.minecraft.world.level.material.Fluids.EMPTY)return "fuel";
            var missing=previewFluid(conn,AEFluidKey.of(fuel),100000,"fuel");
            if(!missing.isEmpty())return missing;
        }
        for(var entry:r.fluids().entrySet()){
            long need=scale(entry.getValue(),limits.fluid());
            var missing=previewFluid(conn,entry.getKey(),need,"fluid");
            if(!missing.isEmpty())return missing;
        }
        // A custom recipe condition is executable addon code. Only the real start path invokes it.
        if(!r.recipe().conditions.isEmpty())return "verify";
        return "";
    }
    private void addTasks(List<Task> tasks,AEItemKey key,OreBook.Stock s,OreCatalog catalog,int stage,int voltage,
                          Map<AEKey,Long> need,int yield){
        s.state="";
        if(s.policy==OreBook.HOLD){s.state="hold";return;}
        boolean unlimited=stage==5&&s.infinite&&book.collecting&&need!=null&&!book.filter.blocks(key);
        if(s.available()==0&&!unlimited){s.state=s.infinite?"infinite":"reserve";return;}
        int policy=stage<2||s.policy<0?book.policy:s.policy;
        if(stage<3)policy=OreBook.FIXED;
        int circuit=stage>=2&&s.policy>=0?s.circuit:book.circuit;
        int before=tasks.size();
        for(var r:catalog.forKey(key)){
            if(r.voltage()>voltage||policy==0&&circuit!=r.circuit()||!r.input().test(key.toStack((int)r.consume()))
                    ||!r.recipe().checkConditions(machine.getRecipeLogic()).isSuccess())continue;
            if(need!=null&&goal(r,need,yield,voltage)==0)continue;
            double score=policy==OreBook.FIXED?0:r.score(policy,voltage);
            if(need!=null)for(var out:r.outputs()){
                if(need.getOrDefault(out.key(),0L)>0)score+=1e9+1e5*out.amount()*out.probability(voltage,r.recipe());
            }
            tasks.add(new Task(key,s,r,score));
        }
        if(before==tasks.size())s.state=need!=null?"waiting":"no_route";
        else if(before+1<tasks.size())tasks.subList(before,tasks.size()).sort(Comparator.comparingDouble(Task::score).reversed());
    }

    private boolean start(Connection conn,OreCatalog catalog){
        int stage=machine.liveStage(),voltage=machine.effectiveTier();
        var limits=machine.limits();
        boolean extra=stage==5&&book.boost;
        int yield=extra?200:limits.yieldPercent();
        AEFluidKey fuel=null;
        if(extra){
            if(!machine.tuned()){book.status="tuning";return false;}
            var f=ForgeRegistries.FLUIDS.getValue(new ResourceLocation("gtceu","stellar_energy_rocket_fuel"));
            if(f==null||f==net.minecraft.world.level.material.Fluids.EMPTY){book.status="fuel";return false;}
            fuel=AEFluidKey.of(f);
        }
        var funds=balance();
        if(funds.signum()<=0){book.status="power";return false;}
        BigInteger budget=wireless()?funds:funds.multiply(BigInteger.valueOf(limits.time()));
        Map<AEKey,Long> need=null;
        if(stage>=4&&book.demand){
            need=new HashMap<>();
            for(var entry:book.targets.entrySet()){
                var t=entry.getValue();boolean old=t.active;
                t.watch(conn.cache().get(entry.getKey()));
                if(old!=t.active)machine.markDirty();
                if(t.need()>0)need.put(entry.getKey(),t.need());
            }
            if(need.isEmpty()){book.status="satisfied";return false;}
        }
        var batch=new Batch(conn,stage,voltage,limits,yield,fuel,budget,need);
        book.status="idle";book.parallel=0;book.running=0;
        for(var slot:book.stock.values())slot.state="";
        for(int priority=book.lastServed.length-1;priority>=0&&batch.hasRoom();priority--){
            var tasks=new ArrayList<Task>();
            int resume=0,waiting=0;
            for(var item:book.stock.entrySet()){
                if(item.getValue().priority!=priority)continue;
                int before=tasks.size();
                addTasks(tasks,item.getKey(),item.getValue(),catalog,stage,voltage,need,yield);
                if(tasks.size()>before)waiting++;
                if(item.getKey().equals(book.lastServed[priority]))resume=tasks.size();
            }
            if(tasks.isEmpty())continue;
            // Keep each ore's fallback routes together. Scores compare routes of one ore only.
            Collections.rotate(tasks,-resume);
            var partial=new ArrayList<Allocation>();
            for(int i=0;i<tasks.size()&&batch.hasRoom();){
                var slot=tasks.get(i).slot;
                int peers=Math.min(waiting--,limits.threads()-book.running);
                boolean picked=false;
                do{
                    var task=tasks.get(i++);
                    if(picked)continue;
                    long n=batch.process(task,peers,0);
                    if(n<=0)continue;
                    picked=true;book.running++;
                    book.lastServed[priority]=task.key;
                    if(peers>1)partial.add(new Allocation(task,n));
                }while(i<tasks.size()&&tasks.get(i).slot==slot);
            }
            // Reuse shares left by blocked or short ores before allowing the next priority.
            // A top-up extends the same route on the same thread and only pays the difference.
            for(var allocation:partial){
                if(book.parallel>=limits.parallel()||batch.budget.signum()<=0)break;
                batch.process(allocation.task,1,allocation.count);
            }
        }
        if(book.running==0)return false;
        book.remaining=book.length=limits.time();
        book.metrics.start(yield);
        machine.markDirty();
        return true;
    }

    private record Allocation(Task task,long count) {}

    private final class Batch {
        final Connection conn;
        final int stage,voltage,yield;
        final OreWorks.Limits limits;
        final AEFluidKey fuel;
        final Map<AEKey,Long> need;
        BigInteger budget;
        Batch(Connection conn,int stage,int voltage,OreWorks.Limits limits,int yield,AEFluidKey fuel,
              BigInteger budget,Map<AEKey,Long> need){
            this.conn=conn;this.stage=stage;this.voltage=voltage;this.limits=limits;
            this.yield=yield;this.fuel=fuel;this.budget=budget;this.need=need;
        }
        boolean hasRoom(){return book.parallel<limits.parallel()&&book.running<limits.threads()&&budget.signum()>0;}
        private long waitFor(OreBook.Stock slot,long already,String cause){
            if(already==0)slot.state=book.status=cause;
            return 0;
        }
        private long fluidCost(long previous,long n,long per){
            return scale((previous+n)*per,limits.fluid())-scale(previous*per,limits.fluid());
        }
        long process(Task task,int peers,long previous){
            var key=task.key;var s=task.slot;var r=task.route;
            boolean inf=stage==5&&s.infinite&&book.collecting&&need!=null&&!book.filter.blocks(key);
            long room=limits.parallel()-book.parallel;
            long n=limit(Math.ceilDiv(room,peers),r.consume());
            if(need!=null)n=Math.min(n,goal(r,need,yield,voltage));
            if(!inf)n=Math.min(n,s.available()/r.consume());
            else n=Math.min(n,(Long.MAX_VALUE-s.reserve)/r.consume());
            if(n<=0)return 0;
            long per=scale(r.energy(),limits.power());
            long fits=budget.divide(BigInteger.valueOf(per)).min(LONG).longValue();
            if(!wireless()&&book.running==0)fits=Math.max(1,fits);
            n=Math.min(n,Math.ceilDiv(fits,peers));
            if(n<=0)return waitFor(s,previous,"power");
            for(var p:r.outputs()){
                long max=Long.MAX_VALUE-book.delivery.getOrDefault(p.key(),0L);
                n=Math.min(limit(n,p.amount()),max/(2*Math.max(1,p.amount()))/r.outputs().size());
            }
            if(fuel!=null&&book.running==0&&fluid(conn,r.recipe(),fuel,100_000,true)<100_000)
                return waitFor(s,previous,"fuel");
            for(var e:r.fluids().entrySet()){
                long units=e.getValue();
                n=limit(previous+n,units)-previous;
                if(n<=0)break;
                long asked=fluidCost(previous,n,units);
                long have=fluid(conn,r.recipe(),e.getKey(),asked,true);
                if(have<asked){
                    long total=have+scale(previous*units,limits.fluid());
                    n=Math.min(n,total*100/limits.fluid()/units-previous);
                }
            }
            if(n<=0)return waitFor(s,previous,"fluid");
            if(inf&&s.available()<n*r.consume()){
                long take=n*r.consume()-s.available()+Math.max(0,s.reserve-s.amount);
                long got=conn.take(key,take,false);
                if(got>0){book.receive(s,got);machine.markDirty();}
                n=Math.min(n,s.available()/r.consume());
            }
            if(n<=0)return 0;
            var payment=new LinkedHashMap<AEFluidKey,Long>();
            if(fuel!=null&&book.running==0)payment.put(fuel,100_000L);
            for(var e:r.fluids().entrySet()){
                long cost=fluidCost(previous,n,e.getValue());
                if(cost>0)payment.merge(e.getKey(),cost,Math::addExact);
            }
            for(var e:payment.entrySet()){
                if(fluid(conn,r.recipe(),e.getKey(),e.getValue(),false)<e.getValue())return waitFor(s,previous,"fluid");
            }
            for(var e:payment.entrySet())book.credit.compute(e.getKey(),(k,q)->q.equals(e.getValue())?null:q-e.getValue());
            book.consume(s,n*r.consume());
            if(ProductionMeter.watching()){
                ProductionMeter.consumed(machine,book,payment);
                ProductionMeter.consumed(machine,book,Map.of(key,n*r.consume()));
            }
            var cost=BigInteger.valueOf(per).multiply(BigInteger.valueOf(n));
            book.debt=book.debt.add(cost);budget=budget.subtract(cost).max(BigInteger.ZERO);
            var random=ThreadLocalRandom.current();
            for(var p:r.outputs()){
                long hits=OreRolls.hits(random,n,p.probability(voltage,r.recipe()));
                long produced=OreRolls.rounded(random,Math.multiplyExact(p.amount(),hits),yield);
                if(produced>0){
                    book.delivery.merge(p.key(),produced,Math::addExact);
                    if(need!=null)need.computeIfPresent(p.key(),(k,q)->Math.max(0,q-produced));
                }
            }
            s.state="working";
            book.parallel+=n;
            return n;
        }
    }
}
