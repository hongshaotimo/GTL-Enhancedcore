package com.gtl.enhancedcore.common.builddesk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;

import static com.gregtechceu.gtceu.api.machine.multiblock.PartAbility.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;
import static com.gtl.enhancedcore.common.builddesk.TerminalLoadout.*;
import static com.gtl.enhancedcore.common.builddesk.TerminalMenu.*;

/** Client rendering only. All hit boxes are shared with the actual LDLib widgets. */
final class TerminalView {
    private static final int TEXT = 0xfff1f6ff, SUB = 0xffa8bfd2, LINE = 0xff3b5268, BODY = 0xff1a2736,
            DARK = 0xff101a26, ACCENT = 0xff1d6469, MINT = 0xff72e7d7, GOLD = 0xffffcd7b, WARN = 0xffffa584;
    private final TerminalSlots widget;
    private final TerminalMenu menu;
    private final GuiGraphics g;
    private final Font font;
    private final int x,y;
    private List<Component> tips = List.of();

    static void draw(TerminalSlots widget, GuiGraphics g, int mx, int my) {
        var pos = widget.getPosition();
        g.pose().pushPose();
        g.pose().translate(pos.x,pos.y,0);
        var v = new TerminalView(widget,g,mx-pos.x,my-pos.y);
        v.paint();
        g.pose().popPose();
        if (!v.tips.isEmpty() && widget.getGui().getModularUIGui() != null)
            widget.getGui().getModularUIGui().setHoverTooltip(v.tips,ItemStack.EMPTY,null,null);
    }

    private TerminalView(TerminalSlots widget, GuiGraphics g, int x, int y) {
        this.widget = widget;
        menu = widget.menu;
        this.g = g;
        this.x = x; this.y = y;
        font = Minecraft.getInstance().font;
    }

    private void paint() {
        // Pixel bevels sit inside the native container. JEI uses the same bounds for its side columns.
        fill(2,0,196,HEIGHT,0xff080f17);
        fill(0,2,200,HEIGHT-4,0xff080f17);
        fill(2,1,196,HEIGHT-3,LINE);
        fill(1,2,198,HEIGHT-5,LINE);
        fill(3,1,194,1,0xff7a90a0);
        fill(2,3,196,HEIGHT-6,BODY);
        fill(3,3,194,26,0xff233448);
        fill(3,28,194,1,0xff486075);
        fill(10,28,30,1,MINT);
        fill(42,28,3,1,MINT);
        if (menu.view == View.HOME) {
            g.renderItem(widget.player.getMainHandItem(),10,8);
            label(tr("kit_title"),31,12,90,TEXT);
            home();
        } else {
            glyph(menu.view==View.PORTS?"hatch":"tier",12,10,MINT);
            label(tr(menu.view==View.PORTS?"hatches":"kit_tiers"),29,12,70,TEXT);
            button(BACK,tr("back"),false);
            switch (menu.view) {
                case PORTS -> ports();
                case TIERS -> tiers();
            }
        }
    }

    private void home() {
        int total = widget.loadout.total();
        boolean enabled = total > 0 && !widget.loadout.paused && !menu.overrides();
        boolean danger = menu.switches[4].isPressed();
        var state = tr(danger?"kit_danger":enabled?"kit_total":"kit_native",total);
        int color = danger?WARN:enabled?MINT:SUB;
        int sx = 188-Math.min(63,font.width(state));
        fill(sx-9,14,4,4,color);
        right(state,188,12,63,color);
        tile(PORTS,"hatch",tr("hatches"),true);
        tile(COPY,"copy",tr("copy"),false);
        section(tr("kit_options"),73,190);
        tile(TIERS,"tier",tr("kit_tiers"),false);
        fill(102,87,88,20,0xff25394c);
        label(tr("kit_repeat"),108,93,42,SUB);
        fill(152,90,34,14,DARK);
        fill(152,104,34,1,LINE);
        if (x>=102 && x<190 && y>=87 && y<107) tips=List.of(tr("kit_scroll"));
        fill(10,110,180,1,LINE);
        fill(10,136,180,1,0xff2d4054);
        fill(100,114,1,44,LINE);
        for (int i = 0; i < SWITCHES.length; i++) {
            var box = SWITCHES[i];
            boolean on = menu.switches[i].isPressed();
            boolean hot = box.has(x,y);
            if (i==4 || hot) fill(box.x(),box.y(),box.w(),box.h(),i==4?hot?0xff583939:0xff392e34:0xff2b4054);
            int cy = box.y()+box.h()/2;
            glyph(MODES[i],box.x()+4,cy-5,i==4?WARN:on?MINT:SUB);
            label(tr(MODES[i]),box.x()+19,cy-4,box.w()-43,i==4?WARN:TEXT);
            toggle(box.x()+box.w()-20,cy-4,on,i==4?WARN:MINT);
        }
        String footer = danger?"kit_warn":menu.overrides()?"kit_override":enabled?"kit_ready":"kit_intro";
        center(tr(footer),100,188,178,danger?WARN:enabled?MINT:SUB);
        if (PORTS.has(x,y)) tips = List.of(tr("kit_drag"),tr("kit_ghost"));
        if (COPY.has(x,y)) tips = List.of(tr("copy_hint"));
        if (TIERS.has(x,y)) tips = List.of(Component.translatable("gui.gtlcore.open.config.map"));
    }

