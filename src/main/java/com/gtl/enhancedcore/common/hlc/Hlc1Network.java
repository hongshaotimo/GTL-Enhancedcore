package com.gtl.enhancedcore.common.hlc;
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

public final class Hlc1Network {
    private static SimpleChannel channel;
    public static synchronized void register(){
        if(channel!=null)return;
        channel=NetworkRegistry.newSimpleChannel(new ResourceLocation("gtl_enhancedcore","hlc1_view"),()->"1",NetworkRegistry.acceptMissingOr("1"),NetworkRegistry.acceptMissingOr("1"));
        channel.registerMessage(0,Image.class,Image::write,Image::read,Image::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,Image d){
        if(channel!=null && p.connection!=null && (p.connection.connection.isMemoryConnection() || channel.isRemotePresent(p.connection.connection)))
            channel.send(PacketDistributor.PLAYER.with(()->p),d);
    }
    public record Image(ResourceLocation dim,BlockPos ctrl,boolean show,Placement pose,Hlc1Site.Clock clock,Hlc1Site.Clock ribbon,boolean fx){
        void write(FriendlyByteBuf b){
            b.writeResourceLocation(dim);b.writeBlockPos(ctrl);b.writeBoolean(show);if(!show)return;
            b.writeBlockPos(pose.origin());b.writeBlockPos(pose.x());b.writeBlockPos(pose.y());b.writeBlockPos(pose.z());
            for(var clock:new Hlc1Site.Clock[]{this.clock,ribbon}){b.writeBoolean(clock.drive());b.writeFloat(clock.start());b.writeVarLong(clock.tick());b.writeFloat(clock.shift());b.writeFloat(clock.fromFrame());}b.writeBoolean(fx);
        }
        static Image read(FriendlyByteBuf b){
            var d=b.readResourceLocation();var c=b.readBlockPos();if(!b.readBoolean())return new Image(d,c,false,null,null,null,false);
            var p=new Placement(b.readBlockPos(),b.readBlockPos(),b.readBlockPos(),b.readBlockPos());
            return new Image(d,c,true,p,new Hlc1Site.Clock(b.readBoolean(),b.readFloat(),b.readVarLong(),b.readFloat(),b.readFloat()),new Hlc1Site.Clock(b.readBoolean(),b.readFloat(),b.readVarLong(),b.readFloat(),b.readFloat()),b.readBoolean());
        }
        static void handle(Image d,Supplier<NetworkEvent.Context> s){var ctx=s.get();
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.gtl.enhancedcore.client.renderer.Hlc1Dispatch.receive(d)));ctx.setPacketHandled(true);}
    }
}