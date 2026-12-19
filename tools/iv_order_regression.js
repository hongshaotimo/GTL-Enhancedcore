// priority: -100001
// Dedicated end-to-end reproduction of the user's 256-hatch, million-operation orders.
var ready=false, ticks=0, machine=null, buffer=null, world=null, jobs=[], steps=0, drained=-1, displayChecked=false
function C(name){return Java.loadClass(name)}
function check(ok,message){if(!ok)throw new Error(message)}
function block(id){return C('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function putPattern(slot,input,count,output,type,circuit){
 var GS=C('appeng.api.stacks.GenericStack'), inputs=[new GS(key(input),count)]
 if(circuit>0)inputs.push(new GS(C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](C('com.gregtechceu.gtceu.common.item.IntCircuitBehaviour').stack(circuit)),1))
 var pattern=C('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(inputs,[new GS(key(output),1)])
 C('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(pattern,type.registryName)
 buffer.getTerminalPatternInventory().setItemDirect(slot,pattern)
 return buffer.iv$realPattern(slot,pattern)
}
ServerEvents.loaded(event=>{
 try{
  world=event.server.overworld()
  for(var x=-1;x<3;x++)for(var z=-1;z<3;z++)world.setChunkForced(x,z,true)
  var def=C('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines').getPlasmaMachineTool()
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
 if(!ready)return;ticks++
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),state=Iv.state(buffer),logic=machine.getRecipeLogic()
  if(ticks===80){
   check(machine.isFormed() && Iv.bind(buffer,machine),'256-parallel structure did not form')
   check(machine.getMaxParallel()===256,'Fixture parallel hatch is not 256: '+machine.getMaxParallel())
   check(Number(logic.getInputPower())>0 && Number(logic.getInputAmperage())>0,'Reformed energy amperage was not recalculated')
   world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3)
   var drivePos=buffer.getPos().offset(1,0,-1);world.setBlock(drivePos,block('ae2:drive'),3)
   for(var cell=0;cell<10;cell++)world.getBlockEntity(drivePos).getInternalInventory().setItemDirect(cell,Item.of('ae2:item_storage_cell_256k'))
   console.info('[IV_RUNTIME] finite_fixture parallel=256 threads='+machine.getThreadsForTier()+' budget='+(256*machine.getThreadsForTier()))
  }
  if(ticks===120){
   check(buffer.getMainNode().isActive(),'ME not powered')
   var Types=C('com.gregtechceu.gtceu.common.data.GTRecipeTypes')
   var patterns=[putPattern(0,'gtceu:titanium_gear',1,'gtceu:titanium_buzz_saw_blade',Types.LATHE_RECIPES,0),putPattern(1,'minecraft:iron_ingot',2,'gtceu:double_iron_plate',Types.BENDER_RECIPES,2),putPattern(2,'gtceu:wrought_iron_ingot',9,'gtceu:wrought_iron_block',Types.COMPRESSOR_RECIPES,0)]
   patterns.forEach(pattern=>{
    var holders=[];pattern.getInputs().forEach(input=>{var counter=new (C('appeng.api.stacks.KeyCounter'))();counter.add(input.getPossibleInputs()[0].what(),input.getMultiplier()*1000000);holders.push(counter)})
    check(buffer.pushPattern(pattern,holders),'Million-order request rejected: '+state.message)
    jobs.push(state.jobs.get(state.jobs.size()-1))
   })
   var State=C('com.gtl.enhancedcore.common.recipe.iv.IvBufferState'),legacy=state.save(),entries=legacy.getList('jobs',10)
   for(var j=0;j<entries.size();j++)['totalOperations','completedOperations','deliveredOperations','pendingOperations','recoveredTail'].forEach(field=>entries.getCompound(j).remove(field))
   var migrated=new State();migrated.load(legacy)
   check(migrated.healthy() && migrated.jobs.size()===3 && migrated.jobs.get(0).recoveredTail,'test1 orders did not migrate safely')
   var invalid=state.save();invalid.getList('jobs',10).getCompound(0).putLong('totalOperations',1)
   var quarantined=new State();quarantined.load(invalid)
   check(!quarantined.healthy() && quarantined.save().equals(invalid),'Invalid order counters were not preserved and quarantined')
   console.info('[IV_RUNTIME] legacy_migration_and_corrupt_ledger_quarantine=OK')
   console.info('[IV_RUNTIME] accepted_three_million_orders')
  }
  if(ticks>120){
   // Advance real production logic faster only in the fixture. Actual EU debit, task IO and ME storage are unchanged.
   for(var i=0;i<160;i++){
    machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());logic.serverTick();steps++
    var occupied=0
    jobs.forEach(job=>{job.validateAccounting();check(!job.halted,'Task halted '+job.error);occupied+=Number(job.parallel)})
    check(occupied<=256*machine.getThreadsForTier(),'Aggregate parallel budget exceeded')
    if(!displayChecked && steps>=160 && logic.getLastRecipe()!==null){
     check(state.jobs.size()===3,'Million orders incorrectly retired after a few batches')
     var outputs=C('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs').outputs(logic.getLastRecipe().outputs)
     var sum=0;outputs.forEach((k,n)=>sum+=Number(n));check(sum===occupied,'Jade snapshot shows wrong current batch output: '+sum+' != '+occupied)
     var summary=logic.getOrderSummary();check(summary.getInt('count')===3 && Number(summary.getString('remaining'))>2900000,'GUI confused batch completion with order completion')
     console.info('[IV_RUNTIME] jade_batch_quantity_and_order_summary=OK')
     var checkpoint=state.save(),restored=new (C('com.gtl.enhancedcore.common.recipe.iv.IvBufferState'))();restored.load(checkpoint)
     check(restored.healthy(),'Running order checkpoint rejected')
     restored.jobs.forEach(job=>job.validateAccounting())
     displayChecked=true
    }
    if(state.jobs.isEmpty() && drained<0){drained=steps;console.info('[IV_RUNTIME] all_orders_retired steps='+steps)}
    if(steps>80000)throw new Error('Orders never drain')
    if(drained>=0 && steps-drained>=1000){
     var stock=buffer.getGrid().getStorageService().getInventory().getAvailableStacks()
     ;['gtceu:titanium_buzz_saw_blade','gtceu:double_iron_plate','gtceu:wrought_iron_block'].forEach(id=>check(Number(stock.get(key(id)))===1000000,'Wrong delivered total '+id+' '+stock.get(key(id))))
     jobs.forEach(job=>check(job.done() && Number(job.completedOperations)===1000000 && Number(job.deliveredOperations)===1000000,'Final ledger not fully delivered'))
     check(logic.getLastRecipe()===null && !logic.isActive() && state.jobs.isEmpty(),'Production did not stop after whole orders')
     check(logic.getOrderSummary().getInt('count')===0,'GUI still shows jobs after retirement')
     check(displayChecked,'Active Jade snapshot was not tested')
     console.info('[IV_RUNTIME] COMPLETE capped256_three_million_orders_exact_delivery_idle_1000_ticks');ready=false;break
    }
   }
  }
 }catch(error){console.error('[IV_RUNTIME] FAIL finite '+error);console.error(error.stack);ready=false}
})
