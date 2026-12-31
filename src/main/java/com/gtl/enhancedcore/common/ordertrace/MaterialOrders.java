package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.stacks.AEKey;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.grid.GridAccess;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerNetwork;
import com.gtl.enhancedcore.integration.ae2.remote.RemoteProviderRange;
import com.gtl.enhancedcore.common.materialtrace.*;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.ordertrace.StatusAccess;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Narrow, server-only projection. A serial, a product or a position cannot identify an order. */
public final class MaterialOrders {
    private MaterialOrders() {}
    public record Receipt(UUID order, UUID plan, UUID dispatch, UUID buffer, UUID machine, AEKey output,
                          long operations, Map<AEKey,Long> inputs) {}
    public record Selection(UUID order, UUID plan, UUID dispatch, UUID task, boolean preview) {}
    public record Cpu(MaterialSource source, Component name, AEKey product, long stored, long waiting, long pending) {}
    public record Push(MaterialSource source, Component name, BigInteger amount, boolean uncertain) {}
    public record Snapshot(List<Cpu> cpus, List<Push> providers, boolean partial) {}
    public record Destination(Component name, Component source, int slot, int actions) {}

    public static Receipt receipt(IvJob job) {
        var r = job == null ? null : job.trace;
        return r == null ? null : new Receipt(r.order, r.plan, r.dispatch, r.buffer, r.machine, r.output,
                r.operations, Collections.unmodifiableMap(r.inputs));
    }
    public static MaterialSource cpuSource(ICraftingLink link) {
        var id = link == null ? null : link.getCraftingID();
        var order = id == null ? null : DispatchBook.recorded(id);
        return MaterialSource.order(MaterialSource.Type.CPU, link, id, order == null ? null : order.planId, null);
    }
    public static Selection selected(ServerPlayer p, IGrid grid, long session, long revision, long ref) {
        return TraceSessions.materialSelection(p, grid, session, revision, ref);
    }
    public static boolean visible(ServerPlayer p, Object owner) {
        if (owner instanceof com.gtl.enhancedcore.mixin.ordertrace.ProviderAccess a) owner = a.trace$host();
        if (owner instanceof MetaMachine m && GridAccess.at(p.serverLevel(), m.getPos()) != m) return false;
        return TraceTarget.present(p, TraceTarget.entity(owner));
    }
    public static boolean allowed(ServerPlayer p, Object owner) {
        var entity = TraceTarget.entity(owner);
        return entity == null ? owner instanceof appeng.api.networking.security.IActionHost : TraceTarget.present(p, entity);
    }
    // Grid service getCpus() materializes a set. Remember just weak identities, then recheck
    // the exact grid, live link, plan, activity and CPU before any use. No cached menu serial.
    private static final Map<DispatchBook.Order,java.lang.ref.WeakReference<ICraftingCPU>> knownCpus = new WeakHashMap<>();
    private static void remember(DispatchBook.Order order, ICraftingCPU cpu) {
        if (order == null) return;
        var prior = knownCpus.get(order);
        if (prior == null && knownCpus.size() >= TraceView.MAX_CPUS || prior != null && prior.get() == cpu) return;
        knownCpus.put(order, new java.lang.ref.WeakReference<>(cpu));
    }
    private static TraceCpu current(IGrid grid, UUID id, UUID plan) {
        if (grid == null || id == null || plan == null) return null;
        var recorded = DispatchBook.recorded(id);
        if (recorded == null || !plan.equals(recorded.planId)) return null;
        var known = knownCpus.get(recorded);
        if (known != null) {
            var current = TraceCpu.find(known.get(), grid, id);
            if (current != null && current.active()) return current;
            knownCpus.remove(recorded);
        }
        int checked = 0;
        for (var cpu : grid.getCraftingService().getCpus()) {
            if (++checked > TraceView.MAX_CPUS) break;
            var c = TraceCpu.find(cpu, grid, id);
            if (c != null && c.active()) { remember(recorded, cpu); return c; }
        }
        return null;
    }
    public static boolean live(IGrid grid, UUID order, UUID plan) { return current(grid, order, plan) != null; }
    /** Pruning or losing a weak reference is not evidence of completion. */
    public static boolean ended(UUID order, UUID plan) {
        if (order == null || plan == null) return false;
        var o = DispatchBook.recorded(order);
        if (o != null && plan.equals(o.planId)) {
            var link = o.link.get();
            if (link != null && order.equals(link.getCraftingID()) && (link.isDone() || link.isCanceled())) return true;
        }
        return FaultTargets.ended(order, plan);
    }
    public static boolean selectedCpu(ServerPlayer p, IGrid grid, UUID order, UUID plan) {
        if (!(p.containerMenu instanceof CraftingStatusMenu status)) return false;
        var cpu = current(grid, order, plan);
        return cpu != null && Objects.equals(((StatusAccess)status).trace$serials().get(cpu.cpu()), status.getSelectedCpuSerial());
    }
    /** Explicit navigation from the network list. Never infer the selected order from a menu index. */
    public static boolean selectOrder(ServerPlayer p, IGrid grid, UUID order, UUID plan) {
        if (!p.server.isSameThread() || grid == null || !(p.containerMenu instanceof CraftingStatusMenu status)
                || status.getPlayer() != p || !status.isValidMenu() || !status.stillValid(p)
                || !status.getCarried().isEmpty()
                || ((com.gtl.enhancedcore.mixin.ordertrace.CpuAccess)status).trace$grid() != grid
                || !(status.getTarget() instanceof appeng.api.networking.security.IActionHost host)) return false;
        var node = host.getActionableNode();
        if (node == null || !node.isActive() || node.getGrid() != grid || !allowed(p, host)) return false;
        var cpu = current(grid, order, plan);
        if (cpu == null) return false;
        var serial = ((StatusAccess)status).trace$serials().get(cpu.cpu());
        if (serial == null) return false;
        if (serial != status.getSelectedCpuSerial()) status.selectCpu(serial);
        return selectedCpu(p, grid, order, plan);
    }
    public static boolean showOrder(ServerPlayer p, IGrid grid, UUID order, UUID plan) {
        if (!(p.containerMenu instanceof appeng.menu.me.common.MEStorageMenu origin)
                || !(origin.getTarget() instanceof appeng.api.storage.ITerminalHost) || origin.getLocator() == null
                || !origin.isValidMenu() || !origin.stillValid(p) || !origin.getCarried().isEmpty()) return false;
        var cpu = current(grid, order, plan);
        if (cpu == null || !appeng.menu.MenuOpener.open(CraftingStatusMenu.TYPE, p, origin.getLocator())
                || !(p.containerMenu instanceof CraftingStatusMenu status)) return false;
        status.broadcastChanges();
        var serial = ((StatusAccess)status).trace$serials().get(cpu.cpu());
        if (serial != null) status.selectCpu(serial);
        return selectedCpu(p, grid, order, plan);
    }
    public static boolean open(ServerPlayer viewer, IGrid grid, UUID order, UUID plan, AEKey key) {
        if (!viewer.server.isSameThread()) return false;
        var c = current(grid, order, plan);
        return c != null && MaterialTraceAccess.openOrder(viewer, grid, order, plan, key == null ? c.output().what() : key);
    }
    public static Snapshot inspect(ServerPlayer p, IGrid grid, AEKey key, UUID order, UUID plan, long until) {
        var cpus = new ArrayList<Cpu>();
        var providers = new ArrayList<Push>();
        var seen = new HashSet<UUID>();
        int checked = 0, branches = 0;
        boolean partial = false;
        var selected = order == null ? null : current(grid, order, plan);
        if (order != null && selected == null) return new Snapshot(List.of(), List.of(), true);
        Iterable<ICraftingCPU> candidates = selected == null ? grid.getCraftingService().getCpus() : List.of(selected.cpu());
        for (var cpu : candidates) {
            if (++checked > TraceView.MAX_CPUS || (checked & 15) == 0 && System.nanoTime() >= until) {
                partial = true; break;
            }
            var c = selected == null ? TraceCpu.inspect(cpu, grid) : selected;
            if (c == null || !seen.add(c.link().getCraftingID())) continue;
            var o = DispatchBook.recorded(c.link().getCraftingID());
            if (order != null && (o == null || !order.equals(o.id) || !o.planId.equals(plan))) continue;
            // Read holdings at query time, never use a plan mask or pending output as stock.
            long held = c.stored(key), waiting = c.waiting(key);
            long pending = order != null ? c.materialPending(key) : -1;
            if (order != null && pending < 0) partial = true;
            if (held > 0 || waiting > 0 || key.equals(c.output().what())) remember(o, cpu);
            if (held > 0 || waiting > 0 || pending > 0 || order != null || key.equals(c.output().what())) {
                var name = cpu.getName();
                if (name == null || name.getString().isBlank()) name = Component.literal("CPU");
                if (p.containerMenu instanceof CraftingStatusMenu status) {
                    var serial = ((StatusAccess)status).trace$serials().get(cpu);
                    if (serial != null) name = name.copy().append(" #" + serial);
                }
                cpus.add(new Cpu(cpuSource(c.link()), name, c.output().what(), held, waiting, pending));
            }
            if (o == null) { partial = true; continue; }
            partial |= o.partial;
            for (var b : o.branches.values()) {
                if (++branches > 256 || (branches & 15) == 0 && System.nanoTime() >= until) { partial = true; break; }
                if (b.receipt != null || !b.plan.equals(o.planId) || !b.accepted && !b.uncertain) continue;
                long amount = b.inputs.getOrDefault(key, 0L);
                if (amount <= 0 && !b.output.equals(key)) continue;
                var target = TraceTarget.resolve(p, grid, b.provider.get(), b.pattern, null, false);
                if (target == null) { partial = true; continue; }
                var source = MaterialSource.order(MaterialSource.Type.PROVIDER, b.provider.get(), o.id, o.planId, b.id);
                providers.add(new Push(source, target.name(), BigInteger.valueOf(amount).multiply(BigInteger.valueOf(b.attempts)), b.uncertain));
            }
        }
        return new Snapshot(List.copyOf(cpus), List.copyOf(providers), partial);
    }
    private static TraceTarget target(ServerPlayer p, IGrid grid, MaterialSource s, IvJob job) {
        if (s == null || s.dispatch == null) return null;
        var cpu = current(grid, s.order, s.plan);
        if (cpu == null) return null;
        var recorded = DispatchBook.recorded(s.order);
        if (recorded == null) return null;
        var branch = recorded.branches.get(s.dispatch);
        if (branch == null || !branch.accepted || branch.uncertain || !branch.plan.equals(s.plan)) return null;
        if (job != null && (job != branch.job.get() || !job.id.equals(s.task) || job.trace != branch.receipt
                || job.trace == null || job.trace.retired || s.buffer() != branch.provider.get())) return null;
        if (job == null && (branch.receipt != null || branch.provider.get() != s.owner())) return null;
        var target = TraceTarget.resolve(p, grid, branch.provider.get(), branch.pattern, job, false);
        if (target == null || job != null && (target.control() == null || target.control() != s.owner()
                || target.slot() != job.slot)) return null;
        return target;
    }
    public static Destination resolve(ServerPlayer p, IGrid grid, MaterialSource s, IvJob job) {
        var t = target(p, grid, s, job);
        if (t == null) return null;
        boolean selected = p.containerMenu instanceof CraftingStatusMenu && selectedCpu(p, grid, s.order, s.plan);
        int actions = selected || p.containerMenu instanceof appeng.menu.me.common.MEStorageMenu
                || p.containerMenu instanceof org.gtlcore.gtlcore.integration.ae2.throughput.ThroughputMonitorTerminalMenu
                ? t.actions(p) : 0;
        if ((actions & TraceView.TRAVEL) != 0 && !AssemblyManagerNetwork.isHolding(p)) actions &= ~TraceView.TRAVEL;
        if ((actions & TraceView.CONTROL) != 0 && !inRange(p, t, TraceView.CONTROL)) actions &= ~TraceView.CONTROL;
        if ((actions & TraceView.PATTERN) != 0 && !inRange(p, t, TraceView.PATTERN)) actions &= ~TraceView.PATTERN;
        return new Destination(t.name(), t.sourceName(), t.slot(), actions);
    }
    private static boolean inRange(ServerPlayer p, TraceTarget t, int action) {
        var be = t.target(action);
        return be != null && RemoteProviderRange.allows(be.getLevel() == p.serverLevel(),
                p.distanceToSqr(be.getBlockPos().getCenter()));
    }
    public static boolean act(ServerPlayer p, IGrid grid, MaterialSource source, IvJob job, int action) {
        var t = target(p, grid, source, job);
        var cpu = current(grid, source.order, source.plan);
        return t != null && cpu != null && TraceSessions.materialAction(p, grid, cpu, t, action);
    }
}
