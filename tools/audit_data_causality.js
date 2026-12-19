// Test-only helper and full production structure in the isolated audit world.
var dataCausalityReady = false, dataCausalityStart = 0
var dataCausalitySaved = JsonIO.read('kubejs/data_causality_checkpoint.json')
ServerEvents.loaded(e => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.DataCausalityChecks').setup(e.server, dataCausalitySaved !== null)
  dataCausalityStart = Date.now()
  dataCausalityReady = true
 } catch (error) { console.error('[DATA_CAUSALITY] FAIL setup ' + error); console.error(error.stack) }
})
ServerEvents.tick(e => {
 if (!dataCausalityReady) return
 try {
  var checks = Java.loadClass('com.gtl.enhancedcore.audit.DataCausalityChecks')
  if (!checks.ready()) {
   if (Date.now() - dataCausalityStart > 120000) throw new Error('Full terminal did not form')
   return
  }
  dataCausalityReady = false
  var count = checks.run(e.server)
  JsonIO.write('kubejs/data_causality_checkpoint.json', { ready: true })
  console.info('[DATA_CAUSALITY] COMPLETE ' + (dataCausalitySaved === null ? 'fresh' : 'real_restart') + ' checks=' + count)
 } catch (error) {
  dataCausalityReady = false
  console.error('[DATA_CAUSALITY] FAIL ' + error); console.error(error.stack)
 }
})
