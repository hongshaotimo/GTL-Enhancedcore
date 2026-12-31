package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.parts.automation.ExportBusPart;
import appeng.parts.storagebus.StorageBusPart;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.production.*;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.util.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import static com.gtl.enhancedcore.common.materialtrace.MaterialHistory.Kind.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialSource.Type.*;

/** Observation must not affect the transaction, return value or retry policy of the original method. */
public final class MaterialEvents {
    private MaterialEvents() {}
    private static Submission current;
    public static void accepted(MEPatternBufferPartMachine buffer, IvJob job, boolean restore) {
        try { MaterialJobs.index(buffer, job, restore); }
        catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
    public static void retired(IvJob job) {
        try { MaterialJobs.retire(job); } catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
    public static void consumed(Object owner, Object id, Map<? extends AEKey,Long> inputs) {
        try { MaterialJobs.consumed(owner, id, inputs); }
        catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
    public static void completed(IvJob job) {
        try { MaterialJobs.complete(job); } catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
    public static void delivered(IvJob job, AEKey key, long product, long leftover, long refund) {
        if (!MaterialTracker.listening()) return;
        try { MaterialJobs.delivered(job, key, product, leftover, refund); }
        catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }

    private static MaterialSource actor(IActionSource src) {
        if (src == null) return MaterialSource.OTHER;
        if (src.player().isPresent()) return MaterialSource.PLAYER;
        var host = src.machine().orElse(null);
        if (host == null) return MaterialSource.OTHER;
        var node = host.getActionableNode();
        Object actor = node == null ? host : node.getOwner();
        var kind = actor instanceof PassiveHatch ? PASSIVE : actor instanceof ExportBusPart ? EXPORT
                : actor instanceof StorageBusPart ? BRIDGE : actor instanceof ICraftingProvider ? PROVIDER
                : actor instanceof MetaMachine ? MACHINE : OTHER;
        return MaterialSource.host(kind, actor, null);
    }
    public static void transferred(MEStorage root, AEKey key, Actionable mode, IActionSource src, long amount, boolean input) {
        if (amount <= 0 || mode != Actionable.MODULATE || !MaterialTracker.listening()) return;
        try {
            var t = MaterialTracker.find(root, key);
            if (t == null) return;
            if (current != null && current.network == t.net) {
                if (current.entries.size() < 512) current.entries.add(new Transfer(t, amount, input));
                else t.partial = true;
            } else {
                MaterialSource who;
                try { who = actor(src); }
                catch (RuntimeException unavailable) { who = MaterialSource.OTHER; }
                t.record(input ? IN : OUT, who, amount);
            }
        } catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
    private record Transfer(MaterialTracker.Target target, long amount, boolean in) {}

    /** A failed CPU submit can put its initial items back. Publish only the accepted scope. */
    public static final class Submission implements AutoCloseable {
        private final Submission outer;
        private final MaterialTracker.Network network;
        private final MaterialSource passive;
        private final List<Transfer> entries = new ArrayList<>();
        private Submission(MaterialTracker.Network n, MaterialSource p) {
            network = n;
            passive = p;
            outer = current;
            current = this;
        }
        public void commit(ICraftingLink link) {
            try {
                if (entries.isEmpty()) return;
                var source = passive != null ? passive : MaterialOrders.cpuSource(link);
                for (var e : entries) e.target.record(e.in ? IN : OUT, source, e.amount);
            } catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
        }
        @Override public void close() { current = outer; }
    }
    public static Submission cpu(IGrid grid) {
        if (!MaterialTracker.listening()) return null;
        try {
            var n = MaterialTracker.active(grid);
            return n == null ? null : new Submission(n, null);
        } catch (RuntimeException ignored) { return null; }
    }
    public static Submission passive(IGrid grid, MetaMachine m, MEPatternBufferPartMachine buffer, IvJob job) {
        if (!MaterialTracker.listening()) return null;
        try {
            var n = MaterialTracker.active(grid);
            return n == null ? null : new Submission(n, MaterialSource.task(m, buffer, job, 0));
        } catch (RuntimeException ignored) { return null; }
    }
    // Ordinary transfers have no dispatch link. Require one unequivocal, active material network.
    private static final Map<Object,Ports> ordinary = new WeakHashMap<>();
    private static final class Ports {
        long tick;
        MaterialTracker.Network network;
    }
    static void reset() { ordinary.clear(); current = null; }
    private static MaterialTracker.Network ordinaryNetwork(Object owner) {
        if (!(owner instanceof WorkableMultiblockMachine m) || !m.isFormed()
                || !(m.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return null;
        // Only share the resolution for simultaneous input/output callbacks on this controller.
        long now = level.getGameTime();
        var cached = ordinary.get(m);
        if (cached != null && cached.tick == now) return cached.network;
        if (cached == null && ordinary.size() < 1024) ordinary.put(m, cached = new Ports());
        if (cached != null) { cached.tick = now; cached.network = null; }
        IGrid grid = null;
        boolean materialPort = false;
        int budget = 96;
        for (var part : m.getParts()) {
            if (--budget < 0) return null;
            if (!(part instanceof IGridConnectedMachine ae) || part instanceof PassiveHatch) continue;
            var node = ae.getMainNode().getNode();
            if (node == null || !node.isActive() || grid != null && node.getGrid() != grid) return null;
            grid = node.getGrid();
            materialPort |= part instanceof com.gregtechceu.gtceu.integration.ae2.machine.MEBusPartMachine
                    || part instanceof com.gregtechceu.gtceu.integration.ae2.machine.MEHatchPartMachine
                    || part instanceof com.gregtechceu.gtceu.integration.ae2.machine.MEPatternBufferPartMachine
                    || part instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.MEDualInputHatchPartMachine
                    || part instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.MEDualHatchStockPartMachine
                    || part instanceof org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
        }
        var net = materialPort ? MaterialTracker.active(grid) : null;
        if (cached != null) cached.network = net;
        return net;
    }
    public static boolean ordinaryInterest(Object owner) {
        if (!MaterialTracker.listening()) return false;
        try { return ordinaryNetwork(owner) != null; } catch (RuntimeException ignored) { return false; }
    }
    public static boolean ordinaryKey(Object owner, AEKey key) {
        try {
            var net = ordinaryNetwork(owner);
            return net != null && net.get(key) != null;
        } catch (RuntimeException unavailable) { return false; }
    }
    public static void ordinary(Object m, GTRecipe recipe, boolean input, OrdinaryEvents.Material actual) {
        if (!MaterialTracker.listening()) return;
        try {
            var network = ordinaryNetwork(m);
            if (network == null) return;
            for (var e : actual.amounts().entrySet()) {
                var t = network.get(e.getKey());
                if (t == null) continue;
                t.partial |= actual.unknown();
                t.record(input ? CONSUMED : PRODUCED, MaterialSource.host(MACHINE, m, recipe.id), e.getValue());
            }
        } catch (RuntimeException ignored) { MaterialJobs.incomplete = true; }
    }
}
