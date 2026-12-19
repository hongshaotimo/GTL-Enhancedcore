// priority: -100001
var steamLampClientReady = false, steamLampClientTicks = 0
ServerEvents.loaded(event => { steamLampClientReady = true })
ServerEvents.tick(event => {
 if (!steamLampClientReady) return
 steamLampClientTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.SteamLampElevatorChecks')
 try {
  if (steamLampClientTicks === 40) checks.setup(event.server)
  if (steamLampClientTicks > 100 && checks.ready()) {
   steamLampClientReady = false
   checks.run(event.server)
   console.info('[STEAM_LAMP_AUDIT] READY')
  }
  if (steamLampClientTicks % 200 === 0) checks.status()
  if (steamLampClientTicks > 1200) throw new Error('Fixture formation/network timeout')
 } catch (error) {
  steamLampClientReady = false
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
