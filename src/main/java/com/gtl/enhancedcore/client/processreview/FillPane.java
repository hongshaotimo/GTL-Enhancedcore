package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.FillData.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.client.gui.Icon;
import com.gtl.enhancedcore.client.search.PhoneticSearchMatcher;
import com.gtl.enhancedcore.common.processreview.ReviewNetwork;
import com.gtl.enhancedcore.common.processreview.CatalystData;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Embedded AE-style deployment list, comparison picker and a separate, fixed-slot confirmation. */
final class FillPane {
    private enum Filter { ALL, READY, CHOOSE, BLOCKED, EXISTS }
    private final ReviewScreen screen;
    private final ReviewFace face;
    private final Map<Integer, List<Option>> groups = new LinkedHashMap<>();
    private final Map<Integer, Integer> chosen = new HashMap<>();
    private final Set<Integer> checked = new LinkedHashSet<>();
    private final List<Option> visible = new ArrayList<>(), preview = new ArrayList<>();
    private record Receipt(Option option, boolean written) {}
    private final List<Receipt> receipts = new ArrayList<>();
    private final List<Option> eligible = new ArrayList<>();
    private final int[] counts = new int[Filter.values().length];
    private Filter filter = Filter.ALL;
    private Update state;
    private boolean waiting = true, committing, supplyAfterPlan;
    private int runs = 1;
    int scroll;

    FillPane(ReviewScreen screen) {
        this.screen = screen;
        face = screen.face;
    }
    private static MutableComponent msg(String key, Object... args) { return tr("fill." + key, args); }
    private static Component reason(Reason value) { return msg("reason."+value.key()); }
    private static Component hint(Reason value) { return msg("hint."+value.key()); }
    private static int color(Reason reason) {
        return switch (reason) {
            case OK -> GREEN;
            case EXISTS -> TEAL;
            case CHANCE, BYPRODUCT, SOURCE, SPECIAL, AMBIGUOUS, MODE, VOLTAGE, MISSING -> GOLD;
            default -> ERROR;
        };
    }

    void open(int target) {
        checked.clear(); chosen.clear(); groups.clear(); preview.clear(); visible.clear(); receipts.clear();
        filter = Filter.ALL;
        scroll = 0;
        send(Op.OPEN, target, List.of());
    }
    private void send(Op op, int target, List<Integer> selection) {
        waiting = true;
        screen.quietTooltips();
        ReviewNetwork.send(new Command(screen.session(), state == null ? 0 : state.token(), op, target, selection));
    }
    void back() {
        if (committing) {
            send(Op.CANCEL, state.target(), List.of());
            return;
        }
        if (state != null && state.step() == Step.PREVIEW && !waiting) {
            send(Op.REVISE, state.target(), List.of());
            return;
        }
        if (state != null) send(Op.CANCEL, state.target(), List.of());
        screen.finishFill(state == null || state.step() != Step.LIST);
    }
    void update(Update update) {
        state = update;
        if (state.step()==Step.DONE || state.step()==Step.STOPPED) {
            if (committing) {
                int remaining = state.written();
                for (var item : preview) {
                    boolean written = item.reason() == Reason.OK && remaining > 0;
                    receipts.add(new Receipt(item, written));
                    if (written) remaining--;
                }
            }
            committing = false;
        }
        if (state.offset() == 0) {
            scroll = 0;
            screen.quietTooltips();
            if (state.step() == Step.LIST) groups.clear();
            if (state.step() == Step.PREVIEW) preview.clear();
        }
        if (state.step() == Step.LIST) {
            for (var option : state.options())
                groups.computeIfAbsent(option.source(), key -> new ArrayList<>()).add(option);
        } else if (state.step() == Step.PREVIEW) preview.addAll(state.options());
        waiting = state.offset() + state.options().size() < state.total() || state.step() == Step.CHECKING;
        if (!waiting && (state.step() == Step.PREVIEW || state.step() == Step.LIST)) rebuild();
        if (!waiting && supplyAfterPlan) {
            supplyAfterPlan=false;
            if (state.step()==Step.PREVIEW && preview.stream().anyMatch(o->o.reason()==Reason.MISSING)) supply();
        }
    }

