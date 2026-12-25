package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.GTValues;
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
            if(sent>0)machine.markDirty();
        }
        if(!book.delivery.isEmpty()&&pending<=OUTPUT_BUDGET)emit=9;
        return book.delivery.isEmpty();
    }
    private boolean wireless(){return machine.liveStage()>=3&&book.wireless&&machine.owner!=null;}
    private BigInteger balance(){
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
        if(amount.signum()>0)machine.markDirty();
        if(amount.compareTo(due)<0){book.status="power";return false;}
        book.remaining--;book.status="working";machine.markDirty();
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
    private long drain(AEFluidKey key,long amount,boolean simulate){
        var handlers=machine.getCapabilitiesProxy().get(IO.IN,FluidRecipeCapability.CAP);
        if(handlers==null||amount<=0)return 0;
        long left=amount;
        for(var handler:handlers) {
            if(left==0)break;
            var fluid=FluidIngredient.of(java.util.stream.Stream.of(key.getFluid()),left,key.getTag());
            var need=new ArrayList<>(List.of(fluid));
            var input=(IRecipeHandler<FluidIngredient>)handler;
            var result=input.handleRecipe(IO.IN,null,need,null,simulate);
            left=result==null||result.isEmpty()?0:Math.clamp(result.getFirst().getAmount(),0L,left);
        }
        return amount-left;
    }
    private long fluid(Connection conn,AEFluidKey key,long wanted,boolean simulate) {
        long available=book.credit.getOrDefault(key,0L);
        if(available>=wanted)return available;
        if(machine.liveStage()>=2)available+=conn.take(key,wanted-available,simulate);
        if(available<wanted)available+=drain(key,wanted-available,simulate);
        if(!simulate&&available>0){book.credit.put(key,available);machine.markDirty();}
        return available;
    }
    private static long scale(long count,int percent) {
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
            if(f==null||f==net.minecraft.world.level.material.Fluids.EMPTY
                    ||fluid(conn,fuel=AEFluidKey.of(f),100_000,true)<100_000){book.status="fuel";return false;}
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
        var items=new ArrayList<>(book.stock.entrySet());
        if(!items.isEmpty())Collections.rotate(items,-Math.floorMod(book.cursor,items.size()));
        List<Task> tasks=new ArrayList<>();
        for(var item:items)addTasks(tasks,item.getKey(),item.getValue(),catalog,stage,voltage,need,yield);
        boolean targeted=need!=null;
        tasks.sort(Comparator.<Task>comparingInt(t->t.slot.priority).reversed()
                .thenComparing(Comparator.comparingDouble((Task t)->t.score).reversed())
                .thenComparingLong(t->targeted?-t.slot.available():0));
        Set<AEItemKey> picked=new HashSet<>();
        book.status="idle";book.parallel=0;book.running=0;
        long room=limits.parallel();
        for(var task:tasks) {
            if(room<=0||book.running>=limits.threads())break;
            var key=task.key;var s=task.slot;var r=task.route;
            if(picked.contains(key))continue;
            boolean inf=stage==5&&s.infinite&&book.collecting&&need!=null&&!book.filter.blocks(key);
            long n=limit(room,r.consume());
            if(need!=null)n=Math.min(n,goal(r,need,yield,voltage));
            if(!inf)n=Math.min(n,s.available()/r.consume());
            else n=Math.min(n,(Long.MAX_VALUE-s.reserve)/r.consume());
            if(n<=0)continue;
            long per=scale(r.energy(),limits.power());
            long fits=budget.divide(BigInteger.valueOf(per)).min(LONG).longValue();
            if(!wireless()&&book.running==0)fits=Math.max(1,fits);
            n=Math.min(n,fits);
            if(n<=0){s.state=book.status="power";continue;}
            for(var p:r.outputs()){
                long max=Long.MAX_VALUE-book.delivery.getOrDefault(p.key(),0L);
                n=Math.min(limit(n,p.amount()),max/(2*Math.max(1,p.amount()))/r.outputs().size());
            }
            for(var e:r.fluids().entrySet()){
                n=limit(n,e.getValue());
                long asked=scale(n*e.getValue(),limits.fluid());
                long have=fluid(conn,e.getKey(),asked,true);
                if(have<asked)n=Math.min(n,(have*100/limits.fluid())/e.getValue());
            }
            if(n<=0){s.state=book.status="fluid";continue;}
            if(inf&&s.available()<n*r.consume()){
                long take=n*r.consume()-s.available()+Math.max(0,s.reserve-s.amount);
                long got=conn.take(key,take,false);
                if(got>0){book.receive(s,got);machine.markDirty();}
                n=Math.min(n,s.available()/r.consume());
            }
            if(n<=0)continue;
            var payment=new LinkedHashMap<AEFluidKey,Long>();
            if(extra&&book.running==0)payment.put(fuel,100_000L);
            for(var e:r.fluids().entrySet())payment.merge(e.getKey(),scale(n*e.getValue(),limits.fluid()),Math::addExact);
            boolean ready=true;
            for(var e:payment.entrySet()){
                if(fluid(conn,e.getKey(),e.getValue(),false)<e.getValue()){ready=false;break;}
            }
            if(!ready){s.state=book.status="fluid";continue;}
            for(var e:payment.entrySet())book.credit.compute(e.getKey(),(k,q)->q.equals(e.getValue())?null:q-e.getValue());
            book.consume(s,n*r.consume());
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
            picked.add(key);s.state="working";room-=n;
            book.running++;book.parallel+=n;
        }
        if(book.running==0)return false;
        book.cursor=(book.cursor+Math.max(1,book.running))%items.size();
        book.remaining=book.length=limits.time();
        machine.markDirty();
        return true;
    }
}
