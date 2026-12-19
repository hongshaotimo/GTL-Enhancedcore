var nrBoolean = Java.loadClass('java.lang.Boolean')
var nrGuard = JsonIO.read('kubejs/iv_native_recovery_guard.json')
var nrEnabled = nrBoolean.getBoolean('gtl.enhancedcore.nativeRecovery') && nrGuard !== null && nrGuard.isolated === true && nrGuard.freshWorld === true && nrGuard.test === 'iv_native_recovery'
var nrReady = false, nrTicks = 0, nrChecks = 0, nrStage = 'formation', nrStageTick = 0, nrRecords = [], nrDrives = [], nrCells = [], nrReform = null
var nrCheckpoint = nrEnabled ? JsonIO.read('kubejs/iv_native_recovery_checkpoint.json') : null

function nrClass(name) { return Java.loadClass(name) }
function nrCheck(success, message) { nrChecks++; if (!success) throw new Error(message) }
function nrItem(id) { return nrClass('appeng.api.stacks.AEItemKey')['of(net.minecraft.world.item.ItemStack)'](Item.of(id)) }
function nrBlock(id) { return nrClass('net.minecraftforge.registries.ForgeRegistries').BLOCKS.getValue(new (nrClass('net.minecraft.resources.ResourceLocation'))(id)).defaultBlockState() }
function nrFixture() { return nrClass('com.gtl.enhancedcore.audit.IvNativeFixture') }
function nrBuffers() { return nrClass('com.gtl.enhancedcore.common.recipe.iv.IvBuffers') }
function nrBig(value) { return new (nrClass('java.math.BigInteger'))(String(value)) }
function nrJob(record) { return nrBuffers().state(record.buffer).jobs.get(0) }
function nrReasons(logic) {
    var reasons = logic.iv$summary().getList('reasons', 8)
    return reasons.isEmpty() ? '' : String(reasons.getString(0))
}

function nrPattern(buffer, type, input, output, slot) {
    if (input === undefined) input = 'minecraft:nether_star'
    if (output === undefined) output = 'minecraft:heart_of_the_sea'
    if (slot === undefined) slot = 0
    var GenericStack = nrClass('appeng.api.stacks.GenericStack')
    var inputs = [new GenericStack(nrItem(input), 1)]
    if (String(type.registryName.getPath()) === 'cutter') {
        var water = nrClass('appeng.api.stacks.AEFluidKey')['of(net.minecraft.world.level.material.Fluid)'](nrClass('net.minecraft.world.level.material.Fluids').WATER)
        inputs.push(new GenericStack(water, 1))
    }
    var pattern = nrClass('appeng.api.crafting.PatternDetailsHelper').encodeProcessingPattern(inputs, [new GenericStack(nrItem(output), 1)])
    nrClass('org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata').writeRecipeTypeId(pattern, type.registryName)
    buffer.getTerminalPatternInventory().setItemDirect(slot, pattern)
    return buffer.iv$realPattern(slot, pattern)
}

