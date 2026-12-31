package com.gtl.enhancedcore.client.processreview;

import static com.gtl.enhancedcore.client.processreview.ReviewFace.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.client.gui.Icon;
import com.gtl.enhancedcore.common.processreview.CatalystData;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Side-by-side routes share section boundaries and a scroll position, even for long production chains. */
final class ComparePane {
    private static final BigInteger ONE = BigInteger.ONE;
    private final ReviewScreen screen;
    private final ReviewFace face;
    final Row row;
    int choice, scroll;
    private Detail detail;
    private boolean normalized = true;
    private boolean trial;
    private record Pair(Section header, Material current, Material alternative) {}
    private final List<Pair> lines = new ArrayList<>();

    ComparePane(ReviewScreen screen, Row row) {
        this.screen = screen; this.face = screen.face; this.row = row;
        trial = screen.fill != null && screen.fill.trial() > 1;
        normalized = screen.retirement==null && (screen.fill == null || !screen.fill.confirming());
    }

    void choose(int next) {
        if (screen.retirement!=null) return;
        if (next < 0 || next >= Math.max(1,row.choices())) return;
        choice = next; detail = null; scroll = 0; lines.clear();
        screen.request(Action.DETAIL, row.index(), next);
    }
    void move(int direction) {
        if (screen.retirement!=null || screen.fill != null && screen.fill.confirming()) return;
        int offset = Screen.hasShiftDown() ? 10 : 1;
        int next = Math.min(row.choices()-1, Math.max(0,choice+direction*offset));
        if (next != choice) choose(next);
    }
    void load(Detail value) {
        screen.quietTooltips();
        detail = value;
        lines.clear(); scroll = 0;
        for (var section : List.of(Section.CATALYST, Section.INPUT, Section.RAW, Section.OUTPUT)) {
            var a = section(value.current(), section);
            var b = section(value.candidate(), section);
            if (a.isEmpty() && b.isEmpty()) continue;
            lines.add(new Pair(section, null, null));
            for (int i=0; i<Math.max(a.size(),b.size()); i++)
                lines.add(new Pair(null, i<a.size()?a.get(i):null, i<b.size()?b.get(i):null));
        }
    }

    private static List<Material> section(Route r, Section part) {
        if (r == null) return List.of();
        return r.materials().stream().filter(m -> m.section()==part).toList();
    }
    private boolean canScale() {
        return detail != null && detail.current() != null && detail.candidate() != null
                && detail.current().yield()>0 && detail.candidate().yield()>0 && !detail.current().id().isEmpty()
                && !detail.current().chance() && !detail.candidate().chance();
    }

    private BigInteger multiplier(boolean left) {
        if (trial && canScale()) return BigInteger.valueOf(screen.fill.trial());
        if (!normalized || !canScale()) return ONE;
        var a = BigInteger.valueOf(detail.current().yield());
        var b = BigInteger.valueOf(detail.candidate().yield());
        return (left ? b : a).divide(a.gcd(b));
    }
    private static BigInteger scaled(Material m, BigInteger batches) {
        BigInteger n = BigInteger.valueOf(m.amount());
        return m.section()==Section.CATALYST ? n : n.multiply(batches);
    }
    private int capacity() { return Math.max(1, (screen.h-120)/20); }
    int maxScroll() { return Math.max(0,lines.size()-capacity()); }

