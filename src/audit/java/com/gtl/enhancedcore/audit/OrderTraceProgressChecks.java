package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;

import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.*;

/** A stopped controller, a progressing long order of the same key and a silent opaque provider on the same grid. */
final class OrderTraceProgressChecks {
    static volatile int submittedAt;
    static long completed;
    static UUID moving;
    static int observed, noticed, previousElapsed;
    static java.util.List<Integer> others;
    static void server(ServerPlayer p, ICraftingService service, IActionSource source) throws Exception {
        if (stage == 10) {
            plans.add(service.beginCraftingCalculation(p.serverLevel(), () -> source, OUTPUT, 1, CalculationStrategy.REPORT_MISSING_ITEMS));
            stage++;
        } else if (stage == 11 && plans.getLast().isDone()) {
            post(service, source, plans.size() - 1, null);
            submittedAt = ticks;
            stage++;
        } else if (stage == 12 && (ticks - submittedAt) % 240 == 0) {
            var current = IvBuffers.jobs(buffers[1]).getFirst();
            record("B after " + (ticks - submittedAt) + " ticks, completed=" + current.completedOperations +
                    " active tick=" + current.elapsed + " of " + current.duration);
            if (RUN.startsWith("fieldlongbatch")) {
                require(current.duration > 1200 && current.elapsed > previousElapsed && current.completedOperations == 0,
                        "same paid batch must still advance without any return");
                previousElapsed = current.elapsed;
            } else require(current.completedOperations > completed, "long order still progressing");
            completed = current.completedOperations;
        }
    }

    @OnlyIn(Dist.CLIENT)
    static void client(Minecraft mc, int n) {
        if (n == 40) {
            local(mc, 45, 169);
        } else if (n == 62) {
            inspect(mc);
            require(view(mc).cpus().size() == 3 && view(mc).cpus().values().stream().noneMatch(s -> s.severity() > NORMAL)
                    && view(mc).issues().getFirst().reason().getString().equals(text("paused").getString()), "pause all");
            shot(mc, "bulk-paused");
            others = view(mc).cpus().keySet().stream().filter(i -> i != view(mc).selected()).sorted().toList();
            local(mc, 143, 169);
        } else if (n == 82 || n == 120) {
            ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(others.get(n == 82 ? 0 : 1));
        } else if (n == 100 || n == 138) {
            require(view(mc).issues().getFirst().reason().getString().equals(text("paused").getString()), "individual paused");
            local(mc, 143, 169);
        } else if (n == 160) {
            var v = view(mc);
            require(v.cpus().values().stream().filter(s -> s.severity()==BLOCKED).count() == 2, "resume all");
            var b = v.cpus().entrySet().stream().filter(e -> e.getValue().severity()==NORMAL).findFirst().orElseThrow();
            moving = b.getValue().order();
            record("native pause all / resume each passed; selected moving order " + moving);
            ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(b.getKey());
            stage = 10;
        } else if (stage == 12 && ticks - submittedAt >= 40) {
            var v = view(mc);
            require(moving.equals(v.order()) && v.severity() == NORMAL, "false stall on moving machine");
            require(v.cpus().size() == 4 && v.cpus().values().stream().filter(s -> s.severity()==BLOCKED).count() == 2,
                    "unchanged A faults");
            var quiet = v.cpus().entrySet().stream().filter(e -> OUTPUT.equals(e.getValue().product())).findFirst().orElseThrow();
            int level = quiet.getValue().severity();
            ++observed;
            if (level == CHECK && noticed == 0) {
                noticed = ticks - submittedAt;
                record("opaque endpoint first CHECK after " + noticed + " ticks from submit");
            }
            require(level != BLOCKED && level != RING && (ticks - submittedAt >= 1200 || level == NORMAL), "opaque endpoint severity");
            if (ticks - submittedAt >= 1290) {
                inspect(mc);
                shot(mc, "mixed");
                if (RUN.startsWith("fieldlongbatch")) {
                    require(previousElapsed >= 1200, "paid work continued over the full threshold");
                    record("PASS single in-flight batch progressed without return over 60 s; last sampled tick=" + previousElapsed);
                }
                require(noticed >= 1200 && level == CHECK, "60s check");
                ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(quiet.getKey());
                stage = 13;
                frames = 200;
            }
        } else if (stage >= 13 && n == 222) {
            inspect(mc);
            require(view(mc).severity() == CHECK && view(mc).issues().getFirst().reason().getString().equals(text("opaque").getString()),
                    "no invented machine fault");
            entry(mc);
        } else if (stage >= 13 && n == 234) {
            shot(mc, "opaque");
            escape(mc);
        } else if (stage >= 13 && n == 247) {
            record("PASS ticks observed=" + observed + " warning=" + noticed + " bulk pause and resume");
            local(mc, 95, 169);
        } else if (stage >= 13 && n == 277) {
            record("bulk cancel result screen=" + mc.screen + " jobs=" + (panel(mc) == null ? -1 : view(mc).cpus().size()));
            require(view(mc).cpus().isEmpty(), "cancel all");
            record("PASS cancel all, no orphan badges");
            done = true;
        }
    }
}
