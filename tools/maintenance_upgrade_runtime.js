// Full production geometry with ordinary item buses. Isolated audit server only.
var maintenanceReady = false, maintenanceStage = 0, maintenanceTicks = 0, maintenanceStart = 0
var maintenanceSaved = JsonIO.read('kubejs/maintenance_checkpoint.json')
function MF() { return Java.loadClass('com.gtl.enhancedcore.audit.MaintenanceUpgradeFixture') }
ServerEvents.loaded(e => {
 try {
  MF().setup(e.server, maintenanceSaved !== null)
  maintenanceStart = Date.now(); maintenanceReady = true
 } catch (error) { console.error('[MAINTENANCE_UPGRADE] FAIL setup ' + error); console.error(error.stack) }
})
ServerEvents.tick(e => {
 if (!maintenanceReady) return
 try {
  var F = MF()
  if (maintenanceStage === 0) {
   if (!F.ready()) {
    if (Date.now() - maintenanceStart > 120000) throw new Error('Full structures did not form naturally')
    return
   }
   if (maintenanceSaved === null) F.structureChecks()
   maintenanceStage = 1; return
  }
  if (++maintenanceTicks < 40) return
  F.rebindChecks()
  if (maintenanceSaved === null) {
   F.modifierChecks(); F.displayChecks(); F.checkpoint()
   JsonIO.write('kubejs/maintenance_checkpoint.json', { ready: true })
  } else {
   F.verifySaved(); F.modifierChecks(); F.displayChecks()
  }
  console.info('[MAINTENANCE_UPGRADE] COMPLETE ' + (maintenanceSaved === null ? 'fresh' : 'real_restart')
   + ' checks=' + F.checks())
  maintenanceReady = false
 } catch (error) {
  maintenanceReady = false
  console.error('[MAINTENANCE_UPGRADE] FAIL ' + error); console.error(error.stack)
 }
})
