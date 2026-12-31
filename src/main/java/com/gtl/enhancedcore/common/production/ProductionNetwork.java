package com.gtl.enhancedcore.common.production;

import appeng.api.networking.IGrid;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.faulthistory.FaultProtocol;
import com.gtl.enhancedcore.common.faulthistory.FaultQueue;
import com.gtl.enhancedcore.common.faulthistory.FaultSession;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.*;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class ProductionNetwork {
    private static final String V="2";
    private static final net.minecraftforge.network.simple.SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            GTLEnhancedcore.id("production"),()->V,V::equals,V::equals);
    private static final Map<UUID,Session> sessions=new HashMap<>();
    private ProductionNetwork(){}
    public enum Op { CLOSE,UPDATE,RECIPES,SLOTS,NEXT,CHOOSE,CURRENT,START,STOP,RESET,SAVE,COPY,TOGGLE,DELETE,HISTORY }
    public record Request(UUID id,int serial,long revision,Op op,int row,long low,long high,long limit,int priority){}
    public record Reply(UUID id,String kind,CompoundTag data){}
    private static final Op[] OPERATIONS=Op.values();
    private static final Request INVALID=new Request(new UUID(0,0),0,0,null,0,0,0,0,0);
    private static final Reply INVALID_REPLY=new Reply(INVALID.id,"",null);
    // All existing requests use a single-byte enum. Validate before enqueuing work or
    // touching a session, including packets with a correct prefix and trailing data.
    private static Request readRequest(FriendlyByteBuf b){
        if(b.readableBytes()!=61)return INVALID;
        var id=b.readUUID();int serial=b.readInt();long revision=b.readLong();int code=b.readUnsignedByte();
        if(serial<=0||code>=OPERATIONS.length)return INVALID;
        var r=new Request(id,serial,revision,OPERATIONS[code],b.readInt(),b.readLong(),b.readLong(),b.readLong(),b.readInt());
        if(r.op==Op.HISTORY){
            var action=FaultProtocol.Action.read(r.row);
            if(action==null||r.priority<0||r.priority>=FaultProtocol.ROWS||r.limit<=0)return INVALID;
            if(action==FaultProtocol.Action.OPEN ? r.low!=0||r.high!=0 : r.low<=0||r.high<=0)return INVALID;
        }
        return r;
    }
    private static Reply readReply(FriendlyByteBuf b){
        try {
            var id=b.readUUID();var kind=b.readUtf(24);
            if(kind.equals("history")&&b.readableBytes()>FaultProtocol.BYTES)return INVALID_REPLY;
            var tag=b.readNbt();
            return tag==null||b.isReadable()?INVALID_REPLY:new Reply(id,kind,tag);
        }catch(RuntimeException malformed){return INVALID_REPLY;}
    }
    public static void send(Request request){CHANNEL.sendToServer(request);}
    static void register(){
        CHANNEL.registerMessage(0,Request.class,(v,b)->{
            b.writeUUID(v.id);b.writeInt(v.serial);b.writeLong(v.revision);b.writeEnum(v.op);b.writeInt(v.row);
            b.writeLong(v.low);b.writeLong(v.high);b.writeLong(v.limit);b.writeInt(v.priority);
        },ProductionNetwork::readRequest,(request,ctx)->{
            var context=ctx.get();var player=context.getSender();
            if(player!=null&&request!=INVALID)context.enqueueWork(()->handle(player,request));
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,Reply.class,(v,b)->{b.writeUUID(v.id);b.writeUtf(v.kind);b.writeNbt(v.data);},
                ProductionNetwork::readReply,(reply,ctx)->{
            var context=ctx.get();
            if(reply!=INVALID_REPLY)context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    ()->()->com.gtl.enhancedcore.client.production.ProductionScreen.receive(reply)));
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void open(ServerPlayer p,InteractionHand hand,BlockPos pos,boolean part){
        if(p.distanceToSqr(pos.getCenter())>64||!Production.permitted(p,hand,pos))return;
        var meta=MetaMachine.getMachine(p.serverLevel(),pos);
        if(part?!(meta instanceof PassiveHatch h&&h.owns(p)):!(meta instanceof WorkableMultiblockMachine)){
            p.displayClientMessage(Production.tr(part?"denied":"aim"),true);return;
        }
        Session session=new Session(p,meta,hand);
        if(!session.valid(p))return;
        var old=sessions.put(p.getUUID(),session);
        if(old!=null)old.closeHistory();
        session.snapshot(p,"open");
    }
    private static void handle(ServerPlayer p,Request r){
        var s=sessions.get(p.getUUID());
        if(s==null||!s.id.equals(r.id)||r.serial<=s.serial)return;
        s.serial=r.serial;
        if(r.op==Op.CLOSE||!s.valid(p)){
            s.closeHistory();
            sessions.remove(p.getUUID());
            if(r.op!=Op.CLOSE)s.reply(p,"close",new CompoundTag());
            return;
        }
        int now=p.server.getTickCount();
        if(s.tick!=now){s.tick=now;s.calls=0;}
        if(++s.calls>8)return;
        s.timeout=now+600;
        if(r.op==Op.HISTORY){
            if(s.part==null&&p.containerMenu==p.inventoryMenu)s.history(r);
            return;
        }
        if(r.op==Op.RECIPES||r.op==Op.SLOTS||r.op==Op.NEXT){
            if(s.m==null)return;
            if(r.op!=Op.NEXT){
                if(now-s.lastCatalog<4)return;
                s.lastCatalog=now;
                s.book=new RoutePicker(p,s.hand,s.m,s.part,r.op==Op.SLOTS);
            }
            if(s.book!=null)s.reply(p,"catalog",s.book.page());
            return;
        }
        if(s.part==null){
            switch(r.op){
                case CHOOSE -> s.selected=s.choice(p,r.row);
                case CURRENT -> s.selected=null;
                case START,RESET -> {
                    if(!ProductionMeter.start(p,s.m,r.op==Op.RESET))s.notice="already";
                }
                case STOP -> ProductionMeter.stop(p,s.m);
                default -> {}
            }
        }else if(r.op!=Op.UPDATE){
            if(s.part.revision!=r.revision||!p.mayBuild()||s.m==null||s.grid==null)s.notice="stale";
            else s.modify(p,r);
        }
        s.snapshot(p,"state");
    }
    @SubscribeEvent public static void expire(TickEvent.ServerTickEvent e){
        if(e.phase==TickEvent.Phase.END&&e.getServer().getTickCount()%40==0)
            sessions.entrySet().removeIf(entry->{
                var s=entry.getValue();
                var p=e.getServer().getPlayerList().getPlayer(entry.getKey());
                if(s.timeout>=e.getServer().getTickCount()&&p!=null
                        &&(s.history==null||p.containerMenu==p.inventoryMenu&&s.valid(p)))return false;
                if(s.history!=null&&p!=null&&p.containerMenu==p.inventoryMenu)
                    s.reply(p,"close",new CompoundTag());
                s.closeHistory();return true;
            });
    }
    private static void forget(net.minecraft.world.entity.player.Player player) {
        if(!(player instanceof ServerPlayer p)||!p.server.isSameThread())return;
        var session=sessions.remove(p.getUUID());
        if(session!=null)session.closeHistory();
    }
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){
        forget(e.getEntity());
    }
    @SubscribeEvent public static void dimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e){
        forget(e.getEntity());
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e){
        sessions.values().forEach(Session::closeHistory);
        sessions.clear();
    }

    private static final class Session implements FaultQueue.Source {
        final UUID id=UUID.randomUUID();
        final UUID owner;
        FaultSession history;
        FaultProtocol.Intent pending;
        final MetaMachine host;
        final PassiveHatch part;
        final IGrid grid;
        final WorkableMultiblockMachine m;
        final InteractionHand hand;
        final long catalogRevision=ProductionRoutes.revision;
        int timeout,tick,calls,serial,lastCatalog=-100;
        String notice="";
        RoutePicker book;
        RoutePicker.Choice selected;
        Session(ServerPlayer p,MetaMachine meta,InteractionHand hand){
            owner=p.getUUID();
            this.hand=hand;host=meta;
            part=meta instanceof PassiveHatch hatch?hatch:null;
            grid=part!=null?part.network():null;
            m=part!=null?part.controller():(WorkableMultiblockMachine)meta;
            timeout=p.server.getTickCount()+600;
        }
        void closeHistory(){
            if(history!=null)history.close();
            pending=null;
        }
        void history(Request r){
            var action=FaultProtocol.Action.read(r.row);
            if(action==null||r.priority<0||r.priority>=FaultProtocol.ROWS)return;
            var intent=new FaultProtocol.Intent(r.low,r.high,r.limit,r.serial,action,r.priority);
            if(history==null){
                if(action!=FaultProtocol.Action.OPEN)return;
                history=new FaultSession(true);
            }
            if(pending!=null){
                if(action==FaultProtocol.Action.LEAVE||action==FaultProtocol.Action.OPEN
                        ||pending.action()==FaultProtocol.Action.POLL)pending=intent;
            }else if(FaultQueue.offer(this))pending=intent;
        }
        @Override public void sync(net.minecraft.server.MinecraftServer server){
            var request=pending;pending=null;
            if(request==null||sessions.get(owner)!=this)return;
            var p=server.getPlayerList().getPlayer(owner);
            if(p==null||p.containerMenu!=p.inventoryMenu||!valid(p)){
                if(p!=null&&p.containerMenu==p.inventoryMenu)reply(p,"close",new CompoundTag());
                closeHistory();sessions.remove(owner,this);return;
            }
            // The queue just revalidated this exact holder and all parts. Recheck again for
            // travel, whose Forge callback can change the player's permissions or location.
            var frame=history.request(p,m,request,()->sessions.get(owner)==this&&p.containerMenu==p.inventoryMenu
                    &&(request.action()!=FaultProtocol.Action.TRAVEL||valid(p)));
            if(frame!=null)reply(p,"history",frame);
        }
        boolean valid(ServerPlayer p){
            var pos=host.getPos();
            if(timeout<p.server.getTickCount()||catalogRevision!=ProductionRoutes.revision||host.getLevel()!=p.serverLevel()
                    ||p.distanceToSqr(pos.getCenter())>64||!Production.permitted(p,hand,pos)
                    ||MetaMachine.getMachine(p.serverLevel(),pos)!=host)return false;
            if(part==null){
                if(!(p.getItemInHand(hand).getItem() instanceof Production))return false;
                if(m.isFormed())for(var b:com.gtl.enhancedcore.common.recipe.iv.IvBuffers.collect(m))
                    if(!Production.permitted(p,hand,b.getPos()))return false;
                return true;
            }
            if(!part.owns(p)||part.network()!=grid||part.controller()!=m)return false;
            if(m==null)return true;
            if(!Production.permitted(p,hand,m.getPos()))return false;
            for(var b:com.gtl.enhancedcore.common.recipe.iv.IvBuffers.collect(m))
                if(!Production.permitted(p,hand,b.getPos()))return false;
            return true;
        }
        RoutePicker.Choice choice(ServerPlayer p,int index){
            var choice=book==null?null:book.get(index);
            if(choice==null||!choice.valid(p,hand,m,part)){notice="stale";return null;}
            return choice;
        }
        void modify(ServerPlayer p,Request r) {
            var rules=part.rules;
            if(r.op==Op.CHOOSE){
                var selected=choice(p,r.row);
                if(selected==null||selected.output()==null)return;
                if(rules.size()>=PassiveHatch.CAPACITY){notice="full";return;}
                var q=selected.rule();
                if(!q.valid()){notice="invalid";return;}
                rules.add(q);
            }else{
                if(r.row<0||r.row>=rules.size())return;
                var q=rules.get(r.row);
                switch(r.op){
                    case SAVE -> {
                        if(r.low<1||r.high<r.low||r.limit<1||r.limit>Integer.MAX_VALUE||r.priority<0||r.priority>3){
                            notice="invalid";return;
                        }
                        q.low=r.low;q.high=r.high;q.limit=r.limit;q.priority=r.priority;
                    }
                    case TOGGLE -> {q.enabled=!q.enabled;if(!q.enabled)q.active=false;}
                    case COPY -> {
                        if(rules.size()>=PassiveHatch.CAPACITY){notice="full";return;}
                        var copy=StockRule.load(q.save());copy.id=UUID.randomUUID();copy.enabled=copy.active=false;rules.add(copy);
                    }
                    case DELETE -> rules.remove(r.row);
                    default -> {return;}
                }
            }
            part.changed();
            if(r.op==Op.SAVE||r.op==Op.TOGGLE||r.op==Op.DELETE)StockControl.reconcile(part);
            notice="saved";
        }
        void reply(ServerPlayer p,String type,CompoundTag tag){
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Reply(id,type,tag));
        }
        void snapshot(ServerPlayer p,String type){
            var n=new CompoundTag();n.putString("address",host.getPos().toShortString());
            n.putBoolean("hatch",part!=null);
            if(part!=null)ProductionReport.rules(n,part);
            else{
                if(selected!=null&&!selected.valid(p,hand,m,null)){notice="stale";selected=null;}
                n.put("check",new ProductionChecks(m).inspect(selected==null?null:selected.recipe(),
                        selected==null?null:selected.buffer(),selected==null?-1:selected.slot()));
                ProductionReport.write(n,"sample",ProductionMeter.current(p,m));
                ProductionReport.write(n,"last",ProductionMeter.previous(p));
            }
            n.putString("notice",notice);notice="";
            reply(p,type,n);
        }
    }
}
