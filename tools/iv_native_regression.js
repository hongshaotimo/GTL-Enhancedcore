// priority: -100001
// Only installed in the isolated audit fixture. Actual classes and production modifier chains.
var nativeReady=false,nativeTicks=0,nativeChecks=0,nativeTypes={},nativeBound=false,nativeNetworkTick=0
function N(n){return Java.loadClass(n)}
function nc(ok,msg){nativeChecks++;if(!ok)throw new Error(msg)}
function nk(id){return N('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function nb(id){return N('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (N('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function np(buffer,slot,input,output,type){
 var G=N('appeng.api.stacks.GenericStack'),ins=[new G(nk(input),1)]
 if(['cutter','circuit_assembler','arc_furnace'].indexOf(String(type.registryName.getPath()))>=0)ins.push(new G(N('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](N('net.minecraft.world.level.material.Fluids').WATER),1))
 var p=N('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(ins,[new G(nk(output),1)])
 N('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(p,type.registryName)
 buffer.getTerminalPatternInventory().setItemDirect(slot,p);return buffer.iv$realPattern(slot,p)
}
function pushn(buffer,p,n){
 var holders=[];p.getInputs().forEach(i=>{var h=new (N('appeng.api.stacks.KeyCounter'))();h.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*n);holders.push(h)})
 return buffer.pushPattern(p,holders)
}
ServerEvents.recipes(e=>{
 var ids=N('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope').NATIVE_IDS
 ids.forEach(name=>{
  var d=N('com.gregtechceu.gtceu.api.registry.GTRegistries').MACHINES.get(new (N('net.minecraft.resources.ResourceLocation'))('gtceu',name))
  d.getRecipeTypes().forEach(t=>{
   var name=String(t.registryName.getPath());if(nativeTypes[name])return;nativeTypes[name]=true
   var a=e.recipes.gtceu[name]('gtl_enhancedcore:iv_native_a_'+name).itemInputs('minecraft:nether_star').itemOutputs('minecraft:heart_of_the_sea').duration(800).EUt(2048)
   var b=e.recipes.gtceu[name]('gtl_enhancedcore:iv_native_b_'+name).itemInputs('minecraft:dragon_egg').itemOutputs('minecraft:ender_eye').duration(800).EUt(2048)
   var c=e.recipes.gtceu[name]('gtl_enhancedcore:iv_native_c_'+name).itemInputs('minecraft:turtle_helmet').notConsumable('minecraft:diamond').itemOutputs('minecraft:enchanted_golden_apple').chancedOutput('minecraft:enchanted_golden_apple',5000,0).duration(1).EUt(8)
   var d=e.recipes.gtceu[name]('gtl_enhancedcore:iv_native_d_'+name).itemInputs('minecraft:trident').itemOutputs('minecraft:nautilus_shell').duration(800).EUt(2048).CWUt(16)
   // These types otherwise synthesize extra fluid inputs that are absent from these audit patterns.
   if(['cutter','circuit_assembler','arc_furnace'].indexOf(name)>=0){a.inputFluids('minecraft:water 1');b.inputFluids('minecraft:water 1');c.inputFluids('minecraft:water 1');d.inputFluids('minecraft:water 1')}
  })
 })
})
ServerEvents.loaded(e=>{
 try{N('com.gtl.enhancedcore.audit.IvNativeFixture').setup(e.server.overworld());nativeReady=true}
 catch(error){console.error('[NATIVE_IV] FAIL setup '+error);console.error(error.stack)}
})
ServerEvents.tick(e=>{
 if(!nativeReady)return;nativeTicks++
 try{
  var F=N('com.gtl.enhancedcore.audit.IvNativeFixture'),Iv=N('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Scope=N('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope')
  if(nativeTicks>=80 && !nativeBound){
   var allFormed=true;F.MACHINES.forEach(m=>{
    if(!m.isFormed()) {
     allFormed=false
     if(nativeTicks%200===80) {
      var ms=m.getMultiblockState()
      console.info('[NATIVE_IV] WAIT '+m.getDefinition().getId()+' facing='+m.getFrontFacing()+' pos='+ms.getPos()+' state='+ms.getBlockState()+' reason='+(ms.error===null?'none':ms.error.getErrorInfo().getString()))
      console.info('[NATIVE_IV] UNMIRRORED '+F.formationDetails(m))
     }
    }
   })
   if(!allFormed){if(nativeTicks>2400)throw new Error('Full fixture formation timeout');return}
   for(var i=0;i<F.MACHINES.size();i++){var m=F.MACHINES.get(i)
    var b=F.BUFFERS.get(i);nc(m.isFormed(),'Not formed '+m.getDefinition().getId())
    F.thermalRules(m)
    nc(Iv.bind(b,m),'Bind rejected '+Iv.state(b).message);m.getRecipeLogic().setWorkingEnabled(false)
    var pos=F.networkPosition(b),w=e.server.overworld();w.setBlock(pos,nb('ae2:creative_energy_cell'),3)
    var drive=pos.above();w.setBlock(drive,nb('ae2:drive'),3)
    w.getBlockEntity(drive).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
    w.getBlockEntity(drive).getInternalInventory().setItemDirect(1,Item.of('ae2:fluid_storage_cell_256k'))
    console.info('[NATIVE_IV] formed '+m.getDefinition().getId()+' budget='+Scope.budget(m)+' threads='+Scope.threads(m))
   }
   nativeBound=true;nativeNetworkTick=nativeTicks+40
  }
  if(!nativeBound || nativeTicks<nativeNetworkTick)return
  var gridsReady=true
  for(var i=0;i<F.BUFFERS.size();i++)if(!F.BUFFERS.get(i).getMainNode().isActive())gridsReady=false
  if(!gridsReady){if(nativeTicks>600)throw new Error('AE fixture grids did not become active');return}
  for(var i=0;i<F.MACHINES.size();i++){var m=F.MACHINES.get(i)
   var b=F.BUFFERS.get(i),s=Iv.state(b),l=m.getRecipeLogic(),types=m.getDefinition().getRecipeTypes(),name=String(m.getDefinition().getId())
   var registeredRecipes=0,unsupported=[]
   types.forEach(t=>e.server.overworld().getRecipeManager().getAllRecipesFor(t).forEach(r=>{
    registeredRecipes++
    var compatible=r.ingredientActions.isEmpty() && r.tickOutputs.isEmpty()
    r.tickInputs.keySet().forEach(cap=>{if(cap!==N('com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability').CAP && cap!==N('com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability').CAP)compatible=false})
    if(!compatible && unsupported.length<8)unsupported.push(String(r.id))
   }))
   nc(unsupported.length===0,'Registered recipe needs an unsupported action/tick capability '+name+' '+unsupported)
   console.info('[NATIVE_IV] RECIPE_SCOPE '+name+' types='+types.length+' recipes='+registeredRecipes+' unsupported='+unsupported.length)
   nc(b.getMainNode().isActive(),'AE inactive '+name)
   nc(m.isFormed() && Iv.controller(b)===m,'AE fixture replaced a structure part '+name)
   var p1=np(b,0,'minecraft:nether_star','minecraft:heart_of_the_sea',types[0])
   var p2=np(b,1,'minecraft:dragon_egg','minecraft:ender_eye',types[types.length-1])
   nc(p1!==null && p2!==null,'No pattern '+name)
   nc(pushn(b,p1,12) && pushn(b,p2,12),'Dispatch rejected '+name+' '+s.message)
   nc(s.jobs.size()===2,'Orders merged '+name)
   // Formed remains true during an unloaded/error state; never start or advance in that gap.
   m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity())
   var multiblock=m.getMultiblockState(),previousError=multiblock.error
   multiblock.setError(N('com.gregtechceu.gtceu.api.pattern.MultiblockState').UNLOAD_ERROR)
   nc(m.isFormed() && !m.isRecipeLogicAvailable(),'Unload fault injection failed '+name)
   var beforeUnloadEU=m.getEnergyContainer().getEnergyStored()
   l.setWorkingEnabled(true);for(var stopped=0;stopped<3;stopped++)l.serverTick()
   nc(m.getEnergyContainer().getEnergyStored()===beforeUnloadEU,'Unloaded structure charged EU '+name)
   s.jobs.forEach(j=>{nc(j.remaining===12 && !j.active() && j.completion.isEmpty(),'Unloaded structure started order '+name)})
   multiblock.setError(previousError)
   m.getEnergyContainer().removeEnergy(m.getEnergyContainer().getEnergyStored())
   l.setWorkingEnabled(true);l.serverTick()
   s.jobs.forEach(j=>{nc(j.elapsed===0 && j.pending.isEmpty(),'Free progress '+name)})
   F.batchTiming(m,b)
   multiblock.setError(N('com.gregtechceu.gtceu.api.pattern.MultiblockState').UNLOAD_ERROR)
   var beforeUnloadJobs=[];s.jobs.forEach(j=>beforeUnloadJobs.push(j.save()))
   m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity())
   beforeUnloadEU=m.getEnergyContainer().getEnergyStored()
   for(var stopped=0;stopped<3;stopped++)l.serverTick()
   nc(m.getEnergyContainer().getEnergyStored()===beforeUnloadEU,'Unloaded active batch charged EU '+name)
   for(var j=0;j<s.jobs.size();j++)nc(s.jobs.get(j).save().equals(beforeUnloadJobs[j]),'Unloaded active batch changed '+name)
   multiblock.setError(previousError)
   var crossType=false
   for(var step=0;step<2500 && !s.jobs.isEmpty();step++){
    m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()
    if(s.jobs.size()===2 && s.jobs.get(0).active() && s.jobs.get(1).active())crossType=true
   }
   if(Scope.threads(m)>1)nc(crossType,'Orders never ran concurrently '+name)
   var inv=b.getGrid().getStorageService().getInventory().getAvailableStacks()
   nc(s.jobs.isEmpty(),'Orders stuck '+name+' '+l.iv$message()+' '+s.jobs)
   nc(Number(inv.get(nk('minecraft:heart_of_the_sea')))===12,'Wrong first output '+name)
   nc(Number(inv.get(nk('minecraft:ender_eye')))===12,'Wrong second output '+name)
   for(var tail=0;tail<80;tail++)l.serverTick()
   nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:heart_of_the_sea')))===12,'Repeated output '+name)
   nc(pushn(b,p1,1000000),'Large dispatch rejected '+name)
   var job=s.jobs.get(0);nc(job.remaining===1000000,'Large order truncated '+name)
   l.setWorkingEnabled(false);N('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(b,-1)
   nc(s.jobs.isEmpty(),'Cancellation not drained '+name)
   nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:nether_star')))===1000000,'Refund mismatch '+name)
   N('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').resume(b)
   // No shared catalyst can satisfy a consumed input; physical catalysts stay in the hatch.
   b.getSharedCatalystInventory().setStackInSlot(0,Item.of('minecraft:diamond'))
   var pc=np(b,2,'minecraft:turtle_helmet','minecraft:enchanted_golden_apple',types[0])
   nc(pushn(b,pc,1000),'Short/chance/catalyst dispatch rejected '+name+' '+s.message)
   m.getEnergyContainer().removeEnergy(m.getEnergyContainer().getEnergyStored());l.setWorkingEnabled(true);l.serverTick()
   for(var j=0;j<s.jobs.size();j++){
    var saved=s.jobs.get(j).save(),restored=N('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(saved)
    nc(restored.save().equals(saved),'Active NBT did not round-trip '+name);s.jobs.set(j,restored)
   }
   for(var step=0;step<5000 && !s.jobs.isEmpty();step++){m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()}
   nc(s.jobs.isEmpty(),'Short/chance order stuck '+name+' '+l.iv$message())
   var chanceOut=Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:enchanted_golden_apple')))
   nc(chanceOut>=1000 && chanceOut<=2000,'Chance output escaped physical operations '+name+' '+chanceOut)
   nc(b.getSharedCatalystInventory().getStackInSlot(0).getCount()===1,'Shared catalyst consumed '+name)
   nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:diamond')))===0,'Shared catalyst duplicated '+name)
   // Missing computation must leave all materials waiting and spend no EU.
   l.setWorkingEnabled(false);var pd=np(b,3,'minecraft:trident','minecraft:nautilus_shell',types[0])
   nc(pushn(b,pd,3),'CWU order not accepted '+name+' '+s.message)
   m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());var beforeEU=m.getEnergyContainer().getEnergyStored()
   l.setWorkingEnabled(true);l.serverTick()
   nc(s.jobs.get(0).remaining===3 && s.jobs.get(0).elapsed===0,'Missing CWU consumed input '+name)
   nc(m.getEnergyContainer().getEnergyStored()===beforeEU,'Missing CWU consumed EU '+name)
   var supply=F.attachComputation(m)
   for(var step=0;step<2500 && !s.jobs.isEmpty();step++){supply.available=1000000;m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()}
   nc(s.jobs.isEmpty() && supply.paid>0,'CWU was not paid '+name+' '+l.iv$message())
   nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:nautilus_shell')))===3,'CWU output mismatch '+name)
   if(name==='gtceu:atomic_energy_excitation_plant'){
    l.setWorkingEnabled(false);l.setUseMultipleRecipes(true)
    var fuelType=null;types.forEach(t=>{if(String(t.registryName.getPath())==='fuel_refining')fuelType=t})
    nc(fuelType!==null,'Missing native fuel type')
    var fuel=np(b,4,'minecraft:nether_star','minecraft:heart_of_the_sea',fuelType),amount=Scope.budget(m)+123
    nc(pushn(b,fuel,amount),'Fuel exception order rejected')
    m.getEnergyContainer().removeEnergy(m.getEnergyContainer().getEnergyStored());l.setWorkingEnabled(true);l.serverTick()
    nc(s.jobs.size()===1 && s.jobs.get(0).parallel===amount && s.jobs.get(0).nativeCapacity===0,'Native fuel capacity exemption lost')
    nc(s.jobs.get(0).elapsed===0 && s.jobs.get(0).energyLeft.signum()>0,'Unpowered fuel advanced')
    nc(N('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(s.jobs.get(0).save()).nativeCapacity===0,'Fuel capacity changed after NBT reload')
    l.setWorkingEnabled(false)
    console.info('[NATIVE_IV] FUEL unlimited_stock='+amount+' capacity=0 energy_still_required=true')
   }
   console.info('[NATIVE_IV] PASS '+name+' types='+types.length)
  }
  nc(!Scope.nativeTarget(new (N('net.minecraft.resources.ResourceLocation'))('gtceu:mega_wiremill')),'Scope leaked to wiremill')
  nc(!Scope.nativeTarget(new (N('net.minecraft.resources.ResourceLocation'))('gtceu:mega_canner')),'Scope leaked to canner')
  console.info('[NATIVE_IV] COMPLETE checks='+nativeChecks);nativeReady=false
 }catch(error){nativeReady=false;console.error('[NATIVE_IV] FAIL '+error);console.error(error.stack)}
})
