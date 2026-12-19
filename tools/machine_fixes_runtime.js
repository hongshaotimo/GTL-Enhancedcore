// priority: -100001
var machineFixReady = false, machineFixTicks = 0
ServerEvents.loaded(event => { machineFixReady = true })
ServerEvents.tick(event => {
 if (!machineFixReady) return
 machineFixTicks++
 var checks = Java.loadClass('com.gtl.enhancedcore.audit.MachineFixChecks')
 try {
  if (machineFixTicks === 40) checks.setup(event.server)
  if (machineFixTicks > 100 && checks.ready()) {
   machineFixReady = false
   console.info('[MACHINE_FIX] COMPLETE checks=' + checks.run(event.server))
  }
  if (machineFixTicks % 200 === 0) checks.status()
  if (machineFixTicks > 1200) throw new Error('Machine fixes formation/network timeout')
 } catch (error) {
  machineFixReady = false
  console.error('[MACHINE_FIX] FAIL ' + error)
  console.error(error.stack)
 }
})