    private void supply() { screen.openCatalyst(CatalystData.Op.PLAN,state.token(),-1); }
    private Filter group(Option option) {
        if (option.reason() == Reason.OK || option.reason()==Reason.MISSING)
            return groups.get(option.source()).size() > 1 && !chosen.containsKey(option.source()) ? Filter.CHOOSE : Filter.READY;
        return option.reason() == Reason.EXISTS ? Filter.EXISTS : Filter.BLOCKED;
    }
    private Option selected(List<Option> options) {
        Integer choice = chosen.get(options.getFirst().source());
        if (choice != null) for (var opt : options) if (opt.id() == choice) return opt;
        for (var opt : options) if (opt.reason() == Reason.OK) return opt;
        for (var opt : options) if (opt.reason() == Reason.MISSING) return opt;
        return options.getFirst();
    }
    void refilter() {
        if (waiting || state == null || state.step()!=Step.LIST) return;
        scroll = 0;
        rebuild();
    }
    private void rebuild() {
        visible.clear(); eligible.clear();
        Arrays.fill(counts, 0);
        if (state.step() == Step.PREVIEW) visible.addAll(preview);
        else {
            var match = PhoneticSearchMatcher.compile(screen.query());
            for (var entries : groups.values()) {
                var option = selected(entries);
                if (!screen.matches(option.source(), match, option.fixed()>0)) continue;
                var type = group(option);
                counts[Filter.ALL.ordinal()]++;
                counts[type.ordinal()]++;
                if (filter == Filter.ALL || type == filter) visible.add(option);
            }
            visible.sort(Comparator.comparingInt(o -> group(o).ordinal()));
            for (var o : visible) if (group(o)==Filter.READY) eligible.add(o);
        }
        scroll = Math.min(scroll, maxScroll());
    }
    private int capacity() { return Math.max(1, (screen.h-92)/26); }
    private int receiptLines() { return Math.max(1, (screen.h-132)/22); }
    int maxScroll() {
        return receipts.isEmpty() ? Math.max(0, visible.size()-capacity()) : Math.max(0, receipts.size()-receiptLines());
    }
    boolean confirming() { return state != null && state.step() == Step.PREVIEW; }
    int trial() { return confirming() ? 1 : runs; }
    private Option route(Row row, int choice) {
        for (var o : groups.getOrDefault(row.index(), List.of())) if (o.choice() == choice) return o;
        return null;
    }
    void chooseButton(GuiGraphics g, int x, int y, Row row, int choice, boolean loaded) {
        if (confirming()) {
            screen.button(g,x,y,83,msg("back.plan").getString(),Icon.ARROW_LEFT,false,true,msg("back.plan"),screen::back);
            return;
        }
        var o = route(row, choice);
        var reason = o == null ? Reason.SOURCE : o.reason();
        if (reason==Reason.MISSING) {
            screen.button(g,x,y,83,tr("supply.short").getString(),null,false,loaded,tr("supply.plan"),()->{
                screen.back();
                chosen.put(row.index(),o.id());
                supplyAfterPlan=true;
                send(Op.PLAN,state.target(),List.of(o.id()));
            });
            return;
        }
        boolean enabled = loaded && reason == Reason.OK && (checked.contains(row.index()) || checked.size() < MAX_SELECTION);
        screen.button(g,x,y,83, (enabled ? msg("use") : reason(reason)).getString(), null, false,
                enabled, enabled ? msg("use.hint") : hint(reason), () -> {
                    chosen.put(row.index(), o.id());
                    checked.add(row.index());
                    if (filter == Filter.CHOOSE) filter = Filter.READY;
                    rebuild();
                    screen.back();
                });
    }
    void routeNote(GuiGraphics g, Font f, Row row, int choice, int x, int y, int w) {
        var o = route(row, choice);
        var reason = o == null ? Reason.SOURCE : o.reason();
        Component info = o == null ? hint(reason) : detail(o);
        label(g,f,info.getString(),x,y,w,color(reason));
        if (screen.over(x, y-4, w, 17)) screen.tip(info, hint(reason));
    }
    private Component detail(Option o) {
        if (o.reason() == Reason.MISSING && o.material() != null)
            return msg("missing", face.name(o.material()), quantity(o.material(),BigInteger.valueOf(o.amount())));
        if (o.reason() == Reason.CIRCUIT && o.material() != null)
            return msg("conflict", face.name(o.material()));
        if (o.reason() == Reason.OK && o.circuit() >= 0) return msg("program", o.circuit());
        return hint(o.reason());
    }
    private void toggle(Option o) {
        if (waiting || state.step() != Step.LIST) return;
        if (group(o) == Filter.CHOOSE) { screen.inspect(screen.row(o.source()), o.choice()); return; }
        if (group(o) != Filter.READY) return;
        if (!checked.remove(o.source()) && checked.size() < MAX_SELECTION) checked.add(o.source());
    }
    private void plan() {
        if (waiting || checked.isEmpty() || state.step() != Step.LIST) return;
        var selection = checked.stream().map(k -> selected(groups.get(k)).id()).toList();
        send(Op.PLAN, state.target(), selection);
    }
    private void confirm() {
        if (waiting || state.step() != Step.PREVIEW || state.selected() < 1 ||
                preview.stream().anyMatch(o->o.reason()==Reason.MISSING)) return;
        committing = true;
        send(Op.CONFIRM, state.target(), List.of());
    }

