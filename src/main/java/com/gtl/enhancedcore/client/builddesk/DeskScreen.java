package com.gtl.enhancedcore.client.builddesk;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gtl.enhancedcore.common.builddesk.BuildChannel;
import com.gtl.enhancedcore.common.builddesk.BuildDesk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;
import static com.gtl.enhancedcore.common.gui.GuiStyle.*;

/** GT pages and an AE supply sheet. The same hit rectangles are used for rendering and input. */
public final class DeskScreen extends Screen {
    private static final ResourceLocation AE=new ResourceLocation("ae2","textures/guis/background.png");
    private static final int BLUE=0xff175674, SELECT=0xffbddbec, HOVER=0xffd7edfa;
    private static final int[] STATE={0xff646c74,0xff99cad5,0xffdfac6d,0xff66c68a,0xffda6d69};
    private static final String[] FACE={"→","←","⊙","⊗","↓","↑"};
    private record Hit(int x,int y,int w,int h,int action) {
        boolean contains(double mx,double my) { return mx>=x && mx<x+w && my>=y && my<y+h; }
    }
    private record Row(CompoundTag tag,String name,String detail,ItemStack icon) {}
    private final CompoundTag data;
    private static long dismissed;
    private final long token;
    private final List<Hit> hits=new ArrayList<>();
    private final List<Row> rows=new ArrayList<>();
    private final boolean ae, terminal;
    private int left,top,w,h,mx,my,offset,visible,total,zoom,panX,panY;
    private boolean pending, wide;
    private String query="", tip="";
    private EditBox input;

    public static void accept(CompoundTag data) {
        var mc=Minecraft.getInstance();
        if (data.contains("session") && data.getLong("session")==dismissed) return;
        boolean pick=data.contains("pick");
        BuildDesk.clientSelection(pick);
        if (data.isEmpty() || pick) {
            if (mc.screen instanceof DeskScreen) mc.setScreen(null);
            if (pick && mc.player!=null) mc.player.displayClientMessage(tr(data.getString("pick")),true);
        } else {
            var next=new DeskScreen(data);
            if (mc.screen instanceof DeskScreen old && old.data.getString("title").equals(data.getString("title"))) {
                next.query=old.query;
                if (old.data.getString("group").equals(data.getString("group")) && old.rows.size()==next.rows.size()) next.offset=old.offset;
                if (old.data.contains("map") && data.contains("map")) {
                    next.zoom=old.zoom; next.panX=old.panX; next.panY=old.panY;
                }
            }
            mc.setScreen(next);
        }
    }

    private DeskScreen(CompoundTag data) {
        super(tr(data.getString("title")));
        this.data=data; token=data.getLong("token"); ae=data.getBoolean("ae");
        terminal=Set.of("hatches","copy").contains(data.getString("title"));
        for (var value:data.getList("rows",10)) {
            var t=(CompoundTag)value;
            rows.add(new Row(t,text(t,"name"),text(t,"detail"),icon(t)));
        }
    }
    private static String text(CompoundTag t,String key) {
        if (!t.contains(key)) return "";
        var c=Component.Serializer.fromJson(t.getString(key));
        return c==null?"":c.getString();
    }
    private static ItemStack icon(CompoundTag t) {
        var id=ResourceLocation.tryParse(t.getString("item"));
        var item=id==null?null:ForgeRegistries.ITEMS.getValue(id);
        return item==null?ItemStack.EMPTY:new ItemStack(item);
    }

    @Override protected void init() {
        wide=width>=574 && data.contains("filters");
        w=Math.min(wide?820:486,width-12); h=Math.min(wide?424:314,height-12);
        if (terminal && !wide && !data.contains("map") && !data.getBoolean("search") && !data.contains("input")) {
            int rowsHeight = Math.max(2,rows.size())*24;
            int tabsHeight = data.getList("tabs",10).isEmpty()?0:20;
            h = Math.min(h,88+tabsHeight+rowsHeight);
            w = Math.min(w,392);
        }
        left=(width-w)/2; top=(height-h)/2;
        boolean search=data.getBoolean("search");
        if (search || data.contains("input")) {
            var hint=tr(search?"search":"name");
            int pad=wide?102:data.contains("group")?88:12;
            input=new EditBox(font,left+pad+3,top+40+(data.getList("tabs",10).isEmpty()?0:20),
                    w-pad-18-(wide?previewWidth():0),12,hint);
            input.setMaxLength(32); input.setBordered(false);
            input.setTextColor(LIGHT_TEXT);
            input.setValue(search?query:data.getString("input"));
            input.setResponder(v->{ if (search) { query=v; offset=0; } });
            addRenderableWidget(input);
        }
    }

