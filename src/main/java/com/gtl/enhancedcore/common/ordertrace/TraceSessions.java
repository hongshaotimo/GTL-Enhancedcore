package com.gtl.enhancedcore.common.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionHost;
import appeng.api.stacks.AEKey;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.*;
import appeng.parts.AEBasePart;
import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerNetwork;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerTeleport;
import com.gtl.enhancedcore.integration.ae2.remote.*;
import com.gtl.enhancedcore.mixin.ordertrace.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.common.IConfirmStartMenu;
import org.gtlcore.gtlcore.integration.ae2.common.ILongCraftConfirmMenu;
import org.gtlcore.gtlcore.integration.ae2.graph.*;

/** The server owns menu generations, orders, targets, permission checks and every transition. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class TraceSessions {
    private static final Map<ServerPlayer, TraceSessions> OPEN = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Lease> REMOTE = new IdentityHashMap<>();
    private static long generation;
    private static long stamp() { return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE); }
    final ServerPlayer player;
    final IGrid grid;
    private final AEBaseMenu menu;
    private final Consumer<AEKey> listener = key -> {};
    private final Set<ICraftingCPU> listening = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<Object, Long> ids = new HashMap<>();
    private final Map<Long, TraceTarget> targets = new HashMap<>();
    private final Map<TraceTarget, Long> refs = new HashMap<>();
    private final Set<Long> live = new HashSet<>();
    private long session = ++generation, revision, next, lastAction = -100, expire;
    private long validUntil;
    private int selected = Integer.MIN_VALUE;
    private UUID order = NONE, planId = NONE;
    private TraceView sent, previous;
    private ICraftingCPU cpu;
    private ICraftingPlan preview;
    private String failure = "";

    TraceSessions(ServerPlayer player, AEBaseMenu menu, IGrid grid) {
        this.player = player;
        this.menu = menu;
        this.grid = grid;
    }

    long id(Object key) { return ids.computeIfAbsent(key, ignored -> stamp()); }
    long bind(TraceTarget target) {
        long ref = refs.computeIfAbsent(target, ignored -> stamp());
        targets.put(ref, target);
        live.add(ref);
        return ref;
    }

    private static IGrid network(AEBaseMenu menu) {
        if (!(menu.getTarget() instanceof IActionHost host)) return null;
        var node = host.getActionableNode();
        if (node == null || !node.isActive()) return null;
        var grid = node.getGrid();
        return menu instanceof CpuAccess access && access.trace$grid() != grid ? null : grid;
    }

    private boolean origin() {
        if (!player.isAlive() || player.isSpectator() || player.isRemoved() || menu.getPlayer() != player
                || !menu.isValidMenu() || network(menu) != grid) return false;
        var host = menu.getTarget();
        var be = TraceTarget.entity(host);
        if (be != null && !TraceTarget.present(player, be)) return false;
        if (host instanceof AEBasePart part && (part.getHost() == null || part.getHost().getPart(part.getSide()) != part)) return false;
        return true;
    }

    private boolean current() {
        if (menu instanceof CraftingStatusMenu status && status.getSelectedCpuSerial() != selected) return false;
        if (menu instanceof CraftConfirmMenu) return preview != null && ((ConfirmAccess)menu).trace$plan() == preview
                && !((IConfirmStartMenu)menu).gtlcore$isSubmitting();
        TraceCpu current = TraceCpu.read(selected, cpu, grid);
        return current != null && order.equals(current.link().getCraftingID())
                && planId.equals(DispatchBook.order(current.link()).planId);
    }

    private void watch(Set<ICraftingCPU> next) {
        listening.removeIf(c -> {
            if (next.contains(c)) return false;
            TraceCpu.listen(c, listener, false);
            return true;
        });
        for (var c : next) if (listening.add(c)) TraceCpu.listen(c, listener, true);
    }
    private void reset() {
        session = ++generation;
        targets.clear();
        ids.clear();
        refs.clear();
        sent = previous = null;
        validUntil = DispatchBook.now() + 600;
        expire = DispatchBook.now() + 600;
    }
    private void close() { watch(Set.of()); reset(); }
    private static void stop(ServerPlayer player) {
        var prior = OPEN.remove(player);
        if (prior != null) prior.close();
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        try {
            var remote = REMOTE.get(p);
            if (remote != null) {
                if (p.containerMenu != remote.menu) REMOTE.remove(p);
                else if (!remote.valid()) {
                    REMOTE.remove(p);
                    p.closeContainer();
                    p.displayClientMessage(text("expired"), true);
                }
                return;
            }
            if (!(p.containerMenu instanceof AEBaseMenu ae)
                    || !(ae instanceof CraftingCPUMenu || ae instanceof CraftConfirmMenu)) {
                stop(p);
                return;
            }
            var prior = OPEN.get(p);
            var grid = network(ae);
            if (prior != null && (prior.menu != ae || prior.grid != grid || !ae.isValidMenu())) {
                if (prior.menu == ae) prior.clearDisplay();
                stop(p);
                prior = null;
            }
            if (grid == null || !ae.isValidMenu()) return;
            if (prior == null) { prior = new TraceSessions(p, ae, grid); OPEN.put(p, prior); }
            long now = DispatchBook.now();
            if (now < prior.next && (!(ae instanceof CraftingStatusMenu s) || s.getSelectedCpuSerial() == prior.selected)
                    && (!(ae instanceof ConfirmAccess c) || c.trace$plan() == prior.preview)) return;
            prior.next = now + 8;
            if (prior.origin() && ae.stillValid(p)) prior.sync();
            else { prior.clearDisplay(); stop(p); }
        } catch (RuntimeException ex) {
            DispatchBook.degraded(ex);
            if (REMOTE.remove(p) != null) p.closeContainer();
            var s = OPEN.get(p);
            if (s != null) s.clearDisplay();
        }
    }

    private void clearDisplay() {
        reset();
        TraceNetwork.send(player, new TraceView(menu.containerId, session, ++revision, selected, NONE, null, Map.of(), List.of(), true, false), null);
    }

    private void sync() {
        live.clear();
        if (validUntil <= DispatchBook.now()) {
            refs.clear();
            targets.clear();
            validUntil = DispatchBook.now() + 600;
        }
        if (ids.size() > 512) ids.clear();
        var cpus = new LinkedHashMap<Integer, Summary>();
        int serial = menu instanceof CraftingStatusMenu status ? status.getSelectedCpuSerial() : 0;
        var selectedCpu = (ICraftingCPU)null;
        var active = new LinkedHashMap<Integer, TraceCpu>();
        var watch = Collections.newSetFromMap(new IdentityHashMap<ICraftingCPU, Boolean>());
        boolean partial = false;
        var diagnosis = new TraceDiagnosis(this, true);
        if (menu instanceof CraftingCPUMenu) {
            if (menu instanceof CraftingStatusMenu s) {
                var all = grid.getCraftingService().getCpus();
                for (var e : ((StatusAccess)s).trace$serials().entrySet()) {
                    if (!all.contains(e.getKey())) continue;
                    if (e.getValue() == serial) selectedCpu = e.getKey();
                    if (active.size() >= MAX_CPUS - (active.containsKey(serial) ? 0 : 1) && e.getValue() != serial) {
                        partial = true;
                        continue;
                    }
                    var liveCpu = TraceCpu.read(e.getValue(), e.getKey(), grid);
                    if (liveCpu != null) active.put(liveCpu.serial(), liveCpu);
                }
            } else {
                selectedCpu = ((CpuAccess)menu).trace$cpu();
                var direct = TraceCpu.read(serial, selectedCpu, grid);
                if (direct != null) active.put(serial, direct);
            }
            var current = active.get(serial);
            UUID nextOrder = current == null ? NONE : current.link().getCraftingID();
            UUID nextPlan = current == null ? NONE : DispatchBook.order(current.link()).planId;
            if (selected != serial || cpu != selectedCpu || !nextOrder.equals(order) || !nextPlan.equals(planId)) reset();
            selected = serial;
            cpu = selectedCpu;
            order = nextOrder;
            planId = nextPlan;
            for (var c : active.values()) {
                watch.add(c.cpu());
                if (c == current) {
                    diagnosis.active(c);
                } else if (cpus.size() < MAX_CPUS - 1) {
                    var other = new TraceDiagnosis(this, false);
                    other.active(c);
                    partial |= other.partial;
                    cpus.put(c.serial(), summary(c, other.finish()));
                }
            }
            watch(watch);
        } else if (menu instanceof ConfirmAccess access) {
            var result = access.trace$plan();
            var error = ((GraphPlanMenu)menu).gtlcore$planningFailure();
            if (result != preview || !Objects.equals(error, failure) || selected != serial) {
                reset();
                selected = serial;
                failure = error;
                preview = result;
                order = result instanceof AeGraphPlan graph ? graph.id() : result == null && error.isEmpty() ? NONE : UUID.randomUUID();
            }
            if (result != null) diagnosis.preview(PlanTrace.capture(result));
            else if (!error.isBlank()) {
                diagnosis.product = access.trace$target();
                boolean absent = diagnosis.product != null && grid.getCraftingService().getCraftingFor(diagnosis.product).isEmpty()
                        && !grid.getCraftingService().canEmitFor(diagnosis.product);
                diagnosis.add("failure", CHECK, diagnosis.product, Component.translatable(error),
                        text(absent ? "no_route" : error.endsWith(".unknown") ? "no_evidence" : "no_order"), null, List.of());
            }
        }
        targets.keySet().retainAll(live);
        refs.values().retainAll(live);
        var issues = diagnosis.finish();
        if (active.containsKey(serial)) cpus.put(serial, summary(active.get(serial), issues));
        var view = new TraceView(menu.containerId, session, 0, serial, order, diagnosis.product,
                Map.copyOf(cpus), issues, partial || diagnosis.partial, diagnosis.graphRejection);
        long now = DispatchBook.now();
        if (!view.equals(sent) || now >= expire) {
            boolean full = previous == null || now >= expire;
            previous = TraceNetwork.send(player, new TraceView(view.menu(), session, ++revision, serial, order,
                    view.product(), view.cpus(), issues, view.partial(), view.graphRejection()), full ? null : previous);
            sent = view;
            if (full) expire = now + 200;
        }
    }

    private Summary summary(TraceCpu c, List<Issue> issues) {
        int severity = issues.isEmpty() ? NORMAL : issues.getFirst().severity();
        int count = (int)issues.stream().filter(i -> i.severity() >= CHECK).count();
        return new Summary(c.link().getCraftingID(), c.output().what(), severity, count,
                severity == NORMAL ? Component.empty() : issues.getFirst().reason());
    }

    static void act(ServerPlayer p, TraceNetwork.Request request) {
        if (p.containerMenu.containerId != request.menu()) return;
        try {
            if (request.action() == BACK) {
                var lease = REMOTE.get(p);
                if (lease != null && lease.nonce == request.ref() && lease.owner.session == request.session()
                        && p.containerMenu == lease.menu) lease.back();
                return;
            }
            var s = OPEN.get(p);
            if (s == null || s.menu != p.containerMenu || s.session != request.session()) return;
            long now = DispatchBook.now();
            if (now - s.lastAction < 4) return;
            s.lastAction = now;
            var target = s.targets.get(request.ref());
            int action = request.action();
            if (action != CONTROL && action != PATTERN && action != TRAVEL) return;
            if (!p.containerMenu.getCarried().isEmpty()) { s.error("cursor"); return; }
            if (target == null || now >= s.validUntil || !s.origin() || !s.menu.stillValid(p) || !s.current()) {
                s.next = 0;
                s.error("expired");
                return;
            }
            var be = target.target(action);
            String unavailable = TraceTarget.availability(p, be);
            if (unavailable != null) { s.error(unavailable); s.next = 0; return; }
            if (!target.valid(p, s.grid, action)) { s.error("changed"); s.next = 0; return; }
            if (action == TRAVEL) s.travel(target);
            else s.open(target, action);
        } catch (RuntimeException ex) {
            DispatchBook.degraded(ex);
            var s = OPEN.get(p);
            if (s != null) s.error("unavailable");
        }
    }

    /** Retain only the exact live selection. A client-provided line reference never authorizes an action here. */
    static MaterialOrders.Selection materialSelection(ServerPlayer player, IGrid grid, long id, long rev, long ref) {
        var s = OPEN.get(player);
        if (s == null || player.containerMenu != s.menu || s.grid != grid || s.session != id || rev > s.revision
                || rev <= 0 || !s.origin() || !s.menu.stillValid(player) || !s.current()) return null;
        var target = ref == 0 ? null : s.targets.get(ref);
        if (ref != 0 && (target == null || rev != s.revision || DispatchBook.now() >= s.validUntil)) return null;
        var job = target == null ? null : target.job();
        if (job != null && (job.trace == null || !s.order.equals(job.trace.order)
                || !s.planId.equals(job.trace.plan) || target.control() == null
                || !TraceTarget.present(player, TraceTarget.entity(target.control())))) return null;
        return new MaterialOrders.Selection(s.order, s.planId, job == null ? null : job.trace.dispatch,
                job == null ? null : job.id, s.preview != null);
    }

    private Runnable materialReturn;

    static boolean materialAction(ServerPlayer p, IGrid grid, TraceCpu cpu, TraceTarget target, int action) {
        if (!(p.containerMenu instanceof AEBaseMenu menu) || network(menu) != grid || REMOTE.containsKey(p)
                || !menu.getCarried().isEmpty() || action != CONTROL && action != PATTERN && action != TRAVEL) return false;
        var s = OPEN.get(p);
        if (menu instanceof CraftingCPUMenu || menu instanceof CraftConfirmMenu) {
            if (s == null || s.menu != menu || s.cpu != cpu.cpu() || s.grid != grid) return false;
        } else {
            // The storage menu is still the live origin. Use the same lease and return locator as order actions.
            s = new TraceSessions(p, menu, grid);
            s.cpu = cpu.cpu();
            s.order = cpu.link().getCraftingID();
            s.planId = DispatchBook.order(cpu.link()).planId;
            s.validUntil = DispatchBook.now() + 20;
        }
        long now = DispatchBook.now();
        if (now - s.lastAction < 4 || !s.origin() || !menu.stillValid(p) || !s.current()
                || TraceTarget.availability(p, target.target(action)) != null || !target.valid(p, grid, action)) return false;
        s.lastAction = now;
        if (action == TRAVEL) s.travel(target);
        else {
            s.materialReturn = com.gtl.enhancedcore.common.materialtrace.MaterialSessions.bookmark(p);
            s.open(target, action);
            if (p.containerMenu == menu) s.materialReturn = null;
        }
        return p.containerMenu != menu;
    }

    private void error(String key) {
        TraceNetwork.respond(player, new TraceNetwork.Response(player.containerMenu.containerId, session, 0, -1, 0, text(key)));
    }

    private void open(TraceTarget t, int action) {
        var be = t.target(action);
        if (!RemoteProviderRange.allows(true, player.distanceToSqr(be.getBlockPos().getCenter()))) { error("far"); return; }
        if (!RemoteProviderOpen.prepare(be, player)) { error("unavailable"); return; }
        Object holder = action == CONTROL ? t.control() : t.source();
        long nonce = stamp();
        int slot = action == PATTERN ? t.slot() : -1;
        TraceNetwork.respond(player, new TraceNetwork.Response(menu.containerId, session, action, slot, nonce, null));
        if (holder instanceof MetaMachine m) {
            if (m instanceof MEPatternBufferPartMachine b && slot >= 0) TracePages.prepare(b.getPatternInventory(), slot);
            try { MachineUIFactory.INSTANCE.openUI(m, player); }
            finally { TracePages.clear(); }
        } else if (holder instanceof PatternProviderLogicHost host) {
            host.openMenu(player, holder instanceof AEBasePart part ? MenuLocators.forPart(part) : MenuLocators.forBlockEntity(be));
        }
        var opened = player.containerMenu;
        if (opened == menu || opened == player.inventoryMenu) { error("unavailable"); return; }
        var lease = new Lease(this, t, action, opened, nonce, DispatchBook.now() + 12000);
        if (!lease.holderMatches()) { player.closeContainer(); return; }
        watch(Set.of());
        OPEN.remove(player);
        REMOTE.put(player, lease);
    }

    private void travel(TraceTarget t) {
        if (!AssemblyManagerNetwork.isHolding(player)) { error("manager"); return; }
        if (player.isPassenger() || player.isSleeping() || player.isFallFlying() || player.isVehicle()) { error("state"); return; }
        if (!AssemblyManagerNetwork.claimTravel(player)) { error("cooldown"); return; }
        var level = player.serverLevel();
        var pos = t.target(TRAVEL).getBlockPos();
        var feet = AssemblyManagerTeleport.forOrder(level, player, pos, t.facing(), p -> TraceTarget.allowed(player, level, p));
        if (feet == null) { error("unsafe"); return; }
        var at = Vec3.atBottomCenterOf(feet);
        var event = new EntityTeleportEvent.TeleportCommand(player, at.x, at.y, at.z);
        if (MinecraftForge.EVENT_BUS.post(event) || event.getTargetX() != at.x || event.getTargetY() != at.y
                || event.getTargetZ() != at.z) { error("veto"); return; }
        if (player.containerMenu != menu || !origin() || !current() || level != player.serverLevel()
                || !AssemblyManagerNetwork.isHolding(player) || !t.valid(player, grid, TRAVEL)
                || !TraceTarget.allowed(player, level, feet) || !AssemblyManagerTeleport.safeForOrder(level, player, feet, pos)) {
            error("changed");
            return;
        }
        var delta = AssemblyManagerTeleport.aim(feet, pos).subtract(at.add(0, player.getEyeHeight(), 0));
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        player.teleportTo(level, at.x, at.y, at.z, yaw, pitch);
        if (player.serverLevel() != level || player.distanceToSqr(at) > .01) { error("veto"); return; }
        player.fallDistance = 0;
        player.setDeltaMovement(Vec3.ZERO);
        player.closeContainer();
        stop(player);
    }

    public static boolean authorized(ServerPlayer player, MetaMachine m) {
        var lease = REMOTE.get(player);
        return lease != null && lease.target.target(lease.action) == TraceTarget.entity(m) && lease.valid();
    }
    static UUID viewingTask(ServerPlayer player, MetaMachine machine) {
        var lease = REMOTE.get(player);
        return lease != null && lease.target.job() != null && authorized(player, machine) ? lease.target.job().id : null;
    }
    static boolean remote(ServerPlayer player) { return REMOTE.containsKey(player); }

    private record Lease(TraceSessions owner, TraceTarget target, int action, AbstractContainerMenu menu,
                         long nonce, long expiry) {
        boolean holderMatches() {
            Object holder = action == CONTROL ? target.control() : target.source();
            return menu instanceof ModularUIContainer ui && ui.getModularUI().holder == holder
                    || menu instanceof AEBaseMenu ae && ae.getTarget() == holder;
        }
        boolean valid() {
            var p = owner.player;
            var be = target.target(action);
            return p.containerMenu == menu && DispatchBook.now() < expiry && holderMatches() && owner.origin()
                    && owner.menu.stillValid(p) && owner.current() && RemoteProviderRange.allows(be.getLevel() == p.serverLevel(),
                    p.distanceToSqr(be.getBlockPos().getCenter())) && target.valid(p, owner.grid, action);
        }
        void back() {
            var p = owner.player;
            if (!menu.getCarried().isEmpty()) { owner.error("cursor"); return; }
            var locator = owner.menu.getLocator();
            if (!valid() || locator == null) { owner.error("expired"); return; }
            var old = owner.menu.getTarget();
            Object original = old instanceof AEBasePart ? locator.locate(p, appeng.api.parts.IPart.class)
                    : locator.locate(p, old.getClass());
            if (original != old && TraceTarget.entity(old) != null) { owner.error("expired"); return; }
            REMOTE.remove(p);
            if (!MenuOpener.open(owner.menu.getType(), p, locator) || !(p.containerMenu instanceof AEBaseMenu ae)
                    || network(ae) != owner.grid) {
                p.closeContainer();
                p.displayClientMessage(text("expired"), true);
                return;
            }
            if (ae instanceof CraftingStatusMenu status) {
                status.broadcastChanges();
                var serial = ((StatusAccess)status).trace$serials().get(owner.cpu);
                if (serial != null) status.selectCpu(serial);
            } else if (ae instanceof CraftConfirmMenu confirm && owner.preview != null) {
                // Closing the old confirmation released GTL's reservation. Use its native preview
                // calculation once on explicit return. Never auto-start or submit the previous plan.
                var output = owner.preview.finalOutput();
                var from = (ConfirmAccess)owner.menu;
                var to = (ConfirmAccess)ae;
                to.trace$queue(from.trace$queue());
                to.trace$requested(from.trace$requested());
                var mode = from.trace$requested() == null ? CalculationStrategy.REPORT_MISSING_ITEMS : CalculationStrategy.CRAFT_LESS;
                if (!((ILongCraftConfirmMenu)(Object)confirm).gtlcore$planLongAmountJob(output.what(), output.amount(), mode))
                    p.displayClientMessage(text("expired"), true);
            }
            if (owner.materialReturn != null) {
                try { owner.materialReturn.run(); }
                catch (RuntimeException invalid) { p.displayClientMessage(text("expired"), true); }
                finally { owner.materialReturn = null; }
            }
        }
    }

    @SubscribeEvent public static void sweep(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long tick = event.getServer().getTickCount();
        TraceAlerts.tick(tick);
        if (tick % 200 == 0) DispatchBook.sweep(tick);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) { stop(p); REMOTE.remove(p); TraceAlerts.logout(p); }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        for (var s : OPEN.values()) s.close();
        OPEN.clear();
        REMOTE.clear();
        TraceAlerts.clear();
        DispatchBook.clear();
        PlanTrace.clear();
    }
}
