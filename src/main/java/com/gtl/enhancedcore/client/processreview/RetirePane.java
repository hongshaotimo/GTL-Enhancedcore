package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.RetireData.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import appeng.client.gui.Icon;
import com.gtl.enhancedcore.client.search.PhoneticSearchMatcher;
import com.gtl.enhancedcore.common.processreview.ReviewData.Row;
import com.gtl.enhancedcore.common.processreview.FillData.Reason;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import java.math.BigInteger;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The two lists use the original scanner's rows. A preview is frozen and never inherits a search filter. */
final class RetirePane {
    private static final int ROW=32;
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private final ReviewScreen screen;
    private final ReviewFace face;
    private final List<Route> routes=new ArrayList<>(), preview=new ArrayList<>(), visible=new ArrayList<>();
    private final Map<Integer,Route> checked=new LinkedHashMap<>();
    private final Map<Integer,Integer> alternatives=new HashMap<>();
    private Update state;
    private Route detail;
    private boolean history, waiting;
    private int previousScroll;
    int scroll;

    RetirePane(ReviewScreen screen) { this.screen=screen; face=screen.face; }
    private static Component msg(String key,Object... args) { return tr("retire."+key,args); }
    private void send(Op op,List<Integer> ids) {
        waiting=true;
        screen.quietTooltips();
        ReviewNetwork.send(new Command(screen.session(),state==null?0:state.token(),op,ids));
    }
    void open(boolean past) {
        history=past;
        checked.clear(); routes.clear(); visible.clear(); preview.clear(); alternatives.clear();
        scroll=0; detail=null;
        send(history?Op.HISTORY:Op.OPEN,List.of());
    }
    void back() {
        if (detail!=null) { detail=null;scroll=previousScroll;screen.quietTooltips();return; }
        if (state!=null && !waiting && state.step()==Step.PREVIEW) {send(Op.BACK,List.of());return;}
        if (state!=null) send(Op.CLOSE,List.of());
        screen.finishRetirement(state==null || state.step()!=Step.LIST);
    }
    void update(Update data) {
        if (data.history()!=history) return;
        state=data;
        if (data.offset()==0) {
            scroll=0; detail=null; screen.quietTooltips();
            if (data.step()==Step.LIST) {routes.clear();alternatives.clear();}
            if (data.step()==Step.PREVIEW) preview.clear();
        }
        if (data.step()==Step.LIST) {
            for (var route:data.routes()) {
                routes.add(route);
                if (route.status().selectable()) alternatives.merge(route.first(),1,Integer::sum);
            }
        } else if (data.step()==Step.PREVIEW) preview.addAll(data.routes());
        waiting=data.step()==Step.LOADING || data.offset()+data.routes().size()<data.total();
        if (!waiting) refilter();
    }
    void refilter() {
        if (waiting || state==null) return;
        scroll=0;
        visible.clear();
        if (state.step()==Step.LIST) {
            var filter=PhoneticSearchMatcher.compile(screen.query());
            for (var r:routes) {
                boolean fixed=r.fixed()>0;
                if (r.origins().stream().anyMatch(i->screen.matches(i,filter,fixed))
                        || r.target()>=0 && screen.matches(r.target(),filter,fixed)) visible.add(r);
            }
            // Stable ordering preserves the newest-first ledger within each status.
            visible.sort(Comparator.comparingInt(r->r.status().selectable()?0:1));
        } else visible.addAll(preview);
    }
    private int capacity() { return Math.max(1,(screen.h-92)/ROW); }
    int maxScroll() { return Math.max(0,(detail!=null?detail.origins().size():visible.size())-capacity()); }
    private int copies() { return checked.values().stream().mapToInt(r->r.origins().size()).sum(); }
    private boolean chosen(Route r) { return r.equals(checked.get(r.first())); }
    private boolean single(Route r) { return alternatives.getOrDefault(r.first(),0)==1; }
    private boolean fits(Route r) {
        var current=checked.get(r.first());
        return current!=null || checked.size()<MAX_SELECT && copies()+r.origins().size()<=MAX_GROUP;
    }
    private void toggle(Route r) {
        if (waiting || state.step()!=Step.LIST || !r.status().selectable()) return;
        if (chosen(r)) checked.remove(r.first());
        else if (fits(r)) checked.put(r.first(),r);
    }
    private String product(Row row) { return face.name(row.icon())+"  "+quantity(row.icon(),BigInteger.valueOf(row.amount())); }
    private String location(Row row) { return face.provider(row)+"  ·  "+tr("slot",row.slot()+1).getString(); }
    private String fixed(Route r) {
        if (r.circuit()<0) return r.fixed()>0 ? msg("catalysts",r.fixed()).getString() : "";
        return tr("fill.circuit",r.circuit()).getString()+(r.fixed()>1?" +"+(r.fixed()-1):"");
    }
    private String amounts(Route r) {
        Row old=screen.row(r.first());
        String from=product(old);
        if (r.target()<0 || screen.row(r.target()).amount()==old.amount()) return from;
        return from+" → "+quantity(old.icon(),BigInteger.valueOf(screen.row(r.target()).amount()));
    }
    private Component destination(Route r) {
        if (r.target()<0) return msg("offline");
        Row row=screen.row(r.target());
        return Component.literal(location(row)+"  ·  "+row.pos().toShortString()+
                (fixed(r).isEmpty()?"":"  ·  "+fixed(r)));
    }

