// priority: -100001
// Isolated Forge regression: actual bio_chaff, edited output promises and input-sized orders.
var ready=false,ticks=0,machine=null,buffer=null,world=null,checks=0;
function C(n){return Java.loadClass(n)}
function check(ok,m){checks++;if(!ok)throw new Error(m)}
function block(id){return C('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function map(){return new (C('java.util.LinkedHashMap'))()}
function put(m,k,n){C('fixture.IvUxFixture').put(m,k,n)}
function fkey(){return C('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](C('net.minecraft.world.level.material.Fluids').WATER)}
function gs(k,n){return new (C('appeng.api.stacks.GenericStack'))(k,n)}
function pattern(slot,inputs,outputs,type){var p=C('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(inputs,outputs);C('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(p,type.registryName);buffer.getTerminalPatternInventory().setItemDirect(slot,p);return buffer.iv$realPattern(slot,p)}
function push(p,n){var holders=[];p.getInputs().forEach(i=>{var h=new (C('appeng.api.stacks.KeyCounter'))();h.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*n);holders.push(h)});return buffer.pushPattern(p,holders)}
function step(n){for(var i=0;i<n;i++){machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());machine.getRecipeLogic().serverTick()}}
function stock(k){return Number(buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(k))}
function find(id){var r=null;world.getRecipeManager().getAllRecipesFor(C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').MACERATOR_RECIPES).forEach(x=>{if(String(x.id)===id)r=x});check(r!==null,'Missing recipe '+id);return r}
function clearOrders(){C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(buffer,-1);check(C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers').state(buffer).jobs.isEmpty(),'Cancel not drained');C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').resume(buffer)}
ServerEvents.recipes(e=>{
 var g=e.recipes.gtceu;
 g.macerator('gtl_enhancedcore:iv_count_fixed').itemInputs('3x minecraft:nether_star').itemOutputs('2x minecraft:heart_of_the_sea','3x minecraft:prismarine_crystals').duration(100).EUt(8);
 g.macerator('gtl_enhancedcore:iv_count_fluid').itemInputs('minecraft:blaze_rod').inputFluids('minecraft:water 1000').itemOutputs('minecraft:scute').duration(100).EUt(8);
 g.macerator('gtl_enhancedcore:iv_count_ambiguous_a').itemInputs('minecraft:dragon_breath').itemOutputs('2x minecraft:amethyst_shard').duration(100).EUt(8);
 g.macerator('gtl_enhancedcore:iv_count_ambiguous_b').itemInputs('minecraft:dragon_breath').itemOutputs('3x minecraft:amethyst_shard').duration(100).EUt(8);
 g.macerator('gtl_enhancedcore:iv_count_no_consume').notConsumable('minecraft:diamond').itemOutputs('2x minecraft:ender_eye').duration(100).EUt(8);
 g.macerator('gtl_enhancedcore:iv_count_chance_only').itemInputs('minecraft:blue_dye').chancedOutput('minecraft:ghast_tear',2500,0).duration(100).EUt(8);
});
ServerEvents.loaded(event=>{
 try{
  world=event.server.overworld()
  for(var x=-1;x<3;x++)for(var z=-1;z<3;z++)world.setChunkForced(x,z,true)
  var def=C('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines').getQuantumMassArray()
  var shape=def.getMatchingShapes().get(0).getBlocks(),Pos=C('net.minecraft.core.BlockPos'),Meta=C('com.gregtechceu.gtceu.api.machine.MetaMachine'),registry=C('net.minecraftforge.registries.ForgeRegistries').BLOCKS
  for(var x=0;x<shape.length;x++)for(var y=0;y<shape[x].length;y++)for(var z=0;z<shape[x][y].length;z++){
   var info=shape[x][y][z],state=info===null?block('minecraft:air'):info.getBlockState(),id=String(registry.getKey(state.getBlock()))
   if(id.includes('energy_input_hatch'))state=block('gtceu:uhv_energy_input_hatch')
   if(id.includes('parallel_hatch'))state=block('gtceu:luv_parallel_hatch')
   var pos=new Pos(x,80+y,z);world.setBlock(pos,state,3)
   if(id===String(def.getId()))machine=Meta.getMachine(world,pos)
   if(id==='gtladditions:me_super_pattern_buffer')buffer=Meta.getMachine(world,pos)
  }
  check(machine!==null && buffer!==null,'Fixture controller/buffer missing');ready=true
 }catch(error){console.error('[IV_RUNTIME] FAIL setup '+error);ready=false}
})

ServerEvents.tick(event=>{
 if(!ready)return;ticks++;
 try{
 var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Inputs=C('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs'),state=Iv.state(buffer),logic=machine.getRecipeLogic(),Types=C('com.gregtechceu.gtceu.common.data.GTRecipeTypes');
 if(ticks===80){check(machine.isFormed() && Iv.bind(buffer,machine),'Quantum structure not formed');logic.setWorkingEnabled(false);machine.setLimitedDuration(5);world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3);var d=buffer.getPos().offset(1,0,-1);world.setBlock(d,block('ae2:drive'),3);world.getBlockEntity(d).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'));world.getBlockEntity(d).getInternalInventory().setItemDirect(1,Item.of('ae2:fluid_storage_cell_256k'))}
 if(ticks!==120)return;
 check(buffer.getMainNode().isActive(),'ME node inactive');var type=Types.MACERATOR_RECIPES,r=find('gtceu:macerator/bio_chaff'),cap=C('com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability').CAP;
 var ing=cap.of(r.inputs.get(cap).get(0).content), inKey=Inputs.outputs(r.inputs).keySet().iterator().next(),inAmount=Number(Inputs.itemAmount(ing));
 var outputMap=Inputs.outputs(r.outputs),outKey=outputMap.keySet().iterator().next(),guaranteed=0,total=Number(outputMap.get(outKey));
 r.outputs.get(cap).forEach(c=>{if(c.chance>=c.maxChance)guaranteed+=Number(Inputs.itemAmount(cap.of(c.content)));console.info('[IV_RUNTIME] bio_chaff_entry chance='+c.chance+'/'+c.maxChance+' content='+c.content)});
 check(inAmount===2 && guaranteed===2 && total===4,'Unexpected real bio_chaff shape');console.info('[IV_RUNTIME] bio_chaff input='+inKey+' base='+inAmount+' output='+outKey+' guaranteed='+guaranteed+' potential='+total);
 // Output promises vary independently of the input-based operation count.
 [1,2,3,4,99].forEach(n=>{var p=pattern(0,[gs(inKey,2)],[gs(outKey,n)],type);check(push(p,7),'Edited bio_chaff output '+n+' rejected: '+state.message);var j=state.jobs.get(0);check(Number(j.totalOperations)===7 && Number(j.inventory.get(inKey))===14,'Output promise changed operations');clearOrders()});
 var bad=pattern(0,[gs(inKey,1)],[gs(outKey,2)],type);check(!push(bad,1) && state.jobs.isEmpty(),'Insufficient base material accepted');
 bad=pattern(0,[gs(inKey,2)],[gs(key('minecraft:bedrock'),1)],type);check(!push(bad,1),'Unrelated output accepted');
 bad=pattern(0,[gs(inKey,2)],[gs(outKey,2)],Types.LATHE_RECIPES);check(!push(bad,1),'Wrong recipe type accepted');
 var big=pattern(0,[gs(inKey,2000)],[gs(outKey,2)],type);check(push(big,1000),'Smart multiplied input-scaled order rejected');check(Number(state.jobs.get(0).totalOperations)===1000000,'Whole order not sized from input');clearOrders();
 var fixed=find('gtl_enhancedcore:macerator/iv_count_fixed'),sup=map(),expected=map();put(sup,key('minecraft:nether_star'),9);put(expected,key('minecraft:heart_of_the_sea'),1);put(expected,key('minecraft:prismarine_crystals'),99);check(Number(Inputs.patternOperations(fixed,sup,map(),expected))===3,'Independent multi-output counts rejected');
 var p=pattern(0,[gs(key('minecraft:nether_star'),9)],[gs(key('minecraft:heart_of_the_sea'),1),gs(key('minecraft:prismarine_crystals'),99)],type);check(push(p,10),'Edited fixed yield rejected');check(Number(state.jobs.get(0).totalOperations)===30,'Fixed order count wrong');logic.setWorkingEnabled(true);step(30);logic.setWorkingEnabled(false);check(state.jobs.isEmpty() && stock(key('minecraft:heart_of_the_sea'))===60 && stock(key('minecraft:prismarine_crystals'))===90,'Output promise altered real deterministic yield');
 p=pattern(0,[gs(key('minecraft:blaze_rod'),2),gs(fkey(),2000)],[gs(key('minecraft:scute'),7)],type);check(push(p,10),'Mixed fluid input rejected');check(Number(state.jobs.get(0).totalOperations)===20,'Mixed fluid multiplier wrong');clearOrders();
 p=pattern(0,[gs(key('minecraft:dragon_breath'),1)],[gs(key('minecraft:amethyst_shard'),2)],type);check(!push(p,1) && state.jobs.isEmpty(),'Ambiguous recipes chosen silently');
 p=pattern(0,[gs(key('minecraft:diamond'),1)],[gs(key('minecraft:ender_eye'),6)],type);check(push(p,2),'Reusable-only finite fallback rejected');check(Number(state.jobs.get(0).totalOperations)===6,'Reusable-only operation count unbounded');clearOrders();
 var chance=find('gtl_enhancedcore:macerator/iv_count_chance_only'),ci=map(),co=map();put(ci,key('minecraft:blue_dye'),4);put(co,key('minecraft:ghast_tear'),1);check(Number(Inputs.patternOperations(chance,ci,map(),co))===4,'Pure-chance recipe rejected');
 // Real shared catalyst remains usable while sizing follows consumed input only.
 buffer.getSharedCatalystInventory().setStackInSlot(0,Item.of('minecraft:diamond'));var nr=find('gtl_enhancedcore:macerator/iv_count_no_consume');check(Number(Inputs.patternOperations(nr,map(),Iv.virtual(buffer,0),co))===0,'No-input recipe accepted unrelated output');buffer.getSharedCatalystInventory().setStackInSlot(0,Item.empty);
 console.info('[IV_RUNTIME] edited_promises_fixed_multioutput_fluid_smart_scale_ambiguity_nonconsume_and_chance_only=OK');
 // Actual user recipe, conservative 2-in/2-out. Snapshot resolved random output before completion.
 var startOutput=stock(outKey);p=pattern(0,[gs(inKey,2)],[gs(outKey,2)],type);check(push(p,5000),'Actual conservative pattern rejected');var job=state.jobs.get(0);logic.setWorkingEnabled(true);step(1);logic.setWorkingEnabled(false);check(job.active(),'Bio chaff did not start');var snapshot=state.save();state.load(snapshot);check(state.healthy() && state.save().equals(snapshot),'Active random output changed on reload');job=state.jobs.get(0);
 var resolved=Number(job.completion.get(outKey)),first=Number(job.parallel);logic.setWorkingEnabled(true);step(100);logic.setWorkingEnabled(false);var actual=stock(outKey)-startOutput;check(state.jobs.isEmpty() && job.totalOperations===5000 && job.completedOperations===5000,'Bio order did not retire exactly');check(actual>=10000 && actual<=20000 && actual>=resolved,'Probability yield out of bounds '+actual);check(job.inventory.isEmpty(),'Materials remained after full order');
 logic.setWorkingEnabled(true);step(60);check(stock(outKey)-startOutput===actual,'Extra output after order completion');logic.setWorkingEnabled(false);
 // Cancel the unstarted remainder of a conservative pattern. The already resolved batch finishes once.
 p=pattern(0,[gs(inKey,2)],[gs(outKey,2)],type);check(push(p,10000),'Cancel fixture rejected');job=state.jobs.get(0);logic.setWorkingEnabled(true);step(1);logic.setWorkingEnabled(false);var refund=Number(job.remaining)*2,finished=Number(job.completion.get(outKey)),beforeIn=stock(inKey),beforeOut=stock(outKey);C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(buffer,-1);logic.setWorkingEnabled(true);step(60);check(state.jobs.isEmpty() && stock(inKey)-beforeIn===refund && stock(outKey)-beforeOut===finished,'Chance cancellation duplicated/refunded consumed batch');
 console.info('[IV_RUNTIME] COMPLETE bio_chaff_2_in_2_out_actual='+actual+' resolvedFirst='+resolved+' firstParallel='+first+' checks='+checks);ready=false;
 }catch(e){console.error('[IV_RUNTIME] FAIL chance tick='+ticks+' '+e);console.error(e.stack);ready=false}
});
