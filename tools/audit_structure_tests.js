// priority: -100001
// Only used in the isolated fixture, with the separate audit helper installed.
var structureTicks = 0, structureReady = false
ServerEvents.loaded(event => {
 try {
  var manifest = JsonIO.read('kubejs/enhanced_megastructure_manifest.json')
  var registry = Java.loadClass('com.gregtechceu.gtceu.api.registry.GTRegistries').MACHINES
  var Id = Java.loadClass('net.minecraft.resources.ResourceLocation')
  Object.keys(manifest).forEach(name => {
   var pattern = registry.get(new Id('gtceu', name)).getPatternFactory().get()
   var grid = pattern.gtlEnhancedcore$getBlockMatches()
   console.info('[STRUCTURE_AUDIT] FACTORY ' + name + ' ' + grid[0][0].length + 'x' + grid[0].length + 'x' + grid.length)
  })
  structureReady = true
 } catch (error) {
  console.error('[STRUCTURE_AUDIT] FAIL factory ' + error)
 }
})
ServerEvents.tick(event => {
 if (!structureReady || ++structureTicks < 80 || structureTicks % 5 !== 0) return
 try {
  if (Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').step(event.server)) {
   structureReady = false
  }
 } catch (error) {
  structureReady = false
  console.error('[STRUCTURE_AUDIT] FAIL ' + error)
  console.error(error.stack)
 }
})