    void draw(GuiGraphics g, Font f) {
        int x = screen.left+7, y = screen.top+5, width = screen.w-14;
        screen.button(g,x,y,18,"",Icon.ARROW_LEFT,false,true,tr("back"),screen::back);
        face.slot(g,row.icon(),x+22,y);
        boolean supply=screen.fill==null && screen.retirement==null && (row.state()==State.CATALYST || row.catalysts()>0);
        int extra = screen.fill != null ? 85 : screen.retirement==null && row.copies()>1 ? 78 : 0;
        if (supply) extra+=106;
        String name = face.name(row.icon());
        String qty = row.amount()>0 ? tr("encoded.short",quantity(row.icon(), BigInteger.valueOf(row.amount()))).getString() : "";
        int room = width-49-extra, productWidth = Math.max(room/2, room-f.width(qty)-6);
        label(g,f,name,x+45,y+5,productWidth,INK);
        int qx = Math.min(productWidth, f.width(name))+6;
        label(g,f,qty,x+45+qx,y+5,room-qx,TEAL);
        if (screen.over(x+22,y,width-22-extra,18)) screen.tip(Component.literal(face.name(row.icon())),
                Component.literal(row.icon().id()).withStyle(ChatFormatting.GRAY),
                tr("encoded.amount", quantity(row.icon(),BigInteger.valueOf(row.amount()))));
        if (screen.fill != null) screen.fill.chooseButton(g, x+width-83, y, row, choice, detail != null);
        else if (screen.retirement==null && row.copies()>1) screen.button(g,x+width-76,y,76,tr("copies",row.copies()).getString(),Icon.COPY_MODE_ON,
                false,true,tr("copies.hint"),()->screen.copies(row));
        if (supply) screen.button(g,x+width-extra+2,y,104,tr("supply.open").getString(),null,
                row.state()==State.CATALYST,detail!=null,tr("supply.hint"),
                ()->screen.openCatalyst(CatalystData.Op.INSTALLED,0,row.index()));
        String where = face.provider(row)+"  ·  "+tr("slot", row.slot()+1).getString()+"  ·  "+row.pos().toShortString();
        label(g,f,where,x+1,y+22,width-2,SUB);
        if (screen.over(x,y+19,width,13)) screen.tip(Component.literal(where), ReviewScreen.location(row));
        int navY = y+35;
        boolean scaled = canScale() && normalized && !trial;
        boolean simulate = trial && canScale();
        boolean fixed = screen.fill != null && screen.fill.confirming();
        String scaleLabel = simulate ? tr("fill.simulate",screen.fill.trial()).getString() : tr(scaled ? "equal" : "single").getString();
        screen.button(g,x,navY,85,scaleLabel, Icon.SORT_BY_AMOUNT, scaled||simulate,canScale()&&!fixed,
                tr(simulate ? "fill.runs.hint" : canScale() && !fixed ? "equal.hint" : "single.hint"),()->{
                    if (trial) { trial = false; normalized = true; }
                    else if (normalized) normalized = false;
                    else if (screen.fill != null && screen.fill.trial()>1) trial = true;
                    else normalized = true;
                });
        if (screen.retirement!=null) {
            if (scaled) compareTotals(g,f,x+89,navY,width-89);
            else label(g,f,tr("retire.installed").getString(),x+92,navY+5,width-94,TEAL);
        } else if (row.choices()>0) {
            screen.button(g,x+width-39,navY,18,"",Icon.ARROW_LEFT,false,!fixed&&choice>0,tr("prev"),()->move(-1));
            screen.button(g,x+width-18,navY,18,"",Icon.ARROW_RIGHT,false,!fixed&&choice+1<row.choices(),tr("next"),()->move(1));
            String number = tr("candidate",choice+1,row.choices()).getString();
            int navX=x+width-45-Math.min(f.width(number),width-138);
            label(g,f,number,navX,navY+5,width-138,TEAL);
            if (scaled) compareTotals(g, f, x+89, navY, navX-x-94);
        } else label(g,f,tr("no.candidate").getString(),x+92,navY+5,width-94,SUB);
        int body = screen.top+99;
        if (detail == null || detail.current()==null) {
            center(g,f,tr(detail==null ? "loading" : "why.broken").getString(), x,body,width,ERROR);
        } else {
            boolean split = detail.candidate()!=null;
            int content = width-15, firstW = split ? (content-3)/2 : content;
            int secondX = x+firstW+3, secondW = content-firstW-3;
            BigInteger left = multiplier(true), right = multiplier(false);
            heading(g,f,detail.current(),left,true,x,y+56,firstW);
            if (split) heading(g,f,detail.candidate(),right,false,secondX,y+56,secondW);
            scroll = Math.min(scroll, maxScroll());
            int count = capacity();
            box(g,x,body-1,firstW,count*20+2,PAPER,true);
            if (split) box(g,secondX,body-1,secondW,count*20+2,PAPER,true);
            for (int i=0; i<count && i+scroll<lines.size(); i++) {
                var line = lines.get(i+scroll);
                int ty = body+20*i;
                if (line.header()!=null) {
                    sectionTitle(g,f,line.header(),x+1,ty,firstW-2);
                    if (split) sectionTitle(g,f,line.header(),secondX+1,ty,secondW-2);
                } else {
                    material(g,f,line.current(),left,x+1,ty,firstW-2);
                    if (split) material(g,f,line.alternative(),right,secondX+1,ty,secondW-2);
                }
            }
            screen.bar(g,body-1,count*20+2,count);
        }
        int foot = screen.top+screen.h-16;
        if (screen.retirement!=null) {
            screen.retirement.comparisonFooter(g,f,x,foot,width);
            return;
        }
        if (screen.fill != null) {
            screen.fill.routeNote(g, f, row, choice, x, foot, width);
            return;
        }
        String state = tr("state."+row.state().key()).getString();
        int sw = Math.min(76, f.width(state)+2);
        label(g,f,state,x,foot,sw,color(row.state()));
        Component note = tr("why."+row.state().key());
        if (row.state()==State.MATCH && detail!=null && detail.candidate()!=null) {
            var r = detail.candidate();
            note = tr(r.chance()?"warning.chance":r.special()?"warning.special":r.machine().isBlank()?"warning.catalog":"warning.found");
        }
        label(g,f,note.getString(),x+sw+4,foot,width-sw-5,SUB);
        if (screen.over(x,foot-4,width,17)) screen.tip(note, tr("preview").withStyle(ChatFormatting.GRAY));
    }

