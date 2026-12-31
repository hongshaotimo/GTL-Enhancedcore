package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.hepdd.gtmthings.api.misc.GlobalVariableStorage;
import com.hepdd.gtmthings.utils.TeamUtil;
import java.math.BigInteger;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** Server thread only. An explicit work scope disambiguates shared hatches without inventing a consumer. */
@Mod.EventBusSubscriber(modid = "gtl_enhancedcore")
public final class GridFlow {
    private GridFlow() {}
    private static final ThreadLocal<MetaMachine> CURRENT = new ThreadLocal<>();
    private static final Set<MetaMachine> WAITING = Collections.newSetFromMap(new WeakHashMap<>());
    private static MinecraftServer server;
    static GridWindow window;
    static boolean installed;

    @SubscribeEvent public static void start(ServerAboutToStartEvent event) {
        server = event.getServer();
        window = new GridWindow(server.getTickCount());
        WAITING.clear();
        if (ModList.get().isLoaded("gtmadvancedhatch")) {
            try {
                Class.forName("com.xingmot.gtmadvancedhatch.api.GridSettlement", false, GridFlow.class.getClassLoader());
                HatchHooks.install();
                installed = true;
            } catch (ClassNotFoundException olderHatch) { installed = false; }
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        if (server != event.getServer()) return;
        if (installed) HatchHooks.clear();
        WAITING.clear();
        CURRENT.remove();
        installed = false;
        server = null;
        window = null;
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || server != event.getServer()) return;
        int now = server.getTickCount();
        window.advance(now);
        if (installed) HatchHooks.snapshotChanges();
        if (now % 20 != 0 || WAITING.isEmpty()) return;
        for (var machine : List.copyOf(WAITING)) {
            var p = GridProfile.of(machine);
            if (p == null || !p.enabled || machine.getHolder().getSelf().isRemoved()) {
                WAITING.remove(machine);
                continue;
            }
            boolean released = p.held.entrySet().removeIf(entry ->
                    balance(entry.getKey()).compareTo(p.resume.max(p.floor.add(entry.getValue()))) >= 0);
            if (released) {
                machine.markDirty();
                p.wake(machine);
            }
            if (p.held.isEmpty()) WAITING.remove(machine);
        }
    }

    public static void partChanged(MetaMachine part) {
        if (installed) HatchHooks.changed(part);
    }
    public static void loaded(MetaMachine m) {
        if (!(m.getLevel() instanceof ServerLevel level) || level.getServer() != server) return;
        if (m instanceof GridProfile.Host host && !host.enhanced$grid().held.isEmpty()) watch(m);
        if (installed) HatchHooks.loaded(m);
    }
    public static void unloaded(MetaMachine m) {
        if (!(m.getLevel() instanceof ServerLevel level) || level.getServer() != server) return;
        WAITING.remove(m);
        if (installed) HatchHooks.unloaded(m);
    }
    static void watch(MetaMachine m) { WAITING.add(m); }
    public static final class Scope implements AutoCloseable {
        private final MetaMachine previous;
        Scope(MetaMachine machine) {
            previous = CURRENT.get();
            CURRENT.set(machine);
        }
        @Override public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
    public static Scope enter(MetaMachine machine) { return new Scope(machine); }
    public static MetaMachine current() { return CURRENT.get(); }

    static MetaMachine consumer(MetaMachine source) {
        if (source == null || !(source.getLevel() instanceof ServerLevel level)
                || level.getServer() != server || source.getHolder().getSelf().isRemoved()) return null;
        if (source instanceof GridProfile.Host) return source;
        if (!(source instanceof MultiblockPartMachine part)) return null;
        var machine = current();
        if (machine instanceof GridProfile.Host && machine.getLevel() == part.getLevel()
                && machine instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController host
                && host.isFormed() && part.hasController(machine.getPos()) && host.getParts().contains(part)) return machine;
        if (part instanceof GridAccess.Positions pos && pos.enhanced$controllers().size() == 1) {
            var owners = GridAccess.controllers(part);
            if (owners.size() == 1) return owners.getFirst();
        }
        return null;
    }
    public static UUID account(UUID owner) { return owner == null ? null : TeamUtil.getTeamUUID(owner); }
    public static BigInteger balance(UUID account) {
        return account == null ? BigInteger.ZERO :
                GlobalVariableStorage.GlobalEnergy.getOrDefault(account, BigInteger.ZERO).max(BigInteger.ZERO);
    }
    public static boolean preflight(MetaMachine machine, UUID owner, BigInteger charge) {
        if (!installed || machine == null || machine.isRemote() || owner == null) return true;
        var controller = consumer(machine);
        var p = GridProfile.of(controller);
        if (p == null || !p.enabled) return true;
        var grid = account(owner);
        var available = balance(grid);
        boolean allowed = p.check(controller, grid, available, charge);
        if (!allowed) com.gtl.enhancedcore.common.faulthistory.FaultSignals.reserve(
                controller, charge, available, p.floor, p.resume, false);
        return allowed;
    }
    static boolean serverThread() { return server != null && server.isSameThread(); }
    static int tick() { return server.getTickCount(); }

    /** A single successful withdrawal, optionally followed by a partial or complete reversal. */
    public static final class Receipt {
        GridWindow ledger;
        GridWindow.Key key;
        int tick;
        BigInteger remaining;
        public boolean pay(BooleanSupplier transfer) {
            if (!installed) return transfer.getAsBoolean();
            if (key != null) return false;
            return HatchHooks.capture(this, false, transfer);
        }
        public boolean refund(BooleanSupplier transfer) {
            if (!installed) return transfer.getAsBoolean();
            if (ledger != window || remaining == null || remaining.signum() <= 0) return false;
            return HatchHooks.capture(this, true, transfer);
        }
    }
}
