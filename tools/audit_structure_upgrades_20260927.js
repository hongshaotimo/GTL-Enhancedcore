var upgradeReady = false, upgradeMaintenance = false
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.UpgradeProgressionChecks').check(event.server)
  console.info('[STRUCTURE_UPGRADE] Station cost-only baseline comparison passed')
  Java.loadClass('com.gtl.enhancedcore.audit.UpgradeProgressionChecks').placeMaintenance(event.server)
  Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').selectSeptember27()
  upgradeReady = true
 } catch (error) {
  console.error('[STRUCTURE_UPGRADE] FAIL setup ' + error)
 }
})
ServerEvents.tick(event => {
 if (!upgradeReady) return
 try {
  if (!upgradeMaintenance) {
   var checks = Java.loadClass('com.gtl.enhancedcore.audit.UpgradeProgressionChecks')
   if (!checks.maintenanceReady()) return
   checks.checkAllMaintenance()
   upgradeMaintenance = true
  }
  if (Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').step(event.server)) upgradeReady = false
 } catch (error) {
  upgradeReady = false
  console.error('[STRUCTURE_UPGRADE] FAIL ' + error)
  console.error(error.stack)
 }
})
