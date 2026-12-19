// priority: -100001
// Real Forge / AE grid, formed transfinite CPU and IV controller. Fixture only.
var ready=false,ticks=0,world=null,machine=null,buffer=null,host=null,port=null,plain=null
var calculation=null,phase='setup',since=0,cpu=null,pattern=null,saved=null,job=null,checkpoint=null
var requester=null,requesterLink=null,requesterReceived=0
function C(n){return Java.loadClass(n)}
function check(ok,msg){if(!ok)throw new Error(msg)}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function block(id){var r=C('net.minecraftforge.registries.ForgeRegistries').BLOCKS,b=r.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id));check(String(r.getKey(b))===id,'Missing block '+id);return b.defaultBlockState()}
function stock(k){return Number(buffer.getGrid().getStorageService().getInventory().extract(k,9007199254740991,C('appeng.api.config.Actionable').SIMULATE,source()))}
function source(){return C('appeng.api.networking.security.IActionSource').ofMachine(buffer)}
function add(k,n){var a=buffer.getGrid().getStorageService().getInventory().insert(k,n,C('appeng.api.config.Actionable').MODULATE,source());check(Number(a)===n,'ME input rejected '+a+'/'+n)}
function take(k,n){var a=buffer.getGrid().getStorageService().getInventory().extract(k,n,C('appeng.api.config.Actionable').MODULATE,source());check(Number(a)===n,'ME extraction failed '+a+'/'+n)}
function stage(name){phase=name;since=ticks;console.info('[IV_RUNTIME] stage='+name)}
function begin(n){calculation=buffer.getGrid().getCraftingService().beginCraftingCalculation(world,()=>source(),key('minecraft:iron_block'),n,C('appeng.api.networking.crafting.CalculationStrategy').REPORT_MISSING_ITEMS)}
function push(n){var holders=[],Counter=C('appeng.api.stacks.KeyCounter');pattern.getInputs().forEach(i=>{var c=new Counter();c.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*n);holders.push(c)});return buffer.pushPattern(pattern,holders)}
function collectCpu(){var a=[];host.forEachActiveCpu(c=>{if(c.isBusy())a.push(c)});check(a.length===1,'Expected one CPU, got '+a.length);return a[0]}
ServerEvents.loaded(event=>{
 try{
  var engine=C('org.gtlcore.gtlcore.config.ConfigHolder').INSTANCE.ae2CraftingEngine
  check(String(engine.name())==='LEGACY','Fixture requires LEGACY crafting engine, actual='+engine)
  console.info('[IV_RUNTIME] engine='+engine+' coverage=legacy_transfinite_only graph_cpu=NOT_RUN')
  world=event.server.overworld();var Pos=C('net.minecraft.core.BlockPos'),Meta=C('com.gregtechceu.gtceu.api.machine.MetaMachine'),r=C('net.minecraftforge.registries.ForgeRegistries').BLOCKS
  for(var x=-1;x<7;x++)for(var z=-1;z<4;z++)world.setChunkForced(x,z,true)
  var initial=new Pos(48,80,0);world.setBlock(initial,block('gtceu:transfinite_computation_array'),3)
  var defHost=Meta.getMachine(world,initial).getDefinition();world.setBlock(initial,block('minecraft:air'),3)
  ;[C('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines').getPlasmaMachineTool(),defHost].forEach((def,index)=>{
   var shape=def.getMatchingShapes().get(0).getBlocks()
   for(var x=0;x<shape.length;x++)for(var y=0;y<shape[x].length;y++)for(var z=0;z<shape[x][y].length;z++){
    var info=shape[x][y][z],s=info===null?block('minecraft:air'):info.getBlockState(),id=String(r.getKey(s.getBlock()))
    if(index===0 && id.includes('energy_input_hatch'))s=block('gtceu:iv_energy_input_hatch')
    if(index===0 && id.includes('parallel_hatch'))s=block('gtceu:luv_parallel_hatch')
    var p=new Pos(index*48+x,80+y,z);world.setBlock(p,s,3);var m=Meta.getMachine(world,p)
    if(id===String(def.getId())){if(index===0)machine=m;else host=m}
    if(id==='gtladditions:me_super_pattern_buffer')buffer=m
    if(m!==null && String(m.getClass().getName()).includes('MECraftingCPUInterface'))port=m
   }
  })
  var pp=new Pos(90,80,0);world.setBlock(pp,block('gtladditions:me_super_pattern_buffer'),3);plain=Meta.getMachine(world,pp)
  check(machine!==null && buffer!==null && host!==null && port!==null,'Fixture missing controller or hatch');ready=true
 }catch(e){console.error('[IV_RUNTIME] FAIL setup '+e);console.error(e.stack)}
})
ServerEvents.tick(event=>{
 if(!ready)return;ticks++
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Cancel=C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation'),State=C('com.gtl.enhancedcore.common.recipe.iv.IvBufferState')
  var state=Iv.state(buffer),logic=machine.getRecipeLogic(),iron=key('minecraft:iron_ingot'),out=key('minecraft:iron_block'),Tag=C('net.minecraft.nbt.CompoundTag')
  if(ticks===100){
   check(machine.isFormed() && host.isFormed(),'Structures not formed IV='+machine.isFormed()+' CPU='+host.isFormed());check(Iv.bind(buffer,machine),'IV bind failed')
   logic.setWorkingEnabled(false)
   world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3)
   var d=buffer.getPos().offset(1,0,-1);world.setBlock(d,block('ae2:drive'),3)
   for(var i=0;i<10;i++)world.getBlockEntity(d).getInternalInventory().setItemDirect(i,Item.of('ae2:item_storage_cell_256k'))
   C('appeng.api.networking.GridHelper').createConnection(buffer.getMainNode().getNode(),port.getMainNode().getNode())
  }
  if(ticks===160){
   check(host.isOperational(),'Transfinite host not operational');check(host.getGrid().equals(buffer.getGrid()),'CPU and IV buffer on different grids')
   var GS=C('appeng.api.stacks.GenericStack'),p=C('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern([new GS(iron,9)],[new GS(out,1)])
   C('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(p,C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').COMPRESSOR_RECIPES.registryName)
   buffer.getTerminalPatternInventory().setItemDirect(0,p);pattern=buffer.iv$realPattern(0,p)
   var Panel=C('com.gregtechceu.gtceu.api.gui.fancy.ConfiguratorPanel'),dedicated=new Panel(0,0),ordinary=new Panel(0,0)
   buffer.attachConfigurators(dedicated);plain.attachConfigurators(ordinary)
   check(dedicated.getTabs().size()===ordinary.getTabs().size()+1,'Dedicated task tab scope wrong')
   check(buffer.iv$isDedicatedDisplay(),'Dedicated UI mode not synchronized')
   check(buffer.getFieldHolder().getSyncedFieldIndex('iv$dedicatedDisplay').isDestSync(),'Dedicated UI flag absent from LDLib sync table')
   check(new (C('com.gtl.enhancedcore.common.recipe.iv.IvBufferConfigurator'))(buffer).createConfigurator()!==null,'Cache panel construction failed')
   stage('calculate_full');add(iron,90000);begin(10000)
  }
  if(phase==='calculate_full' && calculation.isDone()){
   var plan=calculation.get();check(!plan.simulation(),'Full plan missing inputs')
   add(out,10000);check(host.submitJob(buffer.getGrid(),plan,source(),null).successful(),'Submit failed');cpu=collectCpu();stage('wait_dispatch')
  }
  if(phase==='wait_dispatch' && state.jobs.size()===1){
   job=state.jobs.get(0);check(Number(job.totalOperations)===10000 && Number(job.inventory.get(iron))===90000,'Smart whole-order dispatch changed')
   stage('paused_stock')
  }
  if(phase==='paused_stock' && ticks-since>=80){
   check(cpu.isBusy() && cpu.getCraftingLogic().getWaitingFor(out)===10000,'Existing products prematurely finished paused IV order')
   check(stock(out)===10000 && job.completedOperations===0,'Paused order produced or consumed stock')
   saved=new Tag();cpu.getCraftingLogic().writeToNbt(saved);check(saved.getBoolean('gtlEnhancedcoreIvAwaitProduction'),'CPU scope not persisted')
   // Control: fix3 also waits for real production when this local scope flag is absent.
   var control=saved.copy();control.remove('gtlEnhancedcoreIvAwaitProduction')
   cpu.getCraftingLogic().readFromNbt(control)
   cpu.getCraftingLogic().tickCraftingLogic(buffer.getGrid().getEnergyService(),buffer.getGrid().getCraftingService())
   check(cpu.isBusy() && Number(cpu.getCraftingLogic().getWaitingFor(out))===10000
      && job.completedOperations===0 && stock(out)===10000,'Unscoped fix3 CPU consumed stock or prematurely finished')
   console.info('[IV_RUNTIME] fix3_scoped_and_unscoped_paused_cpu_waits_for_production=OK')
   cpu.getCraftingLogic().readFromNbt(saved);check(cpu.isBusy(),'CPU reload lost order')
   logic.setWorkingEnabled(true);stage('running_full')
  }
  if(phase==='running_full'){
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity())
   if(job.deliveredOperations>0 && job.deliveredOperations<10000){
    check(cpu.isBusy(),'Partial batch finished CPU early')
    check(Number(cpu.getCraftingLogic().getWaitingFor(out))===10000-Number(job.deliveredOperations),'CPU credited same product twice or lost waiting index')
    check(Number(cpu.getCraftingLogic().getStored(out))===Number(job.deliveredOperations),'CPU did not retain actual partial outputs')
   }
   if(state.jobs.isEmpty() && cpu.getCraftingLogic().getStored(out)===0){
    check(!cpu.isBusy() && stock(out)===20000 && stock(iron)===0,'Exact full delivery failed: busy='+cpu.isBusy()+' output='+stock(out)+' iron='+stock(iron)+' stored='+cpu.getCraftingLogic().getStored(out))
    console.info('[IV_RUNTIME] transfinite_full_smart_dispatch_stock_guard_partial_batches_exact_output=OK')
    take(out,20000);logic.setWorkingEnabled(false);begin(1000);stage('calculate_missing')
   }
  }
  if(phase==='calculate_missing' && calculation.isDone()){
   var plan=calculation.get();check(plan.simulation() && plan.missingItems().get(iron)===9000,'Missing plan did not retain material deficit')
   var missing=new (C('org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.MissingCraftingPlan'))(plan)
   check(host.submitJob(buffer.getGrid(),missing,source(),null).successful(),'Missing job submit failed');cpu=collectCpu();add(out,1000);stage('missing_wait')
  }
  if(phase==='missing_wait' && ticks-since>=80){
   check(cpu.isBusy() && state.jobs.isEmpty() && stock(out)===1000,'Missing-input order incorrectly finished or dispatched')
   add(iron,4500);stage('half_supplied')
  }
  if(phase==='half_supplied' && ticks-since>=40){
   check(cpu.isBusy() && state.jobs.isEmpty(),'Half materials created complete machine order')
   add(iron,4500);stage('missing_dispatched')
  }
  if(phase==='missing_dispatched' && state.jobs.size()===1){
   check(Number(state.jobs.get(0).inventory.get(iron))===9000,'Replenished materials not retained')
   console.info('[IV_RUNTIME] transfinite_missing_partial_supply_full_supply=OK')
   cpu.cancelJob();Cancel.cancel(buffer,-1)
   check(state.jobs.isEmpty() && stock(iron)===9000 && stock(out)===1000,'Queued cancellation lost or duplicated stock')
   Cancel.cancel(buffer,-1);check(stock(iron)===9000,'Repeated cancel duplicated refund');check(!state.accepting && !push(1),'Cancelled buffer kept accepting')
   Cancel.resume(buffer);take(iron,9000);take(out,1000)
   check(push(10000),'Active cancellation fixture dispatch failed');job=state.jobs.get(0);logic.setWorkingEnabled(true)
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());logic.serverTick();logic.setWorkingEnabled(false)
   check(job.parallel>0 && job.remaining>0,'No partially started order to cancel')
   checkpoint={active:Number(job.parallel),refund:Number(job.remaining)*9}
   // Disconnect storage, persist outstanding refunds, then restore storage and finish only consumed work.
   var drive=world.getBlockEntity(buffer.getPos().offset(1,0,-1)).getInternalInventory();for(var i=0;i<10;i++)drive.setItemDirect(i,Item.of('minecraft:air'))
   stage('cancel_offline')
  }
  if(phase==='cancel_offline' && ticks-since>=12){
   Cancel.cancel(buffer,-1);check(Number(job.refunds.get(iron))===checkpoint.refund,'Blocked refund not cached')
   var s=state.save(),r=new State();r.load(s);check(r.healthy() && r.save().equals(s),'Cancelled task NBT roundtrip failed')
   state.load(s);job=state.jobs.get(0);check(!state.accepting,'Paused admission lost on reload')
   var drive=world.getBlockEntity(buffer.getPos().offset(1,0,-1)).getInternalInventory();drive.setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
   logic.setWorkingEnabled(true);stage('drain_cancelled')
  }
  if(phase==='drain_cancelled'){
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());Cancel.returnStock(buffer)
   if(state.jobs.isEmpty()){
    check(stock(iron)===checkpoint.refund && stock(out)===checkpoint.active,'Active cancel refund/output conservation failed')
    check(Number(job.cancelledOperations)+Number(job.deliveredOperations)===10000,'Cancelled operation ledger not conserved')
    stage('idle_verify')
   }
  }
  if(phase==='idle_verify' && ticks-since>=80){
   check(stock(iron)===checkpoint.refund && stock(out)===checkpoint.active && state.jobs.isEmpty(),'Cancellation generated output after drain')
   check(!Iv.isolated(plain) && Iv.state(plain).accepting,'Ordinary buffer changed')
   console.info('[IV_RUNTIME] cancellation_refund_restart_admission_scope=OK')
   take(iron,checkpoint.refund);take(out,checkpoint.active);Cancel.resume(buffer);add(iron,900);begin(100);stage('requester_calculation')
  }
  if(phase==='requester_calculation' && calculation.isDone()){
   requester=new JavaAdapter(C('appeng.api.networking.crafting.ICraftingRequester'),{
    getActionableNode:function(){return buffer.getMainNode().getNode()},
    getRequestedJobs:function(){return requesterLink===null?C('com.google.common.collect.ImmutableSet').of():C('com.google.common.collect.ImmutableSet').of(requesterLink)},
    insertCraftedItems:function(link,k,amount,mode){var n=Math.min(7,Number(amount));if(mode===C('appeng.api.config.Actionable').MODULATE)requesterReceived+=n;return n},
    jobStateChange:function(link){}
   })
   var result=host.submitJob(buffer.getGrid(),calculation.get(),source(),requester);check(result.successful(),'Requester submission failed')
   requesterLink=result.link();cpu=collectCpu();stage('requester_running')
  }
  if(phase==='requester_running'){
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity())
   if(!cpu.isBusy() && cpu.getCraftingLogic().getStored(out)===0 && state.jobs.isEmpty()){
    check(requesterReceived===7 && stock(out)===93,'Partial requester output lost/duplicated: received='+requesterReceived+' stored='+stock(out))
    check(stock(iron)===0,'Requester materials not consumed exactly')
    console.info('[IV_RUNTIME] COMPLETE transfinite_and_cancellation_refund_restart_admission_scope_requester_overflow');ready=false
   }
  }
  if(ticks>5000)throw new Error('Stage timed out '+phase)
 }catch(e){console.error('[IV_RUNTIME] FAIL tick='+ticks+' stage='+phase+' '+e);console.error(e.stack);ready=false}
})