    void draw(GuiGraphics g, Font f) {
        int x = screen.left+7, y = screen.top+5, w = screen.w-14;
        boolean confirm = state != null && state.step() == Step.PREVIEW && !waiting;
        boolean list = state != null && state.step() == Step.LIST && !waiting;
        screen.button(g,x,y,18,"",Icon.ARROW_LEFT,false,true,
                committing ? msg("stop") : tr("back"), this::back);
        String title = msg(confirm ? "confirm" : "open").getString();
        label(g,f,title,x+23,y+5,Math.min(w-151,f.width(title)+2),INK);
        int start = x+29+f.width(title);
        if (!list) label(g,f,screen.targetName(),start,y+5,x+w-start-125,TEAL);
        if (list) {
            int xx = x+w-114;
            int end = xx-24;
            int nameWidth = Math.min(76,end-start-84);
            if (nameWidth >= 36) {
                label(g,f,screen.targetName(),start,y+5,nameWidth-4,TEAL);
                start += Math.min(nameWidth, f.width(screen.targetName())+5);
            }
            screen.searchBar(g,start,y,Math.max(42,end-start),18);
            for (int n : new int[]{1,10,100}) {
                screen.button(g,xx,y,37,msg("runs",n).getString(),null,runs==n,true,msg("runs.hint"),()->runs=n);
                xx += 39;
            }
        } else if (confirm) {
            String amount = msg("single").getString();
            label(g,f,amount,x+w-f.width(amount)-2,y+5,118,TEAL);
        }
        destination(g,f,x,y+21,w);
        if (!list && !confirm) { status(g,f,x,y+43,w); return; }
        if (list) {
            for (Filter option : Filter.values()) {
                int i = option.ordinal(), xx = x+(w+1)*i/5, ww = x+(w+1)*(i+1)/5-xx-1;
                var text = msg("tab."+option.name().toLowerCase(Locale.ROOT)).getString();
                String full = text+" "+counts[i];
                screen.button(g,xx,y+42,ww,f.width(full)<=ww-5?full:text,null,option==filter,true,
                        Component.literal(full),()->{filter=option;scroll=0;rebuild();});
            }
        } else {
            box(g,x,y+42,w,18,0xffe6d8b6,true);
            String warning = msg("coexist").getString();
            center(g,f,warning,x+2,y+47,w-4,GOLD);
            if (screen.over(x,y+42,w,18)) screen.tip(msg("coexist"),msg("coexist.hint"));
        }
        int top = screen.top+69;
        scroll = Math.min(scroll, maxScroll());
        box(g,x,top-1,w-15,capacity()*26+2,PAPER,true);
        if (visible.isEmpty()) center(g,f,msg("empty").getString(),x+4,top+capacity()*13-5,w-23,SUB);
        for (int i=0; i<capacity() && scroll+i<visible.size(); i++)
            drawRow(g,f,visible.get(scroll+i),x+1,top+i*26,w-17,i,confirm);
        screen.bar(g,top-1,capacity()*26+2,capacity());
        footer(g,f,x,screen.top+screen.h-21,w,confirm);
    }
    private void destination(GuiGraphics g,Font f,int x,int y,int w) {
        int arrows = state != null && state.targets()>1 ? 41 : 0;
        box(g,x,y,w-arrows,18,0xff485560,true);
        glyph(g,Icon.ACCESS_READ,x+1,y+1);
        String value = msg("locating").getString(), free = "";
        if (state != null && !state.name().isEmpty()) {
            String name = state.name().startsWith("#") ? face.item(state.name().substring(1)) : state.name();
            value = (state.target()+1)+"/"+state.targets()+"  "+ChatFormatting.stripFormatting(name)+"  ·  "+state.pos().toShortString();
            free = state.step()==Step.PREVIEW ? msg("planned",state.selected(),state.free()).getString()
                    : msg("free",Math.max(0,state.free()-state.written())).getString();
        } else if (state != null && state.step()==Step.STOPPED) value=reason(state.reason()).getString();
        int end = x+w-arrows-f.width(free)-6;
        label(g,f,value,x+20,y+5,end-x-25,0xfff2f6fe);
        label(g,f,free,end,y+5,f.width(free)+1,0xffa8f4ff);
        if (screen.over(x,y,w-arrows,18)) screen.tip(Component.literal(screen.targetName()),
                Component.literal(value),msg("target.hint"));
        if (arrows==0) return;
        boolean can = !waiting && (state.step()==Step.LIST || state.step()==Step.STOPPED && state.written()==0);
        screen.button(g,x+w-39,y,18,"",Icon.ARROW_LEFT,false,can && state.target()>0,
                msg("switch"),()->open(state.target()-1));
        screen.button(g,x+w-18,y,18,"",Icon.ARROW_RIGHT,false,can && state.target()+1<state.targets(),
                msg("switch"),()->open(state.target()+1));
    }