    void draw(GuiGraphics g,Font f) {
        int x=screen.left+7,y=screen.top+5,w=screen.w-14;
        boolean list=!waiting && state!=null && state.step()==Step.LIST;
        boolean done=!waiting && state!=null && state.step()==Step.DONE;
        if (detail!=null) { details(g,f,x,y,w);return; }
        screen.button(g,x,y,18,"",Icon.ARROW_LEFT,false,true,tr("back"),this::back);
        if (list) {
            screen.button(g,x+22,y,76,msg("open").getString(),null,!history,screen.targeted(),
                    msg("open.hint"),()->{if(history)open(false);});
            screen.button(g,x+100,y,76,msg("history").getString(),null,history,true,
                    msg("history.hint"),()->{if(!history)open(true);});
            screen.searchBar(g,x+180,y,w-201,18);
        } else {
            var title=msg(done?"done":history?"restore.title":"review");
            label(g,f,title.getString(),x+24,y+5,w-28,INK);
        }
        if (waiting || state==null || state.step()==Step.STOPPED) {
            boolean failed=!waiting && state!=null;
            box(g,x,y+22,w,screen.h-54,PAPER,true);
            var info=failed ? msg("hint."+state.status().key()) : msg("loading");
            var words=f.split(info,w-32);
            int yy=screen.top+screen.h/2-words.size()*6;
            for (var word:words) {
                g.drawString(f,word,x+(w-f.width(word))/2,yy,failed?ERROR:TEAL,false);
                yy+=12;
            }
            if (failed) screen.button(g,x+w-95,screen.top+screen.h-21,95,tr("fill.return").getString(),
                    Icon.ARROW_LEFT,false,true,tr("refresh.hint"),this::back);
            return;
        }
        box(g,x,y+21,w,18,0xff485560,true);
        glyph(g,history?Icon.ARROW_LEFT:Icon.SCHEDULING_ROUND_ROBIN,x+1,y+22);
        String summary=done ? msg(history?"restored":"changed",preview.size(),copies()).getString()
                : history?msg("history.head").getString():msg("scope",screen.targetName()).getString();
        label(g,f,summary,x+20,y+26,w-24,0xfff2f6fe);
        if (screen.over(x,y+21,w,18)) screen.tip(Component.literal(summary),msg(history?"history.hint":"open.hint"));
        box(g,x,y+42,w,18,history?0xffc9e1e7:0xffe6d8b6,true);
        Component warning=msg(history?"restore.note":"note");
        center(g,f,warning.getString(),x+2,y+47,w-4,history?TEAL:GOLD);
        if (screen.over(x,y+42,w,18)) screen.tip(warning,msg("orders"));
        int top=screen.top+69;
        grid(g,x,top,w);
        if (visible.isEmpty()) {
            var lines=f.split(msg(!routes.isEmpty()?"no.matches":history?"empty.history":"empty"),w-41);
            int yy=top+capacity()*ROW/2-lines.size()*6;
            for (var line:lines) {g.drawString(f,line,x+(w-15-f.width(line))/2,yy,SUB,false);yy+=12;}
        }
        for (int i=0;i<capacity() && scroll+i<visible.size();i++)
            row(g,f,visible.get(scroll+i),x+1,top+i*ROW,w-17,i,list,done);
        footer(g,f,x,screen.top+screen.h-21,w,list,done);
    }

    private void grid(GuiGraphics g,int x,int y,int w) {
        scroll=Math.min(scroll,maxScroll());
        box(g,x,y-1,w-15,capacity()*ROW+2,PAPER,true);
        screen.bar(g,y-1,capacity()*ROW+2,capacity());
    }

