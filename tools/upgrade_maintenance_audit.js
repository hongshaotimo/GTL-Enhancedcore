var maintenanceMachines = [], maintenanceReady = false, maintenanceTicks = 0
function mc(name) { return Java.loadClass(name) }
ServerEvents.loaded(event => {
 try {
  var machines = mc('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines')
  var definitions = [machines.getPlasmaMachineTool(), machines.getHadronRefinery(),
                     machines.getQuantumMassArray(), machines.getFusionAssembler()]
  var world = event.server.overworld(), registry = mc('net.minecraftforge.registries.ForgeRegistries').BLOCKS
  var maintenance = registry.getValue(new (mc('net.minecraft.resources.ResourceLocation'))('gtceu:auto_configuration_maintenance_hatch'))
  definitions.forEach((definition, index) => {
   var shape = definition.getMatchingShapes().get(0).getBlocks()
   for (var x = 0; x < shape.length; x++) for (var y = 0; y < shape[x].length; y++)
    for (var z = 0; z < shape[x][y].length; z++) {
     var info = shape[x][y][z]
     if (info === null || info.getBlockState().isAir()) continue
     var state = info.getBlockState()
     if (mc('com.gregtechceu.gtceu.api.machine.multiblock.PartAbility').MAINTENANCE.isApplicable(state.getBlock()))
      state = maintenance.defaultBlockState()
     var pos = new (mc('net.minecraft.core.BlockPos'))(index * 48 + x, 80 + y, z)
     world.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true)
     world.setBlock(pos, state, 2 | 16)
     if (String(registry.getKey(state.getBlock())) === String(definition.getId()))
      maintenanceMachines.push(mc('com.gregtechceu.gtceu.api.machine.MetaMachine').getMachine(world, pos))
    }
  })
  maintenanceReady = true
 } catch (error) {
  console.error('[UPGRADE_MAINTENANCE] FAIL setup ' + error)
  console.error(error.stack)
 }
})
ServerEvents.tick(event => {
 if (!maintenanceReady || ++maintenanceTicks < 100) return
 try {
  maintenanceMachines.forEach(machine => mc('com.gtl.enhancedcore.audit.UpgradeProgressionChecks').maintenance(machine))
  if (maintenanceMachines.length !== 4) throw new Error('Missing maintenance fixture')
  console.info('[UPGRADE_MAINTENANCE] COMPLETE full_structures=4 multiplier_cases=24')
 } catch (error) {
  console.error('[UPGRADE_MAINTENANCE] FAIL ' + error)
  console.error(error.stack)
 }
 maintenanceReady = false
})
