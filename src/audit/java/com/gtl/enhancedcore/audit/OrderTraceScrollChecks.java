package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;

import appeng.api.stacks.*;
import appeng.client.Point;
import appeng.client.gui.me.crafting.CraftingStatusScreen;
import appeng.client.gui.widgets.Scrollbar;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gtl.enhancedcore.common.ordertrace.TraceView;
import com.gtl.enhancedcore.mixin.ordertrace.client.SelectionAccess;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraftforge.api.distmarker.*;
import org.gtlcore.gtlcore.mixin.ae2.gui.WidgetContainerAccessor;

/** Twenty-seven real steps, eight parallel look-alike outputs and one off-screen intermediate. */
final class OrderTraceScrollChecks {
    static AEKey first;
    static UUID clicked, chain;
    static int selected, offset, cpuScroll;
    static void chain(ServerLevel world) {
        AEKey prior=WATER;
        for(int n=0;n<3;n++) {
            var at=POS.east(n+1);
            OrderTraceMachineChecks.cable(world,at);
            var provider=provider(world,at.above());
            for(int k=0;k<9;k++) {
                int i=n*9+k;
                var item=new ItemStack(Items.PAPER);
                item.setHoverName(Component.literal("中间件 "+(i+1)));
                var output=i==26 ? targets[0] : AEItemKey.of(item);
                if(i==0)first=output;
                recipe(provider,k,output,i==1?2:1,prior,i==0?1000:1);
                prior=output;
            }
            provider.getLogic().updatePatterns();
        }
        record("27 step recipe; first intermediate "+first+" through "+targets[0]);
    }
    @OnlyIn(Dist.CLIENT)
    static Scrollbar scroll(Minecraft mc,String id) {
        return (Scrollbar)((WidgetContainerAccessor)field(panel(mc),"widgets")).gtlcore$getCompositeWidgets().get(id);
    }
    @OnlyIn(Dist.CLIENT)
    static void client(Minecraft mc) {
        if(!(mc.screen instanceof CraftingStatusScreen s) || view(mc)==null)return;
        var v=view(mc);
        int x=s.getGuiLeft(),y=s.getGuiTop();
        var cpu=scroll(mc,"selectCpuScrollbar");
        var table=scroll(mc,"scrollbar");
        var selector=(SelectionAccess)((WidgetContainerAccessor)field(panel(mc),"widgets")).gtlcore$getCompositeWidgets().get("selectCpuList");
        switch(++frames) {
            case 30 -> {
                inspect(mc);
                require(v.cpus().size()==9,"nine processes");
                for(int n=0;n<4;n++)s.mouseScrolled(x-43,y+58,-1);
                cpuScroll=cpu.getCurrentScroll();
                require(cpuScroll>0,"CPU wheel");
                mouse(mc,x-62,y+28);
            }
            case 38 -> {
                shot(mc,"cpus");
                var button=((WidgetContainerAccessor)field(panel(mc),"widgets")).gtlcore$getWidgets().get("suspendAll");
                var rowAtPointer=selector.trace$hit(new Point(-62,28));
                var tip=((appeng.client.gui.widgets.CPUSelectionList)(Object)selector).getTooltip(-62,28);
                record("bulk label=" + button.getMessage().getString() + " px=" + mc.font.width(button.getMessage())
                        + " rectangle=" + (button.getX()-x) + "+" + button.getWidth() + " hover=" + rowAtPointer.name().getString());
                require(mc.font.width(button.getMessage())<=button.getWidth()-4 &&
                        tip.getContent().stream().anyMatch(c -> c.getString().equals(rowAtPointer.name().getString())),
                        "button and native CPU tooltip");
                for(var hit:(List<?>)field(panel(mc),"hits")) {
                    var box=(Rect2i)field(hit,"area");
                    if(box.getX()>=0)continue;
                    var row=selector.trace$hit(new Point(box.getX()+5,box.getY()+4));
                    if(row==null || row.serial()==v.selected() || !row.currentJob().what().equals(SECOND))continue;
                    clicked=v.cpus().get(row.serial()).order();
                    record("scrolled CPU row "+row.serial()+" expected "+clicked);
                    local(mc,box.getX()+5,box.getY()+4);break;
                }
                require(clicked!=null,"visible CPU marks");
            }
            case 56 -> {
                inspect(mc);
                require(clicked.equals(v.order()) && panel(mc).open() && v.product().equals(SECOND),"same-product selection");
                escape(mc);
                selected=v.cpus().entrySet().stream().filter(e->e.getValue().product().equals(targets[0])).findFirst().orElseThrow().getKey();
                chain=v.cpus().get(selected).order();
                ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(selected);
            }
            case 83 -> {
                inspect(mc);shot(mc,"top");
                require(v.order().equals(chain) && v.find(first)!=null,"chain issue");
                require(v.count()==1 && v.find(targets[0])==null && !v.partial() && v.graphRejection(),
                        "one verified rejection, no synthetic downstream fault");
                for(int n=0;n<14;n++)s.mouseScrolled(x+92,y+76,-1);
                offset=table.getCurrentScroll();cpuScroll=cpu.getCurrentScroll();
                record("CPU offset "+cpuScroll+" table offset "+offset);
                require(offset>0,"table wheel");
            }
            case 93 -> {
                shot(mc,"scrolled");
                for(var hit:(List<?>)field(panel(mc),"hits")) {
                    var box=(Rect2i)field(hit,"area");
                    if(box.getX()<0)continue;
                    mouse(mc,x+box.getX()+5,y+box.getY()+4);
                    return;
                }
                throw new AssertionError("last rows should show the rejected intermediate");
            }
            case 99 -> {
                shot(mc,"hover");
                int px=(int)(mc.mouseHandler.xpos()/mc.getWindow().getGuiScale());
                int py=(int)(mc.mouseHandler.ypos()/mc.getWindow().getGuiScale());
                var stack=s.getStackUnderMouse(px,py);
                record("AE hovered "+stack+" expected "+first);
                require(stack!=null && first.equals(stack.stack().what()),"native hovered key");
                click(mc,px,py);
            }
            case 109 -> {
                shot(mc,"detail");require(panel(mc).open() && v.order().equals(chain)
                        && (long)field(panel(mc),"chosen")==v.find(first).id(),"correct issue");
                escape(mc);
            }
            case 120 -> {
                require(!panel(mc).open() && table.getCurrentScroll()==offset && cpu.getCurrentScroll()==cpuScroll,
                        "scroll restoration");
                record("PASS scroll, nine processes, same output switch, exact native hover and both offsets restored");
                done=true;
            }
        }
    }
}
