package com.gtl.enhancedcore.client.production;

import appeng.api.stacks.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.search.MaterialSearch;
import com.gtl.enhancedcore.client.faulthistory.FaultView;
import com.gtl.enhancedcore.common.production.Production;
import com.gtl.enhancedcore.common.production.ProductionNetwork;
import com.gtl.enhancedcore.common.production.ProductionNetwork.*;
import java.math.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Host-sized AE terminal. The client owns view state only, never the machine or the order. */
public final class ProductionScreen extends Screen {
    static final int W=310,H=228,TEXT=0xff30303e,DIM=0xff51556b,TEAL=0xff204a80,
            RED=0xff962c39,GREEN=0xff216147,AMBER=0xff804811,BASE=0xffdedee6,BLUE=0xffb9dcfa;
    private static final ResourceLocation ATLAS=GTLEnhancedcore.id("textures/gui/ore_terminal.png");
    private static final String[] TIMES={"working","power","material","output","conditions","paused","idle"};
    final UUID session;
    final boolean hatch;
    CompoundTag data;
    final List<CompoundTag> choices=new ArrayList<>();
    final List<Integer> filtered=new ArrayList<>();
    boolean slots,more,expanded,old,edit,confirm;
    int page,from,max,serial,selected=-1,priority,ticks,noticeTicks;
    String query="",notice="";
    Language language;
    EditBox search,low,high,limit;
    private int x0,y0,mx,my,pageSize=1;
    private GuiGraphics g;
    private String hint="";
    private FaultView faults;
    private boolean history;
    private final List<Target> targets=new ArrayList<>();
    private record Target(int x,int y,int w,int h,Runnable run){}
    private ProductionScreen(Reply open){
        super(Production.tr("title"));data=open.data();session=open.id();hatch=data.getBoolean("hatch");
    }
    public static void receive(Reply msg){
        var mc=Minecraft.getInstance();
        if(msg.kind().equals("open")){mc.setScreen(new ProductionScreen(msg));return;}
        if(!(mc.screen instanceof ProductionScreen screen)||!screen.session.equals(msg.id()))return;
        switch(msg.kind()){
            case "close"->screen.onClose();
            case "state"->screen.update(msg.data());
            case "catalog"->screen.catalog(msg.data());
            case "history"->{if(screen.history&&screen.faults!=null)screen.faults.accept(msg.data());}
        }
    }
    private void update(CompoundTag n){
        if(edit&&n.getLong("revision")!=data.getLong("revision")){edit=false;confirm=false;selected=-1;}
        if(!n.getString("notice").isBlank()){
            notice=n.getString("notice");noticeTicks=60;
            if(notice.equals("saved")&&n.getList("rules",10).size()>data.getList("rules",10).size()){
                selected=n.getList("rules",10).size()-1;from=selected/5*5;
            }
        }
        data=n;
        fields();
    }
    private void catalog(CompoundTag n){
        if(page!=2||slots!=n.getBoolean("slots"))return;
        if(n.getInt("start")==0){choices.clear();filtered.clear();}
        if(n.getInt("start")!=choices.size())return;
        for(var row:n.getList("rows",10))choices.add((CompoundTag)row);
        more=n.getBoolean("more");filter(n.getInt("start"));
    }
    private void filter(int start){
        if(start==0){filtered.clear();from=0;}
        var matcher=new MaterialSearch(query);
        for(int i=start;i<choices.size();i++){
            var row=choices.get(i);
            AEKey key=row.contains("key")?AEKey.fromTagGeneric(row.getCompound("key")):null;
            if(matcher.matches(row.getString("id")+" "+row.getString("type")+" "+row.getString("slot"))
                    ||key!=null&&matcher.matches(key))filtered.add(i);
        }
        language=Language.getInstance();
    }
    private void send(Op op,int row){
        ProductionNetwork.send(new Request(session,++serial,data.getLong("revision"),op,row,
                number(low),number(high),number(limit),priority));
    }
    private static long number(EditBox field){
        if(field==null)return 0;
        try{return Long.parseLong(field.getValue());}catch(NumberFormatException e){return -1;}
    }
    private EditBox field(int x,int y,int w,boolean numeric,String value){
        var box=addRenderableWidget(new EditBox(font,x0+x,y0+y,w,12,Component.empty()));
        box.setBordered(false);box.setTextColor(0xffffffff);box.setMaxLength(numeric?19:64);
        if(numeric)box.setFilter(s->s.chars().allMatch(Character::isDigit));
        box.setValue(value);return box;
    }
    @Override protected void init(){
        x0=(width-W)/2;y0=(height-H)/2;
        search=field(24,38,218,false,query);
        search.setResponder(s->{query=s;filter(0);});
        low=field(15,104,86,true,low==null?"":low.getValue());
        high=field(112,104,86,true,high==null?"":high.getValue());
        limit=field(209,104,84,true,limit==null?"":limit.getValue());
        fields();
    }
    private void fields(){
        if(search==null)return;
        search.setVisible(!history&&page==2);
        for(var box:List.of(low,high,limit))box.setVisible(!history&&page==0&&edit);
    }
    private void records(boolean show){
        if(hatch||show==history)return;
        history=show;
        if(show){
            if(faults==null)faults=new FaultView(true,i->ProductionNetwork.send(new Request(session,++serial,
                    data.getLong("revision"),Op.HISTORY,i.action().ordinal(),i.session(),i.revision(),i.view(),i.row())));
            setFocused(null);
            faults.open();
        }else faults.leave();
        fields();
    }
    private void top(int dest){
        records(false);
        if(page!=dest)view(dest);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){send(Op.CLOSE,0);}
    @Override public void tick(){
        ticks++;if(noticeTicks>0)noticeTicks--;
        if(history){if(ticks%20==0)faults.pulse();return;}
        if(page==2&&more){more=false;send(Op.NEXT,0);}
        if(ticks%10==0&&page!=2)send(Op.UPDATE,0);
        if(page==2&&language!=Language.getInstance())filter(0);
        for(var box:List.of(search,low,high,limit))if(box.isVisible())box.tick();
    }
    private void view(int dest){
        page=dest;from=0;confirm=edit=false;setFocused(null);fields();
    }
    private void picker(boolean bySlot){
        view(2);slots=bySlot;choices.clear();filtered.clear();more=false;
        search.setValue("");setFocused(search);search.setFocused(true);send(slots?Op.SLOTS:Op.RECIPES,0);
    }
    @Override public boolean keyPressed(int code,int scan,int mods){
        if(history&&code==256){if(!faults.back())records(false);return true;}
        if(code==256&&(page==2||edit)){view(0);return true;}
        return super.keyPressed(code,scan,mods);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(history&&x>=x0+9&&x<x0+301&&y>=y0+31&&y<y0+219){
            if(button==0)faults.click(x-x0-9,y-y0-31);
            return true;
        }
        if(page==2&&button==1&&x>=x0+8&&x<x0+248&&y>=y0+33&&y<y0+50){
            search.setValue("");return true;
        }
        if(super.mouseClicked(x,y,button))return true;
        if(button!=0)return false;
        for(var target:targets)if(x>=x0+target.x&&x<x0+target.x+target.w&&y>=y0+target.y&&y<y0+target.y+target.h){
            target.run.run();targets.clear();return true;
        }
        return false;
    }
    @Override public boolean mouseScrolled(double x,double y,double amount){
        if(history){faults.scroll(amount);return true;}
        if(edit)return false;
        from=Math.clamp(from-pageSize*(int)Math.signum(amount),0,max);return true;
    }
    private static String t(String id,Object... args){return Production.tr(id,args).getString();}
    private static String small(String value){
        if(value.length()<=6)return value;
        try{var n=new BigDecimal(value);int places=Math.min(6,(value.length()-1)/3);
            return n.movePointLeft(places*3).setScale(1,RoundingMode.DOWN).toPlainString()+" kMGTPE".charAt(places);
        }catch(NumberFormatException e){return value;}
    }
    private static String qty(CompoundTag row,String key){return small(Long.toString(row.getLong(key)));}
    private static String unit(AEKey key){return key instanceof AEFluidKey?" mB":"";}
    private String label(AEKey key){return key==null?"—":MaterialSearch.display(key).getString();}
    private static String component(String json){
        var c=Component.Serializer.fromJson(json);return c==null?"—":c.getString();
    }
    private boolean over(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void text(int x,int y,int w,String value,int color){
        if(font.width(value)>w){
            if(over(x,y,w,11))hint=value;
            value=font.plainSubstrByWidth(value,Math.max(1,w-font.width("…")))+"…";
        }
        g.drawString(font,value,x,y,color,false);
    }
    private void center(int x,int y,int w,String s,int color){text(x+Math.max(0,(w-font.width(s))/2),y,w,s,color);}
    private void sprite(int x,int y,int u,int v,int w,int h){
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(ATLAS,x,y,(float)u,(float)v,w,h,512,256);
    }
    private void well(int x,int y,int w,int h,int color){
        g.fill(x,y,x+w,y+h,0xfff4f4f7);g.fill(x,y,x+w-1,y+h-1,0xff878fa5);
        g.fill(x+1,y+1,x+w-1,y+h-1,color);
    }
    private void button(int x,int y,int width,String label,boolean on,boolean enabled,Runnable run){
        int v=2+20*(!enabled?3:over(x,y,width,18)?1:on?2:0);
        sprite(x,y,320,v,3,18);sprite(x+3,y,323,v,width-6,18);sprite(x+width-3,y,441,v,3,18);
        center(x+3,y+5,width-6,label,enabled?TEXT:DIM);
        if(enabled)targets.add(new Target(x,y,width,18,run));
    }
    private void btn(int x,int y,int w,String key,Runnable action){button(x,y,w,t(key),false,true,action);}
    private void icon(AEKey key,int x,int y){
        sprite(x,y,322,210,18,18);
        if(key!=null)appeng.api.client.AEKeyRendering.drawInGui(minecraft,g,x+1,y+1,key);
    }
    private void pages(int y,int count,int rows){
        pageSize=rows;max=Math.max(0,(count-1)/rows*rows);from=Math.clamp(from/rows*rows,0,max);
        button(205,y,18,"‹",false,from>0,()->from=Math.max(0,from-rows));
        center(224,y+5,58,count==0?"—":(from/rows+1)+" / "+(max/rows+1),DIM);
        button(283,y,18,"›",false,from<max,()->from=Math.min(max,from+rows));
    }
    @Override public void render(GuiGraphics gui,int x,int y,float partial){
        renderBackground(gui);g=gui;mx=x-x0;my=y-y0;hint="";targets.clear();
        gui.pose().pushPose();gui.pose().translate(x0,y0,0);
        gui.fill(0,0,W,H,0xff413f54);gui.fill(1,1,W-1,H-1,0xfff2f2f2);
        gui.fill(2,2,W-2,H-2,0xffcbccd4);gui.fill(1,H-3,W-1,H-1,0xff696d88);
        if(page==2)recipes();
        else if(hatch){if(edit)editor();else rules();}
        else {
            button(9,8,67,t("diagnose"),!history&&page==0,true,()->top(0));
            button(78,8,67,t("measure"),!history&&page==1,true,()->top(1));
            button(147,8,67,FaultView.text("tab"),history,true,()->records(!history));
            text(219,13,82,history?faults.address():data.getString("address"),DIM);
            if(history){
                var tips=faults.draw(gui,9,31,mx,my);
                if(!tips.isEmpty())hint=String.join("\n",tips.stream().map(Component::getString).toList());
            }else if(page==1)report();else diagnosis();
        }
        if(!history&&noticeTicks>0&&!notice.isEmpty()&&page!=2){
            if(edit){well(9,176,292,19,0xffe6e9f4);center(14,182,282,t(notice),RED);}
            else if(!hatch){well(216,7,86,20,0xffe6e9f4);center(219,13,80,t(notice),TEAL);}
            else {well(149,7,153,20,0xffe6e9f4);center(152,13,147,t(notice),TEAL);}
        }
        gui.pose().popPose();super.render(gui,x,y,partial);
        if(!hint.isEmpty()){
            var lines=hint.lines().flatMap(line->font.split(Component.literal(line),Math.min(224,width-24)).stream()).toList();
            gui.renderTooltip(font,lines,(w,h,px,py,tw,th)->{
                int left=px+12+tw<=w-7?px+12:px-12-tw;
                int top=py+14+th<=h-7?py+14:py-14-th;
                return new org.joml.Vector2i(Math.clamp(left,7,Math.max(7,w-tw-7)),Math.clamp(top,7,Math.max(7,h-th-7)));
            },x,y);
        }
    }
    private void recipes(){
        text(10,13,186,t(slots?"patterns":"recipes")+"  "+filtered.size()+(more?"…":""),TEXT);
        btn(199,8,102,"back",()->view(0));
        well(9,32,238,18,0xff656780);sprite(11,35,371,146,12,12);
        if(query.isEmpty()&&!search.isFocused())text(25,37,215,t("search"),0xffe4e5eb);
        btn(250,32,51,"clear",()->search.setValue(""));
        pages(201,filtered.size(),6);
        for(int i=0;i<6&&from+i<filtered.size();i++){
            int id=filtered.get(from+i),y=54+24*i;
            var row=choices.get(id);var key=row.contains("key")?AEKey.fromTagGeneric(row.getCompound("key")):null;
            well(9,y,292,24,over(9,y,292,24)?BLUE:BASE);icon(key,12,y+3);
            String top=key==null?row.getString("id"):label(key)+" ×"+qty(row,"amount")+unit(key)+(row.getBoolean("chance")?" · "+t("chance"):"");
            String tail=(slots?row.getString("slot")+" · ":"")+row.getString("type")+" · "+row.getString("id");
            text(34,y+3,202,top,TEXT);text(238,y+3,60,qty(row,"eu")+" EU/t",TEAL);
            text(34,y+13,263,tail,DIM);
            if(over(9,y,292,24))hint=top+"\n"+tail+"\n"+row.getLong("eu")+" EU/t";
            targets.add(new Target(9,y,292,24,()->{send(Op.CHOOSE,id);view(0);}));
        }
        if(filtered.isEmpty())center(10,112,290,t(more?"loading":"empty"),DIM);
        text(10,206,190,t(hatch?"choose.rule":"choose.check"),DIM);
    }
    private void rules(){
        text(10,12,187,t("hatch"),TEXT);text(200,12,101,t("status."+data.getString("state")),TEAL);
        btn(9,28,86,"add",()->picker(false));btn(97,28,96,"patterns",()->picker(true));
        var list=data.getList("rules",10);
        pages(28,list.size(),5);
        for(int i=0;i<5&&from+i<list.size();i++){
            int id=from+i,y=50+i*29;var row=list.getCompound(id);
            var key=AEKey.fromTagGeneric(row.getCompound("target"));
            well(9,y,292,29,over(9,y,292,29)||id==selected?BLUE:BASE);icon(key,13,y+5);
            String state=t("status."+row.getString("status"));
            text(35,y+4,131,"P"+row.getInt("priority")+" "+label(key)+(row.getBoolean("conflict")?" !":""),TEXT);
            text(169,y+4,73,state,row.getBoolean("enabled")?TEAL:DIM);
            text(35,y+16,207,t("stock",qty(row,"stored"),qty(row,"low"),qty(row,"high"))+unit(key),DIM);
            button(246,y+5,51,t(row.getBoolean("enabled")?"disable":"enable"),row.getBoolean("enabled"),true,()->send(Op.TOGGLE,id));
            targets.add(new Target(9,y,235,29,()->edit(id)));
            if(over(9,y,235,29))hint=detail(row);
        }
        if(list.isEmpty())center(12,110,286,t("newrule"),DIM);
        text(11,204,288,t("rulehelp"),DIM);
    }
    private String detail(CompoundTag row){
        var key=AEKey.fromTagGeneric(row.getCompound("target"));
        return label(key)+unit(key)+" · "+row.getString("recipe")+"\n"+row.getString("type")+
                (row.getInt("slot")>=0?" #"+(row.getInt("slot")+1):"")+"\n"+
                t("stock",row.getLong("stored"),row.getLong("low"),row.getLong("high"))+"\n"+
                t("counts",row.getLong("planned"),row.getLong("working"),row.getLong("pending"))+"\n"+
                t("status."+row.getString("status"))+
                (row.getString("detail").isEmpty()?"":" · "+Component.translatable(row.getString("detail")).getString())+
                (row.getBoolean("conflict")?"\n"+t("merged",row.getLong("mergedLow"),row.getLong("mergedHigh")):"")+
                (row.getBoolean("chance")?"\n"+t("risk"):"");
    }
    private void edit(int id){
        noticeTicks=0;selected=id;var row=data.getList("rules",10).getCompound(id);
        low.setValue(Long.toString(row.getLong("low")));high.setValue(Long.toString(row.getLong("high")));
        limit.setValue(Long.toString(row.getLong("limit")));priority=row.getInt("priority");
        edit=true;confirm=false;fields();
    }
    private void editor(){
        var row=data.getList("rules",10).getCompound(selected);
        var key=AEKey.fromTagGeneric(row.getCompound("target"));
        icon(key,10,8);text(33,13,188,label(key)+unit(key),TEAL);
        btn(239,8,61,"back",()->view(0));
        text(11,33,287,row.getString("recipe"),TEXT);
        text(11,47,287,t("stock",row.getLong("stored"),row.getLong("low"),row.getLong("high")),TEXT);
        text(11,61,287,t("counts",row.getLong("planned"),row.getLong("working"),row.getLong("pending")),DIM);
        if(over(9,7,221,66))hint=detail(row);
        for(int i=0;i<3;i++){
            text(12+i*97,86,94,t(i==0?"low":i==1?"high":"limit"),DIM);
            well(11+i*97,99,94,19,0xff656780);
        }
        button(11,124,59,"P"+priority,false,true,()->priority=(priority+1)%4);
        btn(73,124,73,"save",()->send(Op.SAVE,selected));btn(149,124,74,"copy",()->send(Op.COPY,selected));
        btn(226,124,72,confirm?"confirm":"delete",()->{
            if(confirm){send(Op.DELETE,selected);view(0);}else confirm=true;
        });
        var warning=confirm?t("delete.warn"):row.getBoolean("chance")?t("risk"):t("threshold");
        text(11,152,286,warning,AMBER);
        if(row.getBoolean("conflict"))text(11,167,286,t("merged",row.getLong("mergedLow"),row.getLong("mergedHigh")),RED);
        text(11,185,286,t("status."+row.getString("status")),TEAL);
        text(11,201,286,row.getString("detail").isEmpty()?t("priority"):Component.translatable(row.getString("detail")).getString(),DIM);
    }
    private void diagnosis(){
        var check=data.getCompound("check");
        String source=t("source."+check.getString("source"))+"  "+check.getString("slot")+" "+check.getString("recipe");
        text(11,33,288,source,TEAL);
        btn(9,48,72,"current",()->send(Op.CURRENT,0));btn(83,48,66,"recipes",()->picker(false));
        btn(151,48,75,"patterns",()->picker(true));
        button(228,48,73,t(expanded?"failure":"expand"),expanded,true,()->{expanded=!expanded;from=0;});
        var rows=check.getList("lines",10).stream().map(CompoundTag.class::cast).filter(n->expanded||n.getInt("result")<=1).toList();
        pages(201,rows.size(),5);
        for(int i=0;i<5&&i+from<rows.size();i++){
            var row=rows.get(i+from);int y=71+i*25,grade=row.getInt("result");
            String name=t("check."+row.getString("name")),value=component(row.getString("value")),need=component(row.getString("need"));
            String verdict=t("grade."+grade),where=t("where."+row.getString("where"));
            well(9,y,292,25,over(9,y,292,25)?BLUE:BASE);
            text(13,y+3,68,name,TEXT);text(83,y+3,154,value+" / "+need,TEXT);
            text(239,y+3,59,verdict,grade==0?RED:grade==1?AMBER:grade==2?GREEN:TEAL);
            text(13,y+14,284,where,DIM);
            if(over(9,y,292,25))hint=String.join("\n",name+" · "+verdict,t("value",value),t("need",need),where);
        }
        if(rows.isEmpty())center(12,114,286,t("clearchecks"),GREEN);
        text(11,206,190,t("legend"),DIM);
    }
    private static String ratio(String n,int ticks){
        return ticks==0||n.isBlank()?"—":new BigDecimal(n).divide(BigDecimal.valueOf(ticks),2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private static String rate(String n,int ticks){
        return ticks==0?"—":ratio(new BigInteger(n).multiply(BigInteger.valueOf(20)).toString(),ticks);
    }
    private void report(){
        boolean live=data.contains("sample"),last=data.contains("last");
        button(9,31,79,t(live?"stop":"start"),live,true,()->{send(live?Op.STOP:Op.START,0);old=false;from=0;});
        btn(90,31,62,"again",()->{send(Op.RESET,0);old=false;from=0;});
        button(154,31,74,t(old?"now":"last"),old,last,()->{old=!old;from=0;});
        var r=data.getCompound(live&&!old?"sample":"last");int n=r.getInt("ticks");
        text(232,36,67,n+" / 1200",TEAL);
        if(r.isEmpty()){center(12,111,285,t("starthelp"),DIM);return;}
        int busy=r.getInt("ticks.working");
        text(11,55,286,t("summary",t("status."+r.getString("state")),String.format(Locale.ROOT,"%.2f",r.getLong("millis")*.001),
                r.getInt("batches"),n==0?"—":ratio(String.valueOf(100*busy),n)+"%"),TEAL);
        if(over(10,52,289,12))hint=r.getString("address")+"\n"+t("cross",r.getInt("crossing"),r.getInt("unfinished"));
        String eu=r.getString("eu");
        text(11,68,286,r.getBoolean("unknownEU")?t("unknown.eu"):t("energy",eu,ratio(eu,n)),TEXT);
        text(11,81,286,r.getBoolean("unknownCapacity")?t("unknown.parallel"):t("capacity",ratio(r.getString("parallel"),n),
                ratio(r.getString("maxParallel"),n),ratio(r.getString("threads"),n),ratio(r.getString("maxThreads"),n)),TEXT);
        StringJoiner times=new StringJoiner(" · ");
        for(var key:TIMES)if(r.getInt("ticks."+key)>0)times.add(t("status."+key)+" "+r.getInt("ticks."+key)+"t");
        text(11,94,286,n==0?t("zero"):times.toString(),DIM);
        var items=r.getList("items",10);
        pages(201,items.size(),3);
        for(int i=0;i<3&&from+i<items.size();i++){
            int y=108+i*29;var row=items.getCompound(from+i);var key=AEKey.fromTagGeneric(row.getCompound("key"));
            well(9,y,292,29,over(9,y,292,29)?BLUE:BASE);icon(key,12,y+5);
            text(34,y+4,119,label(key)+unit(key),TEXT);
            text(155,y+4,142,t("rates",r.getBoolean("unknownInput")?"?":rate(row.getString("used"),n),
                    r.getBoolean("unknownOutput")?"?":rate(row.getString("done"),n)),TEAL);
            var lines=new ArrayList<String>();lines.add(label(key)+unit(key));
            StringJoiner mini=new StringJoiner("  ");
            for(var stat:List.of("used","done","out","me","held","old")){
                String count=row.getString(stat);
                boolean unknown=stat.equals("me")&&r.getBoolean("unknownME")||stat.equals("used")&&r.getBoolean("unknownInput")||
                        !stat.equals("used")&&r.getBoolean("unknownOutput");
                mini.add(t("col."+stat)+(unknown?"?":small(count)));
                lines.add(t("detail."+stat)+"  "+(unknown?t("grade.1"):count+" · "+rate(count,n)+"/s"));
            }
            text(34,y+16,263,mini.toString(),DIM);
            if(over(9,y,292,29))hint=String.join("\n",lines);
        }
        text(11,206,190,t(r.getBoolean("unknownInput")||r.getBoolean("unknownOutput")?"unknown.io":r.getBoolean("unknownME")?"unknown.me":"timebase"),DIM);
    }
}
