package com.gtl.enhancedcore.common.sal;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;
import java.util.function.Supplier;

public final class Sal4Network {
    private static SimpleChannel channel;
    public static synchronized void register(){
        if(channel!=null)return;
        channel=NetworkRegistry.newSimpleChannel(new ResourceLocation("gtl_enhancedcore","sal4_view"),()->"1",NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"));
        channel.registerMessage(0,Image.class,Image::write,Image::read,Image::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,Image d){
        if(channel!=null && p.connection!=null && (p.connection.connection.isMemoryConnection() || channel.isRemotePresent(p.connection.connection)))
            channel.send(PacketDistributor.PLAYER.with(()->p),d);
    }
    public record Image(ResourceLocation dim,BlockPos ctrl,boolean show,Placement pose,Sal4Site.State state,boolean fx){
        void write(FriendlyByteBuf b){
            b.writeResourceLocation(dim);b.writeBlockPos(ctrl);b.writeBoolean(show);if(!show)return;
            b.writeBlockPos(pose.origin());b.writeBlockPos(pose.x());b.writeBlockPos(pose.y());b.writeBlockPos(pose.z());
            state.host().write(b);for(var s:new Sal4Site.Slot[]{state.left(),state.right()}){b.writeByte(s.type());if(s.type()!=0)s.clock().write(b);}b.writeBoolean(fx);
        }
        static Image read(FriendlyByteBuf b){
            var d=b.readResourceLocation();var c=b.readBlockPos();if(!b.readBoolean())return new Image(d,c,false,null,null,false);
            var p=new Placement(b.readBlockPos(),b.readBlockPos(),b.readBlockPos(),b.readBlockPos());
            var host=Sal4Clock.read(b);var slots=new Sal4Site.Slot[2];for(int i=0;i<2;i++){int type=b.readUnsignedByte();if(type>2)throw new IllegalArgumentException("SAL module type");slots[i]=type==0?Sal4Site.Slot.EMPTY:new Sal4Site.Slot(type,Sal4Clock.read(b));}
            return new Image(d,c,true,p,new Sal4Site.State(host,slots[0],slots[1]),b.readBoolean());
        }
        static void handle(Image d,Supplier<NetworkEvent.Context> s){var ctx=s.get();
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.gtl.enhancedcore.client.renderer.Sal4Dispatch.receive(d)));ctx.setPacketHandled(true);}
    }
}