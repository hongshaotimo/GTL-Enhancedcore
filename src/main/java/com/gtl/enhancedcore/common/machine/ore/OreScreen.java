package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import static com.gtl.enhancedcore.common.machine.ore.OrePanel.*;
import static com.gtl.enhancedcore.common.machine.ore.OreWorks.msg;

/** Client drawing and picking share a single set of logical coordinates. */
final class OreScreen {
    private static final int BASE=0xffadb0c4, EDGE=0xff878fa5, FIELD=0xff656780, LIGHT=0xffbedffc,
            TEXT=0xff30303e, DIM=0xff494960, ORANGE=0xff824611, TEAL=0xff245089, RED=0xff9b313a,
            GREEN=0xff1c6348, LOCK=0xff696c80;
    final OrePanel p;
    final GuiGraphics g;
    final Font font=Minecraft.getInstance().font;
    final int mx,my,button;
    boolean hit;
    String tip;
    ItemStack hover=ItemStack.EMPTY;
    static GuiGraphics tierGraphics(GuiGraphics source){return new OreTierGraphics(source);}
    static void paint(OrePanel p,GuiGraphics g,int mx,int my,float dt){
        g.pose().pushPose();g.pose().translate(p.getPositionX(),p.getPositionY(),0);
        var s=new OreScreen(p,g,mx,my,-1);s.layout();
        g.pose().popPose();
        if(!s.hover.isEmpty())g.renderTooltip(s.font,s.hover,mx+p.getPositionX(),my+p.getPositionY());
        else if(s.tip!=null)g.renderTooltip(s.font,Component.literal(s.tip),mx+p.getPositionX(),my+p.getPositionY());
    }
    static boolean click(OrePanel p,int x,int y,int btn){
        if(x<0||y<0||x>=WIDTH||y>=HEIGHT)return false;
        var s=new OreScreen(p,null,x,y,btn);s.layout();return s.hit;
    }
    OreScreen(OrePanel p,GuiGraphics g,int x,int y,int button){this.p=p;this.g=g;mx=x;my=y;this.button=button;}
    static String t(String id,Object... args){return msg(id,args).getString();}
    static String fmt(long v) {
        if(v<10000)return Long.toString(v);
        int i=0;double n=v;
        while(n>=1000&&i<6){i++;n/=1000;}
        return String.format(Locale.ROOT,n<100?"%.1f%s":"%.0f%s",n," kMGTPE".charAt(i));
    }
    static String label(AEKey key){return key.getDisplayName().getString();}
    static String mode(int i){return t("mode."+i);}
    static long number(String raw){
        String v=raw.trim().replace(",","").toUpperCase(Locale.ROOT);
        if(v.length()>20||!v.matches("[0-9]+[KMGTPE]?"))return -1;
        int suffix=" KMGTPE".indexOf(v.charAt(v.length()-1));
        try{
            long n=Long.parseLong(suffix>0?v.substring(0,v.length()-1):v);
            for(int i=0;i<suffix;i++)n=Math.multiplyExact(n,1000);
            return n;
        }catch(ArithmeticException|NumberFormatException ex){return -1;}
    }
    void fill(int x,int y,int w,int h,int color){if(g!=null&&w>0)g.fill(x,y,x+w,y+h,color);}
    boolean over(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    boolean pressed(int x,int y,int w,int h){
        if(!hit&&button>=0&&over(x,y,w,h)){hit=true;return true;}return false;
    }
    void text(int x,int y,int width,String v,int c) {
        if(g==null)return;
        if(font.width(v)>width){
            if(over(x,y,width,11))tip=v;
            v=font.plainSubstrByWidth(v,width-font.width("…"))+"…";
        }
        g.drawString(font,v,x,y,c,false);
    }
    void right(int x,int y,String v,int c){text(x-font.width(v),y,font.width(v)+1,v,c);}
    private static final net.minecraft.resources.ResourceLocation ATLAS=
            com.gtl.enhancedcore.GTLEnhancedcore.id("textures/gui/ore_terminal.png");
    private void sprite(int x,int y,int u,int v,int width,int height){
        if(g==null||width<=0||height<=0)return;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(ATLAS,x,y,(float)u,(float)v,width,height,512,256);
    }
    private void glyph(int x,int y,int index){
        sprite(x,y,371+16*(index%8),146+16*(index/8),12,12);
    }
    private void lamp(int x,int y,int status){sprite(x,y,322+status*12,85,7,7);}
    private void well(int x,int y,int w,int h,int c){
        fill(x,y,w,h,0xfff2f2f2);fill(x,y,w-1,h-1,EDGE);fill(x+1,y+1,w-2,h-2,c);
    }
    private void line(int x,int y,int w){
        fill(x,y,w,1,EDGE);fill(x,y+1,w,1,0xfff2f2f2);
    }
    private void cap(int x,int y,int width,int kind){
        int v=2+kind*20;
        sprite(x,y,320,v,3,18);
        for(int i=3;i<width-3;i+=116)sprite(x+i,y,323,v,Math.min(width-3-i,116),18);
        sprite(x+width-3,y,441,v,3,18);
    }
    private void center(int x,int y,int w,String value,int c){
        text(x+Math.max(0,(w-font.width(value))/2),y,w,value,c);
    }
    boolean btn(int x,int y,int w,String label,boolean on,boolean enabled){
        boolean hot=over(x,y,w,18);
        cap(x,y,w,!enabled?3:hot?1:on?2:0);
        center(x+3,y+5,w-6,label,enabled?TEXT:LOCK);
        return enabled&&pressed(x,y,w,18);
    }
    boolean btn(int x,int y,int w,String label){return btn(x,y,w,label,false,true);}
    void cmd(int op,int value){p.command(op,0,0,value);}
    void icon(AEKey key,int x,int y){
        if(g==null)return;
        if(key instanceof AEItemKey item){
            ItemStack stack=item.toStack();g.renderItem(stack,x,y);
            if(over(x,y,16,16))hover=stack;
        }else{
            appeng.api.client.AEKeyRendering.drawInGui(Minecraft.getInstance(),g,x,y,key);
            if(over(x,y,16,16))tip=label(key);
        }
    }
    private void count(int x,int y,String n,int color){
        if(g==null)return;
        var mat=g.pose();
        mat.pushPose();mat.translate(x,y,180);
        float scale=Math.min(.68f,16f/Math.max(1,font.width(n)));
        mat.scale(scale,scale,1);
        g.drawString(font,n,-font.width(n),-8,color,true);
        mat.popPose();
    }
    void nav(int pos){cmd(UPGRADE,pos);p.showPage(pos);}
    private static final String[] ICONS={"ae2:terminal","ae2:blank_pattern","ae2:item_storage_cell_1k",
            "ae2:network_tool","gtceu:mv_robot_arm"};
    private static final class SideIcons{
        static final ItemStack[] STACKS=Arrays.stream(ICONS).map(id->new ItemStack(
                Objects.requireNonNullElse(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                        new net.minecraft.resources.ResourceLocation(id)),net.minecraft.world.item.Items.IRON_PICKAXE)))
                .toArray(ItemStack[]::new);
    }
    private boolean toolbar(){
        sprite(0,6,320,101,22,106);
        for(int i=0;i<5;i++){
            int y=8+i*20;
            boolean enabled=i<2||i==4||p.stage>=4,hot=over(2,y,20,20);
            sprite(2,y,448,2+24*(enabled?(p.page==i?2:hot?1:0):3),20,20);
            if(g!=null)g.renderItem(SideIcons.STACKS[i],4,y+2);
            if(!enabled && g!=null){
                g.pose().pushPose();g.pose().translate(0,0,180);
                fill(3,y+1,18,18,0x90c6c6ce);
                fill(14,y+12,6,5,0xff5f6279);
                fill(15,y+9,4,4,0xff5f6279);fill(16,y+10,2,2,0xffcdd1df);
                fill(16,y+13,2,2,0xfffefefe);g.pose().popPose();
            }
            if(hot)tip=t("tab."+i)+(enabled?"":"  ·  "+t("unlock","UXV"));
            if(enabled&&pressed(2,y,20,20)){nav(i);return true;}
        }
        return false;
    }
    private void status(int x,int y,int width){
        boolean work=p.state.equals("working");
        boolean idle=p.state.equals("idle")||p.state.equals("hold");
        boolean error=p.state.equals("offline")||p.state.equals("blocked")||p.state.equals("power");
        String state=t("state."+p.state);
        int off=Math.max(0,(width-11-font.width(state))/2);
        lamp(x+off,y+1,work?1:error?3:idle?0:2);
        text(x+off+11,y,width-11,state,work?GREEN:error?RED:idle?DIM:ORANGE);
    }
    private void toggle(int x,int y,int width,boolean on,String label,int op){
        cap(x,y,width,over(x,y,width,18)?1:0);
        well(x+5,y+4,10,10,on?0xff47715f:0xff68677c);
        if(on)glyph(x+6,y+5,6);
        text(x+19,y+5,width-22,label,TEXT);
        if(pressed(x,y,width,18))cmd(op,0);
    }
    private void bind(int x,int y,int width){
        if(btn(x,y,width,t(p.anchor.isEmpty()?"bind":"rebind")))cmd(BIND,0);
    }
    private void address(int x,int y,int w){
        glyph(x,y,8);
        center(x+13,y+1,w-13,p.anchor.isEmpty()?t("unbound"):p.anchor.replace(" ",""),DIM);
        if(over(x,y,w,13)&&!p.anchor.isEmpty())tip="ME  "+p.anchor;
    }
    void layout(){
        if(p.page==0)sprite(21,1,21,1,289,226);
        else{
            fill(21,1,289,226,0xff413f54);fill(22,2,287,224,0xfff2f2f2);
            fill(23,3,285,221,0xffcbccd4);fill(22,224,287,2,0xff696d88);
        }
        if(toolbar())return;
        String tier=p.stage>0?OreWorks.tier(p.stage)+"   "+p.stage+"/5":t("incomplete");
        if(p.page==0){
            text(28,11,70,t("title"),TEXT);
            center(220,11,85,tier,TEXT);
            status(221,24,83);
            toggle(222,42,81,p.collecting,t("collect"),INTAKE);
            toggle(222,62,81,p.processing,t("process"),RUN);
            if(btn(222,82,81,t("filter.open"),p.blacklistMode,true)){nav(5);return;}
            if(over(222,82,81,18))tip=t("filter.summary",p.listed.size(),t(p.blacklistMode?"filter.on":"filter.off"));
            address(222,183,81);bind(222,200,81);
            warehouse();return;
        }
        text(29,12,92,t(p.page==5?"filter.title":"tab."+p.page),TEXT);
        status(125,12,108);right(301,12,tier,DIM);line(28,27,275);
        if(p.page==4){
            for(int i=1;i<=5;i++){
                int x=30+55*(i-1);
                if(i>1)fill(x-8,42,8,1,i<=p.stage?TEAL:EDGE);
                well(x,35,47,15,i<=p.stage?LIGHT:BASE);
                center(x+1,38,45,OreWorks.tier(i),i<=p.stage?TEAL:DIM);
            }
            center(26,205,279,t("upgrade_bus"),DIM);
            return;
        }
        if(p.page==1)settings();else if(p.page==2)goals();else if(p.page==5)filterPage();else history();
        line(28,193,275);
        toggle(28,200,64,p.collecting,t("collect"),INTAKE);
        toggle(94,200,64,p.processing,t("process"),RUN);
        address(163,203,78);bind(245,200,58);
    }
    private boolean side(int i,int icon,String label,boolean on){
        int y=121+i*20;
        boolean hot=over(2,y,20,20);
        sprite(2,y,448,2+24*(on?2:hot?1:0),20,20);glyph(6,y+4,icon);
        if(hot)tip=label;
        return pressed(2,y,20,20);
    }
    private void warehouse(){
        sprite(0,119,345,101,22,66);
        if(side(0,p.byName?2:1,t(p.byName?"sort_name":"sort_amount"),false)){
            p.byName=!p.byName;p.invert=false;p.scroll=0;
        }
        if(side(1,p.byName^p.invert?4:3,t(p.byName^p.invert?"ascending":"descending"),false)){
            p.invert=!p.invert;p.scroll=0;
        }
        if(side(2,5,t(p.onlyStocked?"only_stock":"all_ores"),p.onlyStocked)){
            p.onlyStocked=!p.onlyStocked;p.scroll=0;
        }
        glyph(102,10,0);
        if(p.query.isEmpty()&&!p.search.isFocus())text(115,11,83,t("search"),0xffececf4);
        if(!p.query.isEmpty())glyph(195,10,10);
        var rows=new ArrayList<>(p.rows);
        if(p.onlyStocked)rows.removeIf(r->r.count()==0&&!r.infinite());
        String query=p.query.toLowerCase(Locale.ROOT).trim();
        if(!query.isEmpty())rows.removeIf(r->!(label(r.key())+" "+r.key().getId()).toLowerCase(Locale.ROOT).contains(query));
        Comparator<Row> cmp=p.byName?Comparator.comparing(r->label(r.key()),String.CASE_INSENSITIVE_ORDER)
                :Comparator.comparingLong(Row::count).reversed();
        rows.sort((p.invert?cmp.reversed():cmp).thenComparingInt(Row::id));
        int last=p.scrollLimit=Math.max(0,((rows.size()+8)/9-6)*9);
        p.scroll=Math.clamp(p.scroll,0,last);
        for(int i=0;i<54&&i+p.scroll<rows.size();i++){
            Row r=rows.get(i+p.scroll);
            int x=28+i%9*18,y=26+i/9*18;
            boolean hot=over(x,y,18,18);
            if(hot||p.selected==r.id())sprite(x,y,hot?409:389,210,18,18);
            icon(r.key(),x+1,y+1);
            if(p.blacklistMode&&p.listed.contains(r.key().getId()))marker(x,y);
            count(x+17,y+17,r.infinite()?"∞":fmt(r.count()),r.count()==0&&!r.infinite()?0xffc8c8ce:0xffffffff);
            if(hot){
                hover=ItemStack.EMPTY;
                tip=label(r.key())+"  ×"+(r.infinite()?"∞":String.format(Locale.ROOT,"%,d",r.count()))
                        +(p.blacklistMode&&p.listed.contains(r.key().getId())?" · "+t("filter.cached"):"");
            }
            if(pressed(x,y,18,18))cmd(SELECT,r.id());
        }
        int thumb=27+(last==0?0:91*p.scroll/last);
        sprite(195,thumb,370+(last>0&&over(195,26,13,108)?14:0),125,12,15);
        if(btn(28,138,18,"‹",false,p.scroll>0))p.scroll=Math.max(0,p.scroll-54);
        if(btn(190,138,18,"›",false,p.scroll<last))p.scroll=Math.min(last,p.scroll+54);
        center(47,143,142,rows.isEmpty()?t(p.query.isEmpty()?"zero":"no_match"):
                (p.scroll+1)+"–"+Math.min(rows.size(),p.scroll+54)+" / "+rows.size(),DIM);
        if(p.selected<0||p.selected>=p.rows.size()){
            sprite(28,170,322,210,18,18);
            if(g!=null)g.renderItem(new ItemStack(net.minecraft.world.item.Items.RAW_IRON),29,171);
            text(52,170,154,t("empty"),TEXT);text(52,182,154,t("hint.3"),DIM);
            boolean linked=!p.anchor.isEmpty();
            text(28,198,180,t(linked?"hint.linked":"hint.0"),TEXT);
            text(28,210,180,t(linked?(p.collecting?"hint.stock":"hint.collect"):"hint_step"),DIM);
            center(222,122,81,t("select_ore"),DIM);
            return;
        }
        var row=p.rows.get(p.selected);
        sprite(28,169,322,210,18,18);icon(row.key(),29,170);
        text(51,168,106,label(row.key()),TEXT);
        right(207,168,row.infinite()?"∞":fmt(row.count()),TEAL);
        String state=row.state().isEmpty()?t("state.idle"):t("state."+row.state());
        text(51,181,84,state,"working".equals(row.state())?GREEN:DIM);
        text(137,181,71,"+"+fmt(row.in())+"  −"+fmt(row.out())+"/s",DIM);
        well(28,200,61,17,FIELD);
        if(over(28,200,61,17))tip=t("quantity");
        long n=number(p.amount);
        if(btn(92,200,56,t("take"),false,n>0&&row.count()>0))p.command(TAKE,n,0,0);
        if(btn(151,200,57,t("set_keep"),false,p.stage>=2&&n>=0))p.command(KEEP,n,0,0);
        int sign=button==1?-1:1;
        if(btn(222,104,81,mode(p.mode),p.mode==-2,true)){
            int max=p.stage<2?-1:p.stage==2?0:5;
            cmd(MODE,Math.floorMod(p.mode+2+sign,max+3)-2);
        }
        if(btn(222,124,52,t("circuit",p.circuit),p.mode==0,p.stage>=2))cmd(CIRCUIT,Math.floorMod(p.circuit+sign,33));
        if(btn(276,124,27,"P"+p.priority,false,p.stage>=2))cmd(PRIORITY,p.priority+sign);
        if(over(276,124,27,18))tip=t("priority");
        if(btn(222,144,81,t("view_recipe"),false,!p.routes.isEmpty()))nav(1);
        center(221,165,83,t("keep",fmt(p.keep)),DIM);
        if(p.stage<2&&(over(222,124,81,18)||over(151,200,57,18)))tip=t("unlock","LuV");
    }

