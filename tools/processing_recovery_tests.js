// priority: -100001
var processingReady = false, processingTicks = 0, processingStart = -1
var processingSaved = JsonIO.read('kubejs/processing_recovery_checkpoint.json')
ServerEvents.recipes(event => {
 ['electric_furnace', 'integrated_ore_processor'].forEach((type, index) => {
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_low_' + index)
   .itemInputs('minecraft:apple').itemOutputs('minecraft:gold_ingot').duration(10).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_carrot_' + index)
   .itemInputs('minecraft:carrot').itemOutputs('minecraft:gold_ingot').duration(10).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_shared_first_' + index)
   .itemInputs('minecraft:melon_slice').itemOutputs('minecraft:gold_ingot').duration(10).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_shared_second_' + index)
   .itemInputs('minecraft:melon_slice').itemOutputs('minecraft:iron_ingot').duration(10).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_probability_' + index)
   .itemInputs('minecraft:rotten_flesh').itemOutputs('minecraft:gold_ingot')
   .chancedOutput('minecraft:diamond', 5000, 0).duration(10).EUt(8)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_rejected_leaf_' + index)
   .itemInputs('minecraft:apple').itemOutputs('minecraft:diamond').duration(10).EUt(8192)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_voltage_' + index)
   .itemInputs('minecraft:beetroot').itemOutputs('minecraft:diamond').duration(10).EUt(8192)
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_dimension_' + index)
   .itemInputs('minecraft:potato').itemOutputs('minecraft:diamond').duration(10).EUt(8).dimension('minecraft:the_nether')
 })
})
ServerEvents.loaded(event => {
 try {
  var checks = Java.loadClass('com.gtl.enhancedcore.audit.ProcessingRecoveryChecks')
  checks.setup(event.server, processingSaved === null)
  if (processingSaved !== null && processingSaved.chanceFurnace !== undefined)
   checks.verifySavedChance(processingSaved.chanceFurnace, processingSaved.chanceOre)
  processingReady = true
 } catch (error) {
  console.error('[PROCESSING_RECOVERY] FAIL setup ' + error)
  console.error(error.stack)
 }
})
ServerEvents.tick(event => {
 if (!processingReady) return
 processingTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.ProcessingRecoveryChecks')
 try {
  if (processingStart < 0 && processingTicks > 100 && checks.ready()) {
   checks.startBlocked()
   processingStart = processingTicks
  }
  if (processingStart < 0 && processingTicks % 200 === 0) checks.status()
  if (processingStart >= 0) {
   checks.supply()
   var elapsed = processingTicks - processingStart
   if (elapsed === 60) checks.checkBlocked()
   if (elapsed === 220) checks.checkNormal()
   if (elapsed === 300) checks.checkVoltage()
   if (elapsed === 380) checks.checkCondition()
   if (elapsed === 600) checks.startAdmission()
   if (elapsed === 760) checks.checkJointOutput()
   if (elapsed === 900) checks.checkJointRecovery()
   if (elapsed === 1040) checks.checkSharedInputs()
   if (elapsed === 1180) checks.checkChanceOutputs()
   if (elapsed === 1360) {
    processingReady = false
    var assertions = checks.complete()
    JsonIO.write('kubejs/processing_recovery_checkpoint.json', {
     passed:true, assertions:assertions, restart:processingSaved !== null,
     chanceFurnace:checks.chanceCount(0), chanceOre:checks.chanceCount(1)
    })
    event.server.runCommandSilent('save-all flush')
    console.info('[PROCESSING_RECOVERY] COMPLETE assertions=' + assertions + ' restart=' + (processingSaved !== null))
   }
  }
  if (processingTicks > 2000) throw new Error('Processing structure/recovery timeout')
 } catch (error) {
  processingReady = false
  console.error('[PROCESSING_RECOVERY] FAIL tick=' + processingTicks + ' ' + error)
  console.error(error.stack)
 }
})