    private void tiers() {
        var tiers = menu.tiers;
        for (int i=0;i<TerminalTiers.TYPES.length;i++) {
            var tab = TerminalTiers.tab(i);
            var caption = org.gtlcore.gtlcore.api.gui.BlockMapSelectorWidget.getBlock(TerminalTiers.TYPES[i]);
            button(tab,caption,i==tiers.type);
            if (tab.has(x,y) && font.width(caption)>tab.w()-4) tips = List.of(caption);
        }
        var blocks = tiers.blocks(tiers.type);
        section(tr("tier_choose"),78,126);
        button(TerminalTiers.PREV,Component.literal("<"),false);
        center(Component.literal((tiers.page+1)+"/"+tiers.pages()),160,78,29,TEXT);
        button(TerminalTiers.NEXT,Component.literal(">"),false);
        for (int r=0;r<TerminalTiers.ROWS;r++) {
            int index = tiers.page*TerminalTiers.ROWS+r;
            if (index >= blocks.length) break;
            var row = TerminalTiers.row(r);
            boolean active = index == tiers.current[tiers.type], hot = row.has(x,y);
            int sy = row.y();
            fill(row.x(),sy,row.w(),row.h(),hot?0xff385168:active?0xff17464f:0xff23364a);
            if (active || hot) fill(row.x(),sy,2,row.h(),active?MINT:SUB);
            var stack = blocks[index].asItem().getDefaultInstance();
            icon(stack,14,sy+1,1);
            var name = stack.getHoverName();
            Component line = font.width(name)<=141 ? name
                    : Component.empty().append(font.substrByWidth(name,132).getString()).append("…");
            label(line,36,sy+6,141,active?MINT:TEXT);
            if (active) {
                for (int i=0;i<3;i++) fill(178+i,sy+9+i,1,2,MINT);
                for (int i=0;i<6;i++) fill(180+i,sy+11-i,1,2,MINT);
            }
            if (hot && line!=name) tips = List.of(name,tr(active?"tier_selected":"tier_select"));
        }
        fill(10,181,180,1,LINE);
        center(tr("kit_tier_hint"),100,188,178,SUB);
    }

