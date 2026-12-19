package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.throne.*;
import com.gtladd.gtladditions.client.RenderMode;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ForgeOfTheAntichrist;
import com.gtladd.gtladditions.common.machine.multiblock.controller.module.ForgeOfTheAntichristModuleBase;
import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** One instance per controller. The host owns the ritual, module lists and paid clock stay in ADD. */
public final class ThroneState {
    private static final String KEY = "gtl_enhancedcore:fa1";
    private final ThroneRitual ritual = new ThroneRitual();
    private final ThroneVisual.Clock clock = new ThroneVisual.Clock();
    private final long[] started = new long[16];
    private ThroneFrame sent = ThroneFrame.ZERO;
    private volatile ThroneFrame current = ThroneFrame.ZERO;
    private CompoundTag quarantined;
    private boolean linkedBefore;
    public ThroneState() { Arrays.fill(started, ThroneVisual.NONE); }

    public void save(CompoundTag tag) {
        if (quarantined != null) { tag.put(KEY, quarantined.copy()); return; }
        var s = ritual.save();
        if (s.seals() == 0 && s.tick() < 0) { tag.remove(KEY); return; }
        var n = new CompoundTag();
        n.putInt("Schema",1); n.putInt("Seals",s.seals()); n.putInt("Tick",s.tick());
        if (s.token() != null) n.putUUID("Rite",s.token());
        tag.put(KEY, n);
    }
    public void load(CompoundTag tag) {
        if (!tag.contains(KEY, Tag.TAG_COMPOUND)) return;
        var n = tag.getCompound(KEY);
        try {
            if (n.getInt("Schema") != 1 || !n.contains("Seals",Tag.TAG_INT) || !n.contains("Tick",Tag.TAG_INT))
                throw new IllegalArgumentException("unknown schema");
            ritual.load(new ThroneRitual.Save(n.getInt("Seals"),n.getInt("Tick"),n.hasUUID("Rite") ? n.getUUID("Rite") : null));
            quarantined = null;
        } catch (IllegalArgumentException ex) {
            quarantined = n.copy();
            GTLEnhancedcore.LOGGER.error("FA-1 kept invalid ritual data. Offering and minting disabled for this host.", ex);
        }
    }
    public void receive(ThroneFrame frame) {
        if (current.time() <= frame.time() || !current.current(frame.time())) current = frame;
    }
    public ThroneFrame frame(long tick) { var f = current; return f.current(tick) ? f : ThroneFrame.ZERO; }
    public void pulse(MultiblockControllerMachine m) {
        if (m.getLevel() instanceof ServerLevel level) clock.pulse(level.getGameTime());
    }
    void reset() {
        if (current == ThroneFrame.ZERO && clock.start() == ThroneVisual.NONE) return;
        clock.reset(); sent = current = ThroneFrame.ZERO; linkedBefore = false;
        Arrays.fill(started, ThroneVisual.NONE);
    }

    void serverTick(MultiblockControllerMachine machine, int kind, long now) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        if (!ThroneHooks.alive(machine)) { reset(); return; }
        long seats = 0, flashes = 0;
        int active = 0;
        boolean full = false, gate = false, running = false;
        if (machine instanceof ForgeOfTheAntichrist host) {
            if (host.getRecipeLogic().isWorking()) clock.pulse(now);
            var axes = ThroneHooks.axes(host);
            for (var linked : host.getModuleSet()) {
                if (!(linked instanceof ForgeOfTheAntichristModuleBase m) || m.getHost() != host ||
                    !ThroneHooks.aligned(host, m) || !level.hasChunkAt(m.getPos()) ||
                    MetaMachine.getMachine(level, m.getPos()) != m) continue;
                int j = ThroneHooks.seatIndex(axes, m.getPos());
                if (j < 0) continue;
                int type = ThroneHooks.kind(m);
                seats = ThronePlan.set(seats, j, type);
                if (m.getRecipeLogic().isWorking() || ThroneHooks.state(m).clock.working(now)) active |= 1 << j;
                if (type != ThronePlan.type(current.seats(), j)) started[j] = now;
                if (started[j] != ThroneVisual.NONE && now >= started[j])
                    flashes |= Math.max(0L, 15L - (now - started[j])) << (4 * j);
            }
            full = ThronePlan.full(host.getRunningSecs(), host.isActiveOrStasisAnchored());
            gate = full && quarantined == null && host.getStarRitual().getRenderMode() == RenderMode.NORMAL
                    && host.canStarRitualStart() && ThroneAltar.available(level, axes);
            var step = ritual.advance(now, true, gate, token -> ThroneAltar.issue(level, host, axes, token));
            boolean paid = step == ThroneRitual.Step.MINTED;
            if (step != ThroneRitual.Step.WAIT) host.markDirty();
            if (gate && ritual.tick() < 0 && step != ThroneRitual.Step.FINISHED && now % 10 == 0)
                ThroneAltar.collect(level, host, axes, ritual);
            running = ritual.tick() >= 0 && (!ritual.pending() || gate)
                    && !(ritual.tick() == 139 && step == ThroneRitual.Step.WAIT);
            if (running && ritual.tick() == 0) clock.pulse(now);
            if (paid || now % 20 == 0)
                ThroneAltar.award(level, axes, ThronePlan.milestones(true, seats, full, paid));
        } else if (machine instanceof ForgeOfTheAntichristModuleBase m) {
            if (m.getRecipeLogic().isWorking()) clock.pulse(now);
            var h = m.getHost();
            boolean linked = h != null && ThroneHooks.aligned(h,m) && h.getModuleSet().contains(m);
            if (linked && !linkedBefore) started[0] = now;
            if (linked && started[0] != ThroneVisual.NONE && now >= started[0])
                flashes = Math.max(0L, 15L - (now - started[0]));
            linkedBefore = linked;
        }
        var next = new ThroneFrame(now, clock.start(), clock.until(), seats, active, flashes, full,
                gate && ritual.tick() < 0, ritual.seals(), ritual.tick(), running);
        current = next;
        if (next.shouldSend(sent)) { ThroneNet.send(machine, kind, next); sent = next; }
    }
}
