package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.field;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.clickOp;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;

import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridProfile;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtladd.gtladditions.common.machine.multiblock.part.WirelessEnergyNetworkTerminalPartMachineBase;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;

/** Player-owned ADD input on the actual machine in a disposable world. Change only the policy and supply. */
final class FaultHistoryGridChecks {
    static final boolean RUNNING = RUN.startsWith("fieldfaultreserve");
    private static final BigInteger FLOOR = BigInteger.TEN.pow(19);
    private static final BigInteger HELD = FLOOR.add(BigInteger.ONE);
    private static final BigInteger BELOW_RESUME = FLOOR.add(BigInteger.valueOf(1_000_000_000L));
    private static final BigInteger RESUME = FLOOR.add(BigInteger.valueOf(2_000_000_000L));
    private static final BigInteger CHARGED = RESUME.add(BigInteger.valueOf(1_000_000_000L));
    private static IvJob task;
    private static long incident, other;
    private static int frame;
    private static volatile int ui;

    private static BigInteger balance(ServerPlayer p) {
        return GridFlow.balance(GridFlow.account(p.getUUID()));
    }
    private static void supply(ServerPlayer p, BigInteger eu) {
        WirelessEnergyManager.setUserEU(p.getUUID(), eu);
        require(balance(p).equals(eu), "isolated team supply");
    }
    private static DiagnosticQuery query(ServerPlayer p) {
        var t = MaterialOrders.receipt(task);
        var grid = buffers[0].getGrid();
        return new DiagnosticQuery(p, DiagnosticQuery.Source.ORDER, 75, 1, grid, MaterialTraceAccess.generation(grid),
                t.order(), t.plan(), t.dispatch(), machines[0], task.id, 0, t.output(), 0, 0);
    }
    private static String details(ServerPlayer p, long key) {
        var lines = FaultHistoryAccess.detail(query(p), key).stream().map(c -> c.getString()).toList();
        record("grid incident=" + key + " balance=" + balance(p) + " evidence=" + lines);
        return lines.toString();
    }
    static void server(ServerPlayer p, ICraftingService service, IActionSource src) throws Exception {
        var m = machines[0];
        if (ticks > 1200) throw new AssertionError("reserve timeout step=" + step + " ui=" + ui);
        if (step == 2 && ticks > 110) {
            var terminal = (WirelessEnergyNetworkTerminalPartMachineBase) MetaMachine.getMachine(p.serverLevel(), m.getPos().west());
            terminal.setUUID(p.getUUID());
            supply(p, HELD);
            var input = GridEnergyInputs.find(m);
            record("grid terminal=" + terminal.getDefinition().getId() + " formed=" + m.isFormed()
                    + " bound=" + (IvBuffers.controller(buffers[0]) == m) + " balance=" + balance(p)
                    + " input=" + (input == null ? "missing" : input.gridEnergyAvailable()));
            require(m.isFormed() && input != null && input.gridEnergyAvailable().equals(HELD), "real grid terminal");
            var settings = Class.forName("com.gtl.enhancedcore.common.grid.GridStatus").getDeclaredMethod(
                    "save", MetaMachine.class, long.class, String.class, boolean.class, String.class, String.class);
            settings.setAccessible(true);
            long revision = (long)field(GridProfile.of(m), "revision");
            require("saved".equals(settings.invoke(null, m, revision, null, true, FLOOR.toString(), RESUME.toString())), "reserve enabled");
            classic = service.getCpus().stream().filter(c -> c instanceof CraftingCPUCluster).findFirst().orElseThrow();
            choose(p);
            since = ticks; step++;
        } else if (step == 3 && ticks - since >= 40) {
            submit(p, service, src, 0, 16000); step++;
        } else if (step == 4 && plans.stream().allMatch(Future::isDone)) {
            post(service, src, 0, classic);
            since = ticks; step++;
        } else if (step == 5 && ticks - since >= 50) {
            task = IvBuffers.jobs(buffers[0]).getFirst();
            var q = query(p);
            var event = FaultHistoryAccess.summary(q);
            record("grid denied task=" + task.id + " order=" + q.order() + " error=" + task.error
                    + " before=" + balance(p) + " active=" + task.active() + " history=" + event);
            require(event != null && event.active() && event.reason().equals("GRID_RESERVE") && !task.active()
                    && task.completedOperations == 0 && balance(p).equals(HELD), "no spurious debit");
            incident = event.id();
            String proof = details(p, incident);
            require(proof.contains(HELD.toString()) && proof.contains(FLOOR.toString()), "exact first floor and balance");
            approach(p);
            since = ticks; step++;
        } else if (step == 6 && ticks - since >= 30) {
            use(p, true);
            ui = 1; step++;
        } else if (step == 7 && ui == 2) {
            require(balance(p).equals(HELD), "unchanged during inspection");
            supply(p, BELOW_RESUME);
            since = ticks; step++;
        } else if (step == 8 && ticks - since >= 35) {
            var q = query(p);
            var now = FaultHistoryAccess.summary(q);
            var old = FaultHistoryAccess.latest(q, false);
            record("grid switched " + now + " previous=" + old);
            require(now != null && now.active() && now.reason().equals("GRID_RESUME")
                    && old != null && old.id() == incident && balance(p).equals(BELOW_RESUME), "reserve -> hysteresis");
            other = now.id();
            require(details(p, other).contains(BELOW_RESUME.toString()), "second threshold");
            supply(p, CHARGED);
            since = ticks; step++;
        } else if (step == 9 && ticks - since >= 40) {
            var q = query(p);
            var last = FaultHistoryAccess.latest(q, false);
            require(last != null && last.id() == other && FaultHistoryAccess.latest(q, true) == null
                    && FaultHistoryAccess.page(q, 0, 16).rows().size() == 2 && balance(p).compareTo(CHARGED) < 0
                    && (task.completedOperations > 0 || task.elapsed > 0), "recovered on a real start and payment");
            require(details(p, incident).contains(HELD.toString()), "old amount must not follow current supply");
            details(p, other);
            ui = 3; step++;
        } else if (step == 10 && ui == 4) {
            record("PASS player grid floor and resume, exact values above long, no debit until true recovery");
            done = true;
        }
    }
    static void client(Minecraft mc) {
        if (ui == 0 || !(mc.screen instanceof ProductionScreen)) return;
        int n = ++frame;
        if (ui == 1) {
            if (n == 3) {
                mc.options.guiScale().set(2);
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 960, 600);
                GLFW.glfwPollEvents(); mc.resizeDisplay();
            }
            if (n == 16) {mouse(mc, 20, 10); press(mc, 180, 16);}
            if (n == 39) clickOp(mc, SELECT);
            if (n == 65) {
                var page = capture(mc, "reserve-detail");
                require(page != null && page.getBoolean("active") && page.toString().contains(HELD.toString()), "floor detail");
                clickOp(mc, MORE);
            }
            if (n == 88) mouse(mc, (mc.screen.width-310)/2+70, (mc.screen.height-228)/2+117);
            if (n == 93) {capture(mc, "reserve-evidence"); ui = 2;}
        } else if (ui == 3 && n % 40 == 0) {
            var page = capture(mc, "reserve-kept");
            require(page != null && !page.getBoolean("active") && page.toString().contains(HELD.toString()), "immutable number");
            ui = 4;
        }
    }
}
