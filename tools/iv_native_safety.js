// priority: -100001
// Only installed in the isolated audit fixture. Actual classes and production modifier chains.
var nativeReady=false,nativeTicks=0,nativeChecks=0,nativeTypes={}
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

ServerEvents.loaded(e=>{try{N('com.gtl.enhancedcore.audit.IvNativeFixture').setup(e.server.overworld());nativeReady=true}catch(error){console.error('[NATIVE_IV] FAIL setup '+error)}})
ServerEvents.tick(e=>{
 if(!nativeReady)return;nativeTicks++
 try{
  var F=N('com.gtl.enhancedcore.audit.IvNativeFixture'),Iv=N('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Scope=N('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope'),Cancel=N('com.gtl.enhancedcore.common.recipe.iv.IvCancellation')
  if(nativeTicks===80){
   for(var i=0;i<F.MACHINES.size();i++){
    var m=F.MACHINES.get(i),b=F.BUFFERS.get(i),w=e.server.overworld()
    nc(m.isFormed() && Iv.bind(b,m),'Safety setup '+m.getDefinition().getId());m.getRecipeLogic().setWorkingEnabled(false)
    var pos=b.getPos().offset(0,0,1);w.setBlock(pos,nb('ae2:creative_energy_cell'),3)
    var d=pos.offset(1,0,0);w.setBlock(d,nb('ae2:drive'),3);w.getBlockEntity(d).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
   }
  }
  if(nativeTicks!==120)return
  for(var i=0;i<F.MACHINES.size();i++){
   var m=F.MACHINES.get(i),b=F.BUFFERS.get(i),l=m.getRecipeLogic(),s=Iv.state(b),name=String(m.getDefinition().getId())
   if(name!=='gtceu:advanced_vacuum_drying_furnace' && name!=='gtceu:suprachronal_assembly_line' && name!=='gtceu:cooling_tower')continue
   var p=np(b,0,'minecraft:nether_star','minecraft:heart_of_the_sea',m.getDefinition().getRecipeTypes()[0])
   if(name==='gtceu:cooling_tower'){
    var wireless=F.attachWireless(m)
    nc(pushn(b,p,12),'Wireless order rejected');l.setWorkingEnabled(true);l.serverTick()
    nc(s.jobs.get(0).remaining===12 && !s.jobs.get(0).active(),'Unfunded wireless consumed material')
    wireless.available=new (N('java.math.BigInteger'))('1000000000000');l.serverTick()
    var j=s.jobs.get(0),total=j.energyTotal
    nc(j.active() && j.nativeWireless && j.duration===20,'Native wireless mode/timing lost')
    nc(j.elapsed===1 && String(wireless.paid)===String(total.divide(new (N('java.math.BigInteger'))('20'))),'Wireless first payment incorrect')
    var saved=j.save();s.jobs.set(0,N('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(saved));j=s.jobs.get(0)
    nc(j.save().equals(saved),'Wireless NBT round-trip changed')
    wireless.online=false;var paid=String(wireless.paid),elapsed=j.elapsed
    for(var k=0;k<10;k++)l.serverTick()
    nc(j.elapsed===elapsed && String(wireless.paid)===paid,'Offline wireless advanced')
    wireless.online=true;for(var k=0;k<20;k++)l.serverTick()
    nc(s.jobs.isEmpty() && String(wireless.paid)===String(total),'Wireless unpaid completion or duplicate charge')
    nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:heart_of_the_sea')))===12,'Wireless outputs incorrect')
   }else{
    nc(pushn(b,p,12),'Restricted recipe order rejected');var j=s.jobs.get(0)
    if(name==='gtceu:advanced_vacuum_drying_furnace')j.recipe.data.putInt('ebf_temp',999999)
    else{
     var research=new (N('com.gregtechceu.gtceu.api.recipe.ResearchData'))()
     research.add(new (N('com.gregtechceu.gtceu.api.recipe.ResearchData$ResearchEntry'))('gtl_enhancedcore:unavailable_research',Item.of('minecraft:paper')))
     j.recipe.conditions.add(new (N('com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition'))(research))
    }
    m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());var before=m.getEnergyContainer().getEnergyStored()
    l.setWorkingEnabled(true);for(var k=0;k<5;k++)l.serverTick()
    nc(j.remaining===12 && !j.active() && j.completion.isEmpty(),'Temperature/research bypass '+name)
    nc(m.getEnergyContainer().getEnergyStored()===before,'Rejected recipe charged EU '+name)
    if(name==='gtceu:suprachronal_assembly_line'){
     l.setUseMultipleRecipes(true);nc(Scope.batching(m),'Mutable mode not recognized')
     l.serverTick();nc(j.remaining===12 && !j.active(),'Mutable batching bypassed research')
    }
    Cancel.cancel(b,-1);nc(s.jobs.isEmpty(),'Restricted order refund stuck '+name)
    nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:nether_star')))===12,'Restricted order refund incorrect')
    Cancel.resume(b)
    if(name==='gtceu:suprachronal_assembly_line'){
     nc(pushn(b,p,12),'Mutable batch dispatch rejected');l.serverTick()
     nc(s.jobs.get(0).active() && s.jobs.get(0).duration>=20,'Mutable native batch timing lost')
     for(var k=0;k<2000 && !s.jobs.isEmpty();k++){m.getEnergyContainer().addEnergy(m.getEnergyContainer().getEnergyCapacity());l.serverTick()}
     nc(s.jobs.isEmpty(),'Mutable batch stalled')
     nc(Number(b.getGrid().getStorageService().getInventory().getAvailableStacks().get(nk('minecraft:heart_of_the_sea')))===12,'Mutable batch output mismatch')
    }
   }
   console.info('[NATIVE_IV] SAFETY_PASS '+name)
  }
  console.info('[NATIVE_IV] COMPLETE safety checks='+nativeChecks);nativeReady=false
 }catch(error){nativeReady=false;console.error('[NATIVE_IV] FAIL '+error);console.error(error.stack)}
})
