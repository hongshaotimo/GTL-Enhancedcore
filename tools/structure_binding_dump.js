// Only run in the isolated audit server before importing the new geometry.
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.StructureUpgradeBindings').capture()
  console.info('[STRUCTURE_BINDINGS] COMPLETE')
 } catch (error) {
  console.error('[STRUCTURE_BINDINGS] FAIL ' + error)
  console.error(error.stack)
 }
})
