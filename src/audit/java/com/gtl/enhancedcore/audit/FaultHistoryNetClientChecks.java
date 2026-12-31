package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.capture;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.field;
import static com.gtl.enhancedcore.audit.FaultHistoryChecks.press;
import static com.gtl.enhancedcore.audit.FaultHistoryNetChecks.*;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.clickOp;
import static com.gtl.enhancedcore.audit.FaultHistoryUiChecks.view;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Action.*;
import com.gtl.enhancedcore.client.production.ProductionScreen;
import com.gtl.enhancedcore.common.faulthistory.FaultProtocol.Intent;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
final class FaultHistoryNetClientChecks {
    private FaultHistoryNetClientChecks() {}
    private static boolean guest;
    private static String role;
    private static int ui, age, pages;
    private static CompoundTag last;
    private static Intent offered;
    private static long started;
    private static boolean rank(CompoundTag page, int count) {
        return page != null && page.getString("tab").equals("RANK") && !page.getBoolean("clipped")
                && page.getList("rows", 10).size()==count;
    }
    @SuppressWarnings("unchecked")
    static void client(Minecraft mc) throws Exception {
        if (++frames == 20) {
            guest = dir.endsWith("observer");
            role = guest ? "guest" : "host";
            mark(role);
            record("net client " + role + " ready");
        }
        if (frames > 2900) {
            shot(mc,"net-timeout");
            throw new AssertionError("net timeout at " + ui + ", screen " + mc.screen);
        }
        if (marked("finish")) {
            require(ui == 8, "waited for server to validate release");
            record("PASS " + role + " pages=" + pages);
            done = true;
            return;
        }
        if (!(mc.screen instanceof ProductionScreen)) return;
        age++;
        var view = view(mc);
        var page = view == null ? null : (CompoundTag)field(view, "data");
        if (page != null && page != last) { last = page; pages++; }
        if (ui == 0 && age >= 17) {
            press(mc, 180, 15);
        } else if (ui == 1 && page != null && page.getString("tab").equals("LIST") && age >= 10) {
            clickOp(mc, RANK);
            started = System.nanoTime();
        } else if (ui == 2 && rank(page,2)) {
            record("net first full rank ns=" + (System.nanoTime()-started) + " pages=" + pages);
            capture(mc, "net-" + role + "-rank");
            var rows = page.getList("rows",10);
            require(rows.getCompound(0).getString("c0").contains(AWAY_NAME)
                    && rows.getCompound(1).getString("c0").contains(HOME_NAME), "sorted by real downtime");
            mark(role+"rank");
        } else if (ui == 3 && marked("select") && age > 65) {
            require(rank(page,2), "stable simultaneous rank");
            if (guest) clickOp(mc, SELECT);
            else ui=5;
        } else if (ui == 4 && age>10 && page!=null && page.getString("tab").equals("LIST")
                && page.getBoolean("remote")) {
            clickOp(mc,SELECT);
        } else if (ui == 5 && age>10 && page != null && page.getString("tab").equals("DETAIL")) {
            clickOp(mc,ACTIONS);
        } else if (ui == 6 && guest && offered==null && age>10 && page != null && page.getString("tab").equals("ACTIONS")) {
            capture(mc,"net-guest-actions");
            require((page.getInt("actions") & TRAVEL.mask()) != 0 && page.getString("address").startsWith("192,"),
                    "actual remote choice and manager travel");
            offered = new Intent(page.getLong("session"),page.getLong("revision"),page.getLong("view"),1,TRAVEL,0);
            mark("armed");
            return;
        } else if (ui == 6 && guest && offered!=null && marked("claimed") && !marked("attempted")) {
            ((Consumer<Intent>)field(view,"sink")).accept(offered);
            mark("attempted");
            age=0;
            return;
        } else if (ui == 6 && marked("claimed") && age>35 && rank(page,guest?1:2)) {
            String raw=page.toString();
            require(raw.contains(HOME_NAME) && raw.contains(AWAY_NAME)==!guest, "scoped names");
            if (guest) {
                require(marked("attempted") && !raw.contains("192, 82, 17") && !page.getBoolean("remote")
                        && (page.getInt("actions") & (TRAVEL.mask()|CONTROL.mask()|ORDER.mask()|PATTERN.mask()))==0,
                        "no hidden location or action");
            }
            capture(mc,"net-" + role + "-restricted");
            mark(role+"restricted");
        } else if (ui == 7 && marked("close")) {
            mc.screen.onClose();
            mark(role+"closed");
        } else return;
        age = 0;
        ui++;
    }
}
