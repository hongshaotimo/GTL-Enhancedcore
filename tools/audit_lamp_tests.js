// priority: -100001
var lampReady = false, lampTicks = 0
ServerEvents.loaded(event => { lampReady = true })
ServerEvents.tick(event => {
 if (!lampReady) return
 lampTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.LampPlacementChecks')
 try {
  if (lampTicks === 40) checks.prepare(event.server)
  if (lampTicks === 80) checks.begin(event.server)
  if (lampTicks > 80 && checks.tick(event.server)) {
   lampReady = false
   console.info('[LAMP_AUDIT] COMPLETE checks=' + checks.cleanup())
  }
 } catch (error) {
  lampReady = false
  console.error('[LAMP_AUDIT] FAIL ' + error)
  console.error(error.stack)
  checks.cleanup()
 }
})
