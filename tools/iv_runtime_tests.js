// Installed only in the isolated Forge fixture by iv_runtime_validation.py.
// priority: -100001
var ivReady = false, ivTicks = 0, ivWorld = null
var ivMachines = [], ivBuffers = [], ivPlain = null, ivBig = null, ivSmall = null, ivLathe = null, ivOther = []
var ivExpected = JsonIO.read('kubejs/iv_expected.json')
var ivCalculation=null,ivSubmitted=false
function ivCheck(ok, reason) { if (!ok) throw new Error(reason) }
function ivFail(stage,error) { console.error('[IV_RUNTIME] FAIL ' + stage + ': ' + error); console.error(error.stack); ivReady = false }
function ivClass(name) { return Java.loadClass(name) }
function ivKey(id) { return ivClass('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id)) }
function ivBlock(id) {
 var registry=ivClass('net.minecraftforge.registries.ForgeRegistries').BLOCKS
 var block=registry.getValue(new (ivClass('net.minecraft.resources.ResourceLocation'))(id))
 ivCheck(String(registry.getKey(block))===id,'Unknown fixture block '+id)
 return block.defaultBlockState()
}
function ivPattern(buffer,slot,inputs,outputs,type) {
 var pattern = ivClass('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(inputs,outputs)
 ivClass('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(pattern,type.registryName)
 buffer.getTerminalPatternInventory().setItemDirect(slot,pattern)
 return buffer.iv$realPattern(slot,pattern)
}
function ivPush(buffer,pattern,multiplier) {
 var Counter = ivClass('appeng.api.stacks.KeyCounter'), holders = []
 pattern.getInputs().forEach(input => {
  var counter = new Counter()
  counter.add(input.getPossibleInputs()[0].what(),input.getMultiplier()*multiplier)
  holders.push(counter)
 })
 return buffer.pushPattern(pattern,holders)
}
ServerEvents.loaded(event => {
 try {
  var Iv = ivClass('com.gtl.enhancedcore.common.recipe.iv.IvBuffers')
  var Machines = ivClass('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines')
  var Meta = ivClass('com.gregtechceu.gtceu.api.machine.MetaMachine')
  var Pos = ivClass('net.minecraft.core.BlockPos')
  var Forge = ivClass('net.minecraftforge.registries.ForgeRegistries')
  ivClass('appeng.crafting.execution.CraftingCpuLogic') // Force validation of both scoped smart-dispatch redirects.
  var definitions = [Machines.getPlasmaMachineTool(),Machines.getHadronRefinery(),Machines.getQuantumMassArray(),Machines.getFusionAssembler()]
  ivWorld = event.server.overworld()
  for (var cx=-1;cx<15;cx++) for (var cz=-1;cz<3;cz++) ivWorld.setChunkForced(cx,cz,true)
  definitions.forEach((definition,index) => {
   var shapes = definition.getMatchingShapes()
   ivCheck(!shapes.isEmpty(),'No preview shape '+definition.getId())
   var blocks=shapes.get(0).getBlocks(), controller=null, buffer=null
   for(var x=0;x<blocks.length;x++) for(var y=0;y<blocks[x].length;y++) for(var z=0;z<blocks[x][y].length;z++) {
    var info=blocks[x][y][z], state=info===null ? ivBlock('minecraft:air') : info.getBlockState()
    var id=String(Forge.BLOCKS.getKey(state.getBlock()))
    if(id.includes('energy_input_hatch')) state=ivBlock('gtceu:zpm_energy_input_hatch')
    var pos=new Pos(index*48+x,80+y,z)
    if(ivExpected===null)ivWorld.setBlock(pos,state,3)
    if(id===String(definition.getId())) controller=Meta.getMachine(ivWorld,pos)
    if(id==='gtladditions:me_super_pattern_buffer') buffer=Meta.getMachine(ivWorld,pos)
   }
   ivCheck(controller!==null && buffer!==null,'Missing controller/super buffer')
   ivCheck(Iv.state(buffer)!==null,'Missing super buffer Mixin')
   ivMachines.push(controller);ivBuffers.push(buffer)
   console.info('[IV_RUNTIME] placed '+definition.getId())
  })
  var plainPos=new Pos(220,80,0)
  if(ivExpected===null)ivWorld.setBlock(plainPos,ivBlock('gtladditions:me_super_pattern_buffer'),3)
  ivPlain=Meta.getMachine(ivWorld,plainPos)
  ivCheck(!Iv.isolated(ivPlain),'Ordinary super buffer entered IV mode')
  var count=0,actions=0,extraTick=0
  definitions.forEach(definition=>definition.getRecipeTypes().forEach(type=> {
   var recipes=new (ivClass('java.util.ArrayList'))(ivWorld.getRecipeManager().getAllRecipesFor(type));count+=recipes.size()
   recipes.forEach(recipe=> {
    if(!recipe.ingredientActions.isEmpty()) actions++
    if(!recipe.tickOutputs.isEmpty()) extraTick++
   })
  }))
  console.info('[IV_RUNTIME] catalog='+count+' actions='+actions+' tickOutputs='+extraTick)
  ivReady=true
 }catch(error){ivFail('setup',error)}
})
ServerEvents.tick(event=>{
 if(!ivReady)return
 ivTicks++
 try {
  var Iv=ivClass('com.gtl.enhancedcore.common.recipe.iv.IvBuffers')
  var Inputs=ivClass('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs')
  var State=ivClass('com.gtl.enhancedcore.common.recipe.iv.IvBufferState')
  var Types=ivClass('com.gregtechceu.gtceu.common.data.GTRecipeTypes')
  var GS=ivClass('appeng.api.stacks.GenericStack')
  var ItemCap=ivClass('com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability')
  var Tag=ivClass('net.minecraft.nbt.CompoundTag')
  if(ivTicks===100){
   ivMachines.forEach((machine,index)=>{
    ivCheck(machine.isFormed(),'Structure not formed '+machine.getDefinition().getId())
    ivCheck(Iv.bind(ivBuffers[index],machine),'Cannot bind: '+Iv.state(ivBuffers[index]).message)
    if(ivExpected===null){
     if(index===0){
      var recoveryChecks=ivClass('com.gtl.enhancedcore.audit.IvCustomRecoveryChecks').run(machine,ivBuffers[index])
      console.info('[IV_RUNTIME] custom_lock_and_unload_recovery checks='+recoveryChecks)
      ivCheck(machine.isWorkingEnabled(),'Recovery helper changed the initial machine working state')
     }
     var named=ivBuffers[index],automatic=String(named.getCustomName())
     ivCheck(/[\u4e00-\u9fff]/.test(automatic) && !automatic.startsWith('gtceu.'),'Automatic name was not saved in Chinese')
     named.setCustomName('Legacy English Name')
     ivClass('com.gtl.enhancedcore.common.recipe.iv.SuperBufferNaming').applyNames(machine)
     ivCheck(String(named.getCustomName())==='Legacy English Name','Manual name overwritten during formation')
     ivCheck(named.enhanced$restoreAutomaticName(),'Explicit restore rejected on formed IV machine')
     ivCheck(String(named.getCustomName())===automatic && !named.enhanced$isManualName(),'Restore did not recover automatic ownership')
    }
    console.info('[IV_RUNTIME] formed '+machine.getDefinition().getId()+' threads='+machine.getThreadsForTier()+' parallel='+machine.getMaxParallel())
   })
   if(ivExpected!==null){
    ivCheck(ivExpected.names!==undefined && ivExpected.names.length===ivBuffers.length,'Missing automatic-name restart checkpoint')
    ivBuffers.forEach((buffer,index)=>{
     ivCheck(String(buffer.getCustomName())===ivExpected.names[index]
       && String(buffer.enhanced$getAutomaticName())===ivExpected.names[index]
       && !buffer.enhanced$isManualName(),'Restored automatic-name ownership changed across restart')
    })
    var restored=Iv.state(ivBuffers[0])
    ivCheck(restored.healthy(),'Restored state quarantined')
    var found=null
    restored.jobs.forEach(job=>{if(String(job.id)===ivExpected.task)found=job})
    ivCheck(found!==null,'Task lost across server restart')
    ivCheck(String(found.energyLeft)===ivExpected.energyLeft,'Energy checkpoint changed while paused')
    ivCheck(Number(found.remaining)===ivExpected.remaining && Number(found.parallel)===ivExpected.parallel,'Task counts changed across restart')
    ivCheck(!ivMachines[0].getRecipeLogic().isWorkingEnabled(),'Paused machine resumed itself')
    if(ivExpected.otherBuffers) for(var otherIndex=1;otherIndex<ivBuffers.length;otherIndex++) {
     var expectedState=new State()
     expectedState.load(ivClass('net.minecraft.nbt.TagParser').parseTag(String(ivExpected.otherBuffers[otherIndex-1])))
     var actualState=Iv.state(ivBuffers[otherIndex])
     ivCheck(expectedState.healthy() && actualState.healthy() && expectedState.jobs.size()===actualState.jobs.size(),'Pending task count changed after restart')
     expectedState.jobs.forEach(expectedJob=>{
      var actualJob=null
      actualState.jobs.forEach(job=>{if(job.id.equals(expectedJob.id))actualJob=job})
      ivCheck(actualJob!==null && actualJob.pending.equals(expectedJob.pending) && actualJob.inventory.equals(expectedJob.inventory)
       && actualJob.completion.equals(expectedJob.completion) && actualJob.energyLeft.equals(expectedJob.energyLeft)
       && actualJob.parallel===expectedJob.parallel && actualJob.remaining===expectedJob.remaining,'Pending task resources changed after restart on machine '+otherIndex)
     })
    }
    console.info('[IV_RUNTIME] COMPLETE real_restart_recovery task='+found.id)
    ivReady=false;return
   }
   ivBuffers.forEach(buffer=>ivWorld.setBlock(buffer.getPos().offset(0,0,-1),ivBlock('ae2:creative_energy_cell'),3))
   console.info('[IV_RUNTIME] scope_and_structure_ok')
  }
  if(ivTicks===160){
   var buffer=ivBuffers[0], state=Iv.state(buffer)
   ivCheck(buffer.getMainNode().isActive(),'AE node not powered')
   ivCheck(state.jobs.isEmpty(),'Fixture already contains tasks; inspect before retrying')
   var circuit=ivClass('com.gregtechceu.gtceu.common.item.IntCircuitBehaviour').stack(2)
   var circuitKey=ivClass('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](circuit)
   var processing=ivPattern(buffer,0,[new GS(ivKey('minecraft:iron_ingot'),9),new GS(circuitKey,1)],[new GS(ivKey('minecraft:iron_block'),1)],Types.COMPRESSOR_RECIPES)
   ivCheck(processing!==null,'No routed compressor pattern')
   ivCheck(processing.getInputs().length===1,'Virtual circuit incorrectly demanded from AE')
   ivCheck(ivClass('com.gregtechceu.gtceu.common.item.IntCircuitBehaviour').getCircuitConfiguration(buffer.getCircuitForRecipe(0))===2,'Virtual circuit number lost')
   var collision=ivPattern(buffer,2,[new GS(ivKey('minecraft:iron_ingot'),9),new GS(circuitKey,1)],[new GS(ivKey('minecraft:iron_block'),1)],Types.MIXER_RECIPES)
   ivCheck(!processing.equals(collision),'Different original types collapsed to same AE identity')
   ivCheck(!buffer.getAvailablePatterns().contains(collision),'Unsupported type advertised to AE crafting planner')
   ivCheck(!ivPush(buffer,collision,10),'Unsupported type accepted')
   ivCheck(state.jobs.isEmpty(),'Rejected request changed task queue')
   var AutoExpand=ivClass('org.gtlcore.gtlcore.integration.ae2.crafting.CraftingPatternAutoExpand')
   ivCheck(Number(AutoExpand.getOperations(true,buffer,processing,10000000))===10000000,'GTL smart expansion was throttled')
   var Dispatch=ivClass('com.gtl.enhancedcore.common.recipe.iv.IvDispatchContext')
   Dispatch.set(buffer,processing,10000000)
   try { ivCheck(ivPush(buffer,processing,10000000),'Whole smart order rejected: '+state.message) } finally { Dispatch.clear() }
   ivBig=state.jobs.get(0)
   ivCheck(Number(ivBig.remaining)===10000000,'Smart order count truncated')
   ivCheck(Number(ivBig.inventory.get(ivKey('minecraft:iron_ingot')))===90000000,'Whole input not retained')
   ivCheck(ivPush(buffer,processing,10),'Second isolated dispatch rejected')
   ivSmall=state.jobs.get(1)
   ivCheck(Number(ivSmall.inventory.get(ivKey('minecraft:iron_ingot')))===90,'Dispatches shared inventory')
   var latheRecipe=null
   ivWorld.getRecipeManager().getAllRecipesFor(Types.LATHE_RECIPES).forEach(recipe=>{
    if(latheRecipe===null && Inputs.outputs(recipe.outputs).containsKey(ivKey('gtceu:iron_rod')) && recipe.getInputContents(ItemCap.CAP).size()===1){
     var ingredient=ItemCap.CAP.of(recipe.getInputContents(ItemCap.CAP).get(0).content)
     if(ingredient.test(Item.of('minecraft:iron_ingot')))latheRecipe=recipe
    }
   })
   ivCheck(latheRecipe!==null,'Missing simple iron lathe recipe')
   var latheInputs=[],latheOutputs=[]
   Inputs.outputs(latheRecipe.inputs).forEach((key,amount)=>latheInputs.push(new GS(key,amount)))
   Inputs.outputs(latheRecipe.outputs).forEach((key,amount)=>latheOutputs.push(new GS(key,amount)))
   var lathePattern=ivPattern(buffer,1,latheInputs,latheOutputs,Types.LATHE_RECIPES)
   ivCheck(ivPush(buffer,lathePattern,1),'Cross-type lathe request rejected: '+state.message)
   ivLathe=state.jobs.get(2)
   var plainPattern=ivPattern(ivPlain,0,[new GS(ivKey('minecraft:iron_ingot'),9),new GS(circuitKey,1)],[new GS(ivKey('minecraft:iron_block'),1)],Types.COMPRESSOR_RECIPES)
   ivCheck(!plainPattern.getDefinition().getTag().contains(Iv.ROUTE_KEY),'Ordinary buffer pattern was rewritten')
   var snapshot=state.save(), roundtrip=new State();roundtrip.load(snapshot)
   ivCheck(roundtrip.healthy() && snapshot.equals(roundtrip.save()),'Accepted task NBT roundtrip failed')
   console.info('[IV_RUNTIME] full_order=90000000 virtual_circuit=2 identity_isolation=OK dispatches=3')
   // Exercise each other controller with two distinct recipe types; prefer mixed fluid/item input.
   var FluidCap=ivClass('com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability')
   var EUCap=ivClass('com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability')
   var EU=ivClass('com.gregtechceu.gtceu.api.recipe.RecipeHelper')
   var Circuit=ivClass('com.gregtechceu.gtceu.common.item.IntCircuitBehaviour')
   for(var machineIndex=1;machineIndex<4;machineIndex++){
    var candidates=[], chosenTypes={}
    ivMachines[machineIndex].getDefinition().getRecipeTypes().forEach(type=>{
     ivWorld.getRecipeManager().getAllRecipesFor(type).forEach(recipe=>{
      if(recipe.duration<1 || recipe.duration>1000 || Number(EU.getInputEUt(recipe))>512 || !recipe.conditions.isEmpty() || !recipe.ingredientActions.isEmpty())return
      var good=true
      recipe.inputs.forEach((cap,contents)=>contents.forEach(content=>{if(content.chance!==content.maxChance)good=false}))
      recipe.outputs.forEach((cap,contents)=>contents.forEach(content=>{if(content.chance!==content.maxChance)good=false}))
      if(recipe.tickInputs.size()>1 || !recipe.tickOutputs.isEmpty() || recipe.inputs.isEmpty() || recipe.outputs.isEmpty())good=false
      if(good)candidates.push(recipe)
     })
    })
    candidates.sort((a,b)=>{
     var af=a.inputs.containsKey(FluidCap.CAP)?0:1,bf=b.inputs.containsKey(FluidCap.CAP)?0:1
     return af-bf || String(a.id).localeCompare(String(b.id))
    })
    var accepted=0
    for(var candidateIndex=0;candidateIndex<candidates.length && accepted<2;candidateIndex++){
     var recipe=candidates[candidateIndex], typeId=String(recipe.recipeType.registryName)
     if(chosenTypes[typeId])continue
     var inputs=[],outputs=[]
     Inputs.outputs(recipe.inputs).forEach((key,amount)=>inputs.push(new GS(key,amount)))
     Inputs.outputs(recipe.outputs).forEach((key,amount)=>outputs.push(new GS(key,amount)))
     var otherBuffer=ivBuffers[machineIndex], otherState=Iv.state(otherBuffer)
     var pattern=ivPattern(otherBuffer,accepted,inputs,outputs,recipe.recipeType)
     if(pattern===null)continue
     // A partial-fluid request must be rejected without creating any task.
     if(recipe.inputs.containsKey(FluidCap.CAP)){
      var Counter=ivClass('appeng.api.stacks.KeyCounter'), bad=[]
      pattern.getInputs().forEach(input=>{
       var c=new Counter(),key=input.getPossibleInputs()[0].what()
       if(String(key.getClass().getName())!=='appeng.api.stacks.AEFluidKey')c.add(key,input.getMultiplier())
       bad.push(c)
      })
      var before=otherState.jobs.size()
      ivCheck(!otherBuffer.pushPattern(pattern,bad),'Incomplete fluid task accepted')
      ivCheck(otherState.jobs.size()===before,'Failed fluid request mutated queue')
     }
     if(!ivPush(otherBuffer,pattern,3))continue
     var job=otherState.jobs.get(otherState.jobs.size()-1)
     ivOther.push(job);chosenTypes[typeId]=true;accepted++
     console.info('[IV_RUNTIME] additional_task machine='+machineIndex+' recipe='+job.recipe.id+' fluid='+recipe.inputs.containsKey(FluidCap.CAP))
    }
    ivCheck(accepted===2,'Could not exercise two types on machine '+machineIndex)
   }
  }
   if(ivTicks>160){
    ivMachines.forEach((machine,index)=>{if(machine.isFormed())machine.getEnergyContainer().addEnergy(index===0 ? 100000 : machine.getEnergyContainer().getEnergyCapacity())})
  }
  if(ivTicks===280){
   ivCheck(!ivBig.halted && !ivSmall.halted && !ivLathe.halted,'Task halted: '+ivBig.error+' / '+ivSmall.error+' / '+ivLathe.error)
    ivCheck(ivBig.active(),'Large order not active: remaining='+ivBig.remaining+' parallel='+ivBig.parallel+' pending='+ivBig.pending+' enabled='+ivMachines[0].isWorkingEnabled()+' reason='+ivBig.error)
   ivCheck(!ivSmall.active() && Number(ivSmall.pending.get(ivKey('minecraft:iron_block')))===10,'Small order did not complete independently')
   ivCheck(!ivLathe.active() && !ivLathe.pending.isEmpty(),'Other recipe type did not complete')
   ivOther.forEach(job=>ivCheck(!job.halted && !job.active() && job.remaining===0 && !job.pending.isEmpty(),'Additional machine task failed '+job.recipe.id+': '+job.error))
   ivBuffers[0].setFOAModeEnabled(true)
   ivCheck(!ivBuffers[0].isFOAModeEnabled(),'FOA guard did not protect dedicated buffer')
   ivPlain.setFOAModeEnabled(true)
   ivCheck(ivPlain.isFOAModeEnabled(),'FOA guard changed ordinary buffer behavior')
   ivPlain.setFOAModeEnabled(false)
   var savedTasks=Iv.state(ivBuffers[0]).jobs.size()
   var cut=new Tag();ivBuffers[0].cutToTag(cut)
   ivCheck(!cut.contains('cut') && Iv.state(ivBuffers[0]).jobs.size()===savedTasks,'Cut tool moved/duplicated live task ledger')
   var ProxyPos=ivClass('net.minecraft.core.BlockPos'),Meta=ivClass('com.gregtechceu.gtceu.api.machine.MetaMachine')
   var proxyPos=new ProxyPos(219,80,0)
   ivWorld.setBlock(proxyPos,ivBlock('gtladditions:me_super_pattern_buffer_proxy'),3)
   var proxy=Meta.getMachine(ivWorld,proxyPos)
   proxy.setBuffer(ivBuffers[0].getPos());ivCheck(proxy.getBuffer()===null,'Proxy accessed dedicated buffer')
   proxy.setBuffer(ivPlain.getPos());ivCheck(proxy.getBuffer()!==null,'Proxy guard changed ordinary buffer')
   proxy.setBuffer(null)
   var blocked=Iv.state(ivBuffers[0]).save(), blockedCopy=new State();blockedCopy.load(blocked)
   ivCheck(blockedCopy.healthy() && blocked.equals(blockedCopy.save()),'Running/output-pending checkpoint failed')
   var drivePos=ivBuffers[0].getPos().offset(1,0,-1)
   ivWorld.setBlock(drivePos,ivBlock('ae2:drive'),3)
   ivWorld.getBlockEntity(drivePos).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_1k'))
   console.info('[IV_RUNTIME] independent_completion_and_blocked_output=OK')
  }
  if(ivTicks===400){
   ivCheck(ivSmall.pending.isEmpty() && ivLathe.pending.isEmpty(),'Completed outputs not inserted into AE')
   var available=ivBuffers[0].getGrid().getStorageService().getInventory().getAvailableStacks()
   ivCheck(Number(available.get(ivKey('minecraft:iron_block')))===10,'Premature, duplicated or missing iron blocks')
   ivCheck(available.get(ivKey('gtceu:iron_rod'))>0,'Lathe output missing')
   var state=Iv.state(ivBuffers[0])
   ivCheck(state.jobs.size()===1 && state.jobs.get(0).id.equals(ivBig.id),'Completed jobs not retired cleanly')
   var drivePos=ivBuffers[0].getPos().offset(1,0,-1)
   ivWorld.getBlockEntity(drivePos).getInternalInventory().setItemDirect(1,Item.of('ae2:item_storage_cell_64k'))
   ivWorld.setBlock(ivBuffers[0].getPos().offset(2,0,-1),ivBlock('ae2:64k_crafting_storage'),3)
   console.info('[IV_RUNTIME] direct_dispatch_and_output=OK preparing_real_AE_CPU')
  }
  if(ivTicks===440){
   var grid=ivBuffers[0].getGrid(),source=ivClass('appeng.api.networking.security.IActionSource').ofMachine(ivBuffers[0])
   var inserted=grid.getStorageService().getInventory().insert(ivKey('minecraft:iron_ingot'),9000,ivClass('appeng.api.config.Actionable').MODULATE,source)
   ivCheck(Number(inserted)===9000,'Cannot supply actual AE job')
   ivCheck(grid.getCraftingService().getCpus().size()>0,'Actual crafting CPU not connected')
   ivCalculation=grid.getCraftingService().beginCraftingCalculation(ivWorld,()=>source,ivKey('minecraft:iron_block'),1000,ivClass('appeng.api.networking.crafting.CalculationStrategy').REPORT_MISSING_ITEMS)
  }
  if(ivCalculation!==null && !ivSubmitted && ivCalculation.isDone()){
   var plan=ivCalculation.get(),source=ivClass('appeng.api.networking.security.IActionSource').ofMachine(ivBuffers[0])
   ivCheck(!plan.simulation(),'Real AE plan missing ingredients: '+plan.missingItems())
   var submitted=ivBuffers[0].getGrid().getCraftingService().submitJob(plan,null,null,false,source)
   ivCheck(submitted.successful(),'Real AE CPU submission failed: '+submitted.errorCode())
   ivSubmitted=true
   console.info('[IV_RUNTIME] real_AE_CPU_submitted operations=1000')
  }
  if(ivTicks===580){
   ivCheck(ivSubmitted,'Actual AE calculation did not finish')
   var actual=ivBuffers[0].getGrid().getStorageService().getInventory().getAvailableStacks()
   ivCheck(Number(actual.get(ivKey('minecraft:iron_block')))===1010,'Actual CPU order did not deliver exactly 1000 additional blocks: '+actual)
   ivCheck(Iv.state(ivBuffers[0]).jobs.size()===1,'Actual CPU order not retired')
   ivCheck(ivBig.active(),'Large isolated order should still be active')
   ivMachines[0].getRecipeLogic().setWorkingEnabled(false)
   JsonIO.write('kubejs/iv_expected.json',{task:String(ivBig.id),energyLeft:String(ivBig.energyLeft),remaining:ivBig.remaining,parallel:ivBig.parallel,
     names:ivBuffers.map(buffer=>String(buffer.getCustomName())),
     otherBuffers:ivBuffers.slice(1).map(buffer=>String(Iv.state(buffer).save()))})
   console.info('[IV_RUNTIME] COMPLETE real_AE_CPU_smart_order_cross_type_atomicity_output_and_checkpoint task='+ivBig.id)
   ivReady=false
  }
 }catch(error){ivFail('tick '+ivTicks,error)}
})
