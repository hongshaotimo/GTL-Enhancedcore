// priority: -100001
var releaseAuditReady = false, releaseAuditTicks = 0, releaseLampStart = 0
ServerEvents.loaded(event => { releaseAuditReady = true })
ServerEvents.tick(event => {
 if (!releaseAuditReady) return
 releaseAuditTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.SteamLampElevatorChecks')
 var lamps = Java.loadClass('com.gtl.enhancedcore.audit.LampPlacementChecks')
 try {
  if (releaseAuditTicks === 40) checks.setup(event.server)
  if (releaseLampStart === 0 && releaseAuditTicks > 100 && checks.ready()) {
   checks.run(event.server)
   lamps.prepare(event.server)
   releaseLampStart = releaseAuditTicks
  }
  if (releaseLampStart > 0) {
   var elapsed = releaseAuditTicks - releaseLampStart
   if (elapsed === 40) lamps.begin(event.server)
   if (elapsed > 40 && lamps.tick(event.server)) {
    releaseAuditReady = false
    console.info('[LAMP_AUDIT] COMPLETE checks=' + lamps.cleanup())
    console.info('[STEAM_LAMP_AUDIT] READY')
   }
  } else if (releaseAuditTicks % 200 === 0) checks.status()
  if (releaseAuditTicks > 2400) throw new Error('Release fixture timeout')
 } catch (error) {
  releaseAuditReady = false
  lamps.cleanup()
  console.error('[STEAM_LAMP_AUDIT] FAIL ' + error)
  console.error(error.stack)
 }
})
PlayerEvents.loggedIn(event => {
 if (String(event.player.username) !== 'PreviewAudit') return
 event.server.scheduleInTicks(20, () => {
  event.server.runCommandSilent('gamemode spectator PreviewAudit')
 })
})
