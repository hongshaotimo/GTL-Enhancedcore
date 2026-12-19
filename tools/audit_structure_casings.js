ServerEvents.loaded(event => {
    Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').selectPalettes()
})
ServerEvents.tick(event => {
    if (global.casingAuditDone) return
    try {
        if (Java.loadClass('com.gtl.enhancedcore.audit.GtlStructureChecks').step(event.server)) {
            global.casingAuditDone = true
            console.info('[CASING_AUDIT] COMPLETE')
        }
    } catch (error) {
        global.casingAuditDone = true
        console.error('[CASING_AUDIT] FAIL ' + error)
        console.error(error.stack)
    }
})