    private void drawRow(GuiGraphics g, Font f, Option option, int x, int y, int w, int i, boolean confirm) {
        int right = x+w;
        Row row = screen.row(option.source());
        boolean pick = !confirm && group(option)==Filter.CHOOSE;
        boolean active = option.reason()==Reason.OK || option.reason()==Reason.MISSING;
        boolean selected = active && (confirm || checked.contains(option.source()));
        boolean hover = screen.over(x,y,w,26);
        int tone = pick ? GOLD : color(option.reason());
        g.fill(x,y,right,y+26,hover?HOVER:selected?0xffd1e4ee:i%2==0?0xffe8e8e8:0xffdadada);
        g.fill(x,y+25,right,y+26,0xffbcbcbc);
        g.fill(x,y,x+2,y+25,tone);
        box(g,x+6,y+6,13,13,selected?TEAL:active?PAPER:0xffbbbbbb,true);
        if (selected) {
            for (int j=0;j<3;j++) g.fill(x+8+j,y+12+j,x+10+j,y+14+j,WHITE);
            for (int j=0;j<5;j++) g.fill(x+11+j,y+14-j,x+13+j,y+16-j,WHITE);
        } else if (pick) center(g,f,"?",x+6,y+8,13,GOLD);
        else if (!active) g.fill(x+9,y+12,x+16,y+13,EDGE);
        face.slot(g,row.icon(),x+23,y+4);
        int statusW = w>=340 ? 79 : 61, sx = right-statusW-(confirm?4:18);
        int fx = sx-(w>=340?82:54), tx = x+45;
        int lineWidth = (option.fixed()>0 ? fx : sx)-tx-4;
        int scale = confirm ? 1 : runs;
        String product = face.name(row.icon());
        String qty = option.yield() == 0 ? "" : quantity(row.icon(),BigInteger.valueOf(option.yield()).multiply(BigInteger.valueOf(scale)));
        int limit = Math.max(lineWidth/2, lineWidth-f.width(qty)-5);
        label(g,f,product,tx,y+3,limit,INK);
        int qx=Math.min(f.width(product),limit)+5;
        label(g,f,qty,tx+qx,y+3,lineWidth-qx,TEAL);
        String secondary = msg("sources",option.copies()).getString();
        if (option.reason()==Reason.MISSING || option.reason()==Reason.CIRCUIT) secondary=detail(option).getString();
        else if (option.reason()==Reason.SOURCE || option.reason()==Reason.CHANCE) {
            secondary = tr("state."+row.state().key()).getString()+"  ·  "+quantity(row.icon(), BigInteger.valueOf(row.amount()));
        }
        else if (option.material()!=null) {
            String amount=quantity(option.material(),BigInteger.valueOf(option.amount()).multiply(BigInteger.valueOf(scale)));
            String cost=face.name(option.material())+" "+amount;
            secondary = f.width(cost+"  ·  "+secondary)<=lineWidth ? cost+"  ·  "+secondary : cost;
        }
        label(g,f,secondary,tx,y+14,lineWidth,active?SUB:tone);
        if (option.fixed()>0) {
            box(g,fx,y+4,18,18,0xff846e9e,true);
            glyph(g,Icon.LOCKED,fx+1,y+5);
            String count=option.circuit()>=0 ? msg("circuit",option.circuit()).getString()
                    : msg("fixed",option.fixed()).getString();
            if (f.width(count)>sx-fx-24) count=option.circuit()>=0?"#"+option.circuit():Integer.toString(option.fixed());
            label(g,f,count,fx+21,y+9,sx-fx-24,PURPLE);
        }
        String status = pick ? msg("pick").getString() : confirm && option.reason()==Reason.OK ? msg("pinned.short").getString() : reason(option.reason()).getString();
        String sub = "";
        if ((confirm || option.reason()==Reason.EXISTS) && option.slot()>=0) sub = tr("slot",option.slot()+1).getString();
        else if (pick) sub = tr("choices",groups.get(option.source()).size()).getString();
        else if (active) sub = msg("one").getString();
        label(g,f,status,sx,y+(sub.isEmpty()?9:3),statusW,tone);
        if (!sub.isEmpty()) label(g,f,sub,sx,y+14,statusW,SUB);
        if (!confirm) {
            glyph(g,Icon.ARROW_RIGHT,right-17,y+5);
            screen.hit(x,y,23,26,()->toggle(option));
            screen.hit(x+23,y,w-23,26,()->screen.inspect(row,option.choice()));
        } else if (active) screen.hit(x,y,w,26,()->screen.inspect(row,option.choice()));
        if (hover && (screen.mx<x+43 || screen.mx>=fx || Screen.hasShiftDown() || f.width(product)>limit)) {
            var tips = new ArrayList<Component>();
            tips.add(Component.literal(product+"  "+qty));
            tips.add(msg("sources",option.copies()).withStyle(ChatFormatting.GRAY));
            if (option.fixed()>0) tips.add(msg("requirements",option.fixed()).withStyle(ChatFormatting.LIGHT_PURPLE));
            if (option.circuit()>=0) tips.add(msg("program",option.circuit()).withStyle(ChatFormatting.LIGHT_PURPLE));
            if (option.reason()!=Reason.OK) tips.add(detail(option).copy().withStyle(ChatFormatting.GOLD));
            if (confirm && active) tips.add(msg("pinned",state.pos().toShortString(),option.slot()+1).withStyle(ChatFormatting.AQUA));
            else if (!confirm) tips.add(msg(pick?"pick.hint":"row.hint"));
            screen.tip(tips.toArray(Component[]::new));
        }
    }

