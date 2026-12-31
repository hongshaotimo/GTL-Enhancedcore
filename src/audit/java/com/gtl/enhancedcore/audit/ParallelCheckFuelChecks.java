package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.ParallelCheckClientChecks.*;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.core.definitions.*;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.parallelcheck.*;
import com.gtl.enhancedcore.common.production.ProductionMeter;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

/** Real mixer and fuel refinery recipes on separate, fully formed controllers. No accepted job is edited. */
final class ParallelCheckFuelChecks {
    static final boolean RUNNING=RUN.startsWith("fieldparallelfuel");
    static final boolean FULL=RUN.contains("complete");
    static final GTRecipe[] recipes=new GTRecipe[2];
    static long firstIssue, firstBatch;
    static boolean again,meterMatches;
    static volatile boolean linked;
    static boolean sawParallel,sawFailure;
    static MaterialView original;
    static UUID newOrder;
    static final List<IvJob> pair = new ArrayList<>();
    static BlockPos access;
    static volatile int age;
    static volatile boolean ready;
    static int c;
    static void build(ServerPlayer p) {
        if (!RUNNING) return;
        try {buildNative(p);wireless(p);}
        catch (Exception ex) {throw new IllegalStateException(ex);}
    }
    @SuppressWarnings("unchecked")
    static void buildNative(ServerPlayer p) throws Exception {
        var world=p.serverLevel();
        var name="atomic_energy_excitation_plant";
        var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(new ResourceLocation("gtceu",name));
        var shape=def.getMatchingShapes().getFirst().getBlocks();
        var method=IvNativeFixture.class.getDeclaredMethod("fullFixtureParts",String.class,shape.getClass());
        method.setAccessible(true);
        var extras=(Map<BlockPos,BlockState>)method.invoke(null,name,shape);
        int count=0,coils=0;
        var origin=new BlockPos(240,80,17);
        for(int cx=14;cx<=24;cx++)for(int cz=0;cz<=7;cz++)world.setChunkForced(cx,cz,true);
        for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++) {
            var info=shape[x][y][z];
            if(info==null||info.getBlockState().isAir())continue;
            var state=extras.getOrDefault(new BlockPos(x,y,z),info.getBlockState());
            if(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock()).getPath().endsWith("_coil_block")) {
                state=block("kubejs:eternity_coil_block").defaultBlockState();
                coils++;
            }
            if(IvNativeHatches.materials(state.getBlock()))state=block("gtladditions:me_super_pattern_buffer").defaultBlockState();
            if(PartAbility.INPUT_ENERGY.isApplicable(state.getBlock()))state=block("gtceu:zpm_energy_input_hatch").defaultBlockState();
            if(PartAbility.INPUT_LASER.isApplicable(state.getBlock()))state=block("gtceu:zpm_256a_laser_target_hatch").defaultBlockState();
            if(PartAbility.MAINTENANCE.isApplicable(state.getBlock()))state=block("gtceu:auto_maintenance_hatch").defaultBlockState();
            if(PartAbility.PARALLEL_HATCH.isApplicable(state.getBlock()))state=block("gtceu:luv_parallel_hatch").defaultBlockState();
            var pos=origin.offset(x,y,z);
            world.setBlock(pos,state,2|16);
            count++;
            var part=MetaMachine.getMachine(world,pos);
            if(part instanceof IMachineLife life)life.onMachinePlaced(p,ItemStack.EMPTY);
            if(part instanceof com.gtladd.gtladditions.common.machine.multiblock.part.ThreadPartMachine thread){
                var inventory=thread.getClass().getDeclaredField("astralArrayInventory");
                inventory.setAccessible(true);
                ((com.lowdragmc.lowdraglib.misc.ItemStackTransfer)inventory.get(thread)).setStackInSlot(0,
                        com.gtladd.gtladditions.common.items.GTLAddItems.INSTANCE.getASTRAL_ARRAY().asStack());
            }
            if(part instanceof WorkableElectricMultiblockMachine m)machines[1]=m;
            if(part instanceof MESuperPatternBufferPartMachine b){buffers[1]=b;b.getMainNode().setOwningPlayer(p);}
        }
        var m=machines[1];var b=buffers[1];
        require(m!=null&&b!=null,"native parts");
        if(m.getRecipeLogic() instanceof com.gtladd.gtladditions.api.machine.logic.MutableRecipesLogic<?> mutable)
            mutable.setUseMultipleRecipes(true);
        record("native "+name+" blocks="+count+" high-temp coils="+coils+" controller="+m.getPos()+" buffer="+b.getPos()+" logic="+m.getRecipeLogic().getClass().getSimpleName());
        BlockPos at=b.getPos();
        Direction exit=null;
        for(var d:List.of(Direction.NORTH,Direction.DOWN,Direction.WEST,Direction.EAST,Direction.UP,Direction.SOUTH)) {
            boolean clear=true;
            for(int n=1;n<=200;n++){
                var next=at.relative(d,n);
                if(!world.isEmptyBlock(next)){clear=false;break;}
                if(next.getX()<240||next.getX()>=240+shape.length||next.getY()<80||next.getY()>=80+shape[0].length
                        ||next.getZ()<17||next.getZ()>=17+shape[0][0].length)break;
            }
            if(clear){exit=d;break;}
        }
        require(exit!=null,"native cable exit");
        b.setFrontFacing(exit);
        do {at=at.relative(exit);cable(world,at);}
        while(at.getX()>=240 && at.getX()<240+shape.length && at.getY()>=80 && at.getY()<80+shape[0].length
                && at.getZ()>=17 && at.getZ()<17+shape[0][0].length);
        if(exit==Direction.UP||exit==Direction.DOWN)while(at.getZ()>8)cable(world,at=at.north());
        while(at.getY()>64)cable(world,at=at.below());
        while(at.getZ()>8)cable(world,at=at.north());
        while(at.getX()>213)cable(world,at=at.west());
    }
    static void wireless(ServerPlayer p) {
        var l=p.serverLevel();
        access=machines[0].getPos().north(4).east(4).above(2);
        l.setBlockAndUpdate(access,AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        var node=(appeng.blockentity.networking.WirelessAccessPointBlockEntity)l.getBlockEntity(access);
        var pos=access.relative(node.getOrientation().getSide(appeng.api.orientation.RelativeSide.BACK));
        var base=machines[0].getPos().north().east(5);
        cable(l,pos);
        while(pos.getY()>base.getY())cable(l,pos=pos.below());
        while(pos.getZ()<base.getZ())cable(l,pos=pos.south());
    }
    static void equip(ServerPlayer p) {
        var tool=AEItems.WIRELESS_TERMINAL.stack();
        appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER.link(tool,GlobalPos.of(p.level().dimension(),access));
        ((appeng.items.tools.powered.WirelessTerminalItem)tool.getItem()).injectAEPower(tool,10000,appeng.api.config.Actionable.MODULATE);
        p.getInventory().setItem(8,tool);
    }
    static void verify(ServerPlayer p) {
        int i=0;
        for(var type:List.of(GTRecipeTypes.MIXER_RECIPES,GTLRecipeTypes.FUEL_REFINING_RECIPES)) {
            var recipe=IvBuffers.recipes(p.serverLevel(),type).stream().filter(r->r.id.getPath().endsWith("/cryo_fuel")).findFirst().orElseThrow();
            recipes[i]=recipe;
            var raw=IvRecipeInputs.outputs(recipe.inputs);
            var out=IvRecipeInputs.outputs(recipe.outputs);
            record("registered "+recipe.id+" inputs="+raw+" outputs="+out);
            var product=out.keySet().stream().filter(k->k.getId().toString().equals("kubejs:cryo_fuel")).findFirst().orElseThrow();
            require(out.get(product)==(i==0?1000L:8000L),"correct fluid volume");
            var shard=raw.keySet().stream().filter(k->k.getId().toString().equals("kubejs:ice_shard")).findFirst().orElseThrow();
            require(raw.get(shard)==(i==0?16L:8L),"correct shard");
            if(i++==1)continue;
            var trial=new LinkedHashMap<>(raw);
            trial.replaceAll((key,unit)->switch(key.getId().getPath()){
                case "ice_shard"->1024L;
                case "cetane_boosted_diesel"->512000L;
                case "explosivehydrazine"->256000L;
                default->throw new AssertionError(key.toString());
            });
            var before=Map.copyOf(trial);
            var proof=new LongAllocation.Proof<AEKey>();
            var max=IvRecipeInputs.maxParallel(recipe.inputs,trial,Map.of(),256,proof);
            require(max==64 && IvRecipeInputs.maxParallel(recipe,trial,Map.of(),32)==32 && before.equals(trial),"real admission cap");
            require(!proof.partial()&&!proof.overlaps()&&proof.size()==3,"proof");
            for(int row=0;row<proof.size();row++) {
                require(Long.bitCount(proof.mask(row))==1,"sole source");
                int n=Long.numberOfTrailingZeros(proof.mask(row));
                long single=proof.per(row),available=proof.quantity(n),missing=Math.max(0,256*single-available);
                require(missing==(shard.equals(proof.key(n))?3072:0),"shortage");
                record("real admission key="+proof.key(n)+" unit="+single+" stock="+available+" supports="+available/single+" missing="+missing);
            }
        }
    }
    // Detached audit records only. Never insert a diagnostic test job into either machine.
    static void duplicateIdentity() throws Exception {
        var blank=Arrays.stream(ParallelSignals.class.getDeclaredConstructors())
                .filter(k->k.getParameterCount()==2).findFirst().orElseThrow();
        blank.setAccessible(true);
        var mode=Arrays.stream(blank.getParameterTypes()[1].getEnumConstants())
                .filter(s->s.toString().equals("ISOLATED")).findFirst().orElseThrow();
        var sample=(ParallelSignals)blank.newInstance(machines[0],mode);
        var turn=ParallelSignals.class.getDeclaredField("turn");
        turn.setAccessible(true);turn.setLong(sample,1);
        var make=IvJob.class.getDeclaredConstructor(UUID.class,int.class,GTRecipe.class,net.minecraft.nbt.CompoundTag.class,
                Map.class,Map.class,long.class);
        make.setAccessible(true);
        var id=new UUID(8,9);
        var tag=new net.minecraft.nbt.CompoundTag();
        var one=make.newInstance(id,186,recipes[0],tag,Map.of(),Map.of(),256L);
        var two=make.newInstance(new UUID(8,9),186,recipes[0],tag,Map.of(),Map.of(),256L);
        var independent=make.newInstance(new UUID(8,10),186,recipes[0],tag,Map.of(),Map.of(),256L);
        one.parallel=64;two.parallel=12;independent.parallel=128;
        sample.track(buffers[0],one);
        sample.track(buffers[1],two);
        sample.track(buffers[0],independent);
        var rows=(Map<?,?>)field(sample,"jobs");
        require(rows.size()==1&&rows.containsKey(independent.id)&&!rows.containsKey(id),"ambiguous identity");
        sample.paidInputs(one);sample.paidInputs(two);
        require(!((boolean)field(sample,"extraBatches")),"no ambiguous overflow stamps");
        sample.publishing(3,true,null);
        for(var job:List.of(one,two,independent))sample.publish(job,job.parallel);
        sample.published(64,5);
        require((long)field(sample,"actual")==204&&(long)field(sample,"used")==204
                &&(int)field(sample,"running")==3&&(boolean)field(sample,"partial"),"preserve host totals");
        sample.retired(one);turn.setLong(sample,2);sample.track(buffers[1],two);
        require(rows.size()==2&&rows.containsKey(id)&&(long)field(rows.get(id),"batch")==0,"unique again without false batch");
        record("detached collision distinct owners equal task ID: hidden both, clean third, host actual=204 used=204 running=3, restored unnumbered");
    }
    static void recipe(int index,long count,long scale) {
        var r=recipes[index];var b=buffers[index];var m=machines[index];
        require(Arrays.asList(m.getRecipeTypes()).contains(r.recipeType)&&IvBuffers.supported(r,m),"supported type "+r.id);
        var unit=new LinkedHashMap<>(IvRecipeInputs.outputs(r.inputs));
        var product=IvRecipeInputs.outputs(r.outputs).entrySet().iterator().next();
        for(var it=unit.entrySet().iterator();it.hasNext();) {
            var entry=it.next();var key=entry.getKey();
            if(key instanceof AEItemKey item && key.getId().getPath().contains("circuit")){
                b.getSharedCatalystInventory().setStackInSlot(0,item.toStack());
                it.remove();
                continue;
            }
            stock.put(key,entry.getValue()*count);
            entry.setValue(entry.getValue()*scale);
        }
        var encoded=unit.entrySet().stream().map(e->new GenericStack(e.getKey(),e.getValue())).toArray(GenericStack[]::new);
        var pattern=PatternDetailsHelper.encodeProcessingPattern(encoded,new GenericStack[]{new GenericStack(product.getKey(),product.getValue()*scale)});
        patterns.add(pattern);outputs.add(product.getKey());amounts.add(product.getValue());
        set(index,SLOT,pattern.copy());
        record("route "+r.id+" unit="+unit+" scale="+scale+" virtual="+IvBuffers.virtual(b,SLOT)+" buffer="+b.getPos());
    }
    static void info(ServerPlayer p, int i, boolean fault) {
        var m=machines[i];var b=buffers[i];var job=pair.get(i);
        var id=MaterialOrders.receipt(job);var grid=b.getGrid();
        var snap=ParallelCheckAccess.snapshot(m,job.id);
        record("machine="+i+" receipt="+id+" task="+job.id+" snap="+snap+" active="+job.active()+" error="+job.error+
                " detail="+(job.waitingDetail==null?"—":job.waitingDetail.getString()));
        if(id==null||snap==null){require(fault && job.done(),"live snapshot "+i);return;}
        var q=new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,11,1,grid,MaterialTraceAccess.generation(grid),
                id.order(),id.plan(),id.dispatch(),m,job.id,snap.batch(),id.output(),0,0);
        var s=ParallelCheckAccess.summary(q);
        var f=com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess.summary(q);
        record("scoped "+i+" "+(s==null?"unknown":s.text().getString())+
                " history="+(f==null?"none":f.reason()+" "+f.durationMillis()+" active="+f.active()));
        var shard=IvRecipeInputs.outputs(recipes[i].inputs).keySet().stream()
                .filter(k->k.getId().toString().equals("kubejs:ice_shard")).findFirst().orElseThrow();
        var input=new DiagnosticQuery(p,q.source(),q.session(),q.revision(),grid,q.generation(),id.order(),id.plan(),
                id.dispatch(),m,job.id,q.batch(),shard,0,0);
        var material=MaterialTraceAccess.summary(input);
        var hold=MaterialOrders.inspect(p,grid,shard,id.order(),id.plan(),System.nanoTime()+5_000_000);
        var flows=MaterialTraceAccess.page(input,0,16);
        record("ledger "+i+" batch="+q.batch()+" cpu="+hold.cpus().stream().map(cpu->cpu.stored()+"/"+cpu.waiting()+"/"+cpu.pending()).toList()
                +" cpuPartial="+hold.partial()+" material="+(material==null?"none":material.task()+"/"+material.batch())
                +" ice="+flows.rows().stream().map(v->v.getString()).toList()+" current="+job.inventory.getOrDefault(shard,0L)
                +" product="+MaterialTraceAccess.page(q,0,16).rows().stream().map(v->v.getString()).toList());
        if(material!=null)require(material.batch()==q.batch()&&material.task().equals(job.id),"same material batch "+i);
        if(f!=null)record("fault evidence "+i+" id="+f.id()+" "+com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess
                .detail(q,f.id()).stream().map(v->v.getString()).toList());
        var other=pair.get(1-i);
        var wrong=new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,11,1,grid,MaterialTraceAccess.generation(grid),
                id.order(),id.plan(),id.dispatch(),machines[1-i],other.id,0,id.output(),0,0);
        require(ParallelCheckAccess.summary(wrong)==null,"same fluid foreign job");
        var invalid=new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,11,1,grid,MaterialTraceAccess.generation(grid)+1,
                id.order(),id.plan(),id.dispatch(),m,job.id,snap.batch(),id.output(),0,0);
        require(ParallelCheckAccess.summary(invalid)==null,"wrong generation");
        var page=ParallelCheckAccess.page(q,0,16);
        record("evidence "+i+" "+page.rows().stream().map(line->line.getString()).toList());
        if (FULL) {
            require(material!=null && !hold.partial() && hold.cpus().size()==1,"material evidence "+i);
            if (i==1) require(s!=null && s.actual()!=null && s.actual()==16 && s.reserved()!=null
                    && s.reserved()==0 && "EXEMPT".equals(s.reason()),"independent refinery");
            if(i==0 && !fault) firstBatch=q.batch();
            if(i==0 && fault) {
                require(q.batch()==firstBatch && f!=null && f.reason().equals("ENERGY"),"same batch outage");
                if(firstIssue==0){require(f.active(),"ongoing");firstIssue=f.id();}
                else require(!f.active()&&f.id()==firstIssue,"same recovered episode");
            }
        }
        if(!fault) {
            if (i==0) require(s!=null&&s.actual()!=null&&s.actual()==256&&s.batch()>0,"verified mixer");
            if (i==1 && (s==null||s.actual()==null||s.batch()==0)) record("refinery waiting, confirm actual refusal");
        }
    }
    static Map<String,Integer> inspectWindow(MetaMachine m,int age)throws Exception {
        var find=ParallelSignals.class.getDeclaredMethod("find",Object.class);
        find.setAccessible(true);
        var host=find.invoke(null,m);
        var window=field(host,"window");
        var names=(Enum<?>[])field(window,"VALUES");
        var counts=(int[])field(window,"counts");
        var cut=new LinkedHashMap<String,Integer>();
        for(var name:names)if(counts[name.ordinal()]>0)cut.put(name.name(),counts[name.ordinal()]);
        record("sample age="+age+" published="+field(host,"publishedAt")+" advanced="+field(host,"advancedTick")
                +" primary="+field(host,"primary")+" latest="+field(window,"last")+" measured="+field(window,"samples")
                +" working="+field(window,"working")+" reasons="+cut);
        return cut;
    }
    static void server(ServerPlayer p, ICraftingService service,IActionSource src) throws Exception {
        var m=machines[0];
        for(int i=0;i<2;i++)if(machines[i]!=null && machines[i].isFormed()){
            var energy=machines[i].getEnergyContainer();
            energy.changeEnergy(i==0&&age>=620&&age<690?-energy.getEnergyStored():energy.getEnergyCapacity()-energy.getEnergyStored());
        }
        if(step==2&&ticks>=130) {
            verify(p);
            for(int i=0;i<2;i++){
                var h=machines[i];var b=buffers[i];
                record("formed "+i+" "+h.isFormed()+" budget="+IvMachineScope.budget(h)+" threads="+IvMachineScope.activeThreads(h)
                        +" grid="+(b.getGrid()==storage.getGrid())+" online="+b.getMainNode().isActive()
                        +" bound="+(IvBuffers.controller(b)==h)+" parts="+h.getParts().size());
                if(!h.isFormed())record("mismatch "+IvNativeFixture.formationDetails(h));
                else if(i==1) {
                    var coil=(com.gregtechceu.gtceu.api.block.ICoilType)h.getClass().getMethod("getCoilType").invoke(h);
                    record("coil temp "+coil.getCoilTemperature()+" required "+recipes[1].data.getInt("ebf_temp"));
                }
                require(h.isFormed() && IvBuffers.controller(b)==h && b.getGrid()==storage.getGrid(),"formation "+i);
                h.setWorkingEnabled(false);
            }
            duplicateIdentity();
            classic=service.getCpus().stream().filter(cpu->cpu instanceof CraftingCPUCluster).findFirst().orElseThrow();
            recipe(0,256,4);since=ticks;step++;
        } else if(step==3&&ticks-since>40) {
            submit(p,service,src,0,256);step++;
        } else if(step==4&&plans.getFirst().isDone()){
            post(service,src,0,classic);since=ticks;step++;
        } else if(step==5&&ticks-since>40){
            var jobs=IvBuffers.jobs(buffers[0]);
            require(!jobs.isEmpty(),"mixer dispatch "+IvBuffers.state(buffers[0]).message);
            pair.add(jobs.getFirst());
            record("mixer job "+pair.getFirst().id+" total="+pair.getFirst().totalOperations+" inventory="+pair.getFirst().inventory);
            recipe(1,16,1);since=ticks;step++;
        } else if(step==6&&ticks-since>50){
            submit(p,service,src,1,16);step++;
        } else if(step==7&&plans.get(1).isDone()){
            post(service,src,1,null);since=ticks;step++;
        } else if(step==8&&ticks-since>60) {
            var jobs=IvBuffers.jobs(buffers[1]);
            require(!jobs.isEmpty(),"refining dispatch "+IvBuffers.state(buffers[1]).message+" first jobs="+IvBuffers.jobs(buffers[0]).size());
            pair.add(jobs.getFirst());
            require(pair.get(0).recipe.id.equals(recipes[0].id)&&pair.get(1).recipe.id.equals(recipes[1].id),"actual route");
            var one=MaterialOrders.receipt(pair.getFirst());var two=MaterialOrders.receipt(pair.getLast());
            require(one!=null&&two!=null&&!one.order().equals(two.order())&&one.output().equals(two.output()),"same product separate orders");
            open(p,true);
            var start=ProductionMeter.class.getDeclaredMethod("start",ServerPlayer.class,WorkableMultiblockMachine.class,boolean.class);
            start.setAccessible(true);require((boolean)start.invoke(null,p,m,false),"meter enabled");
            ParallelCheckAccess.observe(m);
            for(var h:machines)h.setWorkingEnabled(true);
            since=ticks;step++;
        } else if(step==9){
            int n=age=ticks-since;
            if(n<=6||n==15||n==620||n==691||n==1199)inspectWindow(m,n);
            if(n==15){info(p,0,false);info(p,1,false);ready=true;}
            if(n==60)open(p,false);
            if(n==225)equip(p);
            if(n==655||n==733)info(p,0,true);
            if(n==1201){
                var previous=ProductionMeter.class.getDeclaredMethod("previous",ServerPlayer.class);
                previous.setAccessible(true);var report=previous.invoke(null,p);
                var q=new DiagnosticQuery(p,DiagnosticQuery.Source.METER,15,1,null,0,null,null,null,m,null,0,null,0,0);
                var sum=ParallelCheckAccess.summary(q);
                record("meter ticks="+field(report,"ticks")+" actual="+field(report,"parallel")+" energy="+field(report,"energy")
                        +" states="+field(report,"states")+" recent="+(sum==null?"none":sum.recent()));
                var states=(Map<?,?>)field(report,"states");
                var counts=inspectWindow(m,n);
                int work=((Number)states.get("working")).intValue();
                int blocked=((Number)states.get("power")).intValue();
                meterMatches=sum!=null&&sum.recent()!=null&&sum.recent().observed()==1200
                        &&sum.recent().working()==work&&blocked==70&&counts.getOrDefault("POWER",0)==blocked
                        &&"DISPATCH".equals(sum.recent().reason())&&counts.getOrDefault("DISPATCH",0)==work
                        &&counts.getOrDefault("IDLE",0)==1200-work-blocked;
                record("meter equality="+meterMatches);
            }
            if(FULL) finish(p,service,src,n);
            else if(n==1300) {require(meterMatches,"continuous meter");record("FUEL PASS"); done=true;}
        }
    }
    static void finish(ServerPlayer p,ICraftingService service,IActionSource src,int n)throws Exception {
        if(n==1300)open(p,false);
        var j=pair.getFirst();
        var b=buffers[0];
        if(n==2035||n==2460){
            int i=n==2035?0:1;
            var job=pair.get(i);
            var t=MaterialOrders.receipt(job);
            var out=FaultTargets.returned(job,t.output());
            record("settlement route="+i+" order="+t.order()+" dispatch="+t.dispatch()+" task="+job.id+
                    " completed="+job.completedOperations+" delivered="+job.deliveredOperations+
                    " inserted="+out+" pending="+job.pending+" unused="+job.inventory+" refunds="+job.refunds+
                    " stopped="+FaultTargets.ended(t.order(),t.plan())+" oldLive="+MaterialOrders.live(b.getGrid(),t.order(),t.plan()));
            require(job.done() && job.completedOperations==(i==0?256:16) && job.deliveredOperations==job.completedOperations
                    && job.pending.isEmpty() && job.refunds.isEmpty() && out!=null && out.longValueExact()==(i==0?256000:128000),"net return "+i);
        }
        // Same classic CPU, same host and item after a completed dispatch. Only provision fresh test inputs.
        if(n==2070){
            require(!classic.isBusy(),"released original CPU");
            IvRecipeInputs.outputs(recipes[0].inputs).forEach((k,v)->stock.put(k,v*64));
            record("original held output="+stock.getOrDefault(outputs.getFirst(),0L));
        }
        if(n==2100)submit(p,service,src,0,64);
        if(n>2100&&!again&&plans.size()>2&&plans.get(2).isDone()) {
            post(service,src,2,classic);
            again=true;
        }
        if(n==2170) {
            var old=MaterialOrders.receipt(j);
            var live=IvBuffers.jobs(b).getFirst();
            var t=MaterialOrders.receipt(live);
            var q=new DiagnosticQuery(p,DiagnosticQuery.Source.ORDER,25,2,b.getGrid(),MaterialTraceAccess.generation(b.getGrid()),
                    old.order(),old.plan(),old.dispatch(),machines[0],live.id,0,old.output(),0,0);
            newOrder=t.order();
            record("reused CPU old="+old.order()+" new="+newOrder+" task="+live.id+" batch="+ParallelCheckAccess.snapshot(machines[0],live.id)
                    +" oldEnded="+FaultTargets.ended(old.order(),old.plan()));
            require(live.active() && !j.id.equals(live.id) && !old.order().equals(newOrder)
                    && !MaterialOrders.live(b.getGrid(),old.order(),old.plan()) && ParallelCheckAccess.summary(q)==null,"reused CPU");
        }
        if(n==2500) {
            require(newOrder!=null,"second order");
            require(meterMatches,"continuous meter");
            require(linked,"actual order, parallel and fault links plus return to original order");
            record("FUEL PASS completion");
            done=true;
        }
    }
    static MaterialView peek() throws Exception {
        var f=MaterialClient.class.getDeclaredField("page");f.setAccessible(true);
        return (MaterialView)f.get(null);
    }
    static void note(Minecraft mc, String name) throws Exception {
        var v=peek();
        if(v!=null) {
            shot(mc,name);
            record(name+" "+v.data().tab()+" "+v.data().headline().getString()+" rows="+v.data().rows().stream().map(r->r.text().getString()).toList());
        }else capture(mc,name);
    }
    static void button(Minecraft mc,int choice) {
        var panel=panel02(mc);
        if(panel==null||panel.frame()==null){record("missing panel for "+choice);return;}
        var f=panel.frame();
        int[] choices={ParallelPanel.ORDER,ParallelPanel.PATTERN,ParallelPanel.MATERIAL,ParallelPanel.FAULT,ParallelPanel.LIVE};
        int count=0,slot=-1;
        for(int cmd:choices)if(f.accepts(cmd)){if(cmd==choice)slot=count;count++;}
        if(slot<0){record("unavailable action "+choice+" mask="+f.buttons());return;}
        int width=238/count;
        press(mc,4+width*slot+width/2,148);
    }
    static boolean ingredient;
    static void seek(Minecraft mc,boolean select) {
        var panel=panel02(mc);
        if(panel==null||panel.frame()==null||MaterialClient.active())return;
        var f=panel.frame();
        if(f.mode()!=ParallelPanel.DETAIL)return;
        int gap=f.rows().size()==6?18:21;
        for(int i=0;i<f.rows().size();i++)if(f.rows().get(i).action()>=ParallelPanel.PICK) {
            if(select)press(mc,75,28+i*gap+gap/2);
            else if(!ingredient){
                ingredient=true;
                capture(mc,"input");
                if(f.accepts(ParallelPanel.HIGHER))press(mc,187,166);
            }
            return;
        }
        if(!select&&f.more())press(mc,230,166);
    }
    static void actionRow(Minecraft mc,String caption) throws Exception {
        var saved=peek();
        if(saved==null)return;
        // Material panel tabs and action rows have different heights. Click a real rendered row.
        var f=MaterialClient.class.getDeclaredField("panel");
        f.setAccessible(true);
        var panel=f.get(null);
        if(panel==null)return;
        for(var row:saved.data().rows()) {
            if(!row.link()||!row.text().getString().contains(caption))continue;
            for(var cell:(List<?>)field(panel,"cells")) {
                if(field(cell,"action")==null)continue;
                var tip=(List<?>)field(cell,"tip");
                if(tip.isEmpty() || !row.text().equals(tip.getFirst()))continue;
                var bounds=(net.minecraft.client.renderer.Rect2i)field(cell,"area");
                int x=bounds.getX()+bounds.getWidth()/2, y=bounds.getY()+bounds.getHeight()/2;
                record("click material "+saved.data().tab()+" "+row.text().getString()+" at="+x+","+y);
                click(mc,x,y);
                return;
            }
        }
        record("not visible "+caption+" in "+saved.data().tab());
    }
    static boolean at(MaterialView view,MaterialView.Tab tab) {
        return original!=null && view!=null && view.data().tab()==tab && view.data().scoped()
                && view.menu()==original.menu() && view.session()==original.session()
                && view.data().generation()==original.data().generation()
                && view.data().key().equals(original.data().key());
    }
    static void finishClient(Minecraft mc,int last,int n) throws Exception {
        if(last<1282&&n>=1282&&mc.screen!=null)mc.screen.onClose();
        if(last<1320&&n>=1320)side(mc);
        if(last<1350&&n>=1350)button(mc,ParallelPanel.ORDER);
        if(n>=1362&&n<1565)mouse(mc,22,27);
        if(last<1382&&n>=1382){note(mc,"original");original=peek();actionRow(mc,"任务");}
        if(last<1418&&n>=1418){note(mc,"order-branch");actionRow(mc,"实开");}
        if(last<1450&&n>=1450) {
            note(mc,"order-parallel");
            var v=peek();
            sawParallel=at(v,MaterialView.Tab.PARALLEL) && v.data().rows().stream()
                    .anyMatch(row->row.text().getString().contains("实开 256"));
        }
        if(last<1456&&n>=1456&&MaterialClient.active())escape(mc);
        if(last<1474&&n>=1474&&at(peek(),MaterialView.Tab.TARGET))actionRow(mc,"故障");
        if(last<1499&&n>=1499) {
            note(mc,"order-fault");
            var v=peek();
            sawFailure=at(v,MaterialView.Tab.FAULTS) && v.data().rows().stream()
                    .anyMatch(row->row.text().getString().contains("已恢复"));
        }
        if(last<1506&&n>=1506&&MaterialClient.active())escape(mc);
        if(last<1524&&n>=1524&&MaterialClient.active())escape(mc);
        if(last<1548&&n>=1548) {
            note(mc,"same-order");
            var v=peek();
            linked=sawParallel && sawFailure && at(v,MaterialView.Tab.ORDER)
                    && original.data().note().getString().equals(v.data().note().getString())
                    && original.data().headline().getString().equals(v.data().headline().getString());
            record("links parallel="+sawParallel+" fault="+sawFailure+" same order="+linked+
                    (v==null?"":" identity="+v.data().note().getString()));
        }
        if(last<1558&&n>=1558&&MaterialClient.active())escape(mc);
        if(last<1580&&n>=1580)capture(mc,"back-order");
        if(last<1600&&n>=1600)press(mc,89,39);
        if(n>=1620&&n<1755&&last/14<n/14) {
            var panel=panel02(mc);
            if(panel!=null&&panel.frame()!=null){
                var f=panel.frame();
                boolean ice=f.rows().stream().anyMatch(r->r.action()>=ParallelPanel.PICK&&r.text().getString().contains("碎片"));
                if(!ice&&f.more())press(mc,230,166);
            }
        }
        if(last<1760&&n>=1760)capture(mc,"shard");
        if(last<1770&&n>=1770) {
            var f=panel02(mc).frame();
            for(int i=0;i<f.rows().size();i++){
                var row=f.rows().get(i);
                if(row.action()>=ParallelPanel.PICK&&row.text().getString().contains("碎片")){
                    press(mc,88,28+(f.rows().size()==6?18:21)*i+8);break;
                }
            }
        }
        if(n>1780&&n<1805)mouse(mc,22,27);
        if(last<1802&&n>=1802)note(mc,"shard-inventory");
        if(n>1810&&n<1850&&last/12<n/12&&MaterialClient.active())escape(mc);
        if(last<1860&&n>=1860)press(mc,44,12);
        if(last<1880&&n>=1880)press(mc,89,39);
        if(last<1930&&n>=1930)capture(mc,"still-operating");
        if(last<2055&&n>=2055)capture(mc,"after-delivery");
        if(last<2180&&n>=2180)capture(mc,"after-reuse");
        if(last<2200&&n>=2200)press(mc,119,12);
        if(last<2230&&n>=2230)capture(mc,"new-job");
        if(last<2240&&n>=2240)press(mc,80,73);
        if(last<2270&&n>=2270)capture(mc,"new-check");
    }
    static void client(Minecraft mc) {
        if(!ready||age==c)return;
        int last=c;
        int n=c=age;
        try {
            if(n>=80&&n<90)mouse(mc,21,24);
            if(last<92&&n>=92)shot(mc,"normal");
            if(last<98&&n>=98)side(mc);
            if(last<135&&n>=135)capture(mc,"home");
            if(last<140&&n>=140)button(mc,ParallelPanel.ORDER);
            if(last<162&&n>=162)note(mc,"denied");
            if(last<180&&n>=180&&MaterialClient.active())escape(mc);
            if(last<245&&n>=245)button(mc,ParallelPanel.ORDER);
            if(last<280&&n>=280)note(mc,"order");
            if(last<295&&n>=295&&MaterialClient.active())escape(mc);
            if(last<325&&n>=325)capture(mc,"returned");
            if(last<330&&n>=330)press(mc,110,39);
            if(last<350&&n>=350)capture(mc,"evidence");
            if(last<359&&n>=359)press(mc,230,166);
            if(last<375&&n>=375)capture(mc,"identity");
            if(last<384&&n>=384)press(mc,230,166);
            if(last<410&&n>=410)capture(mc,"power");
            if(last<418&&n>=418)press(mc,230,166);
            if(last<443&&n>=443)capture(mc,"payment");
            if(last<450&&n>=450)button(mc,ParallelPanel.MATERIAL);
            if(last<483&&n>=483)note(mc,"material");
            if(last<490&&n>=490&&MaterialClient.active())escape(mc);
            if(n>=502&&n<=546&&last/11!=n/11&&!ingredient)seek(mc,false);
            if(last<559&&n>=559)capture(mc,"reference");
            if(last<566&&n>=566)seek(mc,true);
            if(last<590&&n>=590)note(mc,"ingredient");
            if(last<597&&n>=597&&MaterialClient.active())escape(mc);
            if(last<610&&n>=610)press(mc,44,11);
            if(last<650&&n>=650)capture(mc,"blocked");
            if(last<657&&n>=657)button(mc,ParallelPanel.FAULT);
            if(last<678&&n>=678)capture(mc,"history");
            if(last<737&&n>=737)press(mc,44,11);
            if(last<760&&n>=760)capture(mc,"recovered");
            if(last<1188&&n>=1188)press(mc,188,11);
            if(last<1210&&n>=1210) {
                capture(mc,"minute");
                require(panel02(mc).frame().mode()==ParallelPanel.RECENT,"one minute tab");
            }
            if(last<1220&&n>=1220)press(mc,44,11);
            if(last<1240&&n>=1240)button(mc,ParallelPanel.PATTERN);
            if(FULL&&n>1270)finishClient(mc,last,n);
            if(last<1270&&n>=1270){shot(mc,"pattern");record("pattern menu "+mc.screen+" panel="+(panel02(mc)!=null));}
        } catch(Exception ex){throw new IllegalStateException(ex);}
    }
}
