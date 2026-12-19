// priority: -100001
// Dedicated end-to-end reproduction of the user's 256-hatch, million-operation orders.
var ui=null,clientUi=null,firstJob=null,plain=null,player=null,normalStock=0;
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

function packet(){return C('fixture.IvUxFixture').packet()}
function click(button){var b=packet();b.writeVarInt(0);b.writeBoolean(false);b.writeBoolean(false);button.handleClientAction(1,b);b.release()}
function initial(server,client){var b=packet();server.writeInitialData(b);client.readInitialData(b);b.release()}
function push(){var p=putPattern(0,'minecraft:iron_ingot',9,'minecraft:iron_block',C('com.gregtechceu.gtceu.common.data.GTRecipeTypes').COMPRESSOR_RECIPES,0),groups=[];p.getInputs().forEach(i=>{var c=new (C('appeng.api.stacks.KeyCounter'))();c.add(i.getPossibleInputs()[0].what(),i.getMultiplier()*100);groups.push(c)});check(buffer.pushPattern(p,groups),'Push rejected')}
function breakEvent(shift){player.setShiftKeyDown(shift);return new (C('net.minecraftforge.event.level.BlockEvent$BreakEvent'))(world,buffer.getPos(),world.getBlockState(buffer.getPos()),player)}
ServerEvents.tick(event=>{
 if(!ready)return;ticks++
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),state=Iv.state(buffer),logic=machine.getRecipeLogic(),Protect=C('com.gtl.enhancedcore.common.recipe.iv.IvTaskProtection')
  if(ticks===80){
   check(machine.isFormed() && Iv.bind(buffer,machine),'Fixture not formed');logic.setWorkingEnabled(false)
   world.setBlock(buffer.getPos().offset(0,0,-1),block('ae2:creative_energy_cell'),3)
   var d=buffer.getPos().offset(1,0,-1);world.setBlock(d,block('ae2:drive'),3);world.getBlockEntity(d).getInternalInventory().setItemDirect(0,Item.of('ae2:item_storage_cell_256k'))
   player=C('net.minecraftforge.common.util.FakePlayerFactory').getMinecraft(world)
  }
  if(ticks===120){
   ui=machine.createUIWidget();clientUi=machine.createUIWidget();var cancel=ui.widgets.get(1),toggle=ui.widgets.get(2)
   initial(cancel,clientUi.widgets.get(1));initial(toggle,clientUi.widgets.get(2))
   check(!cancel.isVisible() && !clientUi.widgets.get(1).isVisible() && cancel.isActive(),'Empty cancel must hide but continue polling')
   check(toggle.isAcceptingShown() && clientUi.widgets.get(2).isAcceptingShown(),'Initial switch state incorrect')
   click(toggle);check(!state.accepting && !toggle.isAcceptingShown(),'Toggle OFF did not change state/appearance')
   click(toggle);check(state.accepting && toggle.isAcceptingShown(),'Toggle ON did not change state/appearance')
   push();ui.detectAndSendChanges();check(cancel.isVisible(),'Hidden cancel did not appear when order arrived')
   firstJob=state.jobs.get(0);click(cancel);ui.detectAndSendChanges()
   check(state.jobs.isEmpty() && !state.accepting && !cancel.isVisible() && !toggle.isAcceptingShown(),'Cancel did not refund, hide and switch OFF')
   var stock=buffer.getGrid().getStorageService().getInventory().extract(key('minecraft:iron_ingot'),900,C('appeng.api.config.Actionable').SIMULATE,C('appeng.api.networking.security.IActionSource').ofMachine(buffer));check(Number(stock)===900,'Wrong refund')
   click(toggle);push();ui.detectAndSendChanges();check(cancel.isVisible(),'Cancel did not reappear for next order')
   var no=breakEvent(false);Protect.breaking(no);check(no.isCanceled() && state.jobs.size()===1,'Normal break not protected')
   var blocked=breakEvent(true);blocked.setCanceled(true);Protect.breaking(blocked);check(state.jobs.size()===1,'Already cancelled break deleted stock')
   // Seed ordinary per-slot and shared physical stock as well as task output/refund buffers.
   buffer.getInternalInventory()[0].getItemInventory().put(key('minecraft:gold_ingot'),123)
   buffer.getBuffer().put(key('minecraft:diamond'),5)
   buffer.getSharedCatalystInventory().setStackInSlot(0,Item.of('minecraft:gold_ingot',4))
   buffer.getSharedCatalystTank().setFluidInTank(0,Fluid.of('minecraft:water',1000))
   var activeJob=state.jobs.get(0);C('fixture.IvUxFixture').put(activeJob.pending,key('minecraft:diamond'),2);C('fixture.IvUxFixture').put(activeJob.refunds,key('minecraft:gold_ingot'),7)
   var yes=breakEvent(true);Protect.breaking(yes)
   check(!yes.isCanceled() && state.jobs.isEmpty() && state.healthy() && !state.accepting,'Shift break did not discard tasks')
   check(buffer.getBuffer().isEmpty() && !buffer.getInternalInventory()[0].iv$hasStock(),'Legacy stock survived forced break')
   check(buffer.getSharedCatalystInventory().getStackInSlot(0).isEmpty() && buffer.getSharedCatalystTank().getFluidInTank(0).isEmpty(),'Shared raw materials survived forced break')
   var tag=new (C('net.minecraft.nbt.CompoundTag'))();buffer.saveCustomPersistedData(tag,true)
   check(tag.getCompound(Iv.SAVE_KEY).getList('jobs',10).isEmpty(),'Drop NBT contains discarded task')
   var pos=buffer.getPos().offset(8,0,0);world.setBlock(pos,block('gtladditions:me_super_pattern_buffer'),3);plain=C('com.gregtechceu.gtceu.api.machine.MetaMachine').getMachine(world,pos)
   plain.getBuffer().put(key('minecraft:diamond'),13)
   var ordinary=new (C('net.minecraftforge.event.level.BlockEvent$BreakEvent'))(world,pos,world.getBlockState(pos),player);Protect.breaking(ordinary)
   check(!ordinary.isCanceled() && Number(plain.getBuffer().getLong(key('minecraft:diamond')))===13,'Ordinary buffer behavior changed')
   // Unreadable saved task data can also be explicitly discarded.
   var corrupt=new (C('net.minecraft.nbt.CompoundTag'))();corrupt.putInt('version',999);state.load(corrupt);check(!state.healthy(),'Corruption fixture not quarantined')
   Protect.breaking(breakEvent(true));check(state.healthy() && state.jobs.isEmpty(),'Shift break cannot clear quarantined jobs')
   normalStock=900
   console.info('[IV_RUNTIME] button_initial_sync_live_hide_reappear_toggle_cancel_refund_and_shift_discard_scope=OK')
  }
  if(ticks>120 && ticks<160 && normalStock===900){logic.setWorkingEnabled(true);machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity())}
  if(ticks===160){
   check(state.jobs.isEmpty(),'Discarded tasks resumed')
   var stock=buffer.getGrid().getStorageService().getInventory().getAvailableStacks()
   check(Number(stock.get(key('minecraft:iron_ingot')))===normalStock && Number(stock.get(key('minecraft:iron_block')))===0,'Discard incorrectly refunded or produced material')
   player.setShiftKeyDown(true)
   check(player.gameMode.destroyBlock(buffer.getPos()),'Actual Shift-break refused block removal')
   check(C('com.gregtechceu.gtceu.api.machine.MetaMachine').getMachine(world,buffer.getPos())===null,'Super buffer still exists after Shift-break')
   console.info('[IV_RUNTIME] COMPLETE localized_buttons_and_shift_discard_no_extra_output');ready=false
  }
 }catch(e){console.error('[IV_RUNTIME] FAIL UX tick='+ticks+' '+e);console.error(e.stack);ready=false}
})
