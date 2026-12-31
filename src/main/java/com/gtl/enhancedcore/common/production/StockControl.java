package com.gtl.enhancedcore.common.production;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.StorageHelper;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.structure.PassivePorts;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import static com.gtl.enhancedcore.common.production.ProductionRoutes.*;

/** Single-threaded admission. Only an installed buffer owns inputs, random rolls, payment and returns. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class StockControl {
    private StockControl(){}
    private static final Set<PassiveHatch> loaded=Collections.newSetFromMap(new IdentityHashMap<>());
    static void attach(PassiveHatch part){loaded.add(part);}
    static void detach(PassiveHatch part){loaded.remove(part);}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){loaded.clear();}

    private static long plus(long x,long y){return x>=Long.MAX_VALUE-y?Long.MAX_VALUE:x+y;}
    static long batches(long high,long stock,long reserved,long per,long max) {
        if(stock>=high||reserved>=high-stock)return 0;
        return per<=0?1:Math.min(max,Math.ceilDiv(high-stock-reserved,per));
    }
    private record Peer(PassiveHatch hatch,WorkableMultiblockMachine machine,StockRule rule){}
    private static final class Context {
        final IGrid grid;
        final PassiveHatch hatch;
        final WorkableMultiblockMachine machine;
        final IActionSource source;
        final Map<AEKey,List<Peer>> producers=new HashMap<>();
        final List<IvJob> jobs=new ArrayList<>();
        final Map<AEKey,Long> stock=new HashMap<>();
        final Set<AEKey> unresolved;
        final Map<UUID,MEPatternBufferPartMachine> sources=new HashMap<>();
        final List<MEPatternBufferPartMachine> buffers=new ArrayList<>();
        int slots;
        long budget;
        boolean backlog,pausedBuffer;

        Context(PassiveHatch h,WorkableMultiblockMachine m,IGrid network) {
            grid=network;hatch=h;machine=m;source=IActionSource.ofMachine(h);
            slots=IvMachineScope.activeThreads(m);
            budget=IvMachineScope.budget(m);
            Set<UUID> seen=new HashSet<>();
            for(var other:loaded) {
                if(other.network()!=grid)continue;
                var host=other.controller();
                if(host==null||!other.authorised(host))continue;
                for(var rule:other.rules)if(rule.enabled)
                    producers.computeIfAbsent(rule.target,k->new ArrayList<>()).add(new Peer(other,host,rule));
                for(var buffer:IvBuffers.collect(host)) {
                    var state=IvBuffers.state(buffer);
                    if(!other.connected(buffer)||IvBuffers.controller(buffer)!=host||state==null||!state.healthy())continue;
                    if(other==h){
                        if(state.accepting)buffers.add(buffer);
                        else pausedBuffer=true;
                    }
                    for(var job:state.jobs) {
                        if(job.done()||!seen.add(job.id))continue;
                        jobs.add(job);
                        if(job.producer!=null)sources.put(job.id,buffer);
                        if(host!=machine)continue;
                        if(job.active()){slots--;budget=Math.max(0,budget-Math.max(job.nativeCapacity,job.parallel));}
                        if(!job.pending.isEmpty()||!job.refunds.isEmpty()||job.producer==null&&job.remaining>0&&!job.active())backlog=true;
                        // Keep a slot for an admitted passive order, but a stalled route must not occupy every thread.
                        if(job.producer!=null&&!job.active()&&job.remaining>0&&job.error.isEmpty()){
                            slots--;budget=Math.max(0,budget-job.remaining);
                        }
                    }
                }
            }
            unresolved=h.fence.unresolved(h,seen);
            if(!sources.isEmpty())for(var job:jobs)if(job.producer!=null){
                var b=sources.get(job.id);
                for(var rule:h.rules)if(rule.enabled&&(job.pending.containsKey(rule.target)
                        ||job.completion.containsKey(rule.target)||job.remaining>0&&outputs(job.recipe).stream().anyMatch(out->out.key().equals(rule.target))))
                    h.fence.observe(h,job,b,rule.target);
            }
        }
        long available(AEKey k) {
            return stock.computeIfAbsent(k,key->Math.max(0,grid.getStorageService().getInventory()
                    .extract(key,Long.MAX_VALUE,Actionable.SIMULATE,source)));
        }
        boolean cycle(AEKey target,GTRecipe recipe) {
            Set<AEKey> visited=new HashSet<>();
            Deque<GTRecipe> todo=new ArrayDeque<>();todo.add(recipe);
            while(!todo.isEmpty()){
                for(var need:inputs(todo.removeFirst()))if(!need.fixed())for(var key:need.variants()){
                    if(target.equals(key))return true;
                    if(visited.add(key)&&producers.containsKey(key))for(var peer:producers.get(key)){
                        var next=resolve(peer.machine,peer.rule.type,peer.rule.recipe);
                        if(next!=null)todo.add(next);
                    }
                }
            }
            return false;
        }
        private static long planned(IvJob job,AEKey key){
            if(job.remaining<=0)return 0;
            long per=guaranteed(job.recipe,key);
            return per>0&&job.remaining>Long.MAX_VALUE/per?Long.MAX_VALUE:per*job.remaining;
        }
        boolean stillNeeded(StockRule q,IvJob current) {
            read(q);
            if(!q.active||cycle(q.target,current.recipe))return false;
            long reserved=plus(q.working,q.pending);
            for(var job:jobs)if(job!=current)reserved=plus(reserved,planned(job,q.target));
            return batches(q.mergedHigh,q.stored,reserved,guaranteed(current.recipe,q.target),q.limit)>=current.remaining;
        }
        void read(StockRule q){
            q.detail="";q.stored=available(q.target);q.working=q.pending=q.planned=0;
            q.conflict=false;q.mergedLow=q.low;q.mergedHigh=q.high;
            for(var peer:producers.getOrDefault(q.target,List.of())){
                var other=peer.rule;
                if(q.enabled&&(q.low!=other.low||q.high!=other.high))q.conflict=true;
                q.mergedLow=Math.max(q.mergedLow,other.low);q.mergedHigh=Math.max(q.mergedHigh,other.high);
            }
            for(var job:jobs){
                q.planned=plus(q.planned,planned(job,q.target));
                q.working=plus(q.working,job.completion.getOrDefault(q.target,0L));
                q.pending=plus(q.pending,job.pendingProduct(q.target));
                if(q.id.equals(job.rule))q.detail=job.error;
            }
            if(q.enabled){
                var family=producers.getOrDefault(q.target,List.of());
                boolean active=StockRule.demand(family.stream().anyMatch(peer->peer.rule.active),q.stored,q.mergedLow,q.mergedHigh);
                for(var peer:family)if(peer.rule.active!=active){
                    peer.rule.active=active;peer.hatch.markDirty();
                }
            }
        }
        private String tryRule(StockRule q,boolean admit) {
            read(q);
            if(!q.enabled)return "disabled";
            var recipe=resolve(machine,q.type,q.recipe);
            if(!supported(machine,recipe)||outputs(recipe).stream().noneMatch(o->o.key().equals(q.target)))return "recipe";
            long per=guaranteed(recipe,q.target);
            q.chance=per==0||outputs(recipe).stream().anyMatch(o->o.key().equals(q.target)&&o.chance());
            for(var job:jobs)if(q.id.equals(job.rule)){
                if(!job.pending.isEmpty()||job.cancelled)return "output";
                if(!job.error.isEmpty())return "waiting";
                if(job.active())return "working";
                return "reserved";
            }
            if(!q.active)return "idle";
            if(unresolved.contains(q.target))return "unloaded";
            long n=batches(q.mergedHigh,q.stored,plus(q.planned,plus(q.working,q.pending)),per,q.limit);
            if(n==0)return "reserved";
            if(cycle(q.target,recipe))return "cycle";
            if(q.chance){
                n=1;
                for(var j:jobs)if(outputs(j.recipe).stream().anyMatch(o->o.key().equals(q.target)))return "reserved";
            }
            if(!machine.getRecipeLogic().isWorkingEnabled())return "paused";
            if(machine.getRecipeLogic() instanceof org.gtlcore.gtlcore.api.machine.trait.ILockRecipe lock&&lock.isLock()
                    &&lock.getLockRecipe()!=null&&(!lock.getLockRecipe().id.equals(recipe.id)
                    ||lock.getLockRecipe().recipeType!=recipe.recipeType))return "lock";
            if(!(machine instanceof WorkableElectricMultiblockMachine e))return "unsupported";
            if(RecipeHelper.getRecipeEUtTier(recipe)>e.getTier())return "voltage";
            if(buffers.isEmpty())return pausedBuffer?"paused":"buffer";
            if(GridEnergyInputs.stored(e)<RecipeHelper.getInputEUt(recipe)||GridBridge.blocked(e))return "power";
            if(backlog||!admit||slots<=0||budget<=0)return "busy";
            n=Math.min(n,Math.min(budget,IvMachineScope.parallel(machine,recipe)));
            if(n<=0)return "busy";
            String reason="slot";
            for(var b:buffers) {
                var state=IvBuffers.state(b);
                if(q.buffer!=null&&!state.identity.equals(q.buffer))continue;
                if(!IvBuffers.bind(b,machine)||!state.accepting||state.jobs.size()>=IvBuffers.MAX_QUEUED_DISPATCHES)continue;
                int slot=q.slot;
                var inv=b.getPatternInventory();
                if(slot<0){
                    // A direct route takes a free slot, never a player's installed pattern or its virtual inputs.
                    slot=IvBuffers.passiveSlot(b,recipe);
                    if(slot==-2){reason="catalyst";continue;}
                }
                if(slot<0||slot>=inv.getSlots()||state.occupied(slot))continue;
                var original=inv.getStackInSlot(slot).save(new CompoundTag());
                var ref=q.buffer==null?null:IvBuffers.reference(b,slot);
                if(q.buffer!=null&&(!original.equals(q.pattern)||ref==null))continue;
                var fixed=ref==null?IvBuffers.virtual(b,slot):IvPatternAdmission.virtualStock(
                        IvBuffers.virtual(b,slot),ref.fixed(),IvBuffers::isCircuit);
                // A coincidental overlap between a consumable and a fixed input cannot stand in for the latter.
                if(IvRecipeInputs.plan(recipe,Map.of(),fixed,0)==null){reason="catalyst";continue;}
                if(ref!=null&&!matches(recipe,b,slot,ref))continue;
                var supply=new LinkedHashMap<AEKey,Long>();
                for(var need:inputs(recipe))if(!need.fixed())for(var key:need.variants()){
                    if(IvBuffers.isCircuit(key)||ref!=null&&!ref.inputs().containsKey(key))continue;
                    var count=available(key);if(count>0)supply.put(key,count);
                }
                long count=IvRecipeInputs.maxParallel(recipe,supply,fixed,n);
                if(count<=0){
                    reason="material";
                    for(var need:inputs(recipe))if(need.fixed()&&need.variants().stream()
                            .noneMatch(k->fixed.getOrDefault(k,0L)>=need.amount()))reason="catalyst";
                    continue;
                }
                var plan=IvRecipeInputs.plan(recipe,supply,fixed,count);
                if(plan==null||plan.isEmpty()||plan.containsKey(q.target))return "cycle";
                if(IvRecipeInputs.plan(recipe,plan,fixed,count)==null)return "catalyst";
                // Bound the worst case for every product, including chance hits and returns.
                var bounds=new HashMap<>(plan);
                for(var out:outputs(recipe))bounds.merge(out.key(),Math.multiplyExact(count,out.amount()),Math::addExact);
                var intrinsic=new LinkedHashMap<AEKey,Long>();
                if(ref!=null)intrinsic.putAll(ref.fixed());
                else fixed.forEach((k,value)->{if(IvBuffers.isCircuit(k))intrinsic.put(k,1L);});
                var job=new IvJob(slot,recipe.copy(),original,Map.of(),intrinsic,count);
                job.producer=hatch.identity;job.rule=q.id;job.networkOwner=hatch.owner;
                job.save(); // validate the recipe codec before taking any item
                for(var part:plan.entrySet())if(StorageHelper.poweredExtraction(grid.getEnergyService(),
                        grid.getStorageService().getInventory(),part.getKey(),part.getValue(),source,Actionable.SIMULATE)
                        <part.getValue())return "material";
                if(hatch.network()!=grid||!hatch.connected(b)||IvBuffers.controller(b)!=machine)return "offline";
                state.jobs.add(job);b.markDirty();
                boolean complete=false;
                try(var observation = com.gtl.enhancedcore.common.materialtrace.MaterialEvents.passive(grid, machine, b, job)){
                    for(var part:plan.entrySet()){
                        long received=StorageHelper.poweredExtraction(grid.getEnergyService(),
                                grid.getStorageService().getInventory(),part.getKey(),part.getValue(),source);
                        if(received>0)job.inventory.put(part.getKey(),received);
                        if(received!=part.getValue()){
                            // Partial successful extractions now belong to this job's pending refund.
                            if (observation != null) observation.commit(null);
                            return "material";
                        }
                    }
                    complete=true;
                    if (observation != null) observation.commit(null);
                }finally{
                    if(!complete){job.cancel();state.trackCancelled(job);}
                    com.gtl.enhancedcore.common.materialtrace.MaterialEvents.accepted(b, job, false);
                    b.markDirty();
                }
                for(var out:outputs(recipe))for(var peer:producers.getOrDefault(out.key(),List.of()))
                    peer.hatch.fence.observe(peer.hatch,job,b,out.key());
                jobs.add(job);read(q);
                return "submitted";
            }
            return reason;
        }
    }

    static boolean poll(PassiveHatch h){
        var grid=h.network();var machine=h.controller();
        if(machine==null){h.state="controller";return false;}
        if(!IvBuffers.targetController(machine)||!PassivePorts.supports(machine.getDefinition().getId())
                ||IvMachineScope.addConcurrent(machine.getRecipeLogic())){h.state="unsupported";return false;}
        if(grid==null){h.state="offline";return false;}
        if(!h.authorised(machine)){h.state="denied";return false;}
        if(h.rules.isEmpty()){h.state="idle";return false;}
        var context=new Context(h,machine,grid);
        h.state=context.buffers.isEmpty()?context.pausedBuffer?"paused":"buffer":"online";
        List<StockRule> ordered=new ArrayList<>(h.rules);
        Collections.rotate(ordered,-Math.floorMod(h.cursor,ordered.size()));
        ordered.sort(Comparator.comparingInt((StockRule r)->r.priority).reversed());
        boolean submitted=false;
        for(var rule:ordered) {
            try{
                rule.status=context.tryRule(rule,!submitted);
                if(rule.status.equals("submitted")){
                    rule.status="reserved";h.cursor=(h.rules.indexOf(rule)+1)%h.rules.size();
                    submitted=true;h.markDirty();
                }
            }catch(ArithmeticException|IllegalArgumentException|IllegalStateException invalid){
                rule.status="invalid";
            }
        }
        return submitted;
    }

    private static PassiveHatch authorisedPart(MEPatternBufferPartMachineBase buffer,IvJob job) {
        var node=buffer.getMainNode().getNode();
        if(node==null||!node.isActive()||!job.networkOwner.equals(node.getOwningPlayerProfileId())
                ||!(buffer instanceof MEPatternBufferPartMachine b))return null;
        var machine=IvBuffers.controller(buffer);
        var state=IvBuffers.state(buffer);
        if(machine==null||state==null||!state.healthy()||!IvBuffers.ownerKey(machine).equals(state.owner))return null;
        for(var part:machine.getParts())if(part instanceof PassiveHatch h&&job.networkOwner.equals(h.owner)
                &&h.controller()==machine&&h.authorised(machine)&&h.connected(b))return h;
        return null;
    }
    /** A replacement may drain an old job only on the original controller, storage owner and local grid. */
    public static boolean sameNetwork(MEPatternBufferPartMachineBase buffer,IvJob job) {
        return job.producer==null||authorisedPart(buffer,job)!=null;
    }
    /** Optional rule label for a material event. Never resolve a new hatch at the same position as the original one. */
    public static AEKey ruleTarget(net.minecraft.server.level.ServerPlayer player, MEPatternBufferPartMachine buffer,
                                   UUID hatchId, UUID ruleId) {
        if (hatchId == null || ruleId == null || buffer == null || !player.server.isSameThread()) return null;
        var machine = IvBuffers.controller(buffer);
        if (machine == null) return null;
        for (var part : machine.getParts()) {
            if (!(part instanceof PassiveHatch h) || !hatchId.equals(h.identity) || !h.owns(player)
                    || !h.connected(buffer) || h.controller() != machine || !h.authorised(machine)
                    || !com.gtl.enhancedcore.common.ordertrace.MaterialOrders.visible(player, h)) continue;
            for (var rule : h.rules) if (ruleId.equals(rule.id)) return rule.target;
        }
        return null;
    }
    private static void release(MEPatternBufferPartMachine buffer,IvJob job){
        if(job.active()||job.cancelled||job.remaining<=0)return;
        job.cancel();
        IvBuffers.state(buffer).trackCancelled(job);
        buffer.markDirty();
    }
    /** Release an unpaid reservation even when a disabled machine never reaches its start loop. */
    static void reconcile(PassiveHatch h){
        var machine=h.controller();
        if(machine==null||h.network()==null||!h.authorised(machine))return;
        Context context=null;
        for(var b:IvBuffers.collect(machine))for(var job:IvBuffers.jobs(b)){
            if(job.producer==null||job.active()||job.cancelled||job.remaining<=0||authorisedPart(b,job)!=h)continue;
            var rule=h.rules.stream().filter(q->q.enabled&&q.id.equals(job.rule)&&h.identity.equals(job.producer))
                    .findFirst().orElse(null);
            if(rule==null){release(b,job);continue;}
            if(context==null)context=new Context(h,machine,h.network());
            if(!context.stillNeeded(rule,job))release(b,job);
        }
    }
    /** Only release unstarted material. Paid work and its rolled outputs drain through the original order. */
    public static boolean allowStart(MEPatternBufferPartMachine buffer,IvJob job) {
        if(job.producer==null)return true;
        var h=authorisedPart(buffer,job);
        if(h==null)return false;
        if(h.identity.equals(job.producer))for(var q:h.rules)if(q.id.equals(job.rule)&&q.enabled
                &&job.pattern.equals(buffer.getPatternInventory().getStackInSlot(job.slot).save(new CompoundTag()))){
            var machine=h.controller();
            if(!(machine instanceof WorkableElectricMultiblockMachine e)||GridEnergyInputs.stored(e)<=0
                    ||GridBridge.blocked(e))return false;
            var context=new Context(h,machine,h.network());
            if(context.unresolved.contains(q.target))return false;
            if(context.stillNeeded(q,job))return true;
        }
        release(buffer,job);
        return false;
    }
}
