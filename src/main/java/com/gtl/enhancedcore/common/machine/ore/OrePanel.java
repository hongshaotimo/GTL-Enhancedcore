package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.gui.fancy.FancyMachineUIWidget;
import com.gtladd.gtladditions.api.machine.gui.StructureTierPage;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A compact terminal with the native ADD tier page as the last tab. List slots never expose AE storage. */
public final class OrePanel extends WidgetGroup {
    static final int WIDTH=310,HEIGHT=228;
    static final int SELECT=1,INTAKE=2,RUN=3,MODE=4,CIRCUIT=5,PRIORITY=6,KEEP=7,TAKE=8,
            BIND=9,UNLINK=10,GLOBAL=11,GLOBAL_CIRCUIT=12,WIRE=13,BOOST=14,DEMAND=15,TARGET=16,
            DELETE=17,APPLY=18,UPGRADE=19,ROUTE=20,FILTER_MODE=21,FILTER_ITEM=22,FILTER_CLEAR=23;
    static final int PACKET=341,ACTION=342;
    final OreCenterMachine machine;
    final Player player;
    final TextFieldWidget search,entry,second;
    final Widget upgrades;
    String query="",filterQuery="",amount="64",high="10000";
    int page,scroll,selected=-1,routeIndex,scrollLimit;
    boolean byName,invert,onlyStocked,dragging,filterOnly,filterOpen,blacklistMode;
    final List<AEItemKey> filterDirectory=new ArrayList<>();
    final Map<ResourceLocation,Integer> filterIndex=new HashMap<>();
    final Set<ResourceLocation> listed=new HashSet<>();
    private OreCatalog filterCatalog;
    private long sentFilterRevision=Long.MIN_VALUE;
    private int filterSent;
    int filterTotal, filterRevision;
    int cachedFilterSize=-1,cachedFilterRevision=-1;
    String cachedFilterQuery="";
    boolean cachedFilterOnly;
    final List<Integer> filteredRows=new ArrayList<>();
    final List<AEItemKey> directory=new ArrayList<>();
    final Map<AEItemKey,Integer> index=new HashMap<>();
    final List<AEKey> targets=new ArrayList<>(),products=new ArrayList<>();
    record Row(int id,AEItemKey key,long count,boolean infinite,String state,long in,long out){}
    record Goal(AEKey key,long low,long high,long now,boolean active){}
    record Result(AEKey key,long amount,double chance){}
    record Formula(int circuit,long energy,List<Result> out,String fluid){}
    final List<Row> rows=new ArrayList<>();
    final List<Goal> goals=new ArrayList<>();
    final List<Formula> routes=new ArrayList<>();
    final long[] input=new long[60],output=new long[60];
    int stage,threads,cap,batchTime,working,stable,mode,circuit,priority,global,globalCircuit,remaining,length;
    boolean collecting,processing,wireless,boost,tuned,demand,editing;
    long keep,parallel,eu,rateIn,rateUsed;
    String anchor="",state="";
    int goalIndex,chosenProduct=-1;
    private int sent,delay;
    private long actionTime; private int calls;
    static ModularUI open(OreCenterMachine m,Player p){
        return new ModularUI(WIDTH,HEIGHT,m,p).widget(new OrePanel(m,p));
    }
    OrePanel(OreCenterMachine m,Player p){
        super(0,0,WIDTH,HEIGHT);machine=m;player=p;
        search=new TextFieldWidget(115,8,78,14,()->page==5?filterQuery:query,s->{
            if(page==5)filterQuery=s;else query=s;scroll=0;
        }).setMaxStringLength(48);
        entry=new TextFieldWidget(31,201,55,15,()->amount,s->amount=s).setMaxStringLength(20);
        second=new TextFieldWidget(177,133,119,15,()->high,s->high=s).setMaxStringLength(20);
        for(var f:List.of(search,entry,second)){
            f.setBordered(false).setTextColor(0xffffffff);
            f.setClientSideWidget();
            addWidget(f);
        }
        upgrades=new StructureTierPage(m).createMainPage(new FancyMachineUIWidget(m,WIDTH,HEIGHT));
        upgrades.setSelfPosition((WIDTH+21-upgrades.getSizeWidth())/2,Math.max(23,(HEIGHT+24-upgrades.getSizeHeight())/2));
        addWidget(upgrades);
        showPage(0);
    }
    void showPage(int p){
        page=p;scroll=0;dragging=false;
        search.setSelfPosition(p==5?124:115,p==5?36:8);
        search.setCurrentString(p==5?filterQuery:query);
        search.setActive(p==0||p==5).setVisible(p==0||p==5);
        entry.setSelfPosition(p==2?177:31,p==2?103:201);
        entry.setSizeWidth(p==2?119:55);
        boolean edit=p==2||p==0&&selected>=0;
        entry.setActive(edit).setVisible(edit);
        second.setActive(p==2).setVisible(p==2);
        upgrades.setActive(p==4).setVisible(p==4);
    }
    private void extra(FriendlyByteBuf b,int id,OreBook.Stock s,AEItemKey key,OreCatalog catalog){
        b.writeVarInt(id);b.writeLong(s.reserve);b.writeInt(s.policy);b.writeVarInt(s.circuit);b.writeVarInt(s.priority);
        var formulas=catalog.forKey(key);
        b.writeVarInt(formulas.size());
        products.clear();
        for(var r:formulas){
            b.writeVarInt(r.circuit());b.writeVarLong(r.energy());
            b.writeVarInt(r.outputs().size());
            for(var o:r.outputs()){
                AEKey.writeKey(b,o.key());b.writeVarLong(o.amount());b.writeDouble(o.probability(machine.effectiveTier(),r.recipe()));
                products.add(o.key());
            }
            StringJoiner names=new StringJoiner(" + ");
            r.fluids().forEach((k,n)->names.add(k.getId().getPath()+" "+n+" mB"));
            b.writeUtf(names.toString());
        }
    }
    private void snapshot(FriendlyByteBuf b){
        var a=machine.book;
        var l=machine.limits();stage=machine.liveStage();
        b.writeVarInt(stage);b.writeVarInt(l.parallel());b.writeVarInt(l.threads());b.writeVarInt(l.time());
        b.writeVarInt(a.running);b.writeVarLong(a.parallel);b.writeVarLong(a.lastEU);
        b.writeVarLong(a.rateIn);b.writeVarLong(a.rateUsed);b.writeVarInt(a.remaining);b.writeVarInt(a.length);
        b.writeBoolean(a.collecting);b.writeBoolean(a.process);b.writeBoolean(a.wireless);b.writeBoolean(a.boost);
        b.writeBoolean(machine.tuned());b.writeBoolean(a.demand);b.writeVarInt(a.policy);b.writeVarInt(a.circuit);
        b.writeUtf(machine.link.pos==null?"":machine.link.pos.toShortString());b.writeUtf(a.status);
        var catalog=OreCatalog.get((net.minecraft.server.level.ServerLevel)machine.getLevel());
        for(var k:a.stock.keySet())if(!index.containsKey(k)){index.put(k,directory.size());directory.add(k);}
        int last=Math.min(sent+160,directory.size());
        b.writeVarInt(last-sent);
        while(sent<last)AEKey.writeKey(b,directory.get(sent++));
        // Stable per-menu ids. Send quantities only for rows that changed since the last snapshot.
        for(int i=0;i<sent;i++){
            var k=directory.get(i);
            var s=a.stock.get(k);
            var blocked=a.filter.blocks(k);
            var change=new Row(i,k,s.amount,s.infinite&&!blocked,blocked&&s.amount==0?"blacklisted":s.state,s.rateIn,s.rateOut);
            if(i==rows.size())rows.add(change);
            else if(rows.get(i).equals(change))continue;
            else rows.set(i,change);
            b.writeVarInt(i+1);
            b.writeVarLong(change.count());b.writeBoolean(change.infinite());b.writeUtf(change.state());
            b.writeVarLong(s.rateIn);b.writeVarLong(s.rateOut);
        }
        b.writeVarInt(0);
        // Start with the first visible slot in the count-sorted warehouse.
        if(selected<0&&sent>0){
            selected=0;
            for(int i=1;i<sent;i++)if(rows.get(i).count()>rows.get(selected).count())selected=i;
        }
        if(selected>=0&&selected<sent){
            var k=directory.get(selected);
            extra(b,selected,a.stock.get(k),k,catalog);
        } else b.writeVarInt(-1);
        targets.clear();targets.addAll(a.targets.keySet());
        b.writeVarInt(targets.size());
        for(var k:targets){
            var goal=a.targets.get(k);AEKey.writeKey(b,k);b.writeVarLong(goal.low);b.writeVarLong(goal.high);
            b.writeVarLong(goal.observed);b.writeBoolean(goal.active);
        }
        for(int i=0;i<60;i++){b.writeVarLong(a.history(true,i));b.writeVarLong(a.history(false,i));}
        // Full membership only after edits/load; ore primary catalogue is lazy and chunked, once per menu.
        boolean changed=sentFilterRevision!=a.filter.revision();
        b.writeBoolean(changed);
        if(changed){
            sentFilterRevision=a.filter.revision();b.writeBoolean(a.filter.enabled());
            b.writeVarInt(a.filter.ids().size());
            for(var id:a.filter.ids())b.writeResourceLocation(id);
        }
        if(filterOpen&&filterCatalog!=catalog){
            filterCatalog=catalog;
            for(var key:catalog.orePrimaries)if(!filterIndex.containsKey(key.getId())){
                filterIndex.put(key.getId(),filterDirectory.size());filterDirectory.add(key);
            }
        }
        int lastFilter=filterOpen?Math.min(filterSent+256,filterDirectory.size()):filterSent;
        b.writeVarInt(filterDirectory.size());b.writeVarInt(lastFilter-filterSent);
        while(filterSent<lastFilter)AEKey.writeKey(b,filterDirectory.get(filterSent++));
    }
    private void read(FriendlyByteBuf b){
        stage=b.readVarInt();cap=b.readVarInt();threads=b.readVarInt();batchTime=b.readVarInt();
        working=b.readVarInt();parallel=b.readVarLong();eu=b.readVarLong();rateIn=b.readVarLong();rateUsed=b.readVarLong();
        remaining=b.readVarInt();length=b.readVarInt();
        collecting=b.readBoolean();processing=b.readBoolean();wireless=b.readBoolean();boost=b.readBoolean();
        tuned=b.readBoolean();demand=b.readBoolean();global=b.readVarInt();globalCircuit=b.readVarInt();
        anchor=b.readUtf();state=b.readUtf();
        int count=b.readVarInt();
        for(int i=0;i<count;i++)directory.add((AEItemKey)AEKey.readKey(b));
        for(int index;(index=b.readVarInt())>0;){
            int i=index-1;
            var row=new Row(i,directory.get(i),b.readVarLong(),b.readBoolean(),b.readUtf(),b.readVarLong(),b.readVarLong());
            if(i==rows.size())rows.add(row);else rows.set(i,row);
        }
        int choice=b.readVarInt();
        if(choice!=selected){routeIndex=0;chosenProduct=-1;}
        selected=choice;routes.clear();products.clear();
        if(page==0)entry.setActive(selected>=0).setVisible(selected>=0);
        if(selected>=0){
            keep=b.readLong();mode=b.readInt();circuit=b.readVarInt();priority=b.readVarInt();
            count=b.readVarInt();
            for(int i=0;i<count;i++){
                int c=b.readVarInt();long energy=b.readVarLong();
                List<Result> results=new ArrayList<>();
                for(int j=b.readVarInt();j>0;j--){
                    var key=AEKey.readKey(b);products.add(key);
                    results.add(new Result(key,b.readVarLong(),b.readDouble()));
                }
                routes.add(new Formula(c,energy,results,b.readUtf()));
            }
        }
        goals.clear();
        for(int i=b.readVarInt();i>0;i--)goals.add(new Goal(AEKey.readKey(b),b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readBoolean()));
        for(int i=0;i<60;i++){input[i]=b.readVarLong();output[i]=b.readVarLong();}
        if(b.readBoolean()){
            blacklistMode=b.readBoolean();listed.clear();filterRevision++;
            for(int i=b.readVarInt();i>0;i--)listed.add(b.readResourceLocation());
        }
        filterTotal=b.readVarInt();
        for(int i=b.readVarInt();i>0;i--)filterDirectory.add((AEItemKey)AEKey.readKey(b));
    }
    @Override public void writeInitialData(FriendlyByteBuf b){super.writeInitialData(b);snapshot(b);}
    @Override public void readInitialData(FriendlyByteBuf b){super.readInitialData(b);read(b);}
    @Override public void detectAndSendChanges(){
        super.detectAndSendChanges();
        if(--delay<=0&&player instanceof ServerPlayer){delay=10;writeUpdateInfo(PACKET,this::snapshot);}
    }
    @Override public void readUpdateInfo(int id,FriendlyByteBuf b){if(id==PACKET)read(b);else super.readUpdateInfo(id,b);}
    void command(int op,long a,long b,int value){
        writeClientAction(ACTION,buf->{buf.writeByte(op);buf.writeInt(selected);buf.writeLong(a);buf.writeLong(b);buf.writeInt(value);});
    }
    private void take(ServerPlayer player,AEItemKey k,OreBook.Stock s,long q){
        long request=Math.min(q,s.amount);
        while(request>0){
            int n=(int)Math.min(request,k.getItem().getMaxStackSize());
            ItemStack stack=k.toStack(n);
            var inv=player.getInventory();
            int slot=inv.getSlotWithRemainingSpace(stack);
            if(slot<0)slot=inv.getFreeSlot();
            if(slot<0)break;
            ItemStack old=inv.getItem(slot);
            int accepted=Math.min(n,Math.min(stack.getMaxStackSize(),inv.getMaxStackSize())-old.getCount());
            if(accepted<=0)break;
            if(old.isEmpty())inv.setItem(slot,k.toStack(accepted));else old.grow(accepted);
            s.amount-=accepted;request-=accepted;
        }
        player.getInventory().setChanged();
    }
    @Override public void handleClientAction(int id,FriendlyByteBuf buf){
        if(id!=ACTION){super.handleClientAction(id,buf);return;}
        if(!(player instanceof ServerPlayer p)||!OreLink.access(machine,p))return;
        long now=p.level().getGameTime();
        if(actionTime!=now){actionTime=now;calls=0;}
        if(++calls>12)return;
        int op=buf.readUnsignedByte(),row=buf.readInt();
        long a=buf.readLong(),b=buf.readLong();int v=buf.readInt();
        var data=machine.book;
        int level=machine.liveStage();
        AEItemKey k=row>=0&&row<sent?directory.get(row):null;
        OreBook.Stock s=k==null?null:data.stock.get(k);
        switch(op) {
            case SELECT -> {if(v>=0&&v<sent)selected=v;}
            case INTAKE -> data.collecting=!data.collecting;
            case RUN -> data.process=!data.process;
            case MODE -> {if(s!=null&&v>=-2&&v<=(level>=3?5:0)&&(level>=2||v<0))s.policy=v;}
            case CIRCUIT -> {if(s!=null&&level>=2&&v>=0&&v<=32){s.policy=0;s.circuit=v;}}
            case PRIORITY -> {if(s!=null&&level>=2)s.priority=Math.floorMod(v,4);}
            case KEEP -> {if(s!=null&&level>=2&&a>=0)s.reserve=a;}
            case TAKE -> {if(s!=null&&a>0)take(p,k,s,Math.min(a,2304));}
            case BIND -> {OreLink.begin(machine,p);p.closeContainer();return;}
            case UNLINK -> machine.link.clear();
            case GLOBAL -> {if(level>=3&&v>=0&&v<=5)data.policy=v;}
            case GLOBAL_CIRCUIT -> {if(v>=0&&v<=32){data.policy=0;data.circuit=v;}}
            case WIRE -> {if(level>=3)data.wireless=!data.wireless;}
            case BOOST -> {if(level==5)data.boost=!data.boost;}
            case DEMAND -> {if(level>=4)data.demand=!data.demand;}
            case TARGET -> {
                if(level<4||a<=0||b<a||row!=selected)return;
                AEKey product=v>=0&&v<products.size()?products.get(v):v<0&&~v<targets.size()?targets.get(~v):null;
                if(product==null)return;
                var goal=data.targets.computeIfAbsent(product,o->new OreBook.Target());
                goal.low=a;goal.high=b;goal.active=false;
            }
            case DELETE -> {if(level>=4&&v>=0&&v<targets.size())data.targets.remove(targets.get(v));}
            case APPLY -> {if(level>=3)data.stock.values().forEach(q->{if(q.policy!=OreBook.HOLD)q.policy=OreBook.INHERIT;});}
            case UPGRADE -> {upgrades.setActive(v==4).setVisible(v==4);filterOpen=v==5;}
            case FILTER_MODE -> {if(v!=0&&v!=1)return;data.filter.setEnabled(v==1);}
            case FILTER_ITEM -> {
                if(!filterOpen||v<0||v>=filterSent||(a!=0&&a!=1))return;
                var key=filterDirectory.get(v);
                var catalog=OreCatalog.get(p.serverLevel());
                if(a==1&&!catalog.accepts(key))return;
                data.filter.set(key.getId(),a==1);
            }
            case FILTER_CLEAR -> {if(!filterOpen)return;data.filter.clear();}
            default -> {return;}
        }
        if(op!=SELECT&&op!=UPGRADE){machine.engine.wake();machine.markDirty();}
        delay=0;
    }
    @Override public void drawInBackground(GuiGraphics g,int mx,int my,float pt){
        OreScreen.paint(this,g,mx-getPositionX(),my-getPositionY(),pt);
        super.drawInBackground(page==4?OreScreen.tierGraphics(g):g,mx,my,pt);
    }
    private void dragTo(double y){
        scroll=9*(int)Math.round(Math.clamp((y-getPositionY()-34)/91.0,0.,1.)*(scrollLimit/9));
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){
        if(dragging&&page==0){dragTo(y);return true;}
        return super.mouseDragged(x,y,b,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        if(dragging){dragging=false;return true;}
        return super.mouseReleased(x,y,b);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        double x=mx-getPositionX(),y=my-getPositionY();
        if(page==0&&x>=195&&x<208&&y>=26&&y<134&&scrollLimit>0&&button==0){
            dragging=true;dragTo(my);return true;
        }
        if(page==5&&x>=110&&x<216&&y>=34&&y<52&&(button==1||x>=202)){
            filterQuery="";search.setCurrentString("");scroll=0;return true;
        }
        if(page==0&&x>=100&&x<208&&y>=8&&y<22&&(button==1||x>=194)){
            query="";search.setCurrentString("");scroll=0;return true;
        }
        if(super.mouseClicked(mx,my,button))return true;
        return OreScreen.click(this,(int)mx-getPositionX(),(int)my-getPositionY(),button);
    }
    @Override public boolean mouseWheelMove(double mx,double my,double delta){
        if(page==5&&isMouseOverElement(mx,my)&&mx>=getPositionX()+28&&my>=getPositionY()+54&&my<getPositionY()+169){
            scroll=Math.clamp(scroll-15*(int)Math.signum(delta),0,scrollLimit);return true;
        }
        if(page==0&&isMouseOverElement(mx,my)&&mx<getPositionX()+215){
            scroll=Math.clamp(scroll-9*(int)Math.signum(delta),0,scrollLimit);return true;
        }
        return super.mouseWheelMove(mx,my,delta);
    }
}