    private void ports() {
        boolean active = !widget.loadout.paused;
        if (ENABLE.has(x,y)) fill(100,9,47,16,0xff30465b);
        toggle(102,13,active,MINT);
        label(tr(active?"kit_on":"kit_off"),123,12,24,active?MINT:SUB);
        label(tr("kit_list"),11,34,43,SUB);
        boolean boost = !widget.loadout.singleInput;
        if (BOOST.has(x,y)) {
            fill(56,31,71,13,0xff30465b);
            tips = List.of(tr("kit_pair_hint"),tr("kit_pair_limit"));
        }
        toggle(59,33,boost,MINT);
        label(tr("kit_pair"),79,34,47,boost?MINT:SUB);
        button(PREV,Component.literal("<"),false);
        center(Component.literal((widget.page+1)+"/"+(SIZE/PAGE)),160,34,29,TEXT);
        button(NEXT,Component.literal(">"),false);
        if (ENABLE.has(x,y)) tips = List.of(tr("kit_toggle"),tr("kit_override"));
        if (PREV.has(x,y) || NEXT.has(x,y)) tips = List.of(tr("kit_page",widget.page+1,SIZE/PAGE));
        int hover = widget.slot(x,y);
        fill(17,LIST_TOP-2,166,40,DARK);
        for (int i = 0; i < PAGE; i++) {
            int spot = widget.page*PAGE+i, sx = 19+i%9*18, sy = LIST_TOP+i/9*18;
            var entry = widget.loadout.slots[spot];
            boolean highlight = spot == hover;
            slot(sx,sy,true,highlight);
            if (entry == null) {
                fill(sx+6,sy+8,6,1,highlight?MINT:0xff485f72);
                fill(sx+8,sy+6,1,6,highlight?MINT:0xff485f72);
                if (highlight) tips = List.of(tr("kit_drag"),tr("kit_ghost"));
            } else {
                var stack = entry.block().asItem().getDefaultInstance();
                icon(stack,sx,sy,entry.count());
                if (combined(entry.block())) fill(sx+1,sy+1,3,3,GOLD);
                if (highlight) tips = List.of(stack.getHoverName(),tr("kit_goal",entry.count(),role(entry.block())),
                        tr(combined(entry.block())?"kit_io_hint":"kit_ghost"),tr("kit_edit"),tr("kit_fast"));
            }
        }
        label(tr("kit_storage"),11,89,45,SUB);
        right(tr(widget.feedback == null ? widget.loadout.total()==0 ? "kit_jei" : "kit_edit" : widget.feedback),
                189,89,133,widget.feedback==null?SUB:WARN);
        int bag = TerminalSlots.bagIndex(x,y);
        for (int i = 0; i < 36; i++) {
            int sx = 19+i%9*18, sy = i<9 ? HOTBAR : BAG_TOP+(i/9-1)*18;
            slot(sx,sy,false,i==bag);
            var item = widget.player.getInventory().getItem(i);
            if (item.isEmpty()) continue;
            icon(item,sx,sy,item.getCount());
            if (bag==i) {
                var block = part(item);
                tips = block==null?List.of(item.getHoverName(),tr("kit_invalid"))
                        :List.of(item.getHoverName(),role(block),tr("kit_click"),tr("kit_ghost"));
            }
        }
        button(ADVANCED,tr("kit_fine"),false);
        int count = widget.loadout.total();
        button(USE,count==0?tr("kit_empty"):tr("kit_apply",count),count>0);
        if (ADVANCED.has(x,y)) tips = List.of(tr("kit_more"));
        if (USE.has(x,y)) tips = List.of(tr("kit_use_hint"),tr("kit_ghost"));
        if (!widget.drag.isEmpty()) {
            tips = List.of();
            g.pose().pushPose();
            g.pose().translate(0,0,300);
            g.renderItem(widget.drag,x-8,y-8);
            g.pose().popPose();
        }
    }

    private static boolean combined(Block b) {
        return HatchCatalog.isolated(b) || (IMPORT_ITEMS.isApplicable(b) || IMPORT_FLUIDS.isApplicable(b))
                && (EXPORT_ITEMS.isApplicable(b) || EXPORT_FLUIDS.isApplicable(b));
    }

    private static String roleKey(Block b) {
        if (combined(b)) return "kit_integrated";
        if (MAINTENANCE.isApplicable(b)) return "terminal_census.maintenance";
        if (MUFFLER.isApplicable(b)) return "terminal_census.muffler";
        if (IMPORT_ITEMS.isApplicable(b) || IMPORT_FLUIDS.isApplicable(b)) return "kit_in";
        if (EXPORT_ITEMS.isApplicable(b) || EXPORT_FLUIDS.isApplicable(b)) return "kit_out";
        if (INPUT_ENERGY.isApplicable(b) || OUTPUT_ENERGY.isApplicable(b)
                || INPUT_LASER.isApplicable(b) || OUTPUT_LASER.isApplicable(b)) return "power";
        if (HatchCatalog.thread(b) || PARALLEL_HATCH.isApplicable(b)) return "control";
        return "special";
    }

    private static Component role(Block b) {
        var key = roleKey(b);
        return key.startsWith("terminal_census.") ? Component.translatable("gtl_enhancedcore."+key) : tr(key);
    }

    private void icon(ItemStack stack,int sx,int sy,int count) {
        g.renderItem(stack,sx+1,sy+1);
        g.renderItemDecorations(font,stack,sx+1,sy+1,count==1?null:String.valueOf(count));
    }

    private void section(Component text,int sy,int end) {
        int span = Math.min(font.width(text),end-22);
        label(text,11,sy,span,SUB);
        fill(17+span,sy+4,end-17-span,1,LINE);
    }

    private void toggle(int sx,int sy,boolean on,int color) {
        int track = on ? color==WARN?0xff854939:ACCENT : 0xff41556a;
        fill(sx,sy+1,16,7,track);
        fill(sx+1,sy,14,9,track);
        fill(sx+(on?8:2),sy+1,6,7,on?color:0xffa4b6c7);
    }

    private void slot(int sx,int sy,boolean ghost,boolean hover) {
        fill(sx,sy,18,18,hover?MINT:ghost?0xff3a6372:0xff556678);
        fill(sx,sy,17,17,hover?MINT:DARK);
        fill(sx+1,sy+1,16,16,hover?0xff38606b:ghost?0xff203544:0xff394c61);
    }