    private void marker(int x,int y){
        if(g==null)return;
        g.pose().pushPose();g.pose().translate(0,0,180);
        fill(x+12,y+1,5,5,0xff7c2231);fill(x+13,y+2,3,3,0xffff9b9b);
        g.pose().popPose();
    }
    private void filterPage(){
        if(btn(28,34,79,t(p.blacklistMode?"filter.on":"filter.off"),p.blacklistMode,true))
            cmd(FILTER_MODE,p.blacklistMode?0:1);
        if(over(28,34,79,18))tip=t("filter.rules");
        well(109,34,107,18,FIELD);glyph(111,37,0);
        if(p.filterQuery.isEmpty()&&!p.search.isFocus())text(124,39,78,t("search"),0xffececf4);
        if(!p.filterQuery.isEmpty())glyph(203,37,10);
        if(btn(222,34,81,t("filter.clear"),false,!p.listed.isEmpty()))cmd(FILTER_CLEAR,0);
        if(over(222,34,81,18))tip=t("filter.clear_hint");
        String needle=p.filterQuery.trim().toLowerCase(Locale.ROOT);
        if(p.cachedFilterSize!=p.filterDirectory.size()||p.cachedFilterRevision!=p.filterRevision
                ||p.cachedFilterOnly!=p.filterOnly||!p.cachedFilterQuery.equals(needle)){
            p.cachedFilterSize=p.filterDirectory.size();p.cachedFilterRevision=p.filterRevision;
            p.cachedFilterOnly=p.filterOnly;p.cachedFilterQuery=needle;p.filteredRows.clear();
            for(int i=0;i<p.filterDirectory.size();i++){
                var key=p.filterDirectory.get(i);
                if(p.filterOnly&&!p.listed.contains(key.getId()))continue;
                if(!needle.isEmpty()&&!(label(key)+" "+key.getId()).toLowerCase(Locale.ROOT).contains(needle))continue;
                p.filteredRows.add(i);
            }
        }
        var visible=p.filteredRows;
        p.scrollLimit=Math.max(0,((visible.size()+14)/15-6)*15);
        p.scroll=Math.clamp(p.scroll,0,p.scrollLimit);
        for(int i=0;i<90;i++){
            int x=28+i%15*18,y=55+i/15*18;
            sprite(x,y,322,210,18,18);
            if(i+p.scroll>=visible.size())continue;
            int index=visible.get(i+p.scroll);var key=p.filterDirectory.get(index);
            boolean blocked=p.listed.contains(key.getId());
            if(over(x,y,18,18)||blocked)sprite(x,y,blocked?389:409,210,18,18);
            icon(key,x+1,y+1);
            if(blocked)marker(x,y);
            if(over(x,y,18,18)){hover=ItemStack.EMPTY;tip=label(key)+" · "+t(blocked?"filter.remove":"filter.add");}
            if(button==0&&pressed(x,y,18,18))p.command(FILTER_ITEM,blocked?0:1,0,index);
        }
        if(btn(28,170,70,t("filter.only"),p.filterOnly,true)){p.filterOnly=!p.filterOnly;p.scroll=0;}
        if(btn(100,170,18,"‹",false,p.scroll>0))p.scroll=Math.max(0,p.scroll-90);
        if(btn(284,170,18,"›",false,p.scroll<p.scrollLimit))p.scroll=Math.min(p.scrollLimit,p.scroll+90);
        String summary=p.filterDirectory.size()<p.filterTotal?t("filter.loading",p.filterDirectory.size(),p.filterTotal):
                t("filter.count",p.listed.size())+"  "+(visible.isEmpty()?"0":(p.scroll+1)+"–"+Math.min(visible.size(),p.scroll+90))+" / "+visible.size();
        center(120,175,162,summary,DIM);
    }

