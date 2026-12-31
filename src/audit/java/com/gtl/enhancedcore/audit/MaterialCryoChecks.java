package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialHistory.Kind.*;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gtl.enhancedcore.common.production.OrdinaryEvents;
import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.gtl.enhancedcore.common.ordertrace.DispatchReceipt;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Deterministic server fixture, not AE submissions. Use two registered recipes and
 * loaded endpoints. Only the optional cancelled fixture enters an empty test buffer to check
 * the real reload and powered refund path. Its inputs and original receipt are synthetic. */
final class MaterialCryoChecks {
    private static IvJob fixture(int index, GTRecipe recipe, int count, AEKey fuel) {
        Map<AEKey,Long> input = new LinkedHashMap<>();
        IvRecipeInputs.outputs(recipe.inputs).forEach((k,n) -> input.put(k, Math.multiplyExact(n,count)));
        var job = new IvJob(1, recipe.copy(), new CompoundTag(), input, Map.of(), count);
        var root = new CompoundTag();
        var data = new CompoundTag();
        for (String name : List.of("order","plan","dispatch","machine")) data.putUUID(name, UUID.randomUUID());
        data.putUUID("buffer",IvBuffers.state(buffers[index]).identity);
        data.putLong("position",machines[index].getPos().asLong());
        data.put("selected",IvJob.saveStock(input));
        data.put("key",fuel.toTagGeneric());
        data.putLong("operations",count);
        data.putString("returned","0");
        root.put("orderTrace",data);
        job.trace=DispatchReceipt.read(root);
        require(job.trace!=null,"controlled receipt");
        MaterialEvents.accepted(buffers[index], job, false);
        return job;
    }
    private static void start(int index, IvJob job, int count, AEKey fuel) {
        Map<AEKey,Long> paid = new LinkedHashMap<>();
        IvRecipeInputs.outputs(job.recipe.inputs).forEach((k,n)->{
            long take = Math.multiplyExact(n,count);
            paid.put(k,take);
            long left = job.inventory.get(k)-take;
            require(left>=0,"controlled debit");
            if(left>0) job.inventory.put(k,left);
            else job.inventory.remove(k);
        });
        job.remaining-=count;
        job.parallel=count;
        job.completion.put(fuel,Math.multiplyExact(IvRecipeInputs.outputs(job.recipe.outputs).get(fuel),count));
        ProductionMeter.consumed(machines[index],job,paid);
    }
    private static void deliver(IvJob j, AEKey key, long took) throws Exception {
        if(took==0)return;
        var allocate=IvJob.class.getDeclaredMethod("deliveredProduct",AEKey.class,long.class);
        allocate.setAccessible(true);
        long left=j.pending.get(key)-took;
        require(left>=0 && (long)allocate.invoke(j,key,took)==took,"exact delivery");
        if(left>0)j.pending.put(key,left);
        else {
            j.pending.remove(key);
            j.deliveredOperations+=j.pendingOperations;
            j.pendingOperations=0;
        }
        j.validateAccounting();
    }
    @SuppressWarnings("unchecked")
    private static long amount(Object target, IvJob job, MaterialHistory.Kind kind) {
        var r=MaterialOrders.receipt(job);
        var history=(MaterialHistory<MaterialSource>)field(target,"history");
        var snapshot=history.totals(1,System.currentTimeMillis()+1000);
        require(!snapshot.partial(),"fixture detail dropped");
        return snapshot.sources().stream().filter(l->l.kind()==kind && job.id.equals(l.source().task)
                && r.order().equals(l.source().order) && r.plan().equals(l.source().plan)
                && r.dispatch().equals(l.source().dispatch) && job.recipe.id.equals(l.source().recipe))
                .mapToLong(l->l.count().longValueExact()).sum();
    }
    @SuppressWarnings("unchecked")
    private static long ordinaryCount(Object target, GTRecipe recipe, MaterialHistory.Kind kind) {
        var h=(MaterialHistory<MaterialSource>)field(target,"history");
        return h.totals(1,System.currentTimeMillis()+1000).sources().stream()
                .filter(l->l.kind()==kind && l.source().owner()==machines[0] && l.source().task==null
                        && l.source().order==null && recipe.id.equals(l.source().recipe))
                .mapToLong(l->l.count().longValueExact()).sum();
    }
    private static void ordinary(GTRecipe recipe, AEKey ice, AEKey fuel, Object inputTarget, Object outputTarget) {
        var machine=machines[0];
        require(!ProductionMeter.watching(machine),"meter idle");
        var inputs=new HashMap<RecipeCapability<?>,List<Object>>();
        var outputs=new HashMap<RecipeCapability<?>,List<Object>>();
        recipe.inputs.forEach((cap,list)->inputs.put(cap,list.stream().map(c->(Object)c.content).toList()));
        recipe.outputs.forEach((cap,list)->outputs.put(cap,list.stream().map(c->(Object)c.content).toList()));
        var in=OrdinaryEvents.captureInterested(machine,inputs);
        var out=OrdinaryEvents.captureInterested(machine,outputs);
        require(in!=null && in.amounts().equals(Map.of(ice,16L)) && out!=null && out.amounts().equals(Map.of(fuel,1000L)),
                "single-grid ordinary selection "+in+" / "+out);
        OrdinaryEvents.committed(machine,IO.IN,in,recipe);
        try(var unpaid=new OrdinaryEvents.Rolled(machine)) {
            OrdinaryEvents.committed(machine,IO.OUT,out,recipe);
        }
        require(ordinaryCount(outputTarget,recipe,PRODUCED)==0,"uncommitted output");
        try(var success=new OrdinaryEvents.Rolled(machine)) {
            OrdinaryEvents.committed(machine,IO.OUT,out,recipe);
            success.committed(recipe);
        }
        require(ordinaryCount(inputTarget,recipe,CONSUMED)==16 && ordinaryCount(outputTarget,recipe,PRODUCED)==1000
                && !ProductionMeter.watching(machine),"ordinary evidence independent of AE job");
        record("PASS controlled ordinary callbacks on one connected machine, meter idle, two unrelated liquids filtered, failed output 0, consumed 16, produced 1000");
    }
    private static void collision(GTRecipe mixer, GTRecipe refining, AEKey shard, AEKey fuel,
                                  Object ice, Object output) throws Exception {
        var a=fixture(0,mixer,2,fuel);
        var blueprint=fixture(1,refining,1,fuel);
        var copy=blueprint.save();
        copy.putUUID("id",a.id);
        MaterialEvents.retired(blueprint);
        var b=IvJob.load(copy);
        var index=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialJobs");
        var unique=index.getDeclaredMethod("get",UUID.class);
        var exact=index.getDeclaredMethod("exact",IvJob.class);
        var select=index.getDeclaredMethod("selected",UUID.class,UUID.class,
                com.gregtechceu.gtceu.api.machine.MetaMachine.class);
        unique.setAccessible(true);exact.setAccessible(true);select.setAccessible(true);
        MaterialEvents.accepted(buffers[1],b,true);
        try {
            var ra=MaterialOrders.receipt(a);
            var rb=MaterialOrders.receipt(b);
            var left=exact.invoke(null,a);var right=exact.invoke(null,b);
            require(a.id.equals(b.id) && !ra.dispatch().equals(rb.dispatch()) && left!=right && left!=null && right!=null
                    && unique.invoke(null,a.id)==null,"bare task collision rejected");
            require(select.invoke(null,a.id,ra.dispatch(),machines[0])==left
                    && select.invoke(null,b.id,rb.dispatch(),machines[1])==right
                    && select.invoke(null,a.id,rb.dispatch(),machines[0])==null
                    && select.invoke(null,b.id,ra.dispatch(),machines[1])==null,"crossed receipt rejected");
            start(0,a,1,fuel);start(1,b,1,fuel);
            require(amount(ice,a,CONSUMED)==16 && amount(ice,b,CONSUMED)==8,"collided payments");
            a.completeBatch();deliver(a,fuel,1000);
            MaterialEvents.retired(a);
            MaterialEvents.retired(a);
            ProductionMeter.consumed(machines[0],a,Map.of(shard,777L));
            require(unique.invoke(null,b.id)==right && exact.invoke(null,a)==null
                    && amount(ice,a,CONSUMED)==16 && amount(ice,b,CONSUMED)==8,"late payment rejected");
            b.completeBatch();deliver(b,fuel,8000);
            require(amount(output,a,PRODUCED)==1000 && amount(output,b,PRODUCED)==8000
                    && amount(output,a,DELIVERED)==1000 && amount(output,b,DELIVERED)==8000,"collided production and delivery");
        } finally {
            MaterialEvents.retired(a);
            MaterialEvents.retired(b);
        }
        require(unique.invoke(null,b.id)==null,"collided jobs released");
        record("PASS controlled same task UUID, two buffers and two dispatches, wrong routes rejected, paid 16/8, late 777 ignored, produced and delivered 1000/8000, both retired");
    }
    private static void refund(GTRecipe mixer, AEKey shard, AEKey fuel, Object ice, Object output) throws Exception {
        var buffer=buffers[0];
        var state=IvBuffers.state(buffer);
        require(state!=null && state.healthy() && state.jobs.isEmpty()
                && IvBuffers.bind(buffer,machines[0]) && state.dedicated(),"empty isolated buffer");
        var entry=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialJobs")
                .getDeclaredMethod("get",UUID.class);
        entry.setAccessible(true);
        var initial=stock.getOrDefault(shard,0L);
        var order=fixture(0,mixer,128,fuel);
        start(0,order,64,fuel);
        order.halted=true;
        order.cancel();
        state.jobs.add(order);
        state.trackCancelled(order);
        require(order.refunds.get(shard)==1024 && amount(ice,order,CONSUMED)==1024
                && amount(output,order,PRODUCED)==0 && entry.invoke(null,order.id)!=null,"only unused stock refundable");
        state.load(state.save());
        require(state.healthy() && state.jobs.size()==1 && entry.invoke(null,order.id)==null,"old identity retired");
        com.gtl.enhancedcore.common.ordertrace.DispatchBook.restore(buffer);
        var restored=state.jobs.getFirst();
        require(restored!=order && restored.id.equals(order.id) && entry.invoke(null,order.id)!=null
                && restored.refunds.get(shard)==1024 && restored.completion.isEmpty(),"restored halted task");
        IvCancellation.returnStock(buffer);
        require(state.jobs.isEmpty() && restored.refunds.isEmpty() && entry.invoke(null,order.id)==null
                && stock.getOrDefault(shard,0L)-initial==1024,"real powered refund "+restored.refunds);
        IvCancellation.returnStock(buffer);
        require(stock.get(shard)-initial==1024 && amount(ice,order,REFUND)==1024 && amount(ice,order,DELIVERED)==0
                && amount(output,order,PRODUCED)==0,"no duplicate refund or product");
        // Only this detached fixture is discarded. Leave the connected buffer intact.
        var discard=new IvBufferState();
        var unused=fixture(0,mixer,1,fuel);
        discard.jobs.add(unused);
        require(entry.invoke(null,unused.id)!=null,"discard precondition");
        discard.discardTasks();
        require(discard.jobs.isEmpty() && entry.invoke(null,unused.id)==null && amount(ice,unused,REFUND)==0
                && stock.get(shard)-initial==1024,"manual discard must only retire evidence");
        record("PASS controlled halt/cancel, buffer save/load, restore, powered refund 1024 then retry 0, no product, detached discard released task");
    }
    static void check(GTRecipe mixer, GTRecipe refining) throws Exception {
        var grid=storage.getGrid();
        var shard=IvRecipeInputs.outputs(mixer.inputs).keySet().stream()
                .filter(k->k.getId().toString().equals("kubejs:ice_shard")).findFirst().orElseThrow();
        var fuel=IvRecipeInputs.outputs(mixer.outputs).keySet().stream()
                .filter(k->k.getId().toString().equals("kubejs:cryo_fuel")).findFirst().orElseThrow();
        var tracker=Class.forName("com.gtl.enhancedcore.common.materialtrace.MaterialTracker");
        var acquire=tracker.getDeclaredMethod("acquire",IGrid.class,AEKey.class);
        acquire.setAccessible(true);
        var ice=acquire.invoke(null,grid,shard);
        var output=acquire.invoke(null,grid,fuel);
        var release=tracker.getDeclaredMethod("release",ice.getClass());
        release.setAccessible(true);
        var a=fixture(0,mixer,128,fuel);
        var b=fixture(1,refining,8,fuel);
        try {
            var first=MaterialOrders.receipt(a);
            var second=MaterialOrders.receipt(b);
            require(!first.order().equals(second.order()) && !first.machine().equals(second.machine())
                    && !first.buffer().equals(second.buffer()) && !a.id.equals(b.id),"two identities");
            start(0,a,64,fuel);
            start(1,b,8,fuel);
            long accepted=first.inputs().get(shard);
            long held=4096-accepted;
            require(accepted==2048 && held==2048 && a.inventory.get(shard)==1024 && amount(ice,a,CONSUMED)==1024
                    && amount(ice,b,CONSUMED)==64 && amount(output,a,PRODUCED)==0,"controlled operation");
            b.completeBatch();
            a.completeBatch();
            deliver(a,fuel,48000);
            deliver(b,fuel,64000);
            deliver(a,fuel,0);
            require(a.pendingProduct(fuel)==16000 && b.pending.isEmpty() && amount(output,a,DELIVERED)==48000
                    && amount(output,b,DELIVERED)==64000,"partial returns isolated");
            deliver(a,fuel,16000);
            require(a.pending.isEmpty() && amount(output,a,PRODUCED)==64000 && amount(output,a,DELIVERED)==64000
                    && amount(output,b,PRODUCED)==64000 && amount(output,b,DELIVERED)==64000,"produced once per job");
            ordinary(mixer,shard,fuel,ice,output);
            if (RUN.contains("refund")) refund(mixer,shard,fuel,ice,output);
            if (RUN.contains("collision")) collision(mixer,refining,shard,fuel,ice,output);
            require(amount(ice,a,CONSUMED)==1024 && amount(output,a,PRODUCED)==64000,"ordinary must not alter order");
            record("PASS controlled two-recipe IvJob callbacks, distinct fixture IDs, mixer 2048/1024/1024, 64000=48000+0+16000, refining 64 -> 64000");
        } finally {
            MaterialEvents.retired(a);
            MaterialEvents.retired(b);
            release.invoke(null,ice);
            release.invoke(null,output);
        }
    }
}