    private void row(GuiGraphics g,Font f,Route r,int x,int y,int w,int line,boolean list,boolean done) {
        var original=screen.row(r.first());
        boolean hover=screen.over(x,y,w,ROW), enabled=r.status().selectable(), selected=chosen(r);
        boolean needsChoice=list && enabled && !single(r) && !selected;
        int tone=done?GREEN:!enabled?SUB:needsChoice || r.status()==Status.FALLBACK?GOLD:history?TEAL:GREEN;
        g.fill(x,y,x+w,y+ROW,hover?HOVER:selected?0xffd1e4ee:line%2==0?0xffe8e8e8:0xffdadada);
        g.fill(x,y+ROW-1,x+w,y+ROW,0xffbcbcbc);
        g.fill(x,y,x+2,y+ROW-1,tone);
        box(g,x+5,y+9,13,13,selected?TEAL:enabled?PAPER:0xffbbbbbb,true);
        if (selected) {
            for (int j=0;j<3;j++) g.fill(x+7+j,y+15+j,x+9+j,y+17+j,WHITE);
            for (int j=0;j<5;j++) g.fill(x+10+j,y+17-j,x+12+j,y+19-j,WHITE);
        } else if (needsChoice) center(g,f,"?",x+5,y+11,13,GOLD);
        else if (!enabled) g.fill(x+8,y+15,x+15,y+16,EDGE);
        face.slot(g,original.icon(),x+21,y+7);
        int sx=x+w-(w>340?90:74), tx=x+43, space=sx-tx-4;
        String copies=r.origins().size()>1?"  ×"+r.origins().size():"";
        String top=amounts(r);
        label(g,f,top,tx,y+1,space,INK);
        label(g,f,msg("from",location(original)+copies).getString(),tx,y+11,space,SUB);
        String next=r.target()<0?msg("offline").getString():location(screen.row(r.target()));
        label(g,f,msg("to",next).getString(),tx,y+21,space,TEAL);
        String stateLabel=done?msg(history?"state.restored":"state.active").getString()
                : needsChoice?msg("pick").getString():msg("state."+r.status().key()).getString();
        int right=x+w-17-sx;
        label(g,f,stateLabel,sx,y+5,right,tone);
        String desc=!done && r.issue()!=Reason.OK ? tr("fill.reason."+r.issue().key()).getString() : fixed(r);
        if (desc.isEmpty()) desc=msg("count",r.origins().size()).getString();
        label(g,f,desc,sx,y+17,right,!done && r.issue()!=Reason.OK ? ERROR : fixed(r).isEmpty()?SUB:PURPLE);
        glyph(g,Icon.ARROW_RIGHT,x+w-17,y+8);
        if (list) screen.hit(x,y,42,ROW,()->toggle(r));
        int inset=list?42:0;
        screen.hit(x+inset,y,w-inset,ROW,()->{previousScroll=scroll;scroll=0;detail=r;screen.quietTooltips();});
        if (hover) {
            List<Component> tips=new ArrayList<>();
            tips.add(Component.literal(top));
            tips.add(msg("affected",r.origins().size()).copy().withStyle(ChatFormatting.GRAY));
            tips.add(destination(r).copy().withStyle(ChatFormatting.AQUA));
            if (!done && r.issue()!=Reason.OK) tips.add(issueHint(r).copy().withStyle(ChatFormatting.GOLD));
            if (r.created()>0) tips.add(msg("date",WHEN.format(Instant.ofEpochMilli(r.created()))));
            if (list && enabled && !selected && !fits(r)) tips.add(msg("hint.limit").copy().withStyle(ChatFormatting.GOLD));
            else tips.add(msg(done?(history?"hint.restored":"hint.active"):needsChoice?"pick.hint":"hint."+r.status().key()));
            tips.add(msg("more").copy().withStyle(ChatFormatting.GRAY));
            screen.tip(tips.toArray(Component[]::new));
        }
    }
    private void footer(GuiGraphics g,Font f,int x,int y,int w,boolean list,boolean done) {
        if (done) {
            if (!history) screen.button(g,x,y,94,msg("history").getString(),Icon.ARROW_LEFT,false,true,
                    msg("history.hint"),()->open(true));
            screen.button(g,x+w-95,y,95,tr("fill.return").getString(),Icon.ARROW_LEFT,false,true,tr("refresh.hint"),this::back);
            return;
        }
        int inset=0;
        if (list) {
            boolean clear=!checked.isEmpty();
            screen.button(g,x,y,72,msg(clear?"clear":"all").getString(),null,false,clear || visible.stream()
                    .anyMatch(r->r.status().selectable() && single(r)),msg("all.hint"),()->{
                if (clear) checked.clear();
                else for (var route:visible)
                    if (route.status().selectable() && single(route) && fits(route)) checked.put(route.first(),route);
            });
            inset=74;
        }
        center(g,f,msg("selected",checked.size(),copies()).getString(),x+inset,y+5,w-inset-105,TEAL);
        String text=msg(list?(history?"restore.title":"review"):history?"restore":"apply").getString();
        screen.button(g,x+w-103,y,103,text,list?Icon.ARROW_RIGHT:null,!checked.isEmpty(),!checked.isEmpty(),
                msg(list?"more":"orders"),()->{
                    if (waiting) return;
                    if (list) send(Op.PREVIEW,checked.values().stream().map(Route::id).toList());
                    else send(Op.CONFIRM,List.of());
                });
    }