    private void divider(){
        fill(158,35,1,152,EDGE);fill(159,35,1,152,0xfff2f2f2);
    }
    private void settings(){
        divider();
        int sign=button==1?-1:1;
        text(29,36,121,t("default"),TEXT);
        if(btn(28,50,122,mode(p.global),false,p.stage>=3))cmd(GLOBAL,Math.floorMod(p.global+sign,6));
        if(btn(28,70,122,t("circuit",p.globalCircuit)))cmd(GLOBAL_CIRCUIT,Math.floorMod(p.globalCircuit+sign,33));
        if(btn(28,90,122,t("reset"),false,p.stage>=3))cmd(APPLY,0);
        if(btn(28,110,122,t("wire"),p.wireless&&p.stage>=3,p.stage>=3))cmd(WIRE,0);
        if(btn(28,130,122,t("boost"),p.boost,p.stage==5))cmd(BOOST,0);
        if(over(28,130,122,18))tip=p.stage==5?t("fuel_note"):t("unlock","MAX");
        if(btn(28,150,122,t("unlink"),false,!p.anchor.isEmpty()))cmd(UNLINK,0);
        center(28,176,122,t("cycle"),DIM);
        if(p.stage<3&&(over(28,50,122,18)||over(28,90,122,38)))tip=t("unlock","UHV");
        sprite(170,34,322,210,18,18);
        boolean selected=p.selected>=0&&p.selected<p.rows.size();
        if(selected){
            var key=p.rows.get(p.selected).key();
            icon(key,171,35);text(193,39,109,label(key),TEXT);
        }else text(193,39,109,t("empty"),DIM);
        if(!selected||p.routes.isEmpty()){
            center(167,67,136,t(selected?"state.no_route":"select_ore"),ORANGE);
            for(int i=0;i<5;i++)sprite(189+i*18,99,322,210,18,18);
            center(167,132,136,t(selected?"no_recipe":"hint.3"),DIM);
            if(btn(170,160,130,t("return_ores")))nav(0);
            return;
        }
        p.routeIndex=Math.floorMod(p.routeIndex,p.routes.size());
        var f=p.routes.get(p.routeIndex);
        if(btn(170,58,18,"‹",false,p.routes.size()>1))p.routeIndex--;
        if(btn(284,58,18,"›",false,p.routes.size()>1))p.routeIndex++;
        if(btn(190,58,92,t("circuit",f.circuit()),p.circuit==f.circuit()&&p.mode==0,p.stage>=2))cmd(CIRCUIT,f.circuit());
        if(p.stage<2&&over(190,58,92,18))tip=t("unlock","LuV");
        center(168,83,136,fmt(f.energy())+" EU   "+(f.fluid().isEmpty()?t("dry"):f.fluid()),DIM);
        int base=0;
        for(var q:p.routes){if(q==f)break;base+=q.out().size();}
        for(int i=0;i<15;i++){
            int x=189+i%5*18,y=103+i/5*18;
            sprite(x,y,i<f.out().size()&&over(x,y,18,18)?409:322,210,18,18);
            if(i>=f.out().size())continue;
            var item=f.out().get(i);
            icon(item.key(),x+1,y+1);
            count(x+17,y+17,fmt(item.amount()),0xffffffff);
            if(over(x,y,18,18)){
                hover=ItemStack.EMPTY;
                tip=label(item.key())+" ×"+item.amount()+"  "+String.format(Locale.ROOT,"%.2f%%",item.chance()*100);
            }
            if(pressed(x,y,18,18)&&p.stage>=4){p.chosenProduct=base+i;nav(2);return;}
        }
        center(167,171,136,t(p.stage>=4?"target_hint":"base_outputs"),DIM);
    }
    private void goals(){
        divider();
        if(btn(28,34,122,t("demand"),p.demand,true))cmd(DEMAND,0);
        if(p.goals.isEmpty()){
            center(28,79,122,t("no_goals"),TEXT);
            center(28,96,122,t("target_hint"),DIM);
            if(btn(28,119,122,t(p.routes.isEmpty()?"return_ores":"open_recipes")))nav(p.routes.isEmpty()?0:1);
        }
        int from=Math.clamp(p.scroll,0,Math.max(0,p.goals.size()-5));p.scroll=from;
        for(int i=0;i<5&&from+i<p.goals.size();i++){
            Goal v=p.goals.get(from+i);int y=56+i*21;
            well(28,y,122,21,p.chosenProduct<0&&p.goalIndex==from+i?LIGHT:BASE);
            icon(v.key(),30,y+2);
            text(49,y+2,98,label(v.key()),TEXT);
            text(49,y+11,98,fmt(v.now())+" / "+fmt(v.high()),v.active()?ORANGE:TEAL);
            if(pressed(28,y,122,21)){
                p.chosenProduct=-1;p.goalIndex=from+i;
                p.entry.setCurrentString(p.amount=Long.toString(v.low()));p.second.setCurrentString(p.high=Long.toString(v.high()));
            }
        }
        if(btn(28,167,18,"‹",false,from>0))p.scroll=Math.max(0,from-5);
        if(btn(132,167,18,"›",false,from+5<p.goals.size()))p.scroll=from+5;
        center(46,172,86,t("targets",p.goals.size()),DIM);
        boolean adding=p.chosenProduct>=0&&p.chosenProduct<p.products.size();
        boolean present=adding||p.goalIndex>=0&&p.goalIndex<p.goals.size();
        text(174,38,125,t("restock"),TEXT);
        sprite(174,57,322,210,18,18);
        if(present){
            var key=adding?p.products.get(p.chosenProduct):p.goals.get(p.goalIndex).key();
            icon(key,175,58);text(196,62,107,label(key),TEXT);
        }else text(196,62,107,t("choose_goal"),DIM);
        well(174,102,125,17,FIELD);well(174,132,125,17,FIELD);
        text(174,90,125,t("below"),DIM);text(174,121,125,t("until"),DIM);
        long a=number(p.amount),b=number(p.high);
        if(btn(174,154,61,t("save"),false,present&&a>0&&b>=a)){
            p.command(TARGET,a,b,adding?p.chosenProduct:~p.goalIndex);
            p.chosenProduct=-1;
        }
        if(btn(238,154,61,t("remove"),false,present&&!adding)){cmd(DELETE,p.goalIndex);p.goalIndex=0;}
        center(168,178,135,t("target_range"),DIM);
    }
    private void history(){
        fill(29,40,6,6,TEAL);fill(173,40,6,6,ORANGE);
        text(40,39,122,t("incoming",fmt(p.rateIn)),TEAL);
        text(184,39,118,t("usage",fmt(p.rateUsed)),ORANGE);
        well(28,54,275,73,FIELD);
        for(int j=0;j<5;j++)fill(30,57+j*16,271,1,0xff797d99);
        for(int j=0;j<11;j++)fill(30+j*27,56,1,68,0xff797d99);
        long peak=1;
        for(int i=0;i<60;i++)peak=Math.max(peak,Math.max(p.input[i],p.output[i]));
        for(int i=0;i<60;i++){
            int x=30+i*270/60,h=(int)(66d*p.input[i]/peak),o=(int)(66d*p.output[i]/peak);
            if(h>0)fill(x,124-h,2,h,0xff9de7ff);
            if(o>0)fill(x+2,124-o,2,o,0xffffc376);
        }
        text(29,132,130,t("history"),DIM);right(302,132,fmt(p.eu)+" EU/t",TEXT);
        text(29,152,140,t("parallel",fmt(p.parallel),fmt(p.cap)),TEXT);
        text(174,152,128,t("threads",p.working,p.threads==Integer.MAX_VALUE?"∞":p.threads),TEXT);
        text(29,173,140,t("period",p.batchTime),DIM);
        well(174,173,128,8,BASE);
        if(p.length>0&&p.remaining>0)fill(175,174,(int)(126L*(p.length-p.remaining)/p.length),6,TEAL);
    }
}
