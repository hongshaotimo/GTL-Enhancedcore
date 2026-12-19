// Investigation only. No production hooks or recipes are changed.
var ready=false,ticks=0,machine=null,buffer=null,world=null;
function C(n){return Java.loadClass(n)}
function check(ok,msg){if(!ok)throw new Error(msg)}
function block(id){return C('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (C('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState()}
function key(id){return C('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id))}
function map(){return new (C('java.util.LinkedHashMap'))()}
function put(m,k,v){C('fixture.IvUxFixture').put(m,k,v)}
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
 if(!ready || ++ticks!==100)return;
 try{
  var Iv=C('com.gtl.enhancedcore.common.recipe.iv.IvBuffers'),Inputs=C('com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs');
  check(machine.isFormed() && Iv.bind(buffer,machine),'Structure not formed');machine.getRecipeLogic().setWorkingEnabled(false);
  var shared=buffer.getSharedCatalystInventory(),tank=buffer.getSharedCatalystTank();
  shared.setStackInSlot(0,Item.of('minecraft:diamond',1));tank.setFluidInTank(0,Fluid.of('minecraft:water',1000));
  var water=C('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](C('net.minecraft.world.level.material.Fluids').WATER),diamond=key('minecraft:diamond'),iron=key('minecraft:iron_ingot');
  var actual=Iv.virtual(buffer,0);
  check(!actual.containsKey(diamond) && !actual.containsKey(water),'Expected omission did not reproduce');
  console.info('[IV_RUNTIME] shared_item_and_fluid_missing_from_dedicated_supply=REPRODUCED');
  console.info('[IV_RUNTIME] COMPLETE shared_catalyst_omission_reproduced');ready=false;
 }catch(e){console.error('[IV_RUNTIME] FAIL shared-catalyst '+e);console.error(e.stack);ready=false}
});
