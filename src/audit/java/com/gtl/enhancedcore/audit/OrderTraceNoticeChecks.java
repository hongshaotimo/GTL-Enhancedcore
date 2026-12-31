package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;

import appeng.api.networking.crafting.CalculationStrategy;
import appeng.core.AEConfig;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftConfirmMenu;
import com.gtl.enhancedcore.client.ordertrace.TraceClient;
import com.gtl.enhancedcore.common.ordertrace.TraceAlerts;
import com.gtl.enhancedcore.common.ordertrace.TraceView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.*;

final class OrderTraceNoticeChecks {
    static boolean submitted, closed;
    static int received, lastTime, since;
    static void server(ServerPlayer p) throws Exception {
        if(step==2 && ticks>65) {
            require(MenuOpener.open(CraftConfirmMenu.TYPE,p,MenuLocators.forPart(terminal)),"real confirmation");
            var menu=(CraftConfirmMenu)p.containerMenu;
            require(menu.planJob(SECOND,16,CalculationStrategy.REPORT_MISSING_ITEMS),"ordinary graph request");
            step++;
        }
        if(step==3 && ticks%40==0) {
            var field=TraceAlerts.class.getDeclaredField("WATCHES");field.setAccessible(true);
            var watches=(java.util.Collection<?>)field.get(null);
            record("owner watches "+watches.size()+" menu="+p.containerMenu.getClass().getSimpleName());
        }
    }

    @OnlyIn(Dist.CLIENT)
    static void client(Minecraft mc) throws Exception {
        if(!submitted) {
            if(!(mc.player.containerMenu instanceof CraftConfirmMenu menu) || view(mc)==null ||
                    menu.getPlan()==null || !SECOND.equals(view(mc).product()))return;
            if(++frames!=15)return;
            require(AEConfig.instance().isNotifyForFinishedCraftingJobs(),"enabled in isolated profile");
            inspect(mc);shot(mc,"start");
            menu.startJob();submitted=true;frames=0;
            return;
        }
        if(!closed && !(mc.player.containerMenu instanceof CraftConfirmMenu)) {
            if(mc.screen!=null)mc.screen.onClose();
            record("real confirmation submitted, terminal closed");closed=true;
        }
        var text=Gui.class.getDeclaredField("f_92990_");text.setAccessible(true);
        var time=Gui.class.getDeclaredField("f_92991_");time.setAccessible(true);
        var overlay=(Component)text.get(mc.gui);
        int duration=time.getInt(mc.gui);
        if(duration>lastTime && overlay!=null && overlay.getString().equals(TraceView.text("notice").getString())) {
            record("actionbar "+overlay.getString()+" duration="+duration+" screen="+mc.screen);
            require(closed && mc.screen==null && ++received==1,"one silent notification, no forced GUI");
            since=frames;
        }
        if(received==1 && frames==since+6)shot(mc,"alert");
        lastTime=duration;
        if(++frames>=190) {
            require(received==1 && duration<=0,"once only");
            var config=AEConfig.instance();
            try {
                config.setNotifyForFinishedCraftingJobs(false);
                TraceClient.notice();
                require(time.getInt(mc.gui)<=0,"client opt out");
            } finally { config.setNotifyForFinishedCraftingJobs(true); }
            record("PASS real confirmation, one non-modal owner alert during continuing rejection, AE opt-out suppressed control");
            done=true;
        }
    }
}