    private void footer(GuiGraphics g, Font f, int x, int y, int w, boolean confirm) {
        int width = confirm ? 100 : 82;
        if (confirm) {
            int missing=preview.size()-state.selected();
            int originals = preview.stream().mapToInt(Option::copies).sum();
            String summary = missing>0 ? msg("short",state.selected(),missing).getString()
                    : msg("sources.total",originals,state.selected()).getString();
            boolean fixed=preview.stream().anyMatch(o->o.slot()>=0 && o.fixed()>0);
            boolean needs=preview.stream().anyMatch(o->o.reason()==Reason.MISSING);
            int space=w-width-5;
            if (fixed) {
                space-=107;
                screen.button(g,x+w-width-107,y,104,tr("supply.open").getString(),null,needs,true,
                        tr("supply.hint"),this::supply);
            }
            if (f.width(summary)>space && missing==0) summary=msg("summary",state.selected()).getString();
            label(g,f,summary,x+1,y+5,space,missing>0?ERROR:INK);
            if (screen.over(x,y,space,18)) screen.tip(Component.literal(summary));
            screen.button(g,x+w-width,y,width,msg(missing>0?"partial":"write",state.selected()).getString(),null,
                    !needs,state.selected()>0 && !needs,needs?tr("supply.hint"):msg("coexist.hint"),this::confirm);
        } else {
            boolean all = !eligible.isEmpty() && eligible.stream().allMatch(o->checked.contains(o.source()));
            screen.button(g,x,y,75,msg(all?"clear":"all").getString(),null,false,!eligible.isEmpty(),msg("all.hint"),()->{
                for (var o : eligible) {
                    if (all) checked.remove(o.source());
                    else if (checked.size() < MAX_SELECTION) checked.add(o.source());
                }
            });
            String summary = msg("selected",checked.size(),visible.size()).getString();
            center(g,f,summary,x+79,y+5,w-width-83,checked.size()>state.free()?ERROR:TEAL);
            if (screen.over(x+79,y,w-width-83,18)) screen.tip(msg("limit",MAX_SELECTION),msg("all.hint"));
            screen.button(g,x+w-width,y,width,msg("preview").getString(),Icon.ARROW_RIGHT,!checked.isEmpty(),
                    !checked.isEmpty(),msg("preview.hint"),this::plan);
        }
    }

