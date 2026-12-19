// priority: -100001
// Isolated Forge: existing 2.6.3 matcher with only the generic seed oil recipe.
var ready=false,ticks=0,machine=null,buffer=null,world=null,checks=0;
function C(n){return Java.loadClass(n)}
function check(ok,m){checks++;if(!ok)throw new Error(m)}
function block(id){return C('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function fluidKey(id){return C('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](C('net.minecraftforge.registries.ForgeRegistries').FLUIDS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)))}
function gs(k,n){return new (C('appeng.api.stacks.GenericStack'))(k,n)}
function pattern(slot,inputs,outputs,type){var p=C('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(inputs,outputs);C('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(p,type.registryName);buffer.getTerminalPatternInventory().setItemDirect(slot,p);return buffer.iv$realPattern(slot,p)}
function push(p,n){var holders=[];p.getInputs().forEach(i=>{var h=new (C('appeng.api.stacks.KeyCounter'))();h.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*n);holders.push(h)});return buffer.pushPattern(p,holders)}
function step(n){for(var i=0;i<n;i++){machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());machine.getRecipeLogic().serverTick()}}
function stock(k){return Number(buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(k))}
function find(id,type){var r=null;world.getRecipeManager().getAllRecipesFor(type).forEach(x=>{if(String(x.id)===id)r=x});check(r!==null,'Missing recipe '+id);return r}
function clearOrders(){C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(buffer,-1);check(C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers').state(buffer).jobs.isEmpty(),'Cancel not drained');C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').resume(buffer)}
ServerEvents.loaded(event=>{
 try{
  world=event.server.overworld();
  for(var x=-1;x<3;x++)for(var z=-1;z<3;z++)world.setChunkForced(x,z,true);
  var def=C('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines').getHadronRefinery();
  var shape=def.getMatchingShapes().get(0).getBlocks(),Pos=C('net.minecraft.core.BlockPos'),Meta=C('com.gregtechceu.gtceu.api.machine.MetaMachine'),registry=C('net.minecraftforge.registries.ForgeRegistries').BLOCKS;
  for(var x=0;x<shape.length;x++)for(var y=0;y<shape[x].length;y++)for(var z=0;z<shape[x][y].length;z++){
   var info=shape[x][y][z],state=info===null?block('minecraft:air'):info.getBlockState(),id=String(registry.getKey(state.getBlock()));
   if(id.includes('energy_input_hatch'))state=block('gtceu:uhv_energy_input_hatch');
   if(id.includes('parallel_hatch'))state=block('gtceu:luv_parallel_hatch');
   var pos=new Pos(x,80+y,z);world.setBlock(pos,state,3);
   if(id===String(def.getId()))machine=Meta.getMachine(world,pos);
   if(id==='gtladditions:me_super_pattern_buffer')buffer=Meta.getMachine(world,pos);
  }
  check(machine!==null && buffer!==null,'Fixture controller/buffer missing');ready=true;
 }catch(error){console.error('[IV_RUNTIME] FAIL setup '+error);ready=false}
});
ServerEvents.tick(event=>{
 if(!ready)return;ticks++;
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Inputs=C('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs'),state=Iv.state(buffer),logic=machine.getRecipeLogic(),type=C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').EXTRACTOR_RECIPES;
  if(ticks===80){
   check(machine.isFormed() && Iv.bind(buffer,machine),'Hadron structure not formed');logic.setWorkingEnabled(false);machine.setLimitedDuration(5);
   world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3);
   var d=buffer.getPos().offset(1,0,-1);world.setBlock(d,block('ae2:drive'),3);
   world.getBlockEntity(d).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'));
   world.getBlockEntity(d).getInternalInventory().setItemDirect(1,Item.of('ae2:fluid_storage_cell_256k'));
  }
  if(ticks!==120)return;
  check(buffer.getMainNode().isActive(),'ME node inactive');
  var recipes=[];world.getRecipeManager().getAllRecipesFor(type).forEach(r=>{if(String(r.id).includes('/seed_oil_from_'))recipes.push(String(r.id))});
  check(recipes.length===1 && recipes[0]==='gtceu:extractor/seed_oil_from_tag_seeds','Specific seed recipes still loaded: '+recipes);
  var oil=fluidKey('gtceu:seed_oil'),seeds=key('minecraft:pumpkin_seeds'),generic=find(recipes[0],type);
  check(Number(Inputs.outputs(generic.outputs).get(oil))===10,'Generic yield changed');
  ['pumpkin','melon','beetroot','wheat'].forEach(n=>{
   var p=pattern(0,[gs(key('minecraft:'+n+'_seeds'),1)],[gs(oil,10)],type);
   check(push(p,7),'Seed excluded from generic recipe: '+n+' '+state.message);
   var job=state.jobs.get(0);check(String(job.recipe.id)===recipes[0] && Number(job.totalOperations)===7,'Wrong selected recipe/count');clearOrders();
  });
  var unsupported=pattern(0,[gs(key('minecraft:torchflower_seeds'),1)],[gs(oil,10)],type);
  check(!push(unsupported,1) && state.jobs.isEmpty(),'Torchflower unexpectedly belongs to the current generic seed tag');
  // Edited promises still use the sole real recipe without adding a new tie-break.
  [1,6,99].forEach(n=>{var p=pattern(0,[gs(seeds,1)],[gs(oil,n)],type);check(push(p,7),'Edited output rejected '+n);check(Number(state.jobs.get(0).totalOperations)===7,'Promise changed processing count');clearOrders()});
  var before=stock(oil),p=pattern(0,[gs(seeds,1)],[gs(oil,10)],type);
  check(push(p,100000),'Whole order rejected');var job=state.jobs.get(0);
  check(Number(job.totalOperations)===100000 && Number(job.inventory.get(seeds))===100000,'Smart dispatch lost raw inputs');
  logic.setWorkingEnabled(true);step(1);logic.setWorkingEnabled(false);check(job.active() && Number(job.remaining)>0,'Order bypassed parallel budget');
  logic.setWorkingEnabled(true);step(400);logic.setWorkingEnabled(false);
  check(state.jobs.isEmpty() && Number(job.completedOperations)===100000,'Finite job did not retire');check(stock(oil)-before===1000000,'Wrong generic seed yield');
  logic.setWorkingEnabled(true);step(60);logic.setWorkingEnabled(false);check(stock(oil)-before===1000000,'Extra oil after completion');
  before=stock(oil);var inputBefore=stock(seeds);check(push(p,10000),'Cancel order rejected');job=state.jobs.get(0);
  logic.setWorkingEnabled(true);step(1);logic.setWorkingEnabled(false);var refund=Number(job.remaining),completion=Number(job.completion.get(oil));
  C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(buffer,-1);logic.setWorkingEnabled(true);step(60);logic.setWorkingEnabled(false);
  check(state.jobs.isEmpty() && stock(seeds)-inputBefore===refund && stock(oil)-before===completion,'Cancellation duplicated/refunded consumed batch');
  console.info('[IV_RUNTIME] COMPLETE generic_seed_only_4_seeds_torchflower_excluded_edited_output_1000000mB_finite_cancel checks='+checks);ready=false;
 }catch(e){console.error('[IV_RUNTIME] FAIL generic tick='+ticks+' '+e);console.error(e.stack);ready=false}
});
