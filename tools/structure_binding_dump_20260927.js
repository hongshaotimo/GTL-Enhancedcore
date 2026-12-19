// Original installed predicates, before this upgrade's geometry is imported.
ServerEvents.loaded(event => {
 try {
  Java.loadClass('com.gtl.enhancedcore.audit.StructureUpgradeBindings').captureSeptember27()
  console.info('[STRUCTURE_BINDINGS] COMPLETE')
 } catch (error) {
  console.error('[STRUCTURE_BINDINGS] FAIL ' + error)
  console.error(error.stack)
 }
})
