// priority: -100001
var steamLampReady = false, steamLampTicks = 0
ServerEvents.loaded(event => { steamLampReady = true })
ServerEvents.tick(event => {
 if (!steamLampReady) return
 steamLampTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.SteamLampElevatorChecks')
 try {
  if (steamLampTicks === 40) checks.setup(event.server)
  if (steamLampTicks > 100 && checks.ready()) {
   steamLampReady = false
   checks.run(event.server)
   console.info('[STEAM_LAMP_AUDIT] COMPLETE')
  }
  if (steamLampTicks % 200 === 0) checks.status()
  if (steamLampTicks > 1200) throw new Error('Fixture formation/network timeout')
 } catch (error) {
  steamLampReady = false
  console.error('[STEAM_LAMP_AUDIT] FAIL ' + error)
  console.error(error.stack)
 }
})
