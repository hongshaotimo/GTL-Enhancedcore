var placementProbeEnabled = false
var placementProbeTicks = 0
var placementProbeRequest = null
var placementClaimPrepared = false
var placementOwnedChunks = []

function releasePlacementChunks(world) {
 var ChunkPos = Java.loadClass('net.minecraft.world.level.ChunkPos')
 for (var chunkIndex = 0; chunkIndex < placementOwnedChunks.length; chunkIndex++) {
  var chunk = placementOwnedChunks[chunkIndex]
  world.setChunkForced(chunk.x, chunk.z, chunk.previous)
  if (Boolean(world.getForcedChunks().contains(ChunkPos.asLong(chunk.x, chunk.z))) !== chunk.previous) {
   throw new Error('Owned placement chunk force state was not restored')
  }
 }
 placementOwnedChunks = []
}

ServerEvents.loaded(event => {
 try {
  var game = String(Java.loadClass('dev.latvian.mods.kubejs.KubeJS').getGameDirectory()
   .toAbsolutePath().normalize()).replace(/\\/g, '/').toLowerCase()
  if (game !== 'c:/idea/gtl-enhancedcore/_audit/functional-placement-20260930') {
   console.info('[PLACEMENT_SAFETY] SKIP isolated directory guard')
   return
  }
  placementProbeRequest = JsonIO.read('kubejs/placement_request.json')
  if (!placementProbeRequest || Number(placementProbeRequest.schema) !== 1 || !placementProbeRequest.nonce) {
   throw new Error('Missing placement request identity')
  }
  var world = event.server.overworld()
  var BlockPos = Java.loadClass('net.minecraft.core.BlockPos')
  var ChunkPos = Java.loadClass('net.minecraft.world.level.ChunkPos')
  var chunks = [{ x: 34, z: 0 }, { x: 35, z: 0 }]
  for (var chunkIndex = 0; chunkIndex < chunks.length; chunkIndex++) {
   var chunk = chunks[chunkIndex]
   chunk.previous = Boolean(world.getForcedChunks().contains(ChunkPos.asLong(chunk.x, chunk.z)))
   placementOwnedChunks.push(chunk)
   world.setChunkForced(chunk.x, chunk.z, true)
   world.getChunkAt(new BlockPos(chunk.x * 16, 90, chunk.z * 16))
  }
  if (String(placementProbeRequest.includeClaim) === 'true') {
   Java.loadClass('com.gtl.enhancedcore.audit.ClaimReplacementChecks').prepare(event.server)
   placementClaimPrepared = true
  }
  placementProbeEnabled = true
  placementProbeTicks = 0
 } catch (error) {
  if (placementClaimPrepared) Java.loadClass('com.gtl.enhancedcore.audit.ClaimReplacementChecks').cleanup()
  if (typeof world !== 'undefined' && placementOwnedChunks.length > 0) releasePlacementChunks(world)
  JsonIO.write('kubejs/placement_result.json', { schema: 1, status: 'FAIL', error: String(error), stack: String(error.stack) })
  console.error('[PLACEMENT_SAFETY] FAIL setup ' + error)
  console.error(error.stack)
 }
})

ServerEvents.tick(event => {
 if (!placementProbeEnabled || ++placementProbeTicks < 40) return
 placementProbeEnabled = false
 var resonatorPos = null
 var waitingForChunks = false
 var placementResult = null
 var world = event.server.overworld()
 try {
  var BlockPos = Java.loadClass('net.minecraft.core.BlockPos')
  if (!world.isPositionEntityTicking(new BlockPos(544, 90, 0))
      || !world.isPositionEntityTicking(new BlockPos(560, 90, 8))) {
   if (placementProbeTicks < 200) {
    waitingForChunks = true
    placementProbeEnabled = true
    return
   }
   throw new Error('Owned placement fixture chunks never became entity-ticking')
  }
  var replacementChecks = Number(Java.loadClass('com.gtl.enhancedcore.audit.BlockReplacementSafetyChecks').run(event.server))
  var ResourceLocation = Java.loadClass('net.minecraft.resources.ResourceLocation')
  var Registries = Java.loadClass('net.minecraftforge.registries.ForgeRegistries')
  resonatorPos = new BlockPos(560, 90, 8)
  world.getChunkAt(resonatorPos)
  var resonator = Registries.BLOCKS.getValue(new ResourceLocation('gtl_enhancedcore', 'lv_crystal_resonator'))
  if (resonator === null || !world.setBlock(resonatorPos, resonator.defaultBlockState(), 3)) {
   throw new Error('Cannot place actual registered resonator')
  }
  var resonatorChecks = Number(Java.loadClass('com.gtl.enhancedcore.audit.ResonatorPlacementSafetyChecks').run(world, resonatorPos))
  var claimChecks = placementClaimPrepared
   ? Number(Java.loadClass('com.gtl.enhancedcore.audit.ClaimReplacementChecks').run(event.server)) : 0
  placementResult = {
   schema: 1, status: 'PASS', nonce: String(placementProbeRequest.nonce), phase: Number(placementProbeRequest.phase),
   candidateSha256: String(placementProbeRequest.candidateSha256), auditSha256: String(placementProbeRequest.auditSha256),
   checks: replacementChecks + resonatorChecks + claimChecks,
   replacementChecks: replacementChecks, resonatorChecks: resonatorChecks, claimChecks: claimChecks,
   includeClaim: String(placementProbeRequest.includeClaim) === 'true', playerInstanceModified: false,
   fixtureEntityTicking: true, forcedChunkStateRestored: false,
   context: 'real Forge placement and entity events; visible and hidden entity ownership; full barrel NBT; actual FTB terminal'
  }
 } catch (error) {
  placementResult = {
   schema: 1, status: 'FAIL', nonce: String(placementProbeRequest.nonce), phase: Number(placementProbeRequest.phase),
   error: String(error), stack: String(error.stack), playerInstanceModified: false
  }
  console.error('[PLACEMENT_SAFETY] FAIL ' + error)
  console.error(error.stack)
 } finally {
  if (!waitingForChunks) {
   if (placementClaimPrepared) Java.loadClass('com.gtl.enhancedcore.audit.ClaimReplacementChecks').cleanup()
   if (resonatorPos !== null) world.setBlock(resonatorPos, Java.loadClass('net.minecraft.world.level.block.Blocks').AIR.defaultBlockState(), 3)
   releasePlacementChunks(world)
   if (placementResult !== null) placementResult.forcedChunkStateRestored = true
  }
 }
 if (placementResult !== null) {
  JsonIO.write('kubejs/placement_result.json', placementResult)
  if (placementResult.status === 'PASS') console.info('[PLACEMENT_SAFETY] COMPLETE ' + placementResult.checks
   + ' checks replacement=' + placementResult.replacementChecks + ' resonator=' + placementResult.resonatorChecks
   + ' claim=' + placementResult.claimChecks)
 }
})
