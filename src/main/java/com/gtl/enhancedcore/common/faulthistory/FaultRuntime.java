package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.grid.FaultGrid;
import java.lang.ref.WeakReference;
import java.time.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.*;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only the server thread writes. No timer, worker or loaded-machine scan. */
@Mod.EventBusSubscriber(modid = "gtl_enhancedcore")
public final class FaultRuntime {
    private FaultRuntime() {}
    static FaultStore data;
    static FaultLedger book;
    private static MinecraftServer server;
    static boolean enabled = true;
    static long epoch, failures;
    private static final Map<MetaMachine, Device> bound = new WeakHashMap<>();
    private static long sweep;
    static int zone;

    @SubscribeEvent public static void start(ServerStartingEvent event) {
        server = event.getServer();
        epoch = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        failures = 0;
        bound.clear();
        try {
            data = server.overworld().getDataStorage().computeIfAbsent(FaultStore::load, FaultStore::new, FaultStore.ID);
            book = data.ledger;
            book.clock.step(System.currentTimeMillis());
            if (book.dropped > 0 && book.lastDrop == 0) book.lastDrop = book.clock.now;
            zone = OffsetDateTime.now().getOffset().getTotalSeconds();
        } catch (RuntimeException unavailable) { failures++; data = null; book = null; }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || event.getServer() != server || book == null) return;
        var c = book.clock;
        c.step(System.currentTimeMillis());
        if (c.tick % 200 == 0) {
            if (!book.devices.isEmpty()) data.setDirty();
            zone = OffsetDateTime.now().getOffset().getTotalSeconds();
        }
        // Reap one old index entry at a time, independent of the number of viewers.
        if (c.tick % 4 == 0 && !book.recent.isEmpty()) {
            var next = book.recent.higherEntry(sweep);
            if (next == null) { sweep = 0; return; }
            var d = next.getValue();
            sweep = next.getKey();
            if (d.activeCount == 0 && d.impact < c.now - FaultClock.HOUR) {
                book.recent.remove(sweep);
                d.index = 0;
                book.indexRevision++;
            }
        }
    }
    @SubscribeEvent public static void beforeStop(ServerStoppingEvent event) {
        if (server != event.getServer() || book == null) return;
        // Open incidents are frozen as interrupted in the saved snapshot.
        if (!book.devices.isEmpty()) data.setDirty();
    }
    @SubscribeEvent public static void pages(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer() == server)
            FaultQueue.service(server);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        if (server != event.getServer()) return;
        com.gtl.enhancedcore.common.ordertrace.FaultTargets.clear();
        FaultQueue.clear();
        bound.clear();
        data = null;
        book = null;
        server = null;
        sweep = epoch = 0;
    }
    static boolean observing() { return enabled && server != null && server.isSameThread() && book != null; }
    public static void terminal(appeng.api.networking.crafting.ICraftingLink link) {
        if (server == null || book == null || !server.isSameThread()) return;
        try { com.gtl.enhancedcore.common.ordertrace.FaultTargets.terminal(link); }
        catch (RuntimeException ex) { failures++; }
    }
    static Device get(MetaMachine machine, boolean create) {
        if (!enabled || book == null || !(machine instanceof WorkableMultiblockMachine)
                || !(machine.getLevel() instanceof ServerLevel level) || server != level.getServer()
                || !server.isSameThread()) return null;
        var d = bound.get(machine);
        if (d != null && !d.evicted && d.attached != null && d.attached.get() == machine
                && d.site.id().equals(FaultGrid.identity(machine))) return d;
        if (d != null) {
            bound.remove(machine);
            if (!d.evicted && d.attached != null && d.attached.get() == machine) d.disconnect(End.REPLACED);
        }
        var id = FaultGrid.identity(machine);
        if (id == null) return null;
        d = book.devices.get(id);
        if (d == null && !create) return null;
        // When the cache is saturated probe for a free slot at most once per 10 seconds per
        // controller. Spread retries instead of allocating a Site on every job's hot callback.
        if (d == null && book.devices.size() >= MAX_DEVICES && Math.floorMod(book.clock.tick ^ id.getLeastSignificantBits(), 200) != 0)
            return null;
        var site = new Site(id, level.dimension().location().toString(), machine.getPos().asLong(),
                machine.getDefinition().getId().toString());
        if (d == null) d = book.device(site);
        if (d == null || !d.site.equals(site)) return null;
        if (d.attached != null && d.attached.get() != machine) {
            if (d.attached.get() instanceof MetaMachine prior && !prior.getHolder().getSelf().isRemoved()) return null;
            d.disconnect(End.INTERRUPTED);
        }
        d.attached = new WeakReference<>(machine);
        bound.put(machine, d);
        return d;
    }

    static void unload(MetaMachine machine) {
        if (book == null || !server.isSameThread()) return;
        var d = bound.remove(machine);
        if (d == null || d.evicted || d.attached == null || d.attached.get() != machine) return;
        d.disconnect(End.INTERRUPTED);
        d.touched = book.clock.now;
        data.setDirty();
    }
}
