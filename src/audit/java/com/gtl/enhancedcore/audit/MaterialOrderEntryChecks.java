package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import static com.gtl.enhancedcore.audit.OrderTraceMachineChecks.*;
import static com.gtl.enhancedcore.audit.MaterialUiChecks.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import appeng.api.stacks.AEKey;
import appeng.client.gui.widgets.IconButton;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import com.gtl.enhancedcore.client.ordertrace.*;
import com.gtl.enhancedcore.common.materialtrace.MaterialView;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.mixin.ordertrace.StatusAccess;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.server.level.ServerPlayer;

/** Enter from the native table of a running CPU and change CPU while the authorized page is open. */
final class MaterialOrderEntryChecks {
    static volatile int flow;
    static int age, follow, scrolled;
    static MaterialView firstView;
    static AEKey selected;
    static void server(ServerPlayer p) {
        if(flow==0) {
            var job=IvBuffers.jobs(buffers[0]).getFirst();
            var r=MaterialOrders.receipt(job);
            require(MaterialOrders.showOrder(p,storage.getGrid(),r.order(),r.plan()),"reopen native CPU table");
            flow=1;
        } else if(flow==5) {
            MaterialFixtureChecks.intents(p);
            var s=(CraftingStatusMenu)p.containerMenu;
            var serials=((StatusAccess)s).trace$serials();
            var old=s.getSelectedCpuSerial();
            var other=serials.entrySet().stream().filter(e->e.getValue()!=old && e.getKey().isBusy()).findFirst().orElseThrow();
            s.selectCpu(other.getValue());
            require(s.getSelectedCpuSerial()!=old,"switch");
            record("CPU switch "+old+" -> "+s.getSelectedCpuSerial());
            flow=6;
        } else if(flow==7) {
            p.closeContainer();
            MaterialGameChecks.firstTick=ticks;
            step=15;
        }
    }
    static void client(Minecraft mc) {
        if(flow==0 || flow>=7)return;
        if(++age>180)throw new AssertionError("entry stage "+flow+" "+summary()+" "+mc.screen);
        if(age<12)return;
        if(flow==1 && mc.screen instanceof TracePanel.Host && TraceClient.previous()!=null) {
            require(TraceClient.previous().order().equals(MaterialGameChecks.order1),"initial CPU");
            var icon=mc.screen.children().stream().filter(c->c instanceof IconButton && c.getClass().getEnclosingClass()==MaterialClient.class)
                    .map(IconButton.class::cast).findFirst().orElseThrow();
            record("visible icon "+icon.visible+" "+icon.active);
            require(icon.visible && icon.active,"entry button");
            shot(mc,"native-order");
            click(mc,icon.getX()+7,icon.getY()+7);
        } else if(flow==2) {
            var hits=(List<?>)field(panel(mc),"materials");
            if(hits.isEmpty())return;
            var hit=hits.getFirst();
            selected=(AEKey)field(hit,"key");
            var rect=(Rect2i)field(hit,"area");
            record("pick native row "+selected+" visible="+hits.size());
            local(mc,rect.getX()+25,rect.getY()+10);mouse(mc,1,1);
        } else if(flow==3 && at(Tab.ORDER)) {
            take(mc,"from-order");
            firstView=page();
            require(page().data().scoped() && page().data().key().equals(selected),"order selection");
            press(mc,tr("switch",tr("network_id",Long.toHexString(page().data().generation()))).getString());
        } else if(flow==4 && at(Tab.ORDER) && TraceClient.previous()!=null) {
            if(follow==0) {
                if(page().data().scoped())return;
                var rows=page().data().rows();
                var row=rows.stream().filter(r->r.link() && "8000".equals(r.amount())).findFirst().orElseThrow();
                scrolled=(int)field(content(),"first");
                int limit=Math.max(0,rows.size()-(int)field(content(),"visible"));
                if(scrolled<Math.min(limit,rows.indexOf(row))) {
                    net.minecraftforge.client.ForgeHooksClient.onScreenKeyPressedPre(mc.screen,org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN,0,0);
                    age=9;return;
                }
                take(mc,"from-grid");
                press(mc,row.text().getString());
                follow++;age=0;return;
            }
            if(follow==1) {
                if(!page().data().scoped() || !TraceClient.previous().order().equals(MaterialGameChecks.order2))return;
                require(page().data().key().equals(selected),"other CPU retained key");
                take(mc,"cross-cpu");
                escape(mc);
                follow++;age=0;return;
            }
            if(page().data().scoped() || !TraceClient.previous().order().equals(MaterialGameChecks.order1))return;
            require(page().data().key().equals(selected),"back on original");
            require((int)field(content(),"first")==Math.min(scrolled,Math.max(0,page().data().rows().size()
                    -(int)field(content(),"visible"))),"restore network list scroll");
            record("PASS explicit cross CPU and return "+MaterialGameChecks.order1+" -> "+MaterialGameChecks.order2+" -> original scroll="+scrolled);
            firstView=page();
        } else if(flow==6 && !MaterialClient.active() && TraceClient.previous()!=null
                && !TraceClient.previous().order().equals(MaterialGameChecks.order1)) {
            MaterialClient.update(firstView);
            MaterialClient.update(new MaterialView(firstView.menu(),firstView.session(),0,1,firstView.time(),firstView.data()));
            require(!MaterialClient.active(),"out-of-order response");
            shot(mc,"new-cpu");
            record("PASS native order row, network scope, CPU switch and two stale views rejected");
        } else return;
        flow++;age=0;
    }
}
