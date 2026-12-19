// Isolated Forge integration check for ordinary-hatch mode selection and processing.
var ivModeReady = false, ivModeTicks = 0, ivModeChecks = 0
function ivModeClass(name) { return Java.loadClass(name) }
function ivModeCheck(value, message) {
  ivModeChecks++
  if (!value) throw new Error(message)
}
function ivModeCount(bus, item) {
  var count = 0, inventory = bus.getInventory()
  for (var slot = 0; slot < inventory.getSlots(); slot++) {
    var stack = inventory.getStackInSlot(slot)
    if (!stack.isEmpty() && stack.is(item)) count += stack.getCount()
  }
  return count
}

ServerEvents.recipes(event => {
  var registry = ivModeClass('com.gregtechceu.gtceu.api.registry.GTRegistries')
  var ResourceLocation = ivModeClass('net.minecraft.resources.ResourceLocation')
  var definition = registry.MACHINES.get(new ResourceLocation('gtl_enhancedcore', 'plasma_machine_tool'))
  var types = definition.getRecipeTypes()
  if (types.length < 2) throw new Error('Fixture machine must expose multiple selectable recipe types')
  var decoy = String(types[0].registryName.getPath())
  var selected = String(types[1].registryName.getPath())
  event.recipes.gtceu[decoy]('gtl_enhancedcore:iv_mode_default_decoy')
    .itemInputs('minecraft:apple').itemOutputs('minecraft:gold_nugget').duration(1).EUt(8)
  event.recipes.gtceu[selected]('gtl_enhancedcore:iv_mode_default_selected')
    .itemInputs('minecraft:apple').itemOutputs('minecraft:amethyst_shard').duration(1).EUt(8)
})

ServerEvents.loaded(event => {
  try {
    ivModeClass('com.gtl.enhancedcore.audit.IvDefaultModeFixture').setup(event.server.overworld())
    ivModeReady = true
  } catch (error) {
    console.error('[IV_MODE] FAIL setup ' + error)
    console.error(error.stack)
  }
})

ServerEvents.tick(event => {
  if (!ivModeReady) return
  ivModeTicks++
  try {
    var Fixture = ivModeClass('com.gtl.enhancedcore.audit.IvDefaultModeFixture')
    var Scope = ivModeClass('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope')
    var Buffers = ivModeClass('com.gtl.enhancedcore.common.recipe.iv.IvBuffers')
    var Items = ivModeClass('net.minecraft.world.item.Items')
    var machine = Fixture.MACHINE, input = Fixture.INPUT, output = Fixture.OUTPUT
    if (!machine.isFormed()) {
      if (ivModeTicks > 1200) throw new Error('Ordinary-hatch structure did not form')
      return
    }
    var logic = machine.getRecipeLogic()
    var types = machine.getRecipeTypes(), selectedType = types[1]
    ivModeCheck(machine.getActiveRecipeType() === 1, 'Machine mode selection was not retained')
    ivModeCheck(String(machine.getRecipeType().registryName) === String(selectedType.registryName),
      'Current machine mode did not select the expected recipe type')
    ivModeCheck(Buffers.collect(machine).isEmpty(), 'Ordinary-hatch fixture unexpectedly contains a super pattern buffer')
    ivModeCheck(!Scope.crossRecipeEnabled(machine), 'Cross-recipe mode activated without a super pattern buffer')
    ivModeCheck(logic.getMultipleThreads() === 1, 'Default mode retained cross-recipe thread capacity')
    ivModeCheck(Scope.budget(machine) === Scope.parallel(machine), 'Default budget includes cross-recipe threads')
    ivModeCheck(Scope.parallel(machine) === machine.getMaxParallel(), 'Default mode did not use the installed parallel-hatch count')
    if (ivModeTicks > 40) {
      machine.getEnergyContainer().addEnergy(machine.getEnergyContainer().getEnergyCapacity())
      logic.serverTick()
    }
    if (ivModeCount(output, Items.AMETHYST_SHARD) === 1) {
      ivModeCheck(ivModeCount(output, Items.GOLD_NUGGET) === 0, 'Recipe from the unselected mode ran')
      ivModeCheck(input.getInventory().getStackInSlot(0).isEmpty(), 'Selected-mode recipe did not consume its input')
      console.info('[IV_MODE] COMPLETE mode=' + selectedType.registryName + ' threads=1 parallel=' + Scope.parallel(machine) +
        ' input_consumed=true selected_output=amethyst_shard')
      ivModeReady = false
      return
    }
    if (ivModeTicks > 1200) throw new Error('Selected-mode recipe did not complete; last=' + logic.getLastRecipe())
  } catch (error) {
    ivModeReady = false
    console.error('[IV_MODE] FAIL ' + error)
    console.error(error.stack)
  }
})
