// priority: -100001
// Isolated Forge only: real dispatch, shared catalyst matching, production and cancellation.
var ready=false,ticks=0,machine=null,buffer=null,world=null,checkpoint=null;
function C(n){return Java.loadClass(n)}
function check(ok,m){if(!ok)throw new Error(m)}
function block(id){return C('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function map(){return new (C('java.util.LinkedHashMap'))()}
function put(m,k,n){C('fixture.IvUxFixture').put(m,k,n)}
function water(){return C('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](C('net.minecraft.world.level.material.Fluids').WATER)}
function shared(on){buffer.getSharedCatalystInventory().setStackInSlot(0,on?Item.of('minecraft:diamond'):Item.empty);buffer.getSharedCatalystInventory().setStackInSlot(1,on?Item.of('minecraft:diamond'):Item.empty);for(var i=0;i<2;i++)buffer.getSharedCatalystTank().setFluidInTank(i,Fluid.of('minecraft:water',on?1000:0))}
function pattern(slot){var GS=C('appeng.api.stacks.GenericStack'),p=C('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern([new GS(key('minecraft:iron_ingot'),1)],[new GS(key('minecraft:nether_star'),1)]);C('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(p,C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').COMPRESSOR_RECIPES.registryName);buffer.getTerminalPatternInventory().setItemDirect(slot,p);return buffer.iv$realPattern(slot,p)}
function push(p,n){var groups=[];p.getInputs().forEach(i=>{var k=new (C('appeng.api.stacks.KeyCounter'))();k.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*n);groups.push(k)});return buffer.pushPattern(p,groups)}
function step(n){for(var i=0;i<n;i++){machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());machine.getRecipeLogic().serverTick()}}
function count(id){return Number(buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(key(id)))}
function recipe(id){var found=null,suffix=id.split(':')[1];world.getRecipeManager().getAllRecipesFor(C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').COMPRESSOR_RECIPES).forEach(r=>{if(String(r.id).endsWith('/'+suffix) || String(r.id)===id)found=r});check(found!==null,'Missing fixture recipe '+id);return found}
ServerEvents.recipes(e=>{
 e.recipes.gtceu.compressor('gtl_enhancedcore:iv_shared_fixture').itemInputs('minecraft:iron_ingot').notConsumable('2x minecraft:diamond').notConsumableFluid('minecraft:water 2000').itemOutputs('minecraft:nether_star').duration(100).EUt(8);
 e.recipes.gtceu.compressor('gtl_enhancedcore:iv_consumed_fixture').itemInputs('minecraft:diamond').inputFluids('minecraft:water 1000').itemOutputs('minecraft:gold_nugget').duration(100).EUt(8);
});
ServerEvents.loaded(event=>{
 try{
  world=event.server.overworld();var saved=JsonIO.read('kubejs/iv_shared_checkpoint.json');if(saved!==null){var P=C('net.minecraft.core.BlockPos'),M=C('com.gregtechceu.gtceu.api.machine.MetaMachine');world.setChunkForced(0,0,true);machine=M.getMachine(world,new P(saved.mx,saved.my,saved.mz));buffer=M.getMachine(world,new P(saved.bx,saved.by,saved.bz));checkpoint=saved;ready=true;return;}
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
 if(!ready)return;ticks++;
 try{
 var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Inputs=C('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs'),Cancel=C('com.gtl.enhancedcore.common.recipe.iv.IvCancellation'),state=Iv.state(buffer),logic=machine.getRecipeLogic();
 if(ticks===80){
  check(machine.isFormed() && Iv.bind(buffer,machine),'Structure not formed');logic.setWorkingEnabled(false);machine.setLimitedDuration(10);
  if(checkpoint===null){world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3);var dp=buffer.getPos().offset(1,0,-1);world.setBlock(dp,block('ae2:drive'),3);world.getBlockEntity(dp).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))}
 }
 if(ticks!==120)return;
 check(buffer.getMainNode().isActive(),'ME node inactive');
 if(checkpoint!==null){
  check(state.jobs.size()===1 && String(state.jobs.get(0).id)===checkpoint.task,'Task not restored');var job=state.jobs.get(0);
  check(job.virtual.isEmpty(),'Shared stock persisted as virtual');check(Number(Iv.sharedCatalysts(buffer).get(key('minecraft:diamond')))===2 && Number(Iv.sharedCatalysts(buffer).get(water()))===2000,'Shared catalysts not physically restored');
  shared(false);logic.setWorkingEnabled(true);step(25);check(job.completedOperations===0 && job.parallel===0,'Ghost catalyst after restart');
  shared(true);step(1);check(job.active(),'Restored physical catalysts did not resume');
  var spent=Number(job.parallel);Cancel.cancel(buffer,-1);step(30);check(state.jobs.isEmpty(),'Cancelled restored task not drained');
  check(count('minecraft:iron_ingot')-checkpoint.iron===10000-spent,'Wrong refund after restart');check(count('minecraft:nether_star')-checkpoint.output===spent,'Wrong output after restart');
  check(Number(Iv.sharedCatalysts(buffer).get(key('minecraft:diamond')))===2 && Number(Iv.sharedCatalysts(buffer).get(water()))===2000,'Cancellation lost catalyst');
  // Explicit Shift disposal still clears shared physical catalysts.
  var player=C('net.minecraftforge.common.util.FakePlayerFactory').getMinecraft(world);player.setShiftKeyDown(true);var ev=new (C('net.minecraftforge.event.level.BlockEvent$BreakEvent'))(world,buffer.getPos(),world.getBlockState(buffer.getPos()),player);C('com.gtl.enhancedcore.common.recipe.iv.IvTaskProtection').breaking(ev);
  check(!ev.isCanceled() && Iv.sharedCatalysts(buffer).isEmpty(),'Shift disposal left catalysts');
  console.info('[IV_RUNTIME] COMPLETE shared_catalysts_real_restart_no_ghosts_resume_exact_refund_shift_clear');ready=false;return;
 }
 var p=pattern(0);shared(false);check(!push(p,10000) && state.jobs.isEmpty(),'Missing catalyst dispatch accepted');shared(true);
 var supply=Iv.sharedCatalysts(buffer);check(Number(supply.get(key('minecraft:diamond')))===2 && Number(supply.get(water()))===2000,'Split catalyst slots not summed');
 var r=recipe('gtl_enhancedcore:iv_shared_fixture'),stock=map();put(stock,key('minecraft:iron_ingot'),256);
 check(Inputs['plan(com.gregtechceu.gtceu.api.recipe.GTRecipe,java.util.Map,java.util.Map,long)'](r,stock,Iv.virtual(buffer,0),256)!==null,'Read-only catalyst batch match failed');
 var scaled=C('com.gtladd.gtladditions.utils.RecipeCalculationHelper').INSTANCE.multipleRecipe(r,256);
 check(Inputs['plan(com.gregtechceu.gtceu.api.recipe.GTRecipe,java.util.Map,java.util.Map,long)'](scaled,stock,Iv.virtual(buffer,0),1)!==null,'Scaled catalyst batch match failed');
 check(Inputs['plan(com.gregtechceu.gtceu.api.recipe.GTRecipe,java.util.Map,java.util.Map,long)'](recipe('gtl_enhancedcore:iv_consumed_fixture'),map(),Iv.virtual(buffer,0),1)===null,'Shared stock paid consumable input');
 buffer.getSharedCatalystTank().setFluidInTank(1,Fluid.of('minecraft:water',999));check(Inputs['plan(com.gregtechceu.gtceu.api.recipe.GTRecipe,java.util.Map,java.util.Map,long)'](r,stock,Iv.virtual(buffer,0),1)===null,'Insufficient shared fluid accepted');shared(true);
 var slot=buffer.getInternalInventory()[0];slot.getConfiguredVirtualItems().add(key('minecraft:diamond'));check(String(Iv.virtual(buffer,0).get(key('minecraft:diamond')))==='9223372036854775807','Infinite token overflow');slot.getConfiguredVirtualItems().remove(key('minecraft:diamond'));
 var tagged=Item.of('minecraft:diamond',{iv_fixture:1});buffer.getSharedCatalystInventory().setStackInSlot(2,tagged);check(Iv.sharedCatalysts(buffer).containsKey(C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](tagged)),'Item NBT lost');buffer.getSharedCatalystInventory().setStackInSlot(2,Item.empty);
 var plainPos=buffer.getPos().offset(8,0,0);world.setBlock(plainPos,block('gtladditions:me_super_pattern_buffer'),3);var plain=C('com.gregtechceu.gtceu.api.machine.MetaMachine').getMachine(world,plainPos);plain.getSharedCatalystInventory().setStackInSlot(0,Item.of('minecraft:diamond'));check(Iv.sharedCatalysts(plain).isEmpty(),'Ordinary buffer entered dedicated helper');check(plain.getSharedCatalystInventory().getStackInSlot(0).getCount()===1,'Ordinary buffer inventory modified');
 check(push(p,10000),'First dispatch failed: '+state.message);check(push(pattern(1),10000),'Second dispatch failed: '+state.message);
 state.jobs.forEach(j=>check(j.virtual.isEmpty() && j.inventory.size()===1,'Shared catalysts captured by order'));
 logic.setWorkingEnabled(true);step(1);var used=0;state.jobs.forEach(j=>{check(j.active(),'Concurrent task did not start');used+=Number(j.parallel)});check(used<=machine.getMaxParallel()*machine.getThreadsForTier(),'Parallel changed');
 shared(false);step(25);check(count('minecraft:nether_star')===used,'In-flight batches failed or produced extra');state.jobs.forEach(j=>check(!j.active() && j.remaining>0,'New batch started without catalysts'));
 shared(true);step(1);var usedAgain=0;state.jobs.forEach(j=>{check(j.active(),'Replacement did not resume');usedAgain+=Number(j.parallel)});
 Cancel.cancel(buffer,-1);step(30);check(state.jobs.isEmpty(),'Cancelled tasks not drained');check(count('minecraft:iron_ingot')===20000-used-usedAgain,'Cancellation material conservation failed');check(count('minecraft:nether_star')===used+usedAgain,'Cancellation output conservation failed');check(count('minecraft:diamond')===0,'Shared catalyst refunded to AE');check(Number(Iv.sharedCatalysts(buffer).get(water()))===2000,'Shared fluid changed');
 console.info('[IV_RUNTIME] dispatch_two_orders_scaled_parallel_live_remove_resume_exact_cancel_plain_scope=OK');
 Cancel.resume(buffer);logic.setWorkingEnabled(false);check(push(p,10000),'Restart order failed');var held=state.jobs.get(0);check(held.virtual.isEmpty(),'Restart order contains catalyst snapshot');buffer.markDirty();machine.markDirty();
 JsonIO.write('kubejs/iv_shared_checkpoint.json',{mx:machine.getPos().getX(),my:machine.getPos().getY(),mz:machine.getPos().getZ(),bx:buffer.getPos().getX(),by:buffer.getPos().getY(),bz:buffer.getPos().getZ(),task:String(held.id),iron:count('minecraft:iron_ingot'),output:count('minecraft:nether_star')});
 console.info('[IV_RUNTIME] COMPLETE shared_catalysts_first_pass_checkpoint_ready');ready=false;
 }catch(e){console.error('[IV_RUNTIME] FAIL shared-regression tick='+ticks+' '+e);console.error(e.stack);ready=false}
});
