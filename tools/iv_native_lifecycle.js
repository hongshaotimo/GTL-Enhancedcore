// priority: -100001
// Only installed in the isolated audit fixture. Actual classes and production modifier chains.
var nativeReady=false,nativeTicks=0,nativeChecks=0,nativeTypes={},nativeBound=false,nativeNetworkTick=0
function N(n){return Java.loadClass(n)}
function nc(ok,msg){nativeChecks++;if(!ok)throw new Error(msg)}
function nk(id){return N('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function nb(id){return N('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (N('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function np(buffer,slot,input,output,type){
 var G=N('appeng.api.stacks.GenericStack'),ins=[new G(nk(input),1)]
 if(String(type.registryName.getPath())==='cutter')ins.push(new G(N('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](N('net.minecraft.world.level.material.Fluids').WATER),1))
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
   if(name==='cutter'){a.inputFluids('minecraft:water 1');b.inputFluids('minecraft:water 1');c.inputFluids('minecraft:water 1');d.inputFluids('minecraft:water 1')}
  })
 })
})

var nativeCheckpoint=JsonIO.read('kubejs/native_iv_checkpoint.json')
ServerEvents.loaded(e=>{
 try{N('com.gtl.enhancedcore.audit.IvNativeFixture').setup(e.server.overworld());nativeReady=true}
 catch(error){console.error('[NATIVE_IV] FAIL setup '+error);console.error(error.stack)}
})
ServerEvents.tick(e=>{
 if(!nativeReady)return;nativeTicks++
 try{
  var F=N('com.gtl.enhancedcore.audit.IvNativeFixture'),Iv=N('com.gtl.enhancedcore.common.recipe.iv.IvBuffers')
  if(nativeTicks>=80 && !nativeBound){
   var formed=true;F.MACHINES.forEach(m=>{if(!m.isFormed())formed=false})
   if(!formed){if(nativeTicks>2400)throw new Error('Lifecycle formation timeout');return}
   for(var i=0;i<F.MACHINES.size();i++){
    var m=F.MACHINES.get(i),b=F.BUFFERS.get(i),l=m.getRecipeLogic()
    nc(m.isFormed() && Iv.bind(b,m),'Native lifecycle structure/bind '+m.getDefinition().getId())
    if(nativeCheckpoint!==null)continue
    l.setWorkingEnabled(false)
    var pos=F.networkPosition(b),w=e.server.overworld();w.setBlock(pos,nb('ae2:creative_energy_cell'),3)
    var drive=pos.above();w.setBlock(drive,nb('ae2:drive'),3)
    w.getBlockEntity(drive).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
    w.getBlockEntity(drive).getInternalInventory().setItemDirect(1,Item.of('ae2:fluid_storage_cell_256k'))
   }
   nativeBound=true;nativeNetworkTick=nativeTicks+40
  }
  if(!nativeBound || nativeTicks<nativeNetworkTick)return
  var ready=true;F.BUFFERS.forEach(b=>{if(!b.getMainNode().isActive())ready=false})
  if(!ready){if(nativeTicks>2400)throw new Error('Lifecycle AE setup timeout');return}
  var records=[]
  for(var i=0;i<F.MACHINES.size();i++){
   var m=F.MACHINES.get(i),b=F.BUFFERS.get(i),s=Iv.state(b),l=m.getRecipeLogic(),name=String(m.getDefinition().getId())
   nc(m.isFormed() && b.getMainNode().isActive(),'Lifecycle setup broke structure '+name)
   if(nativeCheckpoint===null){
    var p=np(b,0,'minecraft:nether_star','minecraft:heart_of_the_sea',m.getDefinition().getRecipeTypes()[0])
    nc(pushn(b,p,72),'Lifecycle push failed '+name+' '+s.message)
    l.setWorkingEnabled(true);m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()
    l.setWorkingEnabled(false)
    nc(s.jobs.size()===1 && s.jobs.get(0).active(),'No active checkpoint batch '+name)
    var j=s.jobs.get(0)
    records.push({name:name,id:String(j.id),energy:String(j.energyLeft),remaining:Number(j.remaining),parallel:Number(j.parallel),elapsed:j.elapsed,completion:String(j.save().getList('completion',10)),inventory:String(j.save().getList('input',10))})
   }else{
    var r=nativeCheckpoint.orders[i]
    nc(l.iv$managed() && !l.isWorkingEnabled(),'Managed/pause flag lost '+name)
    nc(s.healthy() && s.jobs.size()===1,'Saved native order lost/quarantined '+name)
    var j=s.jobs.get(0)
    nc(String(j.id)===r.id && String(j.energyLeft)===r.energy && j.remaining===r.remaining && j.parallel===r.parallel && j.elapsed===r.elapsed,'Counters changed while paused '+name)
    nc(String(j.save().getList('completion',10))===r.completion && String(j.save().getList('input',10))===r.inventory,'Materials changed across restart '+name)
    // Structural loss must keep the paid batch and owner. Restore the same compact structure.
    var energy=String(j.energyLeft),owner=s.owner;m.onStructureInvalid()
    nc(String(j.energyLeft)===energy && s.owner===owner && s.jobs.size()===1,'Structure invalidation lost order '+name)
    nc(m.checkPattern(),'Cannot reform '+name);m.onStructureFormed()
    l.setWorkingEnabled(true)
    for(var n=0;n<15000 && !s.jobs.isEmpty();n++){m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()}
    nc(s.jobs.isEmpty(),'Restarted order stuck '+name+' '+l.iv$message())
    nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:heart_of_the_sea')))===72,'Wrong recovered output '+name)
    for(var n=0;n<40;n++)l.serverTick()
    nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:heart_of_the_sea')))===72,'Repeated recovered output '+name)
   }
  }
  if(nativeCheckpoint===null)JsonIO.write('kubejs/native_iv_checkpoint.json',{orders:records})
  console.info('[NATIVE_IV] COMPLETE lifecycle='+(nativeCheckpoint===null?'checkpoint':'real_restart_reform')+' checks='+nativeChecks);nativeReady=false
 }catch(error){nativeReady=false;console.error('[NATIVE_IV] FAIL '+error);console.error(error.stack)}
})
