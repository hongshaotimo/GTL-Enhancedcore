// priority: -100001
// Only loaded by the isolated audit server; no player worlds or dependency jars are modified.
var giantReady = false
var giantSaved = JsonIO.read('kubejs/giant_recipe_checkpoint.json')
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.GiantRecipeChecks').setup(event.server, giantSaved !== null)
  giantReady = true
 } catch (error) {
  console.error('[GIANT_RECIPE] FAIL setup: ' + error)
  console.error(error.stack)
 }
})
ServerEvents.tick(event => {
 if (!giantReady) return
 try {
  if (Java.loadClass('com.gtl.enhancedcore.audit.GiantRecipeChecks').step(event.server)) {
   JsonIO.write('kubejs/giant_recipe_checkpoint.json', { complete: true })
   giantReady = false
  }
 } catch (error) {
  console.error('[GIANT_RECIPE] FAIL tick: ' + error)
  console.error(error.stack)
  giantReady = false
 }
})
