// priority: -100001
var claimReady = false, claimTicks = 0
ServerEvents.loaded(event => { claimReady = true })
ServerEvents.tick(event => {
 if (!claimReady) return
 claimTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.ClaimReplacementChecks')
 try {
  if (claimTicks === 40) {
   checks.prepare(event.server)
  }
  if (claimTicks === 80) {
   checks.run(event.server)
   var integration = Java.loadClass('com.gtl.enhancedcore.audit.AuditIntegrationChecks').run(event.server)
   console.info('[CLAIM_AUDIT] integration_and_fixed_chinese checks=' + integration)
  }
  if (claimTicks === 120) {
   var total = checks.finish()
   checks.cleanup()
   claimReady = false
   console.info('[CLAIM_AUDIT] COMPLETE real_claims_multiplayer_inventory_protection_and_ticks checks=' + total)
  }
 } catch (error) {
  claimReady = false
  checks.cleanup()
  console.error('[CLAIM_AUDIT] FAIL ' + error)
  console.error(error.stack)
 }
})
