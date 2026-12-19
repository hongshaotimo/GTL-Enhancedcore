// priority: -100001
// Dedicated end-to-end reproduction of the user's 256-hatch, million-operation orders.
var energyPositions=[],oldPower=0,oldAmps=0,oldDuration=0,unpaid=null,completion=null,inv=null,job=null,phase="start",since=0,refund=0,active=0,total=null;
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
   if(id.includes('energy_input_hatch'))state=block('gtceu:iv_energy_input_hatch')
   if(id.includes('parallel_hatch'))state=block('gtceu:luv_parallel_hatch')
   var pos=new Pos(x,80+y,z);world.setBlock(pos,state,3);if(id.includes("energy_input_hatch"))energyPositions.push(pos)
   if(id===String(def.getId()))machine=Meta.getMachine(world,pos)
   if(id==='gtladditions:me_super_pattern_buffer')buffer=Meta.getMachine(world,pos)
  }
  check(machine!==null && buffer!==null,'Fixture controller/buffer missing');ready=true
 }catch(error){console.error('[IV_RUNTIME] FAIL setup '+error);ready=false}
})

function press(index){
 var ui=machine.createUIWidget(),button=ui.getWidgets().get(index)
 var buf=new (C('net.minecraft.network.FriendlyByteBuf'))(C('io.netty.buffer.Unpooled').buffer())
 buf.writeVarInt(0);buf.writeBoolean(false);buf.writeBoolean(false)
 button.handleClientAction(1,buf);buf.release()
}
ServerEvents.tick(event=>{
 if(!ready)return;ticks++
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),state=Iv.state(buffer),logic=machine.getRecipeLogic()
  if(ticks===80){
   check(machine.isFormed() && Iv.bind(buffer,machine),'Structure missing');logic.setWorkingEnabled(false);machine.setLimitedDuration(100)
   world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3)
   var d=buffer.getPos().offset(1,0,-1);world.setBlock(d,block('ae2:drive'),3);world.getBlockEntity(d).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
  }
  if(ticks===120){
   var pattern=putPattern(0,'minecraft:iron_ingot',9,'minecraft:iron_block',C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').COMPRESSOR_RECIPES,0)
   var holders=[];pattern.getInputs().forEach(input=>{var c=new (C('appeng.api.stacks.KeyCounter'))();c.add(input.getPossibleInputs()[0].what(),input.getMultiplier()*1000000);holders.push(c)})
   check(buffer.pushPattern(pattern,holders),'Dispatch rejected');job=state.jobs.get(0)
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity());logic.setWorkingEnabled(true);logic.serverTick();logic.setWorkingEnabled(false)
   check(job.active() && job.remaining>0,'Expected active unfinished order')
   oldPower=Number(logic.getInputPower());oldAmps=Number(logic.getInputAmperage());oldDuration=job.duration
   unpaid=String(job.energyLeft);total=String(job.energyTotal);completion=String(job.completion);inv=String(job.inventory)
   energyPositions.forEach(pos=>world.setBlock(pos,block('minecraft:air'),3));phase='broken';since=ticks
   console.info('[IV_RUNTIME] low_amp_started power='+oldPower+' amps='+oldAmps+' duration='+oldDuration+' unpaid='+unpaid)
  }
  if(phase==='broken' && ticks-since===20){
   check(!machine.isFormed(),'Did not invalidate after removing hatches')
   energyPositions.forEach(pos=>world.setBlock(pos,block('gtceu:iv_energy_input_hatch_16a'),3));phase='reform';since=ticks
  }
  if(phase==='reform' && machine.isFormed()){
   logic.serverTick()
   check(Number(logic.getInputPower())===oldPower*8 && Number(logic.getInputAmperage())===oldAmps*8,'16A replacement not reflected in power')
   check(job.duration<oldDuration,'In-flight duration not reduced '+job.duration+'/'+oldDuration)
   check(String(job.energyLeft)===unpaid && String(job.energyTotal)===total,'Reformation changed unpaid/total energy')
   check(String(job.completion)===completion && String(job.inventory)===inv,'Reformation changed inventory/output snapshot')
   var snapshot=state.save(),restored=new (C('com.gtl.enhancedcore.common.recipe.iv.IvBufferState'))();restored.load(snapshot)
   check(restored.healthy() && restored.save().equals(snapshot),'Retimed active job failed NBT roundtrip')
   console.info('[IV_RUNTIME] actual_hatch_replacement_reform_retime_energy_inventory_preserved=OK oldDuration='+oldDuration+' newDuration='+job.duration)
   refund=Number(job.inventory.get(key('minecraft:iron_ingot')));active=Number(job.parallel)
   press(1);check(job.cancelled && !state.accepting,'Machine button failed to cancel/pause admission')
   press(1);check(Number(job.cancelledOperations)+active===1000000,'Repeated button cancellation duplicated operations')
   logic.setWorkingEnabled(true);phase='drain';since=ticks
  }
  if(phase==='drain'){
   machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity())
   if(state.jobs.isEmpty()){phase='verify';since=ticks}
  }
  if(phase==='verify' && ticks-since>=40){
   var storage=buffer.getGrid().getStorageService().getInventory(),src=C('appeng.api.networking.security.IActionSource').ofMachine(buffer),mode=C('appeng.api.config.Actionable').SIMULATE
   check(Number(storage.extract(key('minecraft:iron_ingot'),9000000,mode,src))===refund,'Button refund incorrect')
   check(Number(storage.extract(key('minecraft:iron_block'),1000000,mode,src))===active,'Consumed active batch did not finish exactly once')
   press(2);check(state.accepting,'Machine resume button failed')
   console.info('[IV_RUNTIME] COMPLETE reformation_2A_to_16A_retime_real_button_refund_exact_current_batch_resume');ready=false
  }
  if(ticks>1200)throw new Error('Timed out phase='+phase+' error='+logic.getMessage())
 }catch(e){console.error('[IV_RUNTIME] FAIL reform '+e);console.error(e.stack);ready=false}
})
