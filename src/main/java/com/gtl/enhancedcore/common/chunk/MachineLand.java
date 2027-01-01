package com.gtl.enhancedcore.common.chunk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.performance.structure.StructureChunkMembership;
import dev.ftb.mods.ftbchunks.api.*;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server thread only. FTB owns protection and controller tickets. Level 32/33 tickets are
 * rebuilt from confirmed placements, and never written into Forge's persistent forced list. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class MachineLand extends SavedData {
    private static final String TOKEN = "gtl_enhancedcore:machine_placement";
    private static final Map<ServerLevel, MachineLand> LEVELS = new IdentityHashMap<>();
    private static final TicketType<Long> WEAK = TicketType.create("gtl_structure", Long::compare);
    private static final byte MAIN = 31, WORK = 32, SHELL = 33;
    private static final int GRACE = 200, STARTUP = 1200;
    private final Map<Long, Site> sites = new LinkedHashMap<>();
    private final Map<Long, Demand> demands = new HashMap<>();
    private final Set<Long> dirty = new LinkedHashSet<>();
    private final Map<Long, Stamp> loads = new HashMap<>(), claims = new HashMap<>();
    private final FormationTickets probes = new FormationTickets();
    private ServerLevel level;
    private int ticks;
    private record Stamp(UUID team, long time) {}
    private static final class Site {
        final long pos, head;
        final UUID owner, team, token;
        Map<Long,Byte> plan = Map.of();
        int invalid, missing, retryAfter;
        boolean active, blocked;
        Site(long pos, UUID owner, UUID team, UUID token) {
            this.pos = pos; head = StructureChunkMembership.chunkOfBlock(pos);
            this.owner = owner; this.team = team; this.token = token;
        }
    }
    private static final class Demand {
        final UUID team;
        final int[] counts = new int[3];
        Demand(UUID team) { this.team = team; }
        byte grade() {
            for (byte i = 0; i < 3; i++) if (counts[i] > 0) return (byte)(MAIN + i);
            return 0;
        }
    }
    static MachineLand existing(ServerLevel level) { return LEVELS.get(level); }
    private static MachineLand storage(MinecraftServer server, ResourceKey<Level> key) {
        String id = "gtl_machine_land_" + UUID.nameUUIDFromBytes(key.location().toString()
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return server.overworld().getDataStorage().computeIfAbsent(MachineLand::read, MachineLand::new, id);
    }
    private static MachineLand get(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, l -> {
            var land = storage(l.getServer(), l.dimension());
            land.level = l;
            return land;
        });
    }
    static boolean ready() {
        return FTBChunksAPI.api().isManagerLoaded() && FTBTeamsAPI.api().isManagerLoaded();
    }
    static ChunkTeamData team(UUID owner, UUID expected) {
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(owner).orElse(null);
        return team == null || !expected.equals(team.getTeamId()) ? null : FTBChunksAPI.api().getManager().getOrCreateData(team);
    }
    static boolean allowed(ChunkTeamData data) {
        return data != null && (!data.getTeam().getOnlineMembers().isEmpty() || data.canDoOfflineForceLoading());
    }
    static boolean ours(ClaimedChunk chunk, UUID team) {
        return chunk != null && chunk.getTeamData().getTeam().getTeamId().equals(team);
    }
    static ChunkDimPos dim(ServerLevel l, long chunk) { return new ChunkDimPos(l.dimension(), new ChunkPos(chunk)); }
    private ClaimedChunk claim(long chunk) { return FTBChunksAPI.api().getManager().getChunk(dim(level, chunk)); }
    public byte grade(UUID team, long chunk) {
        Demand d = demands.get(chunk);
        return d == null || !d.team.equals(team) ? 0 : d.grade();
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer
                || !(event.getLevel() instanceof ServerLevel l) || l != p.serverLevel() || !ready()
                || !(MetaMachine.getMachine(l, event.getPos()) instanceof MultiblockControllerMachine machine)) return;
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElse(null);
        if (team == null || !l.mayInteract(p, event.getPos())) return;
        var land = get(l);
        var site = new Site(event.getPos().asLong(), p.getUUID(), team.getTeamId(), UUID.randomUUID());
        var be = machine.getHolder().getSelf();
        be.getPersistentData().putUUID(TOKEN, site.token);
        be.setChanged();
        var previous = land.sites.put(site.pos, site);
        if (previous != null) land.release(previous);
        land.setDirty();
        land.dirty.add(site.pos);
        land.probes.arm(l, site.pos, site.owner, site.team);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void retry(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel l) || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer || !ready()) return;
        var land = existing(l);
        if (land == null) return;
        var site = land.sites.get(event.getPos().asLong());
        if (site == null || !site.plan.isEmpty() || !site.owner.equals(p.getUUID()) || site.retryAfter > land.ticks) return;
        if (site.blocked) {
            if (!p.isShiftKeyDown() || team(site.owner, site.team) == null) return;
            site.blocked = false;
            land.setDirty();
        }
        site.retryAfter = land.ticks + 100;
        land.dirty.add(site.pos);
        land.probes.arm(l, site.pos, site.owner, site.team);
    }
    // Formation callbacks may run under a pattern lock. No world or team mutations here.
    public static void changed(MultiblockControllerMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel l) || !l.getServer().isSameThread()) return;
        var land = existing(l);
        if (land != null && land.sites.containsKey(machine.getPos().asLong())) land.dirty.add(machine.getPos().asLong());
    }
    @SubscribeEvent public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel l)
                || l.getServer().getLevel(l.dimension()) != l || !ready()) return;
        get(l).tick();
    }
    @SubscribeEvent public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel l) {
            var land = LEVELS.remove(l);
            if (land != null) land.detach();
        }
    }
    @SubscribeEvent public static void onStop(ServerStoppedEvent event) {
        LEVELS.keySet().removeIf(l -> l.getServer() == event.getServer());
        FormationTickets.stop(event.getServer());
    }
    private void detach() {
        // Closing a level already drains region tickets. Do not cancel persisted FTB loads.
        demands.clear(); dirty.clear(); probes.clear(level);
        for (Site s : sites.values()) { s.active = false; s.invalid = 0; s.missing = 0; }
        level = null; ticks = 0;
    }
    private void tick() {
        ticks++;
        if (ticks == 1) dirty.addAll(sites.keySet());
        if (sites.isEmpty() && loads.isEmpty()) return;
        probes.tick(level);
        int budget = Math.min(8, dirty.size());
        // Snapshot only the work budget. FTB activation can enqueue more GT callbacks.
        while (!dirty.isEmpty() && budget-- > 0) {
            var it = dirty.iterator();
            long pos = it.next(); it.remove();
            var site = sites.get(pos);
            if (site != null) inspect(site, true);
        }
        if (ticks % 20 != 0) return;
        for (Site site : List.copyOf(sites.values())) {
            if (site.invalid > 0 || !site.active && !site.blocked || (ticks / 20 + Long.hashCode(site.pos)) % 5 == 0)
                inspect(site, false);
        }
        if (ticks % 100 == 0 && !loads.isEmpty()) {
            var unused = new HashSet<>(loads.keySet());
            for (Site s : sites.values()) if (!s.plan.isEmpty()) unused.remove(s.head);
            for (long key : unused) releaseHeadIfUnused(key);
        }
    }
    private void inspect(Site s, boolean refresh) {
        var pos = BlockPos.of(s.pos);
        if (s.blocked && !level.hasChunkAt(pos)) return;
        var data = team(s.owner, s.team);
        if (data == null && !s.blocked) {
            if (!s.blocked && FTBTeamsAPI.api().getManager().getTeamForPlayerID(s.owner).isPresent()) block(s);
            else setActive(s, false);
            return;
        }
        if (!s.plan.isEmpty() && !s.blocked) {
            if (!validClaims(s)) { block(s); return; }
            setActive(s, allowed(data));
        }
        if (!level.hasChunkAt(pos)) {
            if (s.active && ++s.missing >= 60) block(s);
            return;
        }
        var be = level.getBlockEntity(pos);
        if (be == null || !be.getPersistentData().hasUUID(TOKEN) || !s.token.equals(be.getPersistentData().getUUID(TOKEN))
                || !(MetaMachine.getMachine(level, pos) instanceof MultiblockControllerMachine m)) {
            sites.remove(s.pos); release(s);
            return;
        }
        s.missing = 0;
        if (s.blocked) return;
        if (!m.isFormed()) {
            if (s.plan.isEmpty() && m instanceof com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess access
                    && access.enhancedcore$searchBackoff().takeBuildProbe())
                probes.arm(level, s.pos, s.owner, s.team);
            if (!s.plan.isEmpty() && s.active) {
                if (s.invalid == 0) s.invalid = ticks + GRACE;
                else if (ticks >= s.invalid) release(s);
            }
            return;
        }
        s.invalid = 0;
        if (!refresh && !s.plan.isEmpty()) return;
        var lock = m.getPatternLock();
        if (!lock.tryLock()) { dirty.add(s.pos); return; }
        Map<Long,Byte> plan;
        ServerPlayer player = null;
        try {
            if (!m.isFormed() || m.getMultiblockState().hasError()) return;
            // Only a new plan needs an owner before scanning. Existing plans
            // must still be compared, even if their owner has logged out.
            if (s.plan.isEmpty()) {
                player = level.getServer().getPlayerList().getPlayer(s.owner);
                if (player == null || player instanceof FakePlayer) return;
            }
            plan = footprint(m, s.head);
        } finally { lock.unlock(); }
        if (plan.equals(s.plan)) { probes.cancel(level, s.pos); return; }
        if (player == null) player = level.getServer().getPlayerList().getPlayer(s.owner);
        if (player == null || player instanceof FakePlayer) {
            if (!s.plan.isEmpty()) release(s);
            return;
        }
        if (!acquire(s, data, player, plan)) {
            probes.cancel(level, s.pos);
            if (!s.plan.isEmpty()) release(s);
            s.blocked = true;
            setDirty();
            tell(player, "conflict");
            return;
        }
        if (s.active) {
            // Add first so overlapping chunks never briefly lose their last reference.
            contribute(s.team, plan, 1);
            contribute(s.team, s.plan, -1);
        }
        s.plan = plan;
        setActive(s, true);
        syncCounters(data);
        probes.cancel(level, s.pos);
        setDirty();
    }
    private static Map<Long,Byte> footprint(MultiblockControllerMachine m, long head) {
        var cache = m.getMultiblockState().cache;
        var chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (var it = cache.iterator(); it.hasNext();) chunks.add(StructureChunkMembership.chunkOfBlock(it.nextLong()));
        Map<Long,Byte> result = new LinkedHashMap<>();
        ServerLevel level = (ServerLevel)m.getLevel();
        for (long chunk : chunks) {
            var c = level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
            byte grade = SHELL;
            // Only block entities inside the matched pattern, not neighbouring machines in the same chunk.
            if (c == null) grade = WORK;
            else for (var p : c.getBlockEntitiesPos()) if (cache.contains(p.asLong())) { grade = WORK; break; }
            result.put(chunk, grade);
        }
        for (var part : m.getParts()) result.put(new ChunkPos(part.self().getPos()).toLong(), WORK);
        result.put(head, MAIN);
        return result;
    }
    private boolean validClaims(Site s) {
        var head = claim(s.head);
        if (!ours(head, s.team) || !head.isForceLoaded() || head.hasForceLoadExpired(System.currentTimeMillis())) return false;
        for (long key : s.plan.keySet()) if (!ours(claim(key), s.team)) return false;
        return true;
    }
    static void tell(ServerPlayer p, String key) {
        if (p != null) p.displayClientMessage(Component.translatable("gtl_enhancedcore.machine_land." + key), false);
    }
    private boolean acquire(Site s, ChunkTeamData data, ServerPlayer p, Map<Long,Byte> plan) {
        var source = p.createCommandSourceStack().withLevel(level).withPermission(0);
        var fresh = new ArrayList<Long>();
        int missing = 0;
        for (long key : plan.keySet()) {
            var c = claim(key);
            if (c != null && !ours(c, s.team)) return false;
            var d = demands.get(key);
            if (d != null && !d.team.equals(s.team)) return false;
            if (c == null) missing++;
            if (!level.getWorldBorder().isWithinBounds(new ChunkPos(key))) return false;
        }
        if ((long)data.getClaimedChunks().size() + missing > data.getMaxClaimChunks()
                || !fitsQuota(s, data, plan)) return false;
        boolean success = false;
        try {
            for (long key : plan.keySet()) {
                var loc = dim(level, key);
                if (claim(key) == null) {
                    if (!data.claim(source, loc, false).isSuccess()) return false;
                    var c = claim(key);
                    if (!ours(c, s.team)) return false;
                    claims.put(key, new Stamp(s.team, c.getTimeClaimed()));
                    fresh.add(key); setDirty();
                }
                var c = claim(key);
                if (!ours(c, s.team) || !c.isForceLoaded() && !data.forceLoad(source, loc, true).isSuccess()) return false;
            }
            if (!claim(s.head).isForceLoaded()) {
                if (!data.forceLoad(source, dim(level, s.head), false).isSuccess()) return false;
                var c = claim(s.head);
                if (!ours(c, s.team) || !c.isForceLoaded()) return false;
                loads.put(s.head, new Stamp(s.team, c.getForceLoadedTime()));
                setDirty();
            }
            success = true;
            return true;
        } finally {
            if (!success) for (long key : fresh) {
                var c = claim(key);
                if (ours(c, s.team) && c.getTimeClaimed() == claims.get(key).time && !c.isForceLoaded()
                        && data.unclaim(source, dim(level, key), false).isSuccess()) claims.remove(key);
            }
        }
    }
    private boolean fitsQuota(Site s, ChunkTeamData team, Map<Long,Byte> plan) {
        if (team.getMaxForceLoadChunks() == Integer.MAX_VALUE) return true;
        Set<ChunkDimPos> used = new HashSet<>();
        for (var c : team.getForceLoadedChunks()) used.add(c.getPos());
        for (var land : LEVELS.values()) if (land.level.getServer() == level.getServer())
            for (var site : land.sites.values()) if (site != s && !site.blocked && site.team.equals(s.team))
                for (long key : site.plan.keySet()) used.add(dim(land.level, key));
        for (long key : plan.keySet()) used.add(dim(level, key));
        return used.size() <= team.getMaxForceLoadChunks();
    }
    private static void syncCounters(ChunkTeamData data) {
        var online = data.getTeam().getOnlineMembers();
        if (!online.isEmpty()) dev.ftb.mods.ftbchunks.net.SendGeneralDataPacket.send(data, online);
    }
    private void block(Site s) {
        if (!s.blocked) tell(level.getServer().getPlayerList().getPlayer(s.owner), "stopped");
        release(s);
        s.blocked = true;
        setDirty();
    }
    private void release(Site s) {
        probes.cancel(level, s.pos);
        setActive(s, false); s.plan = Map.of(); s.invalid = 0;
        releaseHeadIfUnused(s.head); setDirty();
    }
    private void releaseHeadIfUnused(long chunk) {
        Stamp stamp = loads.get(chunk);
        if (stamp == null) return;
        for (Site other : sites.values()) if (other.head == chunk && !other.plan.isEmpty()) return;
        var c = claim(chunk);
        if (ours(c, stamp.team) && c.isForceLoaded() && c.getForceLoadedTime() == stamp.time) {
            if (!c.getTeamData().unForceLoad(level.getServer().createCommandSourceStack().withLevel(level)
                    .withPermission(0), dim(level, chunk), false).isSuccess()) return;
            syncCounters(c.getTeamData());
        }
        loads.remove(chunk); setDirty();
    }
    private void setActive(Site site, boolean active) {
        if (site.active == active) return;
        contribute(site.team, site.plan, active ? 1 : -1);
        site.active = active;
    }
    private void contribute(UUID team, Map<Long,Byte> plan, int delta) {
        plan.forEach((key, grade) -> {
            var d = demands.computeIfAbsent(key, k -> new Demand(team));
            byte before = d.grade();
            d.counts[grade - MAIN] += delta;
            byte after = d.grade();
            if (before == after) return;
            var pos = new ChunkPos(key);
            var source = level.getChunkSource();
            if (after >= WORK) source.addRegionTicket(WEAK, pos, SHELL - after, key);
            if (before >= WORK) source.removeRegionTicket(WEAK, pos, SHELL - before, key);
            if (after == 0) demands.remove(key);
        });
    }
    /** A deleted personal dimension reuses its key on recreation. Only retire stamps we issued. */
    public static void retire(MinecraftServer server, ResourceKey<Level> id, ServerLevel l) {
        var land = storage(server, id);
        if (l != null) {
            LEVELS.remove(l);
            land.probes.clear(l);
            for (var site : land.sites.values()) land.setActive(site, false);
        }
        if (ready()) {
            var source = server.createCommandSourceStack().withPermission(0);
            var manager = FTBChunksAPI.api().getManager();
            var affected = new HashSet<ChunkTeamData>();
            land.loads.forEach((key, stamp) -> {
                var loc = new ChunkDimPos(id, new ChunkPos(key));
                var c = manager.getChunk(loc);
                if (ours(c, stamp.team) && c.getForceLoadedTime() == stamp.time
                        && c.getTeamData().unForceLoad(source, loc, false).isSuccess()) affected.add(c.getTeamData());
            });
            land.claims.forEach((key, stamp) -> {
                var loc = new ChunkDimPos(id, new ChunkPos(key));
                var c = manager.getChunk(loc);
                if (ours(c, stamp.team) && c.getTimeClaimed() == stamp.time && !c.isForceLoaded()
                        && c.getTeamData().unclaim(source, loc, false).isSuccess()) affected.add(c.getTeamData());
            });
            affected.forEach(MachineLand::syncCounters);
        }
        land.loads.clear(); land.claims.clear(); land.sites.clear(); land.dirty.clear();
        land.ticks = 0; land.level = null; land.setDirty();
    }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag rows = new ListTag();
        for (Site s : sites.values()) {
            var t = new CompoundTag();
            t.putLong("Pos", s.pos); t.putUUID("Owner", s.owner); t.putUUID("Team", s.team); t.putUUID("Token", s.token);
            t.putBoolean("Blocked", s.blocked);
            long[] keys = new long[s.plan.size()]; byte[] grades = new byte[keys.length]; int i = 0;
            for (var pair : s.plan.entrySet()) { keys[i] = pair.getKey(); grades[i++] = pair.getValue(); }
            t.putLongArray("Chunks", keys); t.putByteArray("Grades", grades); rows.add(t);
        }
        tag.put("Controllers", rows); writeStamps(tag, "Loads", loads); writeStamps(tag, "Claims", claims);
        return tag;
    }
    private static void writeStamps(CompoundTag tag, String name, Map<Long, Stamp> stamps) {
        var rows = new ListTag();
        stamps.forEach((key, value) -> {
            var t = new CompoundTag();
            t.putLong("Chunk", key); t.putUUID("Team", value.team); t.putLong("Time", value.time); rows.add(t);
        });
        tag.put(name, rows);
    }
    private static MachineLand read(CompoundTag tag) {
        var land = new MachineLand();
        for (var item : tag.getList("Controllers", Tag.TAG_COMPOUND)) {
            var t = (CompoundTag)item;
            if (!t.hasUUID("Owner") || !t.hasUUID("Team") || !t.hasUUID("Token")) continue;
            var s = new Site(t.getLong("Pos"), t.getUUID("Owner"), t.getUUID("Team"), t.getUUID("Token"));
            s.blocked = t.getBoolean("Blocked");
            var keys = t.getLongArray("Chunks"); var grades = t.getByteArray("Grades");
            if (!s.blocked && keys.length == grades.length) {
                var map = new LinkedHashMap<Long,Byte>();
                for (int i = 0; i < keys.length; i++)
                    if (grades[i] >= WORK && grades[i] <= SHELL || grades[i] == MAIN && keys[i] == s.head)
                        map.put(keys[i], grades[i]);
                if (map.getOrDefault(s.head, (byte)0) == MAIN) { s.plan = map; s.invalid = STARTUP; }
            }
            land.sites.put(s.pos, s);
        }
        readStamps(tag, "Loads", land.loads); readStamps(tag, "Claims", land.claims);
        return land;
    }
    private static void readStamps(CompoundTag tag, String name, Map<Long,Stamp> map) {
        for (var item : tag.getList(name, Tag.TAG_COMPOUND)) {
            var t = (CompoundTag)item;
            if (t.hasUUID("Team")) map.put(t.getLong("Chunk"), new Stamp(t.getUUID("Team"), t.getLong("Time")));
        }
    }
}
