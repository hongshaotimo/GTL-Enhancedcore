package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.grid.GridAccess;
import com.gtl.enhancedcore.common.production.ProductionNetwork;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.property.PrivacyMode;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Loopback only. The two real players share a network, then the owner claims only the second controller. */
final class FaultHistoryNetChecks {
    private FaultHistoryNetChecks() {}
    static final String HOME_NAME = "一号冲压线", AWAY_NAME = "二号精加工线";
    private static double x, z;
    private static Path path(String id) {
        require(NET && RUN.matches("fieldnet03[0-9]+") && dir.getParent().getParent().endsWith("_work")
                && id.matches("[a-z]+"), "private test markers");
        return dir.getParent().resolve(RUN + "." + id);
    }
    static boolean marked(String id) { return Files.isRegularFile(path(id)); }
    static void mark(String id) throws Exception { Files.writeString(path(id), "ok", StandardOpenOption.CREATE_NEW); }
    private static boolean both(String stage) { return marked("host" + stage) && marked("guest" + stage); }
    private static DiagnosticQuery query(ServerPlayer p, int i) {
        return new DiagnosticQuery(p, DiagnosticQuery.Source.METER, 62L, 1L,
                null, 0L, null, null, null, machines[i], null, 0L, null, 0L, 0L);
    }
    private static int sessions() throws Exception {
        var f = ProductionNetwork.class.getDeclaredField("sessions");
        f.setAccessible(true);
        return ((Map<?,?>)f.get(null)).size();
    }
    static void server(ServerPlayer host) throws Exception {
        var guest = host.server.getPlayerList().getPlayerByName("TraceGuest");
        require(guest != null && !host.hasPermissions(2) && !guest.hasPermissions(2), "two non-OP clients");
        charge(0, true);
        charge(1, true);
        if (step == 7) {
            FaultHistoryUiChecks.rename(0, HOME_NAME);
            FaultHistoryUiChecks.rename(1, AWAY_NAME);
            approach(guest);
            var side = machines[0].getFrontFacing().getClockWise();
            guest.teleportTo(host.serverLevel(), guest.getX() + side.getStepX() * 1.5,
                    guest.getY(), guest.getZ() + side.getStepZ() * 1.5, guest.getYRot(), 0);
            guest.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(
                    Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(GTLEnhancedcore.id("assembly_manager")))));
            since = ticks;
            step++;
        } else if (step == 8 && ticks - since >= 22) {
            for (var player : List.of(host,guest)) {
                for (int i=0; i<2; i++) {
                    var event = FaultHistoryAccess.summary(query(player,i));
                    record("net " + player.getScoreboardName() + " device " + i + " " + event);
                    require(event != null && !event.active() && event.reason().equals("ENERGY"), "two genuine outages");
                }
                use(player, true);
            }
            step++;
        } else if (step == 9 && both("rank")) {
            require(sessions() == 2, "two meter sessions");
            record("net rank shared by two clients, sessions=" + sessions());
            mark("select");
            step++;
        } else if (step == 10 && marked("armed")) {
            var target = machines[1].getPos();
            var level = host.serverLevel();
            var before = FaultHistoryAccess.summary(query(guest, 1));
            require(before != null, "was visible");
            var data = FTBChunksAPI.api().getManager().getOrCreateData(host);
            data.getTeam().setProperty(FTBChunksProperties.BLOCK_INTERACT_MODE, PrivacyMode.PRIVATE);
            var result = data.claim(host.createCommandSourceStack(), new ChunkDimPos(level, target), false);
            require(result.isSuccess() && GridAccess.visible(host, level, target)
                    && !GridAccess.visible(guest, level, target) && GridAccess.visible(guest, level, machines[0].getPos()),
                    "only remote device protected");
            var denied = query(guest, 1);
            require(FaultHistoryAccess.summary(denied) == null && FaultHistoryAccess.coverage(denied) == null
                    && FaultHistoryAccess.page(denied, 0, 6).rows().isEmpty()
                    && FaultHistoryAccess.detail(denied, before.id()).isEmpty()
                    && FaultHistoryAccess.summary(query(host,1)).id() == before.id(), "per-viewer filtering");
            record("net FTB claim " + target.toShortString() + " host=visible guest=no summary, rows, detail or coverage");
            x = guest.getX();
            z = guest.getZ();
            since = ticks;
            mark("claimed");
            step++;
        } else if (step == 11 && both("restricted") && ticks-since > 60) {
            require(sessions()==2 && guest.containerMenu==guest.inventoryMenu
                    && Math.abs(x - guest.getX()) < 2 && Math.abs(z - guest.getZ()) < 2
                    && FaultHistoryAccess.summary(query(guest, 1)) == null, "old travel did not move guest");
            record("net rejected stale travel, guest=" + guest.position() + " sessions=" + sessions());
            mark("close");
            since = ticks;
            step++;
        } else if (step == 12 && both("closed") && ticks-since > 30) {
            require(sessions()==0,"released sessions");
            record("PASS two non-OP clients, two ranked devices, claim during remote actions, scoped rank 2/1, sessions=0");
            mark("finish");
            done = true;
        }
    }
}
