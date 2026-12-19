var moduleProbeActive = true
var moduleProbeChecks = null
var moduleProbeLastPhase = ''

function moduleProbePublish(server, text) {
 var result = JSON.parse(String(text))
 if (result.phase !== moduleProbeLastPhase || result.terminal) {
  moduleProbeLastPhase = result.phase
  if (result.status.indexOf('FAILED') === 0) console.error('[MODULE_STABILITY] ' + String(text))
  else console.info('[MODULE_STABILITY] ' + String(text))
 }
 if (!result.terminal) return
 moduleProbeActive = false
 server.halt(false)
}

ServerEvents.loaded(event => {
 try {
  moduleProbeChecks = Java.loadClass('com.gtl.enhancedcore.audit.ModuleStabilityRuntimeChecks')
  moduleProbeActive = true
  moduleProbePublish(event.server, moduleProbeChecks.start(event.server))
 } catch (error) {
  moduleProbeActive = false
  console.error('[MODULE_STABILITY] ' + JSON.stringify({ schema: 1, marker: 'MODULE_STABILITY', status: 'FAILED_SETUP', terminal: true, passed: false, assertions: 0, failure: String(error) }))
  console.error(error.stack)
 }
})

ServerEvents.tick(event => {
 if (!moduleProbeActive) return
 try {
  if (moduleProbeChecks === null) moduleProbeChecks = Java.loadClass('com.gtl.enhancedcore.audit.ModuleStabilityRuntimeChecks')
  moduleProbePublish(event.server, moduleProbeChecks.tick(event.server))
 } catch (error) {
  try {
   moduleProbePublish(event.server, moduleProbeChecks.abort(event.server, String(error)))
  } catch (restoreError) {
   moduleProbeActive = false
   console.error('[MODULE_STABILITY] ' + JSON.stringify({ schema: 1, marker: 'MODULE_STABILITY', status: 'FAILED_RESTORE_REQUIRED', terminal: true, passed: false, assertions: 0, failure: String(error), restorationError: String(restoreError) }))
   console.error(error.stack)
   console.error(restoreError.stack)
  }
 }
})
