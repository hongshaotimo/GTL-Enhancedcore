// priority: -100001
var paidReady = false, paidTicks = 0, paidStart = -1, paidBlockTick = -1
var paidSaved = JsonIO.read('kubejs/processing_paid_checkpoint.json')
ServerEvents.recipes(event => {
 ['electric_furnace', 'integrated_ore_processor'].forEach((type, index) => {
  event.recipes.gtceu[type]('gtl_enhancedcore:processing_wait_probability_' + index)
   .itemInputs('minecraft:rotten_flesh').itemOutputs('minecraft:gold_ingot')
   .chancedOutput('minecraft:diamond', 5000, 0).duration(10).EUt(8)
 })
})
ServerEvents.loaded(event => {
 try {
  if (paidSaved !== null && paidSaved.phase !== 'waiting') throw new Error('Completed paid fixture requires --fresh')
  Java.loadClass('com.gtl.enhancedcore.audit.ProcessingRecoveryChecks').setupPaid(event.server, paidSaved === null)
  paidReady = true
 } catch (error) {
  console.error('[PROCESSING_RECOVERY] FAIL paid setup ' + error)
 }
})
ServerEvents.tick(event => {
 if (!paidReady) return
 paidTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.ProcessingRecoveryChecks')
 try {
  checks.supply()
  if (paidStart < 0 && paidTicks > 100 && checks.ready()) {
   paidStart = paidTicks
   if (paidSaved === null) checks.startPaidBatch()
   else checks.resumePaidBatch(paidSaved.furnaceGold, paidSaved.furnaceDiamond, paidSaved.oreGold, paidSaved.oreDiamond)
  }
  if (paidStart < 0 && paidTicks % 200 === 0) checks.status()
  if (paidStart >= 0 && paidSaved === null) {
   if (paidBlockTick < 0 && checks.blockPaidOutputs()) paidBlockTick = paidTicks
   if (paidBlockTick >= 0 && paidTicks - paidBlockTick >= 80) {
    checks.verifyPaidWaiting()
    JsonIO.write('kubejs/processing_paid_checkpoint.json', {
     phase:'waiting', furnaceGold:checks.paidGold(0), furnaceDiamond:checks.paidDiamond(0),
     oreGold:checks.paidGold(1), oreDiamond:checks.paidDiamond(1)
    })
    paidReady = false
    event.server.runCommandSilent('save-all flush')
    console.info('[PROCESSING_RECOVERY] COMPLETE paid_output_wait_saved restart=false')
   }
  } else if (paidStart >= 0 && paidTicks - paidStart >= 200) {
   var assertions = checks.completePaidBatch()
   paidReady = false
   JsonIO.write('kubejs/processing_paid_checkpoint.json', {phase:'complete', passed:true, assertions:assertions, restart:true})
   event.server.runCommandSilent('save-all flush')
   console.info('[PROCESSING_RECOVERY] COMPLETE paid_restart_inventory_probability assertions=' + assertions)
  }
  if (paidTicks > 2000) throw new Error('Paid processing structure/recovery timeout')
 } catch (error) {
  paidReady = false
  console.error('[PROCESSING_RECOVERY] FAIL paid tick=' + paidTicks + ' ' + error)
 }
})
