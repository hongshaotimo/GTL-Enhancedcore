// priority: -100001
ServerEvents.loaded(event => {
    event.server.runCommandSilent('forceload add 0 0')
    event.server.scheduleInTicks(40, () => {
        const placed = event.server.runCommandSilent('setblock 0 150 0 gtl_enhancedcore:infinity_singularity_compressor')
        if (placed !== 1) {
            console.error('[PREVIEW_SERVER] FAIL controller placement result=' + placed)
            return
        }
        const external = event.server.runCommandSilent('setblock 8 150 0 gtladditions:nexus_satellite_factory_mk1')
        const small = event.server.runCommandSilent('setblock 16 150 0 gtceu:coke_oven')
        if (external !== 1 || small !== 1) {
            console.error('[PREVIEW_SERVER] FAIL extra controllers external=' + external + ' small=' + small)
            return
        }
        console.info('[PREVIEW_SERVER] READY controller_placed=' + placed)
    })
})
PlayerEvents.loggedIn(event => {
    if (String(event.player.username) !== 'PreviewAudit') return
    event.server.scheduleInTicks(20, () => {
        const mode = event.server.runCommandSilent('gamemode spectator PreviewAudit')
        const moved = event.server.runCommandSilent('tp PreviewAudit -35 180 -35 -45 20')
        console.info('[PREVIEW_SERVER] CAMERA mode=' + mode + ' moved=' + moved)
    })
})
