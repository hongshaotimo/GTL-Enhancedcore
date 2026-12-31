package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.CatalystData.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;
import appeng.client.gui.Icon;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Fixed requirements are shown in physical units even when the comparison is scaled. */
final class CatalystPane {
    private final ReviewScreen screen;
    private final Op op;
    private final long plan;
    private final int entry;
    private final List<Line> lines=new ArrayList<>();
    private Update current;
    private boolean waiting=true;
    int scroll;
    boolean wrote;
    CatalystPane(ReviewScreen screen,Op op,long plan,int entry) {
        this.screen=screen;this.op=op;this.plan=plan;this.entry=entry;
    }
    private static Component msg(String key,Object... args) { return tr("supply."+key,args); }
    private static Component status(State s) { return msg("state."+s.name().toLowerCase(Locale.ROOT)); }
    void open() {
        waiting=true;scroll=0;screen.quietTooltips();
        ReviewNetwork.send(new Command(screen.session(),plan,op,entry));
    }
    void update(Update v) {
        if (v.offset()==0) { lines.clear();scroll=0; }
        if (v.offset()!=lines.size()) return;
        current=v;lines.addAll(v.lines());waiting=lines.size()<v.total();
        screen.quietTooltips();
    }
    private void confirm() {
        if (waiting || current==null || !current.canCommit()) return;
        waiting=true;wrote=true;screen.quietTooltips();
        ReviewNetwork.send(new Command(screen.session(),current.token(),op==Op.BUFFER?Op.RETURN:Op.COMMIT,-1));
    }
    private int capacity() { return Math.max(1,(screen.h-93)/39); }
    int maxScroll() { return Math.max(0,lines.size()-capacity()); }
    private int tone(State value) {
        return switch(value) {
            case APPLIED, COMPLETE, COVERED -> GREEN;
            case PREVIEW, PROGRAM, EMPTY -> TEAL;
            case CHANGED, REFUSED, BILLED -> ERROR;
            default -> GOLD;
        };
    }
    void draw(GuiGraphics g,Font f) {
        int x=screen.left+7,y=screen.top+5,w=screen.w-14;
        screen.button(g,x,y,18,"",Icon.ARROW_LEFT,false,true,tr("back"),screen::onClose);
        String title=msg(op==Op.BUFFER?"buffer":"open").getString();
        label(g,f,title,x+23,y+5,w-117,INK);
        var state=waiting?msg(wrote?"working":"loading"):status(current.state());
        int span=Math.min(w-34-f.width(title),f.width(state)+3);
        label(g,f,state.getString(),x+w-span,y+5,span,waiting?TEAL:tone(current.state()));
        if (screen.over(x+23,y,w-23,18)) screen.tip(state,msg("hint"));
        box(g,x,y+21,w,18,0xff485560,true);
        String where=msg("bound").getString()+"  "+screen.boundPosition();
        if (current!=null && !current.name().isEmpty()) {
            var name=current.name();
            where=(name.startsWith("#")?screen.face.item(name.substring(1)):name)+"  ·  "+current.pos().toShortString();
        }
        String page=(lines.isEmpty()?0:scroll+1)+"–"+Math.min(lines.size(),scroll+capacity())+" / "+lines.size();
        label(g,f,where,x+5,y+26,w-18-f.width(page),WHITE);
        label(g,f,page,x+w-f.width(page)-6,y+26,f.width(page)+1,0xffa8f4ff);
        if (screen.over(x,y+21,w,18)) screen.tip(Component.literal(where),msg("units"));
        int top=y+42,height=capacity()*39+2;
        box(g,x,top,w-15,height,PAPER,true);
        if (lines.isEmpty()) {
            var wrapped=f.split(waiting?state:msg("note."+current.state().name().toLowerCase(Locale.ROOT)),w-35);
            int ty=top+(height-wrapped.size()*12)/2;
            for (var text:wrapped) {
                g.drawString(f,text,x+(w-15-f.width(text))/2,ty,SUB,false);ty+=12;
            }
        }
        for (int i=0;i<capacity() && i+scroll<lines.size();i++)
            row(g,f,x+1,top+i*39+1,w-17,i,lines.get(i+scroll));
        screen.bar(g,top,height,capacity());
        int foot=screen.top+screen.h-21;
        boolean shared=lines.stream().anyMatch(l->l.shared() && l.take()>0);
        var warning=msg(op==Op.BUFFER?"buffer.hint":shared?"common":"separate");
        label(g,f,warning.getString(),x+1,foot-13,w-1,shared?GOLD:SUB);
        if (screen.over(x,foot-16,w,15)) screen.tip(warning,msg("units"));
        screen.button(g,x,foot,81,tr("refresh").getString(),Icon.SCHEDULING_ROUND_ROBIN,false,!waiting,
                msg("refresh"),this::open);
        boolean blocked=!waiting && current.state()==State.BUFFER && op!=Op.BUFFER;
        if (blocked) screen.button(g,x+w-117,foot,117,msg("buffer").getString(),null,true,true,msg("buffer.hint"),
                ()->screen.openCatalyst(Op.BUFFER,0,-1));
        else if (!waiting && !current.canCommit() && current.state()==State.COMPLETE)
            screen.button(g,x+w-117,foot,117,tr("back").getString(),Icon.ARROW_LEFT,true,true,warning,screen::onClose);
        else screen.button(g,x+w-117,foot,117,msg(op==Op.BUFFER?"return":"confirm").getString(),null,
                !waiting && current.canCommit(),!waiting && current.canCommit(),warning,this::confirm);
    }
    private void row(GuiGraphics g,Font f,int x,int y,int w,int i,Line line) {
        int color=tone(line.result());
        boolean hover=screen.over(x,y,w,39);
        g.fill(x,y,x+w,y+38,hover?HOVER:i%2==0?0xffe8e8e8:0xffdadada);
        g.fill(x,y+38,x+w,y+39,0xffbdbdbd);g.fill(x,y,x+2,y+38,color);
        screen.face.slot(g,line.key(),x+5,y+10);
        String name=screen.face.name(line.key())+(line.key().fluid()?" (mB)":"");
        String slot=line.slot()<0?"":tr("slot",line.slot()+1).getString();
        String dest=slot+(line.destination()<0?"":" · "+msg(line.shared()?"pool":"local",line.destination()+1).getString());
        String result=status(line.result()).getString();
        int right=x+w-4,tx=x+28,space=w-32;
        int end=right-Math.min(f.width(result),space/3);
        int pos=end-5-Math.min(f.width(dest),space/3);
        label(g,f,name,tx,y+3,pos-tx-4,INK);
        label(g,f,dest,pos,y+3,end-pos-4,PURPLE);
        label(g,f,result,end,y+3,right-end,color);
        var demand=line.slot()<0 ? msg("held.original",line.required())
                : msg("stock",line.required(),line.local(),line.pool(),line.virtual());
        var delta=line.slot()<0 ? msg("held.return",line.returned(),line.held())
                : msg("delta",line.missing(),line.take(),line.accepted(),line.returned(),line.held());
        label(g,f,demand.getString(),tx,y+15,space,SUB);
        label(g,f,delta.getString(),tx,y+27,space,line.held()>0?ERROR:TEAL);
        if (hover) screen.tip(Component.literal(name+"  "+dest),demand,delta,status(line.result()),
                line.shared()?msg("common"):msg("units"));
    }
}
