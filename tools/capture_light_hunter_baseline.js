ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.UpgradeProgressionChecks').captureBaseline(event.server)
  console.info('[RECIPE_BASELINE] COMPLETE')
 } catch (error) {
  console.error('[RECIPE_BASELINE] FAIL ' + error)
 }
})