function nrLockRecovery(record) {
    var state = nrBuffers().state(record.buffer), logic = record.logic
    var type = record.machine.getDefinition().getRecipeTypes()[0]
    nrCheck(!logic.isLock() && logic.getLockRecipe() === null, 'Lock fixture must begin without a player-configured lock')
    logic.setWorkingEnabled(false)
    record.buffer.getSharedCatalystInventory().setStackInSlot(0, Item.of('minecraft:diamond'))
    var blockedPattern = nrPattern(record.buffer, type, 'minecraft:trident', 'minecraft:nautilus_shell', 1)
    var goodPattern = nrPattern(record.buffer, type, 'minecraft:dragon_egg', 'minecraft:ender_eye', 2)
    nrCheck(nrPush(record.buffer, blockedPattern, 1) && nrPush(record.buffer, goodPattern, 1), 'Cannot dispatch the native catalyst/lock fixture')
    var blockedTag = state.jobs.get(1).save(), goodTag = state.jobs.get(2).save()
    blockedTag.putUUID('id', nrClass('java.util.UUID').fromString('00000000-0000-0000-0000-000000000001'))
    goodTag.putUUID('id', nrClass('java.util.UUID').fromString('00000000-0000-0000-0000-000000000002'))
    var blocked = nrClass('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(blockedTag)
    var good = nrClass('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(goodTag)
    state.jobs.set(1, blocked); state.jobs.set(2, good)
    record.buffer.getSharedCatalystInventory().setStackInSlot(0, Item.empty)
    logic.setLock(true)
    logic.setWorkingEnabled(true)
    for (var attempt = 0; attempt < 4 && !good.active() && good.completedOperations === 0; attempt++) { nrFill(record); logic.serverTick() }
    nrCheck(blocked.remaining === 1 && !blocked.active() && !blocked.halted, 'Missing native catalyst consumed or halted the first order')
    nrCheck(good.remaining === 0 && (good.active() || good.completedOperations === 1) && !good.halted,
        'Missing first-order catalyst permanently blocked the valid second order')
    nrCheck(logic.getLockRecipe() !== null && logic.getLockRecipe().id.equals(good.recipe.id), 'Native empty lock captured an order that never committed')
    var preserved = String(logic.getLockRecipe().id), held = nrJob(record).elapsed
    nrFill(record); logic.serverTick()
    nrCheck(String(logic.getLockRecipe().id) === preserved && nrJob(record).elapsed === held, 'A configured native lock was overwritten or bypassed')
    logic.setLock(false); logic.setLockRecipe(null)
    nrClass('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').cancel(record.buffer, 1)
    nrClass('com.gtl.enhancedcore.common.recipe.iv.IvCancellation').resume(record.buffer)
    nrCheck(blocked.cancelledOperations === 1 && blocked.refunds.isEmpty() && !state.jobs.contains(blocked)
        && good.cancelledOperations === 0 && state.jobs.size() === 1 + (state.jobs.contains(good) ? 1 : 0),
        'The blocked native lock order did not refund safely')
    record.lockRecovery = true
    console.info('[NATIVE_RECOVERY] LOCK_PASS ' + record.name)
}

function nrPush(buffer, pattern, operations) {
    var holders = []
    pattern.getInputs().forEach(function(input) {
        var counter = new (nrClass('appeng.api.stacks.KeyCounter'))()
        counter.add(input.getPossibleInputs()[0].what(), input.getMultiplier() * operations)
        holders.push(counter)
    })
    return buffer.pushPattern(pattern, holders)
}

function nrHaltedIsolation(record) {
    var state = nrBuffers().state(record.buffer), held = nrJob(record), logic = record.logic
    var capacity = held.nativeCapacity, elapsed = held.elapsed, left = String(held.energyLeft)
    var completion = String(held.save().getList('completion', 10))
    logic.setWorkingEnabled(false)
    held.halted = true
    held.error = 'gtl_enhancedcore.diagnostic.iv_failure'
    held.nativeCapacity = nrClass('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope').budget(record.machine)
    var pattern = nrPattern(record.buffer, record.machine.getDefinition().getRecipeTypes()[0], 'minecraft:dragon_egg', 'minecraft:ender_eye', 3)
    nrCheck(nrPush(record.buffer, pattern, 1), 'Cannot dispatch the native halted-order isolation fixture')
    var accepted = state.jobs.get(state.jobs.size() - 1)
    logic.setWorkingEnabled(true)
    for (var attempt = 0; attempt < 4 && !accepted.active() && accepted.completedOperations === 0; attempt++) { nrFill(record); logic.serverTick() }
    nrCheck(accepted.remaining === 0 && (accepted.active() || accepted.completedOperations === 1) && !accepted.halted,
        'A halted native order retained the entire scheduling budget')
    nrCheck(held.halted && held.elapsed === elapsed && String(held.energyLeft) === left
        && String(held.save().getList('completion', 10)) === completion, 'Fault isolation altered a stopped native committed batch')
    held.nativeCapacity = capacity
    held.halted = false
    held.error = ''
    record.buffer.markDirty()
    record.haltedIsolation = true
    console.info('[NATIVE_RECOVERY] HALTED_ISOLATION_PASS ' + record.name)
}

function nrFill(record) {
    if (record.wireless !== null) {
        record.wireless.online = true
        record.wireless.available = nrBig('1000000000000000000000000000000000000')
    } else {
        var energy = record.machine.getEnergyContainer()
        energy.addEnergy(energy.getEnergyCapacity())
    }
}

function nrEmpty(record) {
    if (record.wireless !== null) record.wireless.available = nrBig(0)
    else {
        var energy = record.machine.getEnergyContainer()
        energy.removeEnergy(energy.getEnergyStored())
    }
}

function nrTransition(stage) { nrStage = stage; nrStageTick = nrTicks }

if (nrEnabled) {
    ServerEvents.recipes(function(event) {
        var registered = {}
        nrClass('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope').NATIVE_IDS.forEach(function(name) {
            var definition = nrClass('com.gregtechceu.gtceu.api.registry.GTRegistries').MACHINES.get(new (nrClass('net.minecraft.resources.ResourceLocation'))('gtceu', name))
            definition.getRecipeTypes().forEach(function(type) {
                var key = String(type.registryName.getPath())
                if (registered[key]) return
                registered[key] = true
                var recipe = event.recipes.gtceu[key]('gtl_enhancedcore:iv_native_recovery_' + key)
                    .itemInputs('minecraft:nether_star').itemOutputs('minecraft:heart_of_the_sea').duration(800).EUt(2048)
                var blocked = event.recipes.gtceu[key]('gtl_enhancedcore:iv_native_recovery_lock_bad_' + key)
                    .itemInputs('minecraft:trident').notConsumable('minecraft:diamond').itemOutputs('minecraft:nautilus_shell').duration(800).EUt(2048)
                var good = event.recipes.gtceu[key]('gtl_enhancedcore:iv_native_recovery_lock_good_' + key)
                    .itemInputs('minecraft:dragon_egg').itemOutputs('minecraft:ender_eye').duration(800).EUt(2048)
                if (key === 'cutter') { recipe.inputFluids('minecraft:water 1'); blocked.inputFluids('minecraft:water 1'); good.inputFluids('minecraft:water 1') }
            })
        })
    })

    ServerEvents.loaded(function(event) {
        try {
            nrCheck(nrGuard.freshWorld === true, 'The native recovery fixture requires a disposable fresh world')
            nrCheck(nrCheckpoint === null || nrCheckpoint.phase === 'await_restart', 'Use a fresh fixture, or the pending restart checkpoint')
            nrFixture().setup(event.server.overworld())
            nrReady = true
            JsonIO.write('kubejs/iv_native_recovery_result.json', {status: 'RUNNING', phase: nrStage, checks: nrChecks})
        } catch (failure) {
            JsonIO.write('kubejs/iv_native_recovery_result.json', {status: 'FAIL', phase: 'setup', error: String(failure), checks: nrChecks})
            console.error('[NATIVE_RECOVERY] FAIL setup ' + failure)
            console.error(failure.stack)
        }
    })

    ServerEvents.tick(function(event) {
        if (!nrReady) return
        nrTicks++
        try {
            var fixture = nrFixture(), buffers = nrBuffers(), world = event.server.overworld()
            if (nrTicks > 12000) throw new Error('Native recovery test timeout in ' + nrStage)
            if (nrStage === 'formation') {
                var formed = true
                fixture.MACHINES.forEach(function(machine) { if (!machine.isRecipeLogicAvailable()) formed = false })
                if (!formed || nrTicks < 80) return
                nrCheck(fixture.MACHINES.size() > 0 && fixture.MACHINES.size() === fixture.BUFFERS.size(), 'Native fixture inventory mismatch')
                for (var index = 0; index < fixture.MACHINES.size(); index++) {
                    var machine = fixture.MACHINES.get(index), buffer = fixture.BUFFERS.get(index), logic = machine.getRecipeLogic()
                    nrCheck(buffers.bind(buffer, machine), 'Native buffer binding failed: ' + machine.getDefinition().getId())
                    var drivePosition
                    if (nrCheckpoint === null) {
                        nrCheck(buffers.state(buffer).jobs.isEmpty(), 'Fresh fixture already has native orders')
                        logic.setWorkingEnabled(false)
                        var networkPosition = fixture.networkPosition(buffer)
                        drivePosition = networkPosition.above()
                        world.setBlock(networkPosition, nrBlock('ae2:creative_energy_cell'), 3)
                        world.setBlock(drivePosition, nrBlock('ae2:drive'), 3)
                        world.getBlockEntity(drivePosition).getInternalInventory().setItemDirect(0, Item.of('ae2:item_storage_cell_256k'))
                        world.getBlockEntity(drivePosition).getInternalInventory().setItemDirect(1, Item.of('ae2:fluid_storage_cell_256k'))
                    } else {
                        var savedNetwork = nrCheckpoint.records[index]
                        nrCheck(savedNetwork.machine === String(machine.getDefinition().getId()) && savedNetwork.drive !== undefined
                            && savedNetwork.drive.length === 3, 'Restart checkpoint lacks the original drive address')
                        drivePosition = new (nrClass('net.minecraft.core.BlockPos'))(savedNetwork.drive[0], savedNetwork.drive[1], savedNetwork.drive[2])
                    }
                    var drive = world.getBlockEntity(drivePosition)
                    nrCheck(drive !== null, 'Native fixture drive is missing at its saved address: ' + drivePosition)
                    nrDrives.push(drive)
                    var wireless = null
                    if (nrClass('com.gtl.enhancedcore.common.recipe.iv.IvMachineScope').batching(machine) && machine instanceof nrClass('com.gtladd.gtladditions.api.machine.IWirelessElectricMultiblockMachine')) wireless = fixture.attachWireless(machine)
                    nrRecords.push({machine: machine, buffer: buffer, logic: logic, wireless: wireless,
                        drivePosition: drivePosition, name: String(machine.getDefinition().getId())})
                }
                nrTransition('network')
                return
            }
            if (nrStage === 'network') {
                if (nrTicks - nrStageTick < 40) return
                var online = true
                nrRecords.forEach(function(record) { if (!record.buffer.getMainNode().isActive()) online = false })
                if (!online) return
                if (nrCheckpoint !== null) {
                    nrCheck(nrCheckpoint.records.length === nrRecords.length, 'Restart checkpoint machine count changed')
                    for (var index = 0; index < nrRecords.length; index++) {
                        var record = nrRecords[index], saved = nrCheckpoint.records[index], job = nrJob(record)
                        nrCheck(record.name === saved.machine && String(job.id) === saved.id, 'Restart changed native order identity')
                        nrCheck(!record.logic.isWorkingEnabled(), 'Real server restart lost the operator pause switch: ' + record.name)
                        nrCheck(String(job.energyLeft) === saved.energyLeft && job.elapsed === saved.elapsed, 'Real restart changed the paid ledger: ' + record.name)
                        nrCheck(String(job.parallel) === saved.parallel && String(job.remaining) === saved.remaining, 'Real restart changed material operation counts')
                        nrCheck(String(job.save().getList('completion', 10)) === saved.completion, 'Real restart rerolled retained native products')
                        record.lockRecovery = saved.emptyLockRecovery === true
                        record.haltedIsolation = saved.haltedOrderIsolation === true
                        nrFill(record)
                        console.info('[NATIVE_RECOVERY] RESTART_PASS ' + record.name)
                    }
                    nrTransition('remove_cells')
                } else nrTransition('recovery')
                return
            }
            if (nrStage === 'recovery') {
                for (var index = 0; index < nrRecords.length; index++) {
                    var record = nrRecords[index], logic = record.logic, state = buffers.state(record.buffer)
                    var pattern = nrPattern(record.buffer, record.machine.getDefinition().getRecipeTypes()[0])
                    nrEmpty(record)
                    nrCheck(nrPush(record.buffer, pattern, 72), 'Native recovery dispatch rejected: ' + record.name + ' ' + state.message)
                    var job = nrJob(record), input = String(job.save().getList('input', 10))
                    logic.setWorkingEnabled(true)
                    for (var retry = 0; retry < 8; retry++) logic.serverTick()
                    nrCheck(!job.active() && job.remaining === 72 && job.completion.isEmpty(), 'Unfunded startup consumed native materials: ' + record.name)
                    nrCheck(String(job.save().getList('input', 10)) === input, 'Unfunded startup changed physical inputs')
                    nrCheck(!logic.iv$details().isEmpty(), 'Unfunded startup has no component rejection reason')
                    var unfundedReason = nrReasons(logic)
                    nrCheck(unfundedReason.indexOf('iv_native_power') >= 0 || unfundedReason.indexOf('iv_native_wireless_energy') >= 0
                        || unfundedReason.indexOf('iv_native_wireless_offline') >= 0,
                        'Unfunded startup did not reach the actual power gate: ' + record.name + ' ' + unfundedReason)
                    nrFill(record)
                    if (record.name === 'gtceu:advanced_vacuum_drying_furnace') {
                        job.recipe.data.putInt('ebf_temp', 999999)
                        logic.serverTick()
                        nrCheck(!job.active() && job.remaining === 72, 'Native temperature gate consumed rejected inputs')
                        nrCheck(nrReasons(logic).indexOf('iv_native_temperature') >= 0,
                            'Native temperature rejection lost required/actual detail: ' + nrReasons(logic))
                        var temperatureReason = JSON.parse(nrReasons(logic))
                        var actualTemperature = record.machine.getCoilType().getCoilTemperature() + 100 * Math.max(0, record.machine.getTier() - 2)
                        nrCheck(temperatureReason['with'].length === 2 && Number(temperatureReason['with'][0]) === 999999
                            && Number(temperatureReason['with'][1]) === Number(actualTemperature), 'Native temperature reason reported incorrect values')
                        nrCheck(String(job.save().getList('input', 10)) === input, 'Temperature rejection changed physical native inputs')
                        job.recipe.data.remove('ebf_temp')
                    }
                    if (record.name === 'gtceu:suprachronal_assembly_line') {
                        var research = new (nrClass('com.gregtechceu.gtceu.api.recipe.ResearchData'))()
                        research.add(new (nrClass('com.gregtechceu.gtceu.api.recipe.ResearchData$ResearchEntry'))('gtl_enhancedcore:native_recovery_missing_research', Item.of('minecraft:paper')))
                        job.recipe.conditions.add(new (nrClass('com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition'))(research))
                        logic.serverTick()
                        nrCheck(!job.active() && job.remaining === 72, 'Native research gate consumed rejected inputs')
                        nrCheck(nrReasons(logic).indexOf('iv_native_research_') >= 0, 'Native research rejection lost its missing-hatch/data detail')
                        job.recipe.conditions.clear()
                    }
                    if (record.name === 'gtceu:advanced_vacuum_drying_furnace') nrLockRecovery(record)
                    logic.serverTick()
                    nrCheck(job.active() && job.elapsed === 1 && !job.halted, 'Funded native order did not start without restart: ' + record.name)
                    if (record.name === 'gtceu:advanced_vacuum_drying_furnace') {
                        nrHaltedIsolation(record)
                    }
                    var elapsed = job.elapsed, left = String(job.energyLeft), completion = String(job.save().getList('completion', 10))
                    logic.setWorkingEnabled(false)
                    nrClass('com.gtl.enhancedcore.audit.IvNativeRecoveryChecks').seedFailedCache(logic, job.recipe)
                    nrCheck(!logic.checkMatchedRecipeAvailable(job.recipe), 'Native failed-match cache entered shared execution')
                    logic.resetRecipeLogic()
                    nrCheck(!logic.isWorkingEnabled(), 'Native resetRecipeLogic lost operator pause: ' + record.name)
                    for (var retry = 0; retry < 8; retry++) logic.serverTick()
                    nrCheck(job.elapsed === elapsed && String(job.energyLeft) === left, 'Paused native reset advanced or repaid the batch')
                    nrCheck(logic.lastFailedMatches === null, 'Native publication retained the shared failed-match cache')
                    var snapshot = job.save()
                    state.jobs.set(0, nrClass('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(snapshot))
                    job = nrJob(record)
                    nrCheck(job.save().equals(snapshot), 'Native paid snapshot NBT round-trip changed')
                    logic.setWorkingEnabled(true)
                    nrEmpty(record)
                    if (record.wireless !== null) record.wireless.online = false
                    for (var retry = 0; retry < 8; retry++) logic.serverTick()
                    nrCheck(job.elapsed === elapsed && String(job.energyLeft) === left && String(job.save().getList('completion', 10)) === completion,
                        'Native power interruption changed paid progress or committed products')
                    nrFill(record)
                    var originalTick = job.nativeRecipe
                    job.nativeRecipe = originalTick.copy()
                    var computation = fixture.attachComputation(record.machine)
                    nrClass('com.gtl.enhancedcore.audit.IvNativeRecoveryChecks').requireComputation(job.nativeRecipe, 16)
                    for (var retry = 0; retry < 8; retry++) logic.serverTick()
                    nrCheck(job.elapsed === elapsed && String(job.energyLeft) === left && computation.paid === 0,
                        'Native missing computation advanced or charged the batch')
                    nrCheck(nrReasons(logic).toLowerCase().indexOf('cwu') >= 0, 'Native CWU rejection discarded its capability component')
                    job.nativeRecipe = originalTick
                    logic.setWorkingEnabled(false)
                    nrCheck(!job.halted, 'Transient native outage became a persisted fault')
                    console.info('[NATIVE_RECOVERY] RECOVERY_PASS ' + record.name)
                }
                if (nrBoolean.getBoolean('gtl.enhancedcore.nativeRecoveryCheckpoint')) {
                    var checkpoint = []
                    nrRecords.forEach(function(record) {
                        var job = nrJob(record)
                        checkpoint.push({machine: record.name, id: String(job.id), energyLeft: String(job.energyLeft), elapsed: job.elapsed,
                            drive: [record.drivePosition.getX(), record.drivePosition.getY(), record.drivePosition.getZ()],
                            parallel: String(job.parallel), remaining: String(job.remaining), completion: String(job.save().getList('completion', 10)),
                            emptyLockRecovery: record.lockRecovery === true, haltedOrderIsolation: record.haltedIsolation === true})
                    })
                    JsonIO.write('kubejs/iv_native_recovery_checkpoint.json', {phase: 'await_restart', records: checkpoint, checks: nrChecks})
                    JsonIO.write('kubejs/iv_native_recovery_result.json', {status: 'AWAIT_RESTART', checks: nrChecks})
                    console.info('[NATIVE_RECOVERY] CHECKPOINT saved; restart this isolated server unchanged')
                    nrReady = false
                    event.server.runCommandSilent('save-all flush')
                    event.server.runCommandSilent('stop')
                    return
                }
                nrTransition('remove_cells')
            }
            if (nrStage === 'remove_cells') {
                nrCells = []
                nrDrives.forEach(function(drive) {
                    nrCells.push([drive.getInternalInventory().getStackInSlot(0), drive.getInternalInventory().getStackInSlot(1)])
                    drive.getInternalInventory().setItemDirect(0, Item.empty)
                    drive.getInternalInventory().setItemDirect(1, Item.empty)
                })
                nrTransition('blocked_output')
                return
            }
            if (nrStage === 'blocked_output') {
                if (nrTicks - nrStageTick < 40) return
                for (var index = 0; index < nrRecords.length; index++) {
                    var record = nrRecords[index], state = buffers.state(record.buffer), logic = record.logic
                    logic.setWorkingEnabled(true)
                    for (var steps = 0; steps < 20000 && nrJob(record).pending.isEmpty(); steps++) {
                        nrFill(record)
                        logic.serverTick()
                    }
                    var job = nrJob(record)
                    nrCheck(!job.pending.isEmpty() && job.pendingOperations > 0, 'Native batch did not retain products without storage')
                    var remaining = job.remaining, completed = job.completedOperations, delivered = job.deliveredOperations
                    for (var retry = 0; retry < 12; retry++) logic.serverTick()
                    nrCheck(job.remaining === remaining && job.completedOperations === completed && job.deliveredOperations === delivered,
                        'Blocked output consumed more inputs or retired paid products')
                    nrCheck(nrReasons(logic).indexOf('iv_native_output') >= 0, 'Blocked native output has no detailed reason')
                    logic.setWorkingEnabled(false)
                    var snapshot = job.save()
                    state.jobs.set(0, nrClass('com.gtl.enhancedcore.common.recipe.iv.IvJob').load(snapshot))
                    nrCheck(nrJob(record).save().equals(snapshot), 'Output-wait native NBT round-trip changed')
                    nrDrives[index].getInternalInventory().setItemDirect(0, nrCells[index][0])
                    nrDrives[index].getInternalInventory().setItemDirect(1, nrCells[index][1])
                    console.info('[NATIVE_RECOVERY] OUTPUT_WAIT_PASS ' + record.name)
                }
                nrTransition('finish')
                return
            }
            if (nrStage === 'finish') {
                if (nrTicks - nrStageTick < 40) return
                var finished = true
                nrRecords.forEach(function(record) {
                    nrFill(record)
                    record.logic.setWorkingEnabled(true)
                    if (!buffers.state(record.buffer).jobs.isEmpty()) {
                        record.logic.serverTick()
                        finished = false
                    }
                })
                if (!finished) return
                nrRecords.forEach(function(record) {
                    var amount = record.buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(nrItem('minecraft:heart_of_the_sea'))
                    nrCheck(Number(amount) === 72, 'Native recovery output conservation failed: ' + record.name + ' ' + amount)
                    if (record.name === 'gtceu:advanced_vacuum_drying_furnace') {
                        var lockOutputs = record.buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(nrItem('minecraft:ender_eye'))
                        var lockRefund = record.buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(nrItem('minecraft:trident'))
                        nrCheck(Number(lockOutputs) === 2 && Number(lockRefund) === 1,
                            'Native lock/fault isolation lost valid outputs or the blocked-order refund: outputs=' + lockOutputs + ' refund=' + lockRefund)
                    }
                    nrCheck(!record.logic.isSuspend() && record.logic.iv$details().isEmpty(), 'Recovered native controller retains a stale refusal')
                    record.logic.setWorkingEnabled(false)
                })
                var actor = nrRecords[0], energyPart = null
                actor.machine.getParts().forEach(function(part) {
                    part.getRecipeHandlers().forEach(function(handler) {
                        if (handler instanceof nrClass('com.gregtechceu.gtceu.api.capability.IEnergyContainer')) energyPart = part
                    })
                })
                nrCheck(energyPart !== null, 'Cannot locate the real energy hatch for structure recovery')
                nrReform = {record: actor, position: energyPart.self().getPos(), block: world.getBlockState(energyPart.self().getPos())}
                world.setBlock(nrReform.position, nrBlock('minecraft:air'), 3)
                nrTransition('invalidated')
                return
            }
            if (nrStage === 'invalidated') {
                if (nrReform.record.machine.isRecipeLogicAvailable()) return
                nrReform.record.logic.serverTick()
                nrCheck(!nrReform.record.logic.isWorkingEnabled(), 'Physical hatch removal reset the operator pause')
                nrCheck(nrReasons(nrReform.record.logic).indexOf('iv_native_loading') >= 0, 'Unloaded native capabilities have no recoverable-state reason')
                world.setBlock(nrReform.position, nrReform.block, 3)
                nrTransition('reformed')
                return
            }
            if (nrStage === 'reformed') {
                var actor = nrReform.record
                if (!actor.machine.isRecipeLogicAvailable() || nrTicks - nrStageTick < 8) return
                nrCheck(!actor.logic.isWorkingEnabled(), 'Physical structure reformation silently resumed a paused controller')
                nrCheck(buffers.bind(actor.buffer, actor.machine), 'Reformed native buffer retained a stale controller binding')
                var pattern = nrPattern(actor.buffer, actor.machine.getDefinition().getRecipeTypes()[0])
                nrCheck(nrPush(actor.buffer, pattern, 3), 'Reformed native controller rejects a new isolated dispatch')
                actor.logic.setWorkingEnabled(true)
                nrTransition('final_order')
                return
            }
            if (nrStage === 'final_order') {
                var actor = nrReform.record
                nrFill(actor)
                actor.logic.serverTick()
                if (!buffers.state(actor.buffer).jobs.isEmpty()) return
                var amount = actor.buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(nrItem('minecraft:heart_of_the_sea'))
                nrCheck(Number(amount) === 75, 'Post-reformation native order lost or duplicated products')
                var results = []
                nrRecords.forEach(function(record) {
                    results.push({machine: record.name, jobs: buffers.state(record.buffer).jobs.size(),
                        emptyLockRecovery: record.lockRecovery === true, haltedOrderIsolation: record.haltedIsolation === true,
                        outputs: String(record.buffer.getGrid().getStorageService().getInventory().getAvailableStacks().get(nrItem('minecraft:heart_of_the_sea')))})
                })
                JsonIO.write('kubejs/iv_native_recovery_result.json', {status: 'PASS', checks: nrChecks, ticks: nrTicks,
                    realServerRestart: nrCheckpoint !== null, physicalHatchRecovery: true, machines: results})
                if (nrCheckpoint !== null) JsonIO.write('kubejs/iv_native_recovery_checkpoint.json', {phase: 'complete'})
                console.info('[NATIVE_RECOVERY] COMPLETE checks=' + nrChecks + ' machines=' + results.length + ' realServerRestart=' + (nrCheckpoint !== null))
                nrReady = false
            }
        } catch (failure) {
            nrReady = false
            var diagnostics = []
            nrRecords.forEach(function(record) {
                try {
                    var jobs = nrBuffers().state(record.buffer).jobs
                    diagnostics.push({machine: record.name, logic: String(record.logic.getClass().getName()),
                        message: String(record.logic.iv$message()), summary: String(record.logic.iv$summary()),
                        firstJob: jobs.isEmpty() ? null : String(jobs.get(0).save())})
                } catch (snapshotFailure) { diagnostics.push({machine: record.name, snapshotError: String(snapshotFailure)}) }
            })
            nrRecords.forEach(function(record) { record.logic.setWorkingEnabled(false) })
            JsonIO.write('kubejs/iv_native_recovery_result.json', {status: 'FAIL', phase: nrStage, checks: nrChecks,
                error: String(failure), diagnostics: diagnostics})
            console.error('[NATIVE_RECOVERY] FAIL ' + nrStage + ' ' + failure)
            console.error(failure.stack)
        }
    })
}