    private void tile(Box b,String symbol,Component text,boolean primary) {
        bevel(b,primary);
        int cy = b.y()+b.h()/2;
        glyph(symbol,b.x()+7,cy-5,primary?MINT:GOLD);
        label(text,b.x()+23,cy-4,b.w()-35,TEXT);
        int ex=b.x()+b.w()-8, c=primary?MINT:SUB;
        for (int i=0;i<3;i++) {
            fill(ex+i,cy-2+i,1,1,c);
            fill(ex+i,cy+2-i,1,1,c);
        }
    }

    private void button(Box b,Component text,boolean primary) {
        bevel(b,primary);
        center(text,b.x()+b.w()/2,b.y()+(b.h()-8)/2,b.w()-4,primary?TEXT:0xffd9e6f2);
    }

    private void bevel(Box b,boolean primary) {
        int sx=b.x(), sy=b.y(), w=b.w(), h=b.h();
        boolean hot=b.has(x,y);
        int edge=hot?MINT:primary?0xff419a98:0xff475f78;
        fill(sx+1,sy,w-2,h,edge);
        fill(sx,sy+1,w,h-2,edge);
        fill(sx+1,sy+1,w-2,h-2,primary?hot?0xff247f80:0xff155760:hot?0xff3a5269:0xff2b4056);
        fill(sx+1,sy+h-1,w-2,1,hot?MINT:0xff0c1725);
    }

    // Small pixel symbols stay crisp at integral GUI scales.
    private void glyph(String key,int sx,int sy,int c) {
        switch (key) {
            case "hatch" -> {
                frame(sx,sy,11,11,c);
                for (int i=0;i<4;i++) fill(sx+2+(i%2)*4,sy+2+(i/2)*4,3,3,c);
            }
            case "copy" -> {
                frame(sx,sy,8,9,c);
                fill(sx+3,sy+3,8,8,0xff243547);
                frame(sx+3,sy+3,8,8,c);
                fill(sx+5,sy+5,4,1,c); fill(sx+5,sy+8,3,1,c);
            }
            case "tier" -> {
                for (int i=0;i<3;i++) fill(sx+3-i,sy+i*3,5+2*i,2,c);
            }
            case "kit_body" -> {
                frame(sx,sy+1,10,9,c); fill(sx+1,sy+4,8,1,c);
                fill(sx+4,sy+1,1,3,c); fill(sx+6,sy+5,1,4,c);
            }
            case "kit_flip" -> {
                fill(sx+5,sy,1,10,c);
                for (int i=0;i<3;i++) {
                    fill(sx+i,sy+6-2*i,1,3+2*i,c);
                    fill(sx+10-i,sy+6-2*i,1,3+2*i,c);
                }
            }
            case "kit_ae" -> {
                for (int i=0;i<5;i++) {
                    fill(sx+3+i/2,sy+i,5-i,1,c);
                    fill(sx+6-i,sy+4+i,1+i,1,c);
                }
                fill(sx+1,sy+4,6,2,c);
            }
            case "kit_replace" -> {
                fill(sx,sy+2,10,1,c); fill(sx,sy+7,10,1,c);
                for(int i=0;i<3;i++) {
                    fill(sx+7+i,sy+i,1,5-2*i,c); fill(sx+2-i,sy+5+i,1,5-2*i,c);
                }
            }
            case "kit_dismantle" -> {
                for(int i=0;i<8;i++) fill(sx+i,sy+8-i,2,2,c);
                for(int i=0;i<6;i++) fill(sx+3+i,sy+i,2,3,c);
            }
        }
    }
    private void frame(int x,int y,int w,int h,int color) {
        fill(x,y,w,1,color); fill(x,y+h-1,w,1,color);
        fill(x,y,1,h,color); fill(x+w-1,y,1,h,color);
    }

    private void fill(int x,int y,int w,int h,int color) { g.fill(x,y,x+w,y+h,color); }
    private void center(Component text,int cx,int y,int max,int color) {
        label(text,cx-Math.min(max,font.width(text))/2,y,max,color);
    }
    private void right(Component text,int rx,int y,int max,int color) {
        label(text,rx-Math.min(max,font.width(text)),y,max,color);
    }
    private void label(Component text,int x,int y,int max,int color) {
        int width = font.width(text);
        float scale = width > max ? (float) max/width : 1;
        g.pose().pushPose();
        g.pose().translate(x,y+(1-scale)*4,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,text,0,0,color,false);
        g.pose().popPose();
    }
}
