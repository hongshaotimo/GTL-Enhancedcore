// Real original assembly-line structure and recipe lifecycle, only in the isolated audit fixture.
ServerEvents.loaded(event => {
  try {
    var Checks = Java.loadClass('com.gtl.enhancedcore.audit.AssemblyLineParallelChecks')
    var baseline = false
    console.info('[ASSEMBLY_PARALLEL] COMPLETE ' + Checks.run(event.server.overworld(), baseline))
  } catch (error) {
    console.error('[ASSEMBLY_PARALLEL] FAIL ' + error)
    console.error(error.stack)
  }
})
