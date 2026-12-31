package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.SortData.*;
import appeng.client.gui.Icon;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.processreview.ReviewData;
import com.gtl.enhancedcore.common.processreview.SortWidget;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Keep the upstream container alive while the modal owns pointer and keyboard input. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT)
public final class SortOverlay {
    private static SortOverlay active;
    private final SortWidget widget;
    private final Screen parent;
    private final ReviewFace face=new ReviewFace();
    private final List<Hit> hits=new ArrayList<>();
    private Page page;
    private boolean waiting;
    private GuiGraphics g;
    private Font f;
    private int mx,my;
    private List<Component> tips;
    private record Hit(int x,int y,int w,int h,Runnable click) {
        boolean contains(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }
    private SortOverlay(SortWidget widget,Screen parent) { this.widget=widget;this.parent=parent; }
    public static void open(SortWidget widget) {
        var parent=Minecraft.getInstance().screen;
        if (parent==null) return;
        active=new SortOverlay(widget,parent);
        active.send(Action.OPEN,0);
    }
    public static void receive(SortWidget widget,Page update) {
        if (active==null || active.widget!=widget) return;
        active.page=update;active.waiting=false;active.hits.clear();
    }
    private void send(Action action,int value) {
        if (waiting) return;
        waiting=true;hits.clear();
        widget.request(action,page==null?0:page.token(),value);
    }
    private static boolean showing(ScreenEvent e) { return active!=null && e.getScreen()==active.parent; }
    @SubscribeEvent public static void closed(ScreenEvent.Closing e) { if (showing(e)) active=null; }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void render(ScreenEvent.Render.Pre e) {
        if (showing(e)) e.setCanceled(true);
    }
    // Forge still fires Post for a cancelled container. Draw after the sidebars and their item depth pass.
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void modal(ScreenEvent.Render.Post e) {
        if (!showing(e)) return;
        var g=e.getGuiGraphics();
        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0,0,700);
            active.draw(g,e.getMouseX(),e.getMouseY());
            g.flush();
        } finally { g.pose().popPose(); }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void press(ScreenEvent.MouseButtonPressed.Pre e) {
        if (!showing(e)) return;
        e.setCanceled(true);
        if (e.getButton()==1) { active=null;return; }
        if (e.getButton()==0) for(var hit:active.hits)
            if (hit.contains(e.getMouseX(),e.getMouseY())) { hit.click.run();return; }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void release(ScreenEvent.MouseButtonReleased.Pre e) {
        if (showing(e)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void drag(ScreenEvent.MouseDragged.Pre e) {
        if (showing(e)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void scroll(ScreenEvent.MouseScrolled.Pre e) {
        if (!showing(e)) return;
        e.setCanceled(true);
        if (active.page!=null) active.send(Action.PAGE,active.page.page()+(e.getScrollDelta()<0?1:-1));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void key(ScreenEvent.KeyPressed.Pre e) {
        if (!showing(e)) return;
        e.setCanceled(true);
        if (e.getKeyCode()==GLFW.GLFW_KEY_ESCAPE || Minecraft.getInstance().options.keyInventory.matches(e.getKeyCode(),e.getScanCode()))
            active=null;
        else if (active.page!=null && (e.getKeyCode()==GLFW.GLFW_KEY_RIGHT || e.getKeyCode()==GLFW.GLFW_KEY_LEFT))
            active.send(Action.PAGE,active.page.page()+(e.getKeyCode()==GLFW.GLFW_KEY_RIGHT?1:-1));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void released(ScreenEvent.KeyReleased.Pre e) {
        if (showing(e)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void typed(ScreenEvent.CharacterTyped.Pre e) {
        if (showing(e)) e.setCanceled(true);
    }
    private static Component msg(String k,Object... a) { return ReviewData.tr("sort."+k,a); }
    private static String key(Enum<?> e) { return e.name().toLowerCase(Locale.ROOT); }
    private void button(int x,int y,int w,String caption,boolean selected,boolean enabled,Component hint,Runnable click) {
        var hit=new Hit(x,y,w,18,click);
        boolean hover=hit.contains(mx,my);
        box(g,x,y,w,18,!enabled?0xffb5b5b5:hover?HOVER:selected?SELECT:CLOUD,selected);
        center(g,f,caption,x+2,y+5,w-4,enabled?INK:SUB);
        if (selected) g.fill(x+2,y+15,x+w-2,y+17,TEAL);
        if (hover) tips=List.of(hint);
        if (enabled) hits.add(hit);
    }
    private void draw(GuiGraphics graphics,int mouseX,int mouseY) {
        g=graphics;mx=mouseX;my=mouseY;f=Minecraft.getInstance().font;hits.clear();tips=List.of();
        int w=Math.min(392,parent.width-26),x=(parent.width-w)/2,y=(parent.height-230)/2+6;
        g.fill(0,0,parent.width,parent.height,0xb0101010);
        panel(g,x-7,y-6,w+14,230);
        button(x,y,19,"<",false,true,ReviewData.tr("back"),()->active=null);
        label(g,f,msg("title").getString(),x+24,y+5,w-111,INK);
        if (waiting || page==null) {
            center(g,f,msg("waiting").getString(),x,y+97,w,TEAL);return;
        }
        boolean valid=page.token()!=0;
        button(x+w-75,y,75,ReviewData.tr("refresh").getString(),false,true,msg("refresh"),
                ()->send(valid?Action.REFRESH:Action.OPEN,0));
        int unit=(w-60)/3;
        for (var mode:Mode.values()) {
            var k="mode."+key(mode);
            button(x+unit*mode.ordinal(),y+21,unit-2,msg(k).getString(),mode==page.mode(),valid,
                    msg(k+".hint"),()->send(Action.MODE,mode.ordinal()));
        }
        button(x+unit*3,y+21,w-unit*3,msg(page.descending()?"desc":"asc").getString(),false,valid,
                msg("order"),()->send(Action.ORDER,0));
        int width=Math.max(85,w/3);
        button(x,y+42,width,msg("compact").getString(),page.compact(),valid,msg("compact.hint"),()->send(Action.COMPACT,0));
        button(x+width+2,y+42,w-width-2,msg(page.auto()?"auto.on":"auto.off").getString(),page.auto(),valid,
                msg("auto.hint"),()->send(Action.AUTO,0));
        box(g,x,y+63,w,122,PAPER,true);
        for(int i=0;i<page.rows().size();i++) row(x+1,y+64+i*20,w-2,page.rows().get(i),i);
        var result=page.result();
        boolean ok=result==Result.PREVIEW || result==Result.SAVED;
        var status=msg("result."+key(result));
        String summary=msg("summary",page.moving(),page.locked()).getString();
        String note=page.pending()?"  ·  "+msg("pending").getString():"";
        String detail=status.getString()+note;
        label(g,f,detail,x+2,y+189,w-f.width(summary)-8,ok||result==Result.COMPLETE?TEAL:ERROR);
        label(g,f,summary,x+w-f.width(summary)-2,y+189,f.width(summary)+2,SUB);
        if (mx>=x && mx<x+w && my>=y+185 && my<y+200) tips=List.of(status,msg("guard"));
        int foot=y+201;
        button(x,foot,18,"<",false,valid && page.page()>0,msg("prev"),()->send(Action.PAGE,page.page()-1));
        center(g,f,(page.page()+1)+"/"+page.pages(),x+20,foot+5,46,TEAL);
        button(x+68,foot,18,">",false,valid && page.page()+1<page.pages(),msg("next"),()->send(Action.PAGE,page.page()+1));
        int right=Math.min(123,(w-91)/2);
        button(x+w-2*right-2,foot,right,msg("save").getString(),false,valid,msg("save.hint"),()->send(Action.SAVE,0));
        boolean recover=result==Result.RECOVER;
        button(x+w-right,foot,right,msg(recover?"recover":"apply").getString(),ok && page.moving()>0,
                valid && (recover || ok && page.moving()>0),recover?msg("recover.hint"):ok?msg("apply.hint"):status,
                ()->send(recover?Action.RECOVER:Action.APPLY,0));
        if (!tips.isEmpty()) g.renderComponentTooltip(f,tips,mx,my);
    }
    private void row(int x,int y,int w,Row row,int parity) {
        var hit=new Hit(x,y,w,20,()->send(Action.LOCK,row.from()));
        boolean hover=hit.contains(mx,my),locked=row.lock()!=Lock.NONE;
        g.fill(x,y,x+w,y+20,hover?HOVER:parity%2==0?0xffe8e8e8:0xffdadada);
        int tone=locked?GOLD:row.from()!=row.to()?TEAL:SUB;
        g.fill(x,y,x+2,y+20,tone);
        if (locked) glyph(g,Icon.LOCKED,x+4,y+2);
        else box(g,x+7,y+5,10,10,CLOUD,true);
        String slots=(row.from()+1)+" → "+(row.to()+1);
        label(g,f,slots,x+23,y+6,64,tone);
        String name=row.icon()==null?msg("empty").getString():face.name(row.icon());
        if (row.icon()!=null) face.slot(g,row.icon(),x+89,y+1);
        var reason=msg("lock."+key(row.lock()));
        String group=switch(row.group()) {
            case "?" -> msg("unknown").getString();
            case "*" -> msg("multiple").getString();
            default -> row.group();
        };
        int tail=Math.min(105,(w-115)/2);
        label(g,f,name,x+111,y+6,w-tail-114,INK);
        String extra=locked?reason.getString():row.icon()==null?"":page.mode()==Mode.PRODUCT
                ?msg("config",row.fixed(),row.circuit()<0?"–":row.circuit()).getString():group;
        label(g,f,extra,x+w-tail,y+6,tail-3,tone);
        if (hover && (mx<x+110 || mx>=x+w-tail || f.width(name)>w-tail-114))
            tips=List.of(Component.literal(slots+"  "+name),Component.literal(group),
                msg("config",row.fixed(),row.circuit()<0?"–":row.circuit()),reason,msg("lock.hint."+key(row.lock())));
        if (row.lock()==Lock.NONE || row.lock()==Lock.MANUAL) hits.add(hit);
    }
}
