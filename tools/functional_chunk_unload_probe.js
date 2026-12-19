var functionalChunkUnloadEnabled = false
var functionalChunkUnloadTicks = 0

ServerEvents.loaded(event => {
 var Diagnostics = Java.loadClass('com.gtl.enhancedcore.audit.ChunkUnloadDiagnostics')
 if (!Diagnostics.enabled()) return
 var game = String(Java.loadClass('dev.latvian.mods.kubejs.KubeJS').getGameDirectory()
  .toAbsolutePath().normalize()).replace(/\\/g, '/').toLowerCase()
 if (game.indexOf('c:/idea/gtl-enhancedcore/_audit/') !== 0) {
  console.error('[FUNCTIONAL_CHUNK_UNLOAD] SKIP: gameDir is outside the isolated workspace audit root')
  return
 }
 functionalChunkUnloadEnabled = true
 functionalChunkUnloadTicks = 0
})

ServerEvents.tick(event => {
 if (!functionalChunkUnloadEnabled || ++functionalChunkUnloadTicks < 40) return
 functionalChunkUnloadEnabled = false
 try {
  var Checks = Java.loadClass('com.gtl.enhancedcore.audit.ChunkUnloadDiagnosticsChecks$RuntimeChecks')
  var results = Checks.runResults(event.server.overworld())
  var assertions = Number(results.get('assertions'))
  JsonIO.write('kubejs/functional_chunk_unload_results.json', {
   schema: 1,
   passed: true,
   assertions: Number(assertions),
   originalControlCmeConfirmed: String(results.get('originalControlCmeConfirmed')) === 'true',
   productionSnapshotChecksPassed: String(results.get('productionSnapshotChecksPassed')) === 'true',
   tickerNullBindingVerified: String(results.get('tickerNullBindingVerified')) === 'true',
   tickerRebindingVerified: String(results.get('tickerRebindingVerified')) === 'true',
   tickerRebindingCycles: Number(results.get('tickerRebindingCycles')),
   context: 'temporary detached real LevelChunk instances on the server thread',
   originalControl: 'HashMap.values.forEach CME from setRemoved -> getBlockEntity(CHECK) -> map.remove',
   productionChecks: 'self/neighbor removal; first-phase replacement; nested clear; empty/repeat; callback failure; ticker null/rebind/re-clear',
   historicalWriterIdentified: false,
   playerInstanceModified: false
  })
  console.info('[FUNCTIONAL_CHUNK_UNLOAD] PASS ' + assertions + ' real-LevelChunk assertions; ticker rebound/re-cleared for ' + results.get('tickerRebindingCycles') + ' cycles; historical writer attribution remains separate')
 } catch (error) {
  JsonIO.write('kubejs/functional_chunk_unload_results.json', {
   schema: 1, passed: false, error: String(error), stack: String(error.stack)
  })
  console.error('[FUNCTIONAL_CHUNK_UNLOAD] FAIL ' + error)
  console.error(error.stack)
 }
 event.server.halt(false)
})