    private Component issueHint(Route r) {
        return switch (r.issue()) {
            case CIRCUIT -> msg("circuit.hint");
            case MISSING -> tr("fill.hint.missing");
            case AMBIGUOUS -> msg("ambiguous.hint");
            case OK -> msg("hint."+r.status().key());
            default -> tr("fill.reason."+r.issue().key());
        };
    }

    void comparisonFooter(GuiGraphics g,Font f,int x,int y,int w) {
        Component next=msg("to",destination(detail));
        label(g,f,next.getString(),x,y,w,TEAL);
        if (screen.over(x,y-4,w,17)) screen.tip(next,msg("compare.hint"));
    }

    private void details(GuiGraphics g,Font f,int x,int y,int w) {
        var r=detail;
        var old=screen.row(r.first());
        screen.button(g,x,y,18,"",Icon.ARROW_LEFT,false,true,tr("back"),this::back);
        face.slot(g,old.icon(),x+23,y);
        int extra=r.target()>=0?86:0;
        label(g,f,amounts(r),x+46,y+5,w-50-extra,INK);
        if (screen.over(x+22,y,w-23-extra,18)) screen.tip(Component.literal(amounts(r)));
        if (r.target()>=0) screen.button(g,x+w-84,y,84,msg("compare").getString(),Icon.SORT_BY_AMOUNT,false,true,
                msg("compare.hint"),()->screen.inspect(old,r.id()));
        box(g,x,y+21,w,18,0xff485560,true);
        var to=msg("to",destination(r));
        label(g,f,to.getString(),x+5,y+26,w-10,WHITE);
        if (screen.over(x,y+21,w,18)) screen.tip(to);
        var info=msg("affected",r.origins().size()).getString();
        label(g,f,info,x+2,y+47,w-8,TEAL);
        int top=screen.top+69;
        grid(g,x,top,w);
        for (int i=0;i<capacity() && scroll+i<r.origins().size();i++) {
            var row=screen.row(r.origins().get(scroll+i));
            int yy=top+i*ROW;
            g.fill(x+1,yy,x+w-16,yy+ROW,i%2==0?0xffe8e8e8:0xffdadada);
            face.slot(g,row.icon(),x+5,yy+7);
            String name=location(row);
            String pos=row.pos().toShortString()+"  ·  "+row.dimension();
            label(g,f,name,x+28,yy+5,w-48,INK);
            label(g,f,pos,x+28,yy+17,w-48,SUB);
            if (r.target()>=0) {
                glyph(g,Icon.ARROW_RIGHT,x+w-34,yy+8);
                screen.hit(x,yy,w-16,ROW,()->screen.inspect(row,r.id()));
            }
            if (screen.over(x,yy,w-16,ROW)) screen.tip(Component.literal(name),Component.literal(pos),
                    Component.literal(product(row)),msg(r.target()>=0?"compare.hint":"offline"));
        }
        boolean list=state.step()==Step.LIST;
        int foot=screen.top+screen.h-21;
        if (list && r.status().selectable())
            screen.button(g,x+w-86,foot,86,msg(chosen(r)?"uncheck":"check").getString(),null,chosen(r),
                    chosen(r)||fits(r),msg("pick.hint"),()->{toggle(r);back();});
        else screen.button(g,x+w-86,foot,86,tr("back").getString(),Icon.ARROW_LEFT,false,true,tr("back"),this::back);
        Component hint=state.step()==Step.DONE?msg(history?"hint.restored":"hint.active"):issueHint(r);
        label(g,f,hint.getString(),x+1,foot+5,w-92,SUB);
        if (screen.over(x,foot,w-92,18)) screen.tip(hint);
    }
}
