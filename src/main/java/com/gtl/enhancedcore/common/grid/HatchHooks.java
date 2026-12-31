package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.xingmot.gtmadvancedhatch.api.GridSettlement;
import com.xingmot.gtmadvancedhatch.api.adaptivenet.AdaptivePort;
import java.math.BigInteger;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Loaded only when the installed hatch provides the settlement boundary. */
final class HatchHooks implements GridSettlement.Listener {
    private record Transfer(GridFlow.Receipt receipt, boolean refund) {}
    private static final ThreadLocal<Transfer> CAPTURE = new ThreadLocal<>();
    static void install() {
        GridSettlement.install(new HatchHooks());
        AdaptivePort.Changes.observe(AdaptiveDirectory::record);
        AdaptivePort.Changes.onConfigure(GridAccess::session);
        AdaptivePort.Changes.onVoltageChange(controller -> {
            if (controller instanceof GridGuard.Electrical cache) cache.enhanced$refreshVoltage();
        });
    }
    static void clear() {
        AdaptivePort.Changes.observe(p -> {});
        AdaptivePort.Changes.onConfigure((player, machine) -> true);
        AdaptivePort.Changes.onVoltageChange(c -> {});
        pending.clear();
        GridSettlement.install(null);
        CAPTURE.remove();
    }
    private static final java.util.Set<AdaptivePort> pending =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    static void changed(MetaMachine machine) {
        if (machine instanceof AdaptivePort port && GridFlow.serverThread()) pending.add(port);
    }
    static void snapshotChanges() {
        if (pending.isEmpty()) return;
        // Part callbacks run while the controller is still rebuilding its parts list.
        var ports = java.util.List.copyOf(pending);
        pending.clear();
        for (var port : ports) {
            if (GridAccess.at(port.getServerLevel(), port.getBlockPos()) == port) AdaptiveDirectory.record(port);
        }
    }
    static void loaded(MetaMachine machine) {
        if (machine instanceof AdaptivePort port) AdaptiveDirectory.record(port);
    }
    static void unloaded(MetaMachine machine) {
        if (machine instanceof AdaptivePort port) {
            pending.remove(port);
            AdaptiveDirectory.unload(port);
        }
    }

    static boolean capture(GridFlow.Receipt receipt, boolean refund, BooleanSupplier call) {
        Transfer previous = CAPTURE.get();
        CAPTURE.set(new Transfer(receipt, refund));
        try { return call.getAsBoolean(); }
        finally {
            if (previous == null) CAPTURE.remove();
            else CAPTURE.set(previous);
        }
    }
    @Override public boolean allow(UUID account, MetaMachine source, BigInteger balance, BigInteger amount) {
        if (!GridFlow.serverThread()) return !(source instanceof GridProfile.Host || source instanceof GridAccess.Positions);
        var machine = GridFlow.consumer(source);
        var p = GridProfile.of(machine);
        boolean allowed = p == null || p.check(machine, account, balance, amount);
        if (!allowed) com.gtl.enhancedcore.common.faulthistory.FaultSignals.reserve(
                machine, amount, balance, p.floor, p.resume, true);
        return allowed;
    }
    @Override public boolean matchesCredit(UUID account, MetaMachine source, BigInteger amount) {
        // Ordinary generation and old balances have no receipt and are always admitted.
        var active = CAPTURE.get();
        if (active == null || !active.refund) return true;
        var receipt = active.receipt;
        return receipt.ledger == GridFlow.window && receipt.key.account().equals(account)
                && amount.compareTo(receipt.remaining) <= 0;
    }
    @Override public void committed(UUID account, MetaMachine source, BigInteger delta, BigInteger balance) {
        if (!GridFlow.serverThread()) return;
        var capture = CAPTURE.get();
        if (delta.signum() > 0 && (capture == null || !capture.refund)) return;
        var controller = GridFlow.consumer(source);
        var p = GridProfile.of(controller);
        int now = GridFlow.tick();
        var window = GridFlow.window;
        if (delta.signum() > 0) {
            var receipt = capture.receipt;
            if (receipt.ledger != window || !receipt.key.account().equals(account)
                    || receipt.remaining.compareTo(delta) < 0) return;
            CAPTURE.remove();
            receipt.remaining = receipt.remaining.subtract(delta);
            window.reverse(now, receipt.tick, receipt.key, delta);
            if (p != null && receipt.key.source() != null && receipt.key.source().id().equals(p.identity))
                GridInsights.notify(controller, delta.negate());
            return;
        }
        var site = p == null ? null : new GridWindow.Source(p.identity, controller.getLevel().dimension().location(),
                controller.getPos().immutable(), controller.getBlockState().getBlock().getDescriptionId());
        var key = new GridWindow.Key(account, site);
        window.debit(now, key, p == null ? "" : p.name, delta.negate());
        if (capture != null && !capture.refund && capture.receipt.key == null) {
            var receipt = capture.receipt;
            CAPTURE.remove();
            receipt.key = key;
            receipt.tick = now;
            receipt.ledger = window;
            receipt.remaining = delta.negate();
        }
        GridInsights.notify(controller, delta.negate());
    }
}