    private static String percent(BigInteger old, BigInteger next) {
        if (old.signum()<=0 || next.signum()<0) return "—";
        BigInteger diff = next.subtract(old);
        if (diff.signum()==0) return tr("unchanged").getString();
        var ratio = new BigDecimal(diff.abs().multiply(BigInteger.valueOf(100)))
                .divide(new BigDecimal(old), 2, RoundingMode.HALF_UP);
        if (next.signum()>0 && diff.signum()<0 && ratio.compareTo(BigDecimal.valueOf(100))==0)
            return "<-99.99%";
        return (diff.signum()<0 ? "-" : "+") + (ratio.signum()==0 ? "<0.01" : ratio.stripTrailingZeros().toPlainString()) + "%";
    }

    private void compareTotals(GuiGraphics g, Font f, int x, int y, int w) {
        var a = detail.current();
        var b = detail.candidate();
        BigInteger ta = multiplier(true).multiply(BigInteger.valueOf(a.ticks()));
        BigInteger tb = multiplier(false).multiply(BigInteger.valueOf(b.ticks()));
        BigInteger ea = ta.multiply(BigInteger.valueOf(a.eut())), eb = tb.multiply(BigInteger.valueOf(b.eut()));
        String power = tr("delta.eu",percent(ea,eb)).getString(), time = tr("delta.t",percent(ta,tb)).getString();
        int used = f.width(power) + f.width(time) + 9;
        if (used <= w) {
            int start = x+(w-used)/2;
            label(g,f,power,start,y+5,f.width(power),deltaColor(ea,eb));
            label(g,f,time,start+f.width(power)+9,y+5,f.width(time),deltaColor(ta,tb));
        } else center(g,f,power,x,y+5,w,deltaColor(ea,eb));
        if (screen.over(x,y,w,18)) screen.tip(tr("delta.hint"), Component.literal(power+"  ·  "+time),
                tr("preview").withStyle(ChatFormatting.GRAY));
    }
    private int deltaColor(BigInteger from, BigInteger to) {
        return from.signum()<=0 || to.signum()<0 || from.equals(to) ? SUB : to.compareTo(from)<0 ? GREEN : GOLD;
    }

    private void sectionTitle(GuiGraphics g, Font f, Section section, int x, int y, int w) {
        boolean catalyst = section == Section.CATALYST;
        boolean output = section == Section.OUTPUT;
        int text = catalyst ? PURPLE : output ? GREEN : TEAL;
        g.fill(x,y,x+w,y+20,catalyst ? 0xffd9cce9 : output ? 0xffc4dfd1 : 0xffc3d6e1);
        g.fill(x,y,x+2,y+20,text);
        glyph(g,catalyst ? Icon.LOCKED : output ? Icon.ARROW_RIGHT : Icon.ARROW_DOWN, x+4,y+2);
        label(g,f,tr("section."+section.name().toLowerCase(Locale.ROOT)).getString(), x+23,y+6,w-25,text);
        if (screen.over(x,y,Math.min(w,23),20)) screen.tip(tr(catalyst ? "catalyst.hint" : section==Section.RAW ? "raw.hint" : "preview"));
    }

