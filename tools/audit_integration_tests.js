// priority: -100001
// Requires the separately built, test-only auditRuntimeJar.
var integrationTicks = 0, integrationReady = false
ServerEvents.loaded(event => { integrationReady = true })
ServerEvents.tick(event => {
 if (!integrationReady || ++integrationTicks !== 80) return
 integrationReady = false
 try {
  var checks = Java.loadClass('com.gtl.enhancedcore.audit.AuditIntegrationChecks').run(event.server)
  console.info('[INTEGRATION_AUDIT] COMPLETE menu_jade_research_causality_and_formation_lock checks=' + checks)
 } catch (error) {
  console.error('[INTEGRATION_AUDIT] FAIL ' + error)
  console.error(error.stack)
 }
})