    private int previewWidth() { return Math.min(275,w/3); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        dismissed=data.getLong("session");
        BuildChannel.click(dismissed,-1,"");
        super.onClose();
    }
    @Override public void tick() { if (input!=null) input.tick(); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==0) for (var hit:hits) if (hit.contains(x,y)) {
            if (hit.action == -2) offset=Math.max(0,offset-visible);
            else if (hit.action == -3) offset=Math.min(Math.max(0,total-visible),offset+visible);
            else if (hit.action == -4) onClose();
            else if (hit.action>=0 && !pending) {
                pending=true;
                BuildChannel.click(token,hit.action,input==null?"":input.getValue());
            }
            return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double dy) {
        if (data.contains("map")) zoom=Math.max(0,Math.min(20,zoom+(int)Math.signum(dy)*2));
        else offset=Math.max(0,Math.min(total-visible,offset-(int)Math.signum(dy)));
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (data.contains("map") && button==1) { panX+=(int)dx; panY+=(int)dy; return true; }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    private boolean hover(int x,int y,int width,int height) { return mx>=x && mx<x+width && my>=y && my<y+height; }
    private void label(GuiGraphics g,String str,int x,int y,int width,int color,boolean centered) {
        if (font.width(str)>width) {
            if (hover(x,y,width,10)) tip=str;
            str=font.plainSubstrByWidth(str,Math.max(0,width-font.width("…")))+"…";
        }
        g.drawString(font,str,x+(centered?Math.max(0,(width-font.width(str))/2):0),y,color,false);
    }
    private void button(GuiGraphics g,int x,int y,int width,int height,String name,int act,boolean selected) {
        boolean hot=hover(x,y,width,height) && act!=-1;
        if (terminal) {
            int edge=hot?0xff72e7d7:selected && act!=-1?0xff419a98:0xff475f78;
            int base=act==-1 ? 0xff223040 : selected ? hot?0xff247f80:0xff155760 : hot?0xff3a5269:0xff2b4056;
            g.fill(x+1,y,x+width-1,y+height,edge);
            g.fill(x,y+1,x+width,y+height-1,edge);
            g.fill(x+1,y+1,x+width-1,y+height-1,base);
            label(g,name,x+2,y+(height-8)/2,width-4,act==-1?0xff93a3af:selected?0xfff7ffff:0xffd9e6f2,true);
            hits.add(new Hit(x,y,width,height,act));
            return;
        }
        if (!ae) GuiTextures.BUTTON.draw(g,mx,my,x,y,width,height);
        else {
            g.fill(x,y,x+width,y+height,0xff52525a); g.fill(x,y,x+width-1,y+height-1,0xfffafafa);
            g.fill(x+1,y+1,x+width-1,y+height-1,0xffc6c6c6);
        }
        if (hot || selected) g.fill(x+1,y+1,x+width-1,y+height-1,hot?HOVER:SELECT);
        if (selected) g.fill(x+1,y+height-2,x+width-1,y+height-1,BLUE);
        label(g,name,x+(width<16?0:3),y+(height-8)/2,width-(width<16?0:6),act==-1?0xff777777:selected?BLUE:LIGHT_TEXT,true);
        hits.add(new Hit(x,y,width,height,act));
    }

    private void bar(GuiGraphics g,ListTag list,int y) {
        for (int i=0;i<list.size();i++) {
            var entry=list.getCompound(i);
            int a=(w-16)*i/list.size(), b=(w-16)*(i+1)/list.size();
            String name=entry.getString("key");
            button(g,left+8+a,y,b-a-1,18,tr(name).getString(),entry.getInt("act"),entry.getBoolean("selected"));
        }
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        mx=mouseX; my=mouseY; hits.clear(); tip="";
        renderBackground(g);
        if (ae) g.blitNineSliced(AE,left,top,w,h,4,256,256,0,0);
        else if (!terminal) GuiTextures.BACKGROUND.draw(g,mx,my,left,top,w,h);
        int x=left+9;
        if (terminal) {
            g.fill(left+2,top,left+w-2,top+h,0xff0a141d);
            g.fill(left,top+2,left+w,top+h-2,0xff0a141d);
            g.fill(left+1,top+2,left+w-1,top+h-2,0xff455d73);
            g.fill(left+2,top+3,left+w-2,top+h-3,0xff1a2736);
            g.fill(left+4,top+4,left+w-4,top+33,0xff263b54);
            g.fill(left+4,top+4,left+6,top+33,0xff88ede0);
        }
        label(g,title.getString(),x,top+9,terminal?w-138:w-64,terminal?0xff88ede0:BLUE,false);
        button(g,left+w-24,top+6,16,15,"×",-4,false);
        label(g,text(data,"sub"),x,top+23,w-18,terminal?0xfff7ffff:LIGHT_SECONDARY,false);
        int y=top+35;
        var tabs=data.getList("tabs",10);
        if (!tabs.isEmpty()) { bar(g,tabs,y); y+=20; }
        if (input!=null) {
            if (!wide && data.contains("group")) label(g,tr(query.isBlank()?data.getString("group"):"all_categories").getString(),x,y+5,76,terminal?0xff88ede0:BLUE,true);
            g.fill(input.getX()-4,y+1,input.getX()+input.getWidth()+4,y+17,0xff656565);
            g.fill(input.getX()-3,y+2,input.getX()+input.getWidth()+3,y+16,0xfff2f2f2);
            if (input.getValue().isEmpty() && !input.isFocused())
                label(g,tr(data.getBoolean("search")?"search":"name").getString(),input.getX(),y+5,
                        input.getWidth(),LIGHT_SECONDARY,false);
            y+=19;
        }
        int end=top+h-51;
        g.fill(x-1,y,left+w-8,end,terminal?0xff14202e:0xff606972);
        if (wide) {
            g.fill(x,top+55,x+87,end,terminal?0xff1a2736:0xffdfe3e6);
            int fy=top+57;
            for (var value:data.getList("filters",10)) {
                var f=(CompoundTag)value;
                button(g,x+2,fy,83,20,tr(f.getString("key")).getString(),f.getInt("act"),f.getBoolean("selected"));
                fy+=22;
            }
            int pane=previewWidth(), px=left+w-9-pane;
            list(g,x+89,y+1,w-18-pane-92,end-y-2);
            map(g,px,top+56,pane,end-top-77,true);
            button(g,px,end-20,pane/2-1,19,tr("lower").getString(),data.getInt("down"),false);
            button(g,px+pane/2,end-20,pane-pane/2,19,tr("higher").getString(),data.getInt("up"),false);
        } else if (data.contains("map")) map(g,x,y+1,w-18,end-y-2,false);
        else list(g,x,y+1,w-18,end-y-2);
        String note=text(data,"note");
        var lines=font.split(Component.literal(note),w-19);
        for (int i=0;i<Math.min(2,lines.size());i++) g.drawString(font,lines.get(i),x,end+3+i*10,terminal?0xffffd196:LIGHT_WARNING,false);
        if (hover(x,end+1,w-18,21)) tip=note;
        bar(g,data.getList("buttons",10),top+h-26);
        super.render(g,mx,my,delta);
        if (!tip.isEmpty()) g.renderTooltip(font,font.split(Component.literal(tip),Math.min(width-34,285)),mx,my);
    }

    private void list(GuiGraphics g,int x,int y,int width,int height) {
        String needle=data.getBoolean("search")?query.toLowerCase(Locale.ROOT).strip():"";
        List<Row> shown=rows.stream().filter(row->needle.isEmpty()?
                !data.contains("group") || row.tag.getString("category").equals(data.getString("group")):
                (row.name+" "+row.tag.getString("item")).toLowerCase(Locale.ROOT).contains(needle)).toList();
        total=shown.size();
        visible=Math.max(1,height/24); offset=Math.max(0,Math.min(total-visible,offset));
        boolean overflow=total>visible;
        int rw=width-(overflow?15:0);
        g.fill(x,y,x+width,y+height,terminal?0xff202e3e:0xffb2babe);
        if (shown.isEmpty()) label(g,tr("empty").getString(),x,y+height/2-4,width,terminal?0xffa8bfd2:LIGHT_SECONDARY,true);
        for (int i=0;i<visible && i+offset<total;i++) {
            Row row=shown.get(i+offset); var tag=row.tag;
            int top=y+i*24;
            boolean hot=hover(x,top,rw,23) && (!terminal || tag.getInt("act")>=0);
            int paper=terminal ? (i%2==0?0xff25374b:0xff213143) : (i%2==0?0xffeeeeee:0xffdfe3e6);
            g.fill(x,top,x+rw,top+23,hot?(terminal?0xff37566b:HOVER):tag.getBoolean("selected")?(terminal?0xff224c57:SELECT):paper);
            if (terminal && tag.contains("bill")) {
                int stripe=switch(tag.getString("bill")) {
                    case "missing" -> 0xffb45230;
                    case "take" -> 0xff168385;
                    default -> 0xff8597ac;
                };
                g.fill(x,top,x+2,top+23,stripe);
            }
            int start=x+5;
            if (tag.getBoolean("selected")) g.fill(x,top,x+2,top+23,terminal?0xff72e7d7:BLUE);
            if (!row.icon.isEmpty()) {
                if (ae) {
                    g.fill(x+4,top+2,x+22,top+20,0xff8b8b8b);
                    g.fill(x+4,top+19,x+22,top+20,0xffffffff);
                } else if (terminal) g.fill(x+4,top+2,x+22,top+20,0xff142434);
                else GuiTextures.SLOT.draw(g,mx,my,x+4,top+2,18,18);
                g.renderItem(row.icon,x+5,top+3);
                start=x+26;
            }
            boolean adjust=tag.contains("minus");
            int content=rw-(adjust?41:0);
            if (adjust) {
                button(g,x+rw-40,top+3,18,17,"−",tag.getInt("minus"),false);
                button(g,x+rw-20,top+3,18,17,"+",tag.getInt("plus"),false);
            }
            label(g,row.name,start,top+2,x+content-start-3,terminal?0xfff1f6ff:LIGHT_TEXT,false);
            label(g,row.detail,start,top+13,x+content-start-3,terminal?0xffaed5e6:BLUE,false);
            if (hot && mx<x+content && (font.width(row.name)>x+content-start-3 || font.width(row.detail)>x+content-start-3
                    || mx<start || hasShiftDown())) tip=row.name+"\n"+row.detail;
            hits.add(new Hit(x,top,content,23,tag.getInt("act")));
        }
        if (overflow) {
            int rx=x+width-14;
            button(g,rx,y,14,15,"↑",-2,false); button(g,rx,y+height-15,14,15,"↓",-3,false);
            int track=height-32,thumb=Math.max(5,track*visible/total);
            GuiTextures.BUTTON.draw(g,mx,my,rx+2,y+16+(track-thumb)*offset/(total-visible),10,thumb);
            label(g,(offset+1)+"–"+Math.min(offset+visible,total)+" / "+total,left+w-127,top+9,99,terminal?0xffa8bfd2:LIGHT_SECONDARY,true);
        }
    }

    private void map(GuiGraphics g,int x,int y,int width,int height,boolean preview) {
        var points=data.getList(preview?"preview":"map",10);
        int minX=0,maxX=0,minZ=0,maxZ=0;
        for (var value:points) {
            var p=(CompoundTag)value;
            minX=Math.min(minX,p.getInt("x")); maxX=Math.max(maxX,p.getInt("x"));
            minZ=Math.min(minZ,p.getInt("z")); maxZ=Math.max(maxZ,p.getInt("z"));
        }
        int layer=data.getInt("layer");
        g.fill(x,y,x+width,y+height,0xff333e49);
        label(g,tr(preview?"preview_layer":"legend",layer,FACE[data.getInt("front")]).getString(),x+3,y+3,width-6,0xffd4eeff,false);
        int scale=Math.max(4,Math.min(20,Math.min((width-6)/(maxX-minX+1),(height-17)/(maxZ-minZ+1))))+zoom;
        int centerX=x+width/2-(maxX+minX+1)*scale/2+panX;
        int centerZ=y+7+height/2-(maxZ+minZ+1)*scale/2+panY;
        g.enableScissor(x,y+14,x+width,y+height);
        if (layer==0) {
            g.fill(centerX,centerZ,centerX+scale-1,centerZ+scale-1,0xffecdf95);
            if (scale>=10) label(g,FACE[data.getInt("front")],centerX,centerZ+scale/2-4,scale,BLUE,true);
        }
        for (var value:points) {
            var p=(CompoundTag)value;
            int a=centerX+scale*p.getInt("x"),b=centerZ+scale*p.getInt("z");
            if (a+scale<x || b+scale<y+14 || a>=x+width || b>=y+height) continue;
            int state=p.getInt("state");
            if (p.getBoolean("selected") || p.getBoolean("focus")) g.fill(a-1,b-1,a+scale,b+scale,p.getBoolean("focus")?0xffffffff:0xffeaff73);
            g.fill(a+1,b+1,a+scale-1,b+scale-1,STATE[state]);
            if (scale>=12) label(g,p.getBoolean("lock")?"◆":FACE[p.getInt("face")],a,b+scale/2-4,scale,LIGHT_TEXT,true);
            if (hover(a,b,scale,scale) && my>=y+14 && my<y+height) {
                var item=icon(p);
                tip=tr("site"+state).getString()+"  "+p.getInt("x")+", "+layer+", "+p.getInt("z")+"  "+FACE[p.getInt("face")]
                        +(item.isEmpty()?"":"\n"+item.getHoverName().getString());
            }
            int l=Math.max(x,a),t=Math.max(y+14,b);
            hits.add(new Hit(l,t,Math.min(x+width,a+scale)-l,Math.min(y+height,b+scale)-t,p.getInt("act")));
        }
        g.disableScissor();
    }
}
