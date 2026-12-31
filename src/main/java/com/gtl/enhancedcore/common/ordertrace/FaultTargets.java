package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerNetwork;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerTeleport;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/**
 * The history is not a TraceSessions lease. Open an actual nearby machine, or travel
 * with the same real manager, cooldown, claim checks and landing rules as order tracking.
 */
public final class FaultTargets {
    private FaultTargets() {}

    // A missing CPU does not prove completion. Retain a single terminal bit only for exact,
    // observed links. A completed link may disappear from DispatchBook before the next poll.
    private static final class Witness {
        final UUID plan;
        final WeakReference<ICraftingLink> original;
        boolean ended;
        Witness(UUID plan, ICraftingLink link) {
            this.plan = plan;
            original = new WeakReference<>(link);
            ended = link.isDone() || link.isCanceled();
        }
    }
    private static final LinkedHashMap<UUID, Witness> tracked = new LinkedHashMap<>();
    public static void track(IvJob job) {
        var receipt = job.trace;
        if (receipt == null) return;
        var old = tracked.get(receipt.order);
        if (old != null && old.plan.equals(receipt.plan) && (old.ended || old.original.get() != null)) return;
        var order = DispatchBook.recorded(receipt.order);
        if (order == null || !receipt.plan.equals(order.planId)) return;
        var branch = order.branches.get(receipt.dispatch);
        var link = order.link.get();
        if (link == null || !receipt.order.equals(link.getCraftingID()) || branch == null || branch.receipt != receipt
                || !branch.accepted || branch.uncertain) return;
        if (tracked.size() >= 2048 && old == null) tracked.pollFirstEntry();
        tracked.put(receipt.order, new Witness(receipt.plan, link));
    }
    public static void terminal(ICraftingLink link) {
        if (tracked.isEmpty()) return;
        var state = tracked.get(link.getCraftingID());
        if (state != null && state.original.get() == link) state.ended = true;
    }
    public static void clear() { tracked.clear(); }
    public static boolean ended(UUID order, UUID plan) {
        var state = tracked.get(order);
        return state != null && state.plan.equals(plan) && state.ended;
    }
    /** After the task leaves the buffer, only this same installed endpoint and an exact
     * surviving receipt can lead to the original live CPU. No slot or job action is inferred. */
    public static boolean retained(ServerPlayer p, MetaMachine m, MEPatternBufferPartMachine b, IGrid grid,
                                   UUID controller, UUID buffer, UUID order, UUID plan, UUID dispatch, AEKey key) {
        if (!(m instanceof WorkableMultiblockMachine host) || !host.isFormed() || !ParallelTrace.allowed(p, host)
                || !ParallelTrace.allowed(p, b) || b.getGrid() != grid || !b.getMainNode().isActive()) return false;
        var state = IvBuffers.state(b);
        if (state == null || !state.healthy() || !buffer.equals(state.identity) || !state.owner.equals(IvBuffers.ownerKey(host))
                || IvBuffers.controller(b) != host || TraceTarget.resolve(p, grid, b, null, null, false) == null) return false;
        var tag = host.getHolder().getSelf().getPersistentData();
        if (!tag.hasUUID(DispatchReceipt.MACHINE_ID) || !controller.equals(tag.getUUID(DispatchReceipt.MACHINE_ID))) return false;
        if (ended(order, plan)) return key == null;
        var record = DispatchBook.recorded(order);
        if (record == null || !plan.equals(record.planId)) return false;
        var branch = record.branches.get(dispatch);
        if (branch == null || !branch.accepted || branch.uncertain || !plan.equals(branch.plan)) return false;
        var receipt = branch.receipt;
        return receipt != null && receipt.matches(host) && receipt.order.equals(order) && receipt.plan.equals(plan)
                && receipt.dispatch.equals(dispatch) && receipt.buffer.equals(buffer)
                && (key == null || key.equals(receipt.output) || receipt.inputs.containsKey(key));
    }
    /** Accepted into ME for this dispatch's primary key, never a CPU acknowledgement. */
    public static java.math.BigInteger returned(IvJob job, appeng.api.stacks.AEKey key) {
        var t = job == null ? null : job.trace;
        return t != null && t.output.equals(key) ? t.returned : null;
    }
    public static boolean near(ServerPlayer p, MetaMachine m) {
        return m != null && p.distanceToSqr(m.getPos().getCenter()) <= 64
                && ParallelTrace.allowed(p, m) && TraceTarget.canOpen(p, m);
    }
    public static boolean control(ServerPlayer p, MetaMachine m) {
        if (!near(p, m) || !p.containerMenu.getCarried().isEmpty()) return false;
        var menu = p.containerMenu;
        MachineUIFactory.INSTANCE.openUI(m, p);
        return p.containerMenu != menu && p.containerMenu != p.inventoryMenu;
    }
    public static boolean pattern(ServerPlayer p, MetaMachine m, MEPatternBufferPartMachine b, IvJob j, IGrid grid, int slot) {
        if (!near(p, b) || slot < 0 || !p.containerMenu.getCarried().isEmpty()
                || !ParallelTrace.patternValid(p, m, b, j, grid)) return false;
        var target = TraceTarget.resolve(p, grid, b, null, j, false);
        if (target == null || target.slot() != slot || !target.valid(p, grid, TraceView.PATTERN)) return false;
        TracePages.prepare(b.getPatternInventory(), slot);
        try { return control(p, b); }
        finally { TracePages.clear(); }
    }
    private static boolean capable(ServerPlayer p) {
        return AssemblyManagerNetwork.isHolding(p) && !p.isPassenger() && !p.isSleeping()
                && !p.isFallFlying() && !p.isVehicle() && p.containerMenu.getCarried().isEmpty();
    }
    public static String travel(ServerPlayer p, MetaMachine target, BooleanSupplier valid) {
        if (!AssemblyManagerNetwork.isHolding(p)) return "manager";
        if (!capable(p) || !ParallelTrace.allowed(p, target) || !valid.getAsBoolean()) return "unavailable";
        if (!AssemblyManagerNetwork.claimTravel(p)) return "cooldown";
        var menu = p.containerMenu;
        var level = p.serverLevel();
        var pos = target.getPos();
        var facing = target.hasFrontFacing() ? target.getFrontFacing() : Direction.NORTH;
        var feet = AssemblyManagerTeleport.forOrder(level, p, pos, facing, at -> TraceTarget.allowed(p, level, at));
        if (feet == null) return "unsafe";
        var at = Vec3.atBottomCenterOf(feet);
        var event = new EntityTeleportEvent.TeleportCommand(p, at.x, at.y, at.z);
        if (MinecraftForge.EVENT_BUS.post(event) || event.getTargetX() != at.x || event.getTargetY() != at.y
                || event.getTargetZ() != at.z) return "unsafe";
        if (p.containerMenu != menu || level != p.serverLevel() || !capable(p) || !valid.getAsBoolean()
                || !ParallelTrace.allowed(p, target) || !TraceTarget.allowed(p, level, feet)
                || !AssemblyManagerTeleport.safeForOrder(level, p, feet, pos)) return "unavailable";
        var delta = AssemblyManagerTeleport.aim(feet, pos).subtract(at.add(0, p.getEyeHeight(), 0));
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        p.teleportTo(level, at.x, at.y, at.z, yaw, pitch);
        if (p.serverLevel() != level || p.distanceToSqr(at) > .01) return "unsafe";
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.closeContainer();
        return "";
    }
}
