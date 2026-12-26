package com.gtl.enhancedcore.common.syf;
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

public final class Syf1Network {
    private static SimpleChannel channel;
    public static synchronized void register(){
        if(channel!=null)return;
        channel=NetworkRegistry.newSimpleChannel(new ResourceLocation("gtl_enhancedcore","syf1_view"),()->"1",NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"));
        channel.registerMessage(0,Image.class,Image::write,Image::read,Image::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,Image d){
        if(channel!=null && p.connection!=null && (p.connection.connection.isMemoryConnection() || channel.isRemotePresent(p.connection.connection)))
            channel.send(PacketDistributor.PLAYER.with(()->p),d);
    }
    public record Image(ResourceLocation dim,BlockPos ctrl,boolean show,Placement pose,Syf1Site.Clock clock,boolean fx){
        void write(FriendlyByteBuf b){
            b.writeResourceLocation(dim);b.writeBlockPos(ctrl);b.writeBoolean(show);if(!show)return;
            b.writeBlockPos(pose.origin());b.writeBlockPos(pose.x());b.writeBlockPos(pose.y());b.writeBlockPos(pose.z());
            b.writeBoolean(clock.drive());b.writeFloat(clock.start());b.writeVarLong(clock.tick());b.writeFloat(clock.angleOffset());b.writeBoolean(clock.before()!=null);if(clock.before()!=null)for(float v:clock.before())b.writeFloat(v);b.writeBoolean(fx);
        }
        static Image read(FriendlyByteBuf b){
            var d=b.readResourceLocation();var c=b.readBlockPos();if(!b.readBoolean())return new Image(d,c,false,null,null,false);
            var p=new Placement(b.readBlockPos(),b.readBlockPos(),b.readBlockPos(),b.readBlockPos());
            boolean run=b.readBoolean();float start=b.readFloat();long tick=b.readVarLong();float shift=b.readFloat();float[] pose=null;if(b.readBoolean()){pose=new float[Syf1Motion.N];for(int i=0;i<pose.length;i++)pose[i]=b.readFloat();}return new Image(d,c,true,p,new Syf1Site.Clock(run,start,tick,shift,pose),b.readBoolean());
        }
        static void handle(Image d,Supplier<NetworkEvent.Context> s){var ctx=s.get();
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.gtl.enhancedcore.client.renderer.Syf1Dispatch.receive(d)));ctx.setPacketHandled(true);}
    }
}