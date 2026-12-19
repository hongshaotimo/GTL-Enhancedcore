// priority: -100001
ServerEvents.loaded(event => {
    event.server.scheduleInTicks(40, () => console.info('[FULLSCREEN_SERVER] READY'))
})
PlayerEvents.loggedIn(event => {
    if (String(event.player.username) !== 'PreviewAudit') return
    event.server.scheduleInTicks(20, () => event.server.runCommandSilent('gamemode spectator PreviewAudit'))
})