    private void heading(GuiGraphics g, Font f, Route route, BigInteger batches, boolean old, int x, int y, int w) {
        boolean common = old && row.state()==State.COMMON;
        String title = screen.retirement!=null ? tr(old?"retire.from":"retire.to",face.routeName(route)).getString()
                : common ? tr("common").getString() : tr(old ? "current" : "other").getString()+"  "+face.routeName(route);
        int accent = old ? INK : TEAL;
        String product = route.yield()>0 ? quantity(row.icon(),batches.multiply(BigInteger.valueOf(route.yield()))) : "";
        int amountWidth=Math.min(w/2-3,f.width(product));
        int titleWidth=w-amountWidth-8;
        label(g,f,title,x+1,y+1,titleWidth,accent);
        label(g,f,product,x+w-amountWidth-2,y+1,amountWidth,TEAL);
        List<Component> info = new ArrayList<>();
        info.add(Component.literal(title));
        if (!product.isEmpty()) info.add(Component.literal(face.name(row.icon())+"  "+product).withStyle(ChatFormatting.AQUA));
        if (route.id().isEmpty()) {
            label(g,f,tr(common ? "unknown.machine" : "unverified").getString(),x+1,y+14,w-2,GOLD);
            info.add(tr(common ? "why.common" : "raw.hint"));
        } else {
            var ticks = BigInteger.valueOf(route.ticks()).multiply(batches);
            var total = BigInteger.valueOf(route.eut()).multiply(ticks);
            String row1 = compact(BigInteger.valueOf(route.eut()))+" EU/t  ·  "+compact(ticks)+" t";
            String row2 = tr("batch",compact(batches)).getString()+"  ·  "+compact(total)+" EU";
            label(g,f,row1,x+1,y+13,w-2,SUB);
            label(g,f,row2,x+1,y+24,w-2,TEAL);
            info.add(Component.literal(route.id()).withStyle(ChatFormatting.GRAY));
            info.add(tr("basis", number(batches), number(ticks), number(BigInteger.valueOf(route.eut())), number(total)));
            if (!route.machine().isEmpty()) info.add(tr("detected",face.item(route.machine())).withStyle(ChatFormatting.AQUA));
            if (route.chance()) info.add(tr("warning.chance").withStyle(ChatFormatting.GOLD));
            if (route.special()) info.add(tr("warning.special").withStyle(ChatFormatting.GOLD));
            info.add(tr("preview").withStyle(ChatFormatting.GRAY));
        }
        if (screen.over(x+2,y,w-4,36)) screen.tip(info.toArray(Component[]::new));
    }

    private void material(GuiGraphics g, Font f, Material m, BigInteger batches, int x, int y, int w) {
        if (m == null) { center(g,f,"—",x,y+6,w,0xff818181); return; }
        boolean hover = screen.over(x,y,w,20);
        if (hover) g.fill(x,y,x+w,y+20,HOVER);
        face.slot(g,m.icon(),x+1,y+1);
        String name = face.name(m.icon());
        var amount = scaled(m,batches);
        String qty = quantity(m.icon(),amount);
        boolean catalyst = m.section()==Section.CATALYST;
        boolean uncertain = !catalyst && m.chance()!=m.maxChance() && m.maxChance()>0;
        String chance = uncertain ? String.format(Locale.ROOT, "%.2f%%", m.chance()*100.0/m.maxChance()) : "";
        int limit = Math.min(w/2,78);
        String value = f.width(qty)>limit ? compact(amount)+(m.icon().fluid()?" mB":"") : qty;
        int q = Math.min(limit,f.width(value));
        int nameWidth = w-28-q;
        String extra = catalyst && m.supply()!=Supply.NONE ? tr("supply."+m.supply().key()).getString() : chance;
        int base = y+(extra.isEmpty()?6:1);
        label(g,f,name,x+22,base,nameWidth,INK);
        int color = catalyst ? (m.supply()==Supply.CHECK ? GOLD : PURPLE) : uncertain ? GOLD : TEAL;
        label(g,f,value,x+w-q-3,y+6,q+1,color);
        if (!extra.isEmpty()) label(g,f,extra,x+22,y+11,nameWidth,color);
        if (!hover || (!screen.over(x,y,21,20) && !Screen.hasShiftDown()
                && f.width(name)<=nameWidth && value.equals(qty) && !m.alternatives() && !uncertain)) return;
        var info = new ArrayList<Component>();
        info.add(Component.literal(name+"  "+qty));
        if (catalyst) {
            info.add(tr("catalyst.hint").withStyle(ChatFormatting.LIGHT_PURPLE));
            if (m.supply()!=Supply.NONE) info.add(tr("supply."+m.supply().key()).withStyle(ChatFormatting.AQUA));
            if (screen.retirement!=null && m.supply()==Supply.PATTERN)
                info.add(tr("retire.encoded.hint").withStyle(ChatFormatting.GOLD));
        } else if (batches.compareTo(ONE)>0) info.add(tr("scale",quantity(m.icon(),BigInteger.valueOf(m.amount())),number(batches)));
        if (uncertain) info.add(tr("probability",chance).withStyle(ChatFormatting.GOLD));
        if (m.alternatives()) info.add(tr("alternatives").withStyle(ChatFormatting.AQUA));
        String id = m.icon().id();
        if (m.icon().variant()!=0 && m.icon().circuit()<0) id += "  #"+Integer.toHexString(m.icon().variant());
        info.add(Component.literal(id).withStyle(ChatFormatting.GRAY));
        screen.tip(info.toArray(Component[]::new));
    }
}
