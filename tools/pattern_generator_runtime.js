// priority: -100001
var patternGeneratorReady = false, patternGeneratorTicks = 0
ServerEvents.recipes(event => {
 const gtr = event.recipes.gtceu
 gtr.bender('kubejs:pattern_generator_audit_none').itemInputs('2x minecraft:apple')
  .itemOutputs('3x minecraft:amethyst_shard').duration(20).EUt(32)
 gtr.bender('kubejs:pattern_generator_audit_one').itemInputs('2x minecraft:apple')
  .itemOutputs('3x minecraft:amethyst_shard').circuit(1).duration(20).EUt(32)
 gtr.bender('kubejs:pattern_generator_audit_thirty_two').itemInputs('2x minecraft:apple')
  .itemOutputs('3x minecraft:amethyst_shard').circuit(32).duration(20).EUt(32)
 for (var index = 0; index < 17; index++)
  gtr.bender('kubejs:pattern_generator_batch_' + index).itemInputs('minecraft:carrot')
   .itemOutputs('minecraft:diamond').circuit(1).duration(20).EUt(32)
 for (var index = 0; index < 151; index++)
  gtr.bender('kubejs:pattern_generator_grid_' + index).itemInputs('minecraft:golden_carrot')
   .itemOutputs('minecraft:emerald').circuit(2).duration(20).EUt(32)
})
ServerEvents.loaded(event => { patternGeneratorReady = true })
ServerEvents.tick(event => {
 if (!patternGeneratorReady) return
 try {
  var checks = Java.loadClass('com.gtl.enhancedcore.audit.PatternGeneratorChecks')
  // Prepare the distant chunk before the assertion tick, so new drops enter a visible entity section.
  if (++patternGeneratorTicks == 1) checks.prepare(event.server)
  if (patternGeneratorTicks < 40) return
  if (!checks.ready(event.server)) {
   if (patternGeneratorTicks > 400) throw new Error('Disposable entity section did not become visible')
   return
  }
  patternGeneratorReady = false
  console.info('[PATTERN_GENERATOR] COMPLETE checks=' + checks.run(event.server))
 } catch (error) {
  patternGeneratorReady = false
  console.error('[PATTERN_GENERATOR] FAIL ' + error)
  console.error(error.stack)
 }
})
