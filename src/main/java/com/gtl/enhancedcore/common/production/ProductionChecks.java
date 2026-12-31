package com.gtl.enhancedcore.common.production;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.OpticalComputationHatchMachine;
import com.gregtechceu.gtceu.utils.ResearchManager;
import com.gtl.enhancedcore.common.machine.hatch.CreativeComputationReceiverHatchMachine;
import com.gtl.enhancedcore.common.machine.hatch.QuantumDataAccessHatchMachine;
import org.gtlcore.gtlcore.api.machine.computation.ComputationConnections;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.machine.trait.*;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.common.recipe.condition.*;
import com.gtl.enhancedcore.common.machine.ore.OreCenterMachine;
import com.gtl.enhancedcore.common.recipe.*;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.api.machine.multiblock.IParallelInfo;
import org.gtlcore.gtlcore.api.machine.trait.ILockRecipe;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.maintenance.IGravityPartMachine;
import org.gtlcore.gtlcore.common.recipe.condition.GravityCondition;
import static com.gtl.enhancedcore.common.production.Production.tr;
import static com.gtl.enhancedcore.common.production.ProductionRoutes.*;

/** No search, start, modifier, computation reservation, chance calculation or handler cache calls. */
final class ProductionChecks {
    private final WorkableMultiblockMachine m;
    private final List<CompoundTag> lines=new ArrayList<>();
    private static final int FAIL=0,UNKNOWN=1,PASS=2,INFO=3,NA=4;
    ProductionChecks(WorkableMultiblockMachine m){this.m=m;}
    private static int test(boolean ok){return ok?PASS:FAIL;}
    private static Component yes(boolean value){return tr(value?"yes":"no");}
    private static String json(Object value){
        return Component.Serializer.toJson(value instanceof Component c?c:Component.literal(String.valueOf(value)));
    }
    private void line(String name,Object value,Object needed,int state,String location){
        if(lines.size()>=256)return;
        CompoundTag n=new CompoundTag();n.putString("name",name);n.putInt("result",state);
        n.putString("value",json(value));n.putString("need",json(needed));n.putString("where",location);lines.add(n);
    }
    static boolean isolated(WorkableMultiblockMachine m){
        return IvBuffers.targetController(m)&&!IvMachineScope.addConcurrent(m.getRecipeLogic())&&!IvBuffers.collect(m).isEmpty();
    }
    static long[] capacity(WorkableMultiblockMachine m){
        if(!m.isFormed())return new long[]{0,0};
        if(m instanceof OreCenterMachine ore)return new long[]{ore.getTheoreticalParallel(),ore.threadCapacity()};
        if(isolated(m)){
            int threads=IvMachineScope.threads(m);
            long p=IvMachineScope.parallel(m);
            if(m instanceof com.gtl.enhancedcore.common.machine.dt3.Dt3Machine)return new long[]{p+2,threads};
            return new long[]{IvMachineScope.unlimitedParallel(m)?Long.MAX_VALUE:IvNativeCapacity.budget(p,threads),threads};
        }
        long parallel=m instanceof IParallelInfo i?i.getTheoreticalParallel():IvMachineScope.parallel(m);
        int threads=m.getRecipeLogic() instanceof GTLAddMultipleRecipesLogic a?a.getMultipleThreads():1;
        // The gas collector uses ThreadLimitedRecipeLogic.perRecipe. Its getter is a per-recipe ceiling.
        if(m instanceof com.gtl.enhancedcore.common.machine.LargeGasCollectorMachine gas)
            parallel=IvNativeCapacity.budget(gas.getMaxParallel(),threads);
        return new long[]{Math.max(1,parallel),Math.max(1,threads)};
    }
    CompoundTag inspect(GTRecipe chosen,MEPatternBufferPartMachine selected,int slot) {
        var data=new CompoundTag();
        var logic=m.getRecipeLogic();
        String source=chosen==null?"basic":selected==null?"selected":"pattern";
        var recipe=chosen;
        IvJob order=null;
        long threads=0,parallel=0;
        boolean loaded=m.isFormed()&&m.isRecipeLogicAvailable()&&!m.getMultiblockState().hasError();
        if(loaded)for(var part:m.getParts()){
            var pos=part.self().getPos();
            var level=(net.minecraft.server.level.ServerLevel)m.getLevel();
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null||com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(chunk,pos)!=part.self()){
                loaded=false;break;
            }
        }
        line("structure",yes(m.isFormed()),yes(true),test(m.isFormed()),"structure");
        if(m.isFormed())line("loaded",yes(loaded),yes(true),test(loaded),"parts");
        line("switch",yes(logic.isWorkingEnabled()),yes(true),test(logic.isWorkingEnabled()),"redstone");
        if(loaded) {
            int signal=0;
            boolean known=true;
            for(var side:net.minecraft.core.Direction.values()){
                var pos=m.getPos().relative(side);
                if(!m.getLevel().hasChunksAt(pos.offset(-1,0,-1),pos.offset(1,0,1))){known=false;continue;}
                signal=Math.max(signal,m.getLevel().getSignal(pos,side));
            }
            line("redstone",known?signal:"?",tr("configured"),known?INFO:UNKNOWN,"redstone");
        }
        var buffers=loaded?IvBuffers.collect(m):List.<MEPatternBufferPartMachine>of();
        boolean iso=loaded&&isolated(m);
        for(var buffer:buffers){
            boolean online=buffer.getMainNode().isActive();
            line("network",yes(online),buffer.getPos().toShortString(),test(online),"assembly");
            for(var job:IvBuffers.jobs(buffer)){
                if(job.done())continue;
                if(job.active()){threads++;parallel=add(parallel,job.parallel);}
                if(chosen==null&&(order==null||order.error.isEmpty()&&!job.error.isEmpty())){
                    order=job;selected=buffer;slot=job.slot;recipe=job.recipe;
                    source=!job.pending.isEmpty()?"buffer":!job.error.isEmpty()?"refused":job.active()?"running":"queued";
                }
                if(!job.pending.isEmpty())line("recovery",job.pending.size(),buffer.getPos().toShortString()+" #"+(job.slot+1),FAIL,"pending");
                if(!job.error.isEmpty())line("order",Component.translatable(job.error),
                        buffer.getPos().toShortString()+" #"+(job.slot+1),FAIL,"assembly");
            }
            var state=IvBuffers.state(buffer);
            if(state!=null&&!state.message.isEmpty()&&!state.message.equals("gtl_enhancedcore.gui.iv_cancel_message")){
                int refused=state.refusedSlot();
                line("order",Component.translatable(state.message),buffer.getPos().toShortString()+
                        (refused<0?"":" #"+(refused+1)),FAIL,"assembly");
                if(chosen==null&&order==null&&refused>=0){
                    source="refused";selected=buffer;slot=refused;
                }
            }
        }
        if(loaded&&!iso&&m instanceof OreCenterMachine ore){
            threads=ore.runningThreads();parallel=ore.getActualParallel();
            var status=ore.productionState();
            line("ore",Component.translatable("gui.gtl_enhancedcore.ore_center.state."+status),"—",
                    Set.of("offline","blocked","power","fuel","fluid","paused").contains(status)?FAIL:INFO,"ore");
        }else if(loaded&&!iso){
            if(chosen==null&&logic.getLastRecipe()!=null&&(logic.isWorking()||logic.isWaiting())){
                recipe=logic.getLastOriginRecipe()!=null?logic.getLastOriginRecipe():logic.getLastRecipe();
                source=logic.isWaiting()?"refused":"running";
            }
            if(logic.isWorking()){
                var working=logic.getLastRecipe();
                threads=logic instanceof OrdinaryEvents.Batch batch?batch.production$threads(working):1;
                parallel=logic instanceof OrdinaryEvents.Batch batch?batch.production$parallel(working):
                        m instanceof IParallelInfo i?i.getActualParallel():working==null?-1:working.parallels;
            }
        }
        if(loaded){
            var limits=capacity(m);
            line("threads",threads<0?"?":threads,limits[1],threads<0?UNKNOWN:threads>=limits[1]&&chosen!=null?FAIL:INFO,"queue");
            line("parallel",parallel<0?"?":parallel,limits[0],parallel<0?UNKNOWN:parallel>=limits[0]&&chosen!=null?FAIL:INFO,"queue");
        }
        for(var detail:MachineDiagnostics.currentDetails(m)){
            if(detail.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                    &&t.getKey().endsWith("no_recipe"))continue;
            line("actual",detail,"—",FAIL,"controller");
        }
        if(loaded)for(var part:m.getParts())if(part instanceof PassiveHatch h){
            if(!Set.of("online","idle").contains(h.state))line("passive",tr("status."+h.state),h.getPos().toShortString(),FAIL,"passive");
            for(var rule:h.rules)if(rule.enabled&&rule.active&&!Set.of("reserved","idle","working").contains(rule.status)){
                line("passive",tr("status."+rule.status),rule.target.getDisplayName(),FAIL,"hatch");
                if(recipe==null&&source.equals("basic")){recipe=resolve(m,rule.type,rule.recipe);source="passive";}
            }
        }
        if(loaded&&m instanceof WorkableElectricMultiblockMachine electric)power(electric,recipe,order);
        if(loaded&&recipe!=null){
            line("type",iso?tr("isolated"):m.getRecipeType()==null?"—":m.getRecipeType().registryName,recipe.recipeType.registryName,
                    test(iso?Arrays.asList(m.getRecipeTypes()).contains(recipe.recipeType):
                            m.getRecipeType()==recipe.recipeType||logic instanceof GTLAddMultipleRecipesLogic),"mode");
            if(logic instanceof ILockRecipe lock&&lock.isLock()&&lock.getLockRecipe()!=null)
                line("lock",lock.getLockRecipe().id,recipe.id,test(lock.getLockRecipe().id.equals(recipe.id)
                        &&lock.getLockRecipe().recipeType==recipe.recipeType),"mode");
            conditions(recipe);
            if(!(m instanceof OreCenterMachine)){
                if(selected==null&&!buffers.isEmpty()){selected=buffers.getFirst();slot=-1;}
                materials(recipe,selected,slot,order,source);
            }
        }
        if(selected!=null)data.putString("slot",selected.getPos().toShortString()+(slot<0?"":" #"+(slot+1)));
        data.putString("source",source);
        data.putString("recipe",recipe==null?"":recipe.id.toString());
        lines.sort(Comparator.comparingInt(row->row.getInt("result")));
        var list=new ListTag();list.addAll(lines);data.put("lines",list);return data;
    }

    private void power(WorkableElectricMultiblockMachine e,GTRecipe r,IvJob order){
        if(e instanceof OreCenterMachine ore&&ore.wirelessPayment()){
            var available=ore.productionBalance();var due=ore.nextPayment();
            line("tier",GTValues.VN[ore.productionTier()],"—",INFO,"power");
            line("grid",available+" EU",due.signum()==0?"—":due+" EU",due.signum()==0?INFO:test(available.compareTo(due)>=0),"power");
            if(GridBridge.blocked(e))line("reserve",tr("no"),tr("yes"),FAIL,"power");
            return;
        }
        var grid=GridEnergyInputs.find(e);
        var rails=new TreeMap<Long,Long>();
        BigInteger power=BigInteger.ZERO;
        for(var in:GridEnergyInputs.energyInputs(e)){
            long v=Math.max(0,in.getInputVoltage()),a=Math.max(0,in.getInputAmperage());
            if(v>0&&a>0){
                rails.merge(v,a,ProductionChecks::add);
                power=power.add(BigInteger.valueOf(v).multiply(BigInteger.valueOf(a)));
            }
        }
        var supply=new StringJoiner(" + ");
        rails.forEach((v,a)->supply.add(v+" V × "+a+" A"));
        boolean unbounded=grid!=null&&grid.gridEnergyUnboundedPower();
        long base=r==null?0:Math.max(0,RecipeHelper.getInputEUt(r));
        BigInteger required=order!=null&&order.active()?order.energyLeft.min(order.nativeWireless?order.nativeWirelessEUt:
                order.ivGalaxy?order.ivGalaxyEUt:BigInteger.valueOf(order.eut)):BigInteger.valueOf(base);
        int tier=r==null?0:Math.clamp(RecipeHelper.getRecipeEUtTier(r),0,GTValues.MAX);
        line("tier",GTValues.VN[Math.clamp(e.getTier(),0,GTValues.MAX)],r==null?"—":GTValues.VN[tier],
                r==null?INFO:test(e.getTier()>=tier),"power");
        line("supply",unbounded?"∞":rails.isEmpty()?"?":supply.toString(),r==null?"—":base+" EU/t",
                r==null?INFO:unbounded?PASS:rails.isEmpty()?UNKNOWN:test(power.compareTo(BigInteger.valueOf(base))>=0),"power");
        BigInteger available=grid==null?BigInteger.valueOf(GridEnergyInputs.stored(e)):grid.gridEnergyAvailable();
        boolean blocked=GridBridge.blocked(e);
        line(grid==null?"energy":"grid",available+" EU",r==null?"—":required+" EU",
                blocked?FAIL:r==null?INFO:test(available.compareTo(required)>=0),"power");
        if(blocked)line("reserve",tr("no"),tr("yes"),FAIL,"power");
    }
    private void conditions(GTRecipe r){
        if(r.data.contains("ebf_temp")){
            int temp=r.data.getInt("ebf_temp");
            long heat=-1;
            if(m instanceof CoilWorkableElectricMultiblockMachine coil&&coil.getCoilType()!=null)
                heat=coil.getCoilType().getCoilTemperature()+100L*Math.max(0,coil.getTier()-2);
            else if(m instanceof com.gtladd.gtladditions.api.machine.multiblock.GTLAddCoilWorkableElectricMultipleRecipesMultiblockMachine coil&&coil.getCoilType()!=null)
                heat=coil.getCoilType().getCoilTemperature()+100L*Math.max(0,coil.getTier()-2);
            else if(m instanceof com.gtl.enhancedcore.common.machine.dt3.Dt3Machine dt)heat=dt.maximumHeat();
            line("heat",heat<0?"?":heat+" K",temp+" K",heat<0?UNKNOWN:test(heat>=temp),"coil");
        }
        for(var condition:r.conditions){
            var tip=condition.getTooltips();
            if(condition instanceof ResearchCondition research){
                List<String> ids=new ArrayList<>();for(var entry:research.data)ids.add(entry.getResearchId());
                research(r,ids,condition.isOr(),condition.isReverse());
            }else if(condition instanceof CleanroomCondition||condition instanceof GravityCondition){
                boolean gravity=condition instanceof GravityCondition;
                Object current;
                if(gravity)current=m.getParts().stream().filter(IGravityPartMachine.class::isInstance)
                        .map(p->String.valueOf(((IGravityPartMachine)p).getCurrentGravity())).findFirst().orElse("—");
                else current=yes(m.getCleanroom()!=null&&m.getCleanroom().isClean());
                int result=condition.isOr()?UNKNOWN:test(condition.test(r,m.getRecipeLogic())!=condition.isReverse());
                line(gravity?"gravity":"cleanroom",current,tip==null?"?":tip,result,"environment");
            }else line("module","?",tip==null?tr("configured"):tip,UNKNOWN,"module");
        }
        var cwus=r.getTickInputContents(CWURecipeCapability.CAP);
        if(!cwus.isEmpty()) {
            boolean waived=ComputationWaivers.engravingLaserPlant(m.getDefinition().getId().toString(),m.isFormed());
            boolean creative=false;
            int receivers=0;
            for(var part:m.getParts())if(part instanceof OpticalComputationHatchMachine hatch&&!hatch.isTransmitter()){
                receivers++;
                if(hatch instanceof CreativeComputationReceiverHatchMachine&&ComputationConnections.loaded(hatch))creative=true;
            }
            // A simulated computation request may still traverse an optical network or update its epoch.
            // Only a directly attached unlimited receiver proves availability without touching that ledger.
            Object have=waived?tr("waived"):creative?"∞ CWU/t":tr("hatches",receivers);
            int result=waived?NA:creative?PASS:UNKNOWN;
            line("computation",have,cwus.stream().map(c->String.valueOf(c.content)).toList()+" CWU/t",result,"computation");
        }
    }

    private void research(GTRecipe recipe,List<String> ids,boolean group,boolean reverse){
        boolean definitive=true,known=false;
        var available=new LinkedHashSet<String>();
        int count=0;
        for(var part:m.getParts())if(part instanceof IDataAccessHatch){
            count++;
            if(!(part instanceof DataAccessHatchMachine hatch)){definitive=false;continue;}
            if(hatch.isCreative()){known=true;available.add("∞");break;}
            boolean modules=hatch instanceof QuantumDataAccessHatchMachine;
            if(!modules&&hatch.getClass()!=DataAccessHatchMachine.class)definitive=false;
            for(int i=0;i<hatch.importItems.getSlots();i++){
                var item=hatch.importItems.getStackInSlot(i);
                if(item.isEmpty())continue;
                // isRecipeAvailable() can rebuild a live cache. Inspect a private copy of the data medium.
                var copy=item.copy();
                if(!ResearchManager.isStackDataItem(copy,modules)){definitive=false;continue;}
                var pair=ResearchManager.readResearchId(copy);
                if(pair==null||pair.getFirst()==null)continue;
                available.add(pair.getSecond());
                var entries=pair.getFirst().getDataStickEntry(pair.getSecond());
                if(entries!=null&&entries.stream().anyMatch(candidate->candidate.id.equals(recipe.id)&&candidate.recipeType==recipe.recipeType))known=true;
            }
        }
        int result=group||!known&&(!definitive||count==0)?UNKNOWN:test(known!=reverse);
        line("research",available.isEmpty()?tr("hatches",count):String.join(", ",available),String.join(", ",ids),result,"research");
    }

    private void materials(GTRecipe recipe,MEPatternBufferPartMachine buffer,int slot,IvJob job,String source){
        if(job!=null&&(job.active()||!job.pending.isEmpty())||"running".equals(source)){
            line("input",tr("committed"),"—",NA,"queue");
        }else{
            var stock=new HashMap<AEKey,Long>();
            var fixed=new HashMap<AEKey,Long>();
            boolean exact=true;
            if(buffer!=null){
                if(job!=null){
                    stock.putAll(job.inventory);
                    fixed.putAll(IvBuffers.availableVirtual(buffer,job));
                }else{
                    fixed.putAll(slot<0?IvBuffers.sharedCatalysts(buffer):IvBuffers.virtual(buffer,slot));
                    if(slot>=0){
                        var ref=IvBuffers.reference(buffer,slot);
                        if(ref!=null)fixed.putAll(IvPatternAdmission.virtualStock(fixed,ref.fixed(),IvBuffers::isCircuit));
                    }
                    if(buffer.getMainNode().isActive()&&buffer.getGrid()!=null){
                        for(var material:inputs(recipe))if(!material.fixed())for(var k:material.variants())
                            stock.put(k,buffer.getGrid().getStorageService().getInventory().extract(k,Long.MAX_VALUE,
                                    Actionable.SIMULATE,IActionSource.ofMachine(buffer)));
                    }else exact=false;
                }
            }else{
                Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
                for(var cap:List.of(ItemRecipeCapability.CAP,FluidRecipeCapability.CAP)){
                    var handlers=m.getCapabilitiesProxy().get(IO.IN,cap);
                    if(handlers==null)continue;
                    for(var handler:handlers)if(seen.add(handler)){
                        if(handler instanceof NotifiableItemStackHandler items){
                            for(int i=0;i<items.getSlots();i++){
                                var stack=items.getStackInSlot(i);
                                if(!stack.isEmpty())stock.merge(AEItemKey.of(stack),(long)stack.getCount(),ProductionChecks::add);
                            }
                        }else if(handler instanceof NotifiableFluidTank fluids){
                            for(int i=0;i<fluids.getTanks();i++){
                                var stack=fluids.getFluidInTank(i);
                                if(!stack.isEmpty())stock.merge(IvRecipeInputs.fluidKey(stack),stack.getAmount(),ProductionChecks::add);
                            }
                        }else exact=false;
                    }
                }
            }
            // Fixed keys and virtual circuits must never make consumables look available.
            var required=new LinkedHashMap<Material,Long>();
            for(var material:inputs(recipe))required.merge(new Material(material.variants(),0,material.fixed()),
                    material.amount(),ProductionChecks::add);
            for(var entry:required.entrySet()){
                var material=entry.getKey();long amount=entry.getValue();
                var key=material.variants().getFirst();long have=0;
                var available=buffer!=null&&material.fixed()?fixed:stock;
                for(var k:material.variants())have=add(have,available.getOrDefault(k,0L));
                String units=key instanceof AEFluidKey?" mB":"";
                String name=IvBuffers.isCircuit(key)?"circuit":material.fixed()?"catalyst":"input";
                boolean known=exact||buffer!=null&&material.fixed();
                var need=tr("quantity",key.getDisplayName(),amount+units);
                if(known&&have<amount)need=need.copy().append(tr("missing",(amount-have)+units));
                line(name,have+units,need,have>=amount?PASS:known?FAIL:UNKNOWN,
                        buffer==null?"input":material.fixed()?"shared":job==null?"me":"assembly");
            }
        }
        for(var output:outputs(recipe)){
            long amount=job!=null&&!job.pending.isEmpty()?job.pendingProduct(output.key()):output.amount();
            if(amount<=0)continue;
            long accepted=-1;
            if(buffer!=null){
                if(buffer.getMainNode().isActive()&&buffer.getGrid()!=null)
                    accepted=buffer.getGrid().getStorageService().getInventory().insert(output.key(),amount,
                            Actionable.SIMULATE,IActionSource.ofMachine(buffer));
                else accepted=0;
            }else accepted=room(output.key(),amount);
            line("output",accepted<0?"?":accepted,tr("quantity",output.key().getDisplayName(),amount),
                    accepted<0?UNKNOWN:test(accepted>=amount),buffer==null?"output":"me");
        }
    }
    private static long add(long a,long b){return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
    private long room(AEKey key,long need){
        var handlers=m.getCapabilitiesProxy().get(IO.OUT,key instanceof AEItemKey?ItemRecipeCapability.CAP:FluidRecipeCapability.CAP);
        if(handlers==null)return -1;
        long left=need;boolean known=false;
        for(var h:handlers){
            if(key instanceof AEItemKey item&&h instanceof NotifiableItemStackHandler items){
                known=true;
                for(int i=0;i<items.getSlots()&&left>0;i++){
                    int n=(int)Math.min(left,item.getItem().getMaxStackSize());
                    left-=n-items.insertItemInternal(i,item.toStack(n),true).getCount();
                }
            }else if(key instanceof AEFluidKey fluid&&h instanceof NotifiableFluidTank fluids){
                known=true;
                left-=fluids.fillInternal(com.lowdragmc.lowdraglib.side.fluid.FluidStack.create(fluid.getFluid(),left,fluid.getTag()),true);
            }
            if(left<=0)return need;
        }
        return known?need-left:-1;
    }
}
