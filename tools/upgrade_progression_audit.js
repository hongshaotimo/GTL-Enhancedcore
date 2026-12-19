ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.UpgradeProgressionChecks').checkSubspaceRecipes(event.server)
  console.info('[UPGRADE_PROGRESSION] COMPLETE')
 } catch (error) {
  console.error('[UPGRADE_PROGRESSION] FAIL ' + error)
  console.error(error.stack)
 }
})