    private void status(GuiGraphics g, Font f, int x, int y, int w) {
        int height = screen.h-77;
        box(g,x,y,w,height,PAPER,true);
        boolean writing = state != null && state.step()==Step.WRITING;
        boolean done = !waiting && !writing;
        var why = state == null ? Reason.OK : state.reason();
        var title = done ? msg(why==Reason.OK?"success":"halt") : msg(writing?"writing":"checking");
        int middle=receipts.isEmpty() ? y+height/2 : y+32;
        center(g,f,title.getString(),x+6,middle-27,w-12,done?(why==Reason.OK?GREEN:ERROR):TEAL);
        if (state != null && (state.selected()>0 || state.step()==Step.DONE))
            center(g,f,msg("result",state.written(),Math.max(state.selected(),receipts.size())-state.written()).getString(),x+5,middle-12,w-10,INK);
        if (done) {
            var tip = why==Reason.OK ? msg("kept") : hint(why);
            int yy=middle+2;
            for (var line : f.split(tip,w-32)) {
                g.drawString(f,line,x+(w-f.width(line))/2,yy,SUB,false);
                yy+=12;
            }
            if (why==Reason.OK) {
                int installed = 0, skipped = 0;
                for (var group : groups.values()) {
                    Filter type = group(selected(group));
                    if (type==Filter.EXISTS) installed++;
                    if (type==Filter.BLOCKED || type==Filter.CHOOSE) skipped++;
                }
                center(g,f,msg("kept.details",installed,skipped,Math.max(0,preview.size()-state.selected())).getString(),
                        x+4,yy+1,w-8,SUB);
            }
            if (!receipts.isEmpty()) receipts(g,f,x,y+59,w);
        } else {
            int len=Math.min(155,w-40), left=x+(w-len)/2;
            box(g,left,middle+7,len,6,DARK,true);
            int value = writing? Math.max(1,(len-2)*state.written()/Math.max(1,state.selected())):24;
            int offset = writing?0:(int)(Math.abs(((System.currentTimeMillis()/24)%80)-40)*(len-26)/40);
            g.fill(left+1+offset,middle+8,left+1+offset+value,middle+12,TEAL);
        }
        if (done && state!=null && state.written()>0 && why==Reason.OK)
            screen.button(g,x,screen.top+screen.h-21,98,tr("retire.open").getString(),Icon.ARROW_RIGHT,
                    false,true,tr("retire.open.hint"),screen::reviewAfterFill);
        if (done || committing) screen.button(g,x+w-95,screen.top+screen.h-21,95,msg(committing?"stop":"return").getString(),
                Icon.ARROW_LEFT,false,true,committing?msg("stop"):tr("refresh.hint"),this::back);
    }

