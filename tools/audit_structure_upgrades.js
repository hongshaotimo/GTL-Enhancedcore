// Full source schematics and actual native predicates, only in the isolated fixture.
var upgradeReady = false
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').selectUpgrades()
  upgradeReady = true
 } catch (error) {
  console.error('[STRUCTURE_UPGRADE] FAIL setup ' + error)
 }
})
ServerEvents.tick(event => {
 if (!upgradeReady) return
 try {
  if (Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').step(event.server)) upgradeReady = false
 } catch (error) {
  upgradeReady = false
  console.error('[STRUCTURE_UPGRADE] FAIL ' + error)
  console.error(error.stack)
 }
})
