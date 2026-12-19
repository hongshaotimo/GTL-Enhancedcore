// priority: -100001
var stellarReady = false, stellarLaunched = false
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.StellarForgeFixture').setup(event.server, 0)
  event.server.runCommandSilent('time set noon')
  event.server.runCommandSilent('gamerule doDaylightCycle false')
  event.server.runCommandSilent('gamerule doWeatherCycle false')
  stellarReady = true
 } catch (error) {
  console.error('[STELLAR_SERVER] FAIL ' + error)
  console.error(error.stack)
 }
})
ServerEvents.tick(event => {
 if (!stellarReady) return
 try {
  if (Java.loadClass('com.gtl.enhancedcore.audit.StellarForgeFixture').tick() && !stellarLaunched) {
   stellarLaunched = true
   console.info('[STELLAR_SERVER] READY')
  }
 } catch (error) {
  stellarReady = false
  console.error('[STELLAR_SERVER] FAIL ' + error)
  console.error(error.stack)
 }
})
PlayerEvents.loggedIn(event => {
 if (String(event.player.username) !== 'PreviewAudit') return
 event.server.runCommandSilent('op PreviewAudit')
 event.server.runCommandSilent('gamemode spectator PreviewAudit')
 event.server.runCommandSilent('tp PreviewAudit 50 148 180')
})