    private void receipts(GuiGraphics g, Font f, int x, int y, int width) {
        int lines = receiptLines(), w = width-15;
        scroll = Math.min(scroll,maxScroll());
        box(g,x,y,w,lines*22+2,PAPER,true);
        for (int i=0; i<lines && scroll+i<receipts.size(); i++) {
            var line = receipts.get(scroll+i);
            var option = line.option();
            var row = screen.row(option.source());
            int yy = y+1+22*i;
            boolean hover = screen.over(x+1,yy,w-2,22);
            String stateLabel = option.slot()<0 ? reason(option.reason()).getString()
                    : msg(line.written()?"written":"skipped").getString();
            int tone = line.written() ? GREEN : GOLD;
            g.fill(x+1,yy,x+w-1,yy+22,hover ? HOVER : i%2==0 ? 0xffe8e8e8 : 0xffdadada);
            g.fill(x+1,yy,x+3,yy+22,tone);
            face.slot(g,row.icon(),x+6,yy+2);
            String product = face.name(row.icon());
            int statusX = x+w-64, slotX = statusX-68;
            boolean fixed = option.fixed()>0;
            label(g,f,product,x+29,yy+7,slotX-x-32-(fixed?57:0),INK);
            if (fixed) {
                var text = option.circuit()>=0 ? msg("circuit",option.circuit()) : msg("fixed",option.fixed());
                label(g,f,text.getString(),slotX-57,yy+7,54,PURPLE);
            }
            if (option.slot()>=0) label(g,f,tr("slot",option.slot()+1).getString(),slotX,yy+7,65,SUB);
            label(g,f,stateLabel,statusX,yy+7,61,tone);
            if (hover) screen.tip(Component.literal(product+"  "+quantity(row.icon(),BigInteger.valueOf(option.yield()))),
                    option.slot()>=0 ? msg("pinned",state.pos().toShortString(),option.slot()+1) : hint(option.reason()));
        }
        screen.bar(g,y,lines*22+2,lines);
    }
}
