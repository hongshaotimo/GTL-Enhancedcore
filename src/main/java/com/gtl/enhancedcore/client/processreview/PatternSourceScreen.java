package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.PatternQuery.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PatternSourceScreen extends Screen {
    private final Screen parent;
    private final ReviewFace face=new ReviewFace();
    final Key key;
    private List<Location> rows=List.of();
    private int left,top,copy=-1;
    int page;
    PatternSourceScreen(Screen parent,Key key) {
        super(tr("net.title"));
        this.parent=parent; this.key=key;
    }
    @Override protected void init() { left=(width-304)/2; top=(height-228)/2; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); PatternCards.refresh(false); }
    void receive(Response value) {
        if (page!=value.page() || !rows.equals(value.locations())) copy=-1;
        page=value.page(); rows=value.locations();
    }
    private static boolean over(int mx,int my,int x,int y,int w,int h) {
        return mx>=x && mx<x+w && my>=y && my<y+h;
    }
    private void button(GuiGraphics g,int mx,int my,int x,int y,int w,String caption,boolean enabled) {
        box(g,left+x,top+y,w,16,enabled && over(mx,my,x,y,w,16)?HOVER:CLOUD,false);
        center(g,font,caption,left+x+1,top+y+4,w-2,enabled?TEAL:DARK);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        renderBackground(g);
        int mx=mouseX-left,my=mouseY-top;
        panel(g,left,top,304,228);
        var result=PatternCards.result(key);
        var network=PatternCards.network();
        var tips=new ArrayList<Component>();
        label(g,font,getTitle().getString()+"  ·  "+PatternCards.status(result.status()).getString(),left+8,top+8,206,TEAL);
        button(g,mx,my,217,5,80,tr("net.switch",network.choices()).getString(),true);
        label(g,font,network.label().getString(),left+8,top+23,288,INK);
        label(g,font,key.id(),left+8,top+35,288,SUB);
        label(g,font,tr(result.partial()?"net.partial":"net.sources",result.available(),result.sources()).getString(),left+8,top+47,288,TEAL);
        if (my>=21 && my<46) { tips.add(network.label()); tips.add(Component.literal(key.id())); }
        box(g,left+6,top+59,292,140,PAPER,true);
        if (rows.isEmpty()) {
            center(g,font,PatternCards.why(result.basis()).getString(),left+10,top+100,284,INK);
            var help=tr(switch(result.status()) {
                case UNKNOWN -> "net.coverage";
                case ABSENT -> "net.absent";
                case INCOMPLETE,VERIFY -> "net.caution";
                case SCANNING -> "net.scanning";
                default -> "net.bind";
            });
            int y=top+122;
            for (var line:font.split(help,270)) {
                g.drawString(font,line,left+17,y,SUB,false);
                y+=11;
            }
        }
        for(int i=0;i<rows.size();i++) {
            var row=rows.get(i);
            int y=60+i*23;
            boolean hover=over(mx,my,7,y,290,23);
            g.fill(left+7,top+y,left+297,top+y+23,hover?HOVER:i%2==0?0xffececec:PAPER);
            var name=row.name().startsWith("#") ? face.item(row.name().substring(1)) : row.name();
            String host=row.machine().isBlank() ? tr("net.unconfirmed").getString() : face.item(row.machine());
            if (!row.custom().isBlank()) host=row.custom()+" · "+host;
            String via=row.proxy()==null ? tr("net.direct").getString() : tr("net.via",row.proxy().toShortString()).getString();
            String coords=row.dimension()+"  "+row.pos().toShortString()+(row.side()<0?"":" / "+row.side());
            label(g,font,"#"+(row.slot()+1)+"  "+name+" · "+host,left+10,top+y+2,233,INK);
            label(g,font,coords+" "+via,left+10,top+y+13,233,SUB);
            var use=result.status()==Status.VERIFY?"net.check":row.use()==Why.FALLBACK?"net.fallback":
                    row.use()==Why.RETIRED?"net.retired":row.available()?"net.active":"net.idle";
            center(g,font,tr(use).getString(),left+244,top+y+2,50,row.available()?GREEN:GOLD);
            center(g,font,tr(copy==i?"net.copied":"net.copy").getString(),left+244,top+y+13,50,TEAL);
            if (hover) {
                tips.add(Component.literal("#"+(row.slot()+1)+"  "+name));
                tips.add(Component.literal(host+(row.controller()==null?"":"  "+row.controller().toShortString())));
                tips.add(Component.literal(coords));
                tips.add(Component.literal(via));
                tips.add(PatternCards.why(row.basis()));
                if (row.basis()!=row.use()) tips.add(PatternCards.why(row.use()));
                tips.add(tr(row.controller()==null?"net.copy_tip":"net.copy_machine"));
            }
        }
        int pages=Math.max(1,(result.sources()+PAGE-1)/PAGE);
        button(g,mx,my,7,205,62,tr("net.back").getString(),true);
        button(g,mx,my,83,205,24,"<",page>0);
        center(g,font,(page+1)+" / "+pages,left+108,top+209,72,INK);
        button(g,mx,my,181,205,24,">",page+1<pages);
        button(g,mx,my,217,205,80,tr("net.refresh").getString(),true);
        if (!tips.isEmpty()) g.renderComponentTooltip(font,tips,mouseX,mouseY);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button!=0) return false;
        int mx=(int)x-left,my=(int)y-top;
        if (over(mx,my,7,205,62,16)) { onClose(); return true; }
        boolean cycle=over(mx,my,217,5,80,16);
        if (cycle || over(mx,my,217,205,80,16)) page=0;
        else if (over(mx,my,83,205,24,16) && page>0) --page;
        else if (over(mx,my,181,205,24,16) && (page+1)*PAGE<PatternCards.result(key).sources()) ++page;
        else if (over(mx,my,7,60,290,rows.size()*23)) {
            int i=(my-60)/23;
            var row=rows.get(i);
            var where=hasShiftDown() && row.controller()!=null ? row.controller() : row.pos();
            minecraft.keyboardHandler.setClipboard(where.toShortString());
            copy=i;return true;
        } else return false;
        copy=-1;rows=List.of();PatternCards.refresh(cycle);
        return true;
    }
}
