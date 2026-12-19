// priority: -100001
var inputSemanticsReady = false
var inputSemanticsTicks = 0
var inputSemanticsPhase = 'setup'
var inputSemanticsDeliveredTick = -1
var inputSemanticsSaved = JsonIO.read('kubejs/processing_input_semantics_checkpoint.json')
var inputSemanticsConfiguration = JsonIO.read('kubejs/processing_input_semantics_mode.json')
var inputSemanticsMode = inputSemanticsConfiguration === null ? 'combined' : String(inputSemanticsConfiguration.mode)

function inputSemanticsChecks() {
 return Java.loadClass('com.gtl.enhancedcore.audit.RecipeInputSemanticsChecks')
}

function inputSemanticsWriteResult(server, checkpoint) {
 var result = JSON.parse(String(inputSemanticsChecks().resultJson()))
 result.serverTick = inputSemanticsTicks
 JsonIO.write('kubejs/processing_input_semantics_result.json', result)
 if (checkpoint) JsonIO.write('kubejs/processing_input_semantics_checkpoint.json', result)
 server.runCommandSilent('save-all flush')
 return result
}

function inputSemanticsFailure(server, error) {
 inputSemanticsReady = false
 var result = JSON.parse(String(inputSemanticsChecks().failureJson(String(error))))
 result.serverTick = inputSemanticsTicks
 JsonIO.write('kubejs/processing_input_semantics_result.json', result)
 server.runCommandSilent('save-all flush')
 console.error('[PROCESSING_INPUT_SEMANTICS] FAIL ' + JSON.stringify(result))
}

ServerEvents.recipes(event => {
 ['electric_furnace', 'integrated_ore_processor'].forEach((type, index) => {
  event.recipes.gtceu[type]('gtl_enhancedcore:input_semantics_shared_apple_' + index)
   .itemInputs('minecraft:apple').notConsumable('minecraft:stick')
   .itemOutputs('minecraft:gold_ingot').duration(400).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:input_semantics_shared_carrot_' + index)
   .itemInputs('minecraft:carrot').notConsumable('minecraft:stick')
   .itemOutputs('minecraft:diamond').duration(400).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:input_semantics_chance_' + index)
   .chancedInput('minecraft:rotten_flesh', 5000, 0)
   .itemOutputs('minecraft:emerald').duration(400).EUt(8)
 })
})

ServerEvents.loaded(event => {
 try {
  if (inputSemanticsSaved !== null && inputSemanticsSaved.phase !== 'paid_saved')
   throw new Error('Input semantics fixture checkpoint requires --fresh')
  inputSemanticsChecks().setup(event.server, inputSemanticsSaved === null, inputSemanticsMode)
  inputSemanticsReady = true
 } catch (error) {
  inputSemanticsFailure(event.server, error)
 }
})

ServerEvents.unloaded(event => {
 if (!inputSemanticsReady) return
 inputSemanticsReady = false
 var result = JSON.parse(String(inputSemanticsChecks().failureJson(
  'Server unloaded before stage completion; inspect the original Java failure in iv-runtime.log')))
 result.serverTick = inputSemanticsTicks
 result.lastScriptPhase = inputSemanticsPhase
 result.failureSnapshotSource = 'server_unloaded_without_complete'
 JsonIO.write('kubejs/processing_input_semantics_result.json', result)
 console.error('[PROCESSING_INPUT_SEMANTICS] FAIL ' + JSON.stringify(result))
})

ServerEvents.tick(event => {
 if (!inputSemanticsReady) return
 inputSemanticsTicks++
 try {
  var checks = inputSemanticsChecks()
  var recovery = Java.loadClass('com.gtl.enhancedcore.audit.ProcessingRecoveryChecks')
  recovery.supply()
  if (inputSemanticsPhase === 'setup' && inputSemanticsTicks > 100 && checks.ready()) {
   if (inputSemanticsSaved !== null) {
    checks.resumeProbability(String(JsonIO.readString('kubejs/processing_input_semantics_checkpoint.json')))
    inputSemanticsPhase = 'restart'
   } else if (inputSemanticsMode === 'probability_only') {
    checks.startProbability()
    inputSemanticsPhase = 'probability'
   } else {
    checks.startShared()
    inputSemanticsPhase = 'shared'
   }
  }
  if (inputSemanticsPhase === 'setup' && inputSemanticsTicks % 200 === 0) recovery.status()
  if (inputSemanticsPhase === 'shared') {
   checks.observeShared()
   if (checks.sharedDelivered()) {
    checks.startProbability()
    inputSemanticsPhase = 'probability'
   }
  }
  if (inputSemanticsPhase === 'probability' && checks.captureProbability()) {
   var saved = inputSemanticsWriteResult(event.server, true)
   inputSemanticsReady = false
   console.info('[PROCESSING_INPUT_SEMANTICS] COMPLETE stage=fresh paid_saved=true mode=' + inputSemanticsMode
    + ' assertions=' + saved.assertions + ' restart=false')
  }
  if (inputSemanticsPhase === 'restart') {
   if (checks.probabilityDelivered() && inputSemanticsDeliveredTick < 0) inputSemanticsDeliveredTick = inputSemanticsTicks
   if (inputSemanticsDeliveredTick >= 0 && inputSemanticsTicks - inputSemanticsDeliveredTick >= 100) {
    checks.complete(inputSemanticsTicks - inputSemanticsDeliveredTick)
    var completed = inputSemanticsWriteResult(event.server, false)
    inputSemanticsReady = false
    console.info('[PROCESSING_INPUT_SEMANTICS] COMPLETE stage=restart exact_outputs=4+4 real_remainder=2+2'
     + ' assertions=' + completed.assertions + ' restart=true')
   }
  }
  if (inputSemanticsTicks > 5000) throw new Error('Input semantics fixture timed out in phase ' + inputSemanticsPhase)
 } catch (error) {
  inputSemanticsFailure(event.server, error)
 }
})
