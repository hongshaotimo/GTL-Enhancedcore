// priority: -100001
// Only installed in the isolated local audit world.
var auditReady = false, auditTicks = 0, auditWorld = null, auditMachines = []
var auditSaved = JsonIO.read('kubejs/enhanced_audit_checkpoint.json')
var auditNames = ['manual.name.with.dots', 'gtceu.bender', '', 'Bender', 'same automatic text']
var auditTypes = ['bender', 'assembler', 'centrifuge', 'chemical_reactor']
var auditBatched = [false, false, false, false]
function auditClass(name) { return Java.loadClass(name) }
function auditCheck(ok, reason) { if (!ok) throw new Error(reason) }
function auditFail(stage, error) {
 console.error('[ENHANCED_AUDIT] FAIL ' + stage + ': ' + error)
 console.error(error.stack); auditReady = false
}
function auditState(id) {
 var registry = auditClass('net.minecraftforge.registries.ForgeRegistries').BLOCKS
 var block = registry.getValue(new (auditClass('net.minecraft.resources.ResourceLocation'))(id))
 auditCheck(String(registry.getKey(block)) === id, 'Unknown block ' + id)
 return block.defaultBlockState()
}
function auditMeta(pos) {
 return auditClass('com.gregtechceu.gtceu.api.machine.MetaMachine').getMachine(auditWorld, pos)
}
ServerEvents.recipes(event => {
 auditTypes.forEach((type, index) => {
  event.recipes.gtceu[type]('gtl_enhancedcore:audit_normal_' + index)
   .itemInputs('minecraft:apple').itemOutputs('minecraft:gold_ingot').duration(10).EUt(32)
  event.recipes.gtceu[type]('gtl_enhancedcore:audit_rejected_' + index)
   .itemInputs('minecraft:beetroot').itemOutputs('minecraft:diamond').duration(10).EUt(2147483647)
  event.recipes.gtceu[type]('gtl_enhancedcore:audit_large_' + index)
   .itemInputs('minecraft:carrot').itemOutputs('2147483647x minecraft:diamond').duration(10).EUt(32)
 })
})
ServerEvents.loaded(event => {
 try {
  auditWorld = event.server.overworld()
  auditNames[4] = String(auditClass('com.gtl.enhancedcore.common.recipe.iv.SuperBufferChineseNames').resolve('gtceu.bender'))
  var Pos = auditClass('net.minecraft.core.BlockPos')
  for (var cx = -1; cx < 5; cx++) for (var cz = -1; cz < 2; cz++) auditWorld.setChunkForced(cx, cz, true)
  var Machines = auditClass('com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines')
  var GTMachines = auditClass('com.gregtechceu.gtceu.common.data.GTMachines')
  var defs = [Machines.getProcessingPlus(), Machines.getAssemblingPlus(), Machines.getSeparatingPlus(), Machines.getMixingPlus()]
  var registry = auditClass('net.minecraftforge.registries.ForgeRegistries').BLOCKS
  defs.forEach((def, index) => {
   var blocks = def.getMatchingShapes().get(0).getBlocks(), machine = null, inputs = [], outputs = [], ports = 0
   var fixtureParts = [GTMachines.ENERGY_INPUT_HATCH[1], GTMachines.ENERGY_INPUT_HATCH[1],
    GTMachines.ITEM_IMPORT_BUS[5], GTMachines.ITEM_EXPORT_BUS[5], GTMachines.AUTO_MAINTENANCE_HATCH]
   for (var x = 0; x < blocks.length; x++) for (var y = 0; y < blocks[x].length; y++) for (var z = 0; z < blocks[x][y].length; z++) {
    var info = blocks[x][y][z], state = info === null ? auditState('minecraft:air') : info.getBlockState()
    var id = String(registry.getKey(state.getBlock())), port = -1
    if (id !== String(def.getId()) && !(x === 1 && y === 1 && z === 1)) {
     state = auditState('gtlcore:multi_functional_casing')
     if (ports < fixtureParts.length) {
      port = ports++
      state = fixtureParts[port].get().defaultBlockState()
     }
    }
    var pos = new Pos(index * 12 + x, 80 + y, z)
    // Do not reconstruct machines on the restart pass: test real saved state.
    if (auditSaved === null) auditWorld.setBlock(pos, state, 3)
    var part = auditMeta(pos)
    if (id === String(def.getId())) machine = part
    if (port === 2) inputs.push(part)
    if (port === 3) outputs.push(part)
   }
   auditCheck(machine !== null && inputs.length > 0 && outputs.length > 0, 'Missing fixture parts ' + def.getId())
   auditMachines.push({machine: machine, input: inputs[0].getInventory(), output: outputs[0].getInventory()})
  })
  for (var i = 0; i < auditNames.length; i++) {
   var namePos = new Pos(60 + i, 80, 0)
   if (auditSaved === null) {
    auditWorld.setBlock(namePos, auditState('gtladditions:me_super_pattern_buffer'), 3)
    var buffer = auditMeta(namePos)
    buffer.enhanced$setAutomaticName('gtceu.bender')
    buffer.setCustomName(auditNames[i])
   } else {
    var restored = auditMeta(namePos)
    auditCheck(restored !== null, 'Named buffer missing after restart')
    auditCheck(String(restored.getCustomName()) === auditNames[i], 'Manual name lost after restart: ' + i)
    auditCheck(restored.enhanced$isManualName(), 'Manual-name ownership not persisted: ' + i)
    restored.enhanced$setAutomaticName('gtceu.mixer')
    auditCheck(String(restored.getCustomName()) === auditNames[i], 'Automatic name overwrote a manual name: ' + i)
   }
  }
  var manifest = JsonIO.read('kubejs/enhanced_megastructure_manifest.json')
  var defsRegistry = auditClass('com.gregtechceu.gtceu.api.registry.GTRegistries').MACHINES
  Object.keys(manifest).forEach(name => {
   var def = defsRegistry.get(new (auditClass('net.minecraft.resources.ResourceLocation'))('gtceu', name))
   var pattern = def.getPatternFactory().get()
   var grid = pattern.gtlEnhancedcore$getBlockMatches(), size = manifest[name].size
   auditCheck(grid.length === size[2] && grid[0].length === size[1] && grid[0][0].length === size[0], 'Geometry mismatch ' + name)
   auditCheck(pattern === def.getPatternFactory().get(), 'Pattern not memoized ' + name)
   console.info('[ENHANCED_AUDIT] structure ' + name + ' ' + size.join('x'))
  })
  auditReady = true
 } catch (error) { auditFail('setup', error) }
})
function auditCount(inventory, id) {
 var count = 0
 for (var slot = 0; slot < inventory.getSlots(); slot++) {
  var stack = inventory.getStackInSlot(slot)
  if (!stack.isEmpty() && String(stack.id) === id) count += stack.getCount()
 }
 return count
}
ServerEvents.tick(event => {
 if (!auditReady) return
 auditTicks++
 try {
  var Diagnostics = auditClass('com.gtl.enhancedcore.common.recipe.MachineDiagnostics')
  if (auditTicks === 100) {
   auditMachines.forEach((entry, index) => {
    auditCheck(entry.machine.isFormed(), 'Factory did not form: ' + index)
    if (auditSaved === null) {
     entry.machine.setActiveRecipeType(0)
     entry.machine.setBatchEnabled(index % 2 === 0)
     entry.input.setStackInSlot(0, Item.of('64x minecraft:apple'))
     entry.input.setStackInSlot(1, Item.of('3x minecraft:apple'))
     entry.input.setStackInSlot(2, Item.of('minecraft:beetroot'))
     entry.machine.getRecipeLogic().updateTickSubscription()
    } else {
     auditCheck(auditCount(entry.output, 'minecraft:gold_ingot') === 67, 'Saved output count changed: ' + index)
     auditCheck(auditCount(entry.input, 'minecraft:apple') === 0, 'Saved input count changed: ' + index)
    }
   })
   console.info('[ENHANCED_AUDIT] formed four factories')
  }
  if (auditTicks === 135 && auditSaved === null) {
   auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.input, 'minecraft:apple') === 67, 'Unpowered recipe consumed input: ' + index)
    var reason = Diagnostics.current(entry.machine)
    auditCheck(reason !== null, 'Missing failure reason: ' + index)
    var lines = new (auditClass('java.util.ArrayList'))()
    entry.machine.addDisplayText(lines)
    var containsReason = false
    lines.forEach(line => {
     if (String(line.getString()).includes(String(reason.getString()))) containsReason = true
    })
    auditCheck(containsReason, 'Actual GUI text omitted the failure reason: ' + index)
    var snapshotChecks = auditClass('com.gtl.enhancedcore.audit.MachineDiagnosticChecks').inspect(entry.machine, entry.input, entry.output)
    console.info('[ENHANCED_AUDIT] read-only GUI/Jade checks ' + index + ': ' + snapshotChecks)
    console.info('[ENHANCED_AUDIT] waiting ' + index + ': ' + reason)
   })
  }
  if (auditTicks >= 140 && auditTicks < 650) {
   auditMachines.forEach((entry, index) => {
    var energy = entry.machine.getEnergyContainer()
    energy.addEnergy(energy.getEnergyCapacity())
    var last = entry.machine.getRecipeLogic().getLastRecipe()
    if (last !== null && auditClass('org.gtlcore.gtlcore.api.recipe.IGTRecipe').of(last).getBatchSize() > 1) auditBatched[index] = true
   })
  }
  if (auditSaved !== null) {
   if (auditTicks === 150) auditMachines.forEach((entry, index) => {
    for (var slot = 0; slot < entry.output.getSlots(); slot++) entry.output.setStackInSlot(slot, Item.of('64x minecraft:stone'))
    entry.input.setStackInSlot(0, Item.of('5x minecraft:apple'))
    entry.machine.setBatchEnabled(index % 2 !== 0)
    entry.machine.setWorkingEnabled(true)
   })
   if (auditTicks === 220) auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.input, 'minecraft:apple') === 5, 'Full output consumed inputs: ' + index)
    var blockedReason = Diagnostics.current(entry.machine)
    auditCheck(blockedReason !== null, 'Full output lacked diagnostics: ' + index)
    var blockedJson = String(auditClass('net.minecraft.network.chat.Component$Serializer').toJson(blockedReason))
    console.info('[ENHANCED_AUDIT] output reason ' + index + ': ' + blockedJson)
    auditCheck(blockedJson.includes('gtl_enhancedcore.diagnostic.output'), 'Full output was misdiagnosed: ' + index + ' ' + blockedJson)
    var outputSnapshotChecks = auditClass('com.gtl.enhancedcore.audit.MachineDiagnosticChecks').inspect(entry.machine, entry.input, entry.output)
    console.info('[ENHANCED_AUDIT] blocked-output GUI/Jade checks ' + index + ': ' + outputSnapshotChecks)
    for (var slot = 0; slot < entry.output.getSlots(); slot++) entry.output.setStackInSlot(slot, Item.empty)
   })
   if (auditTicks === 380) auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.output, 'minecraft:gold_ingot') === 5, 'Did not recover after output cleared: ' + index)
    var recipes = new (auditClass('java.util.ArrayList'))(auditWorld.getRecipeManager().getAllRecipesFor(entry.machine.getRecipeType()))
    var rejected = null
    for (var i = 0; i < recipes.size(); i++) if (String(recipes.get(i).id).includes('audit_rejected_' + index)) rejected = recipes.get(i)
    auditCheck(rejected !== null, 'Missing lock fixture recipe')
    var logic = entry.machine.getRecipeLogic()
    logic.setLock(true); logic.setLockRecipe(rejected)
    entry.input.setStackInSlot(0, Item.of('3x minecraft:apple'))
   })
   if (auditTicks === 440) auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.input, 'minecraft:apple') === 3, 'Recipe lock bypassed: ' + index)
    entry.machine.getRecipeLogic().setLock(false)
   })
   if (auditTicks === 540) auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.output, 'minecraft:gold_ingot') === 8, 'Unlock did not recover: ' + index)
    entry.input.setStackInSlot(0, Item.of('minecraft:carrot'))
   })
  }
  if (auditTicks === 650) {
   auditMachines.forEach((entry, index) => {
    auditCheck(auditCount(entry.output, 'minecraft:gold_ingot') === (auditSaved === null ? 67 : 8), 'Output count mismatch, batch tail or restart failure: ' + index + ' outputs=' + auditCount(entry.output, 'minecraft:gold_ingot'))
    auditCheck(auditCount(entry.input, 'minecraft:apple') === 0, 'Unprocessed batch tail: ' + index)
    auditCheck(auditCount(entry.input, 'minecraft:beetroot') === 1, 'Rejected candidate consumed input: ' + index)
    if (auditSaved !== null) auditCheck(auditCount(entry.input, 'minecraft:carrot') === 1, 'Oversized output consumed input: ' + index)
    if (auditSaved === null && index % 2 === 0) auditCheck(auditBatched[index], 'Batch switch never produced a real multi-cycle batch: ' + index)
    entry.machine.setWorkingEnabled(false)
   })
   if (auditSaved === null) JsonIO.write('kubejs/enhanced_audit_checkpoint.json', {version: 1})
   console.info('[ENHANCED_AUDIT] COMPLETE ' + (auditSaved === null ? 'normal_batch_power_recovery_and_names_saved' : 'real_restart_names_inventory_output_block_lock_large_amount'))
   auditReady = false
  }
 } catch (error) { auditFail('tick=' + auditTicks, error) }
})
